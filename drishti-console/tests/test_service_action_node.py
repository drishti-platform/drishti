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

"""A painted ``host:`` effect on an action contract (drishti_app.js serviceAction through drishti_once.js), in Node over a tiny DOM: the
server's confirmation first (its words in the host's dialog, the page's own words marked as the page's), the confirmed submit only on the
person's Confirm, with the same inputs and the server's token, sent once; a value shown once never reaches the caller; a refusal, a person who
walks away and a compute contract each take their own path; a page that does not run contracts runs none; the host's file picker."""
import json
import shutil
import subprocess

import pytest

from conftest import CONSOLE

NODE = shutil.which("node")
MARKER = "Marker-Once-4k2"

SCRIPT = r"""
const vm = require('vm'), fs = require('fs');
function node(tag) {
  const n = { tagName: tag, children: [], attrs: {}, listeners: {}, parentNode: null, value: '', textContent: '', className: '', id: '', type: '', files: null,
    setAttribute(k, v) { this.attrs[k] = String(v); }, getAttribute(k) { return this.attrs[k] == null ? null : this.attrs[k]; },
    appendChild(c) { c.parentNode = this; this.children.push(c); return c; },
    removeChild(c) { this.children = this.children.filter(x => x !== c); c.parentNode = null; return c; },
    addEventListener(ev, f) { (this.listeners[ev] = this.listeners[ev] || []).push(f); },
    click() { (this.listeners.click || []).forEach(f => f({})); }, focus() {}, select() {} };
  return n;
}
const body = node('body');
const document = { body, createElement: node, querySelector: (q) => (q.indexOf('csrf') >= 0 ? { getAttribute: () => 'csrf-1' } : null), querySelectorAll() { return []; },
  addEventListener() {}, removeEventListener() {}, documentElement: { getAttribute() { return null; }, hasAttribute() { return false; }, setAttribute() {} } };
let answers = [], fetched = [], dialogs = [], choice = 'confirm';
const window = { document, location: { search: '', origin: 'http://h' }, history: { length: 1 }, addEventListener() {}, removeEventListener() {},
  drishti_url: (p) => '/base' + p, navigator: {},
  fetch: (url, o) => { fetched.push([url, JSON.parse(o.body)]); const a = answers.shift(); return Promise.resolve({ ok: a[0] < 400, status: a[0], json: () => Promise.resolve(a[1]) }); } };
window.parent = window;
window.Drishti = { keys: { register() {} }, elements: { load: () => Promise.resolve(), inputs_forms: { upgradeFields() {}, guardedAction: (o) => { dialogs.push(o); return Promise.resolve(choice ? { ok: true, action: choice } : { ok: false, why: 'cancelled' }); } } } };
const ctx = { window, document, URL, URLSearchParams, Promise, Object, JSON, Date, encodeURIComponent, console, localStorage: { getItem() { return null; }, setItem() {} },
  drishti_url: window.drishti_url, fetch: window.fetch, CustomEvent: function () {} };
ctx.globalThis = ctx;
vm.createContext(ctx);
vm.runInContext(fs.readFileSync(process.argv[2], 'utf8'), ctx);
vm.runInContext(fs.readFileSync(process.argv[3], 'utf8'), ctx);
const D = window.Drishti, M = process.argv[4];
const write = { do: 'host', action: 'kernel.tokens.issue', with: { name: 'ci' }, contract: { mode: 'write' } };
const reset = (a) => { answers = a; fetched = []; dialogs = []; };
(async () => {
  const out = {}, said = [];
  const hooks = D.hostOptions({ services: true, say: (w, t) => said.push([t, w]) });

  reset([[200, { ok: true, problems: [], confirm: 'Make a token', summary: 'Make the token ci for you', token: 't-1', expires: 120 }],
         [202, { action: 'kernel.tokens.issue', answer: { outcome: 'sent', problems: [] }, changes: [{ do: 'action', state: 'done', words: 'The token ci is made' }], once: { label: 'The token text', value: M } }]]);
  const done = await hooks.host.run(write, { panel: 'p' }, { pageConfirm: 'Only for the CI robot' });
  out.done = { r: done, fetched, dialog: dialogs[0], showing: D.once.showing(), leaked: JSON.stringify(done).indexOf(M) >= 0 };
  D.once.close();

  reset([[200, { ok: true, summary: 'Make the token ci for you', token: 't-2' }]]); choice = null;
  out.cancelled = { r: await hooks.host.run(write, {}), fetched };
  choice = 'confirm';

  reset([[422, { ok: false, problems: [{ field: 'name', message: 'A token named ci exists' }] }]]);
  out.confirmRefused = { r: await hooks.host.run(write, {}), fetched, dialogs: dialogs.length };

  reset([[200, { ok: true, summary: 'Make it', token: 't-3' }], [422, { code: 'ACT-422', answer: { outcome: 'refused', problems: [{ message: 'not allowed now' }] }, changes: [] }]]);
  out.submitRefused = await hooks.host.run(write, {});

  reset([[202, { answer: { outcome: 'sent', problems: [] }, changes: [{ do: 'action', state: 'done', output: { free: true } }] }]]);
  out.compute = { r: await hooks.host.run({ do: 'host', action: 'users.name-free', with: { username: 'x' }, contract: { mode: 'compute' } }, {}), fetched, dialogs: dialogs.length };

  reset([[200, { ok: true, summary: 'Load the file', token: 't-4' }], [202, { job: 'run-7', answer: { outcome: 'sent', problems: [] }, changes: [{ do: 'action', state: 'running', job: 'run-7' }] }]]);
  out.job = await hooks.host.run({ do: 'host', action: 'loads.run', with: { file: 'h1' }, contract: { mode: 'job' } }, {});

  reset([]);
  out.badName = { r: await hooks.host.run({ do: 'host', action: 'Not An Action', contract: { mode: 'write' } }, {}), fetched };
  const plain = D.hostOptions({});
  out.off = { r: plain.host.run(write, {}), fetched };
  out.said = said;

  const picking = D.pickFiles({ accept: ['.csv', 'text/plain'], multiple: 3 });
  const input = body.children.find(n => n.tagName === 'input');
  out.picker = { type: input.type, accept: input.accept, multiple: input.multiple, hidden: input.hidden };
  input.files = [{ name: 'a.csv' }, { name: 'b.csv' }];
  (input.listeners.change || []).forEach(f => f({}));
  out.picked = (await picking).map(f => f.name);
  out.pickerGone = body.children.filter(n => n.tagName === 'input').length;
  process.stdout.write(JSON.stringify(out));
})().catch(e => { process.stderr.write(String(e && e.stack || e)); process.exit(1); });
"""


