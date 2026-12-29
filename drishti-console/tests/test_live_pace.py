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
"""The live redraw rule on a live Sutra page: drishti_live.js draws strip patches through Drishti.pace (at most once per data-live-min,
always the newest value), while the control patches (deleted) are never held."""
import json
import shutil
import subprocess
from pathlib import Path

import pytest

from core import elements_pin

LIVE_JS = Path(__file__).resolve().parents[1] / "web" / "static" / "js" / "drishti_live.js"
KERNEL = elements_pin.ROOT / "elements" / "drishti-kernel" / "drishti_kernel.js"      # the vendored Elements of the pin (core/elements_pin.py), never a written version

# A DOM just big enough for drishti_live.js: one strip cell whose innerHTML writes are the draws, and the kernel's own Drishti.pace.
HARNESS = r"""
const pace = require(process.argv[3]).pace;          // the kernel first: it installs itself on a page that has a document
const writes = [];
const cell = { className: '', classList: { add() {}, remove() {} }, get offsetWidth() { return 0; }, set innerHTML(v) { writes.push(v); } };
const view = { dataset: {}, getAttribute: (k) => k === 'data-live-min' ? '250' : null, hasAttribute: () => false, classList: { add() {} },
  querySelector: () => null, insertBefore() {}, firstChild: null };
global.location = { reload() {} };
global.document = { addEventListener() {}, createElement: () => ({ setAttribute() {}, classList: { add() {} } }),
  querySelector: (s) => s === '[data-view]' ? view : null, querySelectorAll: (s) => s === '.strip-i dd' ? [cell] : [], getElementById: () => null };
let handlers = null;
global.window = { Drishti: { entityHref: () => '#', pace: pace, Channel: { subscribe: (ch, h) => { handlers = h; return () => {}; } } } };
require(process.argv[2]);
handlers.view({});
const frame = (n) => ({ seq: n, generation: 1, p99Ms: 1, patches: [{ op: 'strip', index: 0, cell: { text: String(n) } }] });
(async () => {
  const t0 = Date.now();
  for (let n = 1; n <= 100; n++) { handlers.frame(frame(n)); await new Promise((r) => setTimeout(r, 10)); }
  const window_ms = Date.now() - t0;
  await new Promise((r) => setTimeout(r, 700));
  console.log(JSON.stringify({ writes, window_ms }));
})();
"""


@pytest.mark.skipif(shutil.which("node") is None, reason="needs Node.js to run drishti_live.js")
def test_a_fast_live_view_draws_at_most_four_times_a_second_and_ends_on_the_newest_value(tmp_path):
    harness = tmp_path / "harness.js"
    harness.write_text(HARNESS)
    run = subprocess.run(["node", str(harness), str(LIVE_JS), str(KERNEL)], capture_output=True, text=True, timeout=60)
    assert run.returncode == 0, run.stderr
    out = json.loads(run.stdout.strip().splitlines()[-1])
    seen = [int(w) for w in out["writes"]]
    ceiling = -(-out["window_ms"] // 250) + 1                    # ceil(window / minMs) + 1
    assert 2 <= len(seen) <= ceiling, (len(seen), ceiling)
    assert seen[-1] == 100, "the last draw shows the newest value"
    assert seen == sorted(seen), "an older value is never drawn after a newer one"


def test_the_live_page_has_one_draw_path():
    """No second path: the page draws through Drishti.pace only (base.html always loads the kernel), never straight."""
    text = LIVE_JS.read_text(encoding="utf-8")
    assert "window.Drishti.pace(drawWaiting" in text
    assert "if (!window.Drishti.pace)" not in text and "draws as it always did" not in text
    hold = text[text.index("function hold(p)"):text.index("function onFrame")]
    assert hold.count("drawWaiting") == 1, "hold() hands the draw to the pacer and never calls it itself"


def test_the_renderer_hands_liveMinMs_to_the_painter_and_the_painter_paces_by_it():
    """A render option liveMinMs reaches the painter's paint options (unset: nothing changes), and the vendored painter's Patcher paces through
    Drishti.pace by it (the 100-frames-in-a-second case runs in drishti-elements tests/elements/views-stream.test.mjs)."""
    web = LIVE_JS.parents[1]            # web/static
    from core import render_dist

    screen = (web / "render" / render_dist.VERSION / "m" / "drishti_screen.js").read_text(encoding="utf-8")
    assert "liveMinMs: Number(o.liveMinMs) > 0 ? Number(o.liveMinMs) : undefined" in screen
    dts = (web / "render" / render_dist.VERSION / "drishti-render.d.ts").read_text(encoding="utf-8")
    assert "liveMinMs?: number" in dts
    patch = (KERNEL.parents[1] / "drishti-views-core" / "src" / "drishti_views-patch.js").read_text(encoding="utf-8")
    assert "options.liveMinMs" in patch and "pace(" in patch


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
