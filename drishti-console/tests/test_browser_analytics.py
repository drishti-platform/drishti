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

"""Browser analytics for previews (Drishti Elements' drishti-analytics, preview; core/browser_analytics.py), the console's side:

* the policy: the analytics worker gets the second form of the worker policy (static files and /api/v1/desktop/, nothing else); the
  'wasm-unsafe-eval' exception is served on exactly the worker paths of WORKER_REACH, on no page; the worker answers 404 while
  elements.analytics.enabled is off;
* the options route: 404 while off, while the server's desktop switch is off and with no signed-in person; 503 in words when the server
  cannot say; on, the worker, the kernel (its hash held equal to the vendored .sha256), no module browser.wasm rows (no route serves their
  files yet) and the server's policy for that person, asked per request and kept nowhere;
* the setting is in application.yaml, off as shipped; the kernel and module files are served as application/wasm."""
import asyncio
import hashlib
import json
import os
import re
from pathlib import Path
from types import SimpleNamespace

import pytest
import yaml

from conftest import CONSOLE

from core import app as A
from core import browser_analytics as B
from core.backend import BackendError

REPO = CONSOLE.parent
WASM = B.WASM_MAGIC + b"\x00" * 24                          # a WebAssembly module header and a little body (the console reads no further)
POLICY = {"enabled": True, "caps": {"rows": 1000000, "grantMb": 256, "pageMb": 512, "idleMinutes": 15, "extra": "x"},
          "sources": [{"id": "var.scenario-pnl", "title": "Scenario P&L", "kinds": ["var-scenario"], "columns": [{"name": "pnl", "type": "f64[]", "unit": "USD"}]}],
          "other": "not passed on"}
HOST = "host.test:17480"


@pytest.fixture()
def analytics_on(client, backend, monkeypatch):
    asked = []

    async def desktop_policy(ident):
        asked.append(1)
        return POLICY

    monkeypatch.setattr(backend, "desktop_policy", desktop_policy, raising=False)
    client.app.state.analytics_enabled = True
    client.asked = asked
    yield client
    client.app.state.analytics_enabled = False
    client.app.state.analytics_files = B.Files()


# ---- the worker policy -------------------------------------------------------------------------------------------------------------------

def test_the_analytics_worker_gets_the_second_form_of_the_worker_policy(client, analytics_on):
    assert A.ANALYTICS_WORKER.startswith("/static/vendor/drishti-elements/") and A.ANALYTICS_WORKER.endswith("/elements/drishti-analytics/drishti_analytics-worker.js")
    assert A.ANALYTICS_WORKER == B.worker_url() and A.DESKTOP == B.DESKTOP == "/api/v1/desktop/"
    csp = client.get(A.ANALYTICS_WORKER).headers["content-security-policy"]
    assert csp == "default-src 'none'; script-src 'self' 'wasm-unsafe-eval'; connect-src testserver/static/ testserver/api/v1/desktop/"
    assert "'unsafe-eval'" not in csp and "'self'" not in csp.split("connect-src ", 1)[1]
    calc = client.get(A.WORKER).headers["content-security-policy"]
    assert calc == "default-src 'none'; script-src 'self' 'wasm-unsafe-eval'; connect-src testserver/static/ testserver/pyodide/", "Calc's policy unchanged (SEC-17)"


def test_the_analytics_worker_reaches_no_api_route_but_the_desktop_ones():
    connect = A.worker_csp(HOST, "", A.DESKTOP).split("connect-src ", 1)[1].split()
    assert connect == [HOST + "/static/", HOST + "/api/v1/desktop/"]
    assert not any(c.endswith(("/api/", "/api/v1/")) for c in connect), "never the whole API: /api/v1/kinds stays out of reach"
    assert A.worker_csp("host.test", "/drishti", A.DESKTOP).endswith("connect-src host.test/drishti/static/ host.test/drishti/api/v1/desktop/")
    for odd in ("bad.test; script-src *", "", "a b", "x/y"):
        assert A.worker_csp(odd, "", A.DESKTOP).endswith("connect-src 'none'"), odd


