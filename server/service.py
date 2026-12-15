"""Private API for AI TV Assistant. Start with one ASGI worker behind HTTPS."""
from __future__ import annotations

import asyncio
from contextlib import asynccontextmanager
from dataclasses import dataclass, field
import json
import os
from pathlib import Path
import re
import time

import httpx
from starlette.applications import Starlette
from starlette.requests import Request
from starlette.responses import JSONResponse, Response
from starlette.routing import Route

from catalog import Catalog, Store, DAY, read_json
from device import digest

# Restrict outbound requests to configured ISO 3166-1 alpha-2 regions.
ISO = frozenset("""
AD AE AF AG AI AL AM AO AQ AR AS AT AU AW AX AZ BA BB BD BE BF BG BH BI BJ BL BM BN BO BQ BR BS BT BV BW BY BZ
CA CC CD CF CG CH CI CK CL CM CN CO CR CU CV CW CX CY CZ DE DJ DK DM DO DZ EC EE EG EH ER ES ET FI FJ FK FM FO FR
GA GB GD GE GF GG GH GI GL GM GN GP GQ GR GS GT GU GW GY HK HM HN HR HT HU ID IE IL IM IN IO IQ IR IS IT JE JM JO
JP KE KG KH KI KM KN KP KR KW KY KZ LA LB LC LI LK LR LS LT LU LV LY MA MC MD ME MF MG MH MK ML MM MN MO MP MQ MR
MS MT MU MV MW MX MY MZ NA NC NE NF NG NI NL NO NP NR NU NZ OM PA PE PF PG PH PK PL PM PN PR PS PT PW PY QA RE RO
RS RU RW SA SB SC SD SE SG SH SI SJ SK SL SM SN SO SR SS ST SV SX SY SZ TC TD TF TG TH TJ TK TL TM TN TO TR TT TV
TW TZ UA UG UM US UY UZ VA VC VE VG VI VN VU WF WS YE YT ZA ZM ZW
""".split())
MAX_INPUT = 128 * 1024
OPENAI_URL = "https://api.openai.com/v1/chat/completions"
PRIVATE = {"Cache-Control": "private, no-store", "X-Content-Type-Options": "nosniff"}


@dataclass(frozen=True)
class Settings:
    path: Path
    countries: tuple[str, ...]
    catalog_keys: frozenset[str] = field(repr=False)
    chat_keys: frozenset[str] = field(repr=False)
    tmdb: str = field(repr=False)
    openai: str = field(repr=False)
    model: str
    pages: int
    quota: int

    @classmethod
    def load(cls, env=None):
        env = os.environ if env is None else env

        def csv(name, default=""):
            return tuple(dict.fromkeys(t.strip() for t in env.get(name, default).split(",") if t.strip()))

        def number(name, default, upper):
            raw = env.get(name, str(default))
            if not re.fullmatch(r"[1-9][0-9]{0,4}", raw) or int(raw) > upper:
                raise ValueError(f"{name} must be 1..{upper}")
            return int(raw)

        def key(name):
            value = env.get(name, "").strip()
            if value and not re.fullmatch(r"[!-~]{1,4096}", value):
                raise ValueError(f"Invalid {name}")
            return value

        catalog_keys = frozenset(csv("AITV_CATALOG_TOKENS"))
        chat_keys = frozenset(csv("AITV_CHAT_TOKENS"))
        countries = csv("AITV_COUNTRIES", "BR,PT,US")
        tmdb, openai = key("TMDB_READ_TOKEN"), key("OPENAI_API_KEY")
        if not (catalog_keys or chat_keys):
            raise ValueError("Configure device hashes using python device.py")
        if any(not re.fullmatch("[a-f0-9]{64}", k) for k in catalog_keys | chat_keys):
            raise ValueError("Device lists require SHA-256 digests, not tokens")
        if catalog_keys and not tmdb:
            raise ValueError("Configure TMDB_READ_TOKEN for the catalog")
        if chat_keys and not openai:
            raise ValueError("Configure OPENAI_API_KEY for the AI proxy")
        if not 1 <= len(countries) <= 12 or not set(countries) <= ISO:
            raise ValueError("Enable 1..12 countries using ISO alpha-2")
        model = env.get("AITV_MODEL", "gpt-4.1-mini")
        if not re.fullmatch(r"[A-Za-z0-9._-]{1,100}", model):
            raise ValueError("Invalid AITV_MODEL")
        return cls(
            Path(env.get("AITV_DB", "data/catalog.sqlite3")), countries, catalog_keys, chat_keys,
            tmdb if catalog_keys else "", openai if chat_keys else "", model,
            number("AITV_PAGES", 1, 3), number("AITV_CHAT_DAILY", 100, 1000),
        )


def error(status: int, code: str):
    return JSONResponse({"error": {"code": code}}, status_code=status, headers=PRIVATE)


def authorize(request: Request, allowed: frozenset[str]):
    values = request.headers.getlist("authorization")
    if len(values) != 1:
        return None
    match = re.fullmatch(r"Bearer ([a-zA-Z0-9_-]{43})", values[0])
    if not match:
        return None
    hashed = digest(match[1])
    return hashed if hashed in allowed else None


