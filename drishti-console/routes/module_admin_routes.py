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
"""Admin -> Modules over the server's module list (``GET /api/v1/admin/modules``: what each module is, whether it is on, the switch), the
module console parts a module brings, and the page a module's path shows when the module is off or unknown (a plain 404). A module is a file
beside the server and a restart: nothing here installs, upgrades or removes one (docs/architecture/KERNEL_AND_MODULES.md)."""
from __future__ import annotations

from pathlib import Path
from urllib.parse import quote, unquote

from fastapi import APIRouter, Request
from fastapi.responses import FileResponse, JSONResponse, RedirectResponse, Response

from core.backend import BackendError
from core.csrf import BodyError, json_body
from core.module_api import forward as module_api_forward
from routes.common import ident, render

router = APIRouter(include_in_schema=False)


def _admin(request: Request):
    me = ident(request)
    return me if me is not None and me.is_admin else None


TABS = ("installed", "available", "access", "doors", "activity")

#: statuses that mean "this server does not know the endpoint" (a server from before the module set and the access view)
OLDER_SERVER = (404, 405, 501)
#: the two parts read as the administrator and the words said when the server is older than the part
PARTS = {"available": ("Available modules", "/modules/available"), "access": ("Access: modules by roles", "/modules/access"),
         "doors": ("Doors: every way into each module", "/modules/doors")}


async def read_part(backend, key: str, me) -> dict:
    """One Admin -> Modules part read from the server: ``{state: "ready", data}``; ``{state: "unavailable", pending}`` for a server that does not
    know the endpoint (an older one: the part says so in the one sentence of drishti-modules); ``{state: "error", pending, detail}`` for any other
    failure. Nothing here has a default answer: a part is drawn as the server answers, or not at all."""
    title, path = PARTS[key]
    pending = {"key": key, "title": title}
    try:
        return {"state": "ready", "data": await backend.admin("GET", path, me)}
    except BackendError as e:
        if e.status in OLDER_SERVER:
            return {"state": "unavailable", "pending": pending}
        return {"state": "error", "pending": pending, "detail": e.detail}


@router.get("/admin/modules")
async def modules_page(request: Request, module: str = "", tab: str = ""):
    """The modules of this installation: one row each (version, state, origin), the selected one's detail beside it."""
    me = _admin(request)
    if me is None:
        return render(request, "admin/forbidden.html", status_code=403)
    try:
        data, error = await request.app.state.backend.admin("GET", "/modules", me), None
    except BackendError as e:
        data, error = {}, e.detail
    mods = data.get("modules") or []
    chosen = next((m for m in mods if m.get("id") == module), mods[0] if mods else None)
    saved = await saved_needing_modules(request) if mods and any(m.get("state") != "loaded" or not m.get("on") for m in mods) else []
    backend = request.app.state.backend
    available = await read_part(backend, "available", me)                    # MM05/MM06: the packages the module folders hold beyond the set
    access = await read_part(backend, "access", me)                           # MM10/MM11
    doors = await read_part(backend, "doors", me)                             # S15 module doors: every door, the missing ones listed
    strip = [{"id": n.get("id"), "self": bool(n.get("self")), "routable": bool(n.get("up", True)), "fingerprint": n.get("fingerprint") or "",
              "agrees": bool(n.get("agrees", True))} for n in data.get("nodes") or []]
    return render(request, "admin/modules.html", data=data, error=error, chosen=chosen, saved=saved, me=me, available=available, access=access, doors=doors,
                  activity=await module_activity(request, me), strip=strip, tab=tab if tab in TABS else "installed")


@router.get("/admin/modules/setup")
async def modules_setup(request: Request):
    """The Shell's guided setup: Place (the folder and commands), Add (the packages the folders hold beyond the set, added with a reason), Grant (the
    Access tab) and Check (the same grid read as a person of a role). Each step is drawn from the server's answers; a server that does not know a part
    says so in the one sentence."""
    me = _admin(request)
    if me is None:
        return render(request, "admin/forbidden.html", status_code=403)
    backend = request.app.state.backend
    try:
        data, error = await backend.admin("GET", "/modules", me), None
    except BackendError as e:
        data, error = {}, e.detail
    available, access = await read_part(backend, "available", me), await read_part(backend, "access", me)
    placed = bool(data.get("modules"))
    addable = [a for a in (available.get("data") or {}).get("available") or [] if a.get("addable", True)] if available["state"] == "ready" else []
    granted = access["state"] == "ready" and any(m.get("rows") for m in (access["data"].get("modules") or []))
    def step(sid, title, about, done, part=None):
        state = "unavailable" if part is not None and part["state"] != "ready" else "done" if done else "current"
        return {"id": sid, "title": title, "about": about, "state": state}
    steps = [step("place", "Place", "Copy .dmod files into the module folder, or unzip a catalogue release there.", placed or bool(addable)),
             step("add", "Add", "Pick what to install on this cluster.", placed and not addable, available),
             step("grant", "Grant", "Say which roles may use each one.", granted, access),
             step("check", "Check", "See what each role is given.", False, access)]
    return render(request, "admin/modules_setup.html", data=data, error=error, steps=steps, available=available, access=access, addable=addable, me=me)


