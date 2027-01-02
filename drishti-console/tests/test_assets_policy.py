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

"""Front-end policy: everything vendored (no CDN, no external URL), no inline script, file sizes."""
import re
from pathlib import Path

import pytest
from core import elements_pin
from code_cap import CODE_LINE_CAP  # noqa: E402  (tools/code_cap.py: the one line cap of a code file)

pytestmark = pytest.mark.static   # a quick file check: the drill's gate runs it (TEST_HARNESS.md, "Quick file checks")

WEB = Path(__file__).resolve().parent.parent / "web"
CONSOLE = WEB.parent
EXTERNAL = re.compile(r"""(src|href)\s*=\s*["']\s*(https?:)?//|@import\s+url\(\s*["']?(https?:)?//|url\(\s*["']?https?://""", re.I)
INLINE_SCRIPT = re.compile(r"<script(?![^>]*\bsrc=)[^>]*>", re.I)
INLINE_HANDLER = re.compile(r"\son[a-z]+\s*=", re.I)
INLINE_STYLE = re.compile(r"\sstyle\s*=", re.I)


def _files(*suffixes):
    return [p for p in WEB.rglob("*") if p.suffix in suffixes and "vendor" not in p.parts]


def test_no_external_references():
    offenders = [str(p) for p in _files(".html", ".css", ".js") if EXTERNAL.search(p.read_text(encoding="utf-8"))]
    assert offenders == [], "every asset must be vendored under web/static/vendor"


def test_vendor_has_no_external_references():
    offenders = [str(p) for p in (WEB / "static" / "vendor").rglob("*.css") if EXTERNAL.search(p.read_text(encoding="utf-8", errors="ignore"))]
    assert offenders == []


def test_no_inline_script_or_handlers():
    for p in _files(".html"):
        text = p.read_text(encoding="utf-8")
        if p.name != "drishti_playground-frame.html":   # the Playground's sandbox: an opaque origin with its own policy (core/app.py) runs nothing but inline
            assert not INLINE_SCRIPT.search(text), p
        assert not INLINE_HANDLER.search(text), p
        assert not INLINE_STYLE.search(text), p  # style-src 'self' blocks style attributes


def test_python_files_under_limit():
    over = [str(p) for p in CONSOLE.rglob("*.py") if ".venv" not in p.parts and len(p.read_text().splitlines()) > CODE_LINE_CAP]  # IGNORE pattern: a user's own virtual environment in the tree is never scanned
    assert over == []


def test_vendored_echarts_gl_needs_no_eval():
    """ECharts GL is patched so the strict CSP (no unsafe-eval) holds: see vendor/echarts-gl/PATCHED.md."""
    gl = elements_pin.static_path("vendor/echarts-gl/echarts-gl.min.js").read_text(encoding="utf-8")   # inside the vendored Drishti Elements
    assert 'new Function("width","height","dpr"' not in gl
    assert "(width|height|dpr)" in gl


# ---- Calc's Python runtime (Pyodide): served from this origin only, never a CDN -------------------------------------------
REPO = CONSOLE.parent
CDN = re.compile(r"https?://|cdn\.jsdelivr|unpkg\.com|cdnjs\.|//cdn\.", re.I)


def test_calc_code_names_no_other_origin():
    """The page, the worker and the drishti module contain no URL at all: every load and every read is same-origin."""
    for f in [WEB / "static/js/drishti_calc.js", WEB / "static/js/drishti_calc-worker.js", WEB / "static/calc/drishti.py",
              WEB / "static/calc/drishti_quant.py", WEB / "templates/terminal/_calc.html"]:
        text = "\n".join(line for line in f.read_text(encoding="utf-8").splitlines() if "Copyright" not in line)
        assert not CDN.search(text), f