def test_wasm_unsafe_eval_is_served_only_on_the_worker_paths(client, analytics_on):
    assert set(A.WASM_WORKERS) == set(A.WORKER_REACH) and A.WORKER in A.WORKER_REACH and A.ANALYTICS_WORKER in A.WORKER_REACH
    assert A.WORKER_REACH[A.WORKER] == A.PYODIDE and A.WORKER_REACH[A.ANALYTICS_WORKER] == A.DESKTOP
    assert len(A.WASM_WORKERS) == 3, "exactly three worker paths: Calc's, the Python runner's and the analytics worker"
    client.app.state.python_enabled = True                  # the Python runner's worker answers 404 while its own switch is off
    try:
        for path in A.WASM_WORKERS:
            assert "'wasm-unsafe-eval'" in client.get(path).headers["content-security-policy"], path
    finally:
        client.app.state.python_enabled = False
    pin = A._elements_pin.URL
    for path in ("/t", "/bi", "/api/elements/analytics", A.PLAYGROUND_FRAME, pin + "/elements/drishti-analytics/drishti_analytics.js",
                 pin + "/elements/drishti-analytics/kernel/drishti_kernel.wasm", pin + "/elements/drishti-kernel/drishti_kernel.js"):
        csp = client.get(path).headers.get("content-security-policy", "")
        assert "wasm" not in csp and ("unsafe-eval" not in csp or path == A.PLAYGROUND_FRAME), (path, csp)
    assert "wasm" not in A.CSP and "wasm" not in A.PLAYGROUND_CSP
    source = (CONSOLE / "core" / "app.py").read_text(encoding="utf-8")
    assert source.count("worker_csp(") == 2, "one definition and one use (the security headers): no other response gets a worker policy"


def test_the_worker_and_the_options_answer_404_while_the_switch_is_off(client):
    assert client.app.state.analytics_enabled is False, "off as shipped (elements.analytics.enabled)"
    r = client.get(A.ANALYTICS_WORKER)
    assert r.status_code == 404 and "wasm" not in r.headers.get("content-security-policy", "") and r.headers["cache-control"] == "no-store"
    assert client.get("/api/elements/analytics").status_code == 404


def test_the_setting_is_in_the_console_file_and_off_by_default():
    text = (CONSOLE / "config" / "application.yaml").read_text(encoding="utf-8")
    assert re.search(r"^elements:.*\n(?:  \S.*\n(?:    .*\n)*)*  analytics:\n    enabled: \$\{DRISHTI_ELEMENTS_ANALYTICS:false\}   # \S", text, re.M)
    assert B.enabled({}) is False and B.enabled({"elements.analytics.enabled": "true"}) is True and B.enabled({"elements.analytics.enabled": False}) is False


def test_the_setting_is_a_row_of_configuration_md():
    """docs/admin/CONFIGURATION.md is generated (python tools/settings_catalogue.py): this goes green once it is regenerated with the key."""
    doc = (REPO / "docs" / "admin" / "CONFIGURATION.md").read_text(encoding="utf-8")
    assert "| `elements.analytics.enabled` | boolean | `false` | `DRISHTI_ELEMENTS_ANALYTICS` | console |" in doc


# ---- the options route -------------------------------------------------------------------------------------------------------------------

