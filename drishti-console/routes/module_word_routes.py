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

"""The module model in the console (docs/architecture/KERNEL_AND_MODULES.md, i9f module model): the word ``MODULE``, My modules, a module's
command catalogue, and the landing addresses the server publishes (a Home by its id, ``/view/<kind>``, ``/m/<id>/<path>``).

Only ``MODULE``, ``MODULE <id>`` and ``MODULE <id> COMMANDS`` are wired. ``MODULE <id> ON|OFF`` stores a preference nothing reads until the
activation policy (MM11) is built, so the console says it is not available on this server yet and does not call the word. Nothing about a
person is kept here: every answer is the server's, asked as the person."""
from __future__ import annotations

from urllib.parse import quote

from fastapi import APIRouter, Request
from fastapi.responses import JSONResponse, RedirectResponse

from core.backend import BackendError
from core.csrf import BodyError, json_body
from routes.common import ident, render

router = APIRouter(include_in_schema=False)

WORD = "MODULE"
#: the sentence of every part whose server side is not built (the module-model adapter, ``core/module_pending.py``)
PENDING_ON_OFF = "Not available on this server yet (MM11): switching a module for yourself waits for the activation policy"
NOT_ON_SERVER = "MODULE is not available on this server yet: it does not know the module word"


def is_switch(typed: str) -> bool:
    """``MODULE <id> ON`` or ``OFF``: the forms that wait for MM11."""
    t = typed.split()
    return len(t) == 3 and t[0].upper() == WORD and t[2].upper() in ("ON", "OFF")


def _error(text: str) -> RedirectResponse:
    return RedirectResponse(f"/t?error={quote(text)}", status_code=303)


async def word_redirect(request: Request, typed: str) -> RedirectResponse:
    """Runs the typed ``MODULE ...`` as the person and goes where the server's answer says: My modules, the module's landing (or My modules with
    the module marked, when it is entitled but not in the person's Drishti or has no landing), its command catalogue, or the one refusal sentence."""
    if is_switch(typed):
        return _error(PENDING_ON_OFF)
    try:
        r = await request.app.state.backend.module_word(typed, ident(request))
    except BackendError as e:
        return _error(NOT_ON_SERVER if e.status in (404, 405) else e.detail)
    kind, module = r.get("kind"), r.get("module") or ""
    if kind == "refused":
        return _error(str(r.get("text") or ""))
    if kind == "commands":
        return RedirectResponse(f"/modules/{quote(module, safe='')}/commands", status_code=303)
    if kind == "landing":
        address = r.get("address")
        if address and not r.get("bar"):
            return RedirectResponse(str(address), status_code=303)
        return RedirectResponse(f"/modules?open={quote(module, safe='')}", status_code=303)
    return RedirectResponse("/modules", status_code=303)       # mine (and anything a newer server adds)


@router.get("/modules")
async def my_modules(request: Request, open: str = ""):  # noqa: A002 - the query's name
    """My modules: every module the person may use as a card. The cards are drawn by drishti-modules from the server's ``mine``; a server that does
    not publish it (before the module model) gets the honest unavailable state."""
    me = ident(request)
    mine, self_service, error = None, True, ""
    try:
        data = await request.app.state.backend.modules_mine(me)
        mine = data.get("mine") if isinstance(data, dict) else None
        self_service = bool((data or {}).get("selfService", True)) if isinstance(data, dict) else True
    except BackendError as e:
        error = e.detail
    return render(request, "modules/mine.html", mine=mine, self_service=self_service, error=error, focus=open, me=me,
                  pending_switch=PENDING_ON_OFF, screen="modules")


@router.get("/api/modules/mine")
async def mine_json(request: Request):
    """The person's ``mine`` and ``selfService`` for the switcher, which asks the first time it is opened (so no page pays for it)."""
    try:
        data = await request.app.state.backend.modules_mine(ident(request))
    except BackendError as e:
        return JSONResponse({"code": e.code, "detail": e.detail}, status_code=e.status if 400 <= (e.status or 0) < 600 else 502)
    if not isinstance(data, dict) or "mine" not in data:
        return JSONResponse({"code": "DRS-1025", "detail": NOT_ON_SERVER}, status_code=404, headers={"Cache-Control": "no-store"})
    return JSONResponse({"mine": data["mine"], "selfService": data.get("selfService", True)}, headers={"Cache-Control": "no-store"})


@router.post("/api/modules/word")
async def word_json(request: Request):
    """The word as JSON for a page's script: ``{text}`` in, the server's answer out. ``ON`` and ``OFF`` are refused here (MM11)."""
    try:
        body = await json_body(request, limit=1024)
    except BodyError as e:
        return JSONResponse({"code": "DRS-5001", "detail": str(e)}, status_code=400)
    text = str(body.get("text") or "")
    if is_switch(text):
        return JSONResponse({"code": "DRS-1025", "detail": PENDING_ON_OFF}, status_code=501)
    try:
        return JSONResponse(await request.app.state.backend.module_word(text, ident(request)), headers={"Cache-Control": "no-store"})
    except BackendError as e:
        return JSONResponse({"code": e.code, "detail": e.detail}, status_code=e.status if 400 <= (e.status or 0) < 600 else 502)


@router.get("/modules/{module}/commands")
async def commands(request: Request, module: str):
    """A module's command catalogue as the server gives it (words, command line, API, calc functions, engines, tools)."""
    try:
        data = await request.app.state.backend.module_commands(module, ident(request))
    except BackendError as e:
        return render(request, "module_unavailable.html", route={"status": e.status or 404}, path=f"/modules/{module}/commands", me=ident(request),
                      status_code=404 if e.status in (403, 404) else (e.status or 502))
    sections = [(name, rows) for name, rows in data.items() if name not in ("module", "title") and isinstance(rows, list)]
    return render(request, "modules/commands.html", data=data, sections=sections, screen="modules")


@router.get("/view/{kind}")
async def view_of_kind(request: Request, kind: str):
    """The landing of ``sutra:<kind>``: the kind's own page, which is the pack's word for it (``GEOC`` opens the countries)."""
    try:
        data = await request.app.state.backend.datamap(ident(request))
    except BackendError:
        data = {}
    for k in (data or {}).get("kinds") or []:
        if k.get("kind") == kind and k.get("code"):
            return RedirectResponse(f"/go?q={quote(str(k['code']))}", status_code=303)
    return _error(f'There is no page for "{kind}" here')
