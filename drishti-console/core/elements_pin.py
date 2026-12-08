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
"""The pinned Drishti Elements: an external component (github.com/drishti-platform/drishti-elements), vendored as its release tree under
``<repository>/vendor/drishti-elements/<version>/`` (outside the console's folder: the Java build, the SDK typings and the console all read
the same pin; docs/architecture/THIN_CONSOLE_DESIGN.md). The pin has one home: the name of the single folder there. The pages keep the
address ``/static/vendor/drishti-elements/<version>/`` (``mount(app, static)`` serves the home at it). Everything the console reads of Elements (the ten libraries, their sheets, the engines, the gallery, the two
tables) is read through this module, never from a path of its own.

``static_path(rel)`` maps a path under the console's static root as the pages name it (``elements/drishti-grid/drishti_grid.css``,
``css/drishti_tokens.css``, ``vendor/echarts/echarts.min.js``) to the file: Elements' own files from the vendored tree, the console's
from its static folder."""
from __future__ import annotations

import re
from pathlib import Path

STATIC = Path(__file__).resolve().parent.parent / "web" / "static"
#: the pin's home, beside the framework's other vendored products (one place for the re-vendor); the console's only read of a path
#: above its own folder for Elements (allow-listed in tools/console_boundary.baseline until the console artefact, CB8, copies it)
VENDOR = Path(__file__).resolve().parents[2] / "vendor" / "drishti-elements"
#: where the pages find it
URL_BASE = "/static/vendor/drishti-elements"

#: the ten libraries Drishti Elements holds (drishti-insight and the domain libraries are Drishti's own)
LIBRARIES = ("drishti-core", "drishti-inputs", "drishti-grid", "drishti-chart", "drishti-data", "drishti-tree", "drishti-graph", "drishti-designer", "drishti-events", "drishti-views")
#: drishti-core's sheets, in css/ of the release tree
CORE_SHEETS = ("drishti_tokens.css", "drishti_resize.css", "drishti_chips.css", "drishti_states.css", "drishti_command-palette.css", "drishti_dock.css")
#: the engines that come inside the release tree's vendor/ folder
ENGINES = ("echarts", "echarts-gl", "codemirror", "apache-arrow")

_OURS = re.compile(r"^(?:elements/(?:%s)/|css/(?:%s)$|vendor/(?:%s)/|gallery/|data/)" % (
    "|".join(map(re.escape, LIBRARIES)), "|".join(map(re.escape, CORE_SHEETS)), "|".join(map(re.escape, ENGINES))))


def _version() -> str:
    folders = sorted(p.name for p in VENDOR.iterdir() if p.is_dir()) if VENDOR.is_dir() else []
    if len(folders) != 1:
        raise RuntimeError(f"exactly one Drishti Elements folder is expected under {VENDOR}, found {folders or 'none'}")
    return folders[0]


#: the pinned version: the folder's name
VERSION = _version()
#: the release tree on disk
ROOT = VENDOR / VERSION
#: its address under the console (the template global ELEMENTS_DIR; a page adds BASE in front)
URL = f"{URL_BASE}/{VERSION}"


def is_elements(rel: str) -> bool:
    """Whether a static path (relative to the static root, no leading slash) names a file of Drishti Elements."""
    rel = rel.lstrip("/")
    lib = re.match(r"elements/(drishti-[a-z0-9-]+)/", rel)       # a library of the pinned tree, whatever its name (53 at 3.8.0: the painter's parts, the lazy ones); Drishti's own are beside, in static/
    return bool(_OURS.match(rel)) or bool(lib and (ROOT / "elements" / lib.group(1)).is_dir())


def static_path(rel: str) -> Path:
    """The file of a static path as the pages name it: Elements' from the vendored tree, the console's from its static folder."""
    rel = rel.lstrip("/")
    return ROOT / rel if is_elements(rel) else STATIC / rel


def static_url(rel: str) -> str:
    """The address of a static path: Elements' inside the vendored tree, the console's under /static/."""
    rel = rel.lstrip("/")
    return f"{URL}/{rel}" if is_elements(rel) else f"/static/{rel}"


def mount(app, static_factory) -> None:
    """Serve the pin's home at ``/static/vendor/drishti-elements`` (before the console's own ``/static`` mount, so the address the pages
    use does not change). ``static_factory(directory)`` builds the console's static handler (compression, cache) for a folder."""
    app.mount(URL_BASE, static_factory(str(VENDOR)), name="static-elements")
