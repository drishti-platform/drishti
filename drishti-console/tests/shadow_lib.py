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


"""Building blocks of the shadow Sutras (i9d lane D3): small functions that write the ViewModel of a page the way its Sutra would bind it, level
1.4 constructs included. A shadow reads only the page's captured context (never the Jinja page), so a shadow is the migration's starting file.

Level 1.4 constructs a shadow uses (they paint as gaps until the Elements painter for 1.4 is vendored; the gap files say so):
``alert`` and ``pageState`` (a state in words), ``prose`` (a document of blocks), ``group`` (panels nested), ``row-actions`` (a record's own
actions), cell ``sub`` (a second line), ``link: {route, args}`` (a page of the host, the host builds the address), ``page:`` (what the
page asks of its chrome: title, breadcrumb, current section, chrome mode)."""
from __future__ import annotations

import re
from typing import Any

CONTRACT = "1.5"


def page(title: str, section: str = "", crumbs: list | None = None, mode: str = "full", notices: list | None = None) -> dict:
    """What the page asks of its chrome (Sutra ``page:``, 1.4): the Shell reads it; an embed or a fragment ignores it."""
    return {"title": title, "section": section, "breadcrumb": crumbs or [], "chrome": mode, "notices": notices or []}


def vm(title: str, panels: list, ask: dict | None = None, strip: list | None = None, state: dict | None = None, **extra) -> dict:
    out = {"ref": {"kind": "page", "id": re.sub(r"\W+", "-", title.lower()).strip("-")}, "mnemonic": "", "title": {"pill": title, "id": "", "with": None},
           "strip": strip or [], "panels": panels, "keys": [], "provenance": {"layout": "shadow", "fingerprint": "", "source": "capture", "generation": 0,
                                                                              "live": False, "stale": False, "sutra": "shadow"},
           "timings": {}, "contract": CONTRACT}
    if ask:
        out["page"] = ask
    if state:
        out["pageState"] = state
    out.update(extra)
    return out


def route(path: str, **args) -> dict:
    """A link to a page of the host (1.4 ``link: {route, args}``): the route is the page's address as the console serves it."""
    return {"route": path, "args": {k: v for k, v in args.items() if v not in (None, "")}}


def text(v: Any) -> str:
    if v is None:
        return ""
    if isinstance(v, bool):
        return "yes" if v else "no"
    return str(v)


def cell(label: str, value: Any, link: dict | None = None, tone: str | None = None, sub: str | None = None) -> dict:
    c = {"label": label, "text": text(value)}
    if link:
        c["link"] = link
    if tone:
        c["tone"] = tone
    if sub:
        c["sub"] = sub
    return c


def panel(pid: str, kind: str, data: dict, title: str = "", area: str = "main", **extra) -> dict:
    return {"id": pid, "kind": kind, "title": title, "area": area, "inferred": False, "data": data, "empty": False, **extra}


def kv(pid: str, title: str, fields: list[tuple], **kw) -> dict:
    """fields: (label, text) or (label, text, link) or (label, text, link, tone)."""
    out = []
    for f in fields:
        item = {"label": f[0], "text": text(f[1])}
        if len(f) > 2 and f[2]:
            item["link"] = f[2]
        if len(f) > 3 and f[3]:
            item["tone"] = f[3]
        out.append(item)
    return panel(pid, "kv", {"fields": out}, title, **kw)


def table(pid: str, title: str, columns: list[str], rows: list[list], row_actions: list | None = None, actions: list | None = None, **kw) -> dict:
    """rows: lists of values or of ``cell`` dicts, one per column."""
    body = []
    for r in rows:
        cells = [c if isinstance(c, dict) else cell(columns[i], c) for i, c in enumerate(r)]
        row = {"cells": cells, "highlight": False}
        if row_actions:
            row["actions"] = row_actions
        body.append(row)
    p = panel(pid, "table", {"columns": columns, "numeric": [False] * len(columns), "rows": body}, title, **kw)
    if actions:
        p["actions"] = actions
    return p


def links(pid: str, title: str, items: list[tuple], **kw) -> dict:
    """items: (label, words, link) with link a ``route`` dict."""
    return panel(pid, "links", {"links": [{"label": i[0], "text": i[1], "link": i[2], "badge": "", "status": "resolved"} for i in items]}, title, **kw)


def markdown(pid: str, title: str, words: str, **kw) -> dict:
    return panel(pid, "markdown", {"text": words}, title, **kw)