def test_the_worker_points_pyodide_at_this_origin_for_everything():
    """Pyodide defaults its package URL to a CDN when it is not told otherwise; Calc's worker starts it through Elements' start module,
    which tells it every location."""
    worker = (WEB / "static/js/drishti_calc-worker.js").read_text(encoding="utf-8")
    assert "await startPyodide(new URL(path, self.location.origin).href" in worker     # absolute, but on this origin
    assert "start.origin !== self.location.origin" in worker                          # the start module itself comes from here
    assert "loadPyodide" not in worker and "indexURL" not in worker                   # no second start-up
    start = elements_pin.static_path("elements/drishti-python/drishti_python-start.js").read_text(encoding="utf-8")
    for option in ("indexURL: at", "packageBaseUrl: at", "lockFileURL: at + 'pyodide-lock.json'",
                   "stdLibURL: at + 'python_stdlib.zip'", "cdnUrl: at"):
        assert option in start, option
    assert not CDN.search("\n".join(line for line in start.splitlines() if "Copyright" not in line))
    template = (WEB / "templates/terminal/_calc.html").read_text(encoding="utf-8")
    assert 'data-runtime="{{ (calc.runtime.base if calc.runtime.installed else \'\') | u }}"' in template   # under the console's base path (| u)
    assert 'data-start="{{ BASE }}{{ ELEMENTS_DIR }}/elements/drishti-python/drishti_python-start.js' in template
    assert "start: drawer.getAttribute('data-start')" in (WEB / "static/js/drishti_calc.js").read_text(encoding="utf-8")
    from core.calc import Runtime
    assert Runtime(REPO / "nowhere").base == ""


def test_the_runtime_is_fetched_pinned_and_verified_and_never_committed():
    """The pin, the download and the checks are the vendored Elements' one installer; tools/calcruntime.py runs it with Calc's profile."""
    script = (REPO / "tools/calcruntime.py").read_text(encoding="utf-8")
    assert "*/tools/elements/python_runtime.py" in script and '"calc"' in script
    assert not re.search(r'^(VERSION|SHA256) = "', script, re.M)                      # one pin, one home
    installer = (elements_pin.ROOT / "tools/elements/python_runtime.py").read_text(encoding="utf-8")
    assert re.search(r'^VERSION = "\d+\.\d+\.\d+"$', installer, re.M)
    assert re.search(r'^SHA256 = "[0-9a-f]{64}"$', installer, re.M)
    assert 'URL = f"https://github.com/pyodide/pyodide/releases/download/{VERSION}/pyodide-{VERSION}.tar.bz2"' in installer
    assert "refusing it" in installer                                                 # a tarball with another hash is not unpacked
    assert "drishti-console/web/static/vendor/pyodide/" in (REPO / ".gitignore").read_text(encoding="utf-8").splitlines()
    for name in ("console.Dockerfile", "ecs/console.Dockerfile"):
        docker = (REPO / "deploy/docker" / name).read_text(encoding="utf-8")
        assert "RUN python tools/calcruntime.py" in docker, name     # the image carries it: no internet at run time
        before = docker.split("RUN python tools/calcruntime.py")[0]
        copied = {w for line in re.findall(r"(?m)^COPY (.+)$", before) for w in line.split()}
        assert {"tools/calcruntime.py", "tools/javacmd.py", "vendor/drishti-elements/"} <= copied, f"{name}: the stage lacks a file the script needs"


def test_an_installed_runtime_is_whole_and_names_only_local_files():
    """When drishti.py calc install has run: every package in the lock file is a file here, and none is a URL."""
    import json
    folder = WEB / "static/vendor/pyodide"
    if not (folder / "drishti-pyodide.txt").exists():
        return                                                       # not installed (CI): nothing to check
    lock = json.loads((folder / "pyodide-lock.json").read_text(encoding="utf-8"))
    for name, p in lock["packages"].items():
        assert "://" not in p["file_name"] and "/" not in p["file_name"], name
        assert (folder / p["file_name"]).exists(), name
    assert {"numpy", "pandas", "scipy", "statsmodels", "matplotlib"} <= set(lock["packages"])
    for core in ("pyodide.mjs", "pyodide.asm.mjs", "pyodide.asm.wasm", "python_stdlib.zip"):
        assert (folder / core).exists(), core


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
