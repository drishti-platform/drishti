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

"""The MR cube in the console, the Pivot's preset mr (config/pivot-presets.yaml, routes/pivot_routes.py, plugins/banking/routes/mcube_routes.py;
docs/guides/bi/README.md section 29, bi/PIVOT.md › Presets): MCUBE and its forms lead to /pivot?preset=mr, the pivot screen on source var with the MR
lens (landing A, tabs B and C; one pivot engine, no second grid), the typed view laid over the landing, /mcube kept as the older address, every MR
answer the module's API (/m/banking/api/mr/..., tests/test_module_api_proxy.py). The
parity of the preset with the cube it replaced is test_cube_presets.py; the figures themselves are the server's tests (VarMrCubeApiTest,
VarMrCubeShardTest, MrCubeOffTest)."""
from __future__ import annotations

import pytest

from plugins.banking.routes.mcube_routes import mcube_command, parse
from test_play import RISK_ABOUT, _app


@pytest.mark.parametrize("typed, where", [
    ("MCUBE", "/pivot?preset=mr"),
    ("MCUBE <GO>", "/pivot?preset=mr"),
    ("MCUBE BANK BY MGMT.DESK,RISK_CLASS MEASURE VAR <GO>", "/pivot?preset=mr&text=BANK+BY+MGMT.DESK%2CRISK_CLASS+MEASURE+VAR"),
    ("MCUBE @asha/morning", "/pivot?preset=mr&view=asha%2Fmorning"),
    ("VAR BANK", None),
])
def test_mcube_and_its_forms(typed, where):
    assert mcube_command(typed.split()) == where


def test_the_typed_view_is_a_preset_of_the_pivot_view():
    v = parse("DESK:RATES BY MGMT.BOOK,CURRENCY MEASURE VAR,COMP_VAR DATE 2026-09-30 SORT desc".split())
    assert v["options"] == {"scope": "DESK:RATES"}
    assert v["rows"] == ["MGMT.BOOK"] and v["columns"] == ["CURRENCY"]
    assert v["values"] == [{"measure": "var()", "as": "VaR"}, {"measure": "comp_var()", "as": "Comp VaR"}]
    assert v["date"] == "2026-09-30" and v["sort"] == {"MGMT.BOOK": {"by": "VaR", "desc": True}}
    assert parse([]) == {}


def test_the_page_is_the_pivot_screen_with_the_mr_lens(backend, monkeypatch):
    app, c = _app(backend, monkeypatch, RISK_ABOUT)
    r = c.get("/go", params={"q": "MCUBE DESK:RATES BY MGMT.BOOK <GO>"}, follow_redirects=False)
    assert r.status_code == 303 and r.headers["location"] == "/pivot?preset=mr&text=DESK%3ARATES+BY+MGMT.BOOK"
    old = c.get("/mcube", params={"text": "DESK:RATES"}, follow_redirects=False)                       # the older address: the preset
    assert old.status_code == 308 and old.headers["location"] == "/pivot?preset=mr&text=DESK%3ARATES"
    page = c.get("/pivot?preset=mr").text
    assert "data-pivot-screen" in page and 'data-source="var"' in page and 'data-lens="mr"' in page
    assert "drishti_pivot.js" in page and "drishti_mr-lens.js" in page and "drishti_mr-lens.css" in page and "cube-core.js" not in page
    for marker in ("data-mr-tiles", "data-mr-seg=\"horizon\"", "data-mr-slider", 'data-mr-tab="tail"', 'data-mr-tab="sensitivities"',
                   "data-mr-tail", "data-mr-explain", "data-mr-comp", "data-mr-waterfall", "data-mr-heat", "data-mr-ladder", "data-mr-whatif",
                   "data-pv-grid", "drishti_grid.js"):
        assert marker in page, marker
    typed = c.get("/pivot", params={"preset": "mr", "text": "DESK:RATES BY MGMT.BOOK"}).text
    assert "data-preset=" in typed and "DESK:RATES" in typed
    assert 'data-view-id="asha/morning"' in c.get("/pivot?preset=mr&view=asha/morning").text
    plain = c.get("/pivot", params={"source": "var"}).text
    assert "drishti_mr-lens.js" not in plain and 'data-lens="mr"' not in plain
    js = c.get("/static/js/drishti_mr-lens.js").text                           # the cube's answers are the module's API: /m/banking/api/mr/...
    assert "/m/banking/api/mr/" in js and "/api/pivot/mr/" not in js


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['module', 'module_banking']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
