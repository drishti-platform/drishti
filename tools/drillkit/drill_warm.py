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
"""The drill's servers warmed at the gate (tools/drill.sh; docs/architecture/TEST_HARNESS.md, "Parts and admission").

Not a test of the suites (no ``test_`` file name: no lane collects it): tools/drill.sh runs it at the gate, once per profile, as

    DRILL_WARM_PROFILE=auth DRILL_WARM_OUT=<file> timeout 180 python -m pytest -q -p no:cacheprovider --confcutdir tools/drillkit tools/drillkit/drill_warm.py

with ``DRISHTI_SERVERS_DIR`` (the drill's ONE registry) and ``DRISHTI_LANE_HOLDER_PID`` (the drill's pid) exported: it asks
``wb_live.lane_stack(profile)`` exactly as a browser test does, so the server it starts (or finds) is the one every test of the profile
attaches to (same key: the profile, the heap and the shared lake), seeded with the cast, warm before the first part. The drill holds it
(the holder pid) after this process lets go. It writes ``{"profile", "key", "dir", "url"}`` to DRILL_WARM_OUT: ``dir`` is what
``lane_servers.py stop-one`` stops (S2 in-tree before S2 var-all). A profile that does not answer in 180 s refuses the drill.
"""
from __future__ import annotations

import json
import os
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
for p in (ROOT / "tools", ROOT / "drishti-console", ROOT / "drishti-console" / "tests"):
    if str(p) not in sys.path:
        sys.path.insert(0, str(p))


def test_warm(tmp_path_factory) -> None:
    import lane_profile
    import lane_servers
    import wb_live
    from var_stack import shared_lake

    profile = os.environ.get("DRILL_WARM_PROFILE", "auth")
    assert os.environ.get(lane_servers.ENV_SERVERS), "DRISHTI_SERVERS_DIR is not set: the drill exports its registry before warming"
    stack = wb_live.lane_stack(tmp_path_factory, profile=profile)
    lake = shared_lake(tmp_path_factory)
    key = lane_servers.key_of("wb", profile, lane_profile.HEAP, str(lake))
    folder = wb_live._lane_base(tmp_path_factory) / key
    assert (folder / "state.json").exists(), f"the {profile} server's state is not where its key says ({folder})"
    out = os.environ.get("DRILL_WARM_OUT")
    if out:
        Path(out).write_text(json.dumps({"profile": profile, "key": key, "dir": str(folder), "url": str(stack)}) + "\n", encoding="utf-8")
