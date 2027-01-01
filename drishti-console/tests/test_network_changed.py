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

"""The browser tests' one-reload rule for net::ERR_NETWORK_CHANGED, and the wait() that applies it."""
import pytest

from wb_live import open_ready, should_reload
import test_workbench_browser as wb


@pytest.mark.parametrize("network,reloaded,expected", [
    (["request failed: http://x/a.js (net::ERR_NETWORK_CHANGED)"], False, True),
    (["HTTP 500: http://x/a.js", "request failed: http://x/b (net::ERR_NETWORK_CHANGED)"], False, True),
    (["request failed: http://x/a.js (net::ERR_NETWORK_CHANGED)"], True, False),     # once only
    (["request failed: http://x/a.js (net::ERR_CONNECTION_REFUSED)"], False, False),  # another cause fails as before
    (["HTTP 404: http://x/a.js"], False, False),
    ([], False, False),
    (None, False, False),
])
def test_reload_only_once_and_only_for_a_changed_network(network, reloaded, expected):
    assert should_reload(network, reloaded) is expected


class FakePage:
    def __init__(self, network, ready_after_reload=True):
        self.network, self.reloads, self.ready, self.errors = network, 0, False, []
        self.ready_after_reload = ready_after_reload

    def evaluate(self, js):
        return self.ready if js == "ok" else {}

    def wait_for_timeout(self, ms):
        pass

    def reload(self):
        self.reloads += 1
        self.ready = self.ready_after_reload


def test_wait_reloads_once_after_a_network_change_and_then_succeeds():
    page = FakePage(["request failed: u (net::ERR_NETWORK_CHANGED)"])
    wb.wait(page, "ok", seconds=0.2)
    assert page.reloads == 1


def test_wait_does_not_reload_for_any_other_cause():
    page = FakePage(["HTTP 500: u"])
    with pytest.raises(AssertionError):
        wb.wait(page, "ok", seconds=0.2)
    assert page.reloads == 0


def test_wait_reloads_only_once_when_the_page_is_still_wrong():
    page = FakePage(["request failed: u (net::ERR_NETWORK_CHANGED)"], ready_after_reload=False)
    with pytest.raises(AssertionError):
        wb.wait(page, "ok", seconds=0.2)
    assert page.reloads == 1


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]


class Loading:
    """A page whose first load has a cancelled request (or another failure) and never shows the element; a reload shows it."""

    def __init__(self, failure):
        self.failure, self.reloads, self.url = failure, 0, "u"

    def on(self, _event, handler):
        self.handler = handler

    def goto(self, _url):
        self.handler(type("R", (), {"url": "u/a.js", "failure": self.failure})())

    def reload(self):
        self.reloads += 1

    def locator(self, _selector):
        page = self
        return type("L", (), {"first": type("F", (), {"is_visible": lambda self: page.reloads > 0})()})()

    def wait_for_timeout(self, _ms):
        pass


def test_opening_a_page_whose_script_was_cancelled_reloads_it_at_once():
    page = Loading("net::ERR_NETWORK_CHANGED")
    open_ready(page, "u", "#x", seconds=30)
    assert page.reloads == 1


def test_opening_a_page_that_fails_for_another_cause_does_not_reload():
    page = Loading("net::ERR_CONNECTION_REFUSED")
    with pytest.raises(AssertionError, match="CONNECTION_REFUSED"):
        open_ready(page, "u", "#x", seconds=0.05)
    assert page.reloads == 0


def test_a_reload_in_a_drill_run_is_recorded_in_its_flakes_log(tmp_path, monkeypatch):
    monkeypatch.setenv("DRILL_LIVE_FAILURES", str(tmp_path / "live-failures.log"))
    open_ready(Loading("net::ERR_NETWORK_CHANGED"), "http://u/x", "#x", seconds=30)
    said = (tmp_path / "flakes.log").read_text(encoding="utf-8")
    assert "reloaded once after ERR_NETWORK_CHANGED" in said and "test_a_reload_in_a_drill_run" in said and "http://u/x" in said
