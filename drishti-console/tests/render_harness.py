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

"""Draws one ViewModel two ways for the parity suite (docs/architecture/ARCHITECTURE.md section 30.8), with no server and no port: (a) the console's
server HTML, rendered by the console's own macros (_macros/view.html, panels.html, terminal/_grid.html) into a page with the console's
sheets and chart scripts, and (b) the client-side renderer (Drishti Elements' painter behind render()) into a blank page. Playwright serves both from one made-up origin
(``http://render.test``) by request interception, with the console's Content-Security-Policy on every answer, and records every request
(none may leave that origin) and every CSP violation. ``read(page)`` takes what is compared: the text, every cell, every entity link's
target, and every chart's series from its ECharts option."""
from __future__ import annotations

import json
import mimetypes
import re
from pathlib import Path
from urllib.parse import quote, urlparse

from jinja2 import Environment, FileSystemLoader

from core.app import CSP
from scratch_ports import worker_port
from core import base_path, half_up, list_value, render_dist, screen_grid
from core import elements_pin as _pin

CONSOLE = Path(__file__).resolve().parent.parent
WEB = CONSOLE / "web"
ORIGIN = "http://render.test"
# the made-up origin as a real HTTP server on this worker's scratch port (SiteServer): the per-worker browser maps render.test to it
# (browser_harness.Browsers), so its pages load without a round trip to Python per request and with the browser's cache
SITE_PORT = worker_port(17760)
AFFORDANCES = re.compile(r'<details class="pnl-dl" data-export-menu.*?</details>', re.S)
from core.themes import IDS as _IDS  # noqa: E402  (the one list of themes)
THEMES = [""] + list(_IDS)           # "" = no theme chosen (the default)
CONSOLE_SHEETS = ["vendor/bootstrap/css/bootstrap.min.css", "vendor/bootstrap-icons/bootstrap-icons.css"] + [s for s in render_dist.SHEETS]
LIB = f"/static/render/{render_dist.VERSION}/drishti-render.js"

_envs: dict = {}


def env(design_on: bool) -> Environment:
    """One environment per design_on value: a macro module keeps the globals it was first made with."""
    if design_on not in _envs:
        e = Environment(loader=FileSystemLoader(str(WEB / "templates")), extensions=["jinja2.ext.do"], autoescape=True)
        # the published link map at its default template (drishti.links.entity), as the console's app wires it (core/app.py entity_href)
        e.globals.update(ASSET_V="", design_on=(lambda: design_on),
                         entity_href=lambda kind, id_: "/v/" + quote(str(kind)) + "/" + quote(str(id_)) if kind and id_ not in (None, "") else None)
        half_up.install(e)
        list_value.install(e)                       # a list attribute's value as the console draws it
        base_path.install(e)                        # BASE and the filter u (core/base_path.py)
        _envs[design_on] = e
    return _envs[design_on]


def console_html(vm: dict, theme: str = "", design_on: bool = True) -> str:
    """The view as the console's macros draw it (banners, the head of an embedded view, the panels in their grid), on a page with the
    console's sheets and the scripts that enhance first paint (charts, tabs, widths, the grid and its resize handle, and the tables with
    children: drishti-tree, loaded on demand as the console's tree rows load it; trees.js, so the nested pivots stay plain on both sides)."""
    e = env(design_on)
    parts = e.get_template("_macros/view.html").module
    panels = vm.get("panels") or []
    grid = screen_grid.arrange(vm.get("layout"), panels, {}) if vm.get("layout") else None
    if grid:
        body = e.get_template("terminal/_grid.html").render(grid=grid, vm=vm, embed=True, ASSET_V="")
    else:
        main = [p for p in panels if p.get("area") != "right"]
        right = [p for p in panels if p.get("area") == "right"]
        body = ('<div class="vgrid"><div class="vmain">' + str(parts.panels(main, True, vm.get("ref"))) + '</div><aside class="vright" aria-label="Context">'
                + str(parts.panels(right, True, vm.get("ref"))) + "</aside></div>")
    body = AFFORDANCES.sub("", body)                 # the grid template's panels carry the console-only download menu
    ref = vm.get("ref") or {}
    view = (f'<div class="view" data-view data-kind="{ref.get("kind", "")}" data-id="{ref.get("id", "")}">'
            + str(parts.provenance_banners(vm, "live", {}, False, "")) + str(parts.vhead(vm)) + body + "</div>")
    links = "".join(f'<link rel="stylesheet" href="{_pin.static_url(s.removeprefix("static/"))}">' for s in CONSOLE_SHEETS)   # Elements' sheets from the vendored tree
    scripts = "".join(f'<script src="{s}"></script>' for s in ("/render-test/csp.js", "/render-test/entityhref.js", _pin.URL + "/vendor/echarts/echarts.min.js", _pin.URL + "/elements/drishti-inputs/drishti_inputs.js", _pin.URL + "/elements/drishti-chart/drishti_chart.js", _pin.URL + "/elements/drishti-chart/drishti_chart-geohelper.js",
                                                                     "/static/js/drishti_charts.js", "/static/js/drishti_view.js",
                                                                     _pin.URL + "/elements/drishti-grid/drishti_grid.js", "/render-test/trees.js", "/render-test/chips.js"))
    # the resize component (drishti-core) in the head: the grid's split is its handle (drishti_screen-grid.js)
    resize = f'<link rel="stylesheet" href="{_pin.URL}/css/drishti_resize.css"><script src="{_pin.URL}/elements/drishti-core/drishti_core.js"></script>'
    t = f' data-theme="{theme}"' if theme else ""
    return f'<!DOCTYPE html><html lang="en"{t}><head><meta charset="utf-8"><title>console</title>{links}{resize}</head><body class="terminal">{view}{scripts}</body></html>'


