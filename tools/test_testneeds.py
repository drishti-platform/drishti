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
"""tools/testneeds.py: a run over an incomplete environment is refused by name (exit 4), or with ``DRISHTI_TESTENV=skip-missing`` leaves the
needy tests out; tests that need nothing run anyway; the items and the lines are those of the index kit's ``release/lane_env.py``."""
from __future__ import annotations

import importlib.util
import os
import re
import shutil
import subprocess
import sys
from pathlib import Path

import pytest

TOOLS = Path(__file__).resolve().parent
sys.path.insert(0, str(TOOLS))
import testneeds  # noqa: E402

PROBE = """import pytest

def test_needs_nothing():
    pass

@pytest.mark.needs_api
def test_needs_the_api():
    raise AssertionError("must not run without the api checkout")
"""


def _run(tmp_path, *args: str, **env: str) -> subprocess.CompletedProcess:
    (tmp_path / "conftest.py").write_text("import testneeds\n\ndef pytest_sessionstart(session):\n    testneeds.register(session.config)\n")
    (tmp_path / "test_probe.py").write_text(PROBE)
    base = {k: v for k, v in os.environ.items() if not k.startswith(("DRISHTI_", "PYTEST_"))}
    base.update(PYTHONPATH=str(TOOLS), DRISHTI_API_HOME=str(tmp_path / "no-api"), **env)
    return subprocess.run([sys.executable, "-m", "pytest", "-q", "-p", "no:cacheprovider", *args, str(tmp_path)], cwd=tmp_path, env=base,
                          capture_output=True, text=True, timeout=120)


@pytest.mark.parametrize("workers", [[], ["-n", "2"]], ids=["one-process", "xdist"])
def test_a_selected_test_with_a_missing_input_refuses_the_run(tmp_path, workers):
    pytest.importorskip("xdist")
    r = _run(tmp_path, *workers)
    said = r.stdout + r.stderr
    assert r.returncode == 4, said
    assert said.count("lane-env: MISSING DRISHTI_API_HOME: the drishti-api checkout not found (") == 1
    assert "must not run" not in said


@pytest.mark.parametrize("workers", [[], ["-n", "2"]], ids=["one-process", "xdist"])
def test_the_opt_out_leaves_the_needy_tests_out_and_says_how_many(tmp_path, workers):
    pytest.importorskip("xdist")
    r = _run(tmp_path, *workers, DRISHTI_TESTENV="skip-missing")
    said = r.stdout + r.stderr
    assert r.returncode == 0 and "1 passed" in said, said
    assert "DRISHTI_TESTENV=skip-missing: 1 tests left out" in said and "lane-env: MISSING DRISHTI_API_HOME:" in said


def test_tests_that_need_nothing_run_without_any_input(tmp_path):
    r = _run(tmp_path, "-k", "nothing")
    assert r.returncode == 0 and "1 passed" in r.stdout, r.stdout + r.stderr


def test_a_rachana_checkout_without_its_bundle_is_not_built(tmp_path):
    home = tmp_path / "drishti-rachana"
    (home / "spec" / "1").mkdir(parents=True)
    (home / "spec" / "1" / "rachana.lang.json").write_text("{}")
    env = {"DRISHTI_RACHANA_HOME": str(home)}
    assert testneeds.check({"rachana built"}, tmp_path, env)["rachana built"].endswith("python3 tools/js/build_js.py)")
    (home / testneeds.BUNDLE).parent.mkdir(parents=True)
    (home / testneeds.BUNDLE).write_text("")
    assert testneeds.check({"rachana built"}, tmp_path, env) == {}     # a checkout without page shadows asks for no level


def test_a_bundle_older_than_the_page_shadows_is_not_built(tmp_path):
    if not shutil.which("node"):
        pytest.skip("node is not installed")
    home = tmp_path / "drishti-rachana"
    (home / "spec" / "1").mkdir(parents=True)
    (home / "spec" / "1" / "rachana.lang.json").write_text("{}")
    bundle = home / testneeds.BUNDLE
    bundle.parent.mkdir(parents=True)
    (bundle.parents[1] / "package.json").write_text('{"type": "module"}')
    shadows = tmp_path / "sutras" / "help"
    shadows.mkdir(parents=True)
    (shadows / "old.sutra.yaml").write_text("rachana: 1.6\n")
    (shadows / "new.sutra.yaml").write_text("rachana: 1.10\n")
    env = {"DRISHTI_RACHANA_HOME": str(home)}

    def reads(*levels: str) -> dict:
        bundle.write_text(f"export function levels() {{ return JSON.stringify({{levels: {list(levels)}}}); }}\n")
        return testneeds.check({"rachana built"}, tmp_path, env, shadows=tmp_path / "sutras")

    assert "reads Rachana up to 1.9, the page shadows need 1.10: build Drishti Rachana" in reads("1.6", "1.9")["rachana built"]
    assert reads("1.6", "1.10") == {}


# ---- the index kit's check names the same items in the same words ----------------------------------------------------------------------

def _kit():
    root = os.environ.get("DRILL_PLATFORM_ROOT", "")
    path = Path(root) / "drishti-platform" / "release" / "lane_env.py" if root else None
    if path is None or not path.is_file():
        pytest.skip("the index kit's release/lane_env.py is not found under DRILL_PLATFORM_ROOT/drishti-platform")
    spec = importlib.util.spec_from_file_location("drishti_kit_lane_env", path)
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    return mod, path


KIT_LACKS = {"rachana built"}     # checked here only: the kit's check names no built Rachana bundle


def test_both_checks_name_the_same_items():
    kit, path = _kit()
    theirs = set(re.findall(r'missing\.append\(f?"([A-Za-z_ -]+?):', path.read_text(encoding="utf-8"))) | set(kit.SIBLINGS)
    ours = {name for names, _ in testneeds.NEEDS.values() for name in names}
    assert ours - KIT_LACKS == theirs - KIT_LACKS and theirs <= ours


def test_both_checks_write_the_same_lines(tmp_path):
    kit, _ = _kit()
    repo = tmp_path / "checkout" / "drishti"
    (repo / "modules" / "greet").mkdir(parents=True)
    (repo / "modules" / "greet" / "module.yaml").write_text("id: greet\n")
    env = {"HOME": str(tmp_path / "home")}
    _, lines = kit.resolve(repo, tmp_path / "bench", env)
    names = {"DRISHTI_PYTHON", "DRISHTI_API_HOME", "DRISHTI_RACHANA_HOME", "DRISHTI_TOOLS_HOME", "server jar", "module packages"}
    assert testneeds.check(names, repo, env) == {x.split(":")[0]: x for x in lines if x.split(":")[0] in names}


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
