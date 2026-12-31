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

"""A module's declared hooks (docs/architecture/KERNEL_AND_MODULES.md sections 4.7, 9.9 and 9.10): what format 1's code registered in
``core/plugins.py`` (``plugins.word(...)``, ``plugins.phone_page(...)``) is a key of the module's ``console/plugin.yaml`` of format 2. The console
reads the keys and runs nothing of them; one reader for every module, no module's name, word or path is in it::

    words:                   # reserved command words and the console paths they open (the edition switch and the 404 follow them)
      - {word: SCAN, paths: [/scan, /m/sample/api/scan/], mnemonic: false}
    console-commands:        # FUNC's lines, with a pack's, shown while the edition keeps every word of needs
      - {word: GRID, pack: sample-pack, label: Grid view, what: "...", example: "GRID DESK:RATES 20", kind: scan-result, needs: [SCAN]}
    figure-explainers:       # figures that carry the one Explain: the rule as drishti-insight reads it
      - {kind: scan, pages: {desk: DESK}, paths: {SCAN_ENGINE.SCAN: scan}, scope: [CANONICAL], date: BUSINESS_DATE}
    phone-pages:             # a page's parts on the phone: part -> [tier, name in "More on this page"]
      scan: {tiles: [must, "Headline"], tree: [more, Scopes]}
    connector-actions:       # a button on Admin -> Connectors for a running connector of the plugin (POSTs url; {name} is the connector's)
      - {plugin: scan-stream, label: Apply now, aria: "Apply {name} now", title: "...", url: "/m/sample/api/scan/intraday/streams/{name}/apply"}
    type-ahead:              # a word's own line in the type-ahead: the typed text after the word is {text}; a ``route:`` line opens through the route's word (/go), else its ``hook`` door
      - {pattern: '^\\s*grid(?:\\s+(.*))?$', needs: [GRID], title: "Grid view {text}", subtitle: "GRID <id> [N]", complete: "GRID {text}", route: grid, param: id}
    retired:                 # a retired stored record's link: where /v/<kind>/<id> lives now
      - {kind: portfolio, to: "/v/system-basket/{id}"}
    build-types:             # an object type on the Build home, its rows listed from one of the module's own GET endpoints
      - {id: scan-baskets, group: analysis, label: Scan baskets, icon: basket, task: shape, requires: ["word:SCAN"], new: /scan, new-label: Scan basket,
         blurb: "...", list: {api: /scan/baskets, rows: baskets, name: name, title: title, kind: Scan basket, by: owner, version: version,
         changed: [updated, saved], href: "/scan?scope={ref}"}}

What is not declared here is a typed word's grammar (command words, hints, a Pivot preset's words): the server resolves those (the word
resolver of the module's Java), so no module code runs in the console. Nothing here holds a person.
"""
from __future__ import annotations

import re
from dataclasses import dataclass, field
from urllib.parse import quote

KEYS = ("words", "console-commands", "figure-explainers", "phone-pages", "connector-actions", "type-ahead", "retired", "build-types")
TIERS = ("must", "glance", "more", "desk")
GROUPS = ("data", "screens", "analysis", "work")
_WORD = re.compile(r"^[A-Z][A-Z0-9 ]{0,31}$")
_ID = re.compile(r"^[a-z][a-z0-9-]{0,63}$")
_TEXT = re.compile(r"{(text|id|ref|name)}")


@dataclass(frozen=True)
class Word:
    word: str
    paths: tuple = ()
    mnemonic: bool = False


@dataclass(frozen=True)
class TypeAhead:
    rx: re.Pattern = field(hash=False, compare=False)
    needs: tuple = ()
    title: str = ""
    subtitle: str = ""
    complete: str = ""
    route: str = ""
    param: str = ""
    href: str = ""
    type: str = ""


@dataclass(frozen=True)
class BuildType:
    """A declared Build object type: its fields (as core/build_registry.ObjectType) and where its rows come from (``list:``)."""
    id: str
    group: str
    label: str
    icon: str
    task: str = ""
    requires: tuple = ()
    new: str = ""
    new_label: str = ""
    blurb: str = ""
    list: dict = field(default_factory=dict, hash=False, compare=False)


@dataclass(frozen=True)
class Hooks:
    module: str
    words: tuple = ()
    console_commands: tuple = ()
    figure_explainers: tuple = ()
    phone_pages: dict = field(default_factory=dict, hash=False, compare=False)
    connector_actions: tuple = ()
    type_ahead: tuple = ()
    retired: tuple = ()
    build_types: tuple = ()


def _list(raw, key: str, out: list) -> list:
    if raw is None:
        return []
    if not isinstance(raw, list):
        out.append(f"{key}: must be a list")
        return []
    return raw


