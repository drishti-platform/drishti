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

"""What the face of the Help centre draws around the pages: the heads of the rail, the home's tasks and module cards, the Tutorials
head's paths and what is new. The pages themselves (their place, previous and next, related, tutorials and what they need) come from the
page model (core/help_meta.py).

Every function takes what one request may see (``secs``, :func:`routes.help_routes.sections_for`; ``see``, its
:func:`routes.help_routes.visible`) and keeps nothing about a person. The pages come from ``config/help.yaml`` (the sections, ``tasks:``,
``paths:``, ``asked:``) and the sitemap (the heads)."""
from __future__ import annotations

import re
from pathlib import Path

#: a section that is the Glossary tool rather than a head
GLOSSARY = "knowledge"
#: the tools every Help page offers below the heads (the rail); one whose page this console does not answer is not offered
TOOLS = (("glossary", "Glossary", "lightbulb", "/what"),
         ("troubleshooting", "Troubleshooting", "wrench", "/help/troubleshooting"),
         ("keys", "Keys and commands", "keyboard", "/help/keys"))


def is_tutorial(guide) -> bool:
    return guide.kind == "tutorial" or "tutorial" in guide.path.name.lower()


def is_module_section(section: dict) -> bool:
    return str(section.get("id") or "").startswith("module-")


def heads(secs: list) -> list:
    """The rail's heads in the sitemap's order: every section this person sees, less the glossary (a tool) and the modules' own sections
    (listed under Analyse). The Tutorials head opens the paths page."""
    out = []
    for s in secs:
        if s["id"] == GLOSSARY or is_module_section(s):
            continue
        href = "/help/tutorials" if s["id"] == "tutorials" else f"/help/section/{s['id']}"
        out.append({"id": s["id"], "name": s["name"], "icon": s["icon"], "blurb": s["blurb"], "href": href})
    return out


def rail(secs: list, current_head: str, current_slug: str = "", answers=lambda href: True) -> dict:
    """The rail of an inner page: the heads, the current one opened into its groups and pages (and, under Analyse, the modules'), and the
    three tools. A group that does not hold the current page is listed by its name only when the head is long."""
    out = []
    for h in heads(secs):
        cur = h["id"] == current_head
        groups = []
        if cur:
            sec = next((s for s in secs if s["id"] == h["id"]), None)
            mine = list(sec["groups"]) if sec else []
            if h["id"] == "analyse":
                mine += [{"title": s["name"], "guides": s["guides"]} for s in secs if is_module_section(s)]
            long = sum(len(g["guides"]) for g in mine) > 12
            for grp in mine:
                here = any(current_slug == g.slug or any(c.slug == current_slug for c in g.children) for g in grp["guides"])
                groups.append({"title": grp["title"], "open": here or not long, "first": grp["guides"][0].slug if grp["guides"] else "",
                               "guides": grp["guides"]})
        out.append({**h, "current": cur, "groups": groups})
    return {"heads": out, "tools": tools(secs, current_head, answers)}


def tools(secs: list, current: str, answers) -> list:
    """Glossary, Troubleshooting, Keys and commands: those this person has and this console answers (``answers(href)``)."""
    return [{"id": i, "name": n, "icon": ic, "href": href, "current": current == i} for i, n, ic, href in TOOLS
            if (i != "glossary" or any(s["id"] == GLOSSARY for s in secs)) and answers(href)]


def head_of(secs: list, section_id: str) -> dict:
    """The head a section belongs to (a module's section: Analyse; the glossary: itself)."""
    hid = "analyse" if str(section_id).startswith("module-") else section_id
    for h in heads(secs):
        if h["id"] == hid:
            return h
    s = next((s for s in secs if s["id"] == section_id), None)
    return {"id": section_id, "name": "Glossary" if section_id == GLOSSARY else (s["name"] if s else section_id),
            "href": f"/help/section/{section_id}"}


def paths(data: dict, lib, see) -> list:
    """The audience paths (help.yaml ``paths:``): each the steps this person may open; a path with none is left out."""
    out = []
    for p in data.get("paths") or []:
        steps = [lib.guides[s] for s in p.get("steps") or [] if s in lib.guides and see(lib.guides[s])]
        if steps:
            out.append({"id": p["id"], "title": p["title"], "blurb": p.get("blurb", ""), "icon": p.get("icon", "signpost"), "steps": steps})
    return out


def tasks(data: dict, lib, see) -> list:
    """The home's "I want to…" rows (help.yaml ``tasks:``): each a page this person may open."""
    out = []
    for t in data.get("tasks") or []:
        slug = str(t.get("to") or "").partition("#")[0]
        if slug in lib.guides and see(lib.guides[slug]):
            out.append({"label": t["label"], "note": t.get("note", ""), "href": "/help/" + lib.address(str(t["to"]))})
    return out


def modules_cards(secs: list, words: list) -> list:
    """The home's "Your modules": each module section this person sees, with its guide, tutorial and the words that open its pages."""
    out = []
    for s in secs:
        if not is_module_section(s):
            continue
        mid = s["id"][len("module-"):]
        tut = next((g for g in s["guides"] if is_tutorial(g)), None)
        guide = next((g for g in s["guides"] if not is_tutorial(g)), None)
        out.append({"id": s["id"], "name": s["name"], "href": f"/help/section/{s['id']}", "guide": guide, "tutorial": tut,
                    "words": [w for w, m in words if m == mid]})
    return out


def whats_new(docs_dir: Path, limit: int = 3) -> list:
    """The headline changes of the newest release for users: the bold lead of each bullet under "What changes for users" of
    RELEASE_NOTES.md."""
    path = Path(docs_dir).parent / "RELEASE_NOTES.md"
    try:
        text = path.read_text(encoding="utf-8")
    except OSError:
        return []
    m = re.search(r"^## What changes for users\s*$(.*?)(?=^## |\Z)", text, re.M | re.S)
    leads = re.findall(r"^- \*\*(.+?)\*\*", m.group(1), re.M) if m else []
    return [x.rstrip(".:").strip() for x in leads[:limit]]


