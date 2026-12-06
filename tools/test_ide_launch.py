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

"""tools/ide_launch.py: the settings folder is DRISHTI_ENVS, a clear stop when it is unset, relative or without dev.ini; the command lines it builds."""
import sys
from pathlib import Path

import pytest

pytestmark = pytest.mark.static

ROOT = Path(__file__).resolve().parents[1]
sys.path[:0] = [str(ROOT / "tools")]
import ide_launch  # noqa: E402


def test_unset_relative_and_missing_dev_ini_stop_with_one_line(tmp_path):
    with pytest.raises(SystemExit, match="DRISHTI_ENVS is not set"):
        ide_launch.command(["drishti", "--", "doctor"], {})
    with pytest.raises(SystemExit, match="not an absolute path"):
        ide_launch.command(["drishti", "--", "doctor"], {"DRISHTI_ENVS": "envs"})
    with pytest.raises(SystemExit, match="holds no dev.ini"):
        ide_launch.command(["console", "--profile", "demo"], {"DRISHTI_ENVS": str(tmp_path)})


def test_the_command_lines(tmp_path):
    (tmp_path / "dev.ini").write_text("x=1\n", encoding="utf-8")
    env = {"DRISHTI_ENVS": str(tmp_path)}
    ini = str(tmp_path / "dev.ini")
    drishti = str(ROOT / "tools" / "drishti.py")
    assert ide_launch.command(["drishti", "--profile", "qa", "--", "doctor"], env)[0][1:] == [drishti, "--settings", ini, "--profile", "qa", "doctor"]
    assert ide_launch.command(["console", "--profile", "demo", "--", "--server.port=17481"], env)[0][1:] == \
        [str(ROOT / "drishti-console" / "run_drishti_web.py"), "--settings", ini, "--profile", "demo", "--server.port=17481"]
    cmd = ide_launch.command(["server", "--profile", "demo", "--debug-port", "5005"], env)[0]
    assert cmd[1:8] == [drishti, "--settings", ini, "--profile", "demo", "start", "server"] and cmd[8].endswith("address=127.0.0.1:5005")


def test_setup_needs_no_dev_ini_and_writes_into_the_named_folder(tmp_path):
    folder = tmp_path / "new envs"                                # not there yet: setup makes it
    cmd = ide_launch.command(["drishti", "--no-settings", "--", "setup", "--check"], {"DRISHTI_ENVS": str(folder)})[0]
    assert cmd[2:] == ["setup", "--check", "--envs-dir", str(folder)] and "--settings" not in cmd


def test_main_refuses_when_the_variable_is_unset(monkeypatch):
    monkeypatch.delenv("DRISHTI_ENVS", raising=False)
    with pytest.raises(SystemExit, match="DRISHTI_ENVS is not set"):
        ide_launch.main(["console"])


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
