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
"""The modules' console parts, hosted declaratively (docs/architecture/KERNEL_AND_MODULES.md sections 4.7, 9 and 12).

A module's console part is the ``console/`` folder of its ``.dmod`` (``plugin.yaml`` format 2, templates, ``drishti_<module>-*`` statics,
menus, words, Home cards), its ``docs/`` (Help) and its ``elements/<lib>/`` (a domain Elements library). The console
reads them and runs nothing of them: no module Python is imported, no route is registered by a module. Two sources, one way:

* the server's module registry (``GET /public/modules/console``): every module this server booted, active or off; an active version's part arrives as a zip
  (``/public/modules/console/<id>/<version>``) and is kept under ``<cache>/<id>/<version>-<hash16>/`` (the version alone when the server gives no content hash). The console reads no modules folder
  (THIN_CONSOLE_DESIGN.md, step S2).

What a snapshot holds is swapped whole (copy-on-write, no lock on the request path) and holds nothing of any person (session isolation):
the parts that are active, the modules that are off (with the names they own, so saved work says *needs module X*),
and the parts refused (a check failed: a copy of Drishti Elements or of a vendored library, a file without the ``drishti_`` prefix, code in
the console part, a template that reaches past ``kernel/`` and its own namespace). A refused part is absent, and Admin -> Modules says why.
"""
from __future__ import annotations

import asyncio
import dataclasses
import hashlib
import io
import logging
import os
import re
import shutil
import time
import uuid
import zipfile
from dataclasses import dataclass, field
from pathlib import Path
from urllib.parse import quote

import yaml

from core import module_api, module_hooks

LOG = logging.getLogger("drishti.console.module_parts")
_REF = re.compile(r"{%-?\s*(?:extends|include|import|from)\s+['\"]([^'\"]+)['\"]")
_PARAM = re.compile(r"{(\w+)(\.\.\.)?}")        # {name}: one segment; {name...}: the rest of the path
_ALIAS_SEGMENT = re.compile(r"^(?:[A-Za-z0-9_.~-]|{\w+(?:\.\.\.)?})+$")
#: the kernel's own first path segments an alias may not take (section 9.9); the console adds every one its routes use (``reserved``)
RESERVED = frozenset({"m", "t", "pivot", "bi", "build", "admin", "help", "data", "static", "api", "embed", "public", "healthz", "readyz", "go", "v", "form",
                      "login", "logout", "auth", "live", "home", "lens", "what", "func", "datamap", "export", "phone", "docs"})
MAX_QUERY = 2048


def _compile(path: str) -> re.Pattern:
    """A route or alias path as a regular expression: ``{name}`` one segment, ``{name...}`` the rest of the path."""
    out, last = [], 0
    for m in _PARAM.finditer(path):
        out.append(re.escape(path[last:m.start()]))
        out.append(f"(?P<{m.group(1)}>{'.+' if m.group(2) else '[^/]+'})")
        last = m.end()
    out.append(re.escape(path[last:]))
    return re.compile("".join(out))


_QNAME = re.compile(r"[A-Za-z][\w.-]{0,63}")


def _query_ok(raw) -> bool:
    return isinstance(raw, list) and all((isinstance(e, str) and _QNAME.fullmatch(e)) or (isinstance(e, dict) and all(_QNAME.fullmatch(str(k)) for k in e))
                                         for e in raw)


def _query(raw) -> tuple:
    """``query:`` of a route: names (``scope``) or ``{name: default}`` entries, as ``((name, default), ...)``."""
    out = []
    for e in raw if isinstance(raw, list) else []:
        if isinstance(e, str) and _QNAME.fullmatch(e):
            out.append((e, ""))
        elif isinstance(e, dict):
            out += [(str(k), "" if v is None else str(v)) for k, v in e.items() if _QNAME.fullmatch(str(k))]
    return tuple(out)

_CODE = (".py", ".pyc", ".jar", ".class", ".so", ".dll", ".exe", ".sh", ".ps1")
MAX_ZIP = 64 * 1048576


@dataclass(frozen=True)
class Route:
    """One declared route (``routes:`` of plugin.yaml): a composed page (``page:``) or a Sutra (``sutra:``), under ``/m/<id>/``."""
    id: str
    path: str
    rx: re.Pattern
    page: str = ""
    sutra: str = ""
    function: str = ""
    title: str = ""
    aliases: tuple = ()          # ``alias:``: the older addresses that answer this page too (path patterns outside /m/), the page's canonical address stays /m/<id>/...
    query: tuple = ()            # ``query:``: the query parameters its page may read, as ((name, default), ...); nothing else of the request is seen
    playground: tuple = ()       # ``playground:``: the measures whose playground this page is (``PLAY <MEASURE>``, the kernel's word), upper case

    def match(self, rest: str) -> dict | None:
        m = self.rx.fullmatch("/" + rest.strip("/"))
        return m.groupdict() if m else None

    def match_alias(self, path: str) -> dict | None:
        """The path variables when ``path`` (a whole console path, ``/page/DESK:RATES``) is one of this route's aliases."""
        for _p, rx in self.aliases:
            m = rx.fullmatch("/" + path.strip("/"))
            if m:
                return m.groupdict()
        return None

    def read_query(self, query_params) -> dict:
        """The declared query parameters of a request (the first value of each, at most 2048 characters; the default when absent)."""
        return {n: (str(query_params.get(n))[:MAX_QUERY] if query_params.get(n) not in (None, "") else d) for n, d in self.query}

    def url(self, module: str, **params) -> str:
        return f"/m/{module}" + _PARAM.sub(lambda m: quote(str(params.get(m.group(1), "")), safe="/" if m.group(2) else ""), self.path)


