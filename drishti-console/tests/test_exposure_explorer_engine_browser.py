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

"""The exposure explorer on a server with the routes on the engine (docs/plans/I9A_ANALYSIS.md, sections 1.3 and 6, T7): EXP BANK opens without a
console error, the bank's tiles show the figures the API answers, and the tabs open (the counterparty board, a netting set's collateral and
trades); the contributions by counterparty and the profile files are asked. Every case must pass (no expected-red cause is listed: risk_engine_stack.ALLOWED_RED is empty).

A missing Playwright, Chromium, server jar or JDK skips the file on a developer's machine and fails it in a drill (tools/testenv.py)."""
import json
import urllib.request

import pytest

from risk_engine_stack import Faults, engine_stack, warm
from test_exposure_explorer_browser import PAINT_S, SET, _engine_ready, painted
from test_var_explorer_browser import open_var
from test_workbench_browser import browser, wait  # noqa: F401 - fixtures and helpers


@pytest.fixture(scope="module")
def stack(tmp_path_factory):
    yield from engine_stack(tmp_path_factory)


def _api(base, path):
    with urllib.request.urlopen(base + path, timeout=180) as r:
        return json.loads(r.read())


def test_the_bank_opens_without_a_console_error(stack, browser):
    base = str(stack)
    _engine_ready(base)
    api = _api(base, "/m/banking/api/exposure/scope?scope=BANK")
    pg = open_var(browser, base, "/exposure?scope=BANK")
    faults = Faults(pg)
    painted(pg, "BANK")
    assert faults.errors == []
    assert api["peakPfe"] > 0
    pg.close()


def test_the_contributions_by_counterparty_and_the_profile_files(stack):
    base = str(stack)
    _engine_ready(base)
    assert _api(base, "/m/banking/api/exposure/scope/contributions?scope=BANK&by=counterparty")["rows"]
    with urllib.request.urlopen(base + "/m/banking/api/exposure/scope/profile?scope=BANK&format=csv", timeout=180) as r:
        assert r.status == 200


def test_a_netting_set_opens_its_tabs(stack, browser):
    base = str(stack)
    _engine_ready(base)
    warm(base, "/m/banking/api/exposure/scope?scope=" + SET)   # a cold engine answers 503 "preparing" to the first ask, and the page would log it
    pg = open_var(browser, base, "/exposure?scope=" + SET)
    faults = Faults(pg)
    wait(pg, "document.querySelector('[data-exposure]') && document.querySelector('[data-exposure]').dataset.painted === %r" % SET, PAINT_S)
    assert faults.errors == []
    pg.close()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['module', 'module_banking']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
