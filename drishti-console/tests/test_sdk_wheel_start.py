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

"""The console reaches the pinned Drishti API wheel on its own (core/__init__.py through tools/sdkwheel.py): a bare start with no
PYTHONPATH, no DRISHTI_API_HOME and ``drishti_sdk`` hidden from site-packages still imports it, from ``lib/wheels``; without the hook it
would not. Every console entry point outside ``core`` imports ``core`` before ``drishti_sdk``."""
from __future__ import annotations

import os
import re
import subprocess
import sys
from pathlib import Path

CONSOLE = Path(__file__).resolve().parents[1]
HOME = CONSOLE.parent

# Hides every copy of drishti_sdk in site-packages: only a path outside them (the pinned wheel) may give it.
HIDE = r'''
import sys, site, importlib.machinery as m
SITE = set(site.getsitepackages() + [site.getusersitepackages()])
class Hide:
    @staticmethod
    def find_spec(name, path=None, target=None):
        if name != "drishti_sdk":
            return None
        spec = m.PathFinder.find_spec(name, [p for p in sys.path if p not in SITE])
        if spec is None:
            raise ModuleNotFoundError("drishti_sdk (site-packages hidden)", name=name)
        return spec
sys.meta_path.insert(0, Hide)
sys.path.insert(0, CONSOLE)
'''


def _run(body: str) -> subprocess.CompletedProcess:
    env = {k: v for k, v in os.environ.items() if k not in ("PYTHONPATH", "DRISHTI_API_HOME")}
    code = f"CONSOLE = {str(CONSOLE)!r}\n" + HIDE + body
    return subprocess.run([sys.executable, "-c", code], cwd=str(CONSOLE), env=env, capture_output=True, text=True, timeout=120)


def _pinned_wheel() -> str:
    pin = dict(line.split("=", 1) for line in (HOME / "lib" / "api-wheel.pin").read_text(encoding="utf-8").splitlines()
               if line and not line.startswith("#") and "=" in line)
    return str(HOME / "lib" / "wheels" / f"drishti_client-{pin['version'].strip()}-py3-none-any.whl")


def test_a_bare_start_imports_drishti_sdk_from_the_pinned_wheel():
    r = _run("import core.app\nimport run_drishti_web\nimport drishti_sdk\nprint(drishti_sdk.__file__)\n")
    assert r.returncode == 0, r.stderr[-2000:]
    assert r.stdout.strip().startswith(_pinned_wheel() + os.sep), r.stdout


def test_without_the_hook_drishti_sdk_is_not_there():
    """The control: with site-packages hidden and core not imported, nothing else gives drishti_sdk (the hook above is what does)."""
    r = _run("import drishti_sdk\n")
    assert r.returncode != 0 and "drishti_sdk" in r.stderr


def test_every_entry_point_outside_core_imports_core_before_drishti_sdk():
    late = []
    for f in sorted(CONSOLE.rglob("*.py")):
        rel = f.relative_to(CONSOLE).as_posix()
        if rel.startswith(("core/", "tests/", "web/")) or "/node_modules/" in rel or "__pycache__" in rel:
            continue
        text = f.read_text(encoding="utf-8", errors="ignore")
        sdk = re.search(r"^\s*(from|import)\s+drishti_sdk\b", text, re.M)
        if not sdk:
            continue
        core = re.search(r"^\s*(import core\b|from core\b)", text, re.M)
        if core is None or core.start() > sdk.start():
            late.append(rel)
    assert late == [], f"import core (the pinned wheel, core/__init__.py) before drishti_sdk in: {late}"


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
