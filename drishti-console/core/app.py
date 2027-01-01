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

"""Application factory: one FastAPI app serving pages, static assets and security headers."""
from __future__ import annotations

import logging
import os
import re
from pathlib import Path

import asyncio
from contextlib import asynccontextmanager

from fastapi import FastAPI
from fastapi.staticfiles import StaticFiles
from fastapi.templating import Jinja2Templates
from urllib.parse import quote


from fastapi.responses import JSONResponse, PlainTextResponse, RedirectResponse
from starlette.middleware.base import BaseHTTPMiddleware

from core.backend import drs_advice, drs_message
from core.edition import hidden_hint as _hidden_hint
from core.config import Settings
from core.nextpath import to_login
from core import base_path as _base_path
from core import elements_pin as _elements_pin
from core import live_rate
from drishti_sdk import version as _product_version

WEB = Path(__file__).resolve().parent.parent / "web"
_PAGE_KINDS = ("", "share", "datamap", "data", "form", "functions", "pack")      # missing.html for a console page, not an entity


ASSET_VERSION = _product_version.current(Path(__file__))   # this console build's own version (diagnostic; the UI shows the server's)


def _bounded(value, low: int, high: int, default: int) -> int:
    """A numeric setting held between two bounds; anything that is not a number is the default."""
    try:
        return max(low, min(high, int(float(value))))
    except (TypeError, ValueError):
        return default


def _console_data_dir(settings) -> Path:
    """The console's own folder under the data folder: ``backend.data_dir`` (``DRISHTI_CONSOLE_DATA_DIR``), else ``<data dir>/console``
    (``DRISHTI_DATA_DIR``, else the repository's ``data``). It holds what the console keeps between runs (``net/servers.json``)."""
    import os

    own = str(settings.get("backend.data_dir") or "").strip()
    if own:
        return Path(own)
    return Path(os.environ.get("DRISHTI_DATA_DIR") or (WEB.parent.parent / "data")) / "console"


def _seconds(value) -> float:
    """``backend.check_seconds``: how often the console asks its server if it is there; 0 turns the watch off."""
    try:
        return max(0.0, float(value))
    except (TypeError, ValueError):
        return 5.0


def asset_fingerprint() -> str:
    """A short hash of the scripts and stylesheets (names, sizes, times): part of every asset URL, so browsers fetch a
    changed file at once instead of running a cached old one against a newer server."""
    import hashlib

    from core import modules

    h = hashlib.sha1()
    roots = [WEB / "static"] + modules.static_dirs()                          # the modules' own files count too
    for folder, pattern in (("js", "*"), ("css", "*"), ("calc", "*"), ("elements", "*/drishti_*.js")):     # elements: each library's bundle
        for f in sorted(x for r in roots for x in (r / folder).glob(pattern)):
            st = f.stat()
            h.update(f"{f.name}:{st.st_size}:{st.st_mtime_ns};".encode())
    return h.hexdigest()[:8]
CSP = ("default-src 'self'; img-src 'self' data:; style-src 'self'; script-src 'self'; "
       "font-src 'self'; connect-src 'self'; frame-src 'self'; worker-src 'self'; frame-ancestors 'self'")
# Calc's Web Worker, and only it, may compile WebAssembly (Pyodide is CPython compiled to it): 'wasm-unsafe-eval', never
# 'unsafe-eval'. It loads scripts and data from this origin only, has no DOM, and reaches the page only by messages.
# It may also fetch only the console's static files and the runtime (connect-src names those two paths on this host),
# never an /api route: Calc code in the worker carries the user's session cookie, so any other route it could reach it
# would reach as the user (QA 2026-10-01 SEC-17). Its reads go by message to the page, which fetches an allow-listed few.
# The gallery's Playground frame (sandboxed, opaque origin): its scripts are inline (they are written into it); no network of any kind.
PLAYGROUND_FRAME = _elements_pin.URL + "/gallery/drishti_playground-frame.html"   # the vendored Drishti Elements gallery's sandbox frame
PLAYGROUND_CSP = ("default-src 'none'; script-src 'unsafe-inline' 'unsafe-eval'; style-src 'unsafe-inline'; img-src data:; font-src data:; "
                  "frame-ancestors 'self'")
WORKER_CSP = "default-src 'none'; script-src 'self' 'wasm-unsafe-eval'; connect-src {connect}"
_HOST = re.compile(r"^[A-Za-z0-9.\-]+(:\d{1,5})?$|^\[[0-9A-Fa-f:.]+\](:\d{1,5})?$")
WORKER = "/static/js/drishti_calc-worker.js"
# The Python runner of Drishti Elements (drishti-python, preview; core/browser_python.py): the second response with the worker policy above,
# the same policy as Calc's (one runtime, one pin, one policy shape). Off unless elements.python.enabled: then this address answers 404.
PYTHON_WORKER = _elements_pin.URL + "/elements/drishti-python/drishti_python-worker.js"   # routes/browser_python_routes.py names the same path
PYODIDE = "/pyodide/"
# The analytics worker of Drishti Elements (drishti-analytics, preview; core/browser_analytics.py): the third and last response with the worker
# policy above, in its second form.
# It runs our code and signed WebAssembly files without imports, never a person's code (no message carries code), so besides the static files
# it may reach the desktop routes, and only those (DESKTOP: the server's grants, forwarded under the person's session); no other /api route.
# Off unless elements.analytics.enabled: then this address answers 404.
ANALYTICS_WORKER = _elements_pin.URL + "/elements/drishti-analytics/drishti_analytics-worker.js"   # core/browser_analytics.py WORKER_PATH
DESKTOP = "/api/v1/desktop/"
#: every response that may compile WebAssembly, with the one path past /static/ each may fetch; a guard test holds no other path gets the exception
WORKER_REACH = {WORKER: PYODIDE, PYTHON_WORKER: PYODIDE, ANALYTICS_WORKER: DESKTOP}
WASM_WORKERS = tuple(WORKER_REACH)
# Wave B (ARCHITECTURE.md §28 P3): no BI page loads WebAssembly any more (Perspective and DuckDB-Wasm are gone); only the three workers above may compile it.
EMBED = "/embed/"                           # embedded views for other web applications: off unless embed.enabled (routes/embed_v2_routes.py)


PROTECTED = ("/t", "/playgrounds", "/bi", "/v/", "/sutra", "/go", "/form", "/studio", "/api/", "/admin", "/account", "/w", "/m", "/alerts", "/impact", "/s/", "/compare/", "/export/", "/pin/", "/p/", "/reports", "/build", "/share/", "/inbox", "/render/", "/approvals", "/review/", "/live/", "/genui/")
EXACT = ("/t", "/s")                        # pages whose path is a prefix of public ones (/s of /static)
# all a user whose password change is due may reach until it is done (besides public pages): QA 2026-10-01 SEC-06
WHILE_MUST_CHANGE = ("/account", "/account/password", "/logout")


