# Project Drishti · Any data. Any domain. One grammar.
#
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
# All rights reserved.
#
# PROPRIETARY AND CONFIDENTIAL.
#
# This file is the confidential and proprietary property of Ashutosh Sinha.
# Unauthorised copying, use, modification, distribution or disclosure of this
# file, via any medium, is strictly prohibited except with the express prior
# written permission of the copyright holder.
#
# See the LICENSE file in the root of this repository for the full terms.

"""The console edge of GenUI code panels (GenUI L3 contract 1.0, section 4.6). The browser talks to the console, never to the server, so the
console carries two things for the code sandbox on the one listener it already has:

1. **The sandbox host filter** (:class:`SandboxHost`, pure ASGI, outermost: before every other middleware). A request whose ``Host`` is the
   sandbox origin's is answered only by the frame route: ``GET /frame/v1/<token>``, forwarded to the server with **no identity** and the facts
   the console saw (``X-Drishti-Frame-Site``, ``-Dest``, ``-Cookie: 0|1``, ``-Auth: 0|1``); the server's status, body and the headers of 4.4 go
   back exactly, and nothing is added: no console policy, no ``Set-Cookie``, no cache or change cookie. Any other path or method there is
   ``404 FRAME-404``; a frame request without ``Sec-Fetch-Site: cross-site`` and ``Sec-Fetch-Dest: iframe``, or with a cookie or an
   authorisation header, is ``403 FRAME-403`` whatever the server says (the server checks the same facts again and audits). The console
   host answers ``404`` to ``/frame/``.
2. **The page policy**: ``frame-src 'self' <sandbox origin>/frame/`` only while the server's ``status`` is ok; nothing else of the policy changes.

The sandbox origin is learned from the server's ``GET /genui/sandbox/status`` (asked as the console's service identity, kept a minute, never per
person). Until the first answer the sandbox host is not known, so the filter cannot tell it from the console's: every request is then answered
``503``, never handed to the console, whose pages, workers and module files the sandbox host must never serve. A browser opening a page
gets, with that 503, one fixed waiting page of this module (no script, no file, no identity, reloading itself), so a console started before
its server still says so in words. The first request asks at once (at most three seconds). The status is known once the server answered it, or answered that it has no such route (``404``:
GenUI off, no sandbox); a console with no server to ask is itself. A later failure keeps the last answer. The launcher's stop is always passed.
The session cookie is host-only (no ``Domain``), so a request on that host never carries the console's session either way. The four person
routes are in ``routes/sandbox_routes.py``."""
from __future__ import annotations

import asyncio
import logging
import re
import time
from urllib.parse import urlsplit

log = logging.getLogger(__name__)

#: seconds the server's status is kept
TTL = 60.0
#: seconds before a failed status question is asked again
RETRY = 10.0
FRAME = re.compile(r"^/frame/v1/((?=.{3,1024}$)[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+)$")   # the token's shape: payload.signature, base64url, no ".."
#: the headers of a served frame (contract 4.4): only these are relayed
RELAYED = ("content-type", "cache-control", "referrer-policy", "x-content-type-options", "cross-origin-opener-policy", "permissions-policy",
           "content-security-policy")
_DEFAULT_PORT = {"https": "443", "http": "80"}


def host_of(origin: str) -> str:
    """``host[:port]`` of an origin as a ``Host`` header names it (the scheme's default port left out), lower case; "" for no origin."""
    parts = urlsplit(origin or "")
    if not parts.scheme or not parts.hostname:
        return ""
    host = parts.hostname.lower()
    if ":" in host:
        host = f"[{host}]"
    port = str(parts.port) if parts.port else ""
    return host if not port or port in _DEFAULT_PORT.values() else f"{host}:{port}"


def _host_header(raw: str, scheme: str = "") -> str:
    """The ``Host`` header as :func:`host_of` writes a host: lower case, a default port (80, 443) left out."""
    raw = (raw or "").strip().lower()
    for p in ("443", "80"):
        if raw.endswith(":" + p):
            return raw[: -len(p) - 1]
    return raw


def known(app) -> bool:
    """Whether the sandbox host is known (an answer, a definite "no such route", a pinned status, or no server to ask)."""
    state = getattr(app.state, "sandbox_status", None) or {}
    if state.get("known") or state.get("pinned"):
        return True
    backend = getattr(app.state, "backend", None)
    return getattr(backend, "sandbox_status", None) is None or getattr(app.state, "auth", None) is None