def shadow_library_html() -> str:
    """The library page of the shadow comparison of the entity family: the same console renderer, served from ``/static-shadow/`` where ``drishti_screen.js`` hands the
    painter the options a host gives it (``headingLevel: 1`` and ``links.help``, Elements be0bbdc). Test only: the console's own file is not changed."""
    return library_html().replace("/render-test/harness.js", "/render-test/shadow-harness.js")


#: what the shadow comparison's host adds to the painter's options (the console's renderer passes neither yet)
SHADOW_OPTIONS_JS = ("const SHADOW_OPTIONS = (o) => Object.assign({}, o, { links: Object.assign({}, o.links, { help: (p) => '/help/panels#' + p.kind }) });\n")


def library_html() -> str:
    return ('<!DOCTYPE html><html lang="en"><head><meta charset="utf-8"><title>library</title><link rel="stylesheet" href="/render-test/page.css"></head><body>'
            '<div id="host"></div><script src="/render-test/csp.js"></script><script type="module" src="/render-test/harness.js"></script></body></html>')


def shell_html() -> str:
    """The page of the shell family's shadow (i9d lane D1): the Elements ``Shell`` part draws the chrome from the captured shell model, as a host page does."""
    sheets = "".join(f'<link rel="stylesheet" href="{_pin.URL}/css/{n}">' for n in ("drishti_tokens.css", "drishti_states.css"))
    return ('<!DOCTYPE html><html lang="en" data-theme="terminal"><head><meta charset="utf-8"><title>shell</title><link rel="stylesheet" href="/render-test/page.css">' + sheets + '</head><body>'
            '<div id="host"></div><script src="/render-test/csp.js"></script>'
            f'<script src="{_pin.URL}/elements/drishti-core/drishti_core.js"></script><script src="{_pin.URL}/elements/drishti-views/drishti_views.js"></script>'
            '<script type="module" src="/render-test/shell.js"></script></body></html>')


#: the shell family's page script: the Shell part by loadPart, the shadow's model and page asks (the vm's ``shellModel`` and ``shellPage``), no server
SHELL_JS = """
const E = window.Drishti.elements;
const q = new URLSearchParams(location.search);
const vm = await (await fetch('/render-test/vm/' + q.get('case') + '.json')).json();
const part = await E.core.loadPart('drishti-views', 'shell');
const routes = { home: '/', approvals: '/approvals', bell: '/inbox', enter: '/t', signIn: '/login', command: '/go?q={q}' };
window.__shell = new part.Shell(document.getElementById('host'), { model: vm.shellModel, page: vm.shellPage || null, routes: routes, fromParam: 'from', mainId: 'main' });
window.__rendered = true;
"""