def test_the_options_follow_the_server_switch_and_pass_only_the_named_policy(client, analytics_on, backend, monkeypatch):
    r = analytics_on.get("/api/elements/analytics")
    assert r.status_code == 200 and r.headers["cache-control"] == "private, no-store"
    body = r.json()
    assert body["preview"] is True
    assert body["policy"] == {"caps": {"rows": 1000000, "grantMb": 256, "pageMb": 512, "idleMinutes": 15}, "sources": POLICY["sources"]}
    assert set(body) == {"workerUrl", "kernel", "functions", "policy", "preview"}
    if analytics_on.app.state.analytics_kernel.sha256() is None:          # the pinned Elements has no drishti-analytics yet: unavailable
        assert body["workerUrl"] == "" and body["kernel"] is None
    else:
        assert body["workerUrl"] == A.ANALYTICS_WORKER and body["kernel"]["url"] == B.kernel_url() and B.SHA.match(body["kernel"]["sha256"])
    n = len(analytics_on.asked)
    analytics_on.get("/api/elements/analytics")
    assert len(analytics_on.asked) == n + 1, "the policy is asked per request, kept nowhere (session isolation)"

    async def off(ident):
        raise BackendError(404, "DRS-4040", "/desktop/policy: 404")
    monkeypatch.setattr(backend, "desktop_policy", off, raising=False)
    assert analytics_on.get("/api/elements/analytics").status_code == 404, "the server's switch off: 404, as the console's"

    async def disabled(ident):
        return {"enabled": False, "caps": {}, "sources": []}
    monkeypatch.setattr(backend, "desktop_policy", disabled, raising=False)
    assert analytics_on.get("/api/elements/analytics").status_code == 404

    async def down(ident):
        raise BackendError(503, "DRS-5003", "backend unreachable")
    monkeypatch.setattr(backend, "desktop_policy", down, raising=False)
    r = analytics_on.get("/api/elements/analytics")
    assert r.status_code == 503 and "unavailable" in r.json()["error"] and r.headers["cache-control"] == "private, no-store"


def _request(st, base=""):
    return SimpleNamespace(app=SimpleNamespace(state=st), state=SimpleNamespace(identity=SimpleNamespace(user="person-a")), scope={"app_root_path": base})


def _call(request):
    import routes.browser_analytics_routes as R
    r = asyncio.run(R.analytics_options(request))
    return r.status_code, (json.loads(r.body) if r.media_type == "application/json" else None)


def _kernel_tree(tmp: Path, stated: str | None = None) -> Path:
    lib = tmp / "pin" / B.LIBRARY
    (lib / "kernel").mkdir(parents=True)
    (lib / "drishti_analytics-worker.js").write_text("// worker\n", encoding="utf-8")
    (lib / "kernel" / "drishti_kernel.wasm").write_bytes(WASM)
    sha = hashlib.sha256(WASM).hexdigest()
    (lib / "kernel" / "drishti_kernel.wasm.sha256").write_text(f"{stated or sha}  drishti_kernel.wasm\n", encoding="utf-8")
    return tmp / "pin"


def _backend(answer=POLICY):
    async def desktop_policy(ident):
        if isinstance(answer, Exception):
            raise answer
        return answer
    return SimpleNamespace(desktop_policy=desktop_policy)


def _state(tmp: Path, parts=None, **over):
    st = SimpleNamespace(analytics_enabled=True, analytics_kernel=B.Kernel(_kernel_tree(tmp)), analytics_files=B.Files(),
                         module_parts=parts or SimpleNamespace(snapshot=SimpleNamespace(fingerprint="none", parts={})), backend=_backend())
    for k, v in over.items():
        setattr(st, k, v)
    return st


def test_no_person_no_options(tmp_path):
    request = _request(_state(tmp_path))
    request.state.identity = None
    assert _call(request)[0] == 404


def test_every_address_carries_the_base_path(tmp_path):
    folder = _module(tmp_path)
    parts = SimpleNamespace(snapshot=SimpleNamespace(fingerprint="fb", parts={"rust_sample": _part(folder)}))
    status, body = _call(_request(_state(tmp_path, parts), "/drishti"))
    sha = hashlib.sha256(WASM).hexdigest()
    assert status == 200
    assert body["workerUrl"] == "/drishti" + B.worker_url() and body["kernel"] == {"url": "/drishti" + B.kernel_url(), "sha256": sha}


