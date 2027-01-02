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
walks away, a compute contract and a job that changes nothing each take their own path; a page that does not run contracts runs none; and the
other hooks of an application page: a file streamed to its upload door, a run's confirmed cancel, the runs, the notices, a field's check."""
import json
import shutil
import subprocess

import pytest

from conftest import CONSOLE
from core.backend import BackendError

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
    removeEventListener(ev, f) { this.listeners[ev] = (this.listeners[ev] || []).filter(x => x !== f); },
    click() { (this.listeners.click || []).forEach(f => f({})); }, focus() {}, select() {} };
  return n;
}
const body = node('body');
const document = { body, createElement: node, querySelector: (q) => (q.indexOf('csrf') >= 0 ? { getAttribute: () => 'csrf-1' } : null), querySelectorAll() { return []; },
  addEventListener() {}, removeEventListener() {}, documentElement: { getAttribute() { return null; }, hasAttribute() { return false; }, setAttribute() {} } };
let answers = [], fetched = [], dialogs = [], choice = 'confirm';
const window = { document, location: { search: '', origin: 'http://h' }, history: { length: 1 }, addEventListener() {}, removeEventListener() {},
  drishti_url: (p) => '/base' + p, navigator: {},
  fetch: (url, o) => { fetched.push([url, o && o.body ? JSON.parse(o.body) : null, (o && o.method) || 'GET']); const a = answers.shift(); return Promise.resolve({ ok: a[0] < 400, status: a[0], json: () => Promise.resolve(a[1]) }); } };
window.parent = window;
window.Drishti = { keys: { register() {} }, elements: { load: () => Promise.resolve(), inputs_forms: { upgradeFields() {}, guardedAction: (o) => { dialogs.push(o); return Promise.resolve(choice ? { ok: true, action: choice } : { ok: false, why: 'cancelled' }); } } } };
let xhrs = [];
function XMLHttpRequest() { this.headers = {}; this.upload = {}; xhrs.push(this); }
XMLHttpRequest.prototype.open = function (m, u) { this.method = m; this.url = u; };
XMLHttpRequest.prototype.setRequestHeader = function (k, v) { this.headers[k] = v; };
XMLHttpRequest.prototype.send = function (b) { this.sent = b; };
XMLHttpRequest.prototype.abort = function () { this.aborted = true; this.onabort && this.onabort(); };
XMLHttpRequest.prototype.answer = function (status, body) { this.status = status; this.responseText = JSON.stringify(body); this.onload(); };
const ctx = { window, document, URL, URLSearchParams, Promise, Object, JSON, Date, encodeURIComponent, console, localStorage: { getItem() { return null; }, setItem() {} },
  drishti_url: window.drishti_url, fetch: window.fetch, CustomEvent: function () {}, XMLHttpRequest };
ctx.globalThis = ctx;
vm.createContext(ctx);
vm.runInContext(fs.readFileSync(process.argv[2], 'utf8'), ctx);
vm.runInContext(fs.readFileSync(process.argv[3], 'utf8'), ctx);
const D = window.Drishti, M = process.argv[4];
const write = { do: 'host', action: 'kernel.tokens.issue', with: { name: 'ci' }, contract: { mode: 'write' } };
const reset = (a) => { answers = a; fetched = []; dialogs = []; };
const plainHooks = () => D.hostOptions({});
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

  reset([[200, { id: 'limits.update-many', mode: 'write', input: [{ id: 'note', type: 'text' }, { id: 'changes', type: 'records', required: true }] }],
         [200, { ok: true, summary: 'Change 2 limits', token: 't-5' }], [202, { answer: { outcome: 'sent', problems: [] }, changes: [{ do: 'action', state: 'done' }] }]]);
  const recs = [{ key: 'L1', values: { LIMIT: 1 } }, { key: 'L2', values: { LIMIT: 2 } }];
  out.bulk = { r: await hooks.host.bulk({ action: 'limits.update-many', panel: 'limits', records: recs }), fetched, title: dialogs[0] && dialogs[0].title };
  reset([[200, { id: 'x.y', mode: 'write', input: [{ id: 'a', type: 'text' }] }]]);
  out.bulkNoRecords = { r: await hooks.host.bulk({ action: 'x.y', records: recs }), fetched };
  out.bulkOff = await plainHooks().host.bulk({ action: 'x.y', records: recs });

  reset([]);
  out.badName = { r: await hooks.host.run({ do: 'host', action: 'Not An Action', contract: { mode: 'write' } }, {}), fetched };
  const plain = D.hostOptions({});
  out.off = { r: plain.host.run(write, {}), fetched };
  out.said = said;

  reset([[202, { job: 'run-8', answer: { outcome: 'sent', problems: [] }, changes: [{ do: 'action', state: 'running', job: 'run-8' }] }]]);
  out.quietJob = { r: await hooks.host.run({ do: 'host', action: 'reports.build', with: {}, contract: { mode: 'job', changes: false } }, {}), fetched, dialogs: dialogs.length };

  const seen = [], stop = { aborted: false, listeners: [], addEventListener(n, f) { this.listeners.push(f); } };
  const going = hooks.host.upload({ action: 'loads.file', panel: 'load', field: 'file', file: { name: 'trades.jsonl.gz' }, progress: (l, t) => seen.push([l, t]), signal: stop });
  const x = xhrs[0];
  x.upload.onprogress({ loaded: 5, total: 10, lengthComputable: true });
  x.answer(201, { handle: 'h-1', name: 'trades.jsonl.gz', bytes: 10, mediaType: 'application/gzip', checks: [] });
  out.upload = { r: await going, method: x.method, url: x.url, headers: x.headers, sent: x.sent.name, seen };
  const refusedUp = hooks.host.upload({ action: 'loads.file', file: { name: 'x.exe' } });
  xhrs[1].answer(422, { code: 'ACT-415', detail: 'not a file this upload takes' });
  out.uploadRefused = await refusedUp;
  const stopped = hooks.host.upload({ action: 'loads.file', file: { name: 'a.gz' }, signal: stop });
  stop.listeners.forEach(f => f());
  out.uploadStopped = await stopped;
  out.uploadOff = await plainHooks().host.upload({ action: 'loads.file', file: { name: 'a.gz' } });

  reset([[200, { token: 'c-9', summary: 'Stop the load run-7' }], [200, { run: 'run-7', state: 'running', cancel: 'asked' }]]); choice = 'cancel-run';
  out.cancel = { r: await hooks.host.jobCancel({ panel: 'p', dataset: 'runs', run: 'run-7' }), fetched, title: dialogs[0] && dialogs[0].title };
  reset([[409, { code: 'ACT-409', detail: 'the run has ended' }]]);
  out.cancelRefused = await hooks.host.jobCancel({ run: 'run-7' });
  reset([[200, { token: 'c-10' }]]); choice = null;
  out.cancelWalked = { r: await hooks.host.jobCancel({ run: 'run-7' }), fetched };
  choice = 'confirm';
  reset([]);
  out.cancelBad = { r: await hooks.host.jobCancel({ run: '../x' }), fetched };

  reset([[200, { runs: [{ id: 'run-7', state: 'running' }], count: 1 }]]);
  out.runs = { r: await hooks.host.runs({ action: 'loads.run', state: 'running' }), fetched };

  hooks.host.notices(['loads.failed']);
  reset([[200, { rows: [{ id: 'n1', kind: 'loads.failed', title: 'A load failed', at: 'T', fields: '{"load":"L1"}' }, { id: 'n2', kind: 'other.kind', title: 'x', fields: '{}' }] }]]);
  out.notices = { r: await hooks.host.noticesNow(), fetched };

  reset([[202, { answer: { outcome: 'sent', problems: [] }, changes: [{ do: 'action', state: 'done', output: { ok: false, message: 'That name is taken' } }] }]]);
  out.check = { r: await hooks.host.fieldCheck({ action: 'users.name-free', with: { username: 'ana' } }), fetched, dialogs: dialogs.length };
  reset([[428, { code: 'ACT-428', detail: 'confirm users.rename first' }]]);
  out.checkWrite = { r: await hooks.host.fieldCheck({ action: 'users.rename', with: { username: 'ana' } }), fetched, dialogs: dialogs.length };

  const was = D.once;
  try { D.once = { submit() {} }; } catch (e) { /* strict code would throw */ }
  out.onceKept = D.once === was;
  process.stdout.write(JSON.stringify(out));
})().catch(e => { process.stderr.write(String(e && e.stack || e)); process.exit(1); });
"""