from core import edition_gate as _edition_gate   # noqa: E402  (route gating by edition, lens and feature switch)
from core.user_cache import LRU  # noqa: E402  (the bounded per-person and per-pack-set stores)


def protected(path: str) -> bool:
    return path in EXACT or path.startswith(PROTECTED[1:])


def _real_backend(app) -> bool:
    """True when the console talks to its configured server(s): the edition is learned from them only, never from the network when a test
    has put a stand-in server in their place."""
    from core.backend import BackendClient
    from core.servers import Switch

    return isinstance(getattr(app.state, "backend", None), (BackendClient, Switch))


async def _edition_of(request, path: str) -> None:
    """The edition this request is seen through (core/edition.py): the instance's, or the person's lens (their ``lens`` setting, so it
    follows them across servers and workers); the lens also travels to the server on every backend call (X-Drishti-Lens)."""
    from core import edition as ed

    editions = request.app.state.editions
    lens = None
    if editions.lenses and request.state.identity is not None and not path.startswith(("/static/", PYODIDE, EMBED, "/healthz", "/readyz")):
        s = request.state.settings
        if s is None:
            from core.settings import changed_at
            try:
                s = await request.app.state.user_settings.get(request.app.state.backend, request.state.identity, changed_at(request))
            except Exception:  # noqa: BLE001 - no settings: no lens
                s = {}
        lens = (s or {}).get("lens")
    request.state.edition = editions.for_request(lens)
    ed.set_lens(request.state.edition.name if request.state.edition.lens else None)


async def _module_asset_refused(request, rel: str) -> str | None:
    """Why a static file of a domain module is not served to this request (core/modules.py): the module is off for the person; None for
    the core's files (most of them: asked without reading the session). Only a module's file costs the session check, to know the person.
    A lens never hides anything, so it is not asked."""
    from core import modules

    if modules.asset_module(rel) is None:
        return None
    lens = None
    auth = request.app.state.auth
    who = await auth.current(request.cookies.get(auth.cookie), request.app.state.backend)
    answer = None if who is None else (await request.app.state.packs.decisions(request.app.state.backend, who)).get("modules")
    token = modules.use_person(answer)           # bound for this check only: nothing after it reads the person through this file's request
    try:
        return modules.asset_refusal(rel, lens)
    finally:
        modules.reset_person(token)


class AuthGate(BaseHTTPMiddleware):
    """Resolves the caller's identity; with auth on, protected paths need a valid session."""

    async def dispatch(self, request, call_next):
        from core import servers

        catalogue = request.app.state.servers
        asked = request.query_params.get("srv")          # a shared link names its server
        picked = asked if catalogue.get(asked) else None
        servers.CURRENT.set(picked or catalogue.choose(request.cookies.get(servers.COOKIE)))
        request.state.server = catalogue.get(servers.current())
        request.state.servers = catalogue
        auth = request.app.state.auth
        if getattr(request.app.state, "cluster", None) is not None:
            # several servers (backend.urls): each session keeps to its server while that answers (core/cluster.py)
            import hashlib

            from core import cluster
            session = request.cookies.get(getattr(auth, "cookie", "")) or ""
            cluster.SESSION.set(hashlib.sha256(session.encode()).hexdigest()[:16] if session else "")
        # the session as the server knows it now (enabled, roles, password change due), not as the cookie remembers it
        path = request.url.path
        if not path.startswith(("/static/", PYODIDE, "/healthz", "/readyz")):   # the hosted modules: at most every few seconds
            from core import modules as _mods
            await request.app.state.module_parts.refresh(request.app.state.backend, _mods.state().loaded)
        if path.startswith("/static/") and (refused := await _module_asset_refused(request, path[len("/static/"):])) is not None:
            return PlainTextResponse(f"Not found: {refused}", status_code=404, headers={"Cache-Control": "no-store"})
        request.state.identity = (None if path.startswith(("/static/", PYODIDE, EMBED))   # /embed/: a bearer token, never the cookie (core/embed.py)
                                  else await auth.current(request.cookies.get(auth.cookie), request.app.state.backend))
        request.state.modules = None
        if request.state.identity is not None and not path.startswith(("/static/", PYODIDE, EMBED, "/healthz", "/readyz")):
            # the person's answer (core/modules.py): the modules not on, their lenses, the functions they may not use; every door asks it
            from core import modules as _modules
            request.state.modules = (await request.app.state.packs.decisions(request.app.state.backend, request.state.identity)).get("modules")
            _modules.use_person(request.state.modules)
        request.state.pack_switcher = []
        from core import asof

        stored = request.cookies.get(asof.COOKIE)
        pinned = request.query_params.get("asOf")
        request.state.asof = asof.set_current(pinned or stored)
        # a pinned link carries its own date and "known at" for this request only: the saved cookies are not read for it
        # and never written (a pin that names no instant has none, whatever the recipient's cookie holds)
        known = request.query_params.get("knownAt") if pinned else request.cookies.get(asof.KNOWN_COOKIE)
        request.state.known_at = asof.set_known(known) if request.state.asof != "live" else None
        request.state.pinned = bool(pinned) and request.state.asof != "live"
        # a stored date that is no date at all, or one the server refuses, is dropped: live, and the cookie is cleared
        # (QA 2026-10-01 GRAM-09: it used to break every page until it expired)
        request.state.asof_cleared = bool(stored) and not request.query_params.get("asOf") and asof.clean(stored) != stored.strip()
        request.state.business_date = None
        if not path.startswith(("/static/", PYODIDE, EMBED, "/api/", "/healthz", "/readyz", "/asof")):
            info = await request.app.state.business_dates.info(request.app.state.backend, request.state.identity, request.state.asof)
            if info.get("refused") and not request.query_params.get("asOf"):
                request.state.asof_cleared = True
                request.state.asof = asof.set_current("live")
                request.state.known_at = asof.set_known(None)
                info = await request.app.state.business_dates.info(request.app.state.backend, request.state.identity, "live")
            request.state.business_date = info
        request.state.settings = None
        request.state.bi_me = None
        request.state.person = None
        if request.state.identity is not None and not path.startswith(("/static/", PYODIDE, EMBED, "/healthz", "/readyz")):
            try:                                   # the server's decisions about the person (engines opened, grants; step S4)
                request.state.person = await request.app.state.packs.decisions(request.app.state.backend, request.state.identity)
            except Exception:  # noqa: BLE001 - no answer: nothing opened in its place
                request.state.person = {}
        if request.state.identity is not None and not path.startswith(("/static/", PYODIDE, EMBED, "/api/", "/healthz", "/readyz")):
            from core.settings import changed_at
            request.state.settings = await request.app.state.user_settings.get(request.app.state.backend, request.state.identity,
                                                                               changed_at(request))
            if not path.startswith("/bi/api/"):
                request.state.bi_me = await request.app.state.bi_me.get(request.app.state.backend, request.state.identity)
            try:
                request.state.pack_switcher = await request.app.state.packs.assigned(request.app.state.backend, request.state.identity)
            except Exception:  # noqa: BLE001 - the switcher is a convenience; never fail a page for it
                request.state.pack_switcher = []
            try:                                   # whether the server serves GenUI (kept a minute per server): the menus draw My boards only then
                from core import genui as _genui

                await _genui.refresh_ask(request)         # (asks GenUI first; Ask only while it is on)
            except Exception:  # noqa: BLE001 - a convenience; off until the server answers
                pass
            try:                                   # where a record of a kind opens: the server's published link map for this person (core/links.py)
                from core import links as _links

                await _links.refresh(request)
            except Exception:  # noqa: BLE001 - a convenience; no map means text where a link would be
                pass
        await _edition_of(request, path)
        need = None if path.startswith(("/static/", PYODIDE, EMBED)) or request.state.identity is None else _edition_gate.needs_data(path)
        if need is not None:                       # here, waiting for data: the page explains itself (200), an API call says why (409)
            if path.startswith("/api/") or "/api/" in path:
                return JSONResponse({"code": "DRS-1035", "title": "needs data", "detail": "DRS-1035 " + need["text"], "function": need["word"],
                                     "bindings": "/admin/bindings"}, status_code=409)
            from routes.common import render as _render

            return _render(request, "needs_data.html", need=need, path=path)
        why = None if path.startswith(("/static/", PYODIDE, EMBED)) else _edition_gate.hidden(request, request.state.edition, path)
        if why is not None and request.state.identity is not None:
            from core.notfound import not_found
            from starlette.exceptions import HTTPException

            return await not_found(request, HTTPException(404, why))
        if request.state.identity is None and protected(path):
            if path.startswith("/api/"):
                return JSONResponse({"code": "DRS-5010", "detail": "sign in first"}, status_code=401)
            response = RedirectResponse(to_login(request.url.path, request.url.query), status_code=303)
        elif request.state.identity is not None and request.state.identity.must_change and protected(path) \
                and path not in WHILE_MUST_CHANGE:
            if path.startswith("/api/") or request.method != "GET":
                return JSONResponse({"code": "DRS-6010", "detail": "choose a new password first (My account)"}, status_code=403)
            response = RedirectResponse("/account?must=1", status_code=303)
        else:
            response = await call_next(request)
        if picked and picked != request.cookies.get(servers.COOKIE):
            from routes.server_routes import choose

            choose(response, request, picked)
        if request.state.asof_cleared:
            response.delete_cookie(asof.COOKIE, path="/")
            response.delete_cookie(asof.KNOWN_COOKIE, path="/")
        stamp = getattr(request.state, "settings_changed_at", None)
        if stamp:                                  # a setting changed: every worker reads the settings again (core/settings.py)
            from core.settings import CHANGED_COOKIE
            response.set_cookie(CHANGED_COOKIE, f"{stamp:.6f}", path="/", httponly=True, samesite="lax",
                                secure=bool(getattr(request.app.state.auth, "secure_cookie", False)))
        return response


