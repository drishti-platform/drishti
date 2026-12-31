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

"""Rupaka phase 1 (docs/architecture/ARCHITECTURE.md §28 › Rūpaka: the original design and every phase as built, section 5): the BI pages (home, catalogue, workspaces, an item) and the same-origin JSON the page script uses.

The pages are a shell: they carry no data. The script (``static/js/drishti_rupaka.js``) asks ``/bi/api/...``, which passes each call on to the server's ``/api/v1/bi/...``
with the signed-in user's identity; the server decides what that person may see and do and answers with its problem code when not. The console decides
nothing about access except what to show (the BI menu needs the ``bi`` power)."""
from __future__ import annotations

import json
import re
from urllib.parse import quote

from fastapi import APIRouter, Request
from fastapi.responses import JSONResponse, RedirectResponse, Response

from core import arrow_answer, modules
from core.backend import BackendError
from core.csrf import json_body
from routes.common import ident, render

router = APIRouter(include_in_schema=False)

# the server paths the page script may reach: nothing else is passed on
_ALLOWED = ("me", "home", "catalogue", "settings", "workspaces", "items", "datasets", "model", "engine", "reports", "bundle", "boards", "python", "imports", "mq", "models", "pack-datasets", "expr", "sql", "layer-datasets", "lineage", "themes", "runs", "studio")      # studio: the canvas's check, preview and open (the rupaka module)
_NO_BODY = {"GET", "DELETE"}
# A query (a visual's, a model query, SQL) may run on the server up to drishti.analytics.query.timeout (30 s): the console waits that long and a little
# more, not its usual 5 s, so a query a loaded server answers in 6 s is drawn, not refused with DRS-1004 while the server still works on it.
QUERY_WAIT_SECONDS = 35.0
STATEMENT_WAIT_SECONDS = 70.0


def _query_wait(head: str, path: str) -> dict:
    """The longer wait for a query, as the keyword the backend takes (nothing for any other call)."""
    if path.endswith("/statement/preview"):                     # a statement asks each of its bands, then lays the pages out (2.6.0)
        return {"wait": STATEMENT_WAIT_SECONDS}
    return {"wait": QUERY_WAIT_SECONDS} if path.endswith("/query") or head in ("mq", "sql") or path == "studio/preview" else {}


# what a refusal carries for the page: the model query a 410 names, the problems with their fixes; and for BI runs (ARCHITECTURE.md §28 › BI runs: every BI query as a bounded, visible job (built in 2.6.7), section 6) the estimate and the
# token of a run that asks to be confirmed (409 DRS-9082), the estimate of a selection that needs a background run (409 DRS-9089), the run itself
_KEPT = ("mq", "problems", "path", "fix", "at", "estimate", "confirmToken", "run", "runId", "tier", "reuse")


def _problem(e: BackendError) -> JSONResponse:
    extra = {k: e.extra[k] for k in _KEPT if isinstance(e.extra, dict) and k in e.extra}
    headers = {"Retry-After": str(e.retry_after)} if getattr(e, "retry_after", None) else None      # DRS-9081: a full run queue says when to try again
    return JSONResponse({"code": e.code, "detail": e.detail, **extra}, status_code=e.status, headers=headers)


# BI runs (ARCHITECTURE.md §28 › BI runs: every BI query as a bounded, visible job (built in 2.6.7), section 6.1): the page asks with ``Prefer: respond-async, wait=<seconds>``; the console passes it on and waits that long and 5 s more
# (never the 35 s of a synchronous query), so a 202 with the run reaches the page as soon as the server stops waiting inline.
MAX_INLINE_WAIT = 10.0
_WAIT = re.compile(r"wait\s*=\s*([0-9]+(?:\.[0-9]+)?)", re.I)


def async_prefer(request: Request) -> tuple[str, float] | None:
    """``(the Prefer header to pass on, the console's wait)`` when the page asked for an asynchronous answer, else None."""
    prefer = request.headers.get("prefer") or ""
    if "respond-async" not in prefer.lower():
        return None
    m = _WAIT.search(prefer)
    wait = min(MAX_INLINE_WAIT, float(m.group(1))) if m else 2.0
    return f"respond-async, wait={wait:g}", wait + 5.0