CSP_JS = "window.__csp = []; document.addEventListener('securitypolicyviolation', function (e) { window.__csp.push(e.violatedDirective + ' ' + e.blockedURI); });"
# the console's tables with children, drawn as drishti_tree-rows.js draws them (drishti-tree's treeTables), without its nested pivots
TREES_JS = ("(function () { var E = window.Drishti && window.Drishti.elements; if (E && document.querySelector('table.tbl-tree')) {"
            " E.core.load('drishti-tree').then(function (T) { T.treeTables(document, { scope: location.pathname }); }); } })();")

# where a record of a kind opens, as the console's drishti_app.js answers it from the published link map (the page's drishti-links meta): the default template, as env()'s entity_href
# has it. The console's map script (drishti_charts.js) asks it for every place it links, so without it a map with links fails to draw ("No regions available").
ENTITY_HREF_JS = ("window.Drishti = window.Drishti || {}; window.Drishti.entityHref = function (kind, id) {"
                  " return kind && id != null && String(id) !== '' ? '/v/' + encodeURIComponent(String(kind)) + '/' + encodeURIComponent(String(id)) : null; };"
                  " window.Drishti.pagePath = function (kind, id) { return '/v/' + encodeURIComponent(String(kind)) + '/' + encodeURIComponent(String(id)); };")

# the list values the macros wrote (span[data-drishti-chips]) as chips, as drishti_app.js upgrades them on every console page
CHIPS_JS = "(function () { var C = window.Drishti && window.Drishti.elements && window.Drishti.elements.core; if (C && C.upgradeChips) { C.upgradeChips(document); } })();"

#: the test route table (i9d lane S1): the pages a real shadow Sutra links to by name (a ``RouteRef``), as the console addresses them. It mirrors Drishti.ROUTES
#: (drishti_app.js) and names the console pages the Sutras reach; an argument not written into the address (``{name}``) is appended as a query
ROUTES = {
    "entity": "/v/{kind}/{id}", "board": "/genui/boards/{id}", "boards": "/genui/boards", "ask": "/genui/ask", "search": "/search", "home": "/home", "root": "/", "item": "{+href}",
    "help": "/help/{page}", "command": "/go",
    "build": "/build", "build.new": "/build/new", "form": "/form/{pack}", "admin": "/admin", "admin.audit": "/admin/audit", "alerts": "/alerts", "alerts.all": "/alerts/all", "reports.all": "/reports/all", "bi.catalogue": "/bi/catalogue", "terminal": "/t", "help.home": "/help", "help.section": "/help/section/{id}", "about": "/about", "admin.bi": "/admin/bi", "admin.bi.usage": "/admin/bi/usage", "approvals": "/approvals", "account": "/account", "reports": "/reports", "export.csv": "/export/search.csv", "export.jsonl": "/export/search.jsonl",
}
ROUTES_JS = ("const ROUTES = %s;\n"
             "const routeHref = (ref) => { const path = ROUTES[ref && ref.route]; if (!path) { return null; } const a = Object.assign({}, ref.args || {}); const q = new URLSearchParams();\n"
             "  let at = path.replace(/\\{(\\+?)(\\w+)\\}/g, (m, raw, k) => { const v = a[k]; delete a[k]; return v == null ? '' : raw ? (/^\\/(?!\\/)/.test(v) ? v : '') : encodeURIComponent(v).replace(/%%2F/g, '/'); });\n"
             "  Object.keys(a).forEach((k) => q.set(k, a[k])); const s = q.toString(); return at + (s ? '?' + s : '') + (ref.anchor ? '#' + ref.anchor : ''); };\n")


def routes_js() -> str:
    return ROUTES_JS % json.dumps(ROUTES)


def paint_html(whole: bool = False) -> str:
    """The page of a real shadow (i9d lane S1): Drishti Elements' painter draws the compiled ViewModel directly (the console's renderer library passes no route hook yet, so it
    cannot draw a ``RouteRef``); ``whole`` puts the Elements ``Shell`` around the painted view, as a host page does, so the section tabs sit where the Shell draws them."""
    links = "".join(f'<link rel="stylesheet" href="{_pin.static_url(sheet.removeprefix("static/"))}">' for sheet in CONSOLE_SHEETS)
    scripts = "".join(f'<script src="{src}"></script>' for src in ("/render-test/csp.js", _pin.URL + "/elements/drishti-core/drishti_core.js", _pin.URL + "/elements/drishti-views/drishti_views.js"))
    host = '<div id="shellhost"></div>' if whole else '<div id="host"></div>'
    return (f'<!DOCTYPE html><html lang="en" data-theme="terminal"><head><meta charset="utf-8"><title>paint</title><link rel="stylesheet" href="/render-test/page.css">{links}</head><body>'
            f'{host}{scripts}<script type="module" src="/render-test/{"shellpage" if whole else "paint"}.js"></script></body></html>')