@dataclass(frozen=True)
class Part:
    """An active module's console part, read from its folder."""
    id: str
    version: str
    title: str
    folder: Path
    routes: tuple = ()
    menus: tuple = ()
    cards: tuple = ()
    lenses: tuple = ()
    help: dict = field(default_factory=dict, hash=False, compare=False)
    source: str = "server"
    api: object = None           # its declared API (``api:`` of plugin.yaml, core/module_api.py): the endpoints its pages may call, nothing else
    hooks: object = None         # what it declares for the core's hooks (core/module_hooks.py): words, phone pages, Build types, ...
    visuals: tuple = ()          # its own visual types (``visuals:`` of plugin.yaml): kinds its domain library registers (the custom-visual SDK)
    presets: dict = field(default_factory=dict, hash=False, compare=False)       # its Pivot presets (``console/pivot-presets.yaml``, ``presets:``), by name, as the file has them
    in_context: dict = field(default_factory=dict, hash=False, compare=False)   # pages that open from another page (``in-context:`` of plugin.yaml): address -> where from
    chash: str = ""             # the first 16 hex of the SHA-256 of its DMOD.MF the server lists (empty: a development folder or an older server)
    under_construction: tuple = ()   # what it registers as unbuilt (``under-construction:`` of plugin.yaml): ``{id, treatment, menus, help, ...}``, drawn by core/under_construction.py
    admin_pages: tuple = ()      # its Admin pages (``admin-pages:`` of plugin.yaml): ``{id, label, icon, desc}``, an administrator's tabs beside the kernel's (each address: :meth:`admin_href`, the server's table)
    browser: dict = field(default_factory=dict, hash=False, compare=False)   # its manifest's ``browser:`` section as the server's copy has it (core/browser_python.py reads its ``python`` list)
    doors: dict = field(default_factory=dict, hash=False, compare=False)        # its menu, card, word, playground and Admin doors as the server's table has them (``/public/modules/doors``): (kind, id) -> row

    def door(self, item: dict) -> dict | None:
        """The server's door of one of its menu entries (``label``) or Home cards (``title``): ``{address, state, reason, fix}``, None when the
        table has no such door (an older server). Entries that share a label (a released package; C19 refuses it in a new one) are keyed
        ``<label>@<route|href|cmd|fill>`` as the server keys them (DeclaredDoors.sharedKey)."""
        kind, key = ("menu", item.get("label")) if item.get("label") else ("card", item.get("title"))
        d = self.doors.get((kind, str(key or "")))
        if d is None:                                       # a label two entries share (a released package): each door keyed by its target
            target = next((str(item[k]) for k in ("route", "href", "cmd", "fill") if item.get(k)), "")
            d = self.doors.get((kind, f"{key or ''}@{target}"))
        return d

    def word_open(self, word: str) -> bool:
        """Whether the server's table has the module's word as an open door (a word it does not declare, or a missing one, opens nothing here)."""
        d = self.doors.get(("word", str(word or "").upper()))
        return d is not None and d.get("state") != "missing"

    def admin_href(self, page: dict) -> str:
        """An Admin page's address, from the server's table (``admin-pages:``: its route, href or /admin/<id>); empty when the door is missing."""
        d = self.doors.get(("admin", str(page.get("id") or "")))
        return str(d.get("address") or "") if d is not None and d.get("state") != "missing" else ""

    @property
    def tag(self) -> str:
        """The version as its URLs and cache folder name it: ``<version>-<hash16>`` when the server gave a content hash, else the version."""
        return f"{self.version}-{self.chash}" if self.chash else self.version

    def visual_list(self) -> list[dict]:
        """Each visual with the address of the library file that registers it (``/m/<id>/elements/<lib>/<version>/<file>``)."""
        return [dict(v, module=self.id, version=self.version, script=f"/m/{self.id}/elements/{v['library']}/{self.tag}/{v['file']}")
                for v in self.visuals]

    @property
    def templates(self) -> Path:
        return self.folder / "console" / "templates"

    @property
    def pages(self) -> Path:
        return self.folder / "console" / "pages"

    @property
    def knowledge(self) -> Path:
        """Where its Knowledge pages and glossary sit (``docs/knowledge/``: ``*.md`` pages and ``glossary.yaml``, the kernel's own layout)."""
        return self.folder / "docs" / "knowledge"

    def asset(self, path: str) -> str:
        return f"/m/{self.id}/static/{self.tag}/{path.lstrip('/')}"

    def route(self, rid: str) -> Route | None:
        return next((r for r in self.routes if r.id == rid), None)

    def word(self, word: str) -> Route | None:
        w = word.upper()
        return next((r for r in self.routes if r.function and r.function.upper() == w), None)

    def playgrounds(self) -> list[tuple[str, Route]]:
        """Its playgrounds: (measure, route), each measure once."""
        return [(m, r) for r in self.routes for m in r.playground]

    def alias(self, path: str) -> tuple[Route, dict] | None:
        """The route a declared alias path opens (and its path variables), or None."""
        for r in self.routes:
            got = r.match_alias(path)
            if got is not None:
                return r, got
        return None