def _absent(request: Request):
    """Admin → BI where the rupaka module is not installed or is switched off: an administrator is told so (the pages' powers and figures are
    the module's, so there is nothing to set); None where the module is here, and for anyone else (refused as before)."""
    if modules.module_on("rupaka") or not ident(request).is_admin:
        return None
    return render(request, "rupaka/absent.html", screen="admin")


def _page(request: Request, template: str, page: str, **context):
    """A BI page, or the refusal that explains what is missing."""
    me = getattr(request.state, "bi_me", None) or {}
    if not me.get("enabled"):
        return render(request, "rupaka/denied.html", status_code=403, screen="bi", bi_page=page)
    return render(request, template, screen="bi", bi_page=page, **context)


@router.get("/bi")
async def home(request: Request):
    """BI Studio's own home is folded into the one Build home (docs/architecture/THIN_CONSOLE_DESIGN.md section 8.1): the address stays, as a
    redirect; the catalogue (/bi/catalogue) is where published reports and boards are read."""
    return RedirectResponse("/build", status_code=302)


@router.get("/bi/datasets")
async def datasets(request: Request):
    return _page(request, "rupaka/datasets.html", "datasets")


@router.get("/bi/d/{item:path}")
async def dataset(request: Request, item: str):
    """An old dataset link: every dataset is a table of the table layer now, with its own page (grain, keys, columns with meanings, time mode,
    security)."""
    from fastapi.responses import RedirectResponse
    try:
        got = await request.app.state.backend.bi("GET", "/layer-datasets/" + quote(item, safe=":"), ident(request))
        item = str((got or {}).get("id") or item)
    except BackendError:
        pass                                                        # not readable: the table's page says so
    return RedirectResponse("/bi/ds/" + quote(item, safe=":"), status_code=307)


@router.get("/bi/m/{item:path}")
async def model_view(request: Request, item: str):
    """The old Model view's address (a 2.1 dataset's boxes and lines): the table's page; tables and models are written in Build › Tables & models."""
    from fastapi.responses import RedirectResponse
    return RedirectResponse("/bi/ds/" + quote(item, safe=":"), status_code=301)


@router.get("/admin/bi/usage")
async def usage_page(request: Request, limit: int = 2000):
    """Admin → BI usage (wave B): what BI is asked, by whom and how it is answered (core/rupaka_usage.py), from the audit log, the engine's counters and the server's
    Python runtime. BI administrators; the audit log itself is the system administrator's, so a bi-admin who is not one sees the engine and the runner only."""
    from core.rupaka_usage import summarise

    if (absent := _absent(request)) is not None:
        return absent
    me = getattr(request.state, "bi_me", None) or {}
    if "bi-admin" not in (me.get("powers") or []):
        return render(request, "admin/forbidden.html", status_code=403)
    usage, engine, why = None, None, ""
    if ident(request).is_admin:
        try:
            events = await request.app.state.backend.admin("GET", "/audit", ident(request), limit=max(100, min(limit, 10000)))
            usage = summarise(events if isinstance(events, list) else (events or {}).get("events") or [])
        except BackendError as e:
            why = e.detail
    else:
        why = "the audit log is shown to system administrators"
    try:
        engine = await request.app.state.backend.bi("GET", "/engine", ident(request))
    except BackendError:
        engine = None
    try:
        runner = await request.app.state.backend.bi("GET", "/python/runtime", ident(request))
    except BackendError:
        runner = None
    return render(request, "rupaka/usage.html", screen="admin", usage=usage, engine=engine, why=why, runner=runner)


@router.get("/admin/bi")
async def settings_page(request: Request):
    if (absent := _absent(request)) is not None:
        return absent
    me = getattr(request.state, "bi_me", None) or {}
    if "bi-admin" not in (me.get("powers") or []):
        return render(request, "admin/forbidden.html", status_code=403)
    files = None
    if ident(request).is_admin:                    # the shipped files and their safe uninstall are the system administrator's (Admin → Artifacts)
        try:
            listing = await request.app.state.backend.admin("GET", "/artifacts", ident(request))
            files = [a for a in listing.get("artifacts", []) if a.get("kind") == "bi"]
        except BackendError:
            files = None
    return render(request, "rupaka/settings.html", screen="admin", bi_files=files)


