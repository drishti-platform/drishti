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

LIVE_JS = Path(__file__).resolve().parents[1] / "web" / "static" / "js" / "drishti_live.js"
KERNEL = Path(__file__).resolve().parents[2] / "vendor" / "drishti-elements" / "4.2.0" / "elements" / "drishti-kernel" / "drishti_kernel.js"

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


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
