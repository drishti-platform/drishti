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

"""The console's module-id rule (core/ids.py, which core/module_api.py's prefix rule uses) is the kernel's rule (kernel ModuleIds.java, checked in tools/test_module_id_rule.py):
the check lives here, on the console's side, so no tool names a path inside the console (the console boundary guard, rule 4)."""
import re
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parents[1] / "tools"))
import test_module_id_rule as rule  # noqa: E402  (the one definition of the kernel's pattern and the sample ids)


def test_the_console_prefix_rule_matches_the_kernel_rule():
    src = (HERE.parent / "core" / "ids.py").read_text(encoding="utf-8")
    m = re.search(r'^MODULE_ID = re\.compile\(r"([^"]+)"\)', src, re.M)
    assert m, "ids.MODULE_ID not found"
    console = re.compile(m.group(1))
    java = re.compile(rule.java_pattern())
    for s in rule.SAMPLES_OK + rule.SAMPLES_BAD:
        ref = bool(java.fullmatch(s)) and bool(re.search("[a-z]", s))
        assert bool(console.match(s)) == ref, s


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
