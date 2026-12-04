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

"""The board page and "My boards" (docs/guides/API_REFERENCE.md section 41, "The board page in the console"). A board is a Sutra a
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
from fastapi.responses import JSONResponse, RedirectResponse

from core import genui, live_results
from core.backend import BackendError
from core.csrf import BodyError, json_body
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
            "when": local_when(got.get("updated_at"), zone, label), "expires": "" if kept else genui.expires_text(got.get("expires_minutes")),
            "save": True}


ASK_MAX = 400                      # the server's limit on a question (GenUiAskController.MAX_QUESTION)
OUTCOMES = ("published", "fallback", "declined", "ask", "refused", "switched-off")


@router.get("/genui/ask")
async def ask_page(request: Request, q: str = ""):
    """The Ask view, opened by a link or the address bar: it shows the question and an **Ask** button and calls nothing until the button is pressed (a link
    must never spend a person's model budget, fill their board cap or run someone else's words through the model as them). Absent unless GenUI and the model
    are on (the console's probe of ``GET /genui/ask``)."""
    if not await genui.refresh_ask(request):
        return _missing(request)
    return render(request, "genui/ask.html", question=" ".join(q.split())[:ASK_MAX], auto=False)


@router.post("/genui/ask")
async def ask_run(request: Request):
    """The command bar's hand-over (``ask <question>`` + Enter): a same-origin form POST, which is a gesture, so the page opens already asking. The question
    travels in the body, never in an address (history, proxy and request logs). With Ask off the words go to the command line as any other."""
    from urllib.parse import parse_qs

    got = parse_qs((await request.body()).decode("utf-8", "replace"), keep_blank_values=True)
    question = " ".join(((got.get("question") or [""])[0]).split())[:ASK_MAX]
    if not await genui.refresh_ask(request):
        return RedirectResponse("/go?q=" + quote(("ask " + question).strip()), status_code=303)
    return render(request, "genui/ask.html", question=question, auto=bool(question))


@router.post("/api/genui/ask")
async def ask_api(request: Request):
    """One question to the server's Ask loop as the person; the answer as the page reads it: the outcome, the sentence, and (a board) its console address.
    Nothing is decided here: the server's outcome and words are passed on, the model's words never become markup (the page sets text only)."""
    if not await genui.refresh_ask(request):
        return JSONResponse({"code": "DRS-404", "detail": "not found"}, status_code=404, headers=NO_STORE)
    try:
        body = await json_body(request)
    except BodyError as e:
        return JSONResponse({"code": e.code, "detail": e.detail}, status_code=e.status, headers=NO_STORE)
    question = " ".join(str((body if isinstance(body, dict) else {}).get("question") or "").split())
    if not question or len(question) > ASK_MAX:
        return JSONResponse({"code": "DRS-400", "detail": f"the question is required, at most {ASK_MAX} characters"}, status_code=400, headers=NO_STORE)
    try:
        got = await request.app.state.backend._send("POST", "/genui/ask", ident(request), json={"question": question})
    except BackendError as e:
        return _problem(e)
    outcome = got.get("outcome") if got.get("outcome") in OUTCOMES else "declined"       # an ending the console does not know is a decline, never raw text
    board = str(got.get("board") or "")
    has = outcome in ("published", "fallback") and bool(ID.match(board))
    return JSONResponse({"outcome": outcome if has or outcome not in ("published", "fallback") else "declined", "message": str(got.get("message") or ""),
                         "rounds": got.get("rounds"), "checks": got.get("checks"), "board": board if has else "",
                         "url": f"/genui/boards/{board}" if has else ""}, headers=NO_STORE)


@router.post("/api/genui/boards/{board}/save")
async def board_save(request: Request, board: str):
    """Save as Sutra: the server proposes the board's Sutra to the one Approvals queue (always, four eyes) with its evidence (the question, the Sutra's hash,
    the check's verdict); nothing becomes live. The answer carries the proposal's id and where it waits."""
    if not ID.match(board) or not await _on(request):
        return JSONResponse({"code": "DRS-404", "detail": "board not found"}, status_code=404, headers=NO_STORE)
    try:
        body = await json_body(request)
        note = str((body if isinstance(body, dict) else {}).get("note") or "")[:500]
    except BodyError:
        note = ""
    try:
        got = await request.app.state.backend._send("POST", f"/genui/boards/{quote(board, safe='')}/save", ident(request), json={"note": note})
    except BackendError as e:
        return _problem(e)
    p = got.get("proposal") or {}
    return JSONResponse({"id": board, "proposal": str(p.get("id") or ""), "name": p.get("name"), "version": p.get("version"), "status": p.get("status"),
                         "approvals": "/approvals"}, status_code=202, headers=NO_STORE)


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
    """Only the newest version number: what the page asks, now and then, to know whether to draw again. The server's own probe (owner-checked,
    not an access-log event), so a page left open does not fill the audit."""
    if not ID.match(board) or not await _on(request):
        return JSONResponse({"code": "DRS-404", "detail": "board not found"}, status_code=404, headers=NO_STORE)
    try:
        got = await request.app.state.backend._send("GET", f"/genui/boards/{quote(board, safe='')}/version", ident(request))
    except BackendError as e:
        return _problem(e)
    return JSONResponse({"id": board, "version": got.get("version")}, headers=NO_STORE)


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
