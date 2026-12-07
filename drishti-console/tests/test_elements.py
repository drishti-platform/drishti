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
"""Drishti's own Elements libraries (static/elements/: drishti-insight, drishti-renderer), the quick file checks of the gate:
their bundles current (the vendored Drishti Elements' tools/elements/build.py --root ... --check, run in this process), our file names
prefixed, every module under the line cap. Their unit tests in Node: test_elements_node.py (it starts Node). Drishti Elements itself
(the eight libraries) is an external component, vendored and checked by test_elements_vendored.py."""
import importlib.util
import json
import re
import shutil
import sys

import pytest

from conftest import CONSOLE
from core import elements_pin
from code_cap import CODE_LINE_CAP  # noqa: E402  (tools/code_cap.py: the one line cap of a code file)

pytestmark = pytest.mark.static   # a quick file check: the drill's gate runs it (TEST_HARNESS.md, "Quick file checks")

ROOT = CONSOLE.parent
ELEMENTS = CONSOLE / "web" / "static" / "elements"


def _tool(name, path):
    spec = importlib.util.spec_from_file_location(name, ROOT / path)
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    return mod


def test_the_bundles_are_current(capsys, tmp_path):
    # the libraries import the pinned tree by the address the pages use (static/vendor/drishti-elements/<version>/), which is a mount of the
    # repository's vendor/ folder, not a folder of static/: the check reads a copy of static/elements beside that address
    root = tmp_path / "static"
    (root / "vendor").mkdir(parents=True)
    (root / "vendor" / "drishti-elements").symlink_to(elements_pin.VENDOR, target_is_directory=True)
    shutil.copytree(ELEMENTS, root / "elements")
    shutil.copytree(ELEMENTS.parent / "css", root / "css")
    tool = elements_pin.ROOT / "tools" / "elements"
    if not (tool / "manifest.py").is_file():
        # the 3.7.0 release tree ships build.py without the manifest reader it imports (an Elements release item): read it from the product's clone at the pinned tag
        sys.path.insert(0, str(ROOT / "tools" / "docs"))
        import product_docs
        clone = product_docs.clone_of("drishti-elements")
        tag = product_docs.pins()["elements"]["tag"]
        data = product_docs.show(clone, tag, "tools/elements/manifest.py") if clone else None
        if data is None:
            pytest.skip("the release tree does not ship tools/elements/manifest.py and the Elements clone at its tag is not beside this repository")
        tool = tmp_path / "tools" / "elements"
        tool.mkdir(parents=True)
        shutil.copy(elements_pin.ROOT / "tools" / "elements" / "build.py", tool / "build.py")
        (tool / "manifest.py").write_bytes(data)
        for d in ("config", "css", "data", "elements"):
            (tmp_path / d).symlink_to(elements_pin.ROOT / d, target_is_directory=True)
    build = _tool("drishti_elements_build", (tool / "build.py"))
    rc = build.main(["--root", str(root), "--elements", str(elements_pin.ROOT / "elements"), "--manifest", str(root / "elements" / "drishti_elements.json"), "--header", str(ROOT / "config" / "license-header.txt")])
    assert rc == 0, capsys.readouterr()
    # a bundle's Node-side `needs` path is relative to where the build ran: compared with that one path taken out
    def bare(text):
        return re.sub(r'"(?:\.\./)+[^"]*?vendor/drishti-elements/', '"VENDOR/', text)
    stale = [p.relative_to(root / "elements").as_posix() for p in (root / "elements").rglob("*")
             if p.is_file() and bare(p.read_text(encoding="utf-8")) != bare((ELEMENTS / p.relative_to(root / "elements")).read_text(encoding="utf-8"))]
    assert not stale, f"out of date (python3 tools/elements/build.py ...): {stale}"


def test_every_file_of_ours_is_prefixed_and_every_library_is_in_the_manifest():
    manifest = json.loads((ELEMENTS / "drishti_elements.json").read_text(encoding="utf-8"))
    for p in ELEMENTS.rglob("*"):
        if p.is_file():
            assert p.name.startswith("drishti_"), f"{p.relative_to(ELEMENTS)}: our static files are named drishti_<name>"
    libraries = {p.name for p in ELEMENTS.iterdir() if p.is_dir()}
    assert libraries == set(manifest["libraries"]), "every folder is a library of the manifest, and every library has its folder"
    for name, spec in manifest["libraries"].items():
        assert (ELEMENTS / name / spec["entry"]).is_file()
        for css in spec.get("css", []):
            assert elements_pin.static_path(css).is_file(), f"{name} needs {css}"   # the console's sheet, or Drishti Elements' (vendored)


#: The size of one Elements module: the one code line cap of every source file (tools/code_cap.py; owner's rule): a module over it is
#: split by what it does, never trimmed of its comments.
MODULE_LINES = CODE_LINE_CAP


def test_every_elements_module_stays_under_the_line_cap():
    over = [f"{p.relative_to(ELEMENTS)}: {n} lines" for p in sorted(ELEMENTS.glob("*/src/*.js"))
            if (n := len(p.read_text(encoding="utf-8").splitlines())) > MODULE_LINES]
    assert not over, f"Elements modules over {MODULE_LINES} lines (split them by what they do): {over}"


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
