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

"""The application screens of GenUI in the console (GenUI design section 7; mock-ups shell A and review A): the applications the person may see, an
application's pages in a shell of its own (the pages down the left, a "generated, not reviewed" banner until a second person approves) and the one-page
review of a proposed version (changes of what it may do first, custom code with its reason, what changed, checks, the decision). Every answer is the
server's, asked **as the person**: rights, four eyes, stale bases and masks are decided there. The console draws; it compiles, computes and mounts
nothing, and no screen here loads the code-panel host library. With ``drishti.genui.enabled`` off none of these routes exists."""
from __future__ import annotations

import json
import re

from fastapi import APIRouter, Request
from fastapi.responses import JSONResponse

from core import genui, genui_apps
from core.backend import BackendError
from core.csrf import BodyError, json_body
from routes.common import ident, render

router = APIRouter(include_in_schema=False)

NAME = re.compile(r"^[a-z][a-z0-9-]{1,63}$")
HASH = re.compile(r"^[0-9a-f]{64}$")
PAGE = re.compile(r"^[A-Za-z0-9_-]{1,64}$")
NO_STORE = {"Cache-Control": "no-store"}
WORDS = {"propose": "note", "approve": "comment", "reject": "comment", "withdraw": None}


def _problem(e: BackendError) -> JSONResponse:
    return JSONResponse({"code": e.code, "detail": e.detail}, status_code=e.status if 400 <= (e.status or 0) < 600 else 502, headers=NO_STORE)


def _missing(request: Request):
    return render(request, "module_unavailable.html", route={"status": 404}, path=request.url.path, me=ident(request), status_code=404)


def _not_found() -> JSONResponse:
    return JSONResponse({"code": "DRS-404", "detail": "application not found"}, status_code=404, headers=NO_STORE)


async def _get(request: Request, path: str, **params) -> dict:
    return await request.app.state.backend._send("GET", path, ident(request), params=params or None)


def _app(app: str, version: str | None = None) -> str:
    """The server path of an application or one of its versions. The name and the hash are matched here, before any call (``quote`` keeps ``..``):
    a value that does not match is refused, whoever handed it (the person or an answer of the server)."""
    if not NAME.match(app or "") or (version is not None and not HASH.match(version)):
        raise ValueError("not an application name or version hash")
    return f"/genui/apps/{app}" if version is None else f"/genui/apps/{app}/versions/{version}"


def _hash(value) -> str | None:
    """A version hash from an answer, or None when it is not one."""
    return value if isinstance(value, str) and HASH.match(value) else None


def _failed(request: Request, template: str, e: BackendError, **context):
    return render(request, template, failure={"code": e.code, "detail": e.detail}, status_code=e.status if 400 <= (e.status or 0) < 600 else 502, **context)


@router.get("/genui/apps")
async def apps_page(request: Request):
    """The applications in which the person sees a version, the ones waiting for a decision first."""
    if not await genui.refresh(request):
        return _missing(request)
    try:
        got = await _get(request, "/genui/apps")
    except BackendError as e:
        return _failed(request, "genui/apps.html", e, apps=[])
    me = ident(request).user
    rows = []
    for a in got.get("apps") or []:
        versions = a.get("versions") or []
        rows.append({"app": str(a.get("app")), "approved": a.get("approved"), "source": a.get("source") or "",
                     "waiting": [v for v in versions if v.get("state") == "proposed" and not genui_apps.same_person(v.get("author"), me)],
                     "mine": [v for v in versions if v.get("state") in ("draft", "proposed") and genui_apps.same_person(v.get("author"), me)]})
    rows.sort(key=lambda r: (not r["waiting"], r["app"]))
    return render(request, "genui/apps.html", apps=rows, failure=None)


