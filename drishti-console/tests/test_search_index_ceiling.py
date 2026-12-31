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

"""The search indexes of the lane server's Delta connectors stay under the lane profile's ceiling (i9b D1): Admin -> Caches
(``GET /api/v1/admin/caches``) lists each connector's index bytes, and their sum may not pass ``lane_profile.SEARCH_INDEX_CEILING_MB``."""
from __future__ import annotations

import json
import urllib.request

import pytest

import lane_profile
from wb_live import lane_stack

pytestmark = [pytest.mark.needs_jar, pytest.mark.needs_dmod]


@pytest.fixture(scope="module")
def live(tmp_path_factory):
    yield lane_stack(tmp_path_factory)


def test_the_search_indexes_stay_under_the_ceiling(live):
    with urllib.request.urlopen(live.server + "/api/v1/admin/caches", timeout=120) as r:
        rows = json.loads(r.read())["caches"]
    held = {row["name"]: row["stats"]["searchIndexBytes"] for row in rows if "searchIndexBytes" in (row.get("stats") or {})}
    assert held, "no connector reports its search index on the caches page"
    total = sum(held.values())
    top = sorted(held.items(), key=lambda kv: -kv[1])[:5]
    assert total <= lane_profile.SEARCH_INDEX_CEILING_MB * 1024 * 1024, f"search indexes hold {total / 1048576:.1f} MB: {top}"


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