def problems(module: str, plugin: dict, route_ids: set | None = None) -> list[str]:
    """Why a module's declared hooks may not be hosted (empty: they may, or there are none)."""
    out: list[str] = []
    ids = route_ids or set()
    for e in _list(plugin.get("words"), "words", out):
        if not isinstance(e, dict) or not _WORD.match(str(e.get("word") or "").upper()):
            out.append(f"words: {e!r} needs a word of capitals, digits and spaces")
        elif not all(str(p).startswith("/") for p in e.get("paths") or []):
            out.append(f"words: {e['word']}: every path starts with /")
    for e in _list(plugin.get("console-commands"), "console-commands", out):
        if not isinstance(e, dict) or not all(e.get(k) for k in ("word", "pack", "label", "what", "example", "kind")):
            out.append(f"console-commands: {e!r} needs word, pack, label, what, example and kind")
    for e in _list(plugin.get("figure-explainers"), "figure-explainers", out):
        if not isinstance(e, dict) or not e.get("kind"):
            out.append(f"figure-explainers: {e!r} needs a kind")
    pp = plugin.get("phone-pages")
    if pp is not None and not isinstance(pp, dict):
        out.append("phone-pages: must be a map of page to parts")
    for page, parts in (pp or {}).items() if isinstance(pp, dict) else []:
        for part, v in (parts or {}).items() if isinstance(parts, dict) else [("?", None)]:
            if not (isinstance(v, (list, tuple)) and len(v) == 2 and v[0] in TIERS):
                out.append(f"phone-pages: {page}.{part} is [tier, name] with the tier one of {', '.join(TIERS)}")
    for e in _list(plugin.get("connector-actions"), "connector-actions", out):
        if not isinstance(e, dict) or not all(e.get(k) for k in ("plugin", "label", "aria", "title", "url")):
            out.append(f"connector-actions: {e!r} needs plugin, label, aria, title and url")
        elif not str(e["url"]).startswith(f"/m/{module}/"):
            out.append(f"connector-actions: {e['plugin']}: the url is under /m/{module}/ (a module's action reaches its own endpoints)")
    for e in _list(plugin.get("type-ahead"), "type-ahead", out):
        try:
            re.compile(str((e or {}).get("pattern") or "(?!)"))
        except (re.error, AttributeError):
            out.append(f"type-ahead: {e!r} has no valid pattern")
            continue
        if not isinstance(e, dict) or not e.get("pattern") or not e.get("title"):
            out.append(f"type-ahead: {e!r} needs a pattern and a title")
        elif e.get("route") and e["route"] not in ids:
            out.append(f"type-ahead: route '{e['route']}' is not a route of the module")
    for e in _list(plugin.get("retired"), "retired", out):
        if not isinstance(e, dict) or not e.get("kind") or not str(e.get("to") or "").startswith("/"):
            out.append(f"retired: {e!r} needs a kind and a to: path starting /")
    for e in _list(plugin.get("build-types"), "build-types", out):
        if not isinstance(e, dict) or not _ID.match(str(e.get("id") or "")) or e.get("group") not in GROUPS or not e.get("label"):
            out.append(f"build-types: {e!r} needs an id, a label and a group of {', '.join(GROUPS)}")
        elif e.get("list") is not None and not (isinstance(e["list"], dict) and str(e["list"].get("api") or "").startswith("/")):
            out.append(f"build-types: {e['id']}: list.api is a path of the module's API starting /")
    return out


def parse(module: str, plugin: dict) -> Hooks:
    """The module's declared hooks; entries that :func:`problems` names are never read (the part is refused first)."""
    def rows(key):
        return [e for e in plugin.get(key) or [] if isinstance(e, dict)]

    words = tuple(Word(str(e["word"]).upper(), tuple(str(p) for p in e.get("paths") or []), bool(e.get("mnemonic"))) for e in rows("words"))
    commands = tuple((str(e["word"]), str(e["pack"]), str(e["label"]), str(e["what"]), str(e["example"]), str(e["kind"]),
                      tuple(str(n) for n in e.get("needs") or [])) for e in rows("console-commands"))
    phone = {str(page): {str(k): (str(v[0]), str(v[1])) for k, v in parts.items()} for page, parts in (plugin.get("phone-pages") or {}).items()}
    actions = tuple((str(e["plugin"]), {k: str(e[k]) for k in ("label", "aria", "title", "url")}) for e in rows("connector-actions"))
    ahead = tuple(TypeAhead(re.compile(str(e["pattern"]), re.I | re.S), tuple(str(n) for n in e.get("needs") or []), str(e["title"]),
                            str(e.get("subtitle") or ""), str(e.get("complete") or ""), str(e.get("route") or ""), str(e.get("param") or ""),
                            str(e.get("href") or ""), str(e.get("type") or "")) for e in rows("type-ahead"))
    retired = tuple((str(e["kind"]), str(e["to"])) for e in rows("retired"))
    types = tuple(BuildType(str(e["id"]), str(e["group"]), str(e["label"]), str(e.get("icon") or "box"), str(e.get("task") or ""),
                            tuple(str(r) for r in e.get("requires") or []), str(e.get("new") or ""), str(e.get("new-label") or ""),
                            str(e.get("blurb") or ""), dict(e.get("list") or {})) for e in rows("build-types"))
    return Hooks(module, words, commands, tuple(dict(e) for e in rows("figure-explainers")), phone, actions, ahead, retired, types)


