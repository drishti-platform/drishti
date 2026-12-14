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

"""The console settings the BI names cleanup renamed (core/retired_names.py, generated from tools/bi_names/bi-renames.yaml): a site that still sets
an old name is refused at start with the new one; the new names and the product's own file load."""
import pytest

from core import retired_names
from core.config import load_settings

CONFIG = __import__("pathlib").Path(__file__).resolve().parents[1] / "config"


def test_every_old_key_is_refused_with_its_new_name():
    for old, new in retired_names.KEYS.items():
        with pytest.raises(SystemExit) as e:
            load_settings(CONFIG, [f"--{old}=1"])
        assert f"{old} (set on the command line) is retired: use {new}" in str(e.value)


def test_the_retired_switch_has_no_successor_but_the_module(monkeypatch):
    with pytest.raises(SystemExit) as e:
        load_settings(CONFIG, ["--bi.enabled=false"])
    assert "bi.enabled (set on the command line) is retired: use the Rupaka module's own switch (Admin, Modules)" in str(e.value)
    monkeypatch.setenv("DRISHTI_BI_ENABLED", "false")
    with pytest.raises(SystemExit) as e:
        load_settings(CONFIG, [])
    assert "DRISHTI_BI_ENABLED (set in the environment) is retired" in str(e.value)


def test_an_old_environment_variable_is_refused_with_the_new_one(monkeypatch):
    monkeypatch.setenv("DRISHTI_BI_LIVE_MIN_INTERVAL_MS", "500")
    with pytest.raises(SystemExit) as e:
        load_settings(CONFIG, [])
    assert "DRISHTI_BI_LIVE_MIN_INTERVAL_MS (set in the environment) is retired: use DRISHTI_RUPAKA_LIVE_MIN_INTERVAL_MS" in str(e.value)


def test_the_new_names_and_the_shipped_file_load(monkeypatch):
    monkeypatch.setenv("DRISHTI_RUPAKA_LIVE_MIN_INTERVAL_MS", "500")
    s = load_settings(CONFIG, ["--rupaka.notebook.max_rows=7"])
    assert s.get("rupaka.live.min_interval_ms") == 500 and s.get("rupaka.notebook.max_rows") == 7 and s.get("bi.enabled") is None


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
