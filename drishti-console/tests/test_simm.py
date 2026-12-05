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

"""ISDA SIMM in the console (plugins/banking/routes/simm_routes.py; modules/banking/guides/SIMM_GUIDE.md sections 7 and 8): SIMM [<netting set> | CPTY <id>], PLAY SIMM
<netting set> and PLAY SIMM RUN <id>, the pages as shells; every figure, the recipe and the workbook are the module's API (tests/test_module_api_proxy.py). The figures themselves are the engine's tests
(SimmHandBuiltCasesTest, SimmPlaygroundWorkbookTest, SimmApiTest)."""
from __future__ import annotations

import pytest

from plugins.banking.routes.play_routes import play_command
from plugins.banking.routes.simm_routes import play_simm_command, simm_command
from test_play import RISK_ABOUT, _app


@pytest.mark.parametrize("typed, where", [
    ("SIMM", "/simm"),
    ("SIMM NS-ALDERSHOT-LDN <GO>", "/simm?nettingSet=NS-ALDERSHOT-LDN"),
    ("SIMM CPTY cp-aldershot", "/simm?counterparty=CP-ALDERSHOT"),
    ("SIMM DESK RATES", "/simm?nettingSet=DESK%3ARATES"),
    ("SIMM example", "/simm?nettingSet=EXAMPLE"),
    ("FRSA BANK", None),
])
def test_simm_and_its_forms(typed, where):
    assert simm_command(typed.split()) == where


def test_play_simm_and_a_recipe():
    assert play_command("PLAY SIMM NS-CORAL-NY".split(), "alice") == "/play/simm?nettingSet=NS-CORAL-NY"
    assert play_command("PLAY SIMM".split(), "alice") == "/play/simm"
    assert play_simm_command(["RUN", "sm-ab12cd34-xyz"]) == "/play/simm?recipe=SM-AB12CD34-XYZ"


def test_the_pages_are_shells_and_the_api_is_the_modules(backend, monkeypatch):
    app, c = _app(backend, monkeypatch, RISK_ABOUT)
    r = c.get("/go", params={"q": "SIMM NS-ALDERSHOT-LDN <GO>"}, follow_redirects=False)
    assert r.status_code == 303 and r.headers["location"] == "/simm?nettingSet=NS-ALDERSHOT-LDN"
    r = c.get("/go", params={"q": "PLAY SIMM RUN SM-AB12CD34-1 <GO>"}, follow_redirects=False)
    assert r.status_code == 303 and r.headers["location"] == "/play/simm?recipe=SM-AB12CD34-1"
    page = c.get("/simm?nettingSet=NS-ALDERSHOT-LDN").text
    assert 'data-simm data-mode="screen" data-ns="NS-ALDERSHOT-LDN"' in page and "drishti_simm.js" in page and "Against the counterparty" in page
    assert "/m/banking/api/simm/playground/template" in page                   # the template workbook, through the module's API
    page = c.get("/play/simm?nettingSet=EXAMPLE").text
    assert 'data-mode="play"' in page and "data-sm-choices" in page and "Save recipe" in page and "Export to Excel" in page and "data-sm-side" in page


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['module', 'module_banking']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
