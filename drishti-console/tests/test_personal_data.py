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
"""Personal data on a board (core/personal_data.py, routes of the Rupaka console part; docs/guides/DATA_GUIDE.md "Declared tables"; i10b u1): a report that reads personal:<name> carries
a mark for the person whose table it is and, for anyone else, a refusal in words (the server resolves a personal id in the reader's own catalogue alone, so to another person it is
simply unknown); the refused page draws no report and asks for no numbers; a report that reads no personal table is untouched and costs no extra call."""
import asyncio

import pytest
import rupaka_assets as RA  # noqa: E402
from fastapi.testclient import TestClient

from rupaka_backend import REPORT, REPORT_ID, BiBackend
from conftest import CONSOLE
from core import personal_data
from core.app import create_app
from core.config import load_settings

BOARD = dict(REPORT, report=dict(REPORT["report"], dataset="personal:sales"))


def test_the_names_are_found_in_a_report_as_text_or_as_json_once_each():
    assert personal_data.names_in('dataset: personal:sales\nx: personal:sales\ny: "personal:city_costs.v2"') == ["sales", "city_costs.v2"]
    assert personal_data.names_in({"report": {"dataset": "personal:a-b", "pages": [{"visuals": [{"dataset": "personal:c"}]}]}}) == ["a-b", "c"]
    assert personal_data.names_in("a table called personal data, or personal: nothing") == [] and personal_data.names_in(None) == []


def test_the_owner_gets_a_mark_and_anyone_else_a_refusal_that_names_the_table_and_says_what_to_do():
    own = personal_data.judge(["sales"], {"sales"})
    assert not own["refused"] and "your own table (personal:sales)" in own["words"] and "Only you" in own["words"]
    other = personal_data.judge(["sales", "mine"], {"mine"})
    assert other["refused"] and other["other"] == ["sales"] and other["own"] == ["mine"]
    for part in ("personal data (personal:sales)", "not in your tables", "private to the person who declared it", "declare it again in My data", "publish it as a shared table"):
        assert part in other["words"], part
    assert personal_data.judge([], set()) == {}


def test_a_report_with_no_personal_table_makes_no_call_for_the_viewers_tables():
    calls = []

    class Backend:
        async def _send(self, *a, **k):
            calls.append(a)
            return {"tables": []}

    assert asyncio.run(personal_data.notice(Backend(), None, {"report": {"dataset": "trades-basic"}})) == {}
    assert not calls
    assert asyncio.run(personal_data.notice(Backend(), None, BOARD))["refused"] and calls                    # tables the viewer holds: none


class Server(BiBackend):
    """The server as one person asks it: ``holds`` is the personal tables of the person asking; the report names personal:sales."""

    def __init__(self, holds, report=BOARD):
        super().__init__()
        self.holds, self.report, self.queries = holds, report, 0

    async def bi(self, method, path, ident, body=None, **params):
        if path.startswith("/reports/") and method == "GET" and not path.endswith(("/query", "/catalogue")):
            return self.report
        if path.endswith("/query"):
            self.queries += 1
        return await super().bi(method, path, ident, body, **params)

    async def _send(self, method, path, ident=None, **kw):
        if method == "GET" and path == "/tables/external":
            return {"tables": [{"name": n, "scope": "personal"} for n in self.holds]}
        return await super()._send(method, path, ident, **kw)


def page(holds, report=BOARD):
    app = create_app(load_settings(CONSOLE / "config"))
    app.state.backend = Server(holds, report)
    return TestClient(app), app.state.backend


@pytest.mark.skipif(not RA.installed(), reason="needs the Rupaka console part installed in the console (APP_TEST_RUPAKA)")
def test_another_viewer_sees_the_refusal_in_words_and_no_report():
    client, server = page(holds=[])                                                      # the viewer holds no table of that name
    r = client.get("/bi/r/" + REPORT_ID)
    assert r.status_code == 200
    assert "data-personal-data" in r.text and "data-refused" in r.text and 'role="alert"' in r.text
    assert "Personal data: not shown to you" in r.text and "personal:sales" in r.text and "private to the person who declared it" in r.text
    assert "declare it again in My data" in r.text and 'href="/data/mine"' in r.text
    assert "data-personal-badge" not in r.text
    assert "data-report data-ready=\"\" hidden" in r.text and server.queries == 0         # nothing is drawn or asked
    assert "if (document.querySelector('[data-personal-data][data-refused]')) { return; }" in RA.asset("drishti_rupaka-report.js").read_text(encoding="utf-8")


@pytest.mark.skipif(not RA.installed(), reason="needs the Rupaka console part installed in the console (APP_TEST_RUPAKA)")
def test_the_owner_sees_the_mark_and_the_report():
    client, _ = page(holds=["sales"])
    r = client.get("/bi/r/" + REPORT_ID)
    assert "data-personal-badge" in r.text and "personal data" in r.text and "Only you can see its numbers" in r.text
    assert "data-refused" not in r.text and "data-report data-ready=\"\" hidden" not in r.text and 'role="status"' in r.text


@pytest.mark.skipif(not RA.installed(), reason="needs the Rupaka console part installed in the console (APP_TEST_RUPAKA)")
def test_a_report_with_no_personal_table_is_untouched():
    client, _ = page(holds=[], report=REPORT)
    r = client.get("/bi/r/" + REPORT_ID)
    assert r.status_code == 200 and "data-personal-data" not in r.text and "data-personal-badge" not in r.text


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