def test_no_module_file_is_offered_while_no_route_serves_it(tmp_path):
    folder = _module(tmp_path)
    parts = SimpleNamespace(snapshot=SimpleNamespace(fingerprint="fs", parts={"rust_sample": _part(folder)}))
    assert _call(_request(_state(tmp_path, parts)))[1]["functions"] == [], "an address the console does not serve is never offered"


def test_a_kernel_whose_hash_differs_from_its_sha256_file_is_left_out(tmp_path):
    k = B.Kernel(_kernel_tree(tmp_path, stated="0" * 64))
    assert k.worker() is True and k.sha256() is None
    status, body = _call(_request(_state(tmp_path / "other", analytics_kernel=k)))
    assert status == 200 and body["kernel"] is None and body["workerUrl"] == "", "no checked kernel: the runner says unavailable"
    assert B.Kernel(tmp_path / "nothing").sha256() is None and B.Kernel(tmp_path / "nothing").worker() is False


def test_the_kernel_hash_is_read_again_when_the_file_changes(tmp_path):
    root = _kernel_tree(tmp_path)
    k = B.Kernel(root)
    assert k.sha256() == hashlib.sha256(WASM).hexdigest()
    f = root / B.KERNEL_PATH
    f.write_bytes(WASM + b"\x01")                                 # a new file without a new hash file
    assert k.sha256() is None
    f.with_name(f.name + ".sha256").write_text(hashlib.sha256(WASM + b"\x01").hexdigest() + "\n", encoding="utf-8")
    os.utime(f, ns=(f.stat().st_atime_ns, f.stat().st_mtime_ns + 1_000_000))
    assert k.sha256() == hashlib.sha256(WASM + b"\x01").hexdigest()


def test_the_policy_passes_only_the_named_fields():
    assert B.policy_of(POLICY) == {"caps": {"rows": 1000000, "grantMb": 256, "pageMb": 512, "idleMinutes": 15}, "sources": POLICY["sources"]}
    for answer in (None, [], {}, {"enabled": "true"}, {"enabled": False, "caps": {"rows": 1}}):
        assert B.policy_of(answer) is None, answer
    assert B.policy_of({"enabled": True, "caps": "x", "sources": [1, {"id": "a"}]}) == {"caps": {}, "sources": [{"id": "a"}]}


# ---- the browser.wasm rows ---------------------------------------------------------------------------------------------------------------

def _module(tmp: Path, data: bytes = WASM, **row) -> Path:
    folder = tmp / "rust_sample"
    (folder / "lib").mkdir(parents=True, exist_ok=True)
    (folder / "lib" / "kernel.wasm").write_bytes(data)
    r = {"file": "lib/kernel.wasm", "functions": ["tail_stats", "group_sum"], "maxMemoryMb": 64, "sha256": hashlib.sha256(data).hexdigest()}
    r.update(row)
    r = {k: v for k, v in r.items() if v is not None}
    (folder / "module.yaml").write_text(yaml.safe_dump({"id": "rust_sample", "version": "1.0.0", "browser": {"wasm": [r]}}), encoding="utf-8")
    return folder


def _part(folder: Path) -> SimpleNamespace:
    """A module part as core/module_parts.py builds it: its manifest's ``browser:`` section read once (an unreadable manifest: none)."""
    try:
        manifest = yaml.safe_load((folder / "module.yaml").read_text(encoding="utf-8")) or {}
    except yaml.YAMLError:
        manifest = {}
    browser = manifest.get("browser") if isinstance(manifest, dict) else None
    return SimpleNamespace(id=folder.name, folder=folder, browser=dict(browser) if isinstance(browser, dict) else {})


def _files(*folders) -> B.Files:
    f = B.Files()
    f.refresh(SimpleNamespace(snapshot=SimpleNamespace(fingerprint=object(), parts={p.name: _part(p) for p in folders})))
    return f