@pytest.mark.skipif(NODE is None, reason="needs Node.js")
def test_a_painted_host_effect_is_confirmed_by_the_host_and_submitted_once_as_the_person(tmp_path):
    script = tmp_path / "service_action.js"
    script.write_text(SCRIPT, encoding="utf-8")
    js = CONSOLE / "web/static/js"
    run = subprocess.run([NODE, str(script), str(js / "drishti_app.js"), str(js / "drishti_once.js"), MARKER], capture_output=True, text=True, timeout=60)
    assert run.returncode == 0, run.stderr[-2000:]
    out = json.loads(run.stdout)

    d = out["done"]
    assert d["fetched"] == [["/base/api/genui/actions/kernel.tokens.issue/confirm", {"input": {"name": "ci"}}],
                            ["/base/api/genui/actions/kernel.tokens.issue", {"input": {"name": "ci"}, "confirmation": "t-1"}]]
    assert d["dialog"]["title"] == "Make the token ci for you", "the server's words first"
    assert d["dialog"]["preview"] == [{"id": "page", "text": "The page says: Only for the CI robot", "tone": "info"}], "the page's words, marked as the page's"
    assert d["dialog"]["reason"] == "none" and d["dialog"]["expiresAt"] > 0
    assert d["r"]["done"] is True and d["r"]["outcome"] == "sent" and d["r"]["words"] == "The token ci is made"
    assert d["showing"] is True and d["leaked"] is False, "the value shown once is the host's dialog's, never the caller's"

    assert out["cancelled"]["r"]["outcome"] == "cancelled" and len(out["cancelled"]["fetched"]) == 1, "no submit when the person walks away"
    cr = out["confirmRefused"]
    assert cr["r"]["outcome"] == "refused" and cr["dialogs"] == 0 and len(cr["fetched"]) == 1
    assert cr["r"]["problems"] == [{"field": "name", "message": "A token named ci exists"}]
    sr = out["submitRefused"]
    assert sr["outcome"] == "refused" and sr["answer"]["problems"] == [{"message": "not allowed now"}] and sr["words"] == "not allowed now"
    c = out["compute"]
    assert c["dialogs"] == 0 and c["fetched"] == [["/base/api/genui/actions/users.name-free", {"input": {"username": "x"}}]] and c["r"]["done"] is True
    assert out["job"]["done"] is True and out["job"]["job"] == "run-7"
    assert out["badName"]["r"]["outcome"] == "refused" and out["badName"]["fetched"] == []
    assert out["off"].get("r") is None and out["off"]["fetched"] == [], "a page that runs no contracts runs none"
    assert ["good", "The token ci is made"] in out["said"] and ["bad", "name: A token named ci exists"] in out["said"]
    assert out["picker"] == {"type": "file", "accept": ".csv,text/plain", "multiple": True, "hidden": True}
    assert out["picked"] == ["a.csv", "b.csv"] and out["pickerGone"] == 0


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
