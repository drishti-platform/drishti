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
"""The Pivot's Rows view in a real browser against the lane's real server (POST /api/v1/pivot/blocks behind the console's /api/pivot/blocks, the
core pack's counterparties as the lane's lake holds them: the newest day of data/testdata/core/counterparty up to the lane's business day, 24 rows): a group opens lazily with one request for its level, a sort is asked of the server (a group level is
sorted only by its dimension, childCount or a value column), select-all then two ticked rows reads "all except 2" with the rows not loaded counted,
a leaf block comes as Arrow and a group level as JSON, and a page that is told Arrow is not wanted gets the same rows as JSON."""
import gzip
import json
from collections import Counter
from urllib.parse import quote

import pytest

from test_workbench_browser import browser, wait  # noqa: F401 - fixtures and helpers
import lane_profile
from wb_live import ROOT, lane_stack

pytestmark = [pytest.mark.needs_jar, pytest.mark.needs_dmod]

SOURCE = "counterparty"


def _lake_rows() -> list:
    """The counterparties the lane's server reads: its lake is built from the core pack's test data, the newest day up to the lane's business day
    (not the pack's small sample file, which the lake does not hold)."""
    days = sorted(f for f in (ROOT / "data" / "testdata" / "core" / "counterparty").glob("counterparty.*.jsonl.gz")
                  if f.name.split(".")[1] <= lane_profile.AS_OF)
    with gzip.open(days[-1], "rt", encoding="utf-8") as fh:
        return [json.loads(line) for line in fh if line.strip()]


ROWS = _lake_rows()
SECTORS = sorted({r["SECTOR"] for r in ROWS})
BIG = Counter(r["SECTOR"] for r in ROWS).most_common(1)[0][0]            # the sector with the most counterparties
N_BIG = sum(1 for r in ROWS if r["SECTOR"] == BIG)


@pytest.fixture(scope="module")
def stack(tmp_path_factory):
    yield lane_stack(tmp_path_factory)


class Rows:
    """A pivot page with its Rows view open: the requests it made to /api/pivot/blocks and how each was answered."""

    def __init__(self, browser, stack, groups, json_only=False, full_below=None):
        self.pg = browser.new_page(viewport={"width": 1500, "height": 950})
        self.asked, self.kinds, self.errors = [], [], []
        pg = self.pg
        pg.on("pageerror", lambda e: self.errors.append(str(e)))
        pg.on("request", lambda r: self.asked.append(json.loads(r.post_data)) if r.url.endswith("/api/pivot/blocks") else None)
        pg.on("response", lambda r: self.kinds.append(r.headers.get("content-type", "").split(";")[0]) if r.url.endswith("/api/pivot/blocks") else None)
        if json_only:                                    # a client that does not take Arrow: the same request, Accept JSON only
            pg.route("**/api/pivot/blocks", lambda route: route.continue_(headers={**route.request.headers, "accept": "application/json"}))
        lay = quote(json.dumps({"rows": groups, "values": [{"measure": "count()", "as": "Rows"}, {"measure": "sum(NET_MTM)", "as": "Net"}]}))
        pg.goto(f"{stack}/pivot?source={SOURCE}&lay={lay}", wait_until="load")
        wait(pg, "!!(window.Drishti.PivotScreen && window.Drishti.PivotScreen.view())")
        if full_below is None:
            pg.click("[data-pv-rows-toggle]")
        else:                                            # every level asked of the server and sorted there (a small level is otherwise read whole and sorted here)
            pg.evaluate("(n) => window.Drishti.PivotRows.open({fullBelow: n})", full_below)
        wait(pg, "!!(window.Drishti.PivotRows && window.Drishti.PivotRows.gridApi())")
        self.ready()

    def ready(self):
        wait(self.pg, "(function(){var g=window.Drishti.PivotRows.gridApi();return g.model.rowCount()>0 && !!g.model.rowAt(0) && g.model.rowAt(0).kind!=='loading';})()")

    def js(self, expr):
        return self.pg.evaluate("(function(){var m=window.Drishti.PivotRows.gridApi().model, rm=m.rowModel; return " + expr + ";})()")

    def blocks(self, kind=None):
        return [b for b in self.asked if kind is None or (kind == "group") == (len(b.get("groupKeys", [])) < len(b.get("rowGroupCols", [])))]

    def close(self):
        self.pg.close()