def worker_csp(host: str, base: str = "", reach: str = PYODIDE) -> str:
    """The worker's policy for the host the browser used (``base``: the console's URL sub-path, core/base_path.py; ``reach``: the one path besides
    /static/ the worker may fetch, WORKER_REACH). A host that is not plainly a host (nothing to trust in a header) gets 'none': the worker then
    cannot start, which is the safe failure."""
    host = (host or "").strip()
    if not _HOST.match(host):
        return WORKER_CSP.format(connect="'none'")
    return WORKER_CSP.format(connect=f"{host}{base}/static/ {host}{base}{reach}")


class AppEngines:
    """Each request, websocket and the lifespan (and the tasks it starts: the backend watch) of this app read this app's engines
    (core/engines.py State) and modules (core/modules.py State), never another app's of the same process: a module global here let a real stack's console, polling its
    server every few seconds, hide an engine's pages in a stand-in console of another browser test file in the same worker. Outermost but
    for core/base_path.py's BasePath."""

    def __init__(self, app):
        self.app = app

    async def __call__(self, scope, receive, send):
        from core import engines

        from core import modules

        editions = getattr(getattr(scope.get("app"), "state", None), "editions", None)
        token = engines.use(getattr(editions, "engines", None))
        mtoken = modules.use(getattr(editions, "modules", None))   # and its modules (core/modules.py State), the same way
        ptoken = modules.use_person(None)                          # the person's answer: set by the auth gate, never left from another request
        try:
            await self.app(scope, receive, send)
        finally:
            modules.reset_person(ptoken)
            modules.reset_use(mtoken)
            engines.reset_use(token)


class SecurityHeaders(BaseHTTPMiddleware):
    async def dispatch(self, request, call_next):
        path = request.url.path
        if path == PYTHON_WORKER and not getattr(request.app.state, "python_enabled", False) or \
                path == ANALYTICS_WORKER and not getattr(request.app.state, "analytics_enabled", False):
            return PlainTextResponse("Not found", status_code=404, headers={"Cache-Control": "no-store", "X-Content-Type-Options": "nosniff"})
        response = await call_next(request)
        from core import sandbox_edge

        reach = WORKER_REACH.get(path)
        if reach:
            policy = worker_csp(request.headers.get("host", ""), _base_path.of(request), reach)
        elif path == PLAYGROUND_FRAME:
            policy = PLAYGROUND_CSP
        else:
            policy = CSP
            events = getattr(request.app.state, "events", None)
            if events is not None and events.enabled:       # joined Drishti Events: its server is the one other address pages reach
                policy = policy.replace("connect-src 'self'", "connect-src 'self' " + events.csp_sources())
            # the page policy names the code sandbox's frames only while the server's status is ok (GenUI L3 contract 4.6)
            policy = sandbox_edge.page_csp(request.app, policy)
        response.headers.setdefault("Content-Security-Policy", policy)
        if path.startswith(PYODIDE) and response.status_code == 200:
            response.headers["Cache-Control"] = "public, max-age=31536000, immutable"   # the URL names the version
        if not path.startswith(("/static/", PYODIDE)) and path not in ("/favicon.ico", "/manifest.webmanifest"):
            # a person's page or answer is theirs: never kept by a shared proxy, never shown again from the browser's cache after sign-out
            response.headers.setdefault("Cache-Control", "private, no-store")
        response.headers.setdefault("X-Content-Type-Options", "nosniff")
        response.headers.setdefault("Referrer-Policy", "same-origin")
        response.headers.setdefault("X-Frame-Options", "SAMEORIGIN")
        return response



def _plugins_connector_actions(plugin: str) -> list:
    from core import plugins
    return plugins.connector_actions(plugin)