@dataclass(frozen=True)
class Gone:
    """A module that is off: its title, state and the names it owns (``function W``, ``kind k``, ``lens l``)."""
    id: str
    title: str
    state: str
    claims: tuple = ()

    def words(self) -> list[str]:
        return [c.split(" ", 1)[1] for c in self.claims if c.startswith("function ")]

    def lenses(self) -> list[str]:
        return [c.split(" ", 1)[1] for c in self.claims if c.startswith("lens ")]

    @property
    def text(self) -> str:
        return f"needs module {self.id} (off)"


@dataclass(frozen=True)
class Snapshot:
    parts: dict = field(default_factory=dict)
    gone: dict = field(default_factory=dict)
    refused: dict = field(default_factory=dict)
    fingerprint: str = ""


EMPTY = Snapshot()


def _routes(module: str, raw: list) -> tuple:
    out = []
    declares = any(isinstance(r, dict) and "playground" in r for r in raw or [])   # none: the fallback of one release (DeclaredDoors.inferredPlaygrounds)
    for r in raw or []:
        if not isinstance(r, dict) or not r.get("id") or not str(r.get("path") or "").startswith("/"):
            continue
        path = str(r["path"])
        al = r.get("alias")
        aliases = tuple((str(a), _compile(str(a))) for a in ([al] if isinstance(al, str) else al if isinstance(al, list) else []) if _alias_problem(str(a)) is None)
        fn = str(r.get("function") or "").upper()
        out.append(Route(str(r["id"]), path, _compile(path), str(r.get("page") or ""), str(r.get("sutra") or ""), fn,
                         str(r.get("title") or r["id"]), aliases, _query(r.get("query")), _playground(r.get("playground"), fn, bool(r.get("page")) and not declares)))
    return tuple(out)


def _playground(raw, function: str, infer: bool) -> tuple:
    """The measures a route is the playground of: ``playground: SACVA`` or ``[SACVA, CVA]``. For one release, a module that declares no
    ``playground:`` at all keeps the older form (``infer``: a page route whose word is ``<MEASURE>PLAY``), as the server's doors do
    (DeclaredDoors.inferredPlaygrounds, with a start-log warning naming the module); the next release drops it."""
    given = [raw] if isinstance(raw, str) else raw if isinstance(raw, list) else []
    out = [str(m).strip().upper() for m in given if PLAY_MEASURE.fullmatch(str(m).strip().upper())]
    if not out and infer and function.endswith(PLAY_WORD) and PLAY_MEASURE.fullmatch(function[:-len(PLAY_WORD)]):
        out = [function[:-len(PLAY_WORD)]]
    return tuple(dict.fromkeys(out))


def fill_door(address: str, value: str) -> str:
    """A door's address with its one parameter filled by typed text, as the server fills a record into a door (DeclaredDoors.fill); the
    address itself is the server's (a ``hook`` door), never one made here."""
    from urllib.parse import quote
    return re.sub(r"\{(\w+)(\.\.\.)?\}", lambda m: quote(value, safe=""), address, count=1)


def go_href(text: str) -> str:
    """``/go?q=<text> <GO>``: what the command line opens for a typed command, as the server's word doors write it (DeclaredDoors.go). The
    console's links into a module by a word (type-ahead lines, hook lines) go through it, so the command line resolves them, never a route here."""
    from urllib.parse import quote
    return "/go?q=" + quote(f"{text} <GO>", safe="")


DOOR_KINDS = ("menu", "card", "word", "playground", "admin", "hook")   # the doors of the server's table the console draws from (DeclaredDoors.KINDS)
PLAY_WORD = "PLAY"                                 # the kernel's playground word: PLAY <MEASURE> (routes/terminal_routes.py play_redirect)
PLAY_MEASURE = re.compile(r"[A-Z][A-Z0-9]{1,15}")   # a measure as PLAY takes it: VAR, SACVA, SACCR, FRTB


def _alias_problem(alias: str, reserved=frozenset()) -> str | None:
    """Why a path alias is not one (None: it is): a plain path from /, outside the kernel's own first segments (section 9.9)."""
    if not alias.startswith("/") or alias == "/" or "?" in alias or "//" in alias or ".." in alias.split("/") or alias.endswith("/"):
        return f"alias '{alias}': a path of plain segments from /"
    segments = alias.strip("/").split("/")
    if not all(_ALIAS_SEGMENT.match(x) for x in segments):
        return f"alias '{alias}': a path of plain segments from /, {{name}} or {{name...}} for a variable one"
    if segments[0] in RESERVED or segments[0] in reserved:
        return f"alias '{alias}': /{segments[0]} is a reserved name (the kernel's own)"
    return None


