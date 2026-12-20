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
"""testenv.settings_env: the environment of a command whose roots a test names in a settings file leaves out the roots the conftest exports (test-kit review item 5)."""
import os
from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parent))
import testenv


def test_the_conftest_roots_are_left_out_and_the_harness_variables_stay(monkeypatch):
    monkeypatch.setenv("DRISHTI_DATA_DIR", "/x/data")
    monkeypatch.setenv("DRISHTI_TMP_DIR", "/x/tmp")
    monkeypatch.setenv("DRISHTI_PYTHON", "/x/py")
    env = testenv.settings_env()
    assert "DRISHTI_DATA_DIR" not in env and "DRISHTI_TMP_DIR" not in env and env["DRISHTI_PYTHON"] == "/x/py"
    assert os.environ["DRISHTI_DATA_DIR"] == "/x/data"                      # the process itself is untouched
    assert testenv.settings_env(DRISHTI_DATA_DIR="/y")["DRISHTI_DATA_DIR"] == "/y"      # one a test names itself stays


def test_the_minio_binary_reaches_the_s3_tests(monkeypatch):
    monkeypatch.setenv("DRISHTI_MINIO_BIN", "/x/minio")
    assert testenv.settings_env()["DRISHTI_MINIO_BIN"] == "/x/minio"
    assert "DRISHTI_MINIO_BIN" in testenv.HARNESS_KEEP


def test_a_test_that_writes_a_data_dir_settings_file_and_starts_a_command_uses_the_helper():
    """The class of the i10b reds (pack make, lake maintain): such a test file must take its environment from testenv.settings_env or clean_env/install_env/an explicit
    env; `env=dict(os.environ)` or no env beside a written `drishti.data.dir=` line inherits the conftest's DRISHTI_DATA_DIR, which beats the file."""
    import re
    here = Path(__file__).resolve().parent
    bad = []
    for f in sorted(here.glob("test_*.py")):
        t = f.read_text(encoding="utf-8")
        if re.search(r"drishti\.data\.dir\s*=", t) and "subprocess" in t and re.search(r"env=(dict\(os\.environ\)|os\.environ\.copy\(\))", t) and "settings_env" not in t:
            bad.append(f.name)
    assert not bad, f"{bad}: take the command's environment from testenv.settings_env()"


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