def create_app(settings: Settings) -> FastAPI:
    from core import tmpdir
    from core.edition import refuse_retired

    refuse_retired(settings)                                   # a retired settings name stops the start, naming the new key
    from core import modules as _modules_roots

    _modules_roots.configure(settings.get("plugins.dirs", ""), os.environ.get("DRISHTI_HOME"))   # the plugin roots (an application's install fills them)

    tmpdir.start(str(settings.get("tmp_dir", "") or ""))      # the console's own temp folder, before anything makes a temporary file
    from core import external_lib

    external_lib.activate(str(settings.get("external_lib", "") or ""))   # <base>/python importable (core/external_lib.py)
    from core.backend import BackendClient
    from core.auth import Auth
    from core.servers import Servers, Switch

    catalogue = Servers(settings)
    from routes import (admin_routes, alert_routes, api_routes, asof_routes, auth_routes, build_routes, pack_routes, connector_designer_routes, calc_routes, export_routes, help_routes, home_routes,
                        designer_routes, designer_grid_routes, dist_routes, layout_routes, monitor_routes, pivot_routes, report_routes, approval_routes, server_routes, ship_routes, studio_routes, terminal_routes,
                        workspace_routes, collab_routes, thread_routes, collab_admin_routes, embed_admin_routes, connector_routes, form_routes, role_home_routes)

    from routes import edition_routes
    from routes import quality_routes
    from routes import data_out_routes
    from routes import elements_routes, render_routes
    from routes import explain_routes, genui_app_routes, genui_routes
    from routes import admin_commands_routes, admin_engines_routes, artifact_routes, changes_routes, live_routes, compute_admin_routes, data_routes, datamap_routes, drafts_routes, functions_routes, history_routes, phone_routes, lake_maint_routes, lake_routes, net_routes

    def _warm_help(app) -> None:
        """Help's pages rendered once, in a worker thread, as the console starts: the first global search (Alt+K) then reads cached text
        instead of rendering every guide while the person waits (core/guides.py, Library.warm)."""
        from core.guides import Library

        try:
            lib = Library(WEB.parent, WEB.parent / "config" / "help.yaml", app.state.docs_dir, [])
            lib.warm()
            from core.help_index import index_of
            index_of(lib)                                  # every document's search chunks read once (shared by every library's index)
        except Exception:  # noqa: BLE001 - only a head start: a search renders what it needs as before
            pass

    @asynccontextmanager
    async def lifespan(app: FastAPI):
        pool = getattr(app.state, "cluster", None)
        if getattr(app.state, "backend", None) is None:      # one pooled client per server (tests bring their own)
            app.state.backend = Switch({s.id: BackendClient(s.url, float(settings.get("backend.timeout_seconds", 15)),
                                                            int(settings.get("backend.pool_size", 512)),
                                                            servers=pool if s.id == catalogue.default else None) for s in catalogue.all()},
                                       catalogue.default)
        # several servers (backend.urls, Drishti*net): health every check_every, the member list every discover_every (core/cluster.py)
        cluster_task = (asyncio.create_task(pool.run(lambda: app.state.auth.service().headers()))
                        if pool is not None and pool.enabled else None)
        if pool is not None:
            import socket

            async def _report(event):
                try:
                    await app.state.backend.net("POST", "/console-event", app.state.auth.service(),
                                                {"from": event["from"], "to": event["to"], "why": event["why"], "console": socket.gethostname()})
                except Exception:  # noqa: BLE001 - best effort: the console's log has the line anyway
                    pass

            def _on_failover(event):
                try:
                    asyncio.get_running_loop().create_task(_report(event))
                except RuntimeError:
                    pass
            pool.on_failover = _on_failover
        try:                                                 # the edition before the first page (the watch keeps it fresh after a restart)
            default = app.state.servers.get(app.state.servers.default)
            if default is not None and _real_backend(app):
                await asyncio.wait_for(app.state.backend_watch.check(default), 5)
        except Exception:  # noqa: BLE001 - the server is not up yet: the watch learns it later
            pass
        try:                                                 # the code sandbox's origin before the first request (core/sandbox_edge.py)
            if _real_backend(app):
                from core import sandbox_edge

                await sandbox_edge.refresh(app, wait=True)
        except Exception:  # noqa: BLE001 - not known yet: asked again in the background
            pass
        backend_task = asyncio.create_task(app.state.backend_watch.run()) if app.state.backend_watch.enabled else None
        app.state.help_warm = asyncio.ensure_future(asyncio.to_thread(_warm_help, app))   # kept, so it is not collected; a thread, not cancelled
        from core import channel_relay

        await channel_relay.start(app)                      # several workers: live-channel calls reach the worker holding the stream
        yield
        await channel_relay.stop(app)
        if backend_task is not None:
            backend_task.cancel()
        if cluster_task is not None:
            cluster_task.cancel()
            pool.save()                                      # servers.json at shutdown too
        if getattr(app.state, "tmp_owner", False):          # the process that runs this app: uvicorn re-raises the stop signal after this, so atexit would not run
            from core import tmpdir

            tmpdir.clean_up()
        for client in (app.state.backend.each() if isinstance(app.state.backend, Switch) else [app.state.backend]):
            close = getattr(client, "aclose", None)
            if close:
                await close()

    app = FastAPI(title=f"{settings.get('ui.product', '')} console".strip(), docs_url=None, redoc_url=None, openapi_url=None, lifespan=lifespan)
    app.state.backend = None
    from core import modules as _plugin_dirs
    # the core's templates, then each module's (plugins/<module>/templates): a module's page keeps its name (terminal/var.html)
    from core import links as _links_mod
    templates = Jinja2Templates(directory=[str(WEB / "templates")] + [str(d) for d in _plugin_dirs.template_dirs()])
    templates.env.globals.update(
        drs_message=drs_message,
        drs_advice=lambda code, kind="", id_="": drs_advice(settings.get("ui.error_advice"), code, kind, id_),
        # DRS-4023 on an entity's page: the edition or the person's lens hides the kind, said with the lens's name (never "check the id")
        view_advice=lambda request, code, kind="", id_="": (_hidden_hint(getattr(request.state, "edition", None), kind)
                                                             if code == "DRS-4023" and kind not in _PAGE_KINDS
                                                             else drs_advice(settings.get("ui.error_advice"), code, kind, id_)),
        entity_href=lambda kind, id_: _links_mod.href(kind, id_, str(templates.env.globals.get("BASE", "") or "")),   # the published map, never a pattern here (core/links.py)
        links_meta=_links_mod.meta,
        page_route=_links_mod.ENTITY_PAGE,
        page_path=lambda kind, id_, base=True: _links_mod.page_path(kind, id_, str(templates.env.globals.get("BASE", "") or "") if base else ""),   # the console's own page route
        ASSET_V=f"{ASSET_VERSION}-{asset_fingerprint()}",
        ELEMENTS_DIR=_elements_pin.URL,      # the pinned Drishti Elements (static/vendor/drishti-elements/<version>): a page loads its libraries from here
        PRODUCT=settings.get("ui.product", ""),
        PRODUCT_SHORT=settings.get("ui.product_short", ""),
        PRODUCT_MEANING=settings.get("ui.product_meaning", ""),
        PRODUCT_NATIVE=settings.get("ui.product_native", ""),
        NOTICE=settings.get("ui.notice", ""),
        TAGLINE=settings.get("ui.tagline", ""),
        HEADLINE=settings.get("ui.headline", ""),
        HEADLINE_ACCENT=settings.get("ui.headline_accent", ""),
        HEADLINE_SECOND=settings.get("ui.headline_second", ""),
        HEADLINE_SECOND_ACCENT=settings.get("ui.headline_second_accent", ""),
        DEFAULT_THEME=settings.get("ui.default_theme", "terminal"),
        DESK=settings.get("ui.desk", "Rates desk"),
        USER=settings.get("ui.user_display", "Ash"),
        CLOCK_TZ=settings.get("ui.clock_tz", "America/New_York"),
        CLOCK_LABEL=settings.get("ui.clock_label", "NY"),
        COPYRIGHT=settings.get("ui.copyright", ""),
        OWNER=settings.get("ui.owner", ""),
        OWNER_EMAIL=settings.get("ui.owner_email", ""),
        BI_LIVE={
            "min_interval_ms": live_rate.min_interval_ms(settings),
            "stale_seconds": _bounded(settings.get("rupaka.live.stale_seconds", 30), 5, 600, 30),
            "rotate_seconds": _bounded(settings.get("rupaka.board.rotate_seconds", 30), 3, 3600, 30),
        },
        REFRESH_MIN=_bounded(settings.get("views.refresh_min_seconds", 5), 1, 3600, 5),
        ABOUT_PREFETCH=str(settings.get("ui.about_prefetch", True)).lower() not in ("false", "0", "no", "off"),
    )
    base = _base_path.normalize(settings.get("server.base_path", ""))    # the console's URL sub-path behind a proxy (core/base_path.py); "" = /
    app.state.base_path = base
    _base_path.install(templates.env, base)                               # BASE and the filter u: href="{{ BASE }}/bi", "{{ item.href | u }}"
    from core.asof import to_local

    from core import brand_assets
    templates.env.globals["BRAND_ASSETS"] = brand_assets.template_globals()   # the default logo, favicon and touch icon (a configured one wins)
    templates.env.globals["known_local"] = to_local
    from core.admin_forms import admin_form
    from core import plugins as _plugins
    templates.env.globals["figure_explain"] = _plugins.figure_explain            # a Sutra figure's Explain › by the modules' rules
    templates.env.globals["figure_explainers"] = _plugins.figure_explainers      # the rules, for the page's scripts (BI, the renderer)
    templates.env.globals["admin_form"] = admin_form          # the Admin screens' forms: drishti-inputs' Form from a server-built schema
    from jinja2 import pass_context

    from core.asof import local_when, zone_label

    @pass_context
    def when_local(ctx, instant):
        """A UTC instant in the zone of the top bar's "known at", its label after it: ``2026-10-05 14:30 New York``."""
        zone = (ctx.get("business_date") or {}).get("zone") or ctx.get("CLOCK_TZ") or "America/New_York"
        return local_when(instant, zone, zone_label(zone))

    templates.env.globals["when_local"] = when_local

    @pass_context
    def product(ctx, text):
        """``{product}`` in a help summary or title (config/help.yaml): the product name this page shows (an edition's, a lens's)."""
        return str(text or "").replace("{product}", str(ctx.get("PRODUCT") or ""))

    templates.env.filters["product"] = product

    from core import list_value
    list_value.install(templates.env)                   # a list attribute's value: the filter list_words and the test list_value (drishti-core's rule)
    from core import half_up
    from core import kind_plural
    kind_plural.install(templates.env)
    half_up.install(templates.env)                      # the panel macros' one rounding rule (half up, as the server and the renderer)
    app.state.settings = settings
    from core.edition import Editions

    def _branding_changed() -> None:                    # the instance's edition or the server's branding changed: the pages follow
        for g, key in (("PRODUCT", "ui.product"), ("PRODUCT_SHORT", "ui.product_short"), ("TAGLINE", "ui.tagline"), ("NOTICE", "ui.notice"), ("COPYRIGHT", "ui.copyright"),
                       ("OWNER", "ui.owner"), ("LOGO", "ui.logo"), ("FAVICON", "ui.favicon"),
                       ("APPLE_TOUCH_ICON", "ui.apple_touch_icon"), ("HELP_TITLE", "ui.help_title"), ("DEFAULT_DENSITY", "ui.default_density")):
            templates.env.globals[g] = settings.get(key, "") or ""
        templates.env.globals["DEFAULT_THEME"] = settings.get("ui.default_theme", "terminal") or "terminal"   # the distribution's theme

    app.state.editions = Editions(settings, WEB.parent, on_change=_branding_changed)
    _branding_changed()                                  # the logo, favicon and touch icon from configuration (blank: the eye)
    templates.env.globals["edition_of"] = lambda request: getattr(request.state, "edition", None) or app.state.editions.instance

    def _design_on() -> bool:
        """Build (and /studio, its entry) as this request's person sees it: a lens or an edition that switches it off offers no design link, so
        "How this view was built" and About this page show the Sutra's name without a link that would only answer 404."""
        from core import edition as _ed
        from core.edition_gate import feature_on
        e = app.state.editions.for_request(_ed.current_lens())
        return feature_on(app, e, "build")

    templates.env.globals["design_on"] = _design_on

    def _pivot_on() -> bool:
        """The pivot screen (PIVOT) as this request's person sees it: offered where the edition or lens has the word."""
        from core import edition as _ed
        return app.state.editions.for_request(_ed.current_lens()).word_on("PIVOT")

    templates.env.globals["pivot_on"] = _pivot_on

    def _word_on(word: str) -> bool:
        """A reserved word as this request's person sees it: offered where the edition or lens has the word."""
        from core import edition as _ed
        return app.state.editions.for_request(_ed.current_lens()).word_on(word)

    templates.env.globals["word_on"] = _word_on
    templates.env.globals["connector_actions"] = _plugins_connector_actions
    from core import modules as _modules_state

    def _page_modules(request) -> list[str]:
        """The domain modules this person's page may load Elements libraries of (core/modules.py): those on (a lens never hides one)."""
        del request
        return _modules_state.modules_for_page(None)

    templates.env.globals["page_modules"] = _page_modules
    templates.env.globals["module_on"] = _modules_state.module_on          # a module's part of a page (the World landing's capital markets)
    templates.env.globals["screen_parts"] = _modules_state.screen_parts   # a module's parts of a core screen (the Pivot's MR lens)
    from core import menus as _menus

    templates.env.globals["top_bar_menus"] = _menus.top_bar
    templates.env.globals["footer_links"] = _menus.footer
    templates.env.globals["admin_tabs"] = _menus.admin_tabs        # the Admin pages' tab strip: the sitemap's admin menu
    templates.env.globals["bi_rail"] = _menus.bi_rail              # the BI rail: the sitemap's bi menu
    templates.env.globals["command_placeholder"] = _menus.placeholder
    from core import shell_model as _shell_model

    templates.env.globals["shell_model"] = pass_context(lambda ctx: _shell_model.of_context(ctx))   # the chrome's one model (core/shell_model.py)
    templates.env.globals["lens_links"] = _menus.lens_links
    from core import engines as _engines_state
    templates.env.globals["engine_available"] = _engines_state.engine_available   # an engine running here or on a peer (Admin -> Data out: flight)
    from core import phone as _phone
    templates.env.globals["phone_parts"] = _phone.page_parts         # the phone display on the VaR, exposure and landing pages (docs/guides/BUILD_GUIDE.md 8)
    templates.env.globals["phone_everything"] = _phone.everything
    app.state.servers = catalogue
    from core.backend_watch import BackendWatch

    from core.cluster import ServerPool

    # several servers (backend.urls): the pool of core/cluster.py; None when only backend.url is configured (as before)
    pool = ServerPool(settings, _console_data_dir(settings))
    app.state.cluster = pool if pool.enabled else None
    app.state.backend_watch = BackendWatch(catalogue, _seconds(settings.get("backend.check_seconds", 5)),
                                           url_of=(lambda s: pool.current() if s.id == catalogue.default else s.url) if pool.enabled else None)
    app.state.backend_watch.ident = lambda: app.state.auth.service()      # /public/about names the modules to the service identity only
    # the console learns the server's edition, lenses and branding from its about answer (docs/guides/ADMIN_GUIDE.md › The design)
    from core.server_facts import ServerFacts

    # what the server decided, kept for drawing (THIN_CONSOLE_DESIGN.md 3.2): the installation's answer per server, asked again when its
    # stamp in /public/about changes; one per app, nothing of any person in it
    def _answer_taken(sid, doc):
        if sid == catalogue.default:                    # the console's own server: the distribution, lenses and modules follow its answer
            app.state.editions.follow(doc)
    app.state.server_facts = ServerFacts(console_build=ASSET_VERSION,
                                         distribution=app.state.editions.own_name if app.state.editions.own_distribution else "",
                                         on_answer=_answer_taken)
    # what the product says of itself (version, name, edition) is the server's: the pages read it here, never a constant of the console
    templates.env.globals["server_about"] = lambda: app.state.server_facts.about()

    async def _follow_facts(s, about):
        """The installation's answer of server ``s``: a slow or failing answer never delays or skips learning the edition."""
        try:
            service = app.state.auth.of(s.id).service() if hasattr(app.state.auth, "of") else app.state.auth.service()
            await app.state.server_facts.follow(s.id, about, app.state.backend_watch.url_of(s), service.headers())
        except Exception:  # noqa: BLE001 - the last answer stays; Admin -> Health says why
            logging.getLogger("drishti.console.facts").exception("following the server's installation answer failed")

    async def _on_about(s, about):
        if not _real_backend(app):
            return
        if s.id != catalogue.default:
            await _follow_facts(s, about)
            return
        from core import sandbox_edge

        await sandbox_edge.learn(app)                    # every worker learns the sandbox origin while the server is there
        app.state.editions.learn(about)                  # what runs and what is loaded; the distribution follows the installation answer
        await _follow_facts(s, about)
    app.state.backend_watch.on_about = _on_about
    from core.user_stamps import UserStamps

    # a change through one worker process (a setting, packs, a layout, a disabled user) reaches every worker of this console at once
    app.state.user_stamps = stamps = UserStamps(_console_data_dir(settings) / "user-stamps")
    user_ttl = _seconds(settings.get("ui.user_cache_seconds", 10))
    app.state.auth = (Auth(settings, stamps=stamps) if len(catalogue) == 1 and catalogue.default == "default"
                      else Switch({s.id: Auth(settings, s, stamps=stamps) for s in catalogue.all()}, catalogue.default))
    from core.oidc import Oidc

    app.state.oidc = Oidc(settings, app.state.auth)
    from core.events_join import EventsJoin

    app.state.events = EventsJoin(settings, app.state.oidc.enabled)     # joining Drishti Events: off unless events.enabled (core/events_join.py)
    if app.state.events.problem:
        logging.getLogger("drishti.console.events").warning("Drishti Events: %s", app.state.events.problem)
    from core.settings import UserSettings

    app.state.user_settings = UserSettings(user_ttl, stamps)
    from core.rupaka import BiMe

    app.state.bi_me = BiMe(user_ttl, stamps)

    from core.module_parts import ModuleParts

    # the modules' console parts, hosted declaratively under /m/<id>/ (KERNEL_AND_MODULES.md 4.7): this app's, never shared
    app.state.module_parts = ModuleParts(_console_data_dir(settings) / "module-parts", WEB,
                                         float(settings.get("modules.parts_refresh_seconds", 5) or 5))
    app.state.editions.modules.parts = app.state.module_parts
    app.state.module_parts.ident = lambda: app.state.auth.service()      # the server answers the module parts to the service identity only
    seen: dict = {}

    def _paths(routes, prefix: str = "") -> set:
        out = set()
        for r in routes:
            inner = getattr(r, "original_router", None)                  # an included router (FastAPI's own wrapper): its routes, under its prefix
            if inner is not None:
                out |= _paths(inner.routes, prefix + str(getattr(getattr(r, "include_context", None), "prefix", "") or "") + str(inner.prefix or ""))
            elif getattr(r, "path", None):
                out.add(prefix + r.path)
        return out

    def _own_first_segments() -> frozenset:
        """The first path segment of every route of the console (a module's alias may not take one: KERNEL_AND_MODULES.md section 9.9)."""
        if seen.get("n") != len(app.routes):
            seen.update(n=len(app.routes), names=frozenset(p.strip("/").split("/")[0] for p in _paths(app.routes)) - {""})
        return seen["names"]

    app.state.module_parts.reserved = _own_first_segments
    console_dir = WEB.parent
    docs_dir = Path(settings.get("help.docs_dir", "../docs"))
    from core.packs import Packs

    app.state.packs = Packs(settings, stamps)             # asked of the server (THIN_CONSOLE_DESIGN.md 3.3, 3.4), never read from a folder
    # an older server is said on every page and on Health, never shown as "no packs" in silence (THIN_CONSOLE_DESIGN.md 5.1)
    templates.env.globals["server_notice"] = lambda: app.state.server_facts.notice() or app.state.packs.notice()
    app.state.docs_dir = docs_dir if docs_dir.is_absolute() else (console_dir / docs_dir).resolve()
    api_docs = Path(settings.get("help.api_docs_dir", "web/apidocs") or "web/apidocs")
    app.state.api_docs_dir = api_docs if api_docs.is_absolute() else (console_dir / api_docs).resolve()   # Help -> Developer (core/api_reference.py)
    from core.guides import tutorial_count_word

    templates.env.globals["designer_on"] = lambda: bool(settings.get("ui.designer", False))   # the Sutra designer: Build -> New screen offers Describe
    templates.env.globals["TUTORIALS_WORD"] = tutorial_count_word(app.state.docs_dir)       # "Eighteen": the Tutorials card counts the written tutorials, it is never typed
    app.state.libraries = LRU(8)                      # help libraries by pack set (routes/common.py library)
    app.state.library_builds = {}                     # a pack set's library being built (one at a time)
    from core import modules as _modules_on
    from core.knowledge import Glossary, KnowledgeMap

    app.state.glossary = Glossary(app.state.docs_dir, lambda: app.state.module_parts, _modules_on.module_on)          # WHAT <term>: docs/knowledge/glossary.yaml (routes/help_routes.py)
    import yaml

    try:                                                       # "What does this mean?" on a data page: config/help.yaml knowledge:
        templates.env.globals["KNOWLEDGE"] = KnowledgeMap(yaml.safe_load((console_dir / "config" / "help.yaml").read_text(encoding="utf-8")).get("knowledge") or {})
    except (OSError, yaml.YAMLError):
        templates.env.globals["KNOWLEDGE"] = KnowledgeMap()
    templates.env.globals["knowledge_of"] = templates.env.globals["KNOWLEDGE"].for_request     # the person's own targets (the modules their request draws)
    from core.examples import Examples

    examples_dir = Path(settings.get("studio.examples_dir", "../docs/guides/examples"))
    app.state.examples = Examples(examples_dir if examples_dir.is_absolute() else (console_dir / examples_dir).resolve(),
                                  str(settings.get("ui.studio_example", "") or ""),
                                  more=lambda: [p.folder / "examples" / "rachana" for p in app.state.module_parts.ordered(_modules_on.module_on)])

    # the builder's upload limits: the server's (its installation answer, step S6), read per request (core/builder.py Limits.of)
    app.state.pack_upload_limit = int(settings.get("packs.deploy_max_mb", 50)) * 1048576       # Admin → Packs → Deploy archive; the server refuses the same way
    from core.asof import BusinessDates

    app.state.business_dates = BusinessDates()
    app.state.templates = templates
    from starlette.requests import ClientDisconnect

    from core.compress_dynamic import CompressDynamic
    from core.csrf import BodyError, SameOrigin, gone, problem

    app.add_middleware(AuthGate)
    app.add_middleware(SameOrigin, allowed=settings.get("auth.allowed_origins") or ())    # before any session work
    app.add_middleware(SecurityHeaders)
    app.add_middleware(AppEngines)                       # every request reads its own app's engines
    app.add_middleware(CompressDynamic, enabled=str(settings.get("console.compress.dynamic", True)).lower() in ("true", "1", "yes", "on"),
                       min_bytes=int(settings.get("console.compress.min_bytes", 1024)))   # dynamic answers gzipped (core/compress_dynamic.py)
    app.add_middleware(_base_path.BasePath, base=base)   # the URL sub-path off what comes in, onto Location and cookie paths
    from core.launcher_stop import LauncherStop

    app.add_middleware(LauncherStop)                     # the launcher's stop (POST /launcher/stop with the pid file's key) needs nothing else
    from core.sandbox_edge import SandboxHost

    app.add_middleware(SandboxHost, owner=app)           # outermost: the code sandbox's host answers its frame route only (core/sandbox_edge.py)
    app.add_exception_handler(BodyError, problem)
    app.add_exception_handler(ClientDisconnect, gone)
    from core.notfound import not_found

    app.add_exception_handler(404, not_found)
    from core.staticzip import CompressedStatic

    static = CompressedStatic(directory=str(WEB / "static"), enabled=str(settings.get("static.compress", True)).lower() in ("true", "1", "yes", "on"),
                              min_bytes=int(settings.get("static.compress_min_bytes", 1024)), cache_dir=str(settings.get("static.cache_dir", "") or ""),
                              brotli_quality=int(settings.get("static.brotli_quality", 5)))
    for d in _plugin_dirs.static_dirs():                     # each module's static files, at the same /static/... paths (gated by module)
        static.all_directories.append(d)
    app.state.static = static
    from core import browser_analytics as _browser_analytics
    from routes import browser_analytics_routes

    app.state.analytics_enabled = _browser_analytics.enabled(settings)   # browser analytics for previews (drishti-analytics): off as shipped
    app.state.analytics_kernel = _browser_analytics.Kernel()
    app.state.analytics_files = _browser_analytics.Files()
    app.include_router(browser_analytics_routes.router)

    from core import browser_python as _browser_python
    from routes import browser_python_routes

    app.state.python_enabled = _browser_python.enabled(settings)     # Python in the browser for previews (drishti-python): off as shipped
    app.state.python_functions = _browser_python.Functions()
    app.include_router(browser_python_routes.router)              # before the /static mount: /static/modules/<id>/<sha256>/<file> is its
    _elements_pin.mount(app, lambda directory: CompressedStatic(directory=directory, enabled=static.enabled, min_bytes=static.min_bytes, cache_dir=str(static.cache),
                                                                brotli_quality=static.brotli_quality))   # Drishti Elements' home, at the address the pages use
    app.mount("/static", static, name="static")
    from core.calc import Calc

    app.state.calc = Calc(settings, WEB, stamps=stamps)
    from core.layouts import Layouts

    app.state.layouts = Layouts(settings, stamps)
    if app.state.calc.runtime.installed:          # the Python runtime of Calc, from this origin only (python tools/drishti.py calc install)
        app.mount(app.state.calc.runtime.base.rstrip("/"), StaticFiles(directory=str(app.state.calc.runtime.folder)), name="pyodide")
    app.include_router(home_routes.router)
    app.include_router(role_home_routes.router)            # Your Home: the person's role Home, the one Home page (ROLE_HOME_SUTRAS.md)
    app.include_router(edition_routes.router)              # an edition's landings and the lens (LENSES.md › The design)
    from core import plugins as _plugins
    # the domain modules' routers (C1, KERNEL_AND_MODULES.md section 21.5): each plugins/<module>/plugin.yaml lists its own, in order; before the
    # core's terminal and pivot routes, as they always were; while a module is off its routes answer 404 (core/modules.py)
    app.state.plugins = _plugins.include(app)
    app.include_router(history_routes.router)          # history queries: before the terminal (/v/{kind}/{id}) and export routes
    app.include_router(phone_routes.router)            # the phone display: one panel of a page on its own (before /v/{kind}/{id})
    app.include_router(terminal_routes.router)
    app.include_router(drafts_routes.router)            # form drafts (RACHANA_REFERENCE.md 10), before the general API routes
    app.include_router(drafts_routes.lookup_router)     # an entity field's live search (/api/forms/lookup)
    from routes import doors_routes
    app.include_router(doors_routes.router)             # the doors of the modules: /doors/open (a record picked when clicked) and the first-use panel
    app.include_router(live_routes.router)              # the live tables: /live/<name> and /api/rdp (the Data Protocol, the grid's live mode)
    app.include_router(changes_routes.router)           # write-back: /api/changes, Review -> Changes, Admin -> Edits (before the admin and API routes)
    app.include_router(api_routes.router)
    app.include_router(render_routes.router)            # the client-side renderer's playground (INTEGRATION_GUIDE.md section 1.6.8)
    app.include_router(elements_routes.router)          # the Drishti Elements gallery (Drishti Elements' docs/DESIGN.md)
    app.include_router(auth_routes.router)
    from routes import events_routes
    app.include_router(events_routes.router)            # POST /api/events-ticket: the person's token for Drishti Events (404 while not joined)
    app.include_router(studio_routes.router)
    app.include_router(build_routes.router)
    app.include_router(pack_routes.router)
    app.include_router(connector_designer_routes.router)
    app.include_router(approval_routes.router)          # the one Approvals queue (THIN_CONSOLE_DESIGN.md section 8.2) and the old review pages' redirects
    app.include_router(quality_routes.router)           # Data quality and the Issues inbox (DATA_QUALITY.md section 6)
    app.include_router(ship_routes.router)
    app.include_router(admin_routes.router)
    from routes import help_api_routes
    app.include_router(help_api_routes.router)           # Help's data and generated pages (/help/api/*, /help/word/*, /help/keys): before /help/{slug}
    app.include_router(help_routes.router)
    app.include_router(workspace_routes.router)
    app.include_router(alert_routes.router)
    app.include_router(monitor_routes.router)
    app.include_router(asof_routes.router)
    app.include_router(export_routes.router)
    app.include_router(server_routes.router)
    app.include_router(report_routes.router)
    app.include_router(dist_routes.router)
    app.include_router(calc_routes.router)
    app.include_router(layout_routes.router)
    app.include_router(designer_routes.router)          # the Sutra designer (ui.designer, off by default)
    app.include_router(designer_grid_routes.router)     # its Grid mode
    app.include_router(pivot_routes.router)            # the pivot screen: PIVOT [table | @owner/name | panel], /api/pivot/... (rupaka/PIVOT.md)
    app.include_router(collab_routes.router)
    app.include_router(thread_routes.router)
    app.include_router(collab_admin_routes.router)
    app.include_router(embed_admin_routes.router)
    app.include_router(admin_commands_routes.router)    # the command switches' JSON; /admin/commands redirects to /func
    app.include_router(functions_routes.router)         # Functions: FUNC, the command directory for everyone (docs/guides/ADMIN_GUIDE.md)
    app.include_router(datamap_routes.router)           # Data map: DATAMAP, the packs' kinds and joins, checked against the data (USER_GUIDE.md)
    from routes import lookup_routes
    app.include_router(lookup_routes.router)            # Look up live: LOOKUP <id>, the button on a not-held page (WORLD_DATA_GUIDE.md "Live lookup")
    app.include_router(data_routes.router)              # Export data: DATA, every dataset and a day as .jsonl.gz (DATA_GUIDE.md)
    from routes import mydata_routes
    app.include_router(mydata_routes.router)            # My data: declared tables, refresh, delete and the Add data drawer (DATA_GUIDE.md "Declared tables")
    app.include_router(compute_admin_routes.router)     # Admin -> Compute (docs/guides/OPERATIONS_GUIDE.md)
    app.include_router(admin_engines_routes.router)     # Admin -> Engines: compute engines on or off per server (ADMIN_GUIDE.md)
    from routes import config_editor_routes
    app.include_router(config_editor_routes.router)     # Admin -> Configuration: every setting in three tiers, changes proposed (OPERATIONS_GUIDE.md)
    app.include_router(data_out_routes.router)          # Admin -> Data out: Arrow Flight, the page and the map (INTEGRATION_GUIDE.md)
    app.include_router(connector_routes.router)
    app.include_router(artifact_routes.router)
    app.include_router(lake_routes.router)
    app.include_router(net_routes.router)
    from routes import module_admin_routes
    app.include_router(module_admin_routes.router)     # Admin -> Modules; a module's paths when it is off or unknown (KERNEL_AND_MODULES.md)
    from routes import module_word_routes
    app.include_router(module_word_routes.router)      # the word MODULE, My modules, a module's commands, /view/<kind> (i9f module model)
    app.include_router(genui_routes.router)            # the board page and My boards: only while the server's drishti.genui.enabled answers (API_REFERENCE.md section 41)
    app.include_router(genui_app_routes.router)        # applications: their shell and review (GENUI_GUIDE applications), behind the same switch
    from routes import sandbox_routes

    app.include_router(sandbox_routes.router)          # GenUI code panels: the four calls of the sandbox host library, forwarded as the person (L3 contract 4.1)
    app.include_router(explain_routes.router)          # Explain: one for every number, the preview, the drawer and the page (THIN_CONSOLE_DESIGN.md 8.3)
    app.include_router(lake_maint_routes.router)
    app.include_router(form_routes.router)
    from core.notebook import Limits
    from routes import rupaka_routes, model_routes, notebook_routes, python_routes, tables_editor_routes, transform_routes

    app.state.notebook_limits = Limits.from_settings(settings)     # the Notebook (docs/guides/USER_GUIDE.md): extract, SQL and cell limits
    app.include_router(rupaka_routes.router)
    app.include_router(model_routes.router)
    app.include_router(tables_editor_routes.router)     # Build › Tables & models: the editors on the table layer (docs/architecture/THIN_CONSOLE_DESIGN.md)
    app.include_router(python_routes.router)
    app.include_router(notebook_routes.router)         # the Notebook (/bi/notebook): SQL on the server, Python on its compute pool
    app.include_router(transform_routes.router)        # wave C: the Transform editor (/bi/transform), step by step
    from core.embed import EmbedHosts

    app.state.embed = EmbedHosts(settings)
    if app.state.embed.enabled:                   # off by default: nothing under /embed/ exists otherwise
        from routes import embed_signin_routes, embed_v2_routes

        app.include_router(embed_signin_routes.router)       # the renderer's optional sign-in window (auth: 'popup', INTEGRATION_GUIDE.md 10.1)
        app.include_router(embed_v2_routes.router)           # the embed API v2: the ViewModel as JSON, the renderer, Elements 2.x
    return app
