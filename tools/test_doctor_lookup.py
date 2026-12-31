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
"""The doctor's live-lookup lines: checked without fetching anything; --lookup-probe fetches one id, on request only."""
import sys
from pathlib import Path

TOOLS = Path(__file__).resolve().parent
if str(TOOLS) not in sys.path:
    sys.path.insert(0, str(TOOLS))
import doctor  # noqa: E402


class Fake:
    def __init__(self, answers, fail=None):
        self.answers, self.fail, self.calls = answers, fail, []

    def json(self, method, path, body=None, **kw):
        self.calls.append((method, path))
        if self.fail:
            raise self.fail
        return self.answers[(method, path)]


class Status(Exception):
    def __init__(self, status):
        super().__init__(f"HTTP {status}")
        self.status = status


def test_off_as_shipped_is_one_green_line_and_fetches_nothing():
    api = Fake({("GET", "/api/v1/lookup"): {"connectors": {}, "running": []}})
    out = doctor.lookup_check(api)
    assert [r["level"] for r in out] == ["ok"] and "is off" in out[0]["detail"]
    assert api.calls == [("GET", "/api/v1/lookup")]


def test_running_connector_lines_and_health():
    doc = {"running": ["news-lookup"], "connectors": {"news-lookup": {"health": "DEGRADED", "reasons": ["the quotes service is paused"],
           "checks": [{"name": "lookup function", "level": "fail", "detail": "news-and-markets/lookup@1 is off: compute is off"},
                      {"name": "lookup acknowledgement", "level": "ok", "detail": "given"}]}}}
    out = doctor.lookup_check(Fake({("GET", "/api/v1/lookup"): doc}))
    assert [(r["name"], r["level"]) for r in out] == [("lookup function", "fail"), ("lookup acknowledgement", "ok"), ("lookup health news-lookup", "warn")]
    assert "Live lookup" in out[0]["fix"]


def test_no_admin_token_or_old_server_is_not_a_failure():
    assert doctor.lookup_check(Fake({}, Status(403)))[0]["level"] == "ok"
    assert doctor.lookup_check(Fake({}, Status(404)))[0]["level"] == "ok"


def test_the_probe_posts_one_id():
    api = Fake({("POST", "/api/v1/lookup/quote/QUOTE-MSFT"): {"status": "ok", "fetched": True}})
    out = doctor.lookup_probe(api, "QUOTE-MSFT")
    assert out[0]["level"] == "ok" and "(fetched)" in out[0]["detail"]
    api = Fake({("POST", "/api/v1/lookup/news/NEWS-Bitcoin"): {"status": "failed", "fetched": True, "why": "HTTP 429"}})
    assert doctor.lookup_probe(api, "news/NEWS-Bitcoin")[0]["level"] == "fail"
    assert doctor.lookup_probe(Fake({}), "MSFT")[0]["level"] == "fail"


def test_the_probe_without_a_server_says_so(monkeypatch, tmp_path):
    monkeypatch.setattr(doctor, "probe", lambda port, timeout=1.5: ("free", ""))
    def none(_=None):
        raise RuntimeError("none")
    out = doctor.run({}, tmp_path, none, none, None, None, True, lookup_probe_id="QUOTE-MSFT")
    assert any(r["name"] == "lookup probe" and r["level"] == "fail" and "--server" in r["detail"] for r in out)


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