@pytest.fixture()
def _fresh_switch(client):
    client.app.state.genui_switch = {}
    yield
    client.app.state.genui_switch = {}


def test_an_action_is_described_as_the_server_offers_it_and_a_bad_name_is_refused_first(client, backend, monkeypatch, _fresh_switch):
    calls = []

    async def send(method, path, ident=None, **kw):
        calls.append((method, path, ident))
        if path == "/genui/tables":
            return {"tables": [], "more": False}
        if path == "/genui/actions/limits.update-many":
            got = {"id": "limits.update-many", "mode": "write", "input": [{"id": "changes", "type": "records", "required": True}]}
            return (200, got, {}) if kw.get("with_status") else got
        raise BackendError(404, "ACT-404", "no such action")
    monkeypatch.setattr(backend, "_send", send, raising=False)
    r = client.get("/api/genui/actions/limits.update-many")
    assert r.status_code == 200 and r.json()["input"][0] == {"id": "changes", "type": "records", "required": True}
    assert r.headers["cache-control"] == "no-store"
    assert [c[1] for c in calls if c[0] == "GET" and c[1].startswith("/genui/actions")] == ["/genui/actions/limits.update-many"]
    assert all(c[2] is not None for c in calls if c[1].startswith("/genui/actions")), "as the person"
    assert client.get("/api/genui/actions/kernel.nothing").status_code == 404
    n = len(calls)
    assert client.get("/api/genui/actions/Bad..Name").status_code == 404 and len([c for c in calls[n:] if c[1].startswith("/genui/actions")]) == 0


