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

"""The lane profile applies the shared lake it is given (tools/lane_profile.py ``prepare(work, lake)``): the connector files the lake's build
wrote are in the server's ``config/connectors`` beside the fixture ones, each pointed at that lake, and its own lakes (worldlake, newslake)
are linked under the server's ``data/delta``. The fixture lake (``work/test-lake``) is never taken for the shared one."""
from __future__ import annotations

import sys
from pathlib import Path

import pytest

pytestmark = [pytest.mark.static, pytest.mark.kernel]

ROOT = Path(__file__).resolve().parents[1]
for sub in ("tools", "tools/drillkit"):
    if str(ROOT / sub) not in sys.path:
        sys.path.insert(0, str(ROOT / sub))
import lane_profile  # noqa: E402


def test_the_shared_lakes_connectors_and_own_lakes_are_applied(tmp_path):
    shared = tmp_path / "shared" / "delta"
    (shared.parent / "connectors").mkdir(parents=True)
    (shared.parent / "worldlake").mkdir()
    shared.mkdir()
    (shared.parent / "connectors" / "centralbank-store.yaml").write_text(f"name: centralbank-store\nroot: {shared}/central-banks\n", encoding="utf-8")
    work = tmp_path / "work"
    (work / "config").mkdir(parents=True)
    lane_profile.prepare(work, shared)
    connectors = work / "config" / "connectors"
    assert (connectors / "centralbank-store.yaml").is_file(), "the shared lake's connector is in the server's folder"
    assert (connectors / "test-trades.yaml").is_file() and str(work / "test-lake") in (connectors / "test-trades.yaml").read_text(encoding="utf-8")
    assert (work / "data" / "delta" / "worldlake").resolve() == (shared.parent / "worldlake").resolve(), "its own lake is linked"
    assert not (work / "data" / "delta" / "newslake").exists(), "a lake the shared one does not have is not linked"


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
