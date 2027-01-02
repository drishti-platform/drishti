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


"""A value shown once (an action contract's ``once``): the console's edge forwards a service action's confirmation and submit as the person and
passes the server's answer back with its status, never cached (``Cache-Control: no-store``, ``Pragma: no-cache``) and never tried twice; the host
script (drishti_once.js, in Node over a tiny DOM) takes ``once`` out of the answer before anything else sees it, shows it in its own dialog with
Copy and "you won't see it again", and on Close, Escape or leaving the page clears the field and removes the dialog. Nothing is logged or stored."""
import json
import shutil
import subprocess

import pytest

from conftest import CONSOLE
from core.backend import BackendError

NODE = shutil.which("node")
MARKER = "Marker-Once-9q7"


@pytest.fixture(autouse=True)
def _fresh_switch(client):
    client.app.state.genui_switch = {}
    yield
    client.app.state.genui_switch = {}


def serve(backend, monkeypatch, calls, submit=None):
    async def send(method, path, ident=None, **kw):
        calls.append((method, path, kw.get("json"), ident, kw.get("with_status")))
        if path == "/genui/tables":
            return {"tables": [], "more": False}
        if path.endswith("/confirm"):
            return 200, {"ok": True, "words": "Make a token named ci", "confirmation": "c-1"}, {}
        if submit is not None:
            raise submit
        return 202, {"answer": {"outcome": "sent"}, "changes": [], "once": {"label": "The token's text", "value": MARKER}}, {}
    monkeypatch.setattr(backend, "_send", send, raising=False)


def test_confirm_and_submit_are_forwarded_as_the_person_and_never_cached(client, backend, monkeypatch):
    calls = []
    serve(backend, monkeypatch, calls)
    c = client.post("/api/genui/actions/kernel.tokens.issue/confirm", json={"input": {"name": "ci"}})
    assert c.status_code == 200 and c.json()["confirmation"] == "c-1"
    s = client.post("/api/genui/actions/kernel.tokens.issue", json={"input": {"name": "ci"}, "confirmation": "c-1"})
    assert s.status_code == 202
    assert s.json()["once"] == {"label": "The token's text", "value": MARKER}, "the edge passes the answer through; the host script takes once"
    for r in (c, s):
        assert r.headers["cache-control"] == "no-store" and r.headers["pragma"] == "no-cache"
    posts = [x for x in calls if x[0] == "POST"]
    assert [p[1] for p in posts] == ["/genui/actions/kernel.tokens.issue/confirm", "/genui/actions/kernel.tokens.issue"]
    assert all(p[3] is not None and p[4] for p in posts), "as the person, with the status kept"
    assert posts[1][2] == {"input": {"name": "ci"}, "confirmation": "c-1"}


def test_a_refusal_comes_back_with_its_status_and_words_and_is_not_cached(client, backend, monkeypatch):
    refused = BackendError(410, "ACT-410", "this confirmation was used")
    refused.extra = {"code": "ACT-410", "detail": "this confirmation was used", "problems": []}
    serve(backend, monkeypatch, [], submit=refused)
    r = client.post("/api/genui/actions/kernel.tokens.issue", json={"confirmation": "c-1"})
    assert r.status_code == 410 and r.json()["code"] == "ACT-410" and "once" not in r.json()
    assert r.headers["cache-control"] == "no-store" and r.headers["pragma"] == "no-cache"


def test_a_name_that_is_not_an_action_name_is_refused_before_any_server_call(client, backend, monkeypatch):
    calls = []
    serve(backend, monkeypatch, calls)
    for bad in ("kernel", "Kernel.tokens", "kernel..x", "kernel.tokens%2F..%2Fadmin"):
        assert client.post(f"/api/genui/actions/{bad}", json={}).status_code == 404, bad
    assert not [x for x in calls if x[0] == "POST"]


def test_every_page_loads_the_host_script():
    base = (CONSOLE / "web/templates/base.html").read_text(encoding="utf-8")
    assert "/static/js/drishti_once.js" in base
    assert ".dg-once" in (CONSOLE / "web/static/css/drishti_controls.css").read_text(encoding="utf-8")


