"""Contract tests with in-process ASGI and isolated HTTP fixtures."""
import asyncio
from contextlib import asynccontextmanager
import json
from pathlib import Path
import secrets
from tempfile import TemporaryDirectory
import time
import unittest

import httpx

from catalog import DAY, LINKS
from device import digest
from service import Settings, create_app


class API(unittest.IsolatedAsyncioTestCase):
    def setUp(self):
        self.temp = TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.token, self.ai = secrets.token_urlsafe(32), secrets.token_urlsafe(32)
        self.headers = {"Authorization": "Bearer " + self.token}
        self.ai_headers = {"Authorization": "Bearer " + self.ai}
        self.env = {
            "AITV_DB": str(Path(self.temp.name) / "test.sqlite3"), "AITV_COUNTRIES": "BR,PT",
            "AITV_CATALOG_TOKENS": digest(self.token), "AITV_CHAT_TOKENS": digest(self.ai),
            "TMDB_READ_TOKEN": secrets.token_hex(16), "OPENAI_API_KEY": secrets.token_hex(16),
            "AITV_CHAT_DAILY": "2",
        }
        self.url = "/v1/catalog?country=BR"
        self.chat = "/v1/chat/completions"
        self.command = {
            "model": "gpt-4.1-mini", "messages": [{"role": "user", "content": "Volume?"}],
            "tools": [{"type": "function", "function": {"name": "get_volume", "parameters": {}}}],
            "tool_choice": "auto",
        }
        self.requests = []
        self.failure = None
        self.notfound = set()

    def upstream(self, req):
        self.requests.append(req)
        path = req.url.path
        if path in self.notfound:
            return httpx.Response(404)
        if self.failure == path:
            return httpx.Response(503, json={"error": self.env["OPENAI_API_KEY"]})
        if path == self.chat:
            return httpx.Response(200, json={
                "private": "do not return", "choices": [{"message": {
                    "role": "assistant", "content": None, "tool_calls": [
                        {"type": "function", "function": {"name": "get_volume", "arguments": "{}"}}
                    ]
                }}]
            })
        if path == "/3/discover/movie":
            return httpx.Response(200, json={"results": [{"id": 661374}, {"id": 661374}, {"id": 7, "adult": True}]})
        if path == "/3/discover/tv":
            return httpx.Response(200, json={"results": [{"id": 31910}]})
        if path == "/3/movie/661374":
            return httpx.Response(200, json={
                "id": 661374, "title": "Glass Onion", "release_date": "2022-01-01",
                "runtime": 139, "poster_path": "/Abc.jpg", "vote_average": 7.25, "genres": [{"name": "Mistério"}],
                "videos": {"results": [
                    {"site": "YouTube", "type": "Trailer", "key": "xyz?a=b"},
                    {"site": "YouTube", "type": "Trailer", "key": "abcdefghijk", "official": True},
                ]},
            })
        if path == "/3/tv/31910":
            return httpx.Response(200, json={
                "id": 31910, "name": "Naruto Shippuden", "first_air_date": "2007-02-01",
                "episode_run_time": [24], "poster_path": "//outside.invalid/a.png",
            })
        return httpx.Response(404)

    @asynccontextmanager
    async def api(self, scheduled=False):
        app = create_app(Settings.load(self.env), httpx.MockTransport(self.upstream), scheduled)
        async with app.router.lifespan_context(app):
            self.state = app.state
            async with httpx.AsyncClient(
                transport=httpx.ASGITransport(app=app), base_url="https://test.invalid",
            ) as client:
                yield client

    def test_require_configuration(self):
        for invalid in (
            {}, {**self.env, "AITV_COUNTRIES": "ZZ"}, {**self.env, "AITV_PAGES": "99"},
            {**self.env, "AITV_CATALOG_TOKENS": self.token}, {**self.env, "OPENAI_API_KEY": ""},
        ):
            with self.assertRaises(ValueError):
                Settings.load(invalid)
        self.assertNotIn(self.env["TMDB_READ_TOKEN"], str(Settings.load(self.env)))

    async def test_scope_and_country(self):
        async with self.api() as c:
            self.assertEqual((await c.get("/healthz")).json(), {"status": "ok"})
            self.assertEqual((await c.get(self.url)).status_code, 401)
            self.assertEqual((await c.get(self.url, headers=self.ai_headers)).status_code, 401)
            self.assertEqual((await c.post(self.chat, headers=self.headers, json=self.command)).status_code, 401)
            for url in ("/v1/catalog?country=US", self.url + "&country=PT", "/v1/catalog"):
                self.assertEqual((await c.get(url, headers=self.headers)).status_code, 400)
            self.assertFalse(self.requests)

    async def test_contract_country_and_mapping(self):
        async with self.api() as c:
            r = await c.get(self.url, headers=self.headers)
            self.assertEqual(r.status_code, 200)
            self.assertEqual(r.headers["X-Catalog-State"], "current")
            body = r.json()
            self.assertEqual(body["country"], "BR")
            self.assertLess(abs(body["updatedAt"] - time.time()*1000), 3000)
            film, tv = body["items"]
            self.assertEqual(film["id"], "movie:661374")
            self.assertEqual(film["netflixId"], "81458416")
            self.assertEqual(film["poster"], "https://image.tmdb.org/t/p/w342/Abc.jpg")
            self.assertEqual(film["trailer"], "https://www.youtube.com/watch?v=abcdefghijk")
            self.assertEqual(film["genres"], ["Mistério"])
            self.assertEqual(film["minutes"], 139)
            self.assertEqual(tv["id"], "tv:31910")
            self.assertEqual(tv["netflixId"], "80000603")
            self.assertEqual(tv["minutes"], 24)
            self.assertEqual(tv["poster"], "")
            self.assertEqual(tv["provider"], "Netflix")
            self.assertEqual(len(self.requests), 4)
            self.assertNotIn(("movie:661374", 2021), LINKS)
            for req in self.requests:
                self.assertEqual(req.url.host, "api.themoviedb.org")
                self.assertEqual(req.headers["Authorization"], "Bearer " + self.env["TMDB_READ_TOKEN"])
                self.assertEqual(req.url.params["language"], "pt-BR")
                if "discover" in req.url.path:
                    self.assertEqual(req.url.params["watch_region"], "BR")
                    self.assertEqual(req.url.params["with_watch_providers"], "8")
                    self.assertEqual(req.url.params["with_watch_monetization_types"], "flatrate")

    async def test_single_refresh_and_persistent_cache(self):
        async with self.api() as c:
            calls = await asyncio.gather(*(c.get(self.url, headers=self.headers) for _ in range(5)))
            self.assertTrue(all(r.json() == calls[0].json() for r in calls))
            self.assertEqual(len(self.requests), 4)
        async with self.api() as c:
            cached = await c.get(self.url, headers=self.headers)
            self.assertEqual(cached.json(), calls[0].json())
            self.assertEqual(len(self.requests), 4)

    async def test_warmup_and_daily_refresh(self):
        async with self.api(True) as c:
            await asyncio.sleep(0)
            await asyncio.gather(*self.state.catalog.tasks.values())
            self.assertTrue(self.state.store.snapshot("PT"))
            self.assertTrue(self.state.store.snapshot("BR"))
            self.assertEqual(len(self.requests), 8)
            self.assertIsNone(self.state.catalog.start("BR"))
            self.state.store.db.execute("UPDATE snapshot SET updated=updated-? WHERE country='BR'", (DAY + 1,))
            r = await c.get(self.url, headers=self.headers)
            self.assertEqual(len(self.requests), 12)
            self.assertEqual(r.headers["X-Catalog-State"], "current")

    async def test_failures_preserve_snapshot_and_back_off(self):
        async with self.api() as c:
            original = (await c.get(self.url, headers=self.headers)).json()
            self.state.store.db.execute("UPDATE snapshot SET updated=updated-?", (DAY + 1,))
            self.failure = "/3/discover/tv"
            second = await c.get(self.url, headers=self.headers)
            await self.state.catalog.tasks["BR"]
            self.assertEqual(second.headers["X-Catalog-State"], "stale")
            self.assertEqual(second.json(), original)
            count = len(self.requests)
            self.assertGreater(count, 4)
            self.assertEqual((await c.get(self.url, headers=self.headers)).json(), original)
            self.assertEqual(len(self.requests), count)
        async with self.api() as c:
            first = await c.get("/v1/catalog?country=PT", headers=self.headers)
            self.assertEqual(first.status_code, 503)
            self.assertNotIn(self.env["OPENAI_API_KEY"], first.text)
            self.assertIsNone(self.state.store.snapshot("PT"))

    async def test_all_details_missing_avoids_publishing(self):
        self.notfound.add("/3/movie/661374")
        async with self.api() as c:
            r = await c.get(self.url, headers=self.headers)
            self.assertEqual(r.status_code, 503)
            self.assertIsNone(self.state.store.snapshot("BR"))

    def test_episode_duration_and_missing_link(self):
        from catalog import item
        show = item("tv", {"id": 31910, "name": "Naruto Shippuden"}, {
            "episode_run_time": [], "last_episode_to_air": {"runtime": 24}
        })
        self.assertEqual(show["minutes"], 24)
        self.assertEqual(show["netflixId"], "")

    async def test_chat_cost_quota_and_auth(self):
        async with self.api() as c:
            r = await c.post(self.chat, headers=self.ai_headers, json=self.command)
            self.assertEqual(r.status_code, 200)
            self.assertNotIn("private", r.text)
            self.assertIn("get_volume", r.text)
            sent = self.requests[0]
            self.assertEqual(sent.url.host, "api.openai.com")
            self.assertEqual(sent.headers["Authorization"], "Bearer " + self.env["OPENAI_API_KEY"])
            self.assertEqual(json.loads(sent.content)["max_completion_tokens"], 1200)
            self.assertIs(json.loads(sent.content)["store"], False)
            self.failure = self.chat
            err = await c.post(self.chat, headers=self.ai_headers, json=self.command)
            self.assertEqual(err.status_code, 502)
            self.assertNotIn(self.env["OPENAI_API_KEY"], err.text)
        async with self.api() as c:
            self.assertEqual((await c.post(self.chat, headers=self.ai_headers, json=self.command)).status_code, 429)
            self.assertEqual(len(self.requests), 2)

    async def test_reject_unsafe_chat(self):
        async with self.api() as c:
            for overrides, code in (
                ({"model": "unknown"}, 404), ({"n": 100}, 400), ({"messages": "x"*150000}, 413),
                ({"messages": [{"role": "user", "content": [{"image_url": "https://invalid"}]}]}, 400),
                ({"tools": [{"type": "web_search"}]}, 400),
            ):
                r = await c.post(self.chat, headers=self.ai_headers, json={**self.command, **overrides})
                self.assertEqual(r.status_code, code)
            self.assertFalse(self.requests)


if __name__ == "__main__":
    unittest.main()
