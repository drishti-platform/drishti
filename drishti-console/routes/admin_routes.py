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

"""User administration: the users page, the audit page, and same-origin JSON actions. The server enforces
the admin role on every call; the console also hides these pages from non-admins."""
from __future__ import annotations

import hashlib
import json
import re
from urllib.parse import quote

from fastapi import APIRouter, Request
from fastapi.responses import JSONResponse, RedirectResponse

from core.csrf import BodyError, json_body, limited_body
from core.backend import BackendError
from routes.common import ident, render

router = APIRouter(prefix="/admin", include_in_schema=False)


def _forbidden(request: Request):
    return render(request, "admin/forbidden.html", status_code=403)


def _admins_only() -> JSONResponse:
    return JSONResponse({"code": "DRS-5002", "detail": "administrators only"}, status_code=403)


def _problem(e: BackendError) -> JSONResponse:
    return JSONResponse({"code": e.code, "detail": e.detail}, status_code=e.status)


async def _status(request: Request) -> dict:
    try:
        return await request.app.state.backend.admin("GET", "/status", ident(request))
    except BackendError:
        return {}


@router.get("")
async def admin_home(request: Request):
    """/admin: the first Admin tab this person may open (the sitemap's admin menu, as the tab strip draws it), at once; no tab: forbidden."""
    from core.menus import admin_tabs

    me = ident(request)
    tabs = [t for t in admin_tabs(request, {"me": me, "bi_me": getattr(request.state, "bi_me", None)}) if t["href"].startswith("/admin/")]
    if not me.is_admin or not tabs:
        return _forbidden(request)
    return RedirectResponse(tabs[0]["href"], status_code=303)


@router.get("/users")
async def users(request: Request, q: str = ""):
    me = ident(request)
    if not me.is_admin:
        return _forbidden(request)
    backend = request.app.state.backend
    try:
        rows = await backend.admin("GET", "/users", me, q=q)
        roles = sorted(await backend.admin("GET", "/roles", me))
    except BackendError as e:
        return render(request, "admin/forbidden.html", status_code=e.status, error=e)
    return render(request, "admin/users.html", users=rows, roles=roles, q=q, status=await _status(request))


@router.get("/roles")
async def roles(request: Request):
    """Every role and what it allows; administrators add their own (built-in roles come from configuration and packs)."""
    me = ident(request)
    if not me.is_admin:
        return _forbidden(request)
    backend = request.app.state.backend
    try:
        rows = await backend.admin("GET", "/role-definitions", me)
        packs = await backend.packs(me)
        roots = (await backend.admin("GET", "/sources/roots", me) or {}).get("roots", [])   # the choices of sources:declare:<root>
    except BackendError as e:
        return render(request, "admin/forbidden.html", status_code=e.status, error=e)
    kinds = sorted({k for p in packs for k in (p.get("kinds") or [])})
    return render(request, "admin/roles.html", roles=rows, kinds=kinds, packs=packs, roots=roots)


@router.post("/api/roles/{name}")
async def save_role(request: Request, name: str):
    body = await json_body(request)
    try:
        saved = await request.app.state.backend.admin("PUT", f"/role-definitions/{quote(name)}", ident(request), body)
    except BackendError as e:
        return _problem(e)
    _role_changed(request)
    return saved


@router.post("/api/roles/{name}/delete")
async def delete_role(request: Request, name: str):
    try:
        await request.app.state.backend.admin("DELETE", f"/role-definitions/{quote(name)}", ident(request))
    except BackendError as e:
        return _problem(e)
    _role_changed(request)
    return {"ok": True}


def _role_changed(request: Request) -> None:
    """A role's definition changed (its BI powers, kinds, raw, layout ...): what every holder may do changes, on every worker at once (QA3B-06).

    The shared stamp (core/user_stamps.py) makes every per-user copy on every worker older than the change: BI powers, packs, settings, layouts and
    the session check are read again at their next use."""
    bi_me = getattr(request.app.state, "bi_me", None)
    if bi_me is not None:
        bi_me.forget_all()
    else:
        stamps = getattr(request.app.state, "user_stamps", None)
        if stamps is not None:
            from core.user_stamps import EVERYONE

            stamps.touch(EVERYONE)


