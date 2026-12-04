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


"""Shadow Sutras of Help (i9d lane D3; family ``help``): a document (articles are Markdown the server parses into the 1.4 ``prose`` block tree, a
contents list, breadcrumbs, search) and the hub pages that list it. The index and the section page are the representatives; the product name is
substituted from the brand of the shell model (the ``product`` filter of the Jinja pages)."""
from __future__ import annotations

import shadow_lib as L


def _product(cap: dict, words: str) -> str:
    return (words or "").replace("{product}", ((cap.get("shell") or {}).get("brand") or {}).get("product", ""))


def _s(n: int, word: str = "page") -> str:
    return f"{n} {word}{'' if n == 1 else 's'}"


def index(cap: dict) -> dict:
    """The help hub: one search box, the most used pages, a tile per section with its blurb and page count."""
    c = cap["context"]
    sections = c.get("sections") or []
    tiles = [(s["name"], f"{s['name']} {_product(cap, s.get('blurb'))} {_s(len(s.get('guides') or []))} Open", L.route(f"/help/section/{s['id']}")) for s in sections]
    most = [(m["label"], m["label"], L.route(f"/help/{m['slug']}")) for m in c.get("most") or []]
    panels = []
    if most:
        panels.append(L.links("most", "Most used", most))
    panels.append(L.links("sections", "", tiles))
    sub = f"{_s(c.get('count') or 0)}" + (" · the pages of engines not running here are left out" if c.get("engines_hidden") else "") + " · press F1 anywhere for help on the screen you are on"
    panels.insert(0, L.markdown("sub", "", sub))
    brand = ((cap.get("shell") or {}).get("brand") or {}).get("product", "")
    panels.append(L.links("about", "", [("About", f"About {brand}", L.route("/about"))]))
    return L.vm("Help", panels, L.page("Help", section="help"),
                controls=[L.control("q", "Search help", "search", "")])


def section(cap: dict) -> dict:
    """A help section: its page count and its engines line, a search of this section, and one group per heading with a row per guide (its tutorial beside it)."""
    c = cap["context"]
    sec, el = c.get("section") or {}, c.get("engines_line") or {}
    line = _s(c.get("count") or 0) + (" · each guide beside its tutorial" if c.get("paired") else "")
    on, off = el.get("on") or [], el.get("off") or []
    if on or off:
        line += " · " + (f"this server runs {', '.join(on)}" if on else "") + ("; " if on and off else "") + (f"{', '.join(off)} runs on no server" if off else "")
    groups = []
    for g in c.get("groups") or []:
        rows = []
        for r in g.get("rows") or []:
            gd, pr = r["guide"], r.get("pair")
            live = r.get("status") == "on"
            kind = gd.get("kind", "") + (f" · {pr['kind']}" if pr else "")
            items = [(gd["title"], _product(cap, gd["title"]), L.route(f"/help/{gd['slug']}") if live else None)]
            if pr:
                items.append((pr["title"], _product(cap, pr["title"]), L.route(f"/help/{pr['slug']}") if live else None))
            note = "not running on any server" if not live else kind
            rows.append([L.cell("Page", " · ".join(i[1] for i in items), items[0][2], sub=note), L.cell("Summary", _product(cap, gd.get("summary")))])
        groups.append((g["title"], [L.table(f"g-{g['title']}", "", ["Page", "Summary"], rows)]))
    panels = [L.markdown("sub", "", line), L.group("groups", "", groups)]
    return L.vm(sec.get("name", ""), panels, L.page(sec.get("name", ""), section="help", crumbs=[("Help", L.route("/help")), (sec.get("name", ""), None)]),
                controls=[L.control("q", f"Search {sec.get('name', '')}", "search", "")])


SHADOWS = {"help": {"help/index.html": index, "help/section.html": section}}