def status_of(app) -> dict:
    """The server's last ``status`` answer (``{}`` before the first)."""
    got = getattr(app.state, "sandbox_status", None) or {}
    return got.get("answer") or {}


def page_csp(app, policy: str) -> str:
    """The console page's policy with the sandbox's frames allowed while the server's status is ok; otherwise the policy as it is."""
    st = status_of(app)
    origin = str(st.get("origin") or "")
    if st.get("ok") is True and host_of(origin) and re.fullmatch(r"https?://[A-Za-z0-9.\-\[\]:]+", origin):
        return policy.replace("frame-src 'self'", f"frame-src 'self' {origin}/frame/", 1)
    return policy


async def refresh(app, wait: bool = False) -> None:
    """Asks the server for the sandbox status when the kept answer is older than :data:`TTL` (a failure: again after :data:`RETRY`). In the
    background unless ``wait``: a request never waits for it."""
    state = getattr(app.state, "sandbox_status", None) or {}
    now = time.monotonic()
    if state.get("pinned") or now < state.get("next", 0.0) or state.get("asking"):
        return
    backend = getattr(app.state, "backend", None)
    ask = getattr(backend, "sandbox_status", None) if backend is not None else None
    auth = getattr(app.state, "auth", None)
    if ask is None or auth is None:
        return
    state = {**state, "asking": True}
    app.state.sandbox_status = state

    async def run():
        answer, ok, was = state.get("answer") or {}, False, bool(state.get("known"))
        try:
            got = await asyncio.wait_for(ask(auth.service()), 3)
            if isinstance(got, dict) and isinstance(got.get("origin"), str):
                answer, ok = got, True
        except Exception as e:  # noqa: BLE001 - the server is not up yet or has no sandbox route: no sandbox host, no frames
            if getattr(e, "status", None) == 404:      # no such route on the server: known, and there is no sandbox
                answer, ok = {}, True
            log.debug("sandbox status not known: %s", e)
        app.state.sandbox_status = {"answer": answer, "next": time.monotonic() + (TTL if ok else RETRY), "asking": False, "known": was or ok}

    if wait:
        await run()
    else:
        task = asyncio.ensure_future(run())
        app.state.sandbox_status_task = task       # kept, so it is not collected


async def learn(app) -> None:
    """The server has just answered the watch (core/backend_watch.py): a process that does not know the status yet asks now, so every worker of
    the console learns it while the server is there, not only one that a request reaches (one that never learnt it would answer
    ``SANDBOX-503`` where the others say the server is unreachable, once the server is gone)."""
    if known(app):
        return
    state = getattr(app.state, "sandbox_status", None) or {}
    app.state.sandbox_status = {**state, "next": 0.0}
    await refresh(app, wait=True)


def _plain(status: int, code: str) -> list:   # noqa: ARG001 - the same three headers for every refusal
    return [(b"content-type", b"text/plain; charset=utf-8"), (b"cache-control", b"no-store"), (b"x-content-type-options", b"nosniff")]


async def _answer(send, status: int, headers: list, body: bytes) -> None:
    await send({"type": "http.response.start", "status": status, "headers": headers + [(b"content-length", str(len(body)).encode())]})
    await send({"type": "http.response.body", "body": body})


# Paths answered while the server's status is not known yet: stopping the console, and its liveness (a supervisor that reads /healthz
# must not restart a console that is only waiting for its server). Readiness (/readyz) waits like every page.
UNKNOWN_PASSES = frozenset({"/launcher/stop", "/healthz"})


#: what a browser shows while the status is unknown: fixed text and style only (nothing of the console's), the server banner's words and marks
#: (``data-server-watch``, ``sw-retry``); it reloads itself, so the page asked for opens once the server answers
WAITING_PAGE = b"""<!doctype html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
<meta http-equiv="refresh" content="3"><title>Waiting for the server</title>
<style>body{margin:0;font:16px/1.5 system-ui,sans-serif;background:#10172a;color:#e8ecf5}main{padding:24px 16px;text-align:center}
.sw-retry{display:inline-block;box-sizing:border-box;min-height:44px;padding:10px 20px;border:1px solid currentColor;border-radius:22px;color:inherit;text-decoration:none}</style></head>
<body><main data-server-watch role="status"><p>Server not reachable \xe2\x80\x94 retrying\xe2\x80\xa6</p><p>The console is waiting: the server is unreachable.
This page opens by itself when it answers.</p><a class="sw-retry" href="">Retry now</a></main></body></html>
"""
_WAITING_HEADERS = [(b"content-type", b"text/html; charset=utf-8"), (b"cache-control", b"no-store"), (b"x-content-type-options", b"nosniff"),
                    (b"content-security-policy", b"default-src 'none'; style-src 'unsafe-inline'; frame-ancestors 'none'")]


