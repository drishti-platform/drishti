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

"""The VaR explorer on a server with the routes on the engine (docs/plans/I9A_ANALYSIS.md, section 6, T7; finding 4: the page throws on the engine's
headline as it stands, the i8 break): the page opens on the bank without a console error, its tiles show the figures the API answers, and every tab
opens (the path, the contributions, the history, the tree within a basket, the lens picker). Red until lane B (the one headline shaper, V14) and lane H
(the lens on scopes, V1) land: every case is marked expected-red with its cause, reported as xfailed now and xpassed the day it passes.

Skipped when Playwright, Chromium, the built server jar or a JDK is missing."""
import json
import urllib.request

import pytest

from risk_engine_stack import Faults, engine_stack, warm
from test_var_explorer_browser import open_var, painted
from test_var_lens_browser import TILE, lens_painted, money
from test_workbench_browser import browser, wait  # noqa: F401 - fixtures and helpers


@pytest.fixture(scope="module")
def stack(tmp_path_factory):
    """One server of this file's own, every risk route on the engine; the lens chosen last is kept in the person's settings (a write)."""
    yield from engine_stack(tmp_path_factory)


def _api(base, path):
    with urllib.request.urlopen(base + path, timeout=180) as r:
        return json.loads(r.read())


def test_the_bank_opens_without_a_console_error_and_the_tiles_show_the_figures(stack, browser):
    base = str(stack)
    warm(base, "/m/banking/api/var/scope?scope=BANK")
    api = _api(base, "/m/banking/api/var/scope?scope=BANK")
    pg = open_var(browser, base, "/var?scope=BANK")
    faults = Faults(pg)
    painted(pg, "BANK")
    assert faults.errors == []
    var = money(pg.evaluate(TILE % (0, ".v")))
    assert abs(var - api["var"]) <= 0.006 * api["var"], (var, api["var"])
    pg.close()


def test_the_tabs_open_without_a_console_error(stack, browser):
    base = str(stack)
    warm(base, "/m/banking/api/var/scope?scope=BANK")
    for tab in ("hist", "contrib", "captures"):
        pg = open_var(browser, base, f"/var?scope=BANK&tab={tab}")
        faults = Faults(pg)
        painted(pg, "BANK")
        wait(pg, "!!document.querySelector('[data-pane]:not([hidden])')", 120)
        assert faults.errors == [], tab
        pg.close()


def test_the_lens_picker_redraws_the_page(stack, browser):
    warm(str(stack), "/m/banking/api/var/scope?scope=BANK")
    pg = open_var(browser, str(stack), "/var?scope=BANK&h=10d&m=sqrt10")
    faults = Faults(pg)
    lens_painted(pg, "10D-SQRT10|0.99|0.975")
    assert faults.errors == []
    pg.close()


def test_the_tree_within_a_basket_and_the_contributions_by_position(stack):
    base = str(stack)
    assert _api(base, "/m/banking/api/var/tree?within=PORT:PF-USD-RATES")["within"] == "PORT:PF-USD-RATES"
    assert _api(base, "/m/banking/api/var/scope/contributions?scope=DESK:RATES&by=position")["rows"]


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['module', 'module_banking']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
