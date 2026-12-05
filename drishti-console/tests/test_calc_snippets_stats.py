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
"""The four snippets that used risk maths in the page now ask the server (drishti.stats_async) and show the server's numbers.
This is NOT a browser test (no page, no Pyodide): all four snippets run as the page runs them (top-level await, the drishti
module under test, its bridge stood in), and the stand-in answers get / search / stats with fixed documents and fixed numbers, so
what is shown can only be what the stand-in said the server said. The real page path (drishti.stats -> drishti_calc.js ->
console -> server) needs the browser lane's stack and is not covered here. The snippets exist twice (packgen source and pack copy): same body, both checked."""
import ast
import asyncio
import importlib.util
import json
import sys
import types
from pathlib import Path
from unittest.mock import MagicMock

import pytest

ROOT = Path(__file__).resolve().parents[2]
CALC = ROOT / "drishti-console" / "web" / "static" / "calc"
SNIPS = ROOT / "tools" / "packgen" / "banking" / "snippets"
PACKS = {
    "collateral_haircuts.py": (SNIPS / "counterparty-risk", ROOT / "modules/banking/packs/counterparty-risk/python"),
    "concentration_hhi.py": (SNIPS / "counterparty-risk", ROOT / "modules/banking/packs/counterparty-risk/python"),
    "frtb_girr_delta.py": (SNIPS / "market-risk", ROOT / "modules/banking/packs/market-risk/python"),
    "price_drawdown.py": (SNIPS / "market-data", ROOT / "modules/market-data/packs/market-data/python"),
}
FIXED = {"hhi": {"value": 0.4321}, "max-drawdown": {"drawdown": -25.0, "peak": 1, "trough": 2, "series": [0.0, 0.0, -25.0, -20.0]},
         "frtb-bucket-charge": {"value": 7.0}, "frtb-across-buckets": {"value": 11.0}}


def body(path):
    return "\n".join(l for l in path.read_text().splitlines() if not l.lstrip().startswith("#"))


@pytest.mark.parametrize("name", sorted(PACKS))
def test_the_pack_copy_is_the_packgen_source_and_asks_the_server(name):
    src, pack = PACKS[name][0] / name, PACKS[name][1] / name
    assert body(src) == body(pack), "regenerate the pack with make_packs.py"
    text = body(pack)
    assert "drishti.stats_async(" in text
    for gone in ("q.hhi(", "q.max_drawdown(", "q.sharpe(", "q.kupiec_pof(", "q.frtb_"):
        assert gone not in text
    compile(text, name, "exec", flags=ast.PyCF_ALLOW_TOP_LEVEL_AWAIT)



THREE = {"hhi": {"value": 0.4321}, "frtb-bucket-charge": {"value": 7.0}, "frtb-across-buckets": {"value": 11.0}}
DOCS = {
    ("netting-set", "NS-1"): {"COUNTERPARTY": "CP-1", "NET_MTM": 500.0},
    ("counterparty", "CP-1"): {"NAME": "Halcyon Bank", "KYC": {"PD_1Y": 0.01}},
    ("counterparty", "CP-2"): {"NAME": "Summit Corp", "KYC": {"PD_1Y": 0.02}},
    ("csa", "CSA-1"): {"THRESHOLD_THEM": 100.0, "INDEPENDENT_AMOUNT": 0.0},
    ("exposure-result", "CPTY:CP-1"): {"STATUS": "ok", "PEAK_PFE": 300.0},
    ("exposure-result", "CPTY:CP-2"): {"STATUS": "ok", "PEAK_PFE": 100.0},
    ("trade", "T-1"): {"CURRENCY": "USD", "SENSITIVITIES": [{"BUCKET": "5Y", "DV01": 100.0}, {"BUCKET": "10Y", "DV01": -40.0}]},
    ("trade", "T-2"): {"CURRENCY": "EUR", "SENSITIVITIES": [{"BUCKET": "2Y", "DV01": 55.0}]},
}


def search_rows(columns, rows):
    return {"kind": "x", "columns": [f"$.{c}" for c in columns], "matched": len(rows), "scanned": len(rows),
            "rows": [{"ref": {"id": r[0]}, "values": {f"$.{c}": v for c, v in zip(columns, r[1:])}} for r in rows]}


