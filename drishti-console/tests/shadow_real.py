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

"""The real shadows (i9d lane S1): for each captured page a ``.sutra.yaml`` under ``shadow/sutras/<family>/`` compiled by Rachana (``shadow_sutra``) over the
page's captured context. ``BINDS`` holds the host's binding of a page (the derived values a ``data:`` entry or the host would give the Sutra: counts
the console computed in its route, joined lists); a bind adds fields to the record, it never writes a ViewModel. ``SHADOWS`` is the map the shadow harness
reads (``page_shadow.MODULES``)."""
from __future__ import annotations

import re

import shadow_sutra as SS


def _count_types(rec: dict) -> dict:
    rows = rec.get("rows") or {}
    for g in rec.get("groups") or []:
        for t in g.get("types") or []:
            n = rows.get(t["id"])
            t["n"] = "–" if n is None else len(n)
    chosen = rec.get("chosen") or {}
    rec["chosen_group"] = next((g["label"] for g in rec.get("groups") or [] if g["id"] == chosen.get("group")), "")
    return rec


#: {template: (family, bind(record) -> record | None)}
PAGES = {
    "build/new.html": ("build-designer", None),
    "build/home.html": ("build-designer", _count_types),
}


def key_of(template: str) -> str:
    return re.sub(r"[^A-Za-z0-9_.-]", "_", template)


def _shadow(family: str, template: str, bind):
    def shadow(cap: dict) -> dict:
        if bind:
            import copy
            cap = {**cap, "context": bind(copy.deepcopy(cap["context"]))}
        return SS.compile_page(family, key_of(template), cap)
    return shadow


SHADOWS: dict = {}
for _template, (_family, _bind) in PAGES.items():
    SHADOWS.setdefault(_family, {})[_template] = _shadow(_family, _template, _bind)
