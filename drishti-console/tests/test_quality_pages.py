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


"""Data quality and the Issues inbox in the console (routes/quality_routes.py, DATA_QUALITY.md section 6): the pages are drawn from the
server's quality and issues answers only, a hold shows its banner and Release, the hidden keys stay hidden, and every action is passed to
the server as the signed-in person with the server's refusal returned in its words."""
from core.backend import BackendError

STATE = {"kind": "trade", "date": "2026-12-24", "state": "held", "warn": 1, "fail": 1, "notRun": 1, "pass": 1, "runAt": "2026-12-24T11:12:00Z",
         "held": True, "fourEyes": True, "holds": []}
HOLD = {"id": "H-1", "kind": "trade", "date": "2026-12-24", "rule": "trade id unique", "runId": "R-9", "reason": "214 keys seen more than once",
        "placedBy": "rule", "placedAt": "2026-12-24T11:12:00Z", "state": "held", "releasedBy": None, "releasedAt": None, "releaseReason": None}
RULES = {"kind": "trade", "owner": "ops", "problems": [], "rules": [
    {"name": "trade id unique", "rule": "unique", "onFail": "hold", "fields": ["TRADE_ID"], "implied": False, "words": "TRADE_ID is unique"},
    {"name": "desk is known", "rule": "link", "onFail": "warn", "fields": ["DESK"], "implied": False, "words": "DESK is a desk"},
    {"name": "currency is ISO", "rule": "pattern", "onFail": "warn", "fields": ["CCY"], "implied": True, "words": "CCY matches [A-Z]{3}"}]}


def _result(rule, state, failing, date="2026-12-24", keys=(), hidden=False, at="2026-12-24T11:12:00Z"):
    return {"runId": "R-9", "date": date, "loadId": "L-1", "rule": rule, "ruleKind": "unique", "onFail": "hold", "state": state, "checked": 10,
            "failing": failing, "value": failing, "limit": "0", "words": f"{failing} failing", "fields": ["TRADE_ID"], "sampleKeys": list(keys),
            "keysHidden": hidden, "source": "load", "at": at}


def _install(backend, calls, refuse=None):
    async def state(kind, date, ident):
        return dict(STATE, holds=[HOLD])

    async def rules(kind, ident):
        return RULES

    async def results(kind, ident, date="", start="", end="", limit=500):
        calls.append(("results", kind, date, start, end))
        if date:
            return {"results": [_result("trade id unique", "fail", 214, keys=["T-1", "T-2"]), _result("desk is known", "warn", 12, hidden=True),
                                _result("var-intake", "warn", 3)]}
        return {"results": [_result("trade id unique", "pass", 0, date="2026-12-23"), _result("trade id unique", "fail", 214)]}

    async def holds(kind, date, ident, active=True):
        calls.append(("holds", kind, date, active))
        return {"holds": [HOLD]}

    async def act(*a):
        calls.append(a[:-1])
        if refuse:
            raise BackendError(409, refuse[0], refuse[1])
        return {"id": "I-1", "state": "acknowledged", "queued": True, **({"state": "releasing"} if a and a[0] == "H-1" else {})}

    backend.quality_state, backend.quality_rules, backend.quality_results, backend.quality_holds = state, rules, results, holds
    backend.quality_run = backend.quality_place = backend.quality_release = backend.issue_act = act


def test_the_page_draws_the_hold_banner_the_rules_and_the_trend(client, backend):
    calls = []
    _install(backend, calls)
    page = client.get("/quality?kind=trade&date=2026-12-24").text
    assert 'data-quality' in page and 'data-kind="trade"' in page and 'data-four-eyes="true"' in page
    assert 'data-dq-hold="H-1"' in page and 'data-dq-release="H-1"' in page and "214 keys seen more than once" in page
    assert "/static/js/drishti_quality.js" in page and "/static/css/drishti_quality.css" in page
    assert page.index('data-dq-rule="trade id unique"') < page.index('data-dq-rule="desk is known"') < page.index('data-dq-rule="currency is ISO"')
    assert 'data-dq-rule="var-intake"' in page                            # an engine's finding has a row though no rule declares it
    assert "T-1, T-2" in page and "not shown for your access" in page            # the keys the server sent, and the words when it hid them
    assert ("results", "trade", "", "2026-12-03", "2026-12-24") in calls  # the trend reads three weeks back
    assert 'aria-current="date"' in page and "✗" in page and "✓" in page


