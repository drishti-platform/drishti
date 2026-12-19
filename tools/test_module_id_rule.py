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

"""The module id rule has ONE definition (kernel/drishti-api ModuleIds.java); the Python copies must be the same rule, and no hyphen is in it (i9f).
The console's own copy is checked from the console's side: drishti-console/tests/test_module_id_rule_console.py."""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(Path(__file__).resolve().parent))
import sdkwheel  # noqa: F401  (the pinned Drishti API wheel on the path: tools/sdkwheel.py)
from drishti_sdk.settings import _layers as sdk_layers

RULE = ROOT / "kernel/drishti-module-runtime/src/main/java/com/ash/drishtiplatform/framework/module/runtime/ModuleIds.java"
SAMPLES_OK = ["a", "a1", "1a", "energy_markets", "x" * 64, "data_feeds", "a_b_c1"]
SAMPLES_BAD = ["", "123", "_x", "-x", "Geo", "x" * 65, "a b", "energy-markets", "a-b", "external-data", "a.b"]


def java_pattern() -> str:
    m = re.search(r'PATTERN\s*=\s*Pattern\.compile\("([^"]+)"\)', RULE.read_text(encoding="utf-8"))
    assert m, "ModuleIds.PATTERN not found"
    return m.group(1)


def test_the_rule_has_no_hyphen():
    assert "-" not in java_pattern().replace("a-z", "").replace("0-9", "")


def test_settings_layers_matches_the_kernel_rule():
    java = re.compile(java_pattern())
    for s in SAMPLES_OK + SAMPLES_BAD:
        ref = bool(java.fullmatch(s)) and bool(re.search("[a-z]", s))
        assert bool(sdk_layers._ID.match(s)) == ref, s


def test_the_rename_map_new_ids_pass_and_old_ids_fail():
    props = ROOT / "kernel/drishti-common/src/main/resources/com/ash/drishtiplatform/framework/common/support/module-id-renames.properties"
    java = re.compile(java_pattern())
    pairs = [l.split("=", 1) for l in props.read_text(encoding="utf-8").splitlines() if l.strip() and not l.startswith("#")]
    assert len(pairs) >= 30
    for old, new in pairs:
        assert "-" in old and not java.fullmatch(old), old
        assert java.fullmatch(new) and re.search("[a-z]", new), new


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