async def module_activity(request: Request, me) -> list[dict]:
    """The module events of the audit log, newest first (``module-switch`` today; ``module-add``, ``module-grant`` ... as the server records them): the
    Activity tab. An unreadable log leaves it empty, never the page broken."""
    try:
        events = await request.app.state.backend.admin("GET", "/audit", me, limit=500)
    except BackendError:
        return []
    return [e for e in events or [] if str(e.get("subject") or "").startswith("module/")][:200]


@router.post("/admin/api/modules/switch")
async def module_switch(request: Request):
    """One module switched on or off for the whole cluster, with its reason (``POST /api/v1/admin/modules``): the drawer's form. The server checks the
    administrator, the reason and the core, records it in the switch ledger and audits it; this passes the answer back."""
    me = _admin(request)
    if me is None:
        return JSONResponse({"code": "DRS-1001", "detail": "administrators only"}, status_code=403)
    try:
        body = await json_body(request, limit=2048)
    except BodyError as e:
        return JSONResponse({"code": "DRS-5001", "detail": str(e)}, status_code=400)
    try:
        got = await request.app.state.backend.admin("POST", "/modules", me, {"module": str(body.get("module") or ""), "enabled": bool(body.get("enabled")),
                                                                              "reason": str(body.get("reason") or "")})
    except BackendError as e:
        return JSONResponse({"code": e.code, "detail": e.detail}, status_code=e.status if 400 <= (e.status or 0) < 600 else 502)
    return JSONResponse(got, headers={"Cache-Control": "no-store"})


@router.post("/admin/api/modules/access")
async def module_access(request: Request):
    """One grant or deny for one module (``POST /api/v1/admin/modules`` with a ``grantee``): ``{module, grantee: "role:<r>" | "role:*", enabled, reason}``.
    The server checks the administrator, the reason and the role, writes the ledger rows (a grant also grants what the module requires), audits it as
    ``module-grant`` / ``module-deny`` (the Activity tab) and tells every console; this passes its answer back (``dependents`` on a deny)."""
    me = _admin(request)
    if me is None:
        return JSONResponse({"code": "DRS-1001", "detail": "administrators only"}, status_code=403)
    try:
        body = await json_body(request, limit=2048)
    except BodyError as e:
        return JSONResponse({"code": "DRS-5001", "detail": str(e)}, status_code=400)
    grantee = str(body.get("grantee") or "")
    if not grantee.startswith("role:"):
        return JSONResponse({"code": "DRS-5001", "detail": "the grantee is role:<role> or role:* (everyone)"}, status_code=400)
    try:
        got = await request.app.state.backend.admin("POST", "/modules", me, {"module": str(body.get("module") or ""), "enabled": bool(body.get("enabled")),
                                                                              "reason": str(body.get("reason") or ""), "grantee": grantee})
    except BackendError as e:
        return JSONResponse({"code": e.code, "detail": e.detail}, status_code=e.status if 400 <= (e.status or 0) < 600 else 502)
    request.app.state.packs.forget_all()                      # what every person may list may differ now (on every worker, at once)
    return JSONResponse(got, headers={"Cache-Control": "no-store"})


async def _set_change(request: Request, action: str, fields: tuple) -> JSONResponse:
    """One add or remove of a module of the set (``POST /api/v1/admin/modules/add|remove``): the form's ``{module, reason, ...}``. The server checks the
    administrator, the permission and the reason, refuses a cluster in words (409 DRS-1033), makes a proposal on a production installation (the answer's
    ``mode``) and audits it; this passes its answer, or its refusal in its own words, back."""
    me = _admin(request)
    if me is None:
        return JSONResponse({"code": "DRS-1001", "detail": "administrators only"}, status_code=403)
    try:
        body = await json_body(request, limit=4096)
    except BodyError as e:
        return JSONResponse({"code": "DRS-5001", "detail": str(e)}, status_code=400)
    send = {k: body.get(k) for k in fields if body.get(k)}
    send["module"] = str(body.get("module") or "")
    try:
        got = await request.app.state.backend.admin("POST", f"/modules/{action}", me, send)
    except BackendError as e:
        return JSONResponse({"code": e.code, "detail": e.detail}, status_code=e.status if 400 <= (e.status or 0) < 600 else 502)
    request.app.state.packs.forget_all()                      # what every person may list may differ now
    return JSONResponse(got, headers={"Cache-Control": "no-store"})


