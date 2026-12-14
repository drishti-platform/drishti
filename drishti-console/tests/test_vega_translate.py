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

"""Vega-Lite translated by drishti-chart-vega (the product owner's decision O1): the two shipped specifications (the python-desk-risk report's
vega-lite visual and what the pnl-vega Python item returns) translate whole and draw what Vega drew (the chart's data and encodings, read
from drishti-chart's built option in Node), and an unsupported feature is refused in words with the alternative. Starts Node, so it runs in
the console's lane (the guard against the Vega library is a quick file check: test_rupaka_wave_c.py)."""
import json
import shutil
import subprocess

import pytest

from conftest import CONSOLE
from core import elements_pin  # the vendored Drishti Elements
from elements_libs import bundles

ROOT = CONSOLE.parent
NODE = shutil.which("node")
CHART = [str(elements_pin.ROOT / b) for b in bundles("drishti-chart-core", "drishti-chart-kinds", "drishti-chart-vega")]


#: a report's vega-lite visual (a bar per desk, red below zero) and a Python BI item that returns a layered strip plot: the two shapes the
#: banking application ships (its python-desk-risk report and pnl-vega item), kept here as the translator's fixtures
BAR = {"mark": {"type": "bar", "cornerRadiusEnd": 3},
       "encoding": {"x": {"field": "DESK", "type": "nominal", "sort": "-y", "title": "Desk"},
                    "y": {"field": "MTM", "type": "quantitative", "title": "Net MTM"},
                    "color": {"condition": {"test": "datum.MTM < 0", "value": "#b3261e"}, "value": "#4f7cff"},
                    "tooltip": [{"field": "DESK"}, {"field": "MTM", "format": ",.0f"}, {"field": "Trades"}]}}
STRIP = '''
def render(table, params):
    limit = int(params.get("max_points", 400))
    rows = table.dropna(subset=["PNL_1D"]).head(limit)
    dots = [{"desk": str(r.DESK), "pnl1d": float(r.PNL_1D)} for r in rows.itertuples()]
    medians = [{"desk": str(d), "median": float(v)} for d, v in rows.groupby("DESK")["PNL_1D"].median().items()]
    return {
        "width": "container", "height": "container",
        "layer": [
            {"data": {"values": dots}, "mark": {"type": "circle", "opacity": 0.6, "size": 40},
             "encoding": {"x": {"field": "pnl1d", "type": "quantitative", "title": "One-day P&L"}, "y": {"field": "desk", "type": "nominal", "title": None}}},
            {"data": {"values": medians}, "mark": {"type": "tick", "thickness": 3, "size": 22, "color": "#d9534f"},
             "encoding": {"x": {"field": "median", "type": "quantitative"}, "y": {"field": "desk", "type": "nominal"}}},
        ],
    }
'''


def _shipped():
    """The two specifications: the report's vega-lite visual (its rows the wells') and what the Python item returns."""
    pd = pytest.importorskip("pandas")
    scope = {}
    exec(compile(STRIP, "pnl-vega", "exec"), scope)                 # the item's own function, over a known table
    table = pd.DataFrame({"DESK": ["FX", "FX", "RATES", "RATES", "CREDIT"], "PNL_1D": [10.0, 30.0, -5.0, 7.0, 2.5]})
    strip = scope["render"](table, {"max_points": 400})
    return BAR, strip


def _translate(spec, rows):
    code = ("const C = Object.assign({}, ...%s.map((p) => require(p))); const t = C.fromVegaLite(%s, {rows: %s});"
            " const out = {t}; if (t.spec) { const layers = t.spec.layers || [t.spec]; out.built = layers.map((l) => { const s = C.normalizeSpec(l);"
            " const b = C.kindOf(s.kind).build(s, C.rowsOf(s.data), {theme: C.chartTheme({}), fmt: C.formatterFor(null), xfmt: C.formatterFor(null)});"
            " return {xAxis: b.option.xAxis, yAxis: b.option.yAxis, series: b.option.series.map((x) => ({type: x.type, data: x.data}))}; }); }"
            " process.stdout.write(JSON.stringify(out));") % (json.dumps(CHART), json.dumps(spec), json.dumps(rows))
    run = subprocess.run([NODE, "-e", code], capture_output=True, text=True, timeout=60)
    assert run.returncode == 0, run.stderr[-3000:]
    return json.loads(run.stdout)


