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
"""The fine Drishti Elements libraries a test page loads, in the order their bundles must run (a library after what it requires).

A page that names script tags itself (a browser test on file:// or a test server, a Node test that evals bundles) takes the names from here:
``CORE`` (kernel, values, visual, keys, resize, app), ``INPUTS``, ``CHART``, ``GRID`` (needs CHART's visual cells), ``TREE``, ``GRAPH``, ``VIEWS``.
``bundles(*groups)`` is the paths below the pinned tree (``elements/<library>/<library_>.js``), ``sheets(*libraries)`` the style sheets a group brings."""
from __future__ import annotations

from core import elements_pin

CORE = ("drishti-kernel", "drishti-values", "drishti-visual", "drishti-keys", "drishti-resize", "drishti-app")
INPUTS = ("drishti-inputs-core", "drishti-inputs-dates", "drishti-inputs-code", "drishti-inputs-forms", "drishti-inputs-more", "drishti-inputs-filters")
CHART = ("drishti-chart-core", "drishti-chart-kinds", "drishti-chart-panels", "drishti-chart-vega", "drishti-maps", "drishti-chart-maps")
GRID = ("drishti-tables", "drishti-grid-model", "drishti-grid-window", "drishti-grid-view", "drishti-grid-live")
TREE = ("drishti-tree-core", "drishti-tree-grid", "drishti-tree-spans", "drishti-tree-decomposition")
GRAPH = ("drishti-graph-core", "drishti-graph-table")
VIEWS = ("drishti-views-spec", "drishti-views-core", "drishti-views-kinds")


def bundle(library: str) -> str:
    """The bundle of a library below the pinned tree, as the pages name it."""
    return f"elements/{library}/{library.replace('-', '_')}.js"


def bundles(*groups) -> list[str]:
    """The bundles of the groups (or single libraries), each once, in the given order."""
    out: list[str] = []
    for g in groups:
        for lib in ((g,) if isinstance(g, str) else g):
            if bundle(lib) not in out:
                out.append(bundle(lib))
    return out


def sheets(*groups) -> list[str]:
    """Every style sheet the libraries hold, below the pinned tree (a library's own css files, in their folder)."""
    out: list[str] = []
    for g in groups:
        for lib in ((g,) if isinstance(g, str) else g):
            folder = elements_pin.ROOT / "elements" / lib
            out += [f"elements/{lib}/{p.name}" for p in sorted(folder.glob("*.css"))]
    return out