def shellpage_html() -> str:
    return paint_html(True)


#: the painter's page script (a real shadow): the Elements painter with the test route table (a RouteRef becomes an address) and nothing else of the host's
PAINT_JS = routes_js() + """
const E = window.Drishti.elements;
const q = new URLSearchParams(location.search);
const vm = await (await fetch('/render-test/vm/' + q.get('case') + '.json')).json();
const V = await E.core.load('drishti-views');
const paintInto = async (host) => {
  const handle = V.paint(host, vm, { shadow: false, validate: 'warn', complete: true, headingLevel: 1, panelLevel: Number(q.get('pl')) || undefined, links: { href: () => null, route: routeHref, help: (p) => '/help/panels#' + p.kind } });
  await handle.ready;
  window.__handle = handle;
};
"""
#: the whole page: the Shell part draws the chrome from the captured model and the page's asks (``page:``); the painter draws the body in the Shell's main region
SHELLPAGE_JS = PAINT_JS + """
const part = await E.core.loadPart('drishti-views', 'shell');
const body = document.createElement('div');
body.id = 'host';
const routes = { home: '/', approvals: '/approvals', bell: '/inbox', enter: '/t', signIn: '/login', command: '/go?q={q}' };
window.__shell = new part.Shell(document.getElementById('shellhost'), { model: vm.shellModel, page: vm.shellPage || null, routes: routes, fromParam: 'from', mainId: 'main' });
window.__shell.main.appendChild(body);
await paintInto(body);
window.__rendered = true;
"""
PAINT_PAGE_JS = PAINT_JS + """
await paintInto(document.getElementById('host'));
window.__rendered = true;
"""


HARNESS_JS = routes_js() + """
import { render } from '%s';
const q = new URLSearchParams(location.search);
const vm = await (await fetch('/render-test/vm/' + q.get('case') + '.json')).json();
const opts = JSON.parse(q.get('o') || '{}');
const host = document.getElementById('host');
window.__handle = render(host, vm, Object.assign({ tables: false, designOn: q.get('design') === '1', theme: q.get('theme') || 'inherit', links: { route: routeHref }, entityHref: (l) => '/v/' + encodeURIComponent(l.kind) + '/' + String(l.id).split('/').map(encodeURIComponent).join('/') }, opts));   // the host's map: the default template
await window.__handle.ready;
window.__rendered = true;
""" % LIB


SHADOW_HARNESS_JS = HARNESS_JS.replace("/static/render/", "/static-shadow/render/")


LAB_HTML = ('<!DOCTYPE html><html lang="en"><head><meta charset="utf-8"><title>lab</title><link rel="stylesheet" href="/render-test/page.css"></head><body>'
            '<div id="host"></div><script src="/render-test/csp.js"></script><script src="/render-test/entityhref.js"></script>'      # the page's published link map (Drishti.entityHref), as the console's pages have it
            '<script type="module" src="/render-test/lab.js"></script></body></html>')
# a foreign host page: the same lab, but the page names no entity resolver of its own (no Drishti.entityHref): the library reads the server's published link map
FOREIGN_HTML = LAB_HTML.replace('<script src="/render-test/entityhref.js"></script>', "")
# the lab page: the library's module and its parts on window, every drishti:* event recorded, window.open counted (never called in place)
LAB_JS = """
import * as R from '%s';
window.R = R;
window.__events = [];
window.__opened = [];
window.open = function () { window.__opened.push([...arguments]); return null; };
const host = document.getElementById('host');
['navigate', 'row-click', 'select', 'paint', 'loaded', 'tick', 'ready', 'error', 'deleted', 'restored', 'pivot', 'key'].forEach((n) =>
  host.addEventListener('drishti:' + n, (e) => { const d = Object.assign({}, e.detail); delete d.host; window.__events.push([n, JSON.parse(JSON.stringify(d))]);
    if (window.__cancel && window.__cancel.includes(n)) { e.preventDefault(); } }));
window.vm = async (name) => (await fetch('/render-test/vm/' + name + '.json')).json();
window.__lab = true;
""" % LIB