def _yaml(f: Path) -> dict:
    try:
        return dict(yaml.safe_load(f.read_text(encoding="utf-8")) or {})
    except (OSError, yaml.YAMLError, ValueError, TypeError):
        return {}


def hub_problems(hub) -> list[str]:
    """Why a module's Help file ``hub:`` is not usable (empty: it is). ``hub: {position: <number> | {before: <tile id>} | {after: <tile id>},
    most-used: [{slug: <page>, label: <chip text>, position: <place in the row>}]}``: where the module's tiles stand on the Help hub (a number counts the tiles the person sees from 0;
    default: at the end) and the pages its people find under "Most used"."""
    if hub is None:
        return []
    if not isinstance(hub, dict):
        return ["help file hub: a map with position and/or most-used, got " + repr(hub)]
    out = [f"help file hub: unknown key {k!r} (position, most-used)" for k in hub if k not in ("position", "most-used")]
    pos = hub.get("position")
    if "position" in hub:
        if isinstance(pos, dict):
            if len(pos) != 1 or next(iter(pos)) not in ("before", "after") or not isinstance(next(iter(pos.values())), str) or not next(iter(pos.values())):
                out.append("help file hub position: {before: <tile id>} or {after: <tile id>}, got " + repr(pos))
        elif isinstance(pos, bool) or not isinstance(pos, int) or pos < 0:
            out.append("help file hub position: a whole number from 0, {before: <tile id>} or {after: <tile id>}, got " + repr(pos))
    if "most-used" in hub:
        mu = hub["most-used"]
        if not isinstance(mu, list):
            out.append("help file hub most-used: a list of {slug, label}, got " + repr(mu))
        else:
            for m in mu:
                if not isinstance(m, dict) or not isinstance(m.get("slug"), str) or not m["slug"] or not isinstance(m.get("label", ""), str) \
                        or (("position" in m) and (isinstance(m["position"], bool) or not isinstance(m["position"], int) or m["position"] < 0)):
                    out.append("help file hub most-used: each entry has a slug (the page), an optional label and an optional position (a whole number from 0 in the row), got " + repr(m))
    return out


def _help(module: str, title: str, folder: Path, manifest: dict) -> dict:
    """The module's Help (``docs.help`` of its manifest): a section head per ``sections:`` entry and its pages, each read from the module's
    ``docs/`` folder (a ``file:`` relative to the Help file), tagged with the module (so they go when it goes). Its ``contextual:`` (F1: screen to
    ``slug#anchor``) and ``knowledge:`` (What does this mean?: screen or kind to ``slug#anchor``) maps pass through."""
    name = str(((manifest.get("docs") or {}).get("help")) or "")
    if not name:
        return {}
    hf = folder / name
    data = _yaml(hf)
    heads, pages = [], []
    for s in data.get("sections") or []:
        if not isinstance(s, dict) or not s.get("id"):
            continue
        sid = f"module-{module}-{s['id']}" if s["id"] != module else f"module-{module}"
        guides, groups = [], {}            # a page's ``group:`` (a pack of the Bring your data pages) is a group of the section, in order
        for i, p in enumerate(s.get("pages") or []):
            if not isinstance(p, dict) or not p.get("file"):
                continue
            f = (hf.parent / str(p["file"])).resolve()
            if folder.resolve() not in f.parents or not f.is_file():
                continue
            guides.append({"slug": f"{sid}-{i + 1}", "doc": str(f), "package": str(folder), "title": str(p.get("title") or f.stem), "domain": module,
                           "icon": "puzzle", "summary": str(p.get("summary") or ""), "pack": str(p.get("pack") or ""),
                           "engine": str(p.get("engine") or "")})   # an engine that runs nowhere greys (administrator) or leaves out the page
            groups.setdefault(str(p.get("group") or s.get("title") or title), []).append(guides[-1])
        if not guides:
            continue                                            # pages the package does not carry (a module run from its sources)
        heads.append({"id": sid, "name": str(s.get("title") or title), "icon": "puzzle", "blurb": f"The {title} module", "domain": module})
        pages.append({"id": sid, "groups": [{"title": g, "guides": gs} for g, gs in groups.items()]})
    return {"help-sections": heads, "sections": pages, "hub": dict(data["hub"]) if isinstance(data.get("hub"), dict) else {}, "hub-problems": hub_problems(data.get("hub")),
            **{k: {str(a): str(b) for a, b in data[k].items()} for k in ("contextual", "knowledge") if isinstance(data.get(k), dict)}}   # F1 and What does this mean? targets (core/modules.py help_map)