def _serve(monkeypatch, backend, answer):
    """The server as a stand-in: every call recorded (an upload's chunks read through), the GenUI switch on."""
    calls = []

    async def send(method, path, ident=None, **kw):
        if path == "/genui/tables":
            return {"tables": [], "more": False}
        content = kw.get("content")
        if content is not None and hasattr(content, "__aiter__"):
            kw = {**kw, "content": b"".join([c async for c in content])}
        calls.append((method, path, ident, kw))
        return answer(method, path, kw)
    monkeypatch.setattr(backend, "_send", send, raising=False)
    return calls


def test_a_file_is_streamed_to_the_upload_door_as_the_person_with_its_name_never_cached(client, backend, monkeypatch, _fresh_switch):
    calls = _serve(monkeypatch, backend, lambda m, p, kw: (201, {"handle": "h-1", "name": "t.gz", "bytes": 4, "mediaType": "application/gzip", "checks": []}, {}))
    r = client.post("/api/genui/actions/loads.file/upload?name=t.gz", content=b"abcd", headers={"Content-Type": "application/octet-stream"})
    assert r.status_code == 201 and r.json()["handle"] == "h-1" and r.headers["cache-control"] == "no-store"
    m, path, who, kw = calls[-1]
    assert (m, path) == ("POST", "/genui/actions/loads.file/upload") and who is not None
    assert kw["content"] == b"abcd" and kw["params"] == {"name": "t.gz"} and kw["headers"]["Content-Type"] == "application/octet-stream"
    n = len(calls)
    assert client.post("/api/genui/actions/loads.file/upload", json={"a": 1}).status_code == 415
    assert client.post("/api/genui/actions/Bad..Name/upload", content=b"x", headers={"Content-Type": "application/octet-stream"}).status_code == 404
    assert len(calls) == n, "a refused file never reaches the server"


def test_a_refused_upload_comes_back_as_the_server_said_it(client, backend, monkeypatch, _fresh_switch):
    def answer(m, p, kw):
        e = BackendError(413, "ACT-413", "the file is too large")
        raise e
    _serve(monkeypatch, backend, answer)
    r = client.post("/api/genui/actions/loads.file/upload?name=big.gz", content=b"x" * 10, headers={"Content-Type": "application/octet-stream"})
    assert r.status_code == 413 and r.json()["code"] == "ACT-413" and r.headers["cache-control"] == "no-store"


