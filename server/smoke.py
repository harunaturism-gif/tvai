"""Loopback HTTP test. Chooses an ephemeral port, no real keys or upstream calls."""
import asyncio
from pathlib import Path
import secrets
import socket
from tempfile import TemporaryDirectory

import httpx
import uvicorn

from device import digest
from service import Settings, create_app


async def run():
    token = secrets.token_urlsafe(32)
    with TemporaryDirectory() as d, socket.socket() as sock:
        cfg = Settings.load({
            "AITV_DB": str(Path(d) / "smoke.sqlite3"),
            "OPENAI_API_KEY": secrets.token_hex(16),
            "AITV_CHAT_TOKENS": digest(token),
        })
        def unexpected(*_):
            raise AssertionError("Unexpected provider call")

        app = create_app(cfg, transport=httpx.MockTransport(unexpected))
        sock.bind(("127.0.0.1", 0))
        port = sock.getsockname()[1]
        server = uvicorn.Server(uvicorn.Config(app, access_log=False, ws="none", log_level="error"))
        task = asyncio.create_task(server.serve(sockets=[sock]))
        try:
            async with asyncio.timeout(6):
                while not server.started and not task.done():
                    await asyncio.sleep(.01)
            async with httpx.AsyncClient(base_url=f"http://127.0.0.1:{port}", trust_env=False) as c:
                health = await c.get("/healthz")
                catalog = await c.get("/v1/catalog?country=BR")
                chat = await c.post("/v1/chat/completions", json={})
                invalid = await c.post(
                    "/v1/chat/completions",
                    headers={"Authorization": "Bearer " + token},
                    json={"model": "unavailable"},
                )
                codes = [r.status_code for r in (health, catalog, chat, invalid)]
                if codes != [200, 401, 401, 404]:
                    raise RuntimeError(f"Unexpected HTTP codes {codes}")
                print(f"Uvicorn localhost:{port} health, no-token catalog, no-token chat, wrong model: {codes}")
        finally:
            server.should_exit = True
            await asyncio.wait_for(task, timeout=5)
        print("Uvicorn stopped.")


if __name__ == "__main__":
    asyncio.run(run())
