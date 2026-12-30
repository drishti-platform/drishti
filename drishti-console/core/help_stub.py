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

"""The page model of the Help centre while ``core/help_meta.py`` (the intake lane) is not in the tree: the same functions and keys
(``page_model``, ``tutorials_for``, ``release_label``), worked out from the catalogue alone. The routes use it only when ``core.help_meta``
cannot be imported; this module is removed when that one lands."""
from __future__ import annotations

import re

import yaml

from core import help_face

SCREENS = {"terminal": "/t", "view": "/t", "pivot": "/pivot", "workspace": "/w", "monitor": "/m", "form": "/forms", "func": "/func",
           "datamap": "/datamap", "data": "/data", "reports": "/reports", "approvals": "/approvals", "quality": "/quality",
           "issues": "/issues", "search": "/s", "build": "/build", "bi": "/bi", "studio": "/build", "alerts": "/alerts"}
_FRONT = re.compile(r"\A(?:\s*<!--.*?-->)*\s*---\n(.*?)\n---\n", re.S)
_TIME = re.compile(r"^##\s+Time to complete\s*\n+(?:[^\n\d]*?)(\d+)\s*(minutes|min\b|hours?)", re.M | re.I)
_META: dict = {}


def meta(guide) -> dict:
    """A page's front matter (``head``, ``minutes``, ``level``, ``needs``, ``screen``, ``open``) and, for a tutorial without ``minutes``,
    the figure of its "Time to complete" section; read once per version of the file."""
    try:
        st = guide.path.stat()
    except OSError:
        return {}
    stamp = (st.st_mtime_ns, st.st_size)
    hit = _META.get(guide.path)
    if hit and hit[0] == stamp:
        return hit[1]
    text = guide.path.read_text(encoding="utf-8")
    out: dict = {}
    front = _FRONT.match(text)
    if front:
        try:
            data = yaml.safe_load(front.group(1))
            out = dict(data) if isinstance(data, dict) else {}
        except yaml.YAMLError:
            out = {}
    if "minutes" not in out and help_face.is_tutorial(guide):
        m = _TIME.search(text)
        if m:
            out["minutes"] = int(m.group(1)) * (60 if m.group(2).lower().startswith("hour") else 1)
    _META[guide.path] = (stamp, out)
    return out


def order(secs: list, section_id: str, see) -> list:
    """The pages of a section in reading order, each with its subpages after it, as this person sees them."""
    sec = next((s for s in secs if s["id"] == section_id), None)
    out = []
    for g in sec["guides"] if sec else []:
        out.append(g)
        out.extend(c for c in g.children if see(c))
    return out


def around(secs: list, guide, see) -> tuple:
    """(previous, next) of a page in its section; None at either end."""
    seq = order(secs, guide.category, see)
    at = next((i for i, g in enumerate(seq) if g.slug == guide.slug), None)
    if at is None:
        return None, None
    return (seq[at - 1] if at else None), (seq[at + 1] if at + 1 < len(seq) else None)


def group_of(secs: list, guide) -> str:
    sec = next((s for s in secs if s["id"] == guide.category), None)
    want = guide.parent or guide.slug
    return next((g["title"] for g in (sec["groups"] if sec else []) if any(x.slug == want for x in g["guides"])), "")


def related(lib, secs: list, guide, see) -> list:
    """The tutorial (or guide) beside this page, then its neighbours in the group: at most four, none twice."""
    out: list = []
    seen = {guide.slug, guide.parent}

    def add(g):
        if g is not None and g.slug not in seen and see(g):
            seen.add(g.slug)
            out.append(g)

    add(lib.guides.get(guide.pair) if guide.pair else None)
    for g in lib.guides.values():
        if g.pair == guide.slug:
            add(g)
    sec = next((s for s in secs if s["id"] == guide.category), None)
    for grp in sec["groups"] if sec else []:
        if any(x.slug in (guide.slug, guide.parent) for x in grp["guides"]):
            for g in grp["guides"]:
                if len(out) < 4:
                    add(g)
    return out[:4]