@pytest.mark.skipif(NODE is None, reason="needs Node.js")
def test_the_two_shipped_specifications_draw_identically_through_the_translator():
    bar, strip = _shipped()
    rows = [{"DESK": "FX", "MTM": -3.0, "Trades": 2}, {"DESK": "RATES", "MTM": 5.0, "Trades": 3}, {"DESK": "CREDIT", "MTM": 1.5, "Trades": 1}]
    got = _translate(bar, rows)
    t = got["t"]
    assert t["refused"] is None and t["unsupported"] == []
    s = t["spec"]
    # the encodings: a bar per desk (x the category DESK, y the value MTM, the titles kept), sorted by the value descending (sort: -y),
    # red where MTM < 0 and blue elsewhere (the condition and the default value)
    assert (s["kind"], s["x"]["field"], s["x"]["type"], s["x"]["title"], s["y"]["field"], s["y"]["type"], s["y"]["title"]) == \
        ("bar", "DESK", "category", "Desk", "MTM", "value", "Net MTM")
    assert (s["sort"], s["tone"], s["colourWhen"]) == ("value desc", "link", [{"when": "datum.MTM < 0", "tone": "bad"}])
    assert s["data"]["rows"] == rows                                                            # the data: the wells' rows, unchanged
    b = got["built"][0]
    assert b["xAxis"]["data"] == ["RATES", "CREDIT", "FX"]                                     # what Vega drew: sorted by MTM descending
    assert [d["value"] if isinstance(d, dict) else d for d in b["series"][0]["data"]] == [5.0, 1.5, -3.0]

    got = _translate(strip, [])
    t = got["t"]
    assert t["refused"] is None and t["unsupported"] == []
    dots, ticks = t["spec"]["layers"]
    # the data: a dot for every trade and a tick at every desk's median, the rows the item returned
    assert dots["data"]["rows"] == strip["layer"][0]["data"]["values"] and ticks["data"]["rows"] == strip["layer"][1]["data"]["values"]
    assert sorted((r["desk"], r["median"]) for r in ticks["data"]["rows"]) == [("CREDIT", 2.5), ("FX", 20.0), ("RATES", 1.0)]
    # the encodings: x the quantitative P&L (and the median), y the nominal desk; circles and ticks, the ticks red
    assert (dots["kind"], dots["symbol"], dots["x"]["field"], dots["y"]["field"], dots["x"]["title"]) == ("scatter", "circle", "pnl1d", "desk", "One-day P&L")
    assert (ticks["kind"], ticks["symbol"], ticks["x"]["field"], ticks["y"]["field"], ticks["tone"]) == ("scatter", "tick-v", "median", "desk", "bad")
    built_dots = got["built"][0]
    assert built_dots["yAxis"]["data"] == ["CREDIT", "FX", "RATES"]                            # Vega-Lite's ascending order of a nominal axis
    assert len(built_dots["series"][0]["data"]) == 5


@pytest.mark.skipif(NODE is None, reason="needs Node.js")
def test_an_unsupported_feature_is_refused_in_words_with_the_alternative():
    got = _translate({"facet": {"row": {"field": "DESK"}}, "mark": "bar", "encoding": {"x": {"field": "DESK", "type": "nominal"}, "y": {"field": "MTM", "type": "quantitative"}}},
                     [{"DESK": "FX", "MTM": 1}])
    t = got["t"]
    assert t["spec"] is None and "built" not in got                                            # never drawn wrong: nothing is drawn
    assert t["unsupported"] == ["$.facet"]
    assert t["refused"].startswith("Not drawn: this Vega-Lite specification uses what drishti-chart does not draw")
    assert "$.facet: use small multiples: a BI chart's split well" in t["refused"]
    got = _translate({"mark": "text", "encoding": {"text": {"field": "DESK"}}}, [{"DESK": "FX"}])
    assert "$.encoding.text: use a table or card visual" in got["t"]["refused"] and "$.mark (text): use a BI visual of that kind" in got["t"]["refused"]


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