def test_the_runs_a_cancel_and_the_notices_go_to_the_server_as_the_person(client, backend, monkeypatch, _fresh_switch):
    def answer(m, p, kw):
        if p == "/genui/runs":
            return (200, {"runs": [{"id": "run-7", "state": "running"}], "count": 1}, {})
        if p.endswith("/cancel/confirm"):
            return (200, {"token": "c-1", "summary": "Stop run-7"}, {})
        if p.endswith("/cancel"):
            return (200, {"run": "run-7", "cancel": "asked"}, {})
        if p == "/genui/reads/kernel.notices":
            return (200, {"rows": [{"id": "n1", "kind": "loads.failed"}]}, {})
        raise BackendError(404, "ACT-404", "no such thing")
    calls = _serve(monkeypatch, backend, answer)
    r = client.get("/api/genui/runs?action=loads.run&state=running&limit=20")
    assert r.status_code == 200 and r.json()["count"] == 1 and r.headers["cache-control"] == "no-store"
    assert calls[-1][:2] == ("GET", "/genui/runs") and calls[-1][3]["params"] == {"action": "loads.run", "state": "running", "limit": "20"}
    n = len(calls)
    assert client.get("/api/genui/runs?state=sleeping").status_code == 400 and len(calls) == n
    assert client.post("/api/genui/runs/run-7/cancel/confirm", json={}).json()["token"] == "c-1"
    assert calls[-1][:2] == ("POST", "/genui/runs/run-7/cancel/confirm")
    assert client.post("/api/genui/runs/run-7/cancel", json={"confirmation": "c-1", "extra": "dropped"}).status_code == 200
    assert calls[-1][:2] == ("POST", "/genui/runs/run-7/cancel") and calls[-1][3]["json"] == {"confirmation": "c-1"}
    n = len(calls)
    assert client.post("/api/genui/runs/..%2Fx/cancel", json={}).status_code == 404 and len(calls) == n
    got = client.get("/api/genui/notices?size=10")
    assert got.status_code == 200 and got.json()["rows"][0]["id"] == "n1"
    assert calls[-1][:2] == ("GET", "/genui/reads/kernel.notices") and calls[-1][3]["params"] == {"size": "10", "start": "0"}
    assert all(c[2] is not None for c in calls), "as the person"


def test_only_the_once_door_posts_to_an_action_confirm_or_submit():
    """drishti_once.js is the one script that posts an action's confirm or submit (it takes `once` out of the answer first); another script may
    only read an action's description or stream a file to its upload door."""
    js = CONSOLE / "web/static/js"
    for f in sorted(js.glob("*.js")):
        if f.name == "drishti_once.js":
            continue
        for i, line in enumerate(f.read_text(encoding="utf-8").splitlines(), 1):
            if "/api/genui/actions/" in line and ("fetch(" in line or ".open(" in line):
                assert "/upload" in line or ("method" not in line and "POST" not in line), f"{f.name}:{i} posts to an action outside drishti_once.js"


