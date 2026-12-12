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
"""My data (``/data/mine``; docs/guides/DATA_GUIDE.md "Declared tables", USER_GUIDE.md "My data"; i10b u1): the person's declared tables (personal ones, and
the shared ones they may read) with a refresh that says the drift in words and a delete, and the one Add data drawer (static/js/drishti_adddata.js:
pick a root and a file, inspect and adjust the types, name it, confirm) that the Rupaka designer's Fields pane opens too. The console adds the page
and a same-origin pass-through of the server's preview endpoints (``/api/v1/sources`` and ``/api/v1/tables/external``, an allow-list of their
paths); the server decides every permission and says every refusal in words, and nothing is kept here per person.
"""
from __future__ import annotations

import re

from fastapi import APIRouter, Request
from fastapi.responses import JSONResponse

from core.backend import BackendError
from core.csrf import BodyError, json_body
from routes.common import ident, render

router = APIRouter(include_in_schema=False)

NO_STORE = {"Cache-Control": "no-store"}
_NAME = re.compile(r"^[A-Za-z0-9_][A-Za-z0-9_.-]{0,79}$")
#: A declaration is a few lines of configuration.
LIMIT = 64 * 1024
#: The server's paths the page may call: key = the console path below /data/mine/api/, value = (method, server path template, the query it may pass on).
FIXED = {("GET", "roots"): "/sources/roots", ("POST", "inspect"): "/sources/inspect", ("GET", "tables"): "/tables/external", ("POST", "tables"): "/tables/external"}
ONE = {"preview": ("GET", "/preview"), "refresh": ("POST", "/refresh"), "": ("DELETE", "")}
PARAMS = ("scope", "rows", "accept")


def _problem(e: BackendError) -> JSONResponse:
    return JSONResponse({"code": e.code, "detail": e.detail}, status_code=e.status if 400 <= (e.status or 0) < 600 else 502, headers=NO_STORE)


def target(method: str, path: str) -> str | None:
    """The server path a call goes to, or None when it is not one the page may make."""
    if (method, path) in FIXED:
        return FIXED[(method, path)]
    parts = path.split("/")
    if parts[0] != "tables" or len(parts) not in (2, 3) or not _NAME.match(parts[1]):
        return None
    action = parts[2] if len(parts) == 3 else ""
    want = ONE.get(action)
    return None if want is None or want[0] != method else "/tables/external/" + parts[1] + want[1]


@router.get("/data/mine")
async def page(request: Request):
    """The page: the list is drawn by static/js/drishti_mydata.js from the server's answer; this carries no data."""
    me = ident(request)
    return render(request, "data/mine.html", screen="mydata", is_admin=bool(getattr(me, "admin", False)))


@router.api_route("/data/mine/api/{path:path}", methods=["GET", "POST", "DELETE"])
async def api(request: Request, path: str):
    """The preview endpoints as the signed-in person: the server decides what they may see and change, every time."""
    to = target(request.method, path)
    if to is None:
        return JSONResponse({"code": "DRS-9003", "detail": f"no call {request.method} {path}"}, status_code=404, headers=NO_STORE)
    kw: dict = {"timeout": 60.0}
    q = {k: v for k, v in request.query_params.items() if k in PARAMS and v}
    if q:
        kw["params"] = q
    if request.method == "POST" and not to.endswith("/refresh"):
        try:
            kw["json"] = await json_body(request, limit=LIMIT)
        except BodyError as e:
            return JSONResponse({"code": e.code, "detail": e.detail}, status_code=e.status, headers=NO_STORE)
    try:
        got = await request.app.state.backend._send(request.method, to, ident(request), **kw)
    except BackendError as e:
        return _problem(e)
    return JSONResponse(got if got is not None else {}, headers=NO_STORE)