class ModuleParts:
    """The console's hosted module parts: refreshed from the server (at most every ``ttl`` seconds, or at once when asked), swapped whole."""

    def __init__(self, cache: Path, web: Path, ttl: float = 5.0):
        self.cache, self.web, self.ttl = Path(cache), Path(web), float(ttl)
        self.snapshot: Snapshot = EMPTY
        self._checked = 0.0
        self._lock = asyncio.Lock()
        self._envs: dict[tuple[str, str], object] = {}
        self._kernel_hashes: frozenset[str] | None = None
        self.reserved = lambda: frozenset()          # the console's own first path segments (app.py sets it from its routes)
        self._libs = frozenset(p.name for p in (self.web / "static" / "elements").iterdir()) if (self.web / "static" / "elements").is_dir() else frozenset()

    # ---- refresh -----------------------------------------------------------------------------------------------------------------
    #: the console's service identity, as a callable (set by the app): the server names its modules to the console and to signed-in people only
    ident = None

    def _who(self) -> dict:
        return {"ident": self.ident()} if self.ident is not None else {}

    async def refresh(self, backend, loaded=None, force: bool = False) -> bool:
        """Asks the server what is deployed and swaps the snapshot when anything changed; True when it did. ``loaded``: the modules the
        server's about lists (kept in the fingerprint: a module loaded or unloaded asks again). A server that cannot say keeps the snapshot."""
        if not force and time.monotonic() - self._checked < self.ttl:
            return False
        async with self._lock:
            if not force and time.monotonic() - self._checked < self.ttl:
                return False
            self._checked = time.monotonic()
            try:
                listed = await backend.public("/public/modules/console", timeout=5.0, **self._who())
            except Exception as e:  # noqa: BLE001 - an older server or one not reachable: the parts stay as they are
                LOG.debug("module parts: the server's list is not available (%s)", e)
                listed = None
            if listed is None and self.snapshot is not EMPTY:
                return False
            entries = [m for m in (listed or {}).get("modules") or [] if isinstance(m, dict) and m.get("id")]
            key = repr(sorted((str(m.get("id")), str(m.get("version")), str(m.get("state")), str(m.get("contentHash") or "")[:16])
                              for m in entries)) + "|" + repr(sorted(loaded or []))
            unhashed = any(m.get("console") and str(m.get("state")) == "active" and not m.get("contentHash") for m in entries)
            if key == self.snapshot.fingerprint and not (force and unhashed):
                return False                                    # (no hash to tell a changed copy: ``force`` fetches again)
            parts, gone, refused = {}, {}, {}
            for m in entries:
                mid, ver, st = str(m["id"]), str(m.get("version") or ""), str(m.get("state") or "")
                if st != "active":
                    gone[mid] = Gone(mid, str(m.get("title") or mid), st, tuple(str(c) for c in m.get("claims") or []))
                    continue
                if not m.get("console"):
                    continue
                h16 = str(m.get("contentHash") or "")[:16]
                folder = self.cache / mid / (f"{ver}-{h16}" if h16 else ver)
                if h16 and (folder / "module.yaml").is_file():
                    pass                                        # the same content: kept
                else:
                    try:
                        await self._fetch(backend, mid, ver, folder, replace=not h16)
                    except Exception as e:  # noqa: BLE001 - not handed over: absent here, said in the log
                        LOG.warning("module parts: %s %s not fetched (%s)", mid, ver, e)
                        continue
                self._read(mid, folder, "server", parts, refused)
                if mid in parts and h16:
                    parts[mid] = dataclasses.replace(parts[mid], chash=h16)
            try:                                            # the doors table: every menu entry's and card's address, made by the server
                table = await backend.public("/public/modules/doors", timeout=5.0, **self._who())
            except Exception as e:  # noqa: BLE001 - not answered: the links stay unmade (drawn disabled) and the next refresh asks again
                LOG.warning("module parts: the server's doors table is not available (%s)", e)
                table, key = None, key + "|no-doors"
            by: dict[str, dict] = {}
            for r in (table or {}).get("doors") or []:
                if isinstance(r, dict) and r.get("module") and r.get("kind") in DOOR_KINDS:
                    by.setdefault(str(r["module"]), {})[(str(r["kind"]), str(r.get("id") or ""))] = r
            for mid in list(parts):
                parts[mid] = dataclasses.replace(parts[mid], doors=by.get(mid, {}))
            self.snapshot = Snapshot(parts, gone, refused, key)
            self.publish_hooks()
            self._envs = {k: v for k, v in self._envs.items() if k[0] in parts and parts[k[0]].tag == k[1]}
            if listed is not None:
                self._cleanup({str(m["id"]) for m in entries}, {mid: p.folder.name for mid, p in parts.items()})
            LOG.warning("module parts: hosted %s; gone %s; refused %s", sorted(parts), sorted(gone), sorted(refused))
            return True

    def _cleanup(self, listed: set[str], current: dict[str, str]) -> None:
        """Deletes what the swap left behind: older folders of a hosted module, the whole folder of a module the server no longer lists.
        A fetch another worker is making (``*.incoming-*`` younger than a few minutes) stays."""
        try:
            ids = [d for d in self.cache.iterdir() if d.is_dir()]
        except OSError:
            return
        for d in ids:
            if d.name not in listed:
                shutil.rmtree(d, ignore_errors=True)
                continue
            if d.name not in current:
                continue
            for c in d.iterdir():
                if c.name == current[d.name]:
                    continue
                try:
                    if ".incoming-" in c.name and time.time() - c.stat().st_mtime < 300:
                        continue
                except OSError:
                    continue
                shutil.rmtree(c, ignore_errors=True) if c.is_dir() else c.unlink(missing_ok=True)

    def publish_hooks(self) -> None:
        """Hands the hosted parts' declared hooks to the core's registries (core/plugins.py, core/build_registry.py), replacing the last set."""
        from core import build_registry, plugins

        hooks = {p.id: p.hooks for p in self.snapshot.parts.values() if p.hooks is not None}
        plugins.declare(hooks, self.part)
        build_registry.REGISTRY.declare(module_hooks.object_types(list(hooks.values()), build_registry.ObjectType, build_registry.Item))

    async def _fetch(self, backend, mid: str, ver: str, folder: Path, replace: bool = False) -> None:
        data = await backend.public(f"/public/modules/console/{quote(mid, safe='')}/{quote(ver, safe='')}", raw=True, timeout=60.0, **self._who())
        if len(data) > MAX_ZIP:
            raise ValueError("the console part is larger than 64 MB")
        # each fetch unpacks into a folder of its own and renames it into place: the console's workers share the cache, and the
        # first whole copy stays (another worker's copy of the same version is the same files)
        tmp = folder.with_name(f"{folder.name}.incoming-{os.getpid()}-{uuid.uuid4().hex[:8]}")
        with zipfile.ZipFile(io.BytesIO(data)) as z:
            for info in z.infolist():
                target = (tmp / info.filename).resolve()
                if tmp.resolve() not in target.parents or info.is_dir():
                    continue                                    # nothing outside its own folder
                target.parent.mkdir(parents=True, exist_ok=True)
                target.write_bytes(z.read(info))
        folder.parent.mkdir(parents=True, exist_ok=True)
        if replace or not (folder / "module.yaml").is_file():
            shutil.rmtree(folder, ignore_errors=True)               # a copy left half-made, or one without a hash to vouch for it
            try:
                tmp.rename(folder)
                return
            except OSError:
                if not (folder / "module.yaml").is_file():
                    shutil.rmtree(tmp, ignore_errors=True)
                    raise
        shutil.rmtree(tmp, ignore_errors=True)                      # another worker's whole copy is in place

    def _read(self, mid: str, folder: Path, source: str, parts: dict, refused: dict) -> None:
        manifest = _yaml(folder / "module.yaml")
        plugin = _yaml(folder / str(((manifest.get("console") or {}).get("plugin")) or "console/plugin.yaml"))
        title = str(manifest.get("title") or plugin.get("title") or mid)
        help_ = _help(mid, title, folder, manifest)
        problems = self.check(mid, folder, plugin) + self._alias_clashes(mid, plugin, parts) + help_.pop("hub-problems", [])
        if problems:
            refused[mid] = problems
            LOG.warning("module parts: %s refused: %s", mid, "; ".join(problems))
            return
        menus = tuple(dict(x, module=mid) for x in plugin.get("menus") or [] if isinstance(x, dict) and x.get("label"))
        cards = tuple(dict(x, module=mid) for x in (plugin.get("home") or {}).get("cards") or [] if isinstance(x, dict) and x.get("title"))
        lenses = tuple(str(x) for x in plugin.get("lenses") or [])
        visuals = tuple({k: str(x.get(k) or "") for k in ("kind", "library", "file", "title", "summary")}
                        for x in plugin.get("visuals") or [] if isinstance(x, dict) and x.get("kind") and x.get("library") and x.get("file")
                        and (folder / "elements" / str(x["library"]) / str(x["file"])).is_file())
        presets = _yaml(folder / "console" / "pivot-presets.yaml").get("presets")
        in_context = {str(k): str(v or "") for k, v in (plugin.get("in-context") or {}).items()} if isinstance(plugin.get("in-context"), dict) else {}
        admin = tuple({"id": str(x["id"]), "label": str(x.get("label") or x["id"]),
                       "icon": str(x.get("icon") or "puzzle"), "desc": str(x.get("desc") or ""), "module": mid}
                      for x in plugin.get("admin-pages") or [] if isinstance(x, dict) and x.get("id"))
        parts[mid] = Part(mid, str(manifest.get("version") or ""), title, folder, _routes(mid, plugin.get("routes")), menus, cards, lenses,
                          help_, source, api=module_api.parse(mid, plugin.get("api")), hooks=module_hooks.parse(mid, plugin), visuals=visuals,
                          presets=dict(presets) if isinstance(presets, dict) else {}, in_context=in_context, admin_pages=admin,
                          under_construction=tuple(dict(x) for x in plugin.get("under-construction") or [] if isinstance(x, dict) and x.get("id")),
                          browser=dict(manifest["browser"]) if isinstance(manifest.get("browser"), dict) else {})

    @staticmethod
    def _alias_clashes(mid: str, plugin: dict, parts: dict) -> list[str]:
        """An alias another hosted module already claims, or this module claims twice: refused with the reason, never resolved by order
        (section 9.9: the first installed keeps it)."""
        taken = {a: (p.id, r.id) for p in parts.values() for r in p.routes for a, _rx in r.aliases}
        shape = lambda a: _PARAM.sub("{}", a)  # noqa: E731 - /x/{a} and /x/{b} are the same address
        taken = {shape(a): who for a, who in taken.items()}
        out, mine = [], set()
        for r in plugin.get("routes") or []:
            al = r.get("alias") if isinstance(r, dict) else None
            for a in [al] if isinstance(al, str) else al if isinstance(al, list) else []:
                if not isinstance(a, str):
                    continue
                if shape(a) in taken:
                    out.append(f"alias {a} is claimed by {taken[shape(a)][0]} (route {taken[shape(a)][0]}:{taken[shape(a)][1]})")
                elif shape(a) in mine:
                    out.append(f"alias {a} is declared twice")
                mine.add(shape(a))
        return out

    # ---- the checks (section 11: Elements are the console's; section 14.2.1: declarative only) ------------------------------------
    def kernel_hashes(self) -> frozenset[str]:
        """SHA-256 of every file of Drishti Elements and of the vendored libraries the console serves: a module carries none of them."""
        if self._kernel_hashes is None:
            out = set()
            from core import elements_pin
            for root in (self.web / "static" / "elements", self.web / "static" / "vendor", elements_pin.ROOT):     # Elements' release tree is the pin's (CB10)
                for f in root.rglob("*") if root.is_dir() else []:
                    if f.is_file() and f.suffix in (".js", ".mjs", ".css", ".woff2", ".woff", ".ttf"):
                        out.add(hashlib.sha256(f.read_bytes()).hexdigest())
            self._kernel_hashes = frozenset(out)
        return self._kernel_hashes

    def check(self, mid: str, folder: Path, plugin: dict) -> list[str]:
        """Why a console part may not be hosted (empty: it may)."""
        out = []
        if str(plugin.get("format")) != "2":
            out.append("console/plugin.yaml must be format: 2 (every route declared, under /m/" + mid + "/)")
        out += module_api.problems(mid, plugin.get("api"))
        routes = [r for r in plugin.get("routes") or [] if isinstance(r, dict)]
        reserved = frozenset(self.reserved())
        for r in routes:
            al = r.get("alias")
            for a in [al] if isinstance(al, str) else al if isinstance(al, list) else [] if al is None else [None]:
                why = _alias_problem(str(a), reserved) if isinstance(a, str) else "alias: a path, or a list of them"
                if why:
                    out.append(f"route {r.get('id')}: {why}")
            if r.get("query") is not None and not _query_ok(r["query"]):
                out.append(f"route {r.get('id')}: query is a list of parameter names ({{name: default}} for one with a default)")
        out += module_hooks.problems(mid, plugin, {str(r.get("id")) for r in routes})
        for x in plugin.get("under-construction") or []:
            if not isinstance(x, dict) or not x.get("id") or x.get("treatment") not in ("hidden", "under-construction"):
                out.append(f"under-construction: each item has an id and a treatment (hidden or under-construction), got {x!r}")
        hashes = self.kernel_hashes()
        for sub in ("console", "elements"):
            root = folder / sub
            for f in sorted(root.rglob("*")) if root.is_dir() else []:
                if not f.is_file():
                    continue
                rel = f.relative_to(folder).as_posix()
                if f.suffix in _CODE:
                    out.append(f"{rel}: a console part runs no code (declarative only)")
                elif "/vendor/" in rel:
                    out.append(f"{rel}: a vendored library; the console's vendored set serves every module")
                elif (rel.startswith("console/static/") or sub == "elements") and not f.name.startswith("drishti_") and f.name != "README.md":
                    out.append(f"{rel}: every static file starts with drishti_")
                elif f.suffix in (".js", ".mjs", ".css") and hashlib.sha256(f.read_bytes()).hexdigest() in hashes:
                    out.append(f"{rel}: a copy of a Drishti Elements or vendored file; the console serves Elements to every module")
                elif sub == "elements" and len(f.relative_to(root).parts) > 1 and f.relative_to(root).parts[0] in self._libs:
                    out.append(f"{rel}: the library {f.relative_to(root).parts[0]} is the console's own")
                elif f.suffix == ".html":
                    for ref in _REF.findall(f.read_text(encoding="utf-8", errors="replace")):
                        if not (ref.startswith("kernel/") or ref.startswith(mid + ":")):
                            out.append(f"{rel}: reaches {ref} (a module's template sees only kernel/ and its own {mid}: files)")
        return out

    # ---- what the doors ask ------------------------------------------------------------------------------------------------------
    def part(self, mid: str) -> Part | None:
        return self.snapshot.parts.get(mid)

    def gone(self, mid: str) -> Gone | None:
        return self.snapshot.gone.get(mid)

    def word(self, word: str):
        """The (part, route) a typed function word opens (a composed page; a Sutra route is the kernel's page of the word)."""
        w = word.upper()
        for p in self.snapshot.parts.values():
            r = p.word(w)
            if r is not None:
                return p, r
        return None

    def page_words(self) -> list:
        """Every ``(part, route)`` whose route is a composed page with a function word (CVAPLAY): the words the command bar opens by
        :meth:`word`, listed for its type-ahead."""
        return [(p, r) for p in self.snapshot.parts.values() for r in p.routes if r.function and r.page]

    def alias(self, path: str):
        """``(part, route, path variables)`` of a declared alias address (``/page/DESK:RATES``), or None. The console asks this only after
        its own routes missed (core/notfound.py), so an alias never shadows a kernel page."""
        for p in self.snapshot.parts.values():
            hit = p.alias(path)
            if hit is not None:
                return p, hit[0], hit[1]
        return None

    def gone_word(self, word: str) -> Gone | None:
        w = word.upper()
        return next((g for g in self.snapshot.gone.values() if w in {x.upper() for x in g.words()}), None)

    def gone_lens(self, lens: str) -> Gone | None:
        return next((g for g in self.snapshot.gone.values() if lens in g.lenses()), None)

    def menus(self) -> list[dict]:
        return [m for p in self.snapshot.parts.values() for m in p.menus]

    def cards(self, lens: str | None = None) -> list[dict]:
        return [c for p in self.snapshot.parts.values() for c in p.cards if not c.get("lens") or c.get("lens") == lens]

    def ordered(self, shown=None) -> list[Part]:
        """The hosted parts in the one order every merge reads them (by module id), only those ``shown(id)`` keeps (None: every one)."""
        return [p for _i, p in sorted(self.snapshot.parts.items()) if shown is None or shown(p.id)]

    def visuals(self) -> list[dict]:
        """Every hosted module's own visuals (the Elements gallery shows them while the module is on, and only then)."""
        return [v for p in self.snapshot.parts.values() for v in p.visual_list()]

    def knowledge_pages(self) -> list[dict]:
        """The Knowledge pages the hosted modules carry (``docs/knowledge/*.md`` of each, the kernel's own layout): ``{slug, title, path, module,
        module_title}`` in module-id then file order, each slug ``knowledge-<module>-<file>``. The Help library adds them to the Knowledge section."""
        out = []
        for p in self.ordered():
            for f in sorted(p.knowledge.glob("*.md")) if p.knowledge.is_dir() else []:
                title = next((ln[2:].strip() for ln in f.read_text(encoding="utf-8").splitlines() if ln.startswith("# ")), f.stem)
                out.append({"slug": f"knowledge-{p.id}-{f.stem.lower()}", "title": title, "path": f, "module": p.id, "module_title": p.title})
        return out

    def help_heads(self) -> list[dict]:
        return [h for p in self.snapshot.parts.values() for h in p.help.get("help-sections") or []]

    def help_pages(self) -> list[dict]:
        return [s for p in self.snapshot.parts.values() for s in p.help.get("sections") or []]

    def door(self, item: dict) -> dict | None:
        """A menu entry's or card's door in the server's doors table (S15 module doors: the one place a module address is made), or None."""
        p = self.part(str(item.get("module") or ""))
        return p.door(item) if p is not None else None

    def href(self, item: dict) -> str:
        """A menu entry's or card's link, read from the server's doors table: its address, or empty when the door is missing (drawn disabled
        with :meth:`why_not`). Nothing here composes an address from a route name."""
        d = self.door(item)
        return str(d.get("address") or "") if d and d.get("state") != "missing" else ""

    def why_not(self, item: dict) -> str:
        """Why a menu entry or card has no link: the server's reason (the file and key at fault), else that the server has no such door."""
        d = self.door(item)
        if d is None:
            return "this server's doors table has no such entry"
        return str(d.get("reason") or "") if d.get("state") == "missing" else ""

    # ---- the templates: one sandboxed environment per module (section 9.2) -------------------------------------------------------
    def env(self, part: Part, base):
        """The module's own Jinja environment: the console's filters and globals, autoescape on, a loader that reads ``<id>:<path>`` from
        the module's templates and anything else from the console's (its templates reach only ``kernel/``: :meth:`check`)."""
        key = (part.id, part.tag)
        hit = self._envs.get(key)
        if hit is not None:
            return hit
        from jinja2 import BaseLoader, TemplateNotFound

        console_loader = base.loader

        class Loader(BaseLoader):
            def get_source(self, environment, template):
                if template.startswith(part.id + ":"):
                    rel = template.split(":", 1)[1].lstrip("/")
                    for root in (part.templates, part.pages):
                        f = (root / rel).resolve()
                        if root.resolve() in f.parents and f.is_file():
                            src = f.read_text(encoding="utf-8")
                            mtime = f.stat().st_mtime
                            return src, str(f), lambda: f.is_file() and f.stat().st_mtime == mtime
                    raise TemplateNotFound(template)
                return console_loader.get_source(environment, template)

        env = base.overlay(loader=Loader(), autoescape=True)
        env.globals = dict(base.globals)
        pre = str(base.globals.get("BASE", "") or "")     # the console's URL sub-path behind a proxy (core/base_path.py)
        env.globals.update(asset=lambda path: pre + part.asset(path), module={"id": part.id, "version": part.version, "tag": part.tag, "title": part.title},
                           url_for=lambda rid, **kw: (pre + part.route(rid).url(part.id, **kw) if part.route(rid) else "#"),
                           api=lambda path, **q: f"{pre}/m/{part.id}/api/{path.lstrip('/')}")
        env.globals["elements"] = env.get_template("kernel/elements.html").module
        self._envs[key] = env
        return env
