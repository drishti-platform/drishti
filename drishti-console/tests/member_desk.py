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


"""One neutral page for the framework's screen behaviour tests (refresh, the wire between panels, the layout grid, Outline): a desk over the
stock ``index-membership`` kind of the us-equities pack, made as a design on the lane's server (``POST /build/designs``), opened as
``/v/index-membership/SP500?design=<id>``. A click on a member fires ``open`` with its ticker: the member's financials open under the row
(a child read from the ``us-company`` record), and three panels beside it (the company, its facts, its revenue by year) fill from the same
record; until the first click they say what to do. No domain of an application is named here: the data is the public-data pack's.

The page the tests drive: panel ids ``members`` (the table), ``company``, ``facts``, ``history`` (listeners), ``financials`` (the child)."""
from __future__ import annotations

import pytest

from wb_live import post

KIND = "index-membership"
INDEX = "SP500"
PAGE = f"/v/{KIND}/{INDEX}"
WAITS = "Pick a member to see its company"

_PICKER = """  - use: row-picker@1
    with: { id: members, title: Members of the index, rows: $.ROWS, event: open, key: TICKER, key-label: Ticker, ref: SIC, a: NAME, a-label: Company,
            b: SECTOR, b-label: SIC division, amount: REVENUE, amount-label: "Revenue, latest FY", amount-fmt: compact, date: SINCE,
            date-label: Member since, empty: No members recorded, code: MEM }
    children:
      - place: expand-row
        source: { kind: us-company, id: "@parent.open.id" }
        waits: Pick a member to see its financials
        panels:
          - use: cashflow-ladder@1
            with: { id: financials, title: "Financials of ${@parent.open.id}", rows: $src.FINANCIALS, date: PERIOD_END, type: YEAR, amount: REVENUE,
                    amount-fmt: compact, currency: CURRENCY }
"""
_LISTENERS = """  - id: company
    kind: kv
    title: Company
    area: right
    source: { kind: us-company, id: "@members.open.id" }
    waits: Pick a member to see its company
    columns:
      - { label: Name, bind: $src.NAME }
      - { label: Exchange, bind: $src.EXCHANGE }
      - { label: Division, bind: $src.SECTOR }
      - { label: Fiscal year, bind: $src.FISCAL_YEAR }
  - id: facts
    kind: kv
    title: Latest year
    area: right
    source: { kind: us-company, id: "@members.open.id" }
    waits: Pick a member to see its company
    columns:
      - { label: Revenue, bind: $src.REVENUE, fmt: compact }
      - { label: Net income, bind: $src.NET_INCOME, fmt: compact, tone: sign }
  - id: history
    kind: hbar
    title: Revenue by fiscal year
    area: right
    source: { kind: us-company, id: "@members.open.id" }
    waits: Pick a member to see its company
    rows: $src.FINANCIALS
    label: YEAR
    value: REVENUE
    fmt: compact
"""


def desk_sutra(name: str = "qa-member-desk", refresh: int | None = None) -> str:
    """The desk as Sutra text; ``refresh`` seconds on the whole screen when given."""
    head = (f"rachana: 1.3\nsutra: {name}\nversion: 1\nlibraries: [core@1]\nmatch: {{ kind: {KIND}, priority: 1 }}\n"
            + (f"refresh: {refresh}\n" if refresh else "") + "title: { pill: Member desk, id: $.INDEX, with: $.NAME }\n"
            "strip:\n  - { label: Members, bind: $.MEMBERS, emphasis: true, fmt: amount0 }\n  - { label: Index, bind: $.NAME }\n"
            "panels:\n")
    return head + _PICKER + _LISTENERS


def make_design(pg, base: str, text: str, kind: str = KIND) -> str:
    """A design of ``text`` for the signed-in person; returns its id."""
    r = post(pg, base + "/build/designs", {"name": "", "kind": kind, "sutra": text})
    assert r["http"] == 201, r
    return r["id"]


def desk_url(base: str, design_id: str) -> str:
    return f"{base}{PAGE}?design={design_id}"


@pytest.fixture
def designs(browser, request):
    """Ids of the designs a test made (append to it); they are deleted when the test ends, so the person keeps no scratch designs."""
    ids: list[str] = []
    yield ids
    base = request.getfixturevalue("stack")
    pg = browser.new_page()
    try:
        pg.goto(str(base) + "/t")
        for i in ids:
            pg.request.delete(f"{base}/build/designs/{i}", headers={"Origin": str(base)})
    finally:
        pg.close()