def _wants_page(scope) -> bool:
    """A browser opening a page (GET that accepts HTML, outside the frame route): it can be told in words."""
    accept = next((v for k, v in scope.get("headers") or [] if k.lower() == b"accept"), b"")
    return scope.get("method") == "GET" and b"text/html" in accept and not scope.get("path", "").startswith("/frame")


class SandboxHost:
    """Pure ASGI, outermost (section 1 of this module's text)."""

    def __init__(self, app, owner=None):
        self.app = app
        self.owner = owner            # the FastAPI app whose state holds the status (set by create_app)

    async def __call__(self, scope, receive, send):
        if scope["type"] not in ("http", "websocket"):
            return await self.app(scope, receive, send)
        owner = self.owner if self.owner is not None else scope.get("app")
        path = scope.get("path", "")
        if not known(owner):
            await refresh(owner, wait=True)              # the first request asks at once; while it stays unknown, nothing is the console's
            if not known(owner) and path not in UNKNOWN_PASSES:
                if scope["type"] == "websocket":
                    await send({"type": "websocket.close", "code": 1013})
                    return
                if _wants_page(scope):
                    return await _answer(send, 503, _WAITING_HEADERS, WAITING_PAGE)
                return await _answer(send, 503, _plain(503, "SANDBOX-503"), b"SANDBOX-503: the console is waiting for the server")
        else:
            await refresh(owner)
        headers = {k.decode("latin-1").lower(): v.decode("latin-1") for k, v in scope.get("headers") or []}
        sandbox = host_of(str(status_of(owner).get("origin") or ""))
        host = _host_header(headers.get("host", ""), scope.get("scheme", "http"))
        if sandbox and host == sandbox:
            if scope["type"] == "websocket":
                await send({"type": "websocket.close", "code": 1008})
                return
            m = FRAME.match(path)
            if scope.get("method") != "GET" or m is None or scope.get("query_string"):
                return await _answer(send, 404, _plain(404, "FRAME-404"), b"FRAME-404")
            return await self._frame(owner, send, m.group(1), headers)
        if scope["type"] == "http" and (path == "/frame" or path.startswith("/frame/")):
            return await _answer(send, 404, _plain(404, "FRAME-404"), b"Not found")
        return await self.app(scope, receive, send)

    async def _frame(self, owner, send, token: str, headers: dict) -> None:
        site, dest = headers.get("sec-fetch-site", ""), headers.get("sec-fetch-dest", "")
        cookie, auth = "cookie" in headers, "authorization" in headers
        mine_ok = site == "cross-site" and dest == "iframe" and not cookie and not auth
        facts = {"X-Drishti-Frame-Site": site[:40], "X-Drishti-Frame-Dest": dest[:40], "X-Drishti-Frame-Cookie": "1" if cookie else "0",
                 "X-Drishti-Frame-Auth": "1" if auth else "0"}
        backend = getattr(owner.state, "backend", None)
        fetch = getattr(backend, "sandbox_frame", None) if backend is not None else None
        try:
            if fetch is None:
                raise RuntimeError("no server")
            status, got_headers, body = await fetch(token, facts)
        except Exception as e:  # noqa: BLE001 - the server could not be asked: the frame is refused as unavailable
            log.debug("sandbox frame not served: %s", e)
            return await _answer(send, 503, _plain(503, "FRAME-503"), b"FRAME-503")
        if not mine_ok:
            return await _answer(send, 403, _plain(403, "FRAME-403"), b"FRAME-403")
        relayed = [(k.encode("latin-1"), v.encode("latin-1")) for k, v in got_headers if k.lower() in RELAYED]
        await _answer(send, int(status), relayed, body)