def test_an_accepted_row_is_offered_and_its_file_found_by_address(tmp_path):
    folder = _module(tmp_path)
    files = _files(folder)
    [row] = files.table()
    assert row["url"] == f"/static/modules/rust_sample/{row['sha256']}/lib/kernel.wasm"
    assert files.file("rust_sample", row["sha256"], "lib/kernel.wasm") == folder / "lib" / "kernel.wasm"
    assert files.file("rust_sample", "0" * 64, "lib/kernel.wasm") is None, "the address names the content"
    assert files.file("rust_sample", row["sha256"], "module.yaml") is None
    row["functions"].append("changed")
    assert files.table()[0]["functions"] == ["tail_stats", "group_sum"], "a caller never changes the table"


@pytest.mark.parametrize("change, said", [
    ({"file": "../x.wasm"}, "not a .wasm path inside the module"),
    ({"file": "/abs/kernel.wasm"}, "not a .wasm path inside the module"),
    ({"file": "lib/kernel.js"}, "not a .wasm path inside the module"),
    ({"file": "lib/missing.wasm"}, "no such file"),
    ({"functions": []}, "functions must be"),
    ({"functions": ["Tail"]}, "functions must be"),
    ({"functions": ["a"] * 65}, "functions must be"),
    ({"functions": ["a", "a"]}, "named twice"),
    ({"maxMemoryMb": None}, "maxMemoryMb"),
    ({"maxMemoryMb": 2048}, "maxMemoryMb"),
    ({"maxMemoryMb": True}, "maxMemoryMb"),
    ({"sha256": "0" * 64}, "SHA-256"),
])
def test_a_row_that_breaks_a_rule_is_left_out_in_words(tmp_path, change, said):
    folder = _module(tmp_path, **change)
    row = yaml.safe_load((folder / "module.yaml").read_text(encoding="utf-8"))["browser"]["wasm"][0]
    why = B.row_problems(folder, row)
    assert why and any(said in w for w in why), why
    assert _files(folder).table() == []


def test_a_file_that_is_not_webassembly_is_left_out(tmp_path):
    folder = _module(tmp_path, data=b"#!/bin/sh\n" + b"\x00" * 20)
    assert any("not a WebAssembly file" in w for w in B.row_problems(folder, {"file": "lib/kernel.wasm", "functions": ["f"], "maxMemoryMb": 8}))
    assert _files(folder).table() == []


def test_one_broken_module_never_takes_the_others_down(tmp_path):
    good = _module(tmp_path / "a")
    bad = tmp_path / "b" / "broken"
    bad.mkdir(parents=True)
    (bad / "module.yaml").write_text("browser: {wasm: not-a-list}\n", encoding="utf-8")
    unreadable = tmp_path / "c" / "unreadable"
    unreadable.mkdir(parents=True)
    (unreadable / "module.yaml").write_text("browser: [unclosed\n", encoding="utf-8")
    plain = tmp_path / "d" / "plain"
    plain.mkdir(parents=True)
    (plain / "module.yaml").write_text("id: plain\n", encoding="utf-8")
    assert [r["module"] for r in _files(good, bad, unreadable, plain).table()] == ["rust_sample"]


def test_the_table_is_rebuilt_only_when_the_module_parts_change(tmp_path):
    folder = _module(tmp_path)
    files = B.Files()
    parts = SimpleNamespace(snapshot=SimpleNamespace(fingerprint="k1", parts={"rust_sample": _part(folder)}))
    files.refresh(parts)
    assert len(files.table()) == 1
    parts.snapshot.parts = {}
    files.refresh(parts)
    assert len(files.table()) == 1, "the same fingerprint: the same table"
    parts.snapshot.fingerprint = "k2"
    files.refresh(parts)
    assert files.table() == []


# ---- files served as application/wasm, and the guards of the code ------------------------------------------------------------------------