class Site:
    """The made-up origin: static files from web/static, test pages and ViewModels from memory; every request is recorded."""

    def __init__(self):
        self.pages: dict[str, str] = {"/render-test/library.html": library_html(), "/render-test/csp.js": CSP_JS, "/render-test/entityhref.js": ENTITY_HREF_JS, "/render-test/trees.js": TREES_JS, "/render-test/chips.js": CHIPS_JS, "/render-test/harness.js": HARNESS_JS, "/render-test/shadow-harness.js": SHADOW_HARNESS_JS, "/render-test/shadowlib.html": shadow_library_html(), "/render-test/shell.html": shell_html(), "/render-test/shell.js": SHELL_JS, "/render-test/shellpage.html": shellpage_html(), "/render-test/shellpage.js": SHELLPAGE_JS, "/render-test/paint.html": paint_html(), "/render-test/paint.js": PAINT_PAGE_JS,
                                     "/render-test/page.css": "body { margin: 0; }", "/render-test/lab.html": LAB_HTML, "/render-test/foreign.html": FOREIGN_HTML, "/render-test/lab.js": LAB_JS}
        self.requests: list[str] = []
        #: the server's link map as the embed route /embed/v2/links answers it for the reader (a test changes it); None: the server publishes none (404)
        self.link_map: dict | None = {"links": 1, "version": "t1", "base": ORIGIN, "signIn": {"how": "page"},
                                      "kinds": {"counterparty": {"address": "{base}/v/{kind}/{id}", "title": "Counterparty"}}}

    def add_vm(self, name: str, vm: dict):
        self.pages[f"/render-test/vm/{name}.json"] = json.dumps(vm)

    def add_console(self, name: str, html: str):
        self.pages[f"/render-test/console/{name}.html"] = html

    def answer(self, url: str, method: str = "GET", post_json=None):
        """What the made-up origin answers: None for a request off it (aborted), else (status, body, headers)."""
        u = urlparse(url)
        if f"{u.scheme}://{u.netloc}" != ORIGIN:
            return None
        path = u.path
        headers = {"Content-Security-Policy": CSP, "X-Content-Type-Options": "nosniff"}
        if path == "/api/pivot/inline" and method == "POST":     # the pivot engine, stood in (Chart any table on the shown rows)
            from engine_standin import inline_answer
            return 200, json.dumps(inline_answer(post_json or {})), {**headers, "Content-Type": "application/json; charset=utf-8"}
        if path == "/embed/v2/links":
            if self.link_map is None:
                return 404, json.dumps({"code": "DRS-9404", "detail": "no link map"}), {**headers, "Content-Type": "application/json"}
            return 200, json.dumps(self.link_map), {**headers, "Content-Type": "application/json", "ETag": '"' + self.link_map["version"] + '"'}
        if path in self.pages or (path + "?" + u.query) in self.pages:
            path = path if path in self.pages else path + "?" + u.query
            body = self.pages[path]
            ctype = ("text/event-stream" if path.startswith(("/render-test/sse/", "/api/stream/")) else "text/html" if path.endswith(".html") else "application/json" if (path.endswith(".json") or path.startswith("/api/"))
                     else "text/css" if path.endswith(".css") else "text/javascript")
            return 200, body, {**headers, "Content-Type": ctype + "; charset=utf-8"}
        if path.startswith("/static-shadow/"):
            got = _shadow_static(path)
            if got:
                return 200, got[0], {**headers, "Content-Type": got[1]}
        if path.startswith("/static/"):
            got = _static(path)
            if got:
                return 200, got[0], {**headers, "Content-Type": got[1]}
        return 404, "not found", headers

    def handle(self, route):
        url = route.request.url
        self.requests.append(url)
        got = self.answer(url, route.request.method, route.request.post_data_json if route.request.method == "POST" else None)
        if got is None:
            return route.abort()
        return route.fulfill(status=got[0], body=got[1], headers=got[2])

    def async_handler(self, seen: list):
        """A request handler for Playwright's async API that records the page's own requests in ``seen`` (pages drawn at once each
        keep their own list)."""
        async def handle(route):
            url = route.request.url
            seen.append(url)
            got = self.answer(url, route.request.method, route.request.post_data_json if route.request.method == "POST" else None)
            if got is None:
                return await route.abort()
            return await route.fulfill(status=got[0], body=got[1], headers=got[2])
        return handle