@router.get("/packs")
async def packs(request: Request):
    """Every pack on disk: loaded or not, switched on or off for everyone."""
    me = ident(request)
    if not me.is_admin:
        return _forbidden(request)
    try:
        rows = await request.app.state.backend.admin("GET", "/packs", me)
    except BackendError as e:
        return render(request, "admin/forbidden.html", status_code=e.status, error=e)
    try:                                        # the signed registry, when one is configured
        registry = await request.app.state.backend.admin("GET", "/registry", me)
    except BackendError as e:
        registry = {"configured": True, "error": e.detail, "packs": []}
    try:                                        # deployments and rollbacks, and the versions kept for a rollback
        history = await request.app.state.backend.admin("GET", "/packs/history", me, limit=30)
    except BackendError:
        history = {"history": [], "kept": {}}
    try:                                        # who sees the sample packs
        samples = await request.app.state.backend.admin("GET", "/packs/samples", me)
    except BackendError:
        samples = {"mode": "visible", "configured": "visible", "overridden": False, "samples": []}
    return render(request, "admin/packs.html", packs=rows, registry=registry, history=history, samples=samples,
                  deploy_max_mb=request.app.state.pack_upload_limit // 1048576)


@router.get("/packs/{name}")
async def pack_detail(request: Request, name: str):
    """One pack's page: its summary and state, what it extends and who needs it, its kinds (with an example record to open and the form),
    its Sutras, the connectors it names, its data loads, and its deploy history. Pieces the server cannot give (a pack that is not loaded
    has no kinds yet) are left out; only the pack itself being unknown is an error."""
    import asyncio
    me = ident(request)
    if not me.is_admin:
        return _forbidden(request)
    backend = request.app.state.backend
    try:
        rows = await backend.admin("GET", "/packs", me)
    except BackendError as e:
        return render(request, "admin/forbidden.html", status_code=e.page_status, error=e)
    row = next((p for p in rows if p.get("name") == name), None)
    if row is None:
        return render(request, "admin/forbidden.html", status_code=404,
                      error=BackendError(404, "DRS-1001", f"no pack named '{name}' is on disk or loaded"))
    q = quote(name)

    async def best(coro, fallback):
        try:
            return await coro
        except BackendError:
            return fallback
    loaded = bool(row.get("loaded"))
    detail, overview, sources, expectations, loads, history, coverage, readme = await asyncio.gather(
        best(backend.admin("GET", f"/packs/{q}/detail", me), {}) if loaded else asyncio.sleep(0, {}),
        best(backend.pack_overview(name, me), {}) if loaded else asyncio.sleep(0, {}),
        best(backend.admin("GET", f"/packs/{q}/datasource", me), {}) if loaded else asyncio.sleep(0, {}),
        best(backend.admin("GET", f"/loads/{q}/expectations", me), {}) if loaded else asyncio.sleep(0, {}),
        best(backend.admin("GET", f"/loads/{q}", me, limit=3), {}) if loaded else asyncio.sleep(0, {}),
        best(backend.admin("GET", "/packs/history", me, limit=30, pack=name), {"history": [], "kept": {}}),
        best(backend.pack_coverage(name, me), {}) if loaded else asyncio.sleep(0, {}),
        _pack_readme(backend, name, me) if loaded else asyncio.sleep(0, {}))
    examples = {k.get("kind"): k.get("example") for k in (overview or {}).get("kinds", [])}
    every = {p.get("name") for p in rows}
    return render(request, "admin/pack_detail.html", p=row, d=detail or {}, examples=examples, sources=sources or {}, expectations=expectations or {},
                  loads=(loads or {}).get("loads", []), history=history.get("history", []), kept=(history.get("kept") or {}).get(name, []),
                  known_packs=every, coverage=(coverage or {}).get("kinds", []), readme=await _readme_html(request, name, readme or {}),
                  status=await _status(request))


async def _pack_readme(backend, name: str, me) -> dict:
    """The pack's README from the server; none (an older server, a pack without one) leaves the section out, never the page."""
    try:
        r = await backend.pack_readme(name, me)
    except Exception:                            # noqa: BLE001
        return {}
    return r if isinstance(r, dict) else {}


async def _readme_html(request: Request, name: str, readme: dict) -> dict:
    """The pack's README for its page: its front matter and its markdown as HTML (links into the help centre where they can go)."""
    if not readme.get("markdown"):
        return {}
    from core import readmes
    from routes.common import library
    lib = await library(request)
    return {"meta": readme.get("meta") or {}, "html": readmes.render(readme["markdown"], None, lib, request.app.state.docs_dir)}


@router.get("/api/packs/{name}/readme")
async def pack_readme(request: Request, name: str):
    """A pack's README as the server gives it (front matter and markdown): what Admin -> Packs shows, and for tools."""
    try:
        return await request.app.state.backend.pack_readme(name, ident(request))
    except BackendError as e:
        return JSONResponse({"error": e.detail, "code": e.code}, status_code=e.status)


@router.post("/api/pack-samples")
async def set_pack_samples(request: Request):
    """Hide the sample packs from business users (``developers``), from everyone (``hidden``), or show them (``visible``); ``default``
    removes the saved setting so the server's ``drishti.packs.samples`` decides. Saved and audited by the server."""
    body = await json_body(request)
    try:
        out = await request.app.state.backend.admin("PUT", "/packs/samples", ident(request), {"mode": str(body.get("mode", ""))})
    except BackendError as e:
        return _problem(e)
    request.app.state.packs.forget_all()        # every user's packs, examples and menus change
    return out


@router.post("/api/packs/deploy")
async def deploy_upload(request: Request):
    """Sends a pack archive (the raw body) to the server to be verified and previewed; nothing changes until it is confirmed."""
    me = ident(request)
    if not me.is_admin:
        return JSONResponse({"code": "DRS-5002", "detail": "administrators only"}, status_code=403)
    kind = (request.headers.get("content-type") or "").split(";")[0].strip().lower()
    if kind != "application/octet-stream":
        raise BodyError(415, "send the archive as application/octet-stream")
    data = await limited_body(request, request.app.state.pack_upload_limit, "the pack archive")
    if not data:
        raise BodyError(400, "choose an archive (.tar.gz or .zip)")
    headers = {k: v for k, v in ((h, request.headers.get(h)) for h in ("X-Drishti-Filename", "X-Drishti-Sha256", "X-Drishti-Signature", "X-Drishti-Publisher")) if v}
    try:
        return await request.app.state.backend.admin_upload("/packs/deploy", me, data, headers)
    except BackendError as e:
        return _problem(e)


@router.get("/api/packs/{name}/data")
async def data_targets(request: Request, name: str):
    """Load data: the kinds of the pack the browser can load into its File connector, and where each goes."""
    try:
        return await request.app.state.backend.admin("GET", f"/packs/{quote(name)}/data", ident(request))
    except BackendError as e:
        return _problem(e)


@router.post("/api/packs/{name}/data")
async def data_load(request: Request, name: str):
    """Load data: the browser sends the whole file (a JSON array or JSON Lines) as the body; it is streamed on to the server as it arrives
    (never held here), which writes it into the pack's File connector and announces the load. Administrators only."""
    me = ident(request)
    if not me.is_admin:
        return JSONResponse({"code": "DRS-5002", "detail": "administrators only"}, status_code=403)
    kind = (request.headers.get("content-type") or "").split(";")[0].strip().lower()
    if kind != "application/octet-stream":
        raise BodyError(415, "send the file as application/octet-stream")
    cap = int(request.app.state.settings.get("builder.pack_load_max_mb", 2048)) * 1048576
    size = int(request.headers.get("content-length") or 0)
    if size > cap:
        raise BodyError(413, f"the file is over {cap // 1048576} MB (builder.pack_load_max_mb)")
    seen = 0

    async def chunks():
        nonlocal seen
        async for c in request.stream():
            seen += len(c)
            if seen > cap:
                raise BodyError(413, f"the file is over {cap // 1048576} MB (builder.pack_load_max_mb)")
            yield c
    q = request.query_params
    try:
        return await request.app.state.backend.admin_stream_upload(f"/packs/{quote(name)}/data", me, chunks(),
                                                                   {"kind": q.get("kind"), "date": q.get("date"), "file": q.get("file")})
    except BackendError as e:
        return _problem(e)


@router.post("/api/packs/deploy/{upload_id}")
async def deploy_confirm(request: Request, upload_id: str):
    """Deploys a verified upload; the server restarts in place to read it (and puts the old files back if it cannot start)."""
    body = await json_body(request)
    try:
        out = await request.app.state.backend.admin("POST", f"/packs/deploy/{quote(upload_id)}", ident(request),
                                                     timeout=60.0, acceptBreaking="true" if body.get("acceptBreaking") else "false")
    except BackendError as e:
        return _problem(e)
    request.app.state.packs.forget_all()
    return out


@router.delete("/api/packs/deploy/{upload_id}")
async def deploy_discard(request: Request, upload_id: str):
    try:
        return await request.app.state.backend.admin("DELETE", f"/packs/deploy/{quote(upload_id)}", ident(request))
    except BackendError as e:
        return _problem(e)


@router.get("/api/packs/stamp")
async def packs_stamp(request: Request):
    """What the Packs page polls every few seconds: one short row per pack and a digest of them (the page offers a refresh when it moves)."""
    try:
        listing = await request.app.state.backend.admin("GET", "/packs", ident(request))
    except BackendError as e:
        return _problem(e)
    rows = [{"name": p.get("name"), "version": p.get("version"), "loaded": p.get("loaded"), "enabled": p.get("enabled"), "problem": p.get("problem"),
             "sutraProblems": len(p.get("sutraProblems") or []), "updatedAt": p.get("updatedAt")} for p in listing]
    digest = hashlib.sha1(json.dumps(rows, sort_keys=True, default=str).encode()).hexdigest()
    return {"stamp": digest, "rows": rows}


@router.get("/api/packs/history")
async def deploy_history(request: Request, pack: str = ""):
    try:
        return await request.app.state.backend.admin("GET", "/packs/history", ident(request), limit=100, **({"pack": pack} if pack else {}))
    except BackendError as e:
        return _problem(e)


@router.post("/api/packs/{name}/rollback")
async def deploy_rollback(request: Request, name: str):
    """Goes back to a kept version of a pack (``{version}``: one of the kept versions, or ``shipped``; none: the newest kept)."""
    body = await json_body(request)
    params = {"version": str(body["version"])} if body.get("version") else {}
    try:
        out = await request.app.state.backend.admin("POST", f"/packs/{quote(name)}/rollback", ident(request), timeout=60.0, **params)
    except BackendError as e:
        return _problem(e)
    request.app.state.packs.forget_all()
    return out


LOAD_STATES = {"on-time": "ok", "landed-late": "warn", "pending": "", "late": "bad", "missing": "bad", "failed": "bad"}


@router.get("/loads")
async def all_loads(request: Request):
    """Admin → Data loads: every loaded pack at a glance, with today's expectations (on time, late, missing) and its latest loads;
    each pack links to its own Data loads page."""
    import asyncio
    me = ident(request)
    if not me.is_admin:
        return _forbidden(request)
    backend = request.app.state.backend
    try:
        rows = await backend.admin("GET", "/packs", me)
    except BackendError as e:
        return render(request, "admin/forbidden.html", status_code=e.page_status, error=e)
    packs = [p for p in (rows if isinstance(rows, list) else rows.get("packs", [])) if p.get("loaded")]

    async def one(p):
        name = p.get("name")
        try:
            history, expectations = await asyncio.gather(backend.admin("GET", f"/loads/{quote(name)}", me, limit=5),
                                                          backend.admin("GET", f"/loads/{quote(name)}/expectations", me))
            return {"name": name, "title": p.get("title") or name, "loads": history.get("loads", []),
                    "expectations": expectations.get("expectations", []), "error": None}
        except BackendError as e:
            return {"name": name, "title": p.get("title") or name, "loads": [], "expectations": [], "error": str(e)}
    summary = await asyncio.gather(*(one(p) for p in packs))
    attention = sum(1 for s in summary for x in s["expectations"] if x.get("state") in ("late", "missing", "failed"))
    return render(request, "admin/loads_all.html", packs=summary, attention=attention, states=LOAD_STATES, status=await _status(request),
                  **await _inbox_tab(request, me))


async def _inbox_tab(request: Request, me) -> dict:
    """The Data loads tabs' Inbox entry: shown while the data inbox runs somewhere, with the server's count of failed files on it."""
    from core import engines
    if not engines.engine_available("dataload"):
        return {"inbox_shown": False, "inbox_failed": 0}
    try:
        st = await request.app.state.backend.admin("GET", "/dataload", me)
    except BackendError:
        return {"inbox_shown": True, "inbox_failed": 0}
    return {"inbox_shown": True, "inbox_failed": ((st or {}).get("board") or {}).get("failedTotal") or 0}


@router.get("/loads/inbox")
async def loads_inbox(request: Request, partial: int = 0):
    """Admin → Data loads → Inbox (DATA_LAKE_GUIDE.md section 3.1, mock-up A): the status board of the data inbox, three columns that follow
    the folders (Waiting inbox/, Loading inprocess/<run>/, Last cycles outbox/), failures with Retry, duplicates, the rules and settings.
    Every figure is the server's (GET /api/v1/admin/dataload); ``partial=1`` is the board alone, for the page's own refresh."""
    me = ident(request)
    if not me.is_admin:
        return _forbidden(request)
    error = None
    try:
        st = await request.app.state.backend.admin("GET", "/dataload", me)
    except BackendError as e:
        if e.status in (401, 403):
            return render(request, "admin/forbidden.html", status_code=e.page_status, error=e)
        st, error = {}, e
    if partial:
        return render(request, "admin/_inbox_body.html", st=st, error=error)
    return render(request, "admin/inbox.html", st=st, error=error, status=await _status(request), inbox_shown=True,
                  inbox_failed=(st.get("board") or {}).get("failedTotal") or 0)


@router.get("/loads/feeds")
async def loads_feeds(request: Request):
    """Admin → Data loads → Feeds (docs/guides/WORLD_DATA_GUIDE.md section 19.6): every data feed with its last run, last success, rows, duration,
    failures since the last success and the last error, Run now, and the latest runs of the ledger. Every figure is the server's
    (GET /api/v1/admin/feeds, from config/feeds and <data>/datafeeds/ledger.jsonl)."""
    me = ident(request)
    if not me.is_admin:
        return _forbidden(request)
    error = None
    try:
        st = await request.app.state.backend.admin("GET", "/feeds?runs=30", me)
    except BackendError as e:
        if e.status in (401, 403):
            return render(request, "admin/forbidden.html", status_code=e.page_status, error=e)
        st, error = {}, e
    return render(request, "admin/feeds.html", st=st or {}, error=error, status=await _status(request), feeds_failing=(st or {}).get("failing") or 0,
                  **await _inbox_tab(request, me))


@router.post("/api/feeds/{feed}/run")
async def feeds_run(request: Request, feed: str):
    """Run now: the server starts the feed in the background, or says a run of it is in progress."""
    me = ident(request)
    if not me.is_admin:
        return _admins_only()
    if not feed.replace("-", "").isalnum() or feed != feed.lower():
        return JSONResponse({"detail": "not a feed's name"}, status_code=400)
    try:
        return await request.app.state.backend.admin("POST", f"/feeds/{feed}/run", me, {})
    except BackendError as e:
        return _problem(e)


@router.get("/loads/upload")
async def loads_upload(request: Request):
    """Admin → Data loads → Upload (DATA_LAKE_GUIDE.md section 3.5, mock-up B): a file, its .ready built from the form, checked and pushed. The page
    is drawn empty; drishti_admin-ready.js asks the server through the routes below, and every rule is the server's."""
    me = ident(request)
    if not me.is_admin:
        return _forbidden(request)
    return render(request, "admin/upload.html", status=await _status(request), **await _inbox_tab(request, me))


@router.get("/api/dataload/choices")
async def dataload_choices(request: Request):
    """The pickers: lakes, tables with their kind and pack, files in the inbox folder with no marker, the facts above the form."""
    me = ident(request)
    if not me.is_admin:
        return _admins_only()
    try:
        return await request.app.state.backend.admin("GET", "/dataload/choices", me)
    except BackendError as e:
        return _problem(e)


@router.post("/api/dataload/upload")
async def dataload_upload(request: Request, file: str = ""):
    """The file, streamed on to the server as it arrives: the console holds none of it. The server writes it to its staging folder."""
    me = ident(request)
    if not me.is_admin:
        return _admins_only()
    if (request.headers.get("content-type") or "").split(";")[0].strip().lower() != "application/octet-stream":
        raise BodyError(415, "send the file as application/octet-stream")

    async def chunks():
        async for c in request.stream():
            yield c
    try:
        return await request.app.state.backend.admin_stream_upload("/dataload/upload", me, chunks(), {"file": file})
    except BackendError as e:
        return _problem(e)


@router.delete("/api/dataload/upload/{uid}")
async def dataload_discard(request: Request, uid: str):
    """An upload dropped from the staging folder (its owner's only)."""
    me = ident(request)
    if not me.is_admin:
        return _admins_only()
    try:
        return await request.app.state.backend.admin("DELETE", "/dataload/upload/" + quote(uid, safe=""), me)
    except BackendError as e:
        return _problem(e)


@router.get("/api/dataload/item/{uid}")
async def dataload_item(request: Request, uid: str):
    """A file's state: its SHA-256 and rows when computed, with progress until then."""
    me = ident(request)
    if not me.is_admin:
        return _admins_only()
    try:
        return await request.app.state.backend.admin("GET", "/dataload/item/" + quote(uid, safe=""), me)
    except BackendError as e:
        return _problem(e)


@router.post("/api/dataload/pick")
async def dataload_pick(request: Request):
    """Pick a file already in the inbox folder."""
    me = ident(request)
    if not me.is_admin:
        return _admins_only()
    try:
        return await request.app.state.backend.admin("POST", "/dataload/pick", me, await json_body(request))
    except BackendError as e:
        return _problem(e)


@router.post("/api/dataload/ready/{action}")
async def dataload_ready(request: Request, action: str):
    """The .ready: preview, check, read (a .ready someone already has) and push; the same server endpoints as drishti.py dataload ready."""
    me = ident(request)
    if not me.is_admin:
        return _admins_only()
    if action not in ("preview", "check", "read", "push"):
        return JSONResponse({"detail": "not found"}, status_code=404)
    try:
        return await request.app.state.backend.admin("POST", "/dataload/ready/" + action, me, await json_body(request))
    except BackendError as e:
        return _problem(e)


@router.post("/api/dataload/run")
async def dataload_run(request: Request):
    """Load now: the server starts a cycle, or answers skipped while a run still loads (runs never overlap); the page says which."""
    me = ident(request)
    if not me.is_admin:
        return _admins_only()
    try:
        return await request.app.state.backend.admin("POST", "/dataload/run", me, {})
    except BackendError as e:
        return _problem(e)


@router.post("/api/dataload/retry")
async def dataload_retry(request: Request):
    """Retry: a failed file and its marker back into the inbox (the next cycle or Load now loads it)."""
    body = await json_body(request)
    me = ident(request)
    if not me.is_admin:
        return _admins_only()
    name = str(body.get("file") or "").strip() if isinstance(body, dict) else ""
    if not name:
        return JSONResponse({"code": "DRS-5001", "detail": "give the failed file's name"}, status_code=400)
    try:
        return await request.app.state.backend.admin("POST", "/dataload/retry", me, {"file": name})
    except BackendError as e:
        return _problem(e)


@router.post("/api/dataload/undo")
async def dataload_undo(request: Request):
    """Undo a load by its id (DATA_LAKE_GUIDE.md section 5.5): without ``confirm`` what would be undone (nothing changes); with
    ``confirm`` equal to the load id, the undo itself, as the server answers it."""
    body = await json_body(request)
    me = ident(request)
    if not me.is_admin:
        return _admins_only()
    load_id = str(body.get("loadId") or "").strip() if isinstance(body, dict) else ""
    if not load_id:
        return JSONResponse({"code": "DRS-5001", "detail": "give the load's id"}, status_code=400)
    data = {"loadId": load_id}
    if isinstance(body, dict) and body.get("confirm"):
        data["confirm"] = str(body["confirm"]).strip()
    if isinstance(body, dict) and body.get("lake"):
        data["lake"] = str(body["lake"]).strip()       # else the server finds the load's lake in the ledger
    try:
        return await request.app.state.backend.admin("POST", "/dataload/undo", me, data)
    except BackendError as e:
        return _problem(e)


@router.get("/api/dataload/report")
async def dataload_report(request: Request, path: str = ""):
    """A report the board links to (a file's .loaded.json or .failed.json, a loader's summary or rejects), as the server gives it."""
    me = ident(request)
    if not me.is_admin:
        return _admins_only()
    try:
        # the query in the address: admin()'s own first argument is called path
        return await request.app.state.backend.admin("GET", "/dataload/report?path=" + quote(path, safe="/"), me)
    except BackendError as e:
        return _problem(e)


@router.get("/packs/{name}/loads")
async def pack_loads(request: Request, name: str, kind: str = "", status: str = "", date: str = ""):
    """Admin → Packs → Data loads: the pack's load history (filters: kind, status, date), what it expects and today's state, and the
    expectation settings. Everything is read from the server; the page works without scripts (filters are a plain GET form)."""
    me = ident(request)
    if not me.is_admin:
        return _forbidden(request)
    backend = request.app.state.backend
    params = {k: v for k, v in (("kind", kind), ("status", status), ("date", date)) if v}
    try:
        history = await backend.admin("GET", f"/loads/{quote(name)}", me, limit=200, **params)
        expectations = await backend.admin("GET", f"/loads/{quote(name)}/expectations", me)
        config = await backend.admin("GET", f"/loads/{quote(name)}/config", me)
    except BackendError as e:
        return render(request, "admin/forbidden.html", status_code=e.page_status, error=e)
    return render(request, "admin/loads.html", pack=name, loads=history.get("loads", []), kinds=history.get("kinds", []), expectations=expectations,
                  config=config, states=LOAD_STATES, f_kind=kind, f_status=status, f_date=date, status=await _status(request))


@router.post("/api/packs/{name}/loads")
async def announce_load(request: Request, name: str):
    """Announce a load from Admin -> Packs -> Data loads (2.9.7, O4): the same POST /api/v1/packs/{pack}/loads an ETL makes, as this
    administrator, with the console named as its source."""
    body = await json_body(request)
    me = ident(request)
    if not me.is_admin:
        return _forbidden(request)
    allowed = {k: body[k] for k in ("kind", "businessDate", "status", "rows", "batchId", "note") if body.get(k) not in (None, "")}
    allowed["source"] = "console"
    try:
        return await request.app.state.backend.announce_load(name, allowed, me)
    except BackendError as e:
        return _problem(e)


@router.put("/api/loads/{name}/config")
async def loads_config_save(request: Request, name: str):
    body = await json_body(request)
    try:
        return await request.app.state.backend.admin("PUT", f"/loads/{quote(name)}/config", ident(request), body)
    except BackendError as e:
        return _problem(e)


@router.delete("/api/loads/{name}/config")
async def loads_config_reset(request: Request, name: str):
    try:
        return await request.app.state.backend.admin("DELETE", f"/loads/{quote(name)}/config", ident(request))
    except BackendError as e:
        return _problem(e)


@router.get("/api/packs/{name}/datasource")
async def datasource_get(request: Request, name: str):
    try:
        return await request.app.state.backend.admin("GET", f"/packs/{quote(name)}/datasource", ident(request))
    except BackendError as e:
        return _problem(e)


@router.post("/api/packs/{name}")
async def switch_pack(request: Request, name: str):
    body = await json_body(request)
    try:
        out = await request.app.state.backend.admin("PUT", f"/packs/{quote(name)}", ident(request), {"enabled": bool(body.get("enabled"))})
    except BackendError as e:
        return _problem(e)
    request.app.state.packs.forget_all()                # every user's pack switcher changes
    return out


@router.post("/api/registry/{name}/{version}/install")
async def install_pack(request: Request, name: str, version: str):
    """Installs a pack version from the signed registry (the server verifies it), then loads or reloads it."""
    try:
        out = await request.app.state.backend.admin("POST", f"/registry/{quote(name)}/{quote(version)}/install", ident(request))
    except BackendError as e:
        return _problem(e)
    request.app.state.packs.forget_all()
    return out


@router.post("/api/registry/{name}/rollback")
async def rollback_pack(request: Request, name: str):
    try:
        out = await request.app.state.backend.admin("POST", f"/registry/{quote(name)}/rollback", ident(request))
    except BackendError as e:
        return _problem(e)
    request.app.state.packs.forget_all()
    return out


@router.post("/api/packs/{name}/lifecycle/{transition}")
async def pack_lifecycle(request: Request, name: str, transition: str):
    """Suspends or resumes a pack (docs/architecture/LIFECYCLE.md): suspended, its kinds and mnemonics answer 503 DRS-1037, its state kept."""
    if transition not in ("suspend", "resume"):
        return JSONResponse({"code": "DRS-5001", "detail": "a pack is suspended or resumed here"}, status_code=400)
    try:
        out = await request.app.state.backend.admin("POST", f"/packs/{quote(name)}/lifecycle/{transition}", ident(request))
    except BackendError as e:
        return _problem(e)
    request.app.state.packs.forget_all()
    return out


@router.post("/api/packs/{name}/{action}")
async def load_pack(request: Request, name: str, action: str):
    """Loads or unloads a pack: the server checks it, records it, and applies it now (no restart)."""
    if action not in ("load", "unload"):
        return JSONResponse({"code": "DRS-5001", "detail": "unknown action"}, status_code=400)
    try:
        out = await request.app.state.backend.admin("POST", f"/packs/{quote(name)}/{action}", ident(request))
    except BackendError as e:
        return _problem(e)
    request.app.state.packs.forget_all()
    return out


@router.get("/access")
async def access(request: Request, user: str = "", action: str = "", kind: str = "", id: str = "", to: str = "", limit: int = 200):
    """Who looked at what: views, raw documents, history, searches and CSV exports, newest first."""
    me = ident(request)
    if not me.is_admin:
        return _forbidden(request)
    f = {"user": user, "action": action, "kind": kind, "id": id, "from": request.query_params.get("from", ""), "to": to,
         "limit": max(1, min(limit, 5000))}
    params = {k: v for k, v in f.items() if v not in ("", None)}
    error, rows, stats = None, [], {}
    try:
        rows = await request.app.state.backend.admin("GET", "/access", me, **params)
        stats = await request.app.state.backend.admin("GET", "/access/stats", me)
    except BackendError as e:
        error = e
    return render(request, "admin/access.html", rows=rows, f=f, stats=stats, error=error)


@router.get("/tokens")
async def tokens(request: Request):
    """Every personal API token (never a secret), with revoke."""
    me = ident(request)
    if not me.is_admin:
        return _forbidden(request)
    try:
        rows = await request.app.state.backend.admin("GET", "/tokens", me)
    except BackendError as e:
        return render(request, "admin/forbidden.html", status_code=e.status, error=e)
    return render(request, "admin/tokens.html", tokens=rows)


@router.post("/api/tokens/{id_}/revoke")
async def revoke_any_token(request: Request, id_: str):
    try:
        await request.app.state.backend.admin("DELETE", f"/tokens/{quote(id_)}", ident(request))
    except BackendError as e:
        return _problem(e)
    return {"ok": True}


@router.get("/audit")
async def audit(request: Request, subject: str = "", limit: int = 200):
    me = ident(request)
    if not me.is_admin:
        return _forbidden(request)
    try:
        events = await request.app.state.backend.admin("GET", "/audit", me, limit=limit, subject=subject)
    except BackendError as e:
        return render(request, "admin/forbidden.html", status_code=e.status, error=e)
    return render(request, "admin/audit.html", events=events, subject=subject)


HEALTH_WAIT_SECONDS = 30.0


@router.post("/api/busy/override")
async def busy_override(request: Request):
    """Busy protection's operator override (OPERATIONS_GUIDE.md, "Busy protection"): ``automatic``, ``open`` (let everything through) or ``hold``
    (hold all new heavy work), with a reason and the minutes it lasts; the server checks, applies and audits it, and ends it by itself."""
    body = await json_body(request)
    try:
        minutes = int(body.get("minutes") or 0)
    except (TypeError, ValueError):
        minutes = 0
    try:
        return await request.app.state.backend.admin("PUT", "/busy/override", ident(request),
                                                     {"mode": str(body.get("mode", "")), "reason": str(body.get("reason", "")), "minutes": minutes})
    except BackendError as e:
        return _problem(e)


def module_notes(health: dict) -> list[dict]:
    """What the modules' engines add to the health answer for people to read (``HealthFigures``): every figure whose key ends in ``Warnings`` or
    ``NotMade`` and that holds rows (what -> why). The title is the key in words; the console names no module's figure."""
    return [{"key": k, "title": re.sub(r"(?<=[a-z0-9])(?=[A-Z])", " ", k).capitalize(), "rows": v}
            for k, v in health.items() if k.endswith(("Warnings", "NotMade")) and isinstance(v, dict) and v]


@router.get("/health")
async def health(request: Request, partial: int = 0):
    """Connector and pack health (admins): the page, or only its body for the page's own refresh."""
    me = ident(request)
    if not me.is_admin:
        return _forbidden(request)
    try:
        # Health is the page an administrator opens when the server is struggling, and it measures (the connectors, the temp folders): it is
        # given 30 s, not the console's usual 5 s, so a loaded server's answer is shown instead of a 504
        data = await request.app.state.backend.admin("GET", "/health", me, timeout=HEALTH_WAIT_SECONDS)
    except BackendError as e:
        return render(request, "admin/forbidden.html", status_code=e.status, error=e)
    # Only a connector (a file under config/connectors) has a page: a source a plugin runs on its own (file, demo) does not.
    try:
        rows = await request.app.state.backend.admin("GET", "/connectors", me)
        items = rows.get("connectors", rows) if isinstance(rows, dict) else rows
        connectors = {c.get("name") for c in items or [] if isinstance(c, dict)}
    except BackendError:
        connectors = set()
    from core import channel_relay, external_lib, tmpdir
    events_health = await _events_health(request, me)

    return render(request, "admin/_health_body.html" if partial else "admin/health.html", h=data, module_notes=module_notes(data), connectors=connectors, console_tmp=tmpdir.info(), console_ext=external_lib.info(),
                  watch=request.app.state.backend_watch.snapshot(), relay=channel_relay.stats(request.app), server_facts=request.app.state.server_facts.health(),
                  console_cluster=(request.app.state.cluster.snapshot() if getattr(request.app.state, "cluster", None) is not None else None),
                  console_distribution=_console_distribution(request.app), events_health=events_health)


async def _events_health(request: Request, me) -> dict:
    """The Drishti Events line: off while the console has not joined (and then nothing is asked); joined, what the server's Events Java
    client finds (connected, unreachable, or off when the server has not joined: then the Events button cannot get a ticket). A few
    seconds at most: the Events server is never on Health's critical path."""
    console = request.app.state.events
    if not console.enabled:
        return {"state": "off", "words": console.problem or "not joined (events.enabled is off)", "url": ""}
    try:
        server = await request.app.state.backend.admin("GET", "/events", me, timeout=4.0)
    except BackendError as e:
        server = {"state": "off", "words": "this server has no Events client"} if e.status == 404 else {"state": "unreachable", "words": f"{e.code}: {e.detail}"}
    state = server.get("state") or "off"
    words = server.get("words") or ""
    if state == "off" and console.mode == "ticket":
        words += "; the console signs people in with tickets, so its Events button cannot connect until the server joins (drishti.events.client.*)"
    # which sign-in the tickets use, said plainly: the console's mode and the server's must agree (no silent fallback either way)
    wanted = "id-token" if console.mode == "oidc" else "key"
    server_sign_in = server.get("signIn") or ""
    words += "; sign-in: " + ("the person's ID token, posted server to server" if wanted == "id-token" else "the application key (key mode)")
    if server_sign_in and server_sign_in != wanted:
        state = "misconfigured"
        words += (f"; the server mints with sign-in {server_sign_in} but the console needs {wanted}: set drishti.events.client.sign-in: {wanted}"
                  " (no ticket is given until they agree)")
    return {"state": state, "words": words, "url": console.url, "signIn": wanted}


def _console_distribution(app) -> dict:
    """This console's distribution for Health (docs/architecture/KERNEL_AND_MODULES.md) and the old keys it still reads."""
    d = app.state.editions.distribution
    return {**d.about(), "own": app.state.editions.own_distribution}


@router.get("/jobs")
async def jobs(request: Request):
    """/admin/jobs: the scheduled jobs of this server, the core's generated Jobs application (/genui/apps/jobs); an administrator's only."""
    if not ident(request).is_admin:
        return _forbidden(request)
    return RedirectResponse("/genui/apps/jobs", status_code=303)


@router.get("/caches")
async def caches(request: Request):
    """Every cache on the server (2.9.7: VaR, exposure, BI and pack access too), with the memory and disk totals; purge one, all, or a date."""
    me = ident(request)
    if not me.is_admin:
        return _forbidden(request)
    try:
        data = await request.app.state.backend.admin("GET", "/caches", me)
    except BackendError as e:
        return render(request, "admin/forbidden.html", status_code=e.status, error=e)
    view = data if isinstance(data, dict) else {"caches": data}        # a server before 2.9.7 answers a list of caches
    return render(request, "admin/caches.html", view=_cache_view(view), caches=view.get("caches") or [])


@router.get("/caches/hot")
async def caches_hot(request: Request, module: str = "", target: str = "", date: str = "", variant: str = ""):
    """Admin > Caches > Hot memory (i12 H11): tiers, entries, schedules and health from the server's /admin/hot routes."""
    me = ident(request)
    if not me.is_admin:
        return _forbidden(request)
    be = request.app.state.backend
    q = {"module": module, "target": target, "date": date, "variant": variant}
    status, health, schedules, budget, error, window = None, None, [], 0, None, None
    try:
        status = await be.admin("GET", "/hot", me, **{k: v for k, v in q.items() if v})
    except BackendError as e:
        error = f"{e.code}: {e.detail}" if e.status != 404 else None
    if status is not None:
        if target:
            try:   # the target's window: per date built, building, failed (why, retried when), waiting or on request; an older server has no such route
                window = await be.admin("GET", "/hot/window", me, target=target)
            except BackendError:
                window = None
        try:
            health = await be.admin("GET", "/hot/health", me)
            schedules = ((await be.admin("GET", "/hot/schedules", me)) or {}).get("schedules") or []
        except BackendError:
            pass
        try:   # the off-heap budget the bar is drawn against, when the server reports one (the mapped pool of the cache budget)
            caches = await be.admin("GET", "/caches", me)
            budget = max([(p.get("limitBytes") or 0) for p in ((caches or {}).get("memory") or {}).get("offHeap", []) if "mapped" in (p.get("pool") or "")] or [0])
        except BackendError:
            pass
    budgets = {}
    if status is not None:
        try:   # the drishti.hot.* budgets (resident bytes, disk max-gb, min-free-pct); an older server has no such route
            budgets = await be.admin("GET", "/hot/budgets", me) or {}
        except BackendError:
            pass
        if not budget and budgets:    # no cache-budget pool reported: draw against the hot budgets themselves
            budget = (budgets.get("residentMaxBytes") or 0) + int((budgets.get("diskMaxGb") or 0) * (1 << 30))
    entries = (status or {}).get("entries") or []
    counts = {t: sum(1 for e in entries if e.get("tier") == t) for t in ("RESIDENT", "MAPPED")}
    checks = sorted(str((e.get("stamp") or {}).get("checkedAt") or "") for e in entries)
    newest = (checks[-1][:16].replace("T", " ") if checks and checks[-1] else "")
    return render(request, "admin/caches_hot.html", status=status, entries=entries, health=health, schedules=schedules, budget=budget, budgets=budgets,
                  counts=counts, newest_check=newest, q=q, error=error, window=window)


@router.post("/api/hot/{action}")
async def hot_act(request: Request, action: str, target: str = "", date: str = "", variant: str = "", tier: str = "", at: str = ""):
    """Pin, unpin or load one hot entry (admin only; the server audits and refuses in its own words)."""
    if action not in ("pin", "unpin", "load"):
        return JSONResponse({"code": "DRS-4004", "detail": "unknown action"}, status_code=404)
    params = {k: v for k, v in (("target", target), ("date", date), ("variant", variant), ("tier", tier), ("at", at)) if v}
    try:
        return await request.app.state.backend.admin("POST", f"/hot/{action}", ident(request), **params)
    except BackendError as e:
        return _problem(e)


@router.delete("/api/hot/entries")
async def hot_evict(request: Request, module: str = "", target: str = "", date: str = "", variant: str = ""):
    """Evicts the hot entries matching the filter; the server requires at least one filter."""
    params = {k: v for k, v in (("module", module), ("target", target), ("date", date), ("variant", variant)) if v}
    try:
        return await request.app.state.backend.admin("DELETE", "/hot", ident(request), **params)
    except BackendError as e:
        return _problem(e)


_CACHE_KEYS = ("name", "owner", "type", "where", "path", "sizeBytes", "limitBytes", "entries", "limitEntries", "ttlSeconds",
               "oldestAgeSeconds", "hits", "misses", "freshness", "dates", "lastPurge", "stats")
_MEMORY_KEYS = ("budgetBytes", "usedBytes", "heapMaxBytes", "heapUsedBytes", "squeezed")
_DISK_KEYS = ("freeBytes", "guardBytes", "state", "folders")
_POOL_KEYS = ("pool", "weight", "limitBytes", "usedBytes", "members")
_SLICE_KEYS = ("id", "floorBytes", "ceilingBytes", "usedBytes", "borrowedBytes")


def _cache_view(view: dict) -> dict:
    """Every key the page reads present (a missing one is None), whatever the server's version."""
    rows = [{k: (r or {}).get(k) for k in _CACHE_KEYS} for r in (view.get("caches") or [])]
    mem = view.get("memory") or {}
    disk = view.get("disk") or {}
    pools = [{k: (r or {}).get(k) for k in _POOL_KEYS} for r in (mem.get("pools") or [])]            # the one budget's pools, the engines' among them
    slices = [{k: (sl or {}).get(k) for k in _SLICE_KEYS} for r in (mem.get("pools") or []) if (r or {}).get("pool") == "engines"
              for sl in (r.get("slices") or [])]                                                   # each engine's slice of the engines pool (the server computes them)
    off_heap = [{k: (r or {}).get(k) for k in ("pool", "limitBytes", "usedBytes")} for r in (mem.get("offHeap") or [])]
    return {"caches": rows, "pools": pools, "slices": slices, "offHeap": off_heap, "memory": {k: mem.get(k) for k in _MEMORY_KEYS} if mem else {},
            "disk": {**{k: disk.get(k) for k in _DISK_KEYS}, "folders": [{"name": f.get("name"), "usedBytes": f.get("usedBytes"),
                                                                       "limitBytes": f.get("limitBytes")} for f in (disk.get("folders") or [])]}
            if disk else {}}


# Admin -> Capacity (CLUSTER_GUIDE.md 9.7): the page, the planner and the live figures as JSON, and the workbook streamed. The server
# enforces the admin role on each; F1 opens the guide's section on the page.
CAPACITY_HELP = "/help/operations-monitor#146-admin--capacity-today-against-the-plan"


@router.get("/capacity")
async def capacity(request: Request):
    """Today against the plan (headroom, what breaks first, growth) and, behind Edit the plan, the planner; drishti_capacity.js evaluates."""
    me = ident(request)
    if not me.is_admin:
        return _forbidden(request)
    return render(request, "admin/capacity.html", help_url=CAPACITY_HELP, status=await _status(request))


@router.get("/api/capacity")
async def capacity_plan(request: Request):
    """The planner (capacity/planner.yaml) as JSON."""
    try:
        return await request.app.state.backend.admin("GET", "/capacity", ident(request))
    except BackendError as e:
        return _problem(e)


@router.get("/api/capacity/live")
async def capacity_live(request: Request):
    """This server's measured figures, with when."""
    try:
        return await request.app.state.backend.admin("GET", "/capacity/live", ident(request))
    except BackendError as e:
        return _problem(e)


@router.get("/api/capacity/workbook.xlsx")
async def capacity_workbook(request: Request):
    """The planner workbook with the inputs given (``inputs=plan|live|both`` and any input by name), streamed from the server; audited there."""
    from core.workbook_stream import stream

    params = {k: v for k, v in request.query_params.items()}
    return await stream(request, "/admin/capacity.xlsx", params, "capacity.xlsx")


@router.get("/caches/{name}/dates")
async def cache_dates(request: Request, name: str):
    """One cache's business dates, as an HTML fragment for the page's drill-down (2.9.7)."""
    me = ident(request)
    if not me.is_admin:
        return _forbidden(request)
    try:
        dates = await request.app.state.backend.admin("GET", f"/caches/{quote(name)}/dates", me)
        keys = ("date", "businessDate", "state", "sizeBytes", "entries", "files", "partitions", "versions", "digest", "data", "builtAt", "lastUsedAt",
                "connector", "kind", "version", "reason", "at", "warning", "warningText")     # the id maps (2.9.7): why dropped, a map over the cap
        rows = [{k: (d or {}).get(k) for k in keys} for d in (dates or [])]
        return render(request, "admin/_cache_dates.html", name=name, dates=rows, error=None)
    except BackendError as e:
        return render(request, "admin/_cache_dates.html", name=name, dates=[], error=f"{e.code}: {e.message}" if hasattr(e, "message") else str(e))


@router.post("/api/caches/{name}/purge")
async def purge(request: Request, name: str, date: str = "", scope: str = "server"):
    """Purges one cache, all, or one business date of it; ``scope=cluster`` on every member too (2.9.7)."""
    params = {}
    if date:
        params["date"] = date
    if scope == "cluster":
        params["scope"] = "cluster"
    try:
        return await request.app.state.backend.admin("POST", f"/caches/{quote(name)}/purge", ident(request), **params)
    except BackendError as e:
        return _problem(e)


@router.post("/api/users")
async def create(request: Request):
    body = await json_body(request)
    try:
        return JSONResponse(await request.app.state.backend.admin("POST", "/users", ident(request), body), status_code=201)
    except BackendError as e:
        return _problem(e)


@router.post("/api/users/{username}/{action}")
async def act(request: Request, username: str, action: str):
    """``update`` (profile), ``enabled``, ``password`` (reset) or ``delete``. The user's sessions on this console are
    re-checked at their next request (other consoles within ``auth.recheck_seconds``)."""
    body = await json_body(request)
    me, backend, u = ident(request), request.app.state.backend, quote(username)
    try:
        if action == "update":
            return await backend.admin("PUT", f"/users/{u}", me, body)
        if action == "enabled":
            return await backend.admin("POST", f"/users/{u}/enabled", me, {"enabled": bool(body.get("enabled"))})
        if action == "password":
            return await backend.admin("POST", f"/users/{u}/password", me, {"password": body.get("password", "")})
        if action == "delete":
            await backend.admin("DELETE", f"/users/{u}", me)
            return {"ok": True}
    except BackendError as e:
        return _problem(e)
    finally:
        request.app.state.auth.forget(user=username)
    return JSONResponse({"code": "DRS-5001", "detail": "unknown action"}, status_code=400)


# -- Admin → White label (docs/guides/ADMIN_GUIDE.md, "White label"; KERNEL_AND_MODULES.md; mock-up white-label A) ------------------------------

@router.get("/white-label")
async def white_label_page(request: Request):
    """The distributions side by side (mock-up A): each distribution file of the server, compiled by the server, with its brand, theme, modules (and
    whether each is loaded here), lenses, menus, Home cards and Help title; the running one marked, with how to start each. Read only: a
    distribution is a file, changed in the file and taken at the next start (KERNEL_AND_MODULES.md section 6)."""
    me = ident(request)
    if not me.is_admin:
        return _forbidden(request)
    from core import modules as _mods
    from core.edition import Distribution
    eds = request.app.state.editions
    try:                                             # compiled by the server, never read here (THIN_CONSOLE_DESIGN.md, step S2)
        answer = await request.app.state.backend.admin("GET", "/distributions", me)
    except BackendError as e:
        return render(request, "admin/forbidden.html", status_code=e.status, error=e)
    rows, problems = [], [str(p) for p in (answer or {}).get("problems") or []]
    for doc in (answer or {}).get("distributions") or []:
        d = Distribution(doc)
        spec = d.filter or {}
        rows.append({"d": d, "running": d.id == eds.distribution.id, "start": str(doc.get("start") or d.name),
                     "modules": [{"id": m, "state": "loaded" if _mods.module_on(d.domains.get(m, m)) else "not loaded"} for m in d.modules],
                     "menus": (spec.get("menus") or {}).get("top") or [], "cards": d.home_cards,
                     "commands": len((spec.get("commands") or {}).get("allow") or [])})
    rows.sort(key=lambda r: (not r["running"], r["d"].id != "drishti.all", r["d"].id))
    return render(request, "admin/white_label.html", rows=rows, problems=problems, directory="the server's distribution folder", me=me,
                  own=eds.own_distribution, status=await _status(request))


# -- Admin → Data bindings (docs/guides/ADMIN_GUIDE.md, "Data bindings"; KERNEL_AND_MODULES.md section 5, mock-up A) ------------------------

@router.get("/bindings")
async def bindings_page(request: Request):
    """One row per kind: who needs it, what serves it in read order, its state (BOUND, AUTO, DEMO, STALE, MISMATCH, UNBOUND, COMPUTED), the
    functions an unserved required need switched off, the deprecated kinds: lists, and the proposals a second administrator decides. Every
    figure is the server's (GET /api/v1/admin/bindings); the page places them, drishti_admin-bindings.js sends a proposal or a decision."""
    me = ident(request)
    if not me.is_admin:
        return _forbidden(request)
    error = None
    try:
        st = await request.app.state.backend.admin("GET", "/bindings", me)
    except BackendError as e:
        if e.status in (401, 403):
            return render(request, "admin/forbidden.html", status_code=e.page_status, error=e)
        st, error = {}, e
    tables = []                       # the binding map: each kind's read connectors and the tables they read (GET /bindings/map)
    if not error:
        try:
            tables = (await request.app.state.backend.admin("GET", "/bindings/map", me) or {}).get("kinds", [])
        except BackendError:
            tables = []
    return render(request, "admin/bindings.html", st=st or {}, tables=tables, error=error, me=me, status=await _status(request))


@router.post("/api/bindings/{action}")
async def bindings_action(request: Request, action: str):
    """``propose`` {kind, binding, reason} · ``approve``/``reject`` {id, comment} · ``withdraw`` {id} · ``reload``: the server decides
    (administrators only, four eyes, audited) and refuses with words (DRS-1029, DRS-2007)."""
    me = ident(request)
    if not me.is_admin:
        return _admins_only()
    try:
        body = await json_body(request)
    except BodyError as e:
        return JSONResponse({"code": "DRS-5001", "detail": str(e)}, status_code=400)
    pid = quote(str(body.get("id") or ""), safe="")
    b = request.app.state.backend
    try:
        if action == "propose":
            binding = body.get("binding") if isinstance(body.get("binding"), dict) else None
            return await b.admin("POST", "/bindings/proposals", me, {"kind": str(body.get("kind") or ""), "binding": binding,
                                                                    "reason": str(body.get("reason") or "")[:500]})
        if action in ("approve", "reject"):
            return await b.admin("POST", f"/bindings/proposals/{pid}/{action}", me, {"comment": str(body.get("comment") or "")[:500]})
        if action == "withdraw":
            return await b.admin("POST", f"/bindings/proposals/{pid}/withdraw", me, {})
        if action == "reload":
            return await b.admin("POST", "/bindings/reload", me, {})
    except BackendError as e:
        return _problem(e)
    return JSONResponse({"code": "DRS-5001", "detail": "unknown action"}, status_code=400)


@router.post("/api/retry/{area}")
async def retry_now(request: Request, area: str):
    """Admin "Retry now" (administrators; audited by the server). ``area``: packs, connectors or all; the server tries again."""
    me = ident(request)
    if not me.is_admin:
        return JSONResponse({"code": "DRS-5002", "detail": "administrators only"}, status_code=403)
    body = await json_body(request)
    if area not in ("packs", "connectors", "all"):
        return JSONResponse({"code": "DRS-5001", "detail": "area must be packs, connectors or all"}, status_code=400)
    out: dict = {"area": area}
    try:
        params = {"name": body["name"]} if body.get("name") else {}
        out["server"] = await request.app.state.backend.admin("POST", f"/retry/{area}", me, **params)
    except BackendError as e:
        out["serverError"] = e.detail
    return out
