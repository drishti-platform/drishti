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

"""Wave C, Calc's BI client (docs/guides/USER_GUIDE.md "The BI client"): ``drishti_bi.query`` asks the page for the BI engine's answer as the person and returns a
DataFrame; ``datasets`` and ``describe`` read the catalogue. Graphic Walker is not shipped: every page keeps the strict policy.
The module runs in Pyodide; here it is imported with the two Pyodide modules it needs stood in."""
import asyncio
import importlib.util
import json
import sys
import types
from pathlib import Path

import pytest

pytest.importorskip("pandas")

ROOT = Path(__file__).resolve().parents[2]
CALC = ROOT / "drishti-console" / "web" / "static" / "calc"

ANSWER = {"columns": [{"name": "trade.desk", "type": "string", "masked": False}, {"name": "MTM", "type": "decimal", "masked": False},
                      {"name": "trade.book", "type": "string", "masked": True}],
          "rows": [["FX", 10.5, "(masked)"], ["RATES", -3.0, "(masked)"]], "rowCount": 2,
          "meta": {"layer": "columns", "millis": 3.2, "dates": ["2026-10-09"], "masked": ["trade.book"]}}


@pytest.fixture()
def bi(monkeypatch):
    sent, emitted = [], []

    async def request(op, args):
        sent.append((op, json.loads(args)))
        if op == "bi.query":
            return json.dumps({"ok": True, "data": ANSWER})
        if op == "bi.datasets":
            return json.dumps({"ok": True, "data": [{"id": "file:dataset:trades-basic", "title": "Trades", "tables": 1, "measures": 4, "description": "x"}]})
        if op == "bi.model":
            return json.dumps({"ok": True, "data": {"tables": [{"name": "trade", "columns": [{"name": "desk", "type": "string", "masked": False}]}],
                                                    "measures": [{"name": "MTM", "python": None}, {"name": "Vol", "python": "vol"}]}})
        return json.dumps({"ok": False, "code": "DRS-5001", "detail": "unknown read"})

    bridge = types.ModuleType("_drishti_bridge")
    bridge.request, bridge.emit = request, lambda item: emitted.append(json.loads(item))
    ffi = types.ModuleType("pyodide.ffi")
    ffi.can_run_sync = lambda: False
    ffi.run_sync = lambda awaitable: pytest.fail("run_sync must not be called without JSPI")
    pyodide = types.ModuleType("pyodide")
    pyodide.ffi = ffi
    for name, mod in (("_drishti_bridge", bridge), ("pyodide", pyodide), ("pyodide.ffi", ffi)):
        monkeypatch.setitem(sys.modules, name, mod)
    for name, file in (("drishti", "drishti.py"), ("drishti_bi", "drishti_bi.py")):
        spec = importlib.util.spec_from_file_location(name, CALC / file)
        module = importlib.util.module_from_spec(spec)
        monkeypatch.setitem(sys.modules, name, module)
        spec.loader.exec_module(module)
    module.sent, module.emitted = sent, emitted
    return module


def test_a_query_is_the_engines_answer_as_a_dataframe_with_what_is_masked_said(bi):
    df = asyncio.run(bi.query_async("trades-basic", measures=["MTM"], by=["trade.desk", "trade.book"], filters={"trade.desk": ["FX", "RATES"]}, limit=50))
    assert list(df.columns) == ["trade.desk", "MTM", "trade.book"] and len(df) == 2
    assert df["MTM"].dtype.kind == "f" and df.attrs["masked"] == ["trade.book"] and df.attrs["dataset"] == "trades-basic" and df.attrs["asOf"] == "2026-10-09"
    op, args = bi.sent[0]
    assert op == "bi.query" and args["dataset"] == "trades-basic"
    assert args["body"] == {"mq": 1, "select": {"fields": ["trade.desk", "trade.book"], "measures": ["MTM"]},
                            "where": [{"field": "trade.desk", "op": "in", "values": ["FX", "RATES"]}], "limit": 50, "model": "trades-basic@1"}   # one model query on the converter's model


def test_filters_may_be_written_as_the_engine_takes_them_and_dates_are_one_or_a_range(bi):
    asyncio.run(bi.query_async("d", measures="MTM", filters=[{"field": "trade.desk", "op": "ne", "values": ["FX"]}], dates=("2026-10-01", "2026-10-09")))
    body = bi.sent[0][1]["body"]
    assert body["select"]["measures"] == ["MTM"] and body["where"][0]["op"] == "ne" and body["time"] == {"window": {"from": "2026-10-01", "to": "2026-10-09"}}
    asyncio.run(bi.query_async("d", by="trade.desk", dates="2026-10-09"))
    assert bi.sent[1][1]["body"]["time"] == {"window": {"from": "2026-10-09", "to": "2026-10-09"}}
    assert bi.model_ref("trading-risk@1") == "trading-risk@1" and bi.model_ref("dataset:pack.trading.trade") == "dataset:pack.trading.trade" and bi.model_ref("table:pack.trading.trade") == "table:pack.trading.trade"
    assert bi.model_ref("file:dataset:trades-basic") == "trades-basic@1"
    with pytest.raises(ValueError, match="at least one measure"):
        asyncio.run(bi.query_async("d"))


def test_the_plain_forms_say_how_to_write_them_with_await_where_the_browser_cannot_pause(bi):
    with pytest.raises(RuntimeError, match=r"await drishti\.bi\.query_async|needs JavaScript Promise Integration"):
        bi.query("trades-basic", measures=["MTM"])
    assert bi.sent == []


def test_datasets_and_describe_are_frames(bi):
    d = asyncio.run(bi.datasets_async())
    assert list(d["id"]) == ["file:dataset:trades-basic"] and d.loc[0, "measures"] == 4
    m = asyncio.run(bi.describe_async("trades-basic"))
    assert list(m["name"]) == ["trade.desk", "MTM", "Vol"] and list(m["kind"]) == ["field", "measure", "measure"] and m.loc[2, "type"] == "python"


def test_the_page_asks_the_bi_proxy_as_the_person_and_the_worker_loads_the_module_on_demand():
    js = (ROOT / "drishti-console/web/static/js/drishti_calc.js").read_text()
    assert "'/bi/api/datasets'" in js and "'/bi/api/mq'" in js and "m.op === 'bi.query'" in js
    assert "walker" not in js.lower() and "iframe" not in js
    worker = (ROOT / "drishti-console/web/static/js/drishti_calc-worker.js").read_text()
    assert "drishti_bi.py" in worker and "drishti_bi" in worker.split("const DATA")[1].split("\n")[0]


def test_graphic_walker_is_gone_and_every_calc_file_keeps_the_strict_policy(client):
    """Graphic Walker (4.7 MB for one Calc function) is not shipped: no vendored bundle, no frame page with its own policy, no walk()."""
    assert not (ROOT / "drishti-console/web/static/vendor/graphic-walker").exists() and not (ROOT / "tools/vendor-js").exists()
    assert not list(CALC.glob("*walker*"))
    assert client.get("/static/calc/drishti_walker.html").status_code == 404
    strict = client.get("/static/calc/drishti_bi.py").headers["content-security-policy"]
    assert "unsafe-eval" not in strict and "unsafe-inline" not in strict and "sandbox" not in strict
    assert "def walk" not in (CALC / "drishti_bi.py").read_text(encoding="utf-8")


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
