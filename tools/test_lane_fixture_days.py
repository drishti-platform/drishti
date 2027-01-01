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

"""The fixture trades of the shared test server are never in that server's future (tools/lane_profile.py)."""
import os
import subprocess
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent


def days(as_of):
    env = {k: v for k, v in os.environ.items() if k != "APP_TEST_LANE_AS_OF"}
    if as_of:
        env["APP_TEST_LANE_AS_OF"] = as_of
    return subprocess.run([sys.executable, "-B", "-c", "import lane_profile as p; print(*p.DAYS)"], cwd=HERE, env=env, capture_output=True, text=True, check=True).stdout.split()


def test_the_fixture_trades_days_are_never_after_the_lane_s_business_date():
    assert days(None) == ["2026-10-07", "2026-10-08"] == days("2026-10-08")
    assert days("2026-09-30") == ["2026-09-29", "2026-09-30"]


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
