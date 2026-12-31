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

"""One version of Drishti Elements in Drishti: the pin (the one folder under static/vendor/drishti-elements/, core/elements_pin.py).
Drishti's own libraries (insight, renderer, risk, a domain module's) carry that version in their bundles, the renderer's folder is named
after it, every module's Elements range admits it, and nothing names another Elements version."""
import json
import re
from pathlib import Path

import pytest

import api_client_home
from core import elements_pin

pytestmark = pytest.mark.static   # a quick file check: the drill's gate runs it

ROOT = Path(__file__).resolve().parents[2]
STATIC = ROOT / "drishti-console" / "web" / "static"
MANIFEST = STATIC / "elements" / "drishti_elements.json"
RAW = json.loads(MANIFEST.read_text(encoding="utf-8"))
VERSION = elements_pin.VERSION
LIBS = "core|inputs|grid|chart|data|insight|renderer|risk|designer|graph|tree"
NAMED = re.compile(r"\bdrishti-(?:%s) (\d+\.\d+\.\d+(?:-[0-9A-Za-z.]+)?)" % LIBS)
RENDER_PATH = re.compile(r"render/(\d+\.\d+\.\d+(?:-[0-9A-Za-z.]+)?)/")
PINNED_PATH = re.compile(r"vendor/drishti-elements/(\d+\.\d+\.\d+(?:-[0-9A-Za-z.]+)?)/")
SCANNED = ("drishti-console/web", "drishti-console/tests", "drishti-console/core", "drishti-console/routes", "tools", "docs/guides", "docs/architecture/THIN_CONSOLE_DESIGN.md", "modules", "pom.xml", "compute/drishti-rachana/pom.xml")
SKIPPED = ("drishti-console/tests/test_elements_version.py", "node_modules", "static/vendor/", ".venv",  # IGNORE pattern: a user's own virtual environment in the tree is never scanned
           "docs/architecture/mockups")


def test_drishti_s_libraries_name_no_version_of_their_own():
    assert re.fullmatch(r"\d+\.\d+\.\d+(?:-[0-9A-Za-z.]+)?", VERSION), VERSION          # a release, or a dev pin between releases (3.6.0)
    assert "elements" not in RAW and [n for n, spec in RAW["libraries"].items() if "version" in spec] == []


def test_every_bundle_of_drishti_s_libraries_carries_the_pin():
    for name in RAW["libraries"]:
        short = name[len("drishti-"):]
        head = (STATIC / "elements" / name / f"drishti_{short.replace('-', '_')}.js").read_text(encoding="utf-8")[:1500]
        assert f"/* {name} {VERSION}:" in head, name


def test_the_renderer_folder_is_the_version_and_the_only_one():
    from core import render_dist as rd
    assert rd.VERSION == VERSION and rd.versions() == [VERSION]
    assert (STATIC / "render" / VERSION / "drishti-render.js").is_file()


def _texts():
    for sub in SCANNED:
        base = ROOT / sub
        for f in ([base] if base.is_file() else sorted(base.rglob("*"))):
            rel = f.relative_to(ROOT).as_posix()
            if f.is_file() and f.suffix in (".js", ".mjs", ".py", ".html", ".md", ".json", ".css", ".ts", ".xml", ".yaml") and not any(s in rel for s in SKIPPED):
                try:
                    yield rel, f.read_text(encoding="utf-8")
                except UnicodeDecodeError:
                    continue


def test_nothing_names_another_elements_version():
    bad = []
    for rel, text in _texts():
        for line in text.splitlines():
            bad += [f"{rel}: {m.group()}" for m in NAMED.finditer(line) if m.group(1) != VERSION]
            bad += [f"{rel}: render/{m.group(1)}/" for m in RENDER_PATH.finditer(line) if m.group(1) != VERSION
                    and not rel.startswith("drishti-console/tests/")]
            bad += [f"{rel}: drishti-elements/{m.group(1)}/" for m in PINNED_PATH.finditer(line) if m.group(1) != VERSION]   # a path into the copy names the pin
    assert not bad, "Elements has one version (" + VERSION + "); these name another:\n" + "\n".join(bad[:30])


@pytest.mark.needs_jar
def test_every_module_range_follows_the_one_version():
    """A module is built for the Elements of its major and minor: ``>=<major>.<minor> <<major+1>`` of the one version (the generators write it
    through tools/packgen/elements_range.py; the static module.yaml files and the SDK archetype are held to it here)."""
    major, minor = VERSION.split(".")[:2]
    want = f">={major}.{minor} <{int(major) + 1}"
    import resolved                                         # where every module is, as the Java resolver says (tools/resolved.py)

    files = sorted(m.home / "module.yaml" for m in resolved.repository().modules.values()) \
        + [api_client_home.home() / "java/drishti-module-archetype/src/main/resources/archetype-resources/module.yaml"]
    bad = []
    for f in files:
        m = re.search(r"^elements:\s*['\"]?([^'\"\n#]+?)['\"]?\s*(?:#.*)?$", f.read_text(encoding="utf-8"), re.M)
        if not m or m.group(1) != want:
            bad.append(f"{f.relative_to(ROOT) if f.is_relative_to(ROOT) else f}: {m.group(1) if m else 'no elements range'}")
    assert not bad, f"module.yaml elements range must be {want!r}:\n" + "\n".join(bad)


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
