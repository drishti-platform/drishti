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



"""Browser analytics for previews (core/browser_analytics.py): the host-set options a page hands ``AnalyticsRunner``, and the two desktop
routes the analytics worker reaches (its policy's one path past /static/, ``/api/v1/desktop/``), forwarded to the server as the signed-in
person. 404 while the console's ``elements.analytics.enabled`` is off, for a request with no signed-in person, and while the server's desktop
switch is off (its policy answers 404); the worker's address answers 404 the same way while the console's switch is off (core/app.py). Every
figure the runner answers is a preview: the server computes risk."""
from __future__ import annotations

import json
import logging

from fastapi import APIRouter, Request
from fastapi.responses import JSONResponse, PlainTextResponse, StreamingResponse
from starlette.background import BackgroundTask

from core import base_path
from core import browser_analytics as ba
from core.backend import DESKTOP_SURFACE, BackendError
from core.csrf import BodyError, json_body

router = APIRouter(include_in_schema=False)
log = logging.getLogger(__name__)
NO_STORE = {"Cache-Control": "private, no-store"}


def _off() -> PlainTextResponse:
    return PlainTextResponse("Not found", status_code=404, headers={"Cache-Control": "no-store"})


@router.get("/api/elements/analytics")
async def analytics_options(request: Request):
    """The runner's host-set options: ``workerUrl`` (empty while the pinned Elements has no drishti-analytics: the runner says unavailable),
    ``kernel`` (address and SHA-256; null while the vendored file and its hash file disagree), ``functions`` (empty for now: a module's
    ``browser.wasm`` rows are read and checked, but no route serves their files yet, so none is offered), ``policy`` (the server's caps and sources for this person) and ``preview: true``. Asked
    of the server per request and kept nowhere (session isolation)."""
    st = request.app.state
    who = getattr(request.state, "identity", None)
    if not getattr(st, "analytics_enabled", False) or who is None:
        return _off()
    try:
        policy = ba.policy_of(await st.backend.desktop_policy(who))
    except BackendError as e:
        if e.status == 404:                                  # the server's switch is off, or the capability is not installed
            return _off()
        return JSONResponse({"error": "The server's desktop policy could not be read; the analytics preview is unavailable for now",
                             "code": e.code}, status_code=503, headers=NO_STORE)
    if policy is None:
        return _off()
    base = base_path.of(request)                             # every address under the console's URL sub-path behind a proxy (core/base_path.py)
    kernel = st.analytics_kernel
    sha = kernel.sha256()
    functions: list[dict] = []                               # module browser.wasm files: offered once a route serves them, not before
    return JSONResponse({"workerUrl": base_path.prefixed(base, ba.worker_url()) if kernel.worker() and sha else "",
                         "kernel": {"url": base_path.prefixed(base, ba.kernel_url()), "sha256": sha} if sha else None,
                         "functions": functions, "policy": policy, "preview": True}, headers=NO_STORE)


#: the most bytes an ask may hold (a source, a scope and column names): more is refused before the server is asked
ASK_LIMIT = 64 * 1024
#: the answer headers passed on from the server's desktop routes; nothing else of the server's answer reaches the worker
PASSED = ("content-type", "content-length", "x-content-type-options", "cross-origin-resource-policy")


@router.post("/api/v1/desktop/{route}")
async def desktop_forward(request: Request, route: str):
    """The analytics worker's two asks, ``estimates`` and ``grants``, forwarded to the server as the signed-in person (the server checks the
    rights, masks, row rules, the steward's list, the caps and writes the audit line; nothing is decided here). The answer, a JSON estimate or
    one Arrow stream, is streamed back as the server sent it, never held whole and never compressed: the server sends it identity-encoded with
    its exact length and ``no-store``, and ``no-transform`` keeps the console's own compression off it. The policy (``GET``) is not forwarded:
    the page gets its part through ``/api/elements/analytics``."""
    st = request.app.state
    who = getattr(request.state, "identity", None)
    if not getattr(st, "analytics_enabled", False) or who is None or route not in ("estimates", "grants"):
        return _off()
    try:
        ask = await json_body(request, limit=ASK_LIMIT)
    except BodyError as e:
        return JSONResponse({"code": e.code, "detail": e.detail}, status_code=e.status, headers=NO_STORE)
    try:
        upstream = await st.backend.open_stream("POST", f"/desktop/{route}", who, content=json.dumps(ask).encode("utf-8"),
                                                headers={**DESKTOP_SURFACE, "Content-Type": "application/json", "Accept-Encoding": "identity"},
                                                read_timeout=600.0)
    except BackendError as e:
        headers = dict(NO_STORE, **({"Retry-After": e.retry_after} if e.retry_after else {}))
        if e.status >= 500 and not str(e.code or "").startswith("DSK-"):
            # not one of the desktop routes' own answers (an unreachable server, a proxy, a crash): fixed words, nothing of the cause
            log.warning("desktop %s: the server could not answer (%s %s)", route, e.status, e.code)
            return JSONResponse({"code": e.code, "detail": "The server could not answer the desktop ask; try again in a moment"},
                                status_code=503 if e.status in (502, 504) else e.status, headers=headers)
        return JSONResponse({"code": e.code, "detail": e.detail, **({"title": e.extra["title"]} if isinstance(e.extra.get("title"), str) else {})},
                            status_code=e.status, headers=headers)
    headers = {k: v for k, v in upstream.headers.items() if k.lower() in PASSED}
    if upstream.headers.get("content-encoding", "identity").lower() != "identity":
        headers.pop("content-length", None)                  # raw bytes below are the encoded ones: the length is not theirs to tell
        headers["Content-Encoding"] = upstream.headers["content-encoding"]
    headers["Cache-Control"] = "private, no-store, no-transform"
    return StreamingResponse(upstream.aiter_raw(), status_code=upstream.status_code, headers=headers, background=BackgroundTask(upstream.aclose))
