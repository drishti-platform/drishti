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

"""The board page and "My boards" (docs/guides/GENUI_GUIDE.md, "The board page"; docs/guides/API_REFERENCE.md section 41). A board is a Sutra a
model composed and the server checked, kept as text for its author alone. ``/genui/boards/<id>`` draws it with the Drishti Elements painter from
the ViewModel the server compiles *as the reader* (``GET /genui/boards/<id>/view``: their rows, their masks); the banner says it was generated and not
reviewed; Show Sutra shows the text; Raw data opens each table the board reads through the console's records grid under the same rights and masks.
Nothing is drawn, computed or decided here: not an id, an owner, a mask or a row. A board that is not the person's, that expired or never was is
the console's 404 page (the server answers all three alike); with the server's switch off (``drishti.genui.enabled``) no route here exists."""
from __future__ import annotations

import json
import re
from urllib.parse import quote

from fastapi import APIRouter, Request
from fastapi.responses import JSONResponse

from core import genui, live_results
from core.backend import BackendError
from routes.common import ident, local_zone, render

router = APIRouter(include_in_schema=False)

ID = re.compile(r"^[A-Za-z0-9_-]{8,64}$")
NO_STORE = {"Cache-Control": "no-store"}


def _problem(e: BackendError) -> JSONResponse:
    return JSONResponse({"code": e.code, "detail": e.detail}, status_code=e.status if 400 <= (e.status or 0) < 600 else 502, headers=NO_STORE)


def _missing(request: Request):
    return render(request, "module_unavailable.html", route={"status": 404}, path=request.url.path, me=ident(request), status_code=404)


async def _on(request: Request) -> bool:
    return await genui.refresh(request)


async def _board(request: Request, board: str, version: int | None = None) -> dict:
    params = {"version": version} if version else {}
    return await request.app.state.backend._send("GET", f"/genui/boards/{quote(board, safe='')}", ident(request), params=params)


async def _view(request: Request, board: str, version: int | None) -> tuple[dict | None, dict | None]:
    """(ViewModel, None) as the reader, or (None, {code, detail}) when the server could not draw it (a table that is no longer theirs, a
    Sutra that no longer compiles): the page then says why and still offers Show Sutra."""
    params = {"version": version} if version else {}
    try:
        return await request.app.state.backend._send("GET", f"/genui/boards/{quote(board, safe='')}/view", ident(request), params=params), None
    except BackendError as e:
        if e.status == 404:
            raise
        return None, {"code": e.code, "detail": e.detail}


def _shape(request: Request, got: dict) -> dict:
    """What the page reads of a board: the server's summary, the banner's words in the person's clock, never more than the server sent."""
    zone, label = local_zone(request)
    from core.asof import local_when

    kept = bool(got.get("kept"))
    return {"id": got.get("board"), "name": got.get("name") or "board", "version": got.get("version"), "kept": kept,
            "question": got.get("question") or "", "sutra": got.get("sutra") or "", "hash": got.get("sutra_hash") or "",
            "tables": [str(t) for t in got.get("tables") or []], "versions": got.get("versions") or [],
            "when": local_when(got.get("updated_at"), zone, label), "expires": "" if kept else genui.expires_text(got.get("expires_minutes"))}


@router.get("/genui/boards")
async def boards_page(request: Request):
    """My boards: the person's live boards, most recently changed first."""
    if not await _on(request):
        return _missing(request)
    try:
        got = await request.app.state.backend._send("GET", "/genui/boards", ident(request))
    except BackendError as e:
        return render(request, "genui/boards.html", boards=[], failure={"code": e.code, "detail": e.detail}, status_code=e.status if 400 <= (e.status or 0) < 600 else 502)
    zone, label = local_zone(request)
    from core.asof import local_when

    rows = [{"id": b.get("board"), "name": b.get("name") or "board", "version": b.get("version"), "kept": bool(b.get("kept")),
             "when": local_when(b.get("updated_at"), zone, label), "expires": "" if b.get("kept") else genui.expires_text(b.get("expires_minutes")),
             "tables": [str(t) for t in b.get("tables") or []]} for b in got.get("boards") or []]
    return render(request, "genui/boards.html", boards=rows, failure=None)