def screen_of(lib, guide) -> str:
    """The address of the screen a page is about: its front matter ``screen:``, else the first screen whose F1 page is this one."""
    want = str(meta(guide).get("screen") or "")
    if not want:
        for screen, target in lib.contextual.items():
            if target.partition("#")[0] in (guide.slug, guide.parent) and screen in SCREENS and screen not in ("help", "view"):
                return SCREENS[screen]
    return want


def release_label(request) -> str:
    about = request.app.state.server_facts.about()
    version = about.get("version") if isinstance(about, dict) else getattr(about, "version", "")
    return f"Release {version}" if version else "This release"


def page_model(request, lib, slug: str) -> dict | None:
    from routes.help_routes import head_open, sections_for, visible

    g = lib.guides.get(slug)
    if g is None or not visible(request, g):
        return None
    secs = sections_for(request, lib)
    see = lambda x: visible(request, x)
    head = help_face.head_of(secs, g.category)
    group = group_of(secs, g)
    prev, nxt = around(secs, g, see)
    brief = lambda x: {"slug": x.slug, "title": x.title, "kind": x.kind} if x else None
    crumbs = [{"name": "Help", "href": "/help"}, {"name": head["name"], "href": head["href"]}]
    if group:
        crumbs.append({"name": group, "href": head["href"]})
    if g.parent and g.parent in lib.guides:
        crumbs.append({"name": lib.guides[g.parent].title, "href": f"/help/{g.parent}"})
    tutorial = None
    if help_face.is_tutorial(g):
        m = meta(g)
        tutorial = {"track": "", "minutes": m.get("minutes"), "level": m.get("level"), "needs": m.get("needs") or {}, "ready": True, "missing": []}
    return {"slug": g.slug, "title": g.title, "summary": g.summary, "kind": g.kind, "icon": g.icon, "head": head["id"], "head_name": head["name"],
            "group": group, "release": release_label(request), "breadcrumb": crumbs, "screen": screen_of(lib, g),
            "prev": brief(prev), "next": brief(nxt), "related": [brief(x) for x in related(lib, secs, g, see)], "pdf": "", "tutorial": tutorial}


TRACKS = (("start", "Start"), ("risk-engines", "Risk engines"), ("bi", "BI and analysis"), ("data", "Data in and out"),
          ("build-modules", "Build modules"), ("build-apps", "Build apps"), ("operate", "Operate"))


#: where a tutorial beside its guide (in another head) is listed on the Tutorials head
BESIDE = {"use": "data", "administer": "operate", "build-apps": "build-apps", "build-modules": "build-modules", "analyse": "bi"}


def tutorials_for(request, lib) -> list:
    """The tracks of the Tutorials head: the groups of its section, the tutorials beside a guide of another head, then each module's own."""
    from routes.help_routes import head_open, sections_for, visible

    secs = sections_for(request, lib)

    def card(g):
        m = meta(g)
        return {"slug": g.slug, "title": g.title, "summary": g.summary, "minutes": m.get("minutes"), "level": m.get("level"), "ready": True,
                "missing": [], "source": None}

    names = dict(TRACKS)
    tracks: dict = {}

    def add(track, name, g):
        if g.path.name != "README.md" and help_face.is_tutorial(g) and head_open(request, lib, g):
            tracks.setdefault(track, {"track": track, "name": names.get(track, name), "cards": []})["cards"].append(card(g))

    for s in secs:
        if s["id"] == "tutorials":
            for x in s["groups"]:
                track = next((t for t, n in TRACKS if n == x["title"]), x["title"])
                for g in x["guides"]:
                    add(track, x["title"], g)
    for s in secs:
        if s["id"] in BESIDE:
            for g in s["guides"]:
                add(BESIDE[s["id"]], "", g)
    for s in secs:
        if help_face.is_module_section(s):
            for g in s["guides"]:
                add(s["id"], s["name"], g)
    return sorted(tracks.values(), key=lambda t: next((i for i, (k, _n) in enumerate(TRACKS) if k == t["track"]), len(TRACKS)))
