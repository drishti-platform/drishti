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

"""The one "preparing" behaviour of the console (static/js/drishti_busy.js under Node): an engine still preparing the date asked (503 with
DRS-1024 from the server, ENG-5025 from an engine) is waited for with a calm note and asked again with a growing wait, up to a bound, then
the last answer goes back to the page (its words); any other answer goes back at once. Every page that asks risk routes fetches through
Drishti.Busy.fetch, so no page keeps its own copy (i9a product defect 6: the backtest and the reports showed a raw 503 and never asked
again)."""
import json
import re
import shutil
import subprocess
from pathlib import Path

import pytest

CONSOLE = Path(__file__).resolve().parents[1]
JS = CONSOLE / "web" / "static" / "js" / "drishti_busy.js"

pytestmark = pytest.mark.skipif(shutil.which("node") is None, reason="needs Node.js to run drishti_busy.js")

RUN = r"""
const fs = require('fs');
function node(tag) {
  return { tag: tag, children: [], attrs: {}, textContent: '', id: '', parentNode: null, className: '',
    setAttribute(k, v) { this.attrs[k] = v; }, appendChild(c) { c.parentNode = this; this.children.push(c); return c; },
    insertBefore(c) { c.parentNode = this; this.children.unshift(c); return c; },
    removeChild(c) { this.children = this.children.filter((x) => x !== c); c.parentNode = null; }, querySelector() { return null; } };
}
const body = node('body');
global.window = global;
global.document = { body: body, createElement: node, createTextNode: (t) => ({ textContent: t }),
  getElementById: (id) => body.children.find((c) => c.id === id) || null };
const waits = [];
global.setTimeout = (f, ms) => { waits.push(ms / 1000); f(); };
eval(fs.readFileSync(process.argv[1], 'utf8'));
const answers = JSON.parse(fs.readFileSync(0, 'utf8'));
let calls = 0;
const notes = [];
global.fetch = () => {
  const a = answers[Math.min(calls, answers.length - 1)];
  calls++;
  const note = document.getElementById('drishti-preparing');
  if (note) notes.push(note.children.map((c) => c.textContent).join(''));
  const r = { status: a.status, ok: a.status < 400, json: () => Promise.resolve(a.body) };
  r.clone = () => r;
  return Promise.resolve(r);
};
const B = window.Drishti.Busy;
B.fetch('/m/banking/api/var/backtesting', {}).then((r) => {
  process.stdout.write(JSON.stringify({ status: r.status, calls: calls, waits: waits, notes: notes,
    left: document.getElementById('drishti-preparing') !== null,
    kinds: ['DRS-1024', 'ENG-5025', 'DRS-9501', 'DRS-1001'].map((c) => { const p = B.problem({ code: c, detail: c + ' x' }); return p && [p.preparing, p.retryAfter]; }) }));
});
"""

PREPARING = {"status": 503, "body": {"code": "DRS-1024", "busy": True, "work": "preparing", "title": "Preparing 2026-09-30",
                                     "because": "building the book", "retryAfterSeconds": 2}}
ENGINE = {"status": 503, "body": {"code": "ENG-5025", "detail": "ENG-5025 preparing 2026-09-30: opening the date; ask again in a few seconds"}}
OK = {"status": 200, "body": {"zone": "green"}}


def run(answers: list) -> dict:
    out = subprocess.run(["node", "-e", RUN, str(JS)], input=json.dumps(answers), capture_output=True, text=True, timeout=60)
    assert out.returncode == 0, out.stderr
    return json.loads(out.stdout)


def test_a_preparing_answer_is_asked_again_with_a_growing_wait_and_a_calm_note():
    got = run([PREPARING, ENGINE, OK])
    assert got["status"] == 200 and got["calls"] == 3
    assert got["waits"] == [2, 3], "the server's Retry-After, half as long again the next time"
    assert all(n.startswith("Preparing") and "Asking again" in n for n in got["notes"]), got["notes"]
    assert not got["left"], "the note leaves with the answer"


def test_asking_again_is_bounded_then_the_page_gets_the_words():
    got = run([PREPARING])
    assert got["status"] == 503 and got["calls"] == 9, "eight times again, then the last answer"
    assert max(got["waits"]) == 15, "at most 15 s apart"


def test_a_busy_refusal_or_another_error_goes_back_at_once():
    assert run([{"status": 503, "body": {"code": "DRS-9501", "busy": True}}])["calls"] == 1
    assert run([{"status": 404, "body": {"code": "DRS-1001"}}])["calls"] == 1
    kinds = run([OK])["kinds"]
    assert kinds == [[True, 2], [True, 2], [False, 30], None]


def test_every_risk_page_fetches_through_the_one_helper():
    pages = CONSOLE / "plugins" / "banking" / "static" / "js"
    for name in ("drishti_var-backtesting.js", "drishti_var-reports.js", "drishti_simm.js", "drishti_frtb-sa.js", "drishti_var-explorer.js",
                 "drishti_exposure-explorer.js"):
        text = (pages / name).read_text(encoding="utf-8")
        assert "Drishti.Busy.fetch(" in text, name
        assert not re.search(r"(?<![.\w])fetch\(drishti_url\(\"/api/(var|exposure|simm|frtb)", text), name + " asks a risk route with a bare fetch"


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