@pytest.fixture()
def page(monkeypatch):
    asked = []

    async def request(op, args):
        a = json.loads(args)
        if op == "stats":
            asked.append((a["fn"], a["body"]))
            return json.dumps({"ok": True, "data": FIXED.get(a["fn"]) or THREE[a["fn"]]})
        if op == "get":
            return json.dumps({"ok": True, "data": DOCS[(a["kind"], a["id"])]})
        if op == "search" and a["q"].startswith("CPTY"):
            return json.dumps({"ok": True, "data": search_rows(["ID", "NAME", "RATING", "SECTOR", "COUNTRY"],
                [("CP-1", "CP-1", "Halcyon Bank", "A", "Banks", "US"), ("CP-2", "CP-2", "Summit Corp", "BBB", "Energy", "CA")])})
        if op == "search":
            return json.dumps({"ok": True, "data": search_rows(["ID"], [("T-1", "T-1"), ("T-2", "T-2")])})
        raise AssertionError((op, a))

    bridge = types.ModuleType("_drishti_bridge")
    bridge.request, bridge.emit = request, lambda item: None
    monkeypatch.setitem(sys.modules, "_drishti_bridge", bridge)
    spec = importlib.util.spec_from_file_location("drishti_under_test", CALC / "drishti.py")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    qspec = importlib.util.spec_from_file_location("drishti_quant_under_test", CALC / "drishti_quant.py")
    module.quant = importlib.util.module_from_spec(qspec)
    qspec.loader.exec_module(module.quant)
    monkeypatch.setitem(sys.modules, "drishti", module)                  # `from drishti import quant as q`
    plt = MagicMock()
    plt.subplots.return_value = (MagicMock(), MagicMock())
    mpl = types.ModuleType("matplotlib")
    mpl.pyplot = plt
    monkeypatch.setitem(sys.modules, "matplotlib", mpl)
    monkeypatch.setitem(sys.modules, "matplotlib.pyplot", plt)
    return module, asked


def run(page, name, doc, kind, id_):
    d, asked = page
    shown, printed = [], []
    ns = {"drishti": d, "view": types.SimpleNamespace(doc=doc, id=id_, kind=kind), "show": lambda x, title=None: shown.append(x),
          "chart": lambda *a, **k: None, "print": lambda *a, **k: printed.append(" ".join(str(x) for x in a))}
    code = body(PACKS[name][1] / name)
    asyncio.run(eval(compile(code, name, "exec", flags=ast.PyCF_ALLOW_TOP_LEVEL_AWAIT), ns))      # a coroutine
    return shown, printed, asked


def test_stats_returns_the_servers_number_and_dict_unchanged(page):
    d, asked = page
    assert asyncio.run(d.stats_async("hhi", amounts=[1, 2])) == 0.4321
    assert asyncio.run(d.stats_async("max-drawdown", values=[1, 2]))["drawdown"] == -25.0
    assert asked == [("hhi", {"amounts": [1, 2]}), ("max-drawdown", {"values": [1, 2]})]


def test_price_drawdown_shows_the_servers_drawdown(page):
    import pandas as pd
    doc = {"OHLC": [{"DATE": f"2026-01-0{i + 1}", "CLOSE": c} for i, c in enumerate([100.0, 120.0, 95.0, 100.0])]}
    shown, _, asked = run(page, "price_drawdown.py", doc, "equity", "EQX-1")
    assert [a[0] for a in asked] == ["max-drawdown"] and asked[0][1]["values"] == [100.0, 120.0, 95.0, 100.0]
    table = shown[0]
    assert isinstance(table, pd.DataFrame) and "-20.83%" in table.loc[table["MEASURE"] == "max drawdown", "VALUE"].iloc[0]


def test_collateral_haircuts_prints_the_servers_hhi(page):
    doc = {"POSITIONS": [{"ASSET": "Halcyon Bond", "MARKET_VALUE": 100.0, "HAIRCUT": 0.1, "VALUE": 90.0, "DIRECTION": "Held"},
                         {"ASSET": "UST", "MARKET_VALUE": 50.0, "HAIRCUT": 0.02, "VALUE": 49.0, "DIRECTION": "Held"}],
           "NETTING_SET": "NS-1", "CSA": "CSA-1"}
    shown, printed, asked = run(page, "collateral_haircuts.py", doc, "collateral-balance", "COLL-1")
    assert [a[0] for a in asked] == ["hhi"] and asked[0][1]["amounts"] == [90.0, 49.0]
    assert any("HHI 0.43" in line for line in printed)


def test_concentration_hhi_shows_the_servers_hhi_for_each_grouping(page):
    shown, printed, asked = run(page, "concentration_hhi.py", {}, "credit-limit", "LIM-1")
    assert [a[0] for a in asked] == ["hhi"] * 4
    table = shown[0]
    assert list(table["HHI"]) == [0.4321] * 4 and any("Sector HHI 0.432" in line for line in printed)


def test_frtb_girr_delta_shows_the_servers_charges(page):
    shown, _, asked = run(page, "frtb_girr_delta.py", {"BOOK": "RATES"}, "book", "FRTB-RATES-1")
    names = [a[0] for a in asked]
    assert names.count("frtb-across-buckets") == 3 and names.count("frtb-bucket-charge") == 6        # 2 currencies x 3 scenarios
    assert asked[0][1]["rho"] is not None and set(asked[0][1]) == {"ws", "rho"}
    charges = shown[-1]
    assert list(charges["GIRR delta charge"]) == [11.0, 11.0, 11.0]


def test_a_missing_close_is_refused_in_words_not_sent_as_nan(page):
    d, asked = page
    with pytest.raises(ValueError, match="values.*not a number|missing|NaN"):
        asyncio.run(d.stats_async("max-drawdown", values=[100.0, float("nan"), 90.0]))
    assert asked == []                                    # nothing reached the server


def test_the_server_statistics_are_listed_without_kupiec(page):
    d, _ = page
    assert "kupiec" not in (d.__doc__ + d.stats.__doc__).lower()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['module', 'module_banking']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
