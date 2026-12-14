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

"""Every vendored engine address the console's own scripts and templates ask for names a file that ships: ``vendor/<engine>/<file>`` (ECharts, ECharts GL,
CodeMirror, Apache Arrow, the map shapes) resolves through the pin (core/elements_pin.py) to a file or folder of the vendored Drishti Elements tree, and
``{{ ELEMENTS_DIR }}/...`` in a template names a file of that tree. A path that moved (the 4.0 vendoring) fails here, not as a 404 in a browser."""
import re
from pathlib import Path

from core import elements_pin

CONSOLE = Path(__file__).resolve().parent.parent
STATIC = CONSOLE / "web" / "static"
ENGINE = re.compile(r"""vendor/(?:%s)/[A-Za-z0-9_./-]*""" % "|".join(map(re.escape, elements_pin.ENGINES)))
ELEMENTS_URL = re.compile(r"""\{\{\s*ELEMENTS_DIR\s*\}\}/([A-Za-z0-9_./-]+)""")


def _scripts():
    """The console's own scripts: static/js, its libraries, the renderer's host part (never the vendored tree, which is Elements' own)."""
    for sub in ("js", "elements", "render"):
        for p in sorted((STATIC / sub).rglob("*.js")):
            yield p


def _exists(rel: str) -> bool:
    target = elements_pin.static_path(rel)
    return target.is_dir() if rel.endswith("/") else target.is_file()


def test_every_engine_address_in_the_console_scripts_names_a_shipped_file():
    seen, bad = 0, []
    for p in _scripts():
        for m in ENGINE.finditer(p.read_text(encoding="utf-8")):
            seen += 1
            if not _exists(m.group(0)):
                bad.append(f"{p.relative_to(CONSOLE)}: {m.group(0)}")
    assert seen >= 5, "the scan found almost nothing: the pattern or the folders moved"
    assert not bad, "engine addresses that name no shipped file:\n" + "\n".join(bad)


def test_every_elements_dir_address_in_a_template_names_a_shipped_file():
    seen, bad = 0, []
    for p in sorted((CONSOLE / "web" / "templates").rglob("*.html")):
        for m in ELEMENTS_URL.finditer(p.read_text(encoding="utf-8")):
            seen += 1
            if not (elements_pin.ROOT / m.group(1)).is_file():
                bad.append(f"{p.relative_to(CONSOLE)}: {m.group(1)}")
    assert seen >= 20, "the scan found almost nothing: the template global moved"
    assert not bad, "template addresses that name no file of the vendored Elements tree:\n" + "\n".join(bad)


def test_the_engines_the_console_loads_by_name_are_in_the_tree():
    for rel in ("vendor/echarts/echarts.min.js", "vendor/echarts-gl/echarts-gl.min.js", "vendor/echarts/maps/"):
        assert _exists(rel), rel


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