def alert(pid: str, is_: str, words: str, heading: str = "", code: str = "", hint: str = "", tone: str = "warn", links_: list | None = None, **kw) -> dict:
    """A state in words (1.4 ``alert``): ``is_`` names which (not-found, denied, unavailable, needs-data, needs-args, not-yet, soon, error, info)."""
    d = {"is": is_, "tone": tone, "text": words}
    for k, v in (("heading", heading), ("code", code), ("hint", hint)):
        if v:
            d[k] = v
    if links_:
        d["links"] = [{"label": lb, "link": ln} for lb, ln in links_]
    return panel(pid, "alert", d, "", **kw)


def prose(pid: str, blocks: list, toc: list | None = None, title: str = "", **kw) -> dict:
    d = {"blocks": blocks, "more": 0}
    if toc:
        d["toc"] = toc
    return panel(pid, "prose", d, title, **kw)


def heading(level: int, words: str, anchor: str = "") -> dict:
    b = {"is": "heading", "level": level, "spans": [{"text": words}]}
    if anchor:
        b["anchor"] = anchor
    return b


def para(*spans) -> dict:
    return {"is": "para", "spans": [s if isinstance(s, dict) else {"text": s} for s in spans]}


def group(pid: str, title: str, items: list[tuple[str, list]], layout: str = "stack", **kw) -> dict:
    """items: (item title, panels)."""
    return panel(pid, "group", {"layout": layout, "groups": [{"title": t, "panels": ps} for t, ps in items], "more": 0}, title, **kw)


def action(aid: str, label: str, route_: dict | None = None, confirm: str = "", tone: str = "", requires: str = "") -> dict:
    a = {"id": aid, "label": label, "effects": [{"do": "host", "action": "navigate", "route": route_ or {}}]}
    for k, v in (("confirm", confirm), ("tone", tone), ("requires", requires)):
        if v:
            a[k] = v
    return a


def get(d: Any, path: str, default: Any = "") -> Any:
    """``get(ctx, "a.b.0.c")``: a value of the captured context by dotted path (a missing step: ``default``)."""
    cur = d
    for part in path.split("."):
        if isinstance(cur, dict):
            cur = cur.get(part)
        elif isinstance(cur, list) and part.isdigit() and int(part) < len(cur):
            cur = cur[int(part)]
        else:
            return default
        if cur is None:
            return default
    return cur


def form_panel(pid: str, title: str, fields: list[dict], values: dict | None = None, submit: str = "Save", cancel: str = "", method: str = "post",
               action_route: dict | None = None, **kw) -> dict:
    """A form (1.4 form fields: text, password, enum, number, date, boolean, textarea, checklist, file handle, code, hidden): fields as
    ``field(...)`` writes them. The host posts it (sign-in and tokens stay the host's); ``action_route`` is where."""
    data = {"values": values or {f["id"]: f.get("default") for f in fields}, "submitLabel": submit}
    if cancel:
        data["cancelLabel"] = cancel
    p = panel(pid, "form", data, title, **kw)
    p["form"] = {"title": None, "key": None, "edit": None, "new": None, "newLabel": None, "roles": [], "steps": [], "fields": fields, "rules": [], "hints": [],
                 "method": method}
    if action_route:
        p["form"]["action"] = action_route
    return p


def field(fid: str, label: str, type_: str = "text", required: bool = False, options: list | None = None, default: Any = None, hint: str = "", **kw) -> dict:
    f = {"id": fid, "label": label, "type": type_, "bind": fid, "required": required, "editableBy": [], "onNew": True}
    if options is not None:
        f["options"] = [o if isinstance(o, dict) else {"value": o, "label": text(o)} for o in options]
    if default is not None:
        f["default"] = default
    if hint:
        f["hint"] = hint
    f.update(kw)
    return f


def control(cid: str, label: str, kind: str = "text", value: Any = "", options: list | None = None, placement: str = "top", required: bool = False) -> dict:
    """A control of the page (a search box, a date, a select): the Sutra's ``controls:``."""
    c = {"id": cid, "kind": kind, "label": label, "placement": placement, "value": text(value), "required": required, "reads": []}
    if options is not None:
        c["options"] = [o if isinstance(o, dict) else {"value": o, "label": text(o)} for o in options]
    return c


def host_kind(pid: str, kind: str, options: dict | None = None, title: str = "", alt: str = "", **kw) -> dict:
    """A tool surface a module's host kind draws (capability row 14): the same Elements component with the same inputs; ``alt`` is its text alternative."""
    return panel(pid, kind, {"options": options or {}, "alt": alt}, title, **kw)