async def get_catalog(request: Request):
    cfg = request.app.state.settings
    store = request.app.state.store
    catalog = request.app.state.catalog
    who = authorize(request, cfg.catalog_keys)
    if not who:
        return error(401, "device_unauthorized")
    if not store.charge([("catalog:" + who, 60, 30)]):
        return error(429, "rate_limit")
    regions = request.query_params.getlist("country")
    if len(regions) != 1 or regions[0] not in cfg.countries:
        return error(400, "country_not_enabled")
    country = regions[0]
    job = catalog.start(country)
    if job:
        # The Android client may cancel. A shared refresh survives disconnection.
        await asyncio.wait([job], timeout=23)
    row = store.snapshot(country)
    if not row:
        return error(503, "catalog_pending")
    updated, body = row
    state = "stale" if time.time() - updated >= DAY else "current"
    return Response(body, media_type="application/json", headers={**PRIVATE, "X-Catalog-State": state})


async def chat_payload(request: Request, model: str):
    if request.headers.get("content-type", "").split(";")[0].strip().lower() != "application/json":
        return error(415, "expected_json")
    raw = bytearray()
    async for chunk in request.stream():
        if len(raw) + len(chunk) > MAX_INPUT:
            return error(413, "body_too_large")
        raw.extend(chunk)
    try:
        body = json.loads(raw)
        if not isinstance(body, dict) or set(body) - {"model", "messages", "tools", "tool_choice"}:
            raise ValueError
        if body.get("model") != model:
            return error(404, "model_not_found")
        messages = body["messages"]
        if not isinstance(messages, list) or not 1 <= len(messages) <= 64:
            raise ValueError
        for message in messages:
            if not isinstance(message, dict) or set(message) - {
                "role", "content", "tool_calls", "tool_call_id", "refusal", "annotations"
            }:
                raise ValueError
            if message["role"] not in ("system", "user", "assistant", "tool"):
                raise ValueError
            if not isinstance(message.get("content"), str) and not (
                message["role"] == "assistant" and message.get("content") is None
            ):
                raise ValueError
            if "annotations" in message:
                del message["annotations"]
        tools = body.get("tools", [])
        if not isinstance(tools, list) or len(tools) > 48:
            raise ValueError
        if any(not isinstance(tool, dict) or tool.get("type") != "function" for tool in tools):
            raise ValueError
        if body.get("tool_choice", "auto") != "auto":
            raise ValueError
        payload = {"model": model, "messages": messages, "max_completion_tokens": 1200, "store": False}
        if tools:
            payload.update(tools=tools, tool_choice="auto")
        # Reject malformed Unicode and non-finite numbers before forwarding.
        json.dumps(payload, allow_nan=False, ensure_ascii=False).encode()
        return payload
    except (ValueError, KeyError, TypeError, RecursionError):
        return error(400, "invalid_request")


async def chat(request: Request):
    cfg = request.app.state.settings
    store = request.app.state.store
    who = authorize(request, cfg.chat_keys)
    if not who:
        return error(401, "device_unauthorized")
    if not store.charge([("chat:" + who, 60, 18)]):
        return error(429, "rate_limit")
    payload = await chat_payload(request, cfg.model)
    if isinstance(payload, Response):
        return payload
    if not store.charge([("daily:" + who, DAY, cfg.quota), ("global", DAY, 5000)]):
        return error(429, "rate_limit")
    try:
        async with asyncio.timeout(32), request.app.state.client.stream(
            "POST", OPENAI_URL, json=payload, timeout=30,
            headers={"Authorization": "Bearer " + cfg.openai},
        ) as response:
            if response.status_code == 429:
                return error(429, "rate_limit")
            if response.status_code == 400:
                return error(400, "provider_rejected")
            if response.status_code == 404:
                return error(404, "model_not_found")
            obj = await read_json(response, 512000)
            message = obj["choices"][0]["message"]
            if not isinstance(message, dict) or message.get("role") != "assistant":
                raise ValueError
            # Keep only fields consumed by the Android client.
            public = {k: message[k] for k in ("role", "content", "tool_calls") if k in message}
            return JSONResponse({"choices": [{"message": public}]}, headers=PRIVATE)
    except Exception:
        # Never pass provider errors, headers, request text, or raw exception messages through.
        return error(502, "provider_unavailable")


async def health(request: Request):
    return JSONResponse({"status": "ok"}, headers=PRIVATE)


def create_app(settings: Settings | None = None, transport=None, scheduled=True):
    cfg = settings or Settings.load()

    @asynccontextmanager
    async def lifespan(app):
        store = Store(cfg.path)
        app.state.store = store
        app.state.settings = cfg
        try:
            async with httpx.AsyncClient(
                follow_redirects=False, trust_env=False, transport=transport,
                headers={"Accept": "application/json", "Accept-Encoding": "identity"},
            ) as client:
                app.state.client = client
                catalog = Catalog(store, client, cfg.tmdb, cfg.pages)
                app.state.catalog = catalog
                task = asyncio.create_task(catalog.schedule(cfg.countries)) if scheduled and cfg.tmdb else None
                try:
                    yield
                finally:
                    if task:
                        task.cancel()
                        await asyncio.gather(task, return_exceptions=True)
                    await catalog.stop()
        finally:
            store.close()

    return Starlette(routes=[
        Route("/healthz", health, methods=["GET"]),
        Route("/v1/catalog", get_catalog, methods=["GET"]),
        Route("/v1/chat/completions", chat, methods=["POST"]),
    ], lifespan=lifespan)