@pytest.mark.skipif(NODE is None, reason="needs Node.js")
def test_a_painted_host_effect_is_confirmed_by_the_host_and_submitted_once_as_the_person(tmp_path):
    script = tmp_path / "service_action.js"
    script.write_text(SCRIPT, encoding="utf-8")
    js = CONSOLE / "web/static/js"
    run = subprocess.run([NODE, str(script), str(js / "drishti_app.js"), str(js / "drishti_once.js"), MARKER], capture_output=True, text=True, timeout=60)
    assert run.returncode == 0, run.stderr[-2000:]
    out = json.loads(run.stdout)

    d = out["done"]
    assert d["fetched"] == [["/base/api/genui/actions/kernel.tokens.issue/confirm", {"input": {"name": "ci"}}, "POST"],
                            ["/base/api/genui/actions/kernel.tokens.issue", {"input": {"name": "ci"}, "confirmation": "t-1"}, "POST"]]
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
    assert c["dialogs"] == 0 and c["fetched"] == [["/base/api/genui/actions/users.name-free", {"input": {"username": "x"}}, "POST"]] and c["r"]["done"] is True
    assert out["job"]["done"] is True and out["job"]["job"] == "run-7"
    b = out["bulk"]
    assert b["fetched"] == [["/base/api/genui/actions/limits.update-many", None, "GET"],
                            ["/base/api/genui/actions/limits.update-many/confirm", {"input": {"changes": [{"key": "L1", "values": {"LIMIT": 1}}, {"key": "L2", "values": {"LIMIT": 2}}]}}, "POST"],
                            ["/base/api/genui/actions/limits.update-many", {"input": {"changes": [{"key": "L1", "values": {"LIMIT": 1}}, {"key": "L2", "values": {"LIMIT": 2}}]}, "confirmation": "t-5"}, "POST"]]
    assert b["r"]["outcome"] == "sent" and b["title"] == "Change 2 limits", "one confirmation for every row"
    assert out["bulkNoRecords"]["r"]["outcome"] == "refused" and len(out["bulkNoRecords"]["fetched"]) == 1
    assert out["bulkOff"]["outcome"] == "refused"
    assert out["badName"]["r"]["outcome"] == "refused" and out["badName"]["fetched"] == []
    assert out["off"].get("r") is None and out["off"]["fetched"] == [], "a page that runs no contracts runs none"
    assert ["good", "The token ci is made"] in out["said"] and ["bad", "name: A token named ci exists"] in out["said"]
    q = out["quietJob"]
    assert q["dialogs"] == 0 and q["fetched"] == [["/base/api/genui/actions/reports.build", {"input": {}}, "POST"]] and q["r"]["job"] == "run-8", \
        "a job that changes nothing is sent at once, never confirmed"
    u = out["upload"]
    assert u["method"] == "POST" and u["url"] == "/base/api/genui/actions/loads.file/upload?name=trades.jsonl.gz"
    assert u["headers"]["Content-Type"] == "application/octet-stream" and u["sent"] == "trades.jsonl.gz" and u["seen"] == [[5, 10]]
    assert u["r"]["handle"] == "h-1" and u["r"]["mediaType"] == "application/gzip"
    assert out["uploadRefused"]["refused"] is True and "not a file this upload takes" in out["uploadRefused"]["words"]
    assert out["uploadStopped"] == {"refused": True, "words": "Stopped."}
    assert out["uploadOff"]["refused"] is True
    cn = out["cancel"]
    assert cn["fetched"] == [["/base/api/genui/runs/run-7/cancel/confirm", {}, "POST"], ["/base/api/genui/runs/run-7/cancel", {"confirmation": "c-9"}, "POST"]]
    assert cn["r"] == {"done": True} and cn["title"] == "Stop the load run-7"
    assert out["cancelRefused"]["refused"] is True and "the run has ended" in out["cancelRefused"]["words"]
    assert out["cancelWalked"]["r"] == {"done": False} and len(out["cancelWalked"]["fetched"]) == 1, "no cancel when the person walks away"
    assert out["cancelBad"]["r"]["refused"] is True and out["cancelBad"]["fetched"] == []
    assert out["runs"]["fetched"] == [["/base/api/genui/runs?action=loads.run&state=running", None, "GET"]] and out["runs"]["r"] == [{"id": "run-7", "state": "running"}]
    assert out["notices"]["r"] == [{"id": "n1", "kind": "loads.failed", "title": "A load failed", "at": "T", "fields": {"load": "L1"}}], "only the kinds the page listens to"
    ck = out["check"]
    assert ck["r"] == {"ok": False, "message": "That name is taken"} and ck["dialogs"] == 0
    assert ck["fetched"] == [["/base/api/genui/actions/users.name-free", {"input": {"username": "ana"}}, "POST"]]
    cw = out["checkWrite"]
    assert cw["fetched"] == [["/base/api/genui/actions/users.rename", {"input": {"username": "ana"}}, "POST"]], \
        "a check names no mode to the server: the server decides it from its own contract"
    assert cw["r"]["ok"] is False and "confirm users.rename first" in cw["r"]["message"] and cw["dialogs"] == 0, \
        "a write named in a check is refused by the server, never run or confirmed from the check"
    assert out["onceKept"] is True, "Drishti.once cannot be replaced by another script"


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
