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

"""The host hooks every painted page gives the Elements painter (drishti_app.js: the one route table, routeHref, pageArgs, hostOptions), in
Node over a tiny window: routes become addresses, the page's args travel with a bind, a form is posted to the console's form route (or refused
on a page that sends none), a file is refused, only the page's own host actions run, an overlay is bound by naming it, the route event goes to
the route's address."""
import json
import shutil
import subprocess

import pytest

from conftest import CONSOLE

NODE = shutil.which("node")

SCRIPT = r"""
const vm = require('vm'), fs = require('fs');
const calls = [], went = [];
const listeners = {};
const location = { search: '?args.book=B1&other=x', origin: 'http://h', set href(v) { went.push(v); }, get href() { return 'http://h/x'; } };
const document = { addEventListener() {}, dispatchEvent() {}, body: { classList: { contains() { return false; } } }, getElementById() { return null; }, querySelector(q) { return q.indexOf('drishti-links') >= 0 ? { getAttribute() { return JSON.stringify({ trade: '{base}/v/trade/{id}' }); } } : null; }, querySelectorAll() { return []; }, documentElement: { getAttribute() { return null; }, hasAttribute() { return false; }, setAttribute() {} } };
const window = { location, document, history: { length: 1 } }; window.parent = window;
const ctx = { window, document, URL, URLSearchParams, Promise, Object, JSON, encodeURIComponent, console, localStorage: { getItem() { return null; }, setItem() {} },
  drishti_url: (p) => '/base' + p, CustomEvent: function () {},
  fetch: (url, o) => { calls.push([url, o && o.method || 'GET', o && o.body ? JSON.parse(o.body) : null]);
    return Promise.resolve({ ok: true, json: () => Promise.resolve(url.indexOf('overlay=') >= 0 ? { overlays: [{ id: 'about', panels: [{ id: 'p1' }] }] } : { outcome: 'sent' }) }); } };
ctx.globalThis = ctx; window.Drishti = { keys: { register() {} } };   // the key registry is drishti_keys.js's
vm.createContext(ctx);
vm.runInContext(fs.readFileSync(process.argv[2], 'utf8'), ctx);
const D = ctx.window.Drishti;
(async () => {
  const out = {};
  out.entity = D.routeHref({ route: 'entity', args: { kind: 'trade', id: 'T 1' } });
  out.unknown = D.routeHref({ route: 'nowhere', args: {} });
  out.missing = D.routeHref({ route: 'entity', args: { kind: 'trade' } });
  out.args = D.pageArgs();
  const none = D.hostOptions({});
  out.noForm = await none.host.post({ panel: 'f', trigger: 'submit', values: {} });
  out.noOverlay = typeof none.overlay;
  out.allowedNone = none.host.allowed('users.write');
  try { await none.host.file({}); out.file = 'kept'; } catch (e) { out.file = 'refused'; }
  const ran = [];
  const h = D.hostOptions({ entity: '/v/trade/T1', bind: '/api/view/trade/T1', permissions: ['users.write'], actions: { explain: (e) => ran.push(e.action) } });
  out.allowed = [h.host.allowed('users.write'), h.host.allowed('users.purge')];
  h.host.run({ action: 'explain' }); h.host.run({ action: 'delete-everything' });
  out.ran = ran;
  out.sent = await h.host.post({ panel: 'ticket', trigger: 'submit', values: { qty: 2 } });
  out.overlay = await h.overlay('about', { params: { 'state.p': 'x' } });
  const handle = { on: (ev, f) => { listeners[ev] = f; } };
  h.follow(handle); listeners.route({ detail: { route: { route: 'board', args: { id: 'b1' } } } });
  out.went = went; out.calls = calls;
  process.stdout.write(JSON.stringify(out));
})();
"""


@pytest.mark.skipif(NODE is None, reason="needs Node.js")
def test_the_host_hooks_route_post_bind_and_refuse_as_one_place_says(tmp_path):
    script = tmp_path / "hooks.js"
    script.write_text(SCRIPT, encoding="utf-8")
    run = subprocess.run([NODE, str(script), str(CONSOLE / "web/static/js/drishti_app.js")], capture_output=True, text=True, timeout=60)
    assert run.returncode == 0, run.stderr[-2000:]
    out = json.loads(run.stdout)
    assert out["entity"] == "/base/v/trade/T%201" and out["unknown"] is None and out["missing"] is None
    assert out["args"] == {"args.book": "B1"}
    assert out["noForm"]["outcome"] == "refused" and out["noOverlay"] == "undefined" and out["file"] == "refused"
    assert out["allowedNone"] is False and out["allowed"] == [True, False]
    assert out["ran"] == ["explain"]
    assert out["sent"] == {"outcome": "sent"}
    assert out["overlay"] == [{"id": "p1"}]
    assert out["went"] == ["/base/genui/boards/b1"]
    post, bind = out["calls"]
    assert post == ["/v/trade/T1/form/ticket?args.book=B1", "POST", {"trigger": "submit", "values": {"qty": 2}}]
    assert bind[0] == "/api/view/trade/T1?args.book=B1&state.p=x&overlay=about" and bind[1] == "GET"


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
