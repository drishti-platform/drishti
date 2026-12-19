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


"""The trade blotter (/live/trade) over the in-memory live source, at a rate a Kafka topic can reach: 1,000 trade versions in about two seconds
write the grid at most four times a second, every row ends on its newest TRADE_VERSION, and the page logs no error. Kafka is not needed (optional
externals): the stand-in server pushes what a connector would; the blotter-on-Kafka wiring is a later item and finds this already guaranteed.
One server per lane's module (shared-test-servers rule: the fixtures of test_live_grid_browser)."""
import testenv  # noqa: E402 - a missing artefact fails in a drill, skips elsewhere (tools/testenv.py)
import time

import pytest

pytest.importorskip("playwright")

from test_live_grid_browser import browser, opened, stack  # noqa: E402,F401  (the module's one browser and one stand-in server)

ADAPTER = "document.querySelector('[data-live-host]').drishtiLiveAdapter.stats"


def test_a_thousand_trade_versions_in_two_seconds_write_the_blotter_at_most_four_times_a_second_and_end_on_the_newest(browser, stack):
    url, backend = stack
    pg = opened(browser, url)
    ids = sorted(backend.docs)[:20]
    before = pg.evaluate("() => %s.writes" % ADAPTER)
    t0 = time.monotonic()
    for i in range(1000):
        backend.tick(ids[i % len(ids)], PRICE=2000 + i)
        time.sleep(0.002)
    sent = time.monotonic() - t0
    newest = {t: backend.docs[t]["TRADE_VERSION"] for t in ids}
    pg.wait_for_function(
        "(want) => Object.entries(want).every(([id, v]) => { const r = document.querySelector(\"[data-key='\" + id + \"']\"); return r && r.innerText.split(/\\s+/).includes(String(v)); })",
        arg=newest, timeout=15000)
    seconds = time.monotonic() - t0
    writes = pg.evaluate("() => %s.writes" % ADAPTER) - before
    assert writes <= 4 * seconds + 2, f"{writes} grid writes in {seconds:.1f} s (sent in {sent:.1f} s): the redraw rule allows 4 a second"
    assert pg.evaluate("() => %s.upserts" % ADAPTER) >= 1
    assert not pg.errors, pg.errors


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
