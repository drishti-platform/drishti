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

"""The SIMM page on a server with the routes on the engine (docs/plans/I9A_ANALYSIS.md, sections 1.4 and 6, T7): /simm opens without a console error,
its netting-set list and a netting set's record answer with the keys the page reads, and the playground (in-tree only in i9a, D6) still opens.
Every case must pass on the engine path.

Skipped when Playwright, Chromium, the built server jar or a JDK is missing."""
import json
import shutil
import urllib.request
from pathlib import Path

import pytest

from risk_engine_stack import Faults, engine_stack, warm
from test_exposure_explorer_browser import _engine_ready
from test_var_explorer_browser import open_var
from test_workbench_browser import browser, wait  # noqa: F401 - fixtures and helpers


#: the toy parameter file the SIMM tests install (the licensed ISDA files are never in the repository): without one no SIMM figure exists
SIMM_TOY = Path(__file__).resolve().parents[2] / "modules/banking/java/banking-compute/src/test/resources/simm/simm-toy.yaml"


@pytest.fixture(scope="module")
def stack(tmp_path_factory):
    params = tmp_path_factory.mktemp("simm-parameters")
    shutil.copy(SIMM_TOY, params / SIMM_TOY.name)
    yield from engine_stack(tmp_path_factory, DRISHTI_SIMM_PARAMETERS=str(params))


def _api(base, path):
    with urllib.request.urlopen(base + path, timeout=180) as r:
        return json.loads(r.read())


def test_the_page_lists_the_netting_sets_and_opens_a_record_without_a_console_error(stack, browser):
    base = str(stack)
    _engine_ready(base)
    listed = _api(base, "/m/banking/api/simm/netting-sets")
    assert listed["rows"], listed
    first = listed["rows"][0]["nettingSet"]
    warm(base, "/m/banking/api/simm?nettingSet=" + first)
    pg = open_var(browser, base, "/simm?nettingSet=" + first)
    faults = Faults(pg)
    wait(pg, "document.querySelector('[data-sm-pane]') !== null", 180)
    assert faults.errors == []
    record = _api(base, "/m/banking/api/simm?nettingSet=" + first)
    for key in ("IM_COLLECT", "IM_POST", "SIMM_VERSION", "BY_RISK_CLASS"):
        assert key in record, key
    pg.close()


def test_the_playground_opens_in_tree_beside_the_engine_route(stack, browser):
    """D6: the SIMM playground's workbooks stay in-tree in i9a: green now and after."""
    pg = open_var(browser, str(stack), "/play/simm")
    faults = Faults(pg)
    wait(pg, "document.readyState === 'complete'", 120)
    assert faults.errors == []
    pg.close()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['module', 'module_banking']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