@router.post("/admin/api/modules/add")
async def module_add(request: Request):
    """The Available tab's Add: ``{module, reason, entitle?, goWithout?}``."""
    return await _set_change(request, "add", ("reason", "entitle", "goWithout"))


@router.post("/admin/api/modules/remove")
async def module_remove(request: Request):
    """The detail's Remove: ``{module, reason}``."""
    return await _set_change(request, "remove", ("reason",))


@router.post("/api/modules/refresh")
async def modules_refresh(request: Request):
    """The server told this person's browser (event ``modules`` on the live feed) that what they may list changed: forget the person's cached answer, on
    every worker, so the next page is drawn from the server's new answer without waiting for ``ui.user_cache_seconds``. Only the caller's own copy; nothing is
    kept per person here."""
    me = ident(request)
    if me is None:
        return JSONResponse({"code": "DRS-1001", "detail": "sign in first"}, status_code=401)
    request.app.state.packs.forget(me)
    return JSONResponse({"refreshed": True}, headers={"Cache-Control": "no-store"})


async def saved_needing_modules(request: Request) -> list[dict]:
    """Saved work (the Build home's kinds) that needs a module that is off or not installed: ``[{ref, name, kind, needs: [{module, words}]}]``;
    empty when the server or a source cannot say, so the page never breaks on it."""
    try:
        from core import build_registry
        reg = build_registry.loaded()
        rows = await build_registry.gather(request, [t for t in reg.types() if t.group != "work"])
        items = [it for v in rows.values() for it in v or []]
        found = await needs(request, [{"id": it.ref, "text": " ".join([it.name, it.kind, it.href, *it.uses, repr(it.extra)])} for it in items])
    except Exception:  # noqa: BLE001 - an unavailable source leaves the section empty
        return []
    return [{"ref": it.ref, "name": it.name, "kind": it.kind, "needs": found[it.ref]} for it in items if found.get(it.ref)]


def _hosted(request: Request, module: str):
    """The module's hosted console part when it is on for this request (its part active, the person's answer not saying it is off)."""
    from core import modules as _modules

    p = request.app.state.module_parts.part(module)
    return p if p is not None and _modules.module_on(module) else None


def _file(root: Path, rest: str, module: str, version: str, request: Request):
    """A static file of a module's part: read-only, the version in its path busts the cache (a year, immutable); 404 when it went."""
    f = (root / rest).resolve()
    if root.resolve() not in f.parents or not f.is_file():
        return Response(status_code=404, headers={"Cache-Control": "no-store"})
    from core import edition as _edition
    from core import modules as _modules

    need = _modules.lens_modules(_edition.current_lens())
    if need is not None and module not in need:                     # the person's lens does not use the module (today's asset rule)
        return Response(status_code=404, headers={"Cache-Control": "no-store"})
    p = request.app.state.module_parts.part(module)
    immutable = p is not None and bool(p.chash)                    # the URL names the content only when the server gave a hash
    return FileResponse(f, headers={"Cache-Control": "public, max-age=31536000, immutable" if immutable else "no-cache"})


@router.get("/api/modules/hosted")
async def hosted(request: Request):
    """What this console hosts now (the shell's open-tab check, section 12.4): the modules on and the ones off, with titles;
    nothing of any person."""
    s = request.app.state.module_parts.snapshot
    return JSONResponse({"hosted": {p.id: {"version": p.version, "title": p.title} for p in s.parts.values()},
                         "gone": {g.id: {"id": g.id, "title": g.title, "state": g.state} for g in s.gone.values()},
                         "refused": s.refused}, headers={"Cache-Control": "no-store"})


@router.api_route("/m/{module}/api/{rest:path}", methods=["GET", "POST", "PUT", "DELETE"])
async def module_api(request: Request, module: str, rest: str):
    """A hosted module's own API for its pages (the ``api('<path>')`` of its templates): ``/m/<id>/api/<path>`` forwarded to the server's
    ``/api/v1/<prefix>/<path>`` as the person, for the endpoints its ``plugin.yaml`` declares (``api.proxy``) and no others; any method it
    declares, a write checked as every console write is, the answer streamed (core/module_api.py, section 9.5). Gone with the module: 404."""
    p = _hosted(request, module)
    if p is None:
        return JSONResponse({"code": "DRS-1025", "detail": f"the module '{module}' is not on here"},
                            status_code=404, headers={"Cache-Control": "no-store"})
    return await module_api_forward(request, module, p.api, rest, request.app.state.backend, ident(request))


@router.get("/m/{module}/static/{version}/{rest:path}")
async def module_static(request: Request, module: str, version: str, rest: str):
    """A hosted module's static file (``console/static/``), at ``/m/<id>/static/<version>/<path>`` (section 9.7)."""
    p = _hosted(request, module)
    if p is None or p.tag != version:
        return Response(status_code=404, headers={"Cache-Control": "no-store"})
    return _file(p.folder / "console" / "static", rest, module, version, request)