def test_wasm_files_are_served_as_application_wasm(tmp_path):
    from fastapi import FastAPI
    from fastapi.testclient import TestClient

    from core.staticzip import CompressedStatic
    (tmp_path / "k.wasm").write_bytes(WASM * 200)
    app = FastAPI()
    app.mount("/s", CompressedStatic(directory=str(tmp_path), cache_dir=str(tmp_path / "cache")))
    with TestClient(app) as c:
        for enc in ("identity", "gzip"):
            r = c.get("/s/k.wasm", headers={"accept-encoding": enc})
            assert r.status_code == 200 and r.headers["content-type"] == "application/wasm", enc


def test_the_console_names_no_storage_api_and_no_webassembly():
    """The console's side hands options and a policy; WebAssembly is named only by Elements' libraries (drishti-analytics, drishti-python)."""
    for f in (CONSOLE / "core" / "browser_analytics.py", CONSOLE / "routes" / "browser_analytics_routes.py"):
        code = "\n".join(line for line in f.read_text(encoding="utf-8").splitlines() if not line.lstrip().startswith("#"))
        assert "WebAssembly." not in code and "localStorage" not in code and "indexedDB" not in code, f.name
    assert len((CONSOLE / "core" / "app.py").read_text(encoding="utf-8").splitlines()) <= 2500, "the 2500-line cap"


# ---- the desktop forward -----------------------------------------------------------------------------------------------------------------

ARROW_BODY = b"ARROW1" + bytes(range(256)) * 40                    # stands in for one Arrow stream (over the compression threshold)


class _Upstream:
    def __init__(self, body=ARROW_BODY, status=200, headers=None):
        self.status_code = status
        self.headers = headers or {"content-type": "application/vnd.apache.arrow.stream", "content-length": str(len(body)),
                                   "content-encoding": "identity", "cache-control": "no-store", "x-content-type-options": "nosniff",
                                   "cross-origin-resource-policy": "same-origin", "x-server-only": "never passed"}
        self.body = body
        self.closed = False

    async def aiter_raw(self):
        for i in range(0, len(self.body), 1000):
            yield self.body[i:i + 1000]

    async def aclose(self):
        self.closed = True


@pytest.fixture()
def forward(analytics_on, backend, monkeypatch):
    seen = []
    upstream = _Upstream()

    async def open_stream(method, path, ident, *, params=None, content=None, headers=None, read_timeout=None):
        seen.append({"method": method, "path": path, "content": content, "headers": headers})
        if isinstance(upstream.answer, Exception):
            raise upstream.answer
        return upstream

    upstream.answer = None
    monkeypatch.setattr(backend, "open_stream", open_stream, raising=False)
    analytics_on.seen = seen
    analytics_on.upstream = upstream
    return analytics_on


def test_a_grant_is_forwarded_as_the_person_from_the_console_surface_and_streamed_back_unchanged(forward):
    r = forward.post("/api/v1/desktop/grants", json={"source": "kind:trade", "columns": ["tradeId"]}, headers={"accept-encoding": "gzip"})
    assert r.status_code == 200 and r.content == ARROW_BODY
    assert r.headers["content-type"] == "application/vnd.apache.arrow.stream" and r.headers["content-length"] == str(len(ARROW_BODY))
    assert "content-encoding" not in r.headers or r.headers["content-encoding"] == "identity", "never compressed by the console (identity)"
    assert r.headers["cache-control"] == "private, no-store, no-transform" and "x-server-only" not in r.headers
    sent = forward.seen[-1]
    assert sent["method"] == "POST" and sent["path"] == "/desktop/grants"
    assert sent["headers"]["X-Drishti-Surface"] == "console" and sent["headers"]["Accept-Encoding"] == "identity"
    assert json.loads(sent["content"]) == {"source": "kind:trade", "columns": ["tradeId"]}
    assert forward.upstream.closed


