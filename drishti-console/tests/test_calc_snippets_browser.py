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
They run as the page runs them (top-level await, the drishti module under test with its bridge stood in); the bridge answers
POST /calc/stats with fixed numbers, so what is shown can only be what the server said. The snippets exist twice (the packgen
source and the pack's copy): both must be the same and both are run."""
import ast
import asyncio
import importlib.util
import json
import sys
import types
from pathlib import Path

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


@pytest.fixture()
def page(monkeypatch):
    asked = []

    async def request(op, args):
        a = json.loads(args)
        asked.append((op, a["fn"], a["body"]))
        return json.dumps({"ok": True, "data": FIXED[a["fn"]]})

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
    return module, asked


def test_stats_returns_the_servers_number_and_dict_unchanged(page):
    d, asked = page
    assert asyncio.run(d.stats_async("hhi", amounts=[1, 2])) == 0.4321
    assert asyncio.run(d.stats_async("max-drawdown", values=[1, 2]))["drawdown"] == -25.0
    assert asked == [("stats", "hhi", {"amounts": [1, 2]}), ("stats", "max-drawdown", {"values": [1, 2]})]


def test_price_drawdown_shows_the_servers_drawdown(page):
    import pandas as pd
    d, asked = page
    shown = []
    sys.modules.setdefault("matplotlib", types.ModuleType("matplotlib"))
    sys.modules.setdefault("matplotlib.pyplot", types.ModuleType("matplotlib.pyplot"))
    doc = {"OHLC": [{"DATE": f"2026-01-0{i + 1}", "CLOSE": c} for i, c in enumerate([100.0, 120.0, 95.0, 100.0])]}
    ns = {"drishti": d, "view": types.SimpleNamespace(doc=doc, id="EQX-1"), "show": lambda x, title=None: shown.append(x),
          "chart": lambda *a, **k: None}
    code = body(PACKS["price_drawdown.py"][1] / "price_drawdown.py")
    code = code.split("fig, ax")[0]                                     # the matplotlib tail is not under test
    asyncio.run(eval(compile(code, "price_drawdown", "exec", flags=ast.PyCF_ALLOW_TOP_LEVEL_AWAIT), ns))   # a coroutine
    assert asked and asked[0][1] == "max-drawdown" and asked[0][2]["values"] == [100.0, 120.0, 95.0, 100.0]
    table = shown[0]
    assert isinstance(table, pd.DataFrame) and "-20.83%" in table.loc[table["MEASURE"] == "max drawdown", "VALUE"].iloc[0]
