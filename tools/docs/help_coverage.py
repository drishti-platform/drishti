#!/usr/bin/env python3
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

"""F1 / "?" coverage: every screen of the console has a page of Help, and that page and its heading exist.

A screen is what a page names in ``data-screen``: a route's ``render(..., screen="x")``, a template's ``{% block screen %}x{% endblock %}``,
or, for every other page, the sitemap item whose address it is under (routes/common.py render: core/help_meta.py screen_of). Its page of
Help is config/help.yaml ``contextual: {screen: slug#anchor}``. drishti-console/tests/test_help_coverage.py fails on a screen without one,
or with one whose page or heading is not there.

    python3 tools/docs/help_coverage.py             the numbers and every gap
    python3 tools/docs/help_coverage.py --propose   a proposed target for each gap, from Help's search (to check by eye, then add)
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

import yaml

ROOT = Path(__file__).resolve().parents[2]
CONSOLE = ROOT / "drishti-console"
_ROUTE = re.compile(r"""\bscreen\s*=\s*["']([a-z0-9_-]+)["']""")
_BLOCK = re.compile(r"\{%\s*block screen\s*%\}\s*([a-z0-9_-]+)\s*\{%\s*endblock")
#: screens that are not pages a person works in (a refusal, a confirmation): their F1 is Help's own default
NOT_SCREENS = {"confirm", "share-denied", "landing"}


def screens() -> dict[str, str]:
    """Every screen id -> where it comes from (route file, template, or sitemap)."""
    out: dict[str, str] = {}
    for f in sorted((CONSOLE / "routes").glob("*.py")) + sorted((CONSOLE / "core").glob("*.py")):
        for s in _ROUTE.findall(f.read_text(encoding="utf-8")):
            out.setdefault(s, f.relative_to(ROOT).as_posix())
    for f in sorted((CONSOLE / "web" / "templates").rglob("*.html")):
        for s in _BLOCK.findall(f.read_text(encoding="utf-8")):
            out.setdefault(s, f.relative_to(ROOT).as_posix())
    sys.path.insert(0, str(CONSOLE))
    from core.help_meta import sitemap_screens
    for sid, href in sitemap_screens(CONSOLE):
        out.setdefault(sid, f"sitemap {href}")
    return {k: v for k, v in sorted(out.items()) if k not in NOT_SCREENS}


def contextual() -> dict[str, str]:
    data = yaml.safe_load((CONSOLE / "config" / "help.yaml").read_text(encoding="utf-8"))
    return {str(k): str(v) for k, v in (data.get("contextual") or {}).items()}


def library():
    sys.path.insert(0, str(CONSOLE))
    from core.guides import Library
    return Library(CONSOLE, CONSOLE / "config" / "help.yaml", ROOT / "docs", [])


def resolves(lib, target: str) -> str:
    """"" when ``slug#anchor`` is a Help page holding that heading (or an anchor written in it), else what is wrong."""
    slug, _, anchor = target.partition("#")
    g = lib.guides.get(slug)
    if g is None:
        return f"no Help page {slug}"
    if not anchor:
        return ""
    page = lib.address(target)
    heads, lines, ids = lib._anchors(g.path)
    if anchor in ids or any(f'id="{anchor}"' in ln or f'name="{anchor}"' in ln for ln in lines):
        return ""
    return f"{slug} has no heading #{anchor} (would open {page})"


def report(propose: bool = False) -> tuple[int, int, list[str]]:
    lib = library()
    ctx = contextual()
    gaps = []
    covered = 0
    all_ = screens()
    for s, where in all_.items():
        t = ctx.get(s)
        if not t:
            gaps.append(f"{s}: no contextual entry ({where})")
            continue
        why = resolves(lib, t)
        if why:
            gaps.append(f"{s}: {why}")
            continue
        covered += 1
    if propose:
        from core.help_index import HelpIndex
        idx = HelpIndex(lib)
        from core.help_meta import sitemap_labels
        labels = sitemap_labels(CONSOLE)
        for s in all_:
            if s in ctx:
                continue
            q = labels.get(s) or s.replace("-", " ")
            hits = [h for h in idx.find(q) if lib.guides[h["slug"]].listed][:1]
            print(f"  {s}: {hits[0]['slug'] + ('#' + hits[0]['anchor'] if hits[0]['anchor'] else '') if hits else '?'}   # {q}")
    return covered, len(all_), gaps


def main(argv: list[str] | None = None) -> int:
    argv = sys.argv[1:] if argv is None else argv
    covered, total, gaps = report("--propose" in argv)
    for g in gaps:
        print(f"  {g}")
    print(f"  F1 coverage: {covered} of {total} screens have a page of Help that exists")
    return 1 if gaps else 0


if __name__ == "__main__":
    sys.exit(main())