class SiteServer:
    """``site`` served over HTTP on 127.0.0.1:``port`` (threads; the answers of Site.answer, static files cacheable for an hour)."""

    def __init__(self, site: "Site", port: int = SITE_PORT):
        import threading
        from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

        class Handler(BaseHTTPRequestHandler):
            protocol_version = "HTTP/1.1"

            def _answer(self, method):
                post = None
                if method == "POST":
                    n = int(self.headers.get("Content-Length") or 0)
                    try:
                        post = json.loads(self.rfile.read(n) or b"null")
                    except ValueError:
                        post = None
                site.requests.append(ORIGIN + self.path)
                status, body, headers = site.answer(ORIGIN + self.path, method, post) or (404, "not found", {})
                data = body if isinstance(body, bytes) else str(body).encode()
                self.send_response(status)
                for k, v in headers.items():
                    self.send_header(k, v)
                if self.path.startswith("/static/") and status == 200:
                    self.send_header("Cache-Control", "max-age=3600")
                else:
                    self.send_header("Cache-Control", "no-store")
                self.send_header("Content-Length", str(len(data)))
                self.end_headers()
                self.wfile.write(data)

            def do_GET(self):  # noqa: N802 - the http.server name
                self._answer("GET")

            def do_POST(self):  # noqa: N802
                self._answer("POST")

            def log_message(self, *a):
                pass

        ThreadingHTTPServer.allow_reuse_address = True
        self.httpd = ThreadingHTTPServer(("127.0.0.1", port), Handler)
        self.httpd.daemon_threads = True
        self.thread = threading.Thread(target=self.httpd.serve_forever, name="render-site", daemon=True)
        self.thread.start()

    def close(self) -> None:
        self.httpd.shutdown()
        self.httpd.server_close()


_STATIC: dict = {}


def _static(path: str):
    """(bytes, content type) of a file under web/static, read once per run (the files do not change under a test run)."""
    if path in _STATIC:
        return _STATIC[path]
    if path.startswith(_pin.URL_BASE + "/"):                       # the pinned Elements tree is vendored outside the console's folder (core/elements_pin.py)
        f, home = (_pin.VENDOR / path[len(_pin.URL_BASE) + 1:]).resolve(), _pin.VENDOR
    else:
        f, home = (WEB / "static" / path[len("/static/"):]).resolve(), WEB / "static"
    if not f.is_file() and f.parent.name in ("js", "css") and not f.name.startswith("drishti_"):
        f = f.with_name("drishti_" + (f.name[len("drishti-"):] if f.name.startswith("drishti-") else f.name))   # an old name, as CompressedStatic answers it
    got = None
    if f.is_file() and home in f.parents:
        ctype = {".js": "text/javascript", ".css": "text/css", ".json": "application/json", ".woff2": "font/woff2"}.get(f.suffix) or mimetypes.guess_type(f.name)[0] or "application/octet-stream"
        got = (f.read_bytes(), ctype)
    _STATIC[path] = got
    return got


def _shadow_static(path: str):
    """``/static-shadow/<x>`` is ``/static/<x>`` with ``render/<v>/m/drishti_screen.js`` handing the painter the host options of SHADOW_OPTIONS_JS (the shadow comparison only)."""
    got = _static("/static/" + path[len("/static-shadow/"):])
    if got and re.fullmatch(r"/static-shadow/render/[^/]+/m/drishti_screen\.js", path):
        text = got[0].decode("utf-8")
        assert "paintView(el, vm, this.paintOptions())" in text, "drishti_screen.js changed: the shadow host options need a new hook"
        text = text.replace("paintView(el, vm, this.paintOptions())", "paintView(el, vm, SHADOW_OPTIONS(this.paintOptions()))") + "\n" + SHADOW_OPTIONS_JS
        return text.encode("utf-8"), got[1]
    return got