@router.get("/genui/boards/{board}")
async def board_page(request: Request, board: str):
    """One board: the first paint's ViewModel rides in the page (one read, no flash of an empty page)."""
    if not ID.match(board) or not await _on(request):
        return _missing(request)
    try:
        version = int(request.query_params.get("version") or 0) or None
    except ValueError:
        version = None
    try:
        got = await _board(request, board, version)
        view, failure = await _view(request, board, version)
    except BackendError as e:
        if e.status in (400, 403, 404):
            return _missing(request)                        # not found: a second user's board, an expired one and one that never was look alike
        return render(request, "genui/board.html", data=None, failure={"code": e.code, "detail": e.detail}, status_code=e.status if 400 <= (e.status or 0) < 600 else 502)
    data = {**_shape(request, got), "view": view, "failure": failure}
    return render(request, "genui/board.html", data=data, data_json=json.dumps(data), failure=None)


@router.get("/api/genui/boards/{board}")
async def board_api(request: Request, board: str):
    """The board again (the page's live update): the summary with the Sutra, and the ViewModel as the reader."""
    if not ID.match(board) or not await _on(request):
        return JSONResponse({"code": "DRS-404", "detail": "board not found"}, status_code=404, headers=NO_STORE)
    try:
        got = await _board(request, board)
        view, failure = await _view(request, board, None)
    except BackendError as e:
        return _problem(e)
    return JSONResponse({**_shape(request, got), "view": view, "failure": failure}, headers=NO_STORE)


@router.get("/api/genui/boards/{board}/version")
async def board_version(request: Request, board: str):
    """Only the newest version and when the board expires: what the page asks, now and then, to know whether to draw it again."""
    if not ID.match(board) or not await _on(request):
        return JSONResponse({"code": "DRS-404", "detail": "board not found"}, status_code=404, headers=NO_STORE)
    try:
        got = await _board(request, board)
    except BackendError as e:
        return _problem(e)
    return JSONResponse({"id": board, "version": got.get("version"), "kept": bool(got.get("kept")), "hash": got.get("sutra_hash"),
                         "expires": "" if got.get("kept") else genui.expires_text(got.get("expires_minutes"))}, headers=NO_STORE)


@router.get("/api/genui/boards/{board}/raw")
async def board_raw(request: Request, board: str):
    """The raw data behind a board: each table its Sutra reads, as the records grid declares it (the schema the server gives *this* reader:
    their columns, their masks). A table that is no longer theirs says so; the grid then reads it through /api/rdp as them."""
    if not ID.match(board) or not await _on(request):
        return JSONResponse({"code": "DRS-404", "detail": "board not found"}, status_code=404, headers=NO_STORE)
    try:
        got = await _board(request, board)
    except BackendError as e:
        return _problem(e)
    out = []
    for name in [str(t) for t in got.get("tables") or []]:
        try:
            schema = await request.app.state.backend._send("GET", f"/rdp/tables/{quote(name, safe='')}", ident(request))
            out.append({"table": name, "spec": live_results.table_spec(name, schema or {})})
        except BackendError as e:
            out.append({"table": name, "error": "not available to you" if e.status in (403, 404) else e.detail})
    return JSONResponse({"board": board, "tables": out}, headers=NO_STORE)


@router.post("/api/genui/boards/{board}/keep")
async def board_keep(request: Request, board: str):
    """Keep: the same Sutra and question published again with keep (the server's one way, PUT), so the board stops expiring."""
    if not ID.match(board) or not await _on(request):
        return JSONResponse({"code": "DRS-404", "detail": "board not found"}, status_code=404, headers=NO_STORE)
    try:
        got = await _board(request, board)
        done = await request.app.state.backend._send("PUT", f"/genui/boards/{quote(board, safe='')}", ident(request),
                                                     json={"sutra": got.get("sutra") or "", "question": got.get("question") or "", "keep": True})
    except BackendError as e:
        return _problem(e)
    return JSONResponse({"id": board, "version": done.get("version"), "kept": bool(done.get("kept"))}, headers=NO_STORE)


@router.delete("/api/genui/boards/{board}")
async def board_delete(request: Request, board: str):
    if not ID.match(board) or not await _on(request):
        return JSONResponse({"code": "DRS-404", "detail": "board not found"}, status_code=404, headers=NO_STORE)
    try:
        await request.app.state.backend._send("DELETE", f"/genui/boards/{quote(board, safe='')}", ident(request))
    except BackendError as e:
        return _problem(e)
    return JSONResponse({"id": board, "deleted": True}, headers=NO_STORE)
