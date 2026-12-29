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

"""Your Home, the console's side (docs/architecture/ROLE_HOME_SUTRAS.md): ``/home`` is the one Home page of everyone signed in. The server decides which
Homes the person is offered (their role, the modules on, the active mnemonics), binds the Home's Sutra over the home tables *as the person* (row rules
and masks applied there) and keeps the person's own state of it (pins, hidden and moved panels, snoozes, the visit, the start Home and, for an
administrator, "View as"); this passes the document it composed to the page and the person's actions back. No figure is computed here and no panel is
drawn here: the page hands the ViewModel to the Drishti Elements painter (drishti-views). Nothing per person is kept in this process."""
from __future__ import annotations

import json
import re

from urllib.parse import quote

from fastapi import APIRouter, Request
from fastapi.responses import JSONResponse, RedirectResponse

from core.backend import BackendError
from core.csrf import BodyError, json_body
from routes.common import ident, render
from routes.module_word_routes import not_entitled

router = APIRouter(include_in_schema=False)


async def _send(request: Request, method: str, path: str, **kw):
    return await request.app.state.backend._send(method, path, ident(request), **kw)


MODULE_ID = re.compile(r"^[a-z0-9][a-z0-9_]{0,63}$")    # the kernel's ModuleIds rule (one mirror: core/module_api._PREFIX)


def _lens_home(request: Request, named: str = "") -> dict:
    """What the server needs to pick the Home: ``home``, the Home the page names (``/home/<id>``: a module's landing; ``?home=<id>`` on the page's
    own actions), shown whatever the person's start Home or an administrator's "View as" is (and refused when it is not offered); ``lens``, the
    Home the person's lens opens (``home.home`` of the lens's file), the default start for a person who has not chosen one of their own."""
    from routes.edition_routes import edition_of
    params = {}
    name = (named or request.query_params.get("home") or "").strip()
    if name:
        params["home"] = name
    lens = (edition_of(request).home_name or "").strip()
    if lens:
        params["lens"] = lens
    return {"params": params} if params else {}


def _failed(e: BackendError) -> JSONResponse:
    return JSONResponse({"code": e.code, "detail": e.detail}, status_code=e.status if 400 <= (e.status or 0) < 600 else 502)


@router.get("/home")
async def home(request: Request):
    """The person's Home: the page is a shell; the first paint's ViewModel rides in it (one read, no flash of an empty page). A person who is
    offered no Home goes to the public landing."""
    return await _page(request)


@router.get("/home" + "/{home_id}")
async def home_of(request: Request, home_id: str):
    """One Home by id (a module's landing is ``home:<id>``, published as ``/home`` and the id): the same page, the server offering it only when the
    person may have it. The page's own actions carry the id (``?home=``), so they change this Home."""
    return await _page(request, home_id)


async def module_refusal(request: Request, module: str):
    """A module's Home that the server did not give: when the id is a module, the person is told why in the server's own words (the word ``MODULE <id>``,
    one source for them): a module that is yours but not active for you opens My modules with its Activate bar, one that is not yours (not entitled,
    or unknown: the server says nothing more) is the gate's one sentence on the command line. None when the id is no module's, so the old redirect stays."""
    from routes.module_word_routes import answer_redirect
    if not MODULE_ID.match(module):      # a GET never builds a word from raw input: "market_data OFF" would be a state change (gate G-BC M1)
        return None
    try:
        answer = await request.app.state.backend.module_word(f"MODULE {module}", ident(request))
    except BackendError:
        return None
    if not isinstance(answer, dict) or answer.get("kind") not in ("refused", "landing") or (answer["kind"] == "landing" and not answer.get("bar")):
        return None
    if answer["kind"] == "refused":                           # not entitled, or no such module: told nothing more (the gate's words, DRS-1027)
        return RedirectResponse(f"/t?error={quote(not_entitled(module))}", status_code=303)
    return answer_redirect(request, answer)


async def _page(request: Request, home_id: str = ""):
    try:
        got = await _send(request, "GET", "/homes/view", **_lens_home(request, home_id))
    except BackendError as e:
        if e.status in (403, 404):
            if home_id and (said := await module_refusal(request, home_id)) is not None:
                return said
            return RedirectResponse("/?home=none", status_code=303)   # the product's Home ("?home=none": "/" sends a signed-in person to /home)
        # the server refused the Home (a Sutra that does not compile, a table that failed): the page says why, never a blank 500
        return render(request, "role_home.html", home={"title": "Home"}, layout="calm", failure={"code": e.code, "detail": e.detail},
                      status_code=e.status if 400 <= (e.status or 0) < 600 else 502)
    lay = (got.get("view") or {}).get("layout") or {}
    cols = lay.get("columns") or []
    layout = "dense" if lay.get("density") == "compact" else "cockpit" if len(cols) >= 12 else "calm"   # dense: a templated Home, the whole width
    return render(request, "role_home.html", home=got, layout=layout, data_json=json.dumps(got))


@router.get("/api/home/view")
async def view(request: Request):
    try:
        return JSONResponse(await _send(request, "GET", "/homes/view", **_lens_home(request)), headers={"Cache-Control": "no-store"})
    except BackendError as e:
        return _failed(e)


@router.post("/api/home/state")
async def state(request: Request):
    """One change to the person's own Home (pin, unpin, hide, show, up, down, snooze, reset, visited, viewas); the server checks it (View as is an
    administrator's) and answers the Home as it now is."""
    try:
        body = await json_body(request, limit=4096)
    except BodyError as e:
        return JSONResponse({"code": "DRS-5001", "detail": str(e)}, status_code=400)
    try:
        got = await _send(request, "POST", "/homes/state", json={"action": str(body.get("action") or ""), "panel": str(body.get("panel") or ""),
                                                                  "keys": [str(k) for k in body.get("keys") or [] if isinstance(k, str)][:20]},
                          **_lens_home(request))
    except BackendError as e:
        return _failed(e)
    return JSONResponse(got, headers={"Cache-Control": "no-store"})


@router.put("/api/home/me")
async def choose(request: Request):
    """The person's own start Home (their setting ``home``); the server refuses a Home they are not offered."""
    try:
        body = await json_body(request, limit=1024)
    except BodyError as e:
        return JSONResponse({"code": "DRS-5001", "detail": str(e)}, status_code=400)
    try:
        got = await _send(request, "PUT", "/homes/me", json={"home": str(body.get("home") or "")})
    except BackendError as e:
        return _failed(e)
    return JSONResponse(got or {})
