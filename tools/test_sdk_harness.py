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

"""The SDK start harness (tools/sdk_harness.py): its pure parts, and the kernel-only start (G16): the kernel boots with no module at all.

The start itself is heavy (a JVM): it runs only with a built server jar in lib/ and is one at a time on the tools lane."""
from __future__ import annotations

import sys
from pathlib import Path

import pytest

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "tools"))
import sdk_harness as H  # noqa: E402

pytestmark = [pytest.mark.kernel]


def test_the_environment_drops_every_inherited_drishti_and_lake_setting():
    env = H.environment({"PATH": "/bin", "DRISHTI_DATA_DIR": "/owner", "LAKE_X": "1", "HOME": "/h"}, 4242, "kernel")
    assert env["PATH"] == "/bin" and env["HOME"] == "/h" and "LAKE_X" not in env and "DRISHTI_DATA_DIR" not in env
    assert env["DRISHTI_PORT"] == "4242" and env["DRISHTI_DISTRIBUTION"] == "kernel" and env["DRISHTI_DEMO_ENABLED"] == "false"


def test_the_command_reads_the_install_and_writes_only_under_the_scratch_folder(tmp_path):
    home, work = tmp_path / "home", tmp_path / "work"
    (home / "lib").mkdir(parents=True)
    (home / "lib" / "drishti-server-1.0-exec.jar").write_text("x")
    cmd = H.command(home, work, "java")
    assert f"-Ddrishti.data.dir={work / 'data'}" in cmd and f"-Ddrishti.modules.home={work / 'modules'}" in cmd and cmd[-1].endswith("-exec.jar")
    assert f"-Ddrishti.home={home}" in cmd


def test_no_server_jar_is_refused_by_name(tmp_path):
    with pytest.raises(SystemExit, match="no server jar"):
        H.server_jar(tmp_path)


def test_the_checks_name_each_failure():
    about, man = {"product": "X"}, {"modules": [{"id": "sample"}, {"id": "banking"}]}
    assert H.check(about, man, ["sample", "banking"], True, []) == []
    assert H.check(about, man, ["sample"], True, []) == ["module 'banking' is loaded but not expected"]
    assert "module 'trading' is not loaded" in H.check(about, man, ["trading"], False, [])[0]
    assert H.check(about, {"modules": []}, [], True, ["var"], text="no words here") == []
    assert H.check(about, {"modules": []}, [], True, ["VaR"], text="the VAR desk") == ["the public answers name 'VaR'"]
    assert H.check({}, {"modules": []}, [], True, []) == ["the about answer is empty"]


def test_the_kernel_distribution_lists_no_module_and_no_pack():
    import yaml
    d = yaml.safe_load((ROOT / "config" / "distributions" / "drishti.kernel.yaml").read_text(encoding="utf-8"))
    assert d["distribution"] == "drishti.kernel" and d["modules"] == [] and d["kernel-packs"] == []


@pytest.mark.skipif(not list((ROOT / "lib").glob("drishti-server-*-exec.jar")), reason="needs the server jar in lib/ (python tools/drishti.py build jar)")
def test_the_kernel_starts_with_no_module_at_all():
    """G16: the install of this checkout, the kernel distribution, no .dmod dropped in: it is ready, lists no module and names no domain word."""
    code = H.main(["start-check", "--home", str(ROOT), "--distribution", "kernel", "--only-modules", "--forbid-word", "simm",
                   "--forbid-word", "counterparty"])
    assert code == 0


def test_a_refused_module_is_a_failure_by_its_log_line():
    log = "x INFO loaded\nWARN ... ModuleRuntime : module refused: banking 1.0.0: no first-party list\nok"
    assert H.refused(log) == ["banking 1.0.0: no first-party list"]
    assert H.refused("all fine") == []


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