def open_group(r, sector):
    """Opens a group of the first level through the model and waits for its rows; the index of its first row."""
    before = len(r.asked)
    r.pg.evaluate("(s) => window.Drishti.PivotRows.gridApi().model.rowModel.setExpanded([s], true)", sector)
    wait(r.pg, "window.Drishti.PivotRows.gridApi().model.rowCount() === %d" % (len(SECTORS) + N_BIG))
    r.ready()
    first = r.js("(function(){for (var i=0;i<m.rowCount();i++){var x=m.rowAt(i); if (x.kind==='group' && x.value===%s) {return i + 1;}} return -1;})()" % json.dumps(sector))
    wait(r.pg, "window.Drishti.PivotRows.gridApi().model.rowAt(%d).kind === 'leaf'" % first)
    return first, r.asked[before:]


def test_a_group_opens_lazily_with_one_request_for_its_level(browser, stack):
    r = Rows(browser, stack, ["SECTOR"])
    try:
        assert sorted(r.js(f"m.rowAt({i}).value") for i in range(len(SECTORS))) == SECTORS and r.js("m.rowCount()") == len(SECTORS)
        assert r.asked and all(b["groupKeys"] == [] and b["rowGroupCols"] == ["SECTOR"] for b in r.asked), "only the top level is asked until a group opens"
        first, opened = open_group(r, BIG)
        assert len(opened) == 1 and opened[0]["groupKeys"] == [BIG], opened          # one request: the rows of that sector
        assert r.js(f"m.rowAt({first}).kind") == "leaf" and r.js(f"m.rowAt({first}).row.SECTOR") == BIG
        assert not r.errors, r.errors
    finally:
        r.close()


def test_a_sort_is_asked_of_the_server_and_a_group_level_sorts_only_by_what_it_holds(browser, stack):
    r = Rows(browser, stack, ["SECTOR"], full_below=0)
    try:
        first, _ = open_group(r, BIG)
        before = len(r.asked)
        r.pg.evaluate("window.Drishti.PivotRows.gridApi().model.setSortModel([{colId: 'NAME', sort: 'desc'}])")
        wait(r.pg, "window.Drishti.PivotRows.gridApi().model.rowCount() === %d" % (len(SECTORS) + N_BIG))
        r.ready()
        again = r.asked[before:]
        leaf = [b for b in again if len(b["groupKeys"]) == 1]
        assert leaf and leaf[-1]["sortModel"] == [{"colId": "NAME", "sort": "desc"}], again
        assert all(not b["sortModel"] for b in again if not b["groupKeys"]), "a group level is not asked to sort by a column it does not hold"
        want = sorted((x["NAME"] for x in ROWS if x["SECTOR"] == BIG), reverse=True)
        wait(r.pg, "window.Drishti.PivotRows.gridApi().model.rowAt(%d).kind === 'leaf'" % first)
        assert [r.js(f"m.rowAt({first + i}).row.NAME") for i in range(N_BIG)] == want
        assert not r.errors, r.errors
    finally:
        r.close()


def test_a_small_level_is_read_whole_and_sorted_on_the_page(browser, stack):
    r = Rows(browser, stack, ["SECTOR"])
    try:
        first, _ = open_group(r, BIG)
        before = len(r.asked)
        r.pg.evaluate("window.Drishti.PivotRows.gridApi().model.setSortModel([{colId: 'NAME', sort: 'asc'}])")
        want = sorted(x["NAME"] for x in ROWS if x["SECTOR"] == BIG)
        wait(r.pg, "window.Drishti.PivotRows.gridApi().model.rowAt(%d).row && window.Drishti.PivotRows.gridApi().model.rowAt(%d).row.NAME === %s" % (first, first, json.dumps(want[0])))
        assert [r.js(f"m.rowAt({first + i}).row.NAME") for i in range(N_BIG)] == want
        assert [b for b in r.asked[before:] if b["groupKeys"]] == [], "the level was read whole: sorting it asks nothing of the server"
        assert not r.errors, r.errors
    finally:
        r.close()


