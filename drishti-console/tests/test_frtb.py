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

"""FRTB-SA in the console (plugins/banking/routes/frtb_routes.py; modules/banking/guides/FRTB_SA_GUIDE.md sections 7 and 8): FRSA <scope>, PLAY FRTB <scope> and
PLAY FRTB RUN <id>, the pages as shells; every figure, the recipe and the workbook are the module's API (tests/test_module_api_proxy.py). The figures themselves are the engine's tests (FrtbHandBuiltCasesTest,
FrtbPlaygroundWorkbookTest, FrtbApiTest)."""
from __future__ import annotations

import pytest

from plugins.banking.routes.frtb_routes import frsa_command, play_frtb_command
from plugins.banking.routes.play_routes import play_command
from test_play import RISK_ABOUT, _app


@pytest.mark.parametrize("typed, where", [
    ("FRSA", "/frtb"),
    ("FRSA BANK <GO>", "/frtb?scope=BANK"),
    ("FRSA DESK RATES", "/frtb?scope=DESK%3ARATES"),
    ("FRSA DESK:DESK-RATES + BOOK:BOOK-FX-1", "/frtb?scope=DESK%3ADESK-RATES+%2B+BOOK%3ABOOK-FX-1"),
    ("FRSA EXAMPLE", "/frtb?scope=EXAMPLE"),
    ("VAR BANK", None),
])
def test_frsa_and_its_forms(typed, where):
    assert frsa_command(typed.split()) == where


def test_play_frtb_and_a_recipe():
    assert play_command("PLAY FRTB DESK RATES".split(), "alice") == "/play/frtb?scope=DESK%3ARATES"
    assert play_command("PLAY FRTB".split(), "alice") == "/play/frtb"
    assert play_frtb_command(["RUN", "fr-ab12cd34-xyz"]) == "/play/frtb?recipe=FR-AB12CD34-XYZ"


def test_the_pages_are_shells_and_the_api_is_the_modules(backend, monkeypatch):
    app, c = _app(backend, monkeypatch, RISK_ABOUT)
    r = c.get("/go", params={"q": "FRSA DESK RATES <GO>"}, follow_redirects=False)
    assert r.status_code == 303 and r.headers["location"] == "/frtb?scope=DESK%3ARATES"
    r = c.get("/go", params={"q": "PLAY FRTB RUN FR-AB12CD34-1 <GO>"}, follow_redirects=False)
    assert r.status_code == 303 and r.headers["location"] == "/play/frtb?recipe=FR-AB12CD34-1"
    page = c.get("/frtb?scope=DESK:RATES").text
    assert 'data-frtb data-mode="capital" data-scope="DESK:RATES"' in page and "drishti_frtb-sa.js" in page and "data-fr-stack" in page and "Scenarios" in page
    assert "/m/banking/api/frtb/playground/template" in page                   # the hand-built cases workbook, through the module's API
    page = c.get("/play/frtb?scope=EXAMPLE").text
    assert 'data-mode="play"' in page and "data-fr-choices" in page and "Save recipe" in page and "Export to Excel" in page
    js = c.get("/static/js/drishti_frtb-sa.js").text                           # the switches are sent by the server's own parameter names
    assert '"curvature-source": "curvatureSource"' in js and "/m/banking/api/frtb/playground.xlsx" in js


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['module', 'module_banking']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
