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

"""The console's start reaches the pinned Drishti API wheel on its own (run_drishti_web.py loads tools/sdkwheel.py before any core
import): a bare start with no PYTHONPATH, no DRISHTI_API_HOME and ``drishti_sdk`` hidden from site-packages still imports it, from
``lib/wheels``; without the hook it would not. The hook lives only in the start script: no file of core/, routes/ or plugins/ names sdkwheel,
wheelpin or the pin (the console boundary, tools/console_boundary.py, keeps its baseline)."""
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
    r = _run("import run_drishti_web\nimport drishti_sdk\nprint(drishti_sdk.__file__)\n")
    assert r.returncode == 0, r.stderr[-2000:]
    assert r.stdout.strip().startswith(_pinned_wheel() + os.sep), r.stdout


def test_without_the_hook_drishti_sdk_is_not_there():
    """The control: with site-packages hidden and core not imported, nothing else gives drishti_sdk (the hook above is what does)."""
    r = _run("import drishti_sdk\n")
    assert r.returncode != 0 and "drishti_sdk" in r.stderr


def test_the_hook_is_the_start_scripts_alone_and_runs_before_core():
    named = []
    for folder in ("core", "routes", "plugins"):
        for f in sorted((CONSOLE / folder).rglob("*.py")):
            text = f.read_text(encoding="utf-8", errors="ignore")
            if re.search(r"\b(sdkwheel|wheelpin)\b|api-wheel\.pin", text):        # the hook's names (tools/ itself: the baselined R1 rows)
                named.append(f.relative_to(CONSOLE).as_posix())
    assert named == [], f"the pinned-wheel hook is run_drishti_web.py's alone; these name sdkwheel, wheelpin or the pin: {named}"
    start = (CONSOLE / "run_drishti_web.py").read_text(encoding="utf-8")
    hook = re.search(r'^_tool_file\("sdkwheel\.py", "sdkwheel"\)', start, re.M)
    first_core = re.search(r"^\s*(from core\b|import core\b)", start, re.M)
    assert hook is not None, "run_drishti_web.py calls _tool_file(\"sdkwheel.py\", \"sdkwheel\") at module level"
    assert first_core is None or hook.start() < first_core.start(), "the hook runs before the start script's first core import"


def test_the_command_the_start_prints_puts_our_own_wheels_in_first(monkeypatch, tmp_path):
    """``pip_line`` with no wheel pack in the home folder (the form that uses a package index): its first install is offline, without dependencies, and names
    both of our wheels as files that exist seen from the console's folder; only then does requirements.txt ask an index."""
    import run_drishti_web
    monkeypatch.setenv("HOME", str(tmp_path))
    monkeypatch.setenv("USERPROFILE", str(tmp_path))
    steps = run_drishti_web.pip_line().split("   then   ")
    ours = [w for w in steps[1].split() if w.endswith(".whl")]
    assert "--no-index --no-deps" in steps[1] and "-r requirements.txt" not in steps[1] and "-r requirements.txt" in steps[2], steps
    assert {re.sub(r".*[/\\]", "", w).split("-")[0] for w in ours} == {"drishti_lake", "drishti_client"} and all((CONSOLE / w.replace("\\", "/")).is_file() for w in ours), ours


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
