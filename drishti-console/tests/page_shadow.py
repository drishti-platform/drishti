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


"""Step 2 of the shadow-render harness (i9d lane D1; design section 4): the SHADOW of each family. A shadow is the test-only Sutra form of a
page, made from the page's captured context and drawn through Sutra and the client renderer (never shipped, never routed; the lane D3
shadows become the migration's starting files).

``STATUS`` says where every family stands: ``shadowed`` (a shadow function below and a page set in the browser test), ``pending-D3``
(classified, no shadow yet: the shadow Sutras are lane D3) or ``out-of-scope`` (the mails: Java substitution, no browser draws them).
``test_page_shadow_ratchet.py`` holds the table to the thirteen families.

Lane D3 shadows the other families. A page's shadow is a function of its capture (``{"template", "context", "shell", "html"}``) that returns the
ViewModel its Sutra would bind (``shadow_lib`` writes the parts, level 1.4 constructs included); the functions of a family live in
``shadow_<group>.py`` modules whose ``SHADOWS`` map a family to {template name: function}; the shell family's pages are captures too (the chrome of a page of any family). ``family_pages()`` lists the pages of the committed
captures that each family shadows, for ``test_page_shadow_families_browser.py``.

Committed captures: ONE or TWO representative pages per family, gzipped (``tests/fixtures/pages/*.json.gz``, under 3 MB in all, built from the
full local recording by ``page_capture_pack.py``); the full recording (every page the page walk opens, with the pages of ``test_page_capture_extra_browser.py``)
stays on the machine of whoever refreshes it. A shadow for a page that has no committed capture is not run; the ratchet requires each committed capture to have its shadow.

The entity view is the first family: its page's context already IS a ViewModel (the Sutra, bound), so the shadow of an entity page is the
ViewModel the page was drawn from. When the Rachana JavaScript compiler build (lane R1) exists, a shadow function compiles a ``tests/shadow/
<family>/*.sutra`` over ``data:`` = the captured context instead; the harness around it does not change."""
from __future__ import annotations

import page_capture
import page_families

SHADOWED, PENDING, OUT = "shadowed", "pending-D3", "out-of-scope"
STATUS = {f: PENDING for f in page_families.FAMILIES}
STATUS["entity-view"] = SHADOWED
STATUS["mail"] = OUT

#: the page-shadow modules (lane D3): each has SHADOWS = {family: {template name: function(capture) -> ViewModel}}
MODULES = ("shadow_state", "shadow_lists", "shadow_help", "shadow_personal", "shadow_admin", "shadow_misc", "shadow_shell", "shadow_real")


def entity_view(vm: dict) -> dict:
    """The shadow of an entity page: the ViewModel it was drawn from (a Sutra bound on its data)."""
    return vm


def page_shadows() -> dict[str, dict]:
    """{family: {template name: function(capture) -> ViewModel}} of every page shadow of lane D3."""
    import importlib
    out: dict[str, dict] = {}
    for m in MODULES:
        try:
            mod = importlib.import_module(m)
        except ModuleNotFoundError as e:
            if e.name == m:
                continue
            raise
        for family, pages in mod.SHADOWS.items():
            out.setdefault(family, {}).update(pages)
    return out


def _family_function(family: str):
    def shadow(capture: dict) -> dict:
        return page_shadows()[family][capture["template"]](capture)
    return shadow


SHADOWS = {"entity-view": entity_view}
for _family in page_shadows():
    STATUS[_family] = SHADOWED
    SHADOWS[_family] = _family_function(_family)


def family_pages() -> list[tuple[str, str]]:
    """[(family, template name)] of the committed captures that a page shadow draws (sorted)."""
    have = page_capture.captured()
    return sorted((f, t) for f, ts in page_shadows().items() for t in ts if t in have)


def entity_pages() -> dict[str, dict]:
    """{page name: ViewModel} of the entity family: the committed captures of terminal/view.html (their ``vm`` or ``view`` context key,
    when a capture holds one) beside the parity suite's captured views and edge cases (render_cases.py)."""
    import render_cases as cases

    out = {name: vm for name, vm in cases.fixture_views().items() if name != cases.SHOWCASE[:-5]}
    out.update({f"edge-{name}": vm for name, vm in cases.edge_cases().items()})
    cap = page_capture.captured().get("terminal/view.html")
    if cap:
        vm = cap["context"].get("vm") or cap["context"].get("view")
        if isinstance(vm, dict) and vm.get("panels") is not None:
            out["capture-terminal-view"] = vm
    return out