def test_an_estimate_is_forwarded_and_the_policy_is_not(forward):
    forward.upstream.body = b'{"rows": 3}'
    forward.upstream.headers = {"content-type": "application/json", "content-length": "11"}
    r = forward.post("/api/v1/desktop/estimates", json={"source": "kind:trade", "columns": ["tradeId"]})
    assert r.status_code == 200 and r.json() == {"rows": 3} and forward.seen[-1]["path"] == "/desktop/estimates"
    for path in ("/api/v1/desktop/policy", "/api/v1/desktop/other", "/api/v1/desktop/grants/x"):
        assert forward.post(path, json={}).status_code in (404, 405), path
    assert forward.get("/api/v1/desktop/grants").status_code in (404, 405)


def test_the_servers_refusal_passes_through_in_its_words(forward):
    e = BackendError(403, "DSK-405", "dv01 is masked for you")
    e.retry_after = None
    forward.upstream.answer = e
    r = forward.post("/api/v1/desktop/grants", json={"source": "kind:trade", "columns": ["dv01"]})
    assert r.status_code == 403 and r.json()["code"] == "DSK-405" and "masked" in r.json()["detail"]
    busy = BackendError(429, "DSK-429", "too many grants this minute")
    busy.retry_after = "30"
    forward.upstream.answer = busy
    r = forward.post("/api/v1/desktop/grants", json={"source": "kind:trade", "columns": ["x"]})
    assert r.status_code == 429 and r.headers["retry-after"] == "30"


def test_a_server_failure_that_is_not_a_desktop_answer_reaches_the_worker_in_fixed_words(forward):
    e = BackendError(500, "DRS-5000", "java.lang.IllegalStateException at /srv/drishti/lake/trade-pnl: secret detail")
    e.retry_after = None
    forward.upstream.answer = e
    r = forward.post("/api/v1/desktop/grants", json={"source": "kind:trade", "columns": ["x"]})
    assert r.status_code == 500 and "could not answer" in r.json()["detail"] and "secret" not in r.text and "/srv" not in r.text
    gone = BackendError(502, "DRS-5003", "backend unreachable at 10.0.0.7:18480")
    gone.retry_after = None
    forward.upstream.answer = gone
    r = forward.post("/api/v1/desktop/estimates", json={"source": "kind:trade", "columns": ["x"]})
    assert r.status_code == 503 and "10.0.0.7" not in r.text
    own = BackendError(503, "DSK-503", "The desktop grant was refused: its audit line could not be written; nothing was sent")
    own.retry_after = None
    forward.upstream.answer = own
    assert "audit line" in forward.post("/api/v1/desktop/grants", json={"source": "kind:trade", "columns": ["x"]}).json()["detail"]


def test_the_forward_is_off_while_the_switch_is_off_and_takes_only_json(client, backend, monkeypatch, forward):
    r = forward.post("/api/v1/desktop/grants", content=b"source=kind:trade", headers={"content-type": "text/plain"})
    assert r.status_code == 415
    assert forward.post("/api/v1/desktop/grants", content=b"{" + b" " * (70 * 1024) + b"}",
                        headers={"content-type": "application/json"}).status_code == 413
    n = len(forward.seen)
    forward.app.state.analytics_enabled = False
    assert forward.post("/api/v1/desktop/grants", json={"source": "kind:trade", "columns": ["x"]}).status_code == 404
    assert len(forward.seen) == n, "nothing is asked of the server while off"


def test_the_policy_read_names_the_console_surface():
    import httpx

    from core.backend import BackendClient
    seen = []

    def handler(request):
        seen.append(request)
        return httpx.Response(200, json={"enabled": True, "caps": {}, "sources": []})

    c = BackendClient("http://server")
    c._client = httpx.AsyncClient(base_url="http://server", transport=httpx.MockTransport(handler), timeout=5.0)
    assert asyncio.run(c.desktop_policy(None))["enabled"] is True
    assert seen[0].url.path == "/api/v1/desktop/policy" and seen[0].headers["x-drishti-surface"] == "console"


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
