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

"""The four calls of GenUI code panels on the console origin (GenUI L3 contract 1.0, sections 4.1 and 4.6): the sandbox host library
(``DrishtiSandbox``, ``apiBase`` ``/api/genui/sandbox``) asks them, the console forwards each one unchanged to the server **as the person**,
like every other console call, and passes the server's answer back. Nothing is decided here but the edge's own rules: a POST must come from a
page of this console (``Sec-Fetch-Site`` absent or ``same-origin``, and an ``Origin`` that names this console), as JSON of at most 1 MB; on
``mount`` the page's own origin travels as ``X-Drishti-Page-Origin``, which the server checks against its list. Every answer is HTTP 200 with
``ok`` except 401 (no session), 413 (over 1 MB) and 429 (rate). The frame document is not here: it is served on the sandbox host only
(core/sandbox_edge.py)."""
from __future__ import annotations

from urllib.parse import urlsplit

from fastapi import APIRouter, Request
from fastapi.responses import JSONResponse

from core.backend import BackendError
from core.csrf import BodyError, json_body
from routes.common import ident

router = APIRouter(include_in_schema=False)

BASE = "/api/genui/sandbox"
MAX = 1_048_576
NO_STORE = {"Cache-Control": "no-store"}
CONTRACT = "1.0"


def _refusal(code: str, error: str, status: int = 200) -> JSONResponse:
    return JSONResponse({"ok": False, "code": code, "error": error[:200]}, status_code=status, headers=NO_STORE)


def _origin(url: str) -> str:
    parts = urlsplit(url or "")
    return f"{parts.scheme}://{parts.netloc}".lower() if parts.scheme and parts.netloc else ""


def page_origin(request: Request) -> str | None:
    """The calling page's origin when it is this console (``Origin`` naming the request's host, or one of ``auth.allowed_origins``), else None."""
    site = request.headers.get("sec-fetch-site")
    if site is not None and site != "same-origin":
        return None
    sent = _origin(request.headers.get("origin") or "")
    if not sent:
        return None
    host = (request.headers.get("host") or "").lower()
    allowed = getattr(request.app.state, "sandbox_allowed_origins", None)
    if allowed is None:
        raw = request.app.state.settings.get("auth.allowed_origins") if hasattr(request.app.state, "settings") else None
        allowed = frozenset(_origin(a.strip()) for a in (raw.split(",") if isinstance(raw, str) else raw or ()) if a and str(a).strip())
        request.app.state.sandbox_allowed_origins = allowed
    return sent if urlsplit(sent).netloc == host or sent in allowed else None


def _passed(e: BackendError) -> JSONResponse:
    """The server's refusal as it came: 401, 413 and 429 keep their status; the body is the contract's refusal."""
    status = e.status if e.status in (401, 413, 429) else 200
    code = str(e.code or "")
    if not code.startswith(("BR-", "SBX-", "HOST-", "REN-", "FRAME-")):
        code = {401: "BR-401", 413: "BR-413", 429: "BR-429"}.get(e.status, "SBX-109")
    headers = dict(NO_STORE)
    if e.retry_after:
        headers["Retry-After"] = str(e.retry_after)
    return JSONResponse({"ok": False, "code": code, "error": str((e.extra or {}).get("error") or e.detail or code)[:200]}, status_code=status, headers=headers)


@router.get(BASE + "/status")
async def status(request: Request):
    """The server's ``statusAnswer`` as the person; one the console could not get says so (``SBX-109``) in the same shape."""
    try:
        got = await request.app.state.backend._send("GET", "/genui/sandbox/status", ident(request))
    except BackendError as e:
        if e.status == 401:
            return _passed(e)
        got = None
    if not isinstance(got, dict):
        return JSONResponse({"ok": False, "code": "SBX-109", "reason": "the server could not be asked", "contract": CONTRACT, "origin": "", "browsers": []},
                            headers=NO_STORE)
    return JSONResponse(got, headers=NO_STORE)


async def _forward(request: Request, path: str, mount: bool = False):
    origin = page_origin(request)
    if origin is None:
        return _refusal("BR-403", "not the console origin")
    try:
        body = await json_body(request, limit=MAX)
    except BodyError as e:
        return _refusal("BR-413", "the body is over 1 MB", 413) if e.status == 413 else _refusal("BR-400", "the body is not a JSON object")
    headers = {"X-Drishti-Page-Origin": origin} if mount else {}
    try:
        got = await request.app.state.backend._send("POST", path, ident(request), json=body, headers=headers)
    except BackendError as e:
        return _passed(e)
    if not isinstance(got, dict):
        return _refusal("SBX-109", "the server could not be asked")
    return JSONResponse(got, headers=NO_STORE)


@router.post(BASE + "/mount")
async def mount(request: Request):
    return await _forward(request, "/genui/sandbox/mount", mount=True)


@router.post(BASE + "/bridge")
async def bridge(request: Request):
    return await _forward(request, "/genui/sandbox/bridge")


@router.post(BASE + "/confirm")
async def confirm(request: Request):
    return await _forward(request, "/genui/sandbox/confirm")