SCRIPT = r"""
const vm = require('vm'), fs = require('fs');
function node(tag) {
  const n = { tagName: tag, children: [], attrs: {}, listeners: {}, parentNode: null, value: '', textContent: '', className: '', id: '', type: '', readOnly: false,
    setAttribute(k, v) { this.attrs[k] = String(v); }, getAttribute(k) { return this.attrs[k] == null ? null : this.attrs[k]; },
    appendChild(c) { c.parentNode = this; this.children.push(c); return c; },
    removeChild(c) { this.children = this.children.filter(x => x !== c); c.parentNode = null; return c; },
    addEventListener(ev, f) { (this.listeners[ev] = this.listeners[ev] || []).push(f); },
    removeEventListener(ev, f) { this.listeners[ev] = (this.listeners[ev] || []).filter(x => x !== f); },
    click() { (this.listeners.click || []).forEach(f => f({})); }, focus() { this.focused = true; }, select() { this.selected = true; } };
  return n;
}
function all(n, out) { out = out || []; out.push(n); n.children.forEach(c => all(c, out)); return out; }
function text(n) { return all(n).map(x => x.textContent + ' ' + x.value + ' ' + Object.values(x.attrs).join(' ')).join(' '); }
const winListeners = {}, docListeners = {}, logged = [], stored = [], fetched = [], copied = [];
const body = node('body');
const document = { body, createElement: node, querySelector: () => ({ getAttribute: () => 'csrf-1' }),
  addEventListener(ev, f) { (docListeners[ev] = docListeners[ev] || []).push(f); },
  removeEventListener(ev, f) { docListeners[ev] = (docListeners[ev] || []).filter(x => x !== f); } };
const storage = { getItem() { return null; }, setItem(k, v) { stored.push([k, v]); }, removeItem() {} };
const spy = new Proxy({}, { get: (t, k) => (...a) => logged.push([k, a.map(String).join(' ')]) });
const window = { document, navigator: { clipboard: { writeText: (v) => { copied.push(v); return Promise.resolve(); } } },
  addEventListener(ev, f) { (winListeners[ev] = winListeners[ev] || []).push(f); },
  removeEventListener(ev, f) { winListeners[ev] = (winListeners[ev] || []).filter(x => x !== f); },
  drishti_url: (p) => '/base' + p,
  fetch: (url, o) => { fetched.push([url, o.method, o.cache, o.headers['X-CSRF-Token'], JSON.parse(o.body)]);
    return Promise.resolve({ ok: true, status: 202, json: () => Promise.resolve({ answer: { outcome: 'sent' }, once: { label: 'The token\'s text', value: process.argv[3] } }) }); },
  localStorage: storage, sessionStorage: storage };
const ctx = { window, document, console: spy, Object, JSON, Promise, encodeURIComponent, localStorage: storage, sessionStorage: storage };
vm.createContext(ctx);
vm.runInContext(fs.readFileSync(process.argv[2], 'utf8'), ctx);
const O = window.Drishti.once, M = process.argv[3];
const fire = (ls, ev, e) => (ls[ev] || []).slice().forEach(f => f(e || {}));
(async () => {
  const out = {};
  const given = { answer: { outcome: 'sent' }, changes: [], once: { label: 'The token\'s text', value: M } };
  const s = O.strip(given);
  out.stripKeeps = 'once' in given; out.stripped = s.answer; out.strippedOnce = s.once;
  out.plain = O.take({ answer: { outcome: 'sent' } }); out.plainShowing = O.showing();
  out.badShape = O.take({ answer: {}, once: { label: 'x', value: 42 } }); out.badShowing = O.showing();
  const seen = O.take(given);
  out.seen = seen; out.seenHasMarker = JSON.stringify(seen).indexOf(M) >= 0;
  out.showing = O.showing();
  const dialog = body.children[0];
  out.role = dialog.attrs.role; out.modal = dialog.attrs['aria-modal'];
  const nodes = all(dialog);
  const field = nodes.find(n => n.tagName === 'input');
  out.field = { value: field.value === M, readOnly: field.readOnly, focused: !!field.focused, autocomplete: field.attrs.autocomplete };
  out.words = text(dialog);
  nodes.find(n => n.className === 'dg-once-copy').click();
  await Promise.resolve(); await Promise.resolve();
  out.copied = copied.slice(); out.said = nodes.find(n => n.className === 'dg-once-said').textContent;
  nodes.find(n => n.className === 'dg-once-close').click();
  out.afterClose = { showing: O.showing(), inBody: body.children.length, field: field.value, win: Object.values(winListeners).flat().length, keys: (docListeners.keydown || []).length };
  O.take(given); fire(winListeners, 'pagehide'); out.pagehide = [O.showing(), body.children.length];
  O.take(given); fire(winListeners, 'popstate'); out.popstate = O.showing();
  O.take(given); fire(winListeners, 'hashchange'); out.hashchange = O.showing();
  O.take(given); const keyed = body.children[0].listeners;
  fire(keyed, 'keydown', { key: 'Enter' }); out.enterKeeps = O.showing(); fire(keyed, 'keydown', { key: 'Escape' }); out.escape = O.showing();
  out.escapeLeft = (keyed.keydown || []).length;
  O.take(given); O.take(given); out.oneAtATime = body.children.length; O.close();
  const r = await O.submit('kernel.tokens.issue', { input: { name: 'ci' }, confirmation: 'c-1' });
  out.submit = { status: r.status, body: r.body, showing: O.showing(), fetched };
  O.close();
  out.logged = logged; out.stored = stored;
  process.stdout.write(JSON.stringify(out));
})();
"""