@router.get("/genui/apps/{app}")
@router.get("/genui/apps/{app}/pages/{page}")
async def app_page(request: Request, app: str, page: str = "", version: str = ""):
    """The application's shell: its pages on the left, one page drawn from the ViewModel the server compiled for this reader. Without ``version``
    the approved application; with it, that version (the preview of a draft or a proposal, for whoever may see it)."""
    if not NAME.match(app) or (version and not HASH.match(version)) or (page and not PAGE.match(page)) or not await genui.refresh(request):
        return _missing(request)
    try:
        got = await _get(request, _app(app, version or None))
    except BackendError as e:
        if e.status in (400, 403, 404):
            return _missing(request)
        return _failed(request, "genui/app.html", e, app=app, pages=[], page=None, got={}, view_json="", review="")
    listed = genui_apps.pages(got)
    current = next((p for p in listed if p["id"] == page), None) if page else (listed[0] if listed else None)
    if page and current is None:
        return _missing(request)
    view, failure = None, None
    if current is not None and not PAGE.match(str(current.get("id") or "")):
        current, failure = None, {"code": "DRS-404", "detail": "the server named a page that is not a page id, so nothing is drawn"}
    if current is not None:
        try:
            view = await _get(request, f"{_app(app)}/pages/{current['id']}/view", **({"version": version} if version else {}))
        except BackendError as e:
            failure = {"code": e.code, "detail": "the server did not return a view of this page, so nothing is drawn" if e.status == 404 else e.detail}
    state = got.get("state") or ("approved" if not version else "")
    review = f"/genui/apps/{app}/review/{version or got.get('version')}" if state in ("draft", "proposed") else ""
    return render(request, "genui/app.html", app=app, pages=listed, page=current, got=got, state=state, review=review, version=version,
                  view_json=json.dumps(view) if view is not None else "", view_failure=failure, failure=None)


async def _titles(request: Request) -> dict:
    """Action id to title, as the server offers them to this reader; the ids stand in when it offers none."""
    try:
        got = await _get(request, "/genui/actions")
    except BackendError:
        return {}
    return {str(a.get("id")): str(a.get("title") or a.get("id")) for a in got.get("actions") or []}


async def _code_report(request: Request, app: str, version: str) -> dict | None:
    """The server's static report and script of a version's code panels, or None when the server does not give one."""
    try:
        return await _get(request, _app(app, version) + "/code")
    except BackendError:
        return None


@router.get("/genui/apps/{app}/review/{version}")
async def review_page(request: Request, app: str, version: str):
    """One proposed version, read top to bottom, the decision at the end."""
    if not NAME.match(app) or not HASH.match(version) or not await genui.refresh(request):
        return _missing(request)
    try:
        after = await _get(request, _app(app, version))
        diff = await _get(request, _app(app) + "/diff", to=version)
        before = await _get(request, _app(app, _hash(diff.get("from")))) if _hash(diff.get("from")) else None
    except BackendError as e:
        if e.status in (400, 403, 404):
            return _missing(request)
        return _failed(request, "genui/review.html", e, app=app, v=None)
    try:
        check = await request.app.state.backend._send("POST", "/genui/apps/check", ident(request), json={"files": after.get("files") or {}})
    except BackendError as e:
        check = {"error": f"{e.code} {e.detail}"}
    cap = after.get("capability") or {}
    code = bool(cap.get("code")) or "code" in (cap.get("layers") or [])
    panels, report = [], None
    if code:
        report = await _code_report(request, app, version)
        old = await _code_report(request, app, _hash(diff.get("from"))) if report is not None and _hash(diff.get("from")) else None
        panels = genui_apps.code_panels(before, after, report, old)
    titles = await _titles(request)
    decide = genui_apps.decision(after, ident(request).user, bool(request.app.state.auth.enabled), code)
    blocked = code and not (panels and genui_apps.code_passed(panels))
    files = diff.get("files") or {}
    return render(request, "genui/review.html", app=app, v=after, short=version[:12], title=cap.get("title") or app, failure=None,
                  changes=genui_apps.changes(diff, after, titles), rows=genui_apps.page_changes(before, after, diff), panels=panels,
                  code=code, report_missing=code and report is None, check=check, scenarios=genui_apps.scenarios(after), decide=decide,
                  blocked=blocked, compared=(diff.get("from") or "")[:12], added=files.get("added") or [], removed=files.get("removed") or [],
                  texts=[{"file": c.get("file"), "rows": genui_apps.line_rows(c)} for c in files.get("changed") or []])


