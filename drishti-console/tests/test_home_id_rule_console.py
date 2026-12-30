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

"""The console's Home and lens name rule (core/ids.HOME_ID) is the kernel's (HomeIds.java, checked in tools/test_home_id_rule.py), and no other
id pattern in the console judges a Home, lens or module name (the same guard as the server's, over the console's own sources). A lens whose Home is a
module's own (named like the module, with "_") keeps its Home."""
import re
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
CONSOLE = HERE.parent
sys.path.insert(0, str(HERE.parents[1] / "tools"))
sys.path.insert(0, str(CONSOLE))
import test_home_id_rule as rule  # noqa: E402  (the one definition of the kernel's pattern, the samples and the scan)

from core import ids  # noqa: E402
from core.edition import Edition  # noqa: E402


def test_the_console_home_rule_matches_the_kernel_rule():
    java = re.compile(rule.java_pattern())
    for s in rule.SAMPLES_OK + rule.SAMPLES_BAD:
        assert bool(ids.HOME_ID.match(s)) == bool(java.fullmatch(s)), s
        assert ids.home_id(s) == bool(java.fullmatch(s)), s


def test_no_other_id_pattern_judges_a_home_lens_or_module_name_in_the_console():
    found = rule.id_patterns(CONSOLE, ["core", "routes", "web/static/js"], [CONSOLE / "core" / "ids.py"])
    assert not found, ("use core/ids (home_id, module_id, MODULE_ID_CHARS), not a pattern of your own:\n  " + "\n  ".join(found))


def test_a_lens_keeps_its_home_whatever_kind_of_name_it_has():
    for home in ("risk-manager", "trader", "market_data", "sa_cva_py", "large_exposures_py", "a_b-c9"):
        assert Edition("lens", {"home": {"home": home}}, lens=True).home_name == home, home
    for bad in ("Sa_cva_py", "_x", "a", "a b", "../x"):
        assert Edition("lens", {"home": {"home": bad}}, lens=True).home_name is None, bad


def test_a_hosted_modules_landing_page_is_named_by_its_module_id():
    assert Edition("world", {"home": {"template": "external_data:world_landing.html"}}, lens=True).landing_template == "external_data:world_landing.html"


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