@router.api_route("/bi/api/{path:path}", methods=["GET", "POST", "PUT", "DELETE"])
async def proxy(request: Request, path: str):
    """One call of the page script, passed on to the server under the caller's identity (the server enforces everything)."""
    head = path.split("/", 1)[0]
    if head not in _ALLOWED or ".." in path:
        return JSONResponse({"code": "DRS-9001", "detail": "no such BI path"}, status_code=404)
    body = None if request.method in _NO_BODY else await json_body(request)
    params = {k: v for k, v in request.query_params.items()}
    if request.method == "POST" and head == "reports" and path.endswith("/query") and params.get("format") == "arrow":
        try:                                                  # a Perspective visual's rows: the server's Arrow bytes, passed through unchanged
            content, headers = await request.app.state.backend.bi_arrow("/" + path, ident(request), body, wait=QUERY_WAIT_SECONDS, **params)
        except BackendError as e:
            return _problem(e)
        kept = {k: v for k, v in headers.items() if k.lower() in ("x-bi-rows", "x-bi-masked", "x-bi-live")}
        kept["Cache-Control"] = "no-store"
        if not arrow_answer.whole(content):
            return arrow_answer.cut_answer()
        return Response(content, media_type="application/vnd.apache.arrow.stream", headers=kept)
    arrow = (request.method == "POST" and head == "reports" and path.endswith("/query") and "format" not in params
             and arrow_answer.wanted(request.headers.get("accept")))          # 2.9.7: a visual's answer as Arrow (DATA_GUIDE.md › Data formats: JSON Lines is the standard, section 6)
    asked = async_prefer(request) if request.method == "POST" else None
    if asked is not None:                                    # a question asked as a run: 200 the answer in time, 202 the run (ARCHITECTURE.md §28 › BI runs: every BI query as a bounded, visible job (built in 2.6.7), section 6)
        try:
            status, answer = await request.app.state.backend.bi_async("POST", "/" + path, ident(request), body, asked[0], wait=asked[1], **params)
        except BackendError as e:
            return _problem(e)
        # an answer given by a run comes as JSON and goes as JSON: the console writes no Arrow of its own (docs/architecture/DATA_ARCHITECTURE.md decided 5)
        return Response(status_code=204) if answer is None else JSONResponse(answer, status_code=status, headers={"Cache-Control": "no-store"})
    if arrow:
        try:
            content, headers = await request.app.state.backend.bi_accepting("/" + path, ident(request), body, arrow_answer.MEDIA, wait=QUERY_WAIT_SECONDS, **params)
        except BackendError as e:
            return _problem(e)
        return arrow_answer.pass_on(content, headers, "rows", "rows")
    try:
        answer = await request.app.state.backend.bi(request.method, "/" + path, ident(request), body, **_query_wait(head, path), **params)
    except BackendError as e:
        return _problem(e)
    if request.method != "GET":
        request.app.state.bi_me.forget(ident(request).user)         # a change may alter Recent or the powers shown in the menu
    return Response(status_code=204) if answer is None else JSONResponse(answer, headers={"Cache-Control": "no-store"})


@router.put("/bi/api-roles/{name}")
async def role_powers(request: Request, name: str):
    """Admin, BI settings: set the BI powers of a role the administrator defines (the server's role-definition API; administrators only)."""
    body = await json_body(request)
    powers = body.get("bi")
    if not isinstance(powers, list):
        return JSONResponse({"code": "DRS-9003", "detail": "bi is a list of powers"}, status_code=422)
    backend, me = request.app.state.backend, ident(request)
    try:
        role = await backend.admin("GET", f"/role-definitions/{name}", me)
        keep = {k: role.get(k) for k in ("description", "kinds", "raw", "author", "approve", "admin", "calc", "layout", "collaborate", "compliance")}
        saved = await backend.admin("PUT", f"/role-definitions/{name}", me, {**keep, "bi": [str(p) for p in powers]})
    except BackendError as e:
        return _problem(e)
    request.app.state.bi_me.forget_all()                # every holder of the role, on every worker, at once (QA3B-06)
    return JSONResponse({"name": saved["name"], "bi": sorted(saved.get("bi") or [])})