@pytest.mark.skipif(NODE is None, reason="needs Node.js")
def test_the_host_takes_once_out_shows_it_once_and_keeps_nothing(tmp_path):
    script = tmp_path / "once.js"
    script.write_text(SCRIPT, encoding="utf-8")
    run = subprocess.run([NODE, str(script), str(CONSOLE / "web/static/js/drishti_once.js"), MARKER], capture_output=True, text=True, timeout=60)
    assert run.returncode == 0, run.stderr[-2000:]
    out = json.loads(run.stdout)
    assert out["stripKeeps"] is True, "strip never changes the answer it is given"
    assert out["stripped"] == {"answer": {"outcome": "sent"}, "changes": []} and out["strippedOnce"]["value"] == MARKER
    assert out["plain"] == {"answer": {"outcome": "sent"}} and out["plainShowing"] is False
    assert out["badShape"] == {"answer": {}} and out["badShowing"] is False, "a once without a text value is taken out and not shown"
    assert out["seen"] == {"answer": {"outcome": "sent"}, "changes": []} and out["seenHasMarker"] is False
    assert out["showing"] is True and out["role"] == "dialog" and out["modal"] == "true"
    assert out["field"] == {"value": True, "readOnly": True, "focused": True, "autocomplete": "off"}
    assert "The token's text" in out["words"] and "you won't see it again" in out["words"] and "Copy" in out["words"] and "Close" in out["words"]
    assert out["copied"] == [MARKER] and out["said"] == "Copied."
    assert out["afterClose"] == {"showing": False, "inBody": 0, "field": "", "win": 0, "keys": 0}
    assert out["pagehide"] == [False, 0] and out["popstate"] is False and out["hashchange"] is False
    assert out["enterKeeps"] is True and out["escape"] is False and out["escapeLeft"] == 0      # Escape on the dialog closes it, and its key listener goes with it
    assert out["oneAtATime"] == 1
    sub = out["submit"]
    assert sub["status"] == 202 and sub["body"] == {"answer": {"outcome": "sent"}} and sub["showing"] is True
    assert sub["fetched"] == [["/base/api/genui/actions/kernel.tokens.issue", "POST", "no-store", "csrf-1", {"input": {"name": "ci"}, "confirmation": "c-1"}]]
    assert out["logged"] == [] and out["stored"] == [], "nothing logged, nothing stored"


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
