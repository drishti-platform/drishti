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
"""Every "rows of records" result is a live result set (core/live_results.py): a FORM's result and the search page's come from the server's
live table of the search (GET /api/v1/rdp/searches), the same rows, columns and order as before, marked with the table so the grid's live mode can
follow it (ticking only when the kind has a live binding); a bare mnemonic (POS <GO>) opens the kind's own set a page at a time."""
from __future__ import annotations

import re

import pytest
from fastapi.testclient import TestClient

from conftest import CONSOLE
from form_backend import FormBackend

from core import live_results
from core.app import create_app
from core.config import load_settings


@pytest.fixture
def be():
    return FormBackend()


@pytest.fixture
def cl(be):
    app = create_app(load_settings(CONSOLE / "config"))
    app.state.backend = be
    with TestClient(app) as c:
        yield c


def host_spec(page):
    """The declaration the records grid's host carries (data-spec), as the grid reads it."""
    import html as h
    import json
    return json.loads(h.unescape(re.search(r'data-records[^>]*data-spec="([^"]*)"', page).group(1)))


def record(be, name):
    """Keeps the first argument of each call of the backend's ``name`` and lets the call through."""
    seen = []
    real = getattr(be, name)

    async def wrapped(*a, **k):
        seen.append(a[0] if a else None)
        return await real(*a, **k)
    setattr(be, name, wrapped)
    return seen


def test_a_forms_result_comes_from_the_live_set_with_the_same_rows_and_columns(cl, be):
    asked = record(be, "live_query")
    page = cl.get("/form/trading", params=[("kind", "trade"), ("run", "1"), ("op.counterparty.name", "contains"), ("v.counterparty.name", "Meridian"),
                                           ("order", "mtm"), ("desc", "1"), ("limit", "50")]).text
    assert asked and asked[-1].startswith("TRD where") and asked[-1].endswith("limit 50")     # the compiled command, through the engine
    assert "<b>2</b> of 36 trades match" in page and "<table" not in page.split('data-panel="results"')[1].split("</section>")[0]   # no table of its own: the grid draws the rows
    spec = host_spec(page)
    assert [c["field"] for c in spec["columns"]][:1] == ["__id"] and spec["kind"] == "trade" and spec["editable"] is False
    assert 'data-live-set="q-stand-in"' in page and 'data-live="off"' in page and "data-live-badge" not in page   # static: no live binding


def test_a_form_over_a_kind_with_a_live_binding_ticks(cl, be):
    be.live_kinds = ("trade",)
    page = cl.get("/form/trading", params=[("kind", "trade"), ("run", "1"), ("op.counterparty.name", "contains"), ("v.counterparty.name", "Meridian")]).text
    assert 'data-live="on"' in page and "data-live-badge" in page


def test_the_search_page_reads_the_live_set_and_a_comparison_stays_a_comparison(cl, be):
    asked = record(be, "live_query")
    page = cl.get("/s", params={"q": "TRD where mtm > 1m"}).text
    assert asked and asked[-1].startswith("TRD where mtm > 1m") and "data-live-set=" in page
    compared = []

    async def compare(q, from_, to, ident=None):
        compared.append(q)
        return {**(await be.search(q, ident)), "rows": []}
    be.search_compare = compare
    cl.get("/s", params={"q": "TRD where mtm > 1m", "vs": "2026-09-29"})
    assert compared and len(asked) == 1                                                       # vs= is the search's own comparison


def test_a_bare_mnemonic_opens_the_kinds_own_set_a_page_at_a_time(cl, be):
    page = cl.get("/s", params={"q": "TRD"}).text
    backend = be
    assert backend.kind_pages[-1][:2] == ("TRD", 0)
    assert 'data-live-set="kind-' in page and "data-pager" in page and 'data-drishti-offset' not in page.split("data-records")[1].split(">")[0]
    total = int(re.search(r'data-live-total="(\d+)"', page).group(1))      # the one count is the grid's, from the set's total
    if total > backend.kind_pages[-1][2]:
        assert 'rel="next"' in page


