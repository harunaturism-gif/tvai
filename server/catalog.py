"""One bounded Netflix availability snapshot per configured country."""
from __future__ import annotations

import asyncio
import json
from pathlib import Path
import re
import sqlite3
import time

import httpx

DAY = 86400
TMDB = "https://api.themoviedb.org/3"
# TMDB watch provider 8 is Netflix. Availability is not a subscription check.
PROVIDER = "8"
AUTH_ERROR = {401, 403, 429}


def load_links() -> dict[tuple[str, int], str]:
    result = {}
    for line in Path(__file__).with_name("links.tsv").read_text(encoding="utf-8").splitlines():
        key, year, netflix_id, _ = line.split("\t")
        if not re.fullmatch(r"(?:tv|movie):[1-9][0-9]{0,11}", key) or not re.fullmatch(r"[0-9]{6,10}", netflix_id):
            raise ValueError("Invalid title mapping")
        result[(key, int(year))] = netflix_id
    return result


LINKS = load_links()


class Store:
    """Short transactions from one asyncio loop in one server process."""

    def __init__(self, path: Path):
        path.parent.mkdir(parents=True, exist_ok=True)
        self.db = sqlite3.connect(path)
        self.db.executescript("""
            CREATE TABLE IF NOT EXISTS snapshot(
              country TEXT PRIMARY KEY, updated INTEGER NOT NULL, payload BLOB NOT NULL
            );
            CREATE TABLE IF NOT EXISTS retry(country TEXT PRIMARY KEY, after INTEGER NOT NULL);
            CREATE TABLE IF NOT EXISTS usage(
              slot TEXT PRIMARY KEY, expires INTEGER NOT NULL, n INTEGER NOT NULL
            );
        """)

    def close(self):
        self.db.close()

    def charge(self, limits: list[tuple[str, int, int]]) -> bool:
        """Check all counters before deducting one request. No message content is stored."""
        now = int(time.time())
        with self.db:
            self.db.execute("DELETE FROM usage WHERE expires <= ?", (now,))
            for slot, period, limit in limits:
                row = self.db.execute("SELECT n FROM usage WHERE slot=?", (slot,)).fetchone()
                if row and row[0] >= limit:
                    return False
            for slot, period, _ in limits:
                self.db.execute(
                    "INSERT INTO usage VALUES (?,?,1) ON CONFLICT(slot) DO UPDATE SET n=n+1",
                    (slot, (1 + now // period) * period),
                )
        return True

    def snapshot(self, country: str):
        return self.db.execute(
            "SELECT updated,payload FROM snapshot WHERE country=?", (country,)
        ).fetchone()

    def begin_refresh(self, country: str) -> bool:
        now = int(time.time())
        with self.db:
            last = self.db.execute("SELECT updated FROM snapshot WHERE country=?", (country,)).fetchone()
            if last and now - DAY < last[0] <= now:
                return False
            retry = self.db.execute("SELECT after FROM retry WHERE country=?", (country,)).fetchone()
            if retry and now < retry[0]:
                return False
            # Reserve before I/O so restarts and repeated requests cannot amplify a failure.
            self.db.execute("INSERT OR REPLACE INTO retry VALUES (?,?)", (country, now + 3 * 3600))
        return True

    def publish(self, country: str, items: list[dict]):
        stamp = int(time.time())
        data = {"country": country, "updatedAt": stamp * 1000, "items": items}
        blob = json.dumps(data, ensure_ascii=False, separators=(",", ":"), allow_nan=False).encode()
        if len(blob) > 2 * 1024 * 1024:
            raise ValueError("Snapshot too large")
        with self.db:
            self.db.execute("INSERT OR REPLACE INTO snapshot VALUES (?,?,?)", (country, stamp, blob))
            self.db.execute("DELETE FROM retry WHERE country=?", (country,))


async def read_json(response: httpx.Response, limit: int) -> dict:
    response.raise_for_status()
    buf = bytearray()
    async for chunk in response.aiter_bytes(16384):
        if len(buf) + len(chunk) > limit:
            raise ValueError("Provider response too large")
        buf.extend(chunk)
    obj = json.loads(buf)
    if not isinstance(obj, dict):
        raise ValueError("Malformed provider response")
    return obj


def text(value, limit=180):
    return " ".join(value.split())[:limit] if isinstance(value, str) else ""


def video(detail: dict) -> str:
    videos = (detail.get("videos") or {}).get("results") or []
    eligible = [
        v for v in videos if isinstance(v, dict) and v.get("site") == "YouTube"
        and v.get("type") == "Trailer" and re.fullmatch(r"[A-Za-z0-9_-]{11}", str(v.get("key", "")))
    ]
    if not eligible:
        return ""
    top = max(eligible, key=lambda v: (bool(v.get("official")), v.get("iso_639_1") == "pt"))
    return "https://www.youtube.com/watch?v=" + top["key"]


def item(kind: str, row: dict, detail: dict) -> dict | None:
    is_movie = kind == "movie"
    name = "title" if is_movie else "name"
    title = text(detail.get(name)) or text(row.get(name)) or text(row.get("original_" + name))
    if not title or row.get("adult") or detail.get("adult"):
        return None
    key = f'{kind}:{row["id"]}'
    date_key = "release_date" if is_movie else "first_air_date"
    date = text(detail.get(date_key) or row.get(date_key))
    year = int(date[:4]) if re.match(r"[0-9]{4}-", date) else 0
    poster = text(detail.get("poster_path") or row.get("poster_path"))
    if re.fullmatch(r"/[a-zA-Z0-9_-]{1,120}\.(jpg|jpeg|png|webp)", poster):
        poster = "https://image.tmdb.org/t/p/w342" + poster
    else:
        poster = ""
    if is_movie:
        runtime = detail.get("runtime")
    else:
        runtime = next((v for v in (detail.get("episode_run_time") or []) if type(v) is int and v > 0), 0)
        if not runtime:
            runtime = (detail.get("last_episode_to_air") or {}).get("runtime")
    minutes = runtime if type(runtime) is int and 0 < runtime <= 1440 else 0
    rating = detail.get("vote_average", row.get("vote_average"))
    genres = [
        text(g.get("name"), 50) for g in detail.get("genres") or []
        if isinstance(g, dict) and text(g.get("name"))
    ][:16]
    return {
        "id": key, "kind": kind, "title": title,
        "originalTitle": text(detail.get("original_" + name) or row.get("original_" + name)),
        "year": year, "overview": text(detail.get("overview") or row.get("overview"), 1200),
        "rating": round(rating, 1) if type(rating) in (float, int) and 0 <= rating <= 10 else 0,
        "minutes": minutes, "genres": genres, "poster": poster, "trailer": video(detail),
        "netflixId": LINKS.get((key, year), ""), "provider": "Netflix",
    }


class Catalog:
    def __init__(self, store: Store, client: httpx.AsyncClient, token: str, pages: int):
        self.store = store
        self.client = client
        self.token = token
        self.pages = pages
        self.tasks: dict[str, asyncio.Task] = {}
        self.pace = asyncio.Lock()
        self.slots = asyncio.Semaphore(6)
        self.regions = asyncio.Semaphore(2)
        self.next_at = 0.0
        self.backoff = 0.0

    async def get(self, path: str, **params):
        async with self.slots:
            async with self.pace:
                await asyncio.sleep(max(0.0, self.next_at - time.monotonic()))
                if time.monotonic() < self.backoff:
                    raise ValueError("Provider paused")
                self.next_at = time.monotonic() + 0.10
            async with self.client.stream(
                "GET", TMDB + path, params=params,
                headers={"Authorization": "Bearer " + self.token},
                timeout=8,
            ) as response:
                if response.status_code in AUTH_ERROR:
                    self.backoff = time.monotonic() + 600
                return await read_json(response, 2 * 1024 * 1024)

    async def discover(self, country: str, kind: str, lang: str):
        results = {}
        for page in range(1, self.pages + 1):
            data = await self.get(
                "/discover/" + kind, watch_region=country, with_watch_providers=PROVIDER,
                with_watch_monetization_types="flatrate", sort_by="popularity.desc",
                include_adult="false", language=lang, page=page,
            )
            rows = data.get("results")
            if not isinstance(rows, list) or not rows and data.get("total_results") != 0:
                raise ValueError("Invalid discover page")
            if rows and not any(type(r.get("id")) is int and 0 < r["id"] < 10**12 for r in rows[:20]):
                raise ValueError("No valid identifiers")
            for row in rows[:20]:
                num = row["id"]
                if type(num) is int and 0 < num < 10**12 and not row.get("adult"):
                    results[num] = row
            if page >= data.get("total_pages", 1) or not rows:
                break
        return list(results.values())

    async def details(self, kind: str, row: dict, lang: str):
        try:
            detail = await self.get(
                f'/{kind}/{row["id"]}', language=lang, append_to_response="videos",
                include_video_language="pt,en,null",
            )
            if detail.get("id") != row["id"]:
                raise ValueError("Wrong title details")
        except httpx.HTTPStatusError as exc:
            if exc.response.status_code == 404:
                return None
            raise
        return item(kind, row, detail)

    async def refresh(self, country: str):
        # A failed batch must not publish incomplete or misdated data.
        try:
            async with self.regions, asyncio.timeout(240):
                lang = {"BR": "pt-BR", "PT": "pt-PT"}.get(country, "en-US")
                records = []
                for kind in ("movie", "tv"):
                    rows = await self.discover(country, kind, lang)
                    start = len(records)
                    for index in range(0, len(rows), 6):
                        batch = await asyncio.gather(
                            *(self.details(kind, row, lang) for row in rows[index:index + 6]),
                            return_exceptions=True,
                        )
                        if any(isinstance(v, BaseException) for v in batch):
                            raise ValueError("Detail request failed")
                        records.extend(v for v in batch if v is not None)
                    if rows and len(records) == start:
                        raise ValueError("No usable title in a discovery result")
                self.store.publish(country, records)
        except Exception:
            # Never log headers, provider bodies or keys.
            print(f"Catalog refresh failed ({country}). Previous snapshot retained.", flush=True)

    def start(self, country: str) -> asyncio.Task | None:
        # No await between checking a country's lease and registering its task.
        current = self.tasks.get(country)
        if current and not current.done():
            return current
        if not self.token or not self.store.begin_refresh(country):
            return None
        self.tasks[country] = asyncio.create_task(self.refresh(country))
        return self.tasks[country]

    async def schedule(self, countries: tuple[str, ...]):
        while True:
            for country in countries:
                self.start(country)
            await asyncio.sleep(600)

    async def stop(self):
        for task in self.tasks.values():
            task.cancel()
        await asyncio.gather(*self.tasks.values(), return_exceptions=True)