def test_without_a_kind_the_page_lists_the_holds_in_place(client, backend):
    calls = []
    _install(backend, calls)
    page = client.get("/quality").text
    assert "Data holds in place" in page and 'href="/quality?kind=trade&amp;date=2026-12-24"' in page
    assert client.get("/quality?kind=Bad Kind").status_code == 200       # a bad kind is no kind


def test_the_actions_go_to_the_server_and_its_refusal_comes_back(client, backend):
    calls = []
    _install(backend, calls)
    assert client.post("/quality/api/run", json={"kind": "trade", "date": "2026-12-24"}).json()["queued"] is True
    assert client.post("/quality/api/run", json={"kind": "trade", "date": "24/12/2026"}).status_code == 400
    assert client.post("/quality/api/holds", json={"kind": "trade", "date": "2026-12-24", "reason": ""}).status_code == 400
    assert client.post("/quality/api/holds", json={"kind": "trade", "date": "2026-12-24", "reason": "feed short"}).status_code == 200
    assert client.post("/quality/api/holds/H-1/release", json={}).status_code == 400
    assert client.post("/quality/api/holds/H-1/release", json={"reason": "checked"}).json()["state"] == "releasing"
    assert ("trade", "2026-12-24", "feed short") in calls and ("H-1", "checked") in calls
    _install(backend, calls, refuse=("DRS-4092", "the person who placed the hold cannot release it"))
    r = client.post("/quality/api/holds/H-1/release", json={"reason": "mine"})
    assert r.status_code == 409 and r.json()["code"] == "DRS-4092" and "cannot release" in r.json()["detail"]


def test_the_inbox_lists_overdue_first_and_acts_through_the_server(client, backend):
    calls = []
    _install(backend, calls)

    async def listed(ident, state="", kind="", mine=False, limit=200):
        calls.append(("list", state, kind, mine))
        return {"issues": [{"id": "I-2", "title": "Desk is known failed", "kind": "trade", "date": "2026-12-24", "severity": "warn", "state": "open",
                            "owner": None, "due": "2026-12-31", "overdue": False},
                           {"id": "I-1", "title": "Row count failed", "kind": "trade", "date": "2026-12-18", "severity": "hold", "state": "open",
                            "owner": "mira", "due": "2026-12-23", "overdue": True}]}

    async def one(id_, ident):
        return {"id": id_, "title": "t", "kind": "trade", "date": "2026-12-24", "state": "open", "openedAt": "2026-12-24T11:12:00Z",
                "thread": {"kind": "trade", "id": "issue:" + id_}}
    backend.issues_list, backend.issue = listed, one
    page = client.get("/issues").text
    assert 'data-issues' in page and page.index('data-iq-row="I-1"') < page.index('data-iq-row="I-2"') and "overdue" in page
    assert 'data-iq-drawer' in page and 'data-iq-act="waive"' in page and 'aria-current="page"' in page
    over = client.get("/issues?chip=overdue").text
    assert 'data-iq-row="I-1"' in over and 'data-iq-row="I-2"' not in over
    client.get("/issues?chip=mine&kind=trade")
    assert ("list", "live", "trade", True) in calls
    assert client.get("/issues/api/I-1").json()["openedAtLocal"]
    assert client.post("/issues/api/I-1/delete", json={}).status_code == 400
    assert client.post("/issues/api/I-1/assign", json={}).status_code == 400
    assert client.post("/issues/api/I-1/assign", json={"user": "raj"}).status_code == 200
    assert ("I-1", "assign", {"user": "raj"}) in calls


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]


def test_a_limited_reader_sees_states_and_words_but_no_count(client, backend):
    """The server sends a limited reader (a row rule on the kind, or a masked column of the rule) no count, figure, limit or key
    (countsHidden): the page draws each rule's state and the server's words, and writes no number of its own in their place."""
    calls = []
    _install(backend, calls)

    def hidden(rule, state):
        r = _result(rule, state, 0)
        r.update(checked=None, failing=None, value=None, limit=None, sampleKeys=[], keysHidden=True, countsHidden=True,
                 words="fails (hold) (your access covers part of the rows: no count is shown)")
        return r

    async def results(kind, ident, date="", start="", end="", limit=500):
        calls.append(("results", kind, date, start, end))
        return {"results": [hidden("trade id unique", "fail"), hidden("desk is known", "warn")]}

    backend.quality_results = results
    page = client.get("/quality?kind=trade&date=2026-12-24").text
    assert 'data-dq-rule="trade id unique"' in page and 'data-dq-rule="desk is known"' in page
    assert "no count is shown" in page
    assert "None" not in page and "null failing" not in page and "undefined" not in page