@router.post("/api/genui/apps/{app}/versions/{version}/{verb}")
async def decide_api(request: Request, app: str, version: str, verb: str):
    """Propose, approve, reject or withdraw: forwarded as the person with their words; the server's answer, its refusals included, comes back."""
    if verb not in WORDS or not NAME.match(app) or not HASH.match(version) or not await genui.refresh(request):
        return _not_found()
    try:
        body = await json_body(request)
    except BodyError as e:
        return JSONResponse({"code": e.code, "detail": e.detail}, status_code=e.status, headers=NO_STORE)
    words = str(body.get("comment") or "").strip()[:2000]
    if verb == "reject" and not words:
        return JSONResponse({"code": "DRS-400", "detail": "say why the proposal is rejected"}, status_code=400, headers=NO_STORE)
    key = WORDS[verb]
    try:
        got = await request.app.state.backend._send("POST", f"{_app(app, version)}/{verb}", ident(request), json={key: words} if key and words else {})
    except BackendError as e:
        return _problem(e)
    return JSONResponse({"app": app, "version": version, "state": got.get("state")}, headers=NO_STORE)


@router.delete("/api/genui/apps/{app}/versions/{version}")
async def delete_api(request: Request, app: str, version: str):
    """The author deletes their own draft."""
    if not NAME.match(app) or not HASH.match(version) or not await genui.refresh(request):
        return _not_found()
    try:
        await request.app.state.backend._send("DELETE", _app(app, version), ident(request))
    except BackendError as e:
        return _problem(e)
    return JSONResponse({"app": app, "version": version, "deleted": True}, headers=NO_STORE)


ACTION = re.compile(r"^[a-z][a-z0-9-]*(\.[a-z][a-z0-9-]*)+$")
#: every answer of a service action's confirmation or submit: a confirmation carries a single-use token, a submit may carry a value shown once
ACTION_HEADERS = {"Cache-Control": "no-store", "Pragma": "no-cache"}


async def _action(request: Request, name: str, path: str) -> JSONResponse:
    """A service action's confirmation or submit, forwarded as the person, and the server's answer (refusals included) passed back with its
    status. The body is neither logged nor kept: a submit's answer may carry ``once`` (a value shown once), which only the page's host script
    takes out and shows (drishti_once.js); this edge never reads it, and no write is tried again (a second submit would be refused)."""
    if not ACTION.match(name or "") or not await genui.refresh(request):
        return JSONResponse({"code": "DRS-404", "detail": "no such action"}, status_code=404, headers=ACTION_HEADERS)
    try:
        body = await json_body(request)
    except BodyError as e:
        return JSONResponse({"code": e.code, "detail": e.detail}, status_code=e.status, headers=ACTION_HEADERS)
    return await _forward(request, f"/genui/actions/{name}{path}", json=body)


def _refused(e: BackendError) -> JSONResponse:
    """The server's refusal as it is (its whole problem body when it has one), never cached."""
    extra = getattr(e, "extra", None)
    answer = extra if isinstance(extra, dict) and extra else {"code": e.code, "detail": e.detail}
    return JSONResponse(answer, status_code=e.status if 400 <= (e.status or 0) < 600 else 502, headers=ACTION_HEADERS)


async def _forward(request: Request, path: str, method: str = "POST", **kw) -> JSONResponse:
    """One call to the server as the person, its answer and status passed back, never cached. A write goes once: the server pool never
    tries a POST again (a second send would be refused or would act twice). The bodies are neither logged nor kept."""
    try:
        status, answer, _ = await request.app.state.backend._send(method, path, ident(request), with_status=True, **kw)
    except BackendError as e:
        return _refused(e)
    return JSONResponse(answer if answer is not None else {}, status_code=status, headers=ACTION_HEADERS)


@router.get("/api/genui/actions/{name}")
async def action_describe_api(request: Request, name: str):
    """One action as the server offers it to this person (its mode and inputs, never a value): what a page's host needs to send a bulk save
    to the contract's one records input. An action that is not offered is not found."""
    if not ACTION.match(name or "") or not await genui.refresh(request):
        return JSONResponse({"code": "DRS-404", "detail": "no such action"}, status_code=404, headers=ACTION_HEADERS)
    return await _forward(request, f"/genui/actions/{name}", method="GET")


@router.post("/api/genui/actions/{name}/confirm")
async def action_confirm_api(request: Request, name: str):
    """A service action's confirmation: the server's words and a single-use token, or its problems."""
    return await _action(request, name, "/confirm")


@router.post("/api/genui/actions/{name}")
async def action_submit_api(request: Request, name: str):
    """A service action's confirmed submit: the server's answer as it is, ``once`` included, never cached."""
    return await _action(request, name, "")