def test_values_and_cells_are_shaped_in_one_place():
    answer = {"table": "q-1", "query": {"sort": [{"col": "id"}]}, "live": True, "search": {"kind": "trade", "columns": ["$.a.b", "$.legs", "$.n"]},
              "page": {"columns": [{"name": "id"}, {"name": "a"}, {"name": "legs"}, {"name": "n"}], "values": [["T1", {"b": "x"}, [1, 2, 3], -1234.5]],
                       "total": 1}}
    data = live_results.as_search(answer)
    assert data["rows"] == [{"ref": {"kind": "trade", "id": "T1"}, "title": "T1", "values": {"$.a.b": "x", "$.legs": 3, "$.n": -1234.5}}]
    assert data["live"] == {"table": "q-1", "query": {"sort": [{"col": "id"}]}, "key": ["id"], "live": True, "total": 1}
    assert live_results.table_rows(data)[0]["cells"] == [("x", False), ("3", True), ("−1,234.5", True)]
    spec = live_results.grid_spec(data)
    assert spec["table"] == "q-1" and spec["query"] == {"sort": [{"col": "id"}]} and spec["key"] == ["id"]


def test_a_forms_rows_keep_the_searchs_title_and_a_bare_mnemonic_its_as_of_notices():
    answer = {"table": "q-1", "query": {}, "live": True, "search": {"kind": "trade", "columns": ["$.n"]},
              "page": {"columns": [{"name": "id"}, {"name": "_title"}, {"name": "n"}], "values": [["T1", "Swap 5y EUR", 1], ["T2", None, 2]],
                       "total": 2}}
    rows = live_results.table_rows(live_results.as_search(answer))
    assert [r["title"] for r in rows] == ["Swap 5y EUR", "T2"]
    assert live_results.titled(rows)
    notices = [{"connector": "trade-endur", "asked": "2026-11-20", "answered": "2026-11-19"}]
    kind = {"table": "kind-trade", "schema": {"title": "TRD", "key": ["id"], "columns": [{"name": "id"}]},
            "page": {"columns": [{"name": "id"}], "values": [["T1"]], "total": 1}, "asOfNotices": notices}
    assert live_results.kind_page(kind)["asOfNotices"] == notices


def test_a_tables_schema_is_the_grids_declaration_with_its_write_rules():
    schema = {"name": "trade", "title": "Trade blotter", "key": ["TRADE_ID"], "rowVersion": "TRADE_VERSION", "profile": {"kind": "trade", "links": [{"label": "VaR", "href": "/var"}]},
              "tray": True, "columns": [{"name": "TRADE_ID", "type": "string"}, {"name": "PRICE", "type": "number", "fmt": "price4", "label": "Price"}],
              "view": {"sort": [{"col": "PRICE", "dir": "desc"}], "subtotals": ["PRICE"]},
              "write": {"columns": {"PRICE": {"type": "number", "min": 0}}, "reason": "optional"}}
    spec = live_results.table_spec("trade", schema)
    assert [c["type"] for c in spec["columns"]] == ["id", "number"] and spec["columns"][1]["format"] == "price4"
    assert spec["kind"] == "trade" and spec["key"] == ["TRADE_ID"] and spec["version"] == "TRADE_VERSION" and spec["tray"] is True
    assert spec["sort"] == {"field": "PRICE", "descending": True} and spec["links"][0]["href"] == "/var"
    assert spec["editable"] is True and spec["fields"] == [{"id": "PRICE", "bind": "PRICE", "label": "Price", "type": "number", "min": 0}]
    assert live_results.table_spec("trade", {**schema, "write": None})["editable"] is False


def test_a_column_that_only_repeats_the_key_is_not_drawn_twice_and_the_set_names_its_noun():
    rows = [{"ref": {"kind": "trade", "id": f"MX-{i}"}, "title": f"MX-{i}", "values": {"TRADE_ID": f"MX-{i}", "NOTIONAL": 100 + i}} for i in range(3)]
    spec = live_results.grid_spec({"kind": "trade", "mnemonic": "TRD", "columns": ["TRADE_ID", "NOTIONAL"], "labels": {}, "rows": rows})
    assert [c["field"] for c in spec["columns"]] == ["__id", "NOTIONAL"] and spec["noun"] == "trades"
    assert live_results.grid_spec({"kind": "counterparty", "columns": [], "rows": []})["noun"] == "counterparties"


def test_a_column_nothing_on_the_page_holds_is_not_drawn():
    rows = [{"ref": {"kind": "news", "id": f"NEWS-{i}"}, "title": f"NEWS-{i}", "values": {"ENTITY": "rates", "SNAPSHOT": None}} for i in range(3)]
    spec = live_results.grid_spec({"kind": "news", "mnemonic": "NEWS", "columns": ["ENTITY", "SNAPSHOT"], "labels": {}, "rows": rows})
    assert [c["field"] for c in spec["columns"]] == ["__id", "ENTITY"]


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
