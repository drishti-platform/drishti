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
"""Every mnemonic of every pack that is on opens as a bare ``<MNEMONIC> <GO>`` (a list, never a DRS error), the kinds the demo holds data for
show rows, and one record of each opens; ``/forms`` lists every pack of every module that is on and each pack's FORM page opens. A real
server with the All distribution (the default) over the shared lake, the console in front of it (the lane's common server); no browser."""
from __future__ import annotations

import html
import json
import os
import re
import urllib.error
import urllib.request
from urllib.parse import quote

import pytest

from wb_live import lane_stack


@pytest.fixture(scope="module")
def live_console(tmp_path_factory):
    """The lane's common server S1 (tools/lane_profile.py ``auth``: every module of the default distribution over the ONE shared lake, sign-in
    on) and its console; this process a token client of it as its worker's user (wb_live._LaneAuth on every urllib call)."""
    yield lane_stack(tmp_path_factory)

#: kinds computed or kept on request, not loaded as demo data: their list may be empty on the demo (they must still open)
MAY_BE_EMPTY = {"var-result", "var-official", "stress-scenario-pnl", "system-basket", "position"}
#: kinds the VaR engine computes from its inputs: on a server with no VaR inputs (no demo lake) they refuse in words (DRS-1001, 404) rather
#: answer an empty list that looks true (VAR_GUIDE; the source router passes the refusal on): the words each refusal says
NO_INPUTS = {"POS": "no P&L vectors", "PORT": "no P&L vectors or scenario PVs"}
#: vector-heavy inputs never listed whole (their contract's list: requires): bare, the server refuses with 400 naming the fields to narrow by
NARROWED = {"SPV": "POSITION_ID", "PNLV": "POSITION_ID", "FXS": "CURRENCY", "XPATH": "TRADE_ID"}


def get(url: str):
    try:
        with urllib.request.urlopen(url, timeout=120) as r:
            return r.status, r.read().decode("utf-8", "replace")
    except urllib.error.HTTPError as e:
        return e.code, e.read().decode("utf-8", "replace")


def post(url: str, body: dict):
    req = urllib.request.Request(url, data=json.dumps(body).encode(), headers={"Content-Type": "application/json"}, method="POST")
    try:
        with urllib.request.urlopen(req, timeout=120) as r:
            return r.status, r.read().decode("utf-8", "replace")
    except urllib.error.HTTPError as e:
        return e.code, e.read().decode("utf-8", "replace")


def packs_on(server: str) -> list[dict]:
    status, body = get(server + "/api/v1/admin/packs")
    assert status == 200, body[:300]
    rows = json.loads(body)
    rows = rows if isinstance(rows, list) else rows.get("packs", [])
    return [p for p in rows if p.get("loaded") and p.get("enabled", True)]


def test_a_bare_mnemonic_opens_a_list_and_a_known_id_its_record(live_console):
    words = {w: p["name"] for p in packs_on(live_console.server) for w in p.get("mnemonics") or []}
    assert {"POS", "NSET", "PORT", "TRD"} <= set(words), sorted(words)
    failed, empty = [], []
    for w in sorted(words):
        status, body = get(f"{live_console.server}/api/v1/rdp/kinds/{quote(w)}")
        if w in NO_INPUTS and not os.environ.get("DRISHTI_DEMO_LAKE") and status in (404, 503):
            if NO_INPUTS[w] not in body:                   # no VaR inputs on this server: the table's source refuses, in words, when the table is opened
                failed.append(f"{w}: refused, but not in the words {NO_INPUTS[w]!r}: {status} {body[:160]}")
            continue
        if status != 200:
            failed.append(f"{w}: no table: {status} {body[:160]}")
            continue
        table = json.loads(body)["table"]
        schema = json.loads(get(f"{live_console.server}/api/v1/rdp/tables/{quote(table)}")[1])
        status, body = post(f"{live_console.server}/api/v1/rdp/tables/{quote(table)}/query", {"limit": 5})
        if w in NARROWED:                                  # never a scan: refused in words that name a field to give
            if status != 422 or NARROWED[w] not in body:
                failed.append(f"{w}: listed whole, not refused naming {NARROWED[w]}: {status} {body[:160]}")
            continue
        if w in NO_INPUTS and not os.environ.get("DRISHTI_DEMO_LAKE") and status in (404, 503):
            continue                                       # no VaR inputs on this server: its source refuses, so the table cannot be read
        if status != 200:
            failed.append(f"{w}: {status} {body[:160]}")
            continue
        page = json.loads(body)
        kind = (schema.get("profile") or {}).get("kind")
        if page.get("total", 0) == 0 and kind not in MAY_BE_EMPTY:
            empty.append(f"{w} ({kind})")
            continue
        cols = [c["name"] if isinstance(c, dict) else c for c in page.get("columns") or []]
        key = (schema.get("key") or ["id"])[0]
        if page.get("values") and key in cols:
            rid = page["values"][0][cols.index(key)]
            st, rec = post(f"{live_console.server}/api/v1/rdp/tables/{quote(table)}/query",
                           {"filter": {"op": "==", "args": [{"col": key}, {"lit": rid}]}})
            if st != 200 or not json.loads(rec).get("values"):
                failed.append(f"{w}: the record {rid} did not open: {st} {rec[:160]}")
    assert not failed, "\n".join(failed)
    if os.environ.get("DRISHTI_DEMO_LAKE"):                # no lake built: every mnemonic still opened; with one, each kind with data shows it
        assert not empty, "mnemonics whose demo data is empty: " + ", ".join(empty)


def test_forms_lists_every_pack_of_every_module_that_is_on_and_each_form_opens(live_console):
    on = {p["name"] for p in packs_on(live_console.server)}
    status, index = get(str(live_console) + "/forms")
    assert status == 200
    listed = set(re.findall(r'href="/form/([^"?/#]+)', html.unescape(index)))
    for must in ("core", "market-risk", "trading"):
        assert must in on and must in listed, f"/forms does not list {must}: {sorted(listed)}"
    assert listed <= on
    for name in sorted(listed):
        st, _ = get(f"{live_console}/form/{quote(name)}")
        assert st == 200, f"the form page of {name}: {st}"


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['module', 'module_banking']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