def test_select_all_then_two_ticks_off_reads_all_except_two_with_the_unloaded_rows_counted(browser, stack):
    r = Rows(browser, stack, [])
    try:
        assert r.js("m.rowCount()") == len(ROWS)
        r.pg.check("[data-pvr-all]")
        wait(r.pg, "document.querySelector('[data-pvr-state]').textContent.indexOf('all') === 0")
        assert r.js("rm.selectionState().label") == "all" and r.pg.inner_text("[data-pvr-state]") == f"all ({len(ROWS)} rows)"
        ids = [r.js(f"m.rowAt({i}).id") for i in (1, 2)]
        for i in (1, 2):
            r.pg.evaluate(f"(function(){{var m=window.Drishti.PivotRows.gridApi().model; m.rowModel.setSelected(m.rowAt({i}).id, false);}})()")
        state = r.js("rm.selectionState()")
        assert state["label"] == "all except 2" and sorted(state["except"]) == sorted(ids) and state["count"] == len(ROWS) - 2
        assert r.pg.inner_text("[data-pvr-state]") == f"all except 2 ({len(ROWS) - 2} rows)"
        assert r.pg.is_enabled("[data-pvr-clear]") and r.pg.is_disabled("[data-pvr-hide]")      # an all-selection cannot name the rows to hide
        r.pg.uncheck("[data-pvr-all]")
        wait(r.pg, "window.Drishti.PivotRows.selection().label === 'none'")
        assert r.pg.inner_text("[data-pvr-state]").startswith("none")
        assert not r.errors, r.errors
    finally:
        r.close()


def test_ticked_rows_are_hidden_by_a_transaction_on_the_blocks_held(browser, stack):
    r = Rows(browser, stack, [])
    try:
        r.js("(rm.setSelected(m.rowAt(0).id, true), rm.setSelected(m.rowAt(1).id, true), 0)")
        assert r.pg.inner_text("[data-pvr-state]") == "2 selected" and r.pg.is_enabled("[data-pvr-hide]")
        r.pg.click("[data-pvr-hide]")
        wait(r.pg, "window.Drishti.PivotRows.gridApi().model.rowCount() === %d" % (len(ROWS) - 2))
        assert "2 rows hidden" in r.pg.inner_text("[data-pvr-wire]") and r.js("rm.selectionState().label") == "none"
        assert not r.errors, r.errors
    finally:
        r.close()


def test_a_leaf_block_comes_as_arrow_and_a_group_level_in_the_form_the_server_could_write(browser, stack):
    flat = Rows(browser, stack, [])
    try:
        assert "application/vnd.apache.arrow.stream" in flat.kinds and flat.pg.get_attribute("[data-pvr-grid]", "data-pvr-wire") == "arrow"
        assert flat.js("m.rowAt(0).row.SECTOR") in SECTORS                      # the row view over the Arrow columns reads like an object
    finally:
        flat.close()
    grouped = Rows(browser, stack, ["SECTOR"])
    try:                                                                         # Arrow where the level's table can be written, JSON where it carries members (ArrowAnswersTest)
        assert grouped.kinds and set(grouped.kinds) <= {"application/json", "application/vnd.apache.arrow.stream"}
        assert grouped.pg.get_attribute("[data-pvr-grid]", "data-pvr-wire") == ("arrow" if grouped.kinds[-1].endswith("arrow.stream") else "json")
        assert grouped.js("m.rowAt(0).count") >= 1 and grouped.js("m.rowCount()") == len(SECTORS)
    finally:
        grouped.close()


def test_a_client_that_does_not_take_arrow_gets_the_same_rows_as_json(browser, stack):
    arrow, plain = Rows(browser, stack, []), Rows(browser, stack, [], json_only=True)
    try:
        assert set(plain.kinds) == {"application/json"} and "application/vnd.apache.arrow.stream" in arrow.kinds
        assert plain.js("m.rowCount()") == arrow.js("m.rowCount()") == len(ROWS)
        for i in (0, 8, len(ROWS) - 1):
            for col in ("COUNTERPARTY_ID", "NET_MTM", "SECTOR"):
                assert plain.js(f"m.rowAt({i}).row.{col}") == arrow.js(f"m.rowAt({i}).row.{col}")
        assert not plain.errors and not arrow.errors
    finally:
        arrow.close()
        plain.close()


def test_a_filter_names_the_sources_columns_and_the_server_counts_what_passes(browser, stack):
    r = Rows(browser, stack, [], full_below=0)
    try:
        before = len(r.asked)
        r.pg.evaluate("window.Drishti.PivotRows.gridApi().model.setFilterModel({SECTOR: {type: 'text', op: 'equals', value: %s}})" % json.dumps(BIG))
        wait(r.pg, "window.Drishti.PivotRows.gridApi().model.rowCount() === %d" % N_BIG)
        sent = [b["filterModel"] for b in r.asked[before:] if b["filterModel"]]
        assert sent and set(sent[-1]) == {"SECTOR"}, "the filter model is keyed by the source's column names (BlockForm reads them as they are)"
        assert not r.errors, r.errors
    finally:
        r.close()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