def fill(template: str, **values) -> str:
    """``{text}``, ``{id}``, ``{ref}`` and ``{name}`` of a template filled; a value is quoted for an address (``to:``, ``href:``) only
    when the template is one (it starts with /)."""
    url = template.startswith("/")
    return _TEXT.sub(lambda m: (quote(str(values.get(m.group(1), "")), safe="/~") if url else str(values.get(m.group(1), ""))), template)


def retired_link(hooks, kind: str, id_: str) -> str | None:
    for h in hooks:
        for k, to in h.retired:
            if k == kind:
                return fill(to, id=id_)
    return None


def suggest(hooks, request, ed, text: str, part_of):
    """The first declared type-ahead whose pattern matches and whose words the edition keeps: its one line, or None. ``part_of(module)``
    gives the module's hosted part (for a ``route:`` address)."""
    for h in hooks:
        for t in h.type_ahead:
            m = t.rx.match(text)
            if not m or not all(ed.word_on(w) for w in t.needs):
                continue
            said = (m.group(1) if m.groups() and m.group(1) else "").strip()
            part = part_of(h.module)
            route = part.route(t.route) if part is not None and t.route else None
            if route is not None:                                  # a route's line opens through the server's table, never a route here
                from core.module_parts import fill_door, go_href   # (module_parts reads this module: imported here, not at the top)
                word = (route.function or "").upper()
                door = part.doors.get(("hook", t.route))
                if word and part.word_open(word):
                    href = go_href(f"{word} {said}".strip())   # its word's door
                elif door is not None and door.get("state") != "missing" and door.get("address"):
                    href = fill_door(str(door["address"]), said)   # a wordless route: its own hook door
                else:
                    continue
            else:
                href = fill(t.href, text=said) or "#"
            return [{"mnemonic": (t.complete.split(" ")[0] if t.complete else "").upper(), "title": fill(t.title, text=said),
                     "subtitle": fill(t.subtitle, text=said), "complete": fill(t.complete, text=said).strip(), "href": href, "type": t.type or h.module}]
    return None


def object_types(hooks, ObjectType, Item) -> list:
    """The declared Build types as ``ObjectType`` (domain: the module), each listing its rows from its module's own GET endpoint as the
    person (the endpoint must be one the module's ``api.proxy`` declares: nothing else is asked)."""
    from core.build_types import _ms, _rows
    from routes.common import ident

    out = []
    for h in hooks:
        for bt in h.build_types:
            out.append(ObjectType(bt.id, bt.group, bt.label, bt.icon, bt.task, h.module, bt.requires, bt.new, bt.new_label,
                                  _source(h.module, bt, Item, _ms, _rows, ident) if bt.list else None, None, bt.blurb))
    return out


def _source(module: str, bt: BuildType, Item, _ms, _rows, ident):
    spec = bt.list

    async def source(request) -> list:
        part = request.app.state.module_parts.part(module)
        if part is None or part.api is None or part.api.match("GET", str(spec["api"]).lstrip("/")) is None:
            return []
        answer = await request.app.state.backend.engine("GET", f"/{part.api.prefix}{spec['api']}", ident(request), timeout=60.0)
        changed_keys = spec.get("changed") if isinstance(spec.get("changed"), list) else [spec.get("changed")] if spec.get("changed") else []
        items = []
        for b in _rows(answer, spec.get("rows")):
            if not isinstance(b, dict):
                continue
            name = str(b.get(spec.get("name") or "name") or "")
            if not name:
                continue
            by = str(b.get(spec["by"]) or "") if spec.get("by") else ""
            version = b.get(spec["version"]) if spec.get("version") else None
            changed = next((b[k] for k in changed_keys if b.get(k)), None)
            items.append(Item(bt.id, str(b.get(spec.get("title") or "title") or name), str(spec.get("kind") or bt.label),
                              f"v{version}" if version else "saved", fill(str(spec.get("href") or ""), ref=f"{by}/{name}" if by else name, name=name),
                              changed=_ms(changed), by=by))
        return items

    return source