READ_JS = """
async () => {
  const host = document.querySelector('#host');
  const scope = host ? (host.shadowRoot || host) : null;
  const painted = !!(scope && scope.querySelector('.dv-view'));
  const view = painted ? scope.querySelector('.dv-view') : document.querySelector('body > .view');
  const vis = (el) => el.checkVisibility ? el.checkVisibility() : !!(el.offsetWidth || el.offsetHeight || el.getClientRects().length);
  const norm = (s) => String(s || '').replace(/\\s+/g, ' ').trim();
  const E = window.echarts;
  const charts = [];
  view.querySelectorAll(painted ? '[data-panel]' : '.pnl').forEach((p) => {
    p.querySelectorAll(painted ? '.dv-chart' : '.chart, .xchart').forEach((el, i) => {
      const c = E && E.getInstanceByDom(el);
      if (!c) { return; }
      const o = c.getOption();
      const series = (o.series || []).map((s) => ({ type: s.type, name: s.name == null ? '' : String(s.name), data: JSON.parse(JSON.stringify(s.data || null, (k, v) => typeof v === 'function' ? undefined : v)) }));
      charts.push([p.getAttribute('data-panel'), series]);
    });
  });
  const cells = [...view.querySelectorAll('td, th, dd, dt')].filter(vis).map((c) => norm(c.textContent)).filter(Boolean);
  // a chart's marks (points, places, nodes) open their entities: on the console also as a list of links under the chart, in the painter by a
  // click on the mark (the chart's own link event); those are compared as the chart's series, not as links
  const inChart = (a) => { const p = a.closest(painted ? '[data-panel]' : '.pnl'); return !!(p && p.querySelector(painted ? '.dv-chart' : '.chart, .xchart, .graph, [data-graph]')); };
  const links = [...view.querySelectorAll('a[href]')].filter((a) => vis(a) && !inChart(a)).map((a) => a.getAttribute('href')).filter((h) => /^\\/v\\//.test(h));
  // per panel: the words of its body (its states and affordances), and the outside addresses opened in a new tab (parity gaps, RENDERER_PARITY_GAPS.md)
  const bodies = {};
  view.querySelectorAll(painted ? '[data-panel]' : '.pnl').forEach((p) => { const b = p.querySelector(painted ? '.dv-panel-b' : '.pnl-b'); bodies[p.getAttribute('data-panel')] = norm(b ? b.textContent : ''); });
  const external = [...view.querySelectorAll('a[target="_blank"]')].filter(vis).map((a) => a.getAttribute('href'));
  const se = document.scrollingElement;
  return { painted, text: norm(view.textContent), cells, links, charts, bodies, external, overflow: se.scrollWidth - window.innerWidth, csp: window.__csp || [] };
}
"""


def settle(page, timeout=15000):
    """Waits until the charts and the map shapes have been drawn (network idle, then two frames). The library's own tests use it; the
    parity suites wait on the page's settled signal instead (browser_harness.settled)."""
    page.wait_for_load_state("networkidle", timeout=timeout)
    page.evaluate("() => new Promise((r) => requestAnimationFrame(() => requestAnimationFrame(r)))")
    page.wait_for_timeout(150)   # wait-ok: the library tests' settle, kept as it was (TEST_HARNESS.md rule 3 names the signal for new tests)


def read(page) -> dict:
    """What is compared of a drawn view: its text, every cell, every entity link, every chart's series (from the engine's option)."""
    return page.evaluate(READ_JS)


OPEN_ALL_JS = """
async () => {
  const host = document.querySelector('#host');
  const scope = host ? (host.shadowRoot || host) : null;
  if (!scope || !scope.querySelector('.dv-view')) { return 0; }
  const frame = () => new Promise((r) => requestAnimationFrame(() => requestAnimationFrame(r)));
  let clicks = 0;
  scope.querySelectorAll('details.dv-data:not([open])').forEach((d) => { d.open = true; clicks++; });          // a chart's data table (its text alternative), opened as the console's Data details are
  for (let round = 0; round < 200; round++) {
    const todo = [...scope.querySelectorAll('.dv-more-btn:not([hidden]), .dv-twisty[aria-expanded="false"]')];
    if (!todo.length) { break; }
    todo.forEach((b) => { b.click(); clicks++; });
    await frame();
  }
  return clicks;
}
"""


async def open_all_async(page) -> int:
    """Opens everything the painter keeps a click away (a long table's further pages, closed tree and pivot rows), so its content is read
    as the console's page shows it (test_render_parity_browser.py, INTENTIONAL "pages-and-closed-rows"); answers the clicks made."""
    return await page.evaluate(OPEN_ALL_JS)


async def read_async(page) -> dict:
    """read(), on Playwright's async API (the per-worker browser of browser_harness.py)."""
    return await page.evaluate(READ_JS)