#: a job run's id as the server writes it
RUN = re.compile(r"^[A-Za-z0-9][A-Za-z0-9_-]{0,63}$")
#: the name a person's file is sent under (the server keeps its own name; this is only the reader's words)
FILE_NAME_MAX = 255


@router.post("/api/genui/actions/{name}/upload")
async def action_upload_api(request: Request, name: str):
    """A file for an upload contract, streamed to the server's door chunk by chunk as the person (the console never holds it whole) with the
    reader's file name; the server checks the size, the ending and the content, keeps the file and answers its typed reply (a handle and the
    facts). Never cached, never logged, never tried again."""
    if not ACTION.match(name or "") or not await genui.refresh(request):
        return JSONResponse({"code": "DRS-404", "detail": "no such action"}, status_code=404, headers=ACTION_HEADERS)
    if (request.headers.get("content-type") or "").split(";")[0].strip().lower() != "application/octet-stream":
        return JSONResponse({"code": "DRS-415", "detail": "send the file as application/octet-stream"}, status_code=415, headers=ACTION_HEADERS)
    headers = {"Content-Type": "application/octet-stream"}
    size = request.headers.get("content-length") or ""
    if size.isdigit():
        headers["Content-Length"] = size

    async def chunks():
        async for c in request.stream():
            yield c
    file_name = (request.query_params.get("name") or "")[:FILE_NAME_MAX]
    return await _forward(request, f"/genui/actions/{name}/upload", content=chunks(), params={"name": file_name}, headers=headers, timeout=3600.0)


@router.get("/api/genui/runs")
async def runs_api(request: Request):
    """The runs of job actions this person sees (their own, and the runs of contracts they watch), newest first, by action and state."""
    if not await genui.refresh(request):
        return JSONResponse({"code": "DRS-404", "detail": "no such page"}, status_code=404, headers=ACTION_HEADERS)
    q = request.query_params
    action, state = q.get("action") or "", q.get("state") or ""
    if action and not ACTION.match(action) or state and state not in ("queued", "running", "done", "failed", "cancelled"):
        return JSONResponse({"code": "DRS-400", "detail": "an action name and a run state, as the server writes them"}, status_code=400, headers=ACTION_HEADERS)
    limit = q.get("limit") or "100"
    params = {k: v for k, v in (("action", action), ("state", state), ("limit", limit if limit.isdigit() else "100")) if v}
    return await _forward(request, "/genui/runs", method="GET", params=params)


@router.post("/api/genui/runs/{run}/cancel/confirm")
async def run_cancel_confirm_api(request: Request, run: str):
    """A run's cancel, confirmation first: the server's words and a single-use token."""
    if not RUN.match(run or "") or not await genui.refresh(request):
        return JSONResponse({"code": "DRS-404", "detail": "no such run"}, status_code=404, headers=ACTION_HEADERS)
    return await _forward(request, f"/genui/runs/{run}/cancel/confirm")


@router.post("/api/genui/runs/{run}/cancel")
async def run_cancel_api(request: Request, run: str):
    """A run's confirmed cancel ({confirmation}): the run stops at its next check; a person's only (the server refuses a token)."""
    if not RUN.match(run or "") or not await genui.refresh(request):
        return JSONResponse({"code": "DRS-404", "detail": "no such run"}, status_code=404, headers=ACTION_HEADERS)
    try:
        body = await json_body(request)
    except BodyError as e:
        return JSONResponse({"code": e.code, "detail": e.detail}, status_code=e.status, headers=ACTION_HEADERS)
    token = body.get("confirmation") if isinstance(body, dict) else None
    return await _forward(request, f"/genui/runs/{run}/cancel", json={"confirmation": token} if isinstance(token, str) else {})


@router.get("/api/genui/notices")
async def notices_api(request: Request):
    """This person's own notices of kinds they may read now (the published read kernel.notices), newest first, a window of them."""
    if not await genui.refresh(request):
        return JSONResponse({"code": "DRS-404", "detail": "no such page"}, status_code=404, headers=ACTION_HEADERS)
    q = request.query_params
    size = q.get("size") or "50"
    return await _forward(request, "/genui/reads/kernel.notices", method="GET", params={"size": size if size.isdigit() else "50", "start": "0"})