@router.get("/m/{module}/elements/{lib}/{version}/{rest:path}")
async def module_elements(request: Request, module: str, lib: str, version: str, rest: str):
    """A hosted module's domain Elements library (``elements/<lib>/``), at ``/m/<id>/elements/<lib>/<version>/<path>`` (section 9.7)."""
    p = _hosted(request, module)
    if p is None or p.tag != version:
        return Response(status_code=404, headers={"Cache-Control": "no-store"})
    return _file(p.folder / "elements" / lib, rest, module, version, request)


@router.get("/m/{module}/{rest:path}")
async def module_page(request: Request, module: str, rest: str):
    """A module's page (sections 9.1 and 9.8): a hosted module's declared route, a composed page rendered from its own templates in its own
    environment or a Sutra route opened as the kernel's page of its word; else the route table's answer as the kernel's notice page
    (404: the module is off or unknown). Saved work that used it stays, marked."""
    me = ident(request)
    path = f"/m/{module}/{rest}"
    p = _hosted(request, module)
    if p is not None:
        raw = _raw_rest(request, module)
        for route in p.routes:
            params = route.match(rest) if raw is None else route.match(raw)
            if params is not None and raw is not None:
                params = {k: unquote(v) for k, v in params.items()}
            if params is not None and (out := render_route(request, p, route, params, me)) is not None:
                return out
    try:
        r = await request.app.state.backend._send("GET", "/modules/route", me, params={"path": path})
    except BackendError as e:
        r = {"status": 403 if e.status == 403 else 404, "module": module}      # 403: the person is not entitled (DRS-1027); 404: off or unknown
    status = int(r.get("status") or 404)
    if status == 200:
        status = 404                                                 # no such page of the module here
    resp = render(request, "module_unavailable.html", route=r, path=path, me=me, status_code=403 if status == 403 else 404)
    resp.headers["Cache-Control"] = "no-store"
    return resp


def _raw_rest(request: Request, module: str) -> str | None:
    """The rest of the address as it was sent, still encoded: a record id with a slash (a time zone, ``Africa%2FAbidjan``) is one segment
    there, as the route's address builder wrote it, while the decoded path would split it in two. None when the server gives no raw path."""
    raw = request.scope.get("raw_path")
    if not raw:
        return None
    text = raw.decode("latin-1").split("?", 1)[0]
    head = f"/m/{quote(module, safe='')}/"
    at = text.find(head)
    return text[at + len(head):] if at >= 0 else None


def render_route(request: Request, p, route, params: dict, me, canonical: str = ""):
    """One declared route drawn: a Sutra route opened as the kernel's page of its word, a composed page rendered from the module's own
    templates in its own environment. The page sees its path variables (``params``) and only the query parameters its route declares
    (``query:``: the first value of each, else its default), never the raw request. ``canonical``: the address an alias answers for
    (said as ``Link: <..>; rel="canonical"``). None for a route that draws nothing."""
    if route.sutra:                                              # tier 1: the kernel draws the Sutra (the word's own page)
        said = " ".join([route.function, *[v for v in params.values() if v]]).strip()
        return RedirectResponse("/go?q=" + quote(f"{said} <GO>"), status_code=302)
    if not route.page:
        return None
    from starlette.templating import Jinja2Templates

    env = request.app.state.module_parts.env(p, request.app.state.templates.env)
    query = route.read_query(request.query_params)
    resp = render(request, f"{p.id}:{route.page}", _templates=Jinja2Templates(env=env),
                  route={"id": route.id, "title": route.title, "query": query}, params=params, query=query, canonical=canonical, me=me)
    if canonical:
        resp.headers["Link"] = f'<{canonical}>; rel="canonical"'
    return resp


def alias_response(request: Request):
    """The page a declared alias address (``alias:`` of a module's route) answers, or None when no hosted module declares this path.
    The console asks it only after its own routes missed (core/notfound.py): an alias never shadows a kernel page. A module that went
    off answers as a missing page, as its canonical address does."""
    if request.method != "GET":
        return None
    hit = request.app.state.module_parts.alias(request.url.path)
    if hit is None:
        return None
    p, route, params = hit
    if _hosted(request, p.id) is None:
        return None
    return render_route(request, p, route, params, ident(request), canonical=route.url(p.id, **params))


async def needs(request: Request, items: list[dict]) -> dict:
    """What each saved item needs that is off or not installed ({id: [{module, title, state, words}]}): one call for a list; empty when the
    server cannot say (an older server), so a list never breaks."""
    if not items:
        return {}
    try:
        r = await request.app.state.backend._send("POST", "/modules/needs", ident(request), json={"items": items[:500]})
        return r.get("needs") or {}
    except BackendError:
        return {}
