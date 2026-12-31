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

"""Python in the browser for previews (Drishti Elements' drishti-python, preview; core/browser_python.py), the console's side:

* the policy: 'wasm-unsafe-eval' is served on exactly two paths, Calc's worker and the runner's worker (the same policy shape), on no page,
  not on the gallery's sandbox frame, not on a BI page; the runner's worker answers 404 while elements.python.enabled is off;
* the sandbox site (the GenUI code sandbox host, when this console has it) answers 404 for both workers and /pyodide/;
* the table route and the function files: 404 while off; on, only an accepted function's file at the address of its SHA-256, immutable;
* the review rules of module check, one refusal per rule;
* the runtime pin of Drishti Elements' installer equals Calc's (one runtime, one pin: a temporary duplicate until Elements 5.2)."""
import hashlib
import importlib.util
import re
import textwrap
from pathlib import Path
from types import SimpleNamespace

import pytest

from conftest import CONSOLE

from core import app as A
from core import browser_python as B

REPO = CONSOLE.parent


@pytest.fixture()
def python_on(client):
    client.app.state.python_enabled = True
    yield client
    client.app.state.python_enabled = False
    client.app.state.python_functions = B.Functions()


def test_wasm_unsafe_eval_is_served_on_exactly_the_three_workers(client, python_on):
    assert A.WASM_WORKERS == ("/static/js/drishti_calc-worker.js", A.PYTHON_WORKER, A.ANALYTICS_WORKER)
    assert A.PYTHON_WORKER.endswith("/elements/drishti-python/drishti_python-worker.js") and A.PYTHON_WORKER.startswith("/static/vendor/drishti-elements/")
    want = "default-src 'none'; script-src 'self' 'wasm-unsafe-eval'; connect-src testserver/static/ testserver/pyodide/"
    for path in (A.WORKER, A.PYTHON_WORKER):          # the analytics worker's own form of the policy: tests/test_browser_analytics.py
        assert client.get(path).headers["content-security-policy"] == want, path
    for path in ("/t", "/static/js/drishti_calc.js", "/static/vendor/drishti-elements/5.1.0/elements/drishti-kernel/drishti_kernel.js", A.PLAYGROUND_FRAME,
                 "/api/elements/python", "/bi", "/static/vendor/drishti-elements/5.1.0/elements/drishti-python/drishti_python.js"):
        csp = client.get(path).headers.get("content-security-policy", "")
        assert "wasm" not in csp and ("unsafe-eval" not in csp or path == A.PLAYGROUND_FRAME), (path, csp)
    assert "wasm" not in A.CSP and "wasm" not in A.PLAYGROUND_CSP


def test_the_runner_worker_answers_404_while_the_switch_is_off(client):
    assert client.app.state.python_enabled is False, "off as shipped (elements.python.enabled)"
    r = client.get(A.PYTHON_WORKER)
    assert r.status_code == 404 and "wasm" not in r.headers.get("content-security-policy", "")
    assert client.get("/api/elements/python").status_code == 404
    assert client.get("/static/modules/demo/" + "a" * 64 + "/browser/f.py").status_code == 404


def test_the_setting_is_documented_and_off_by_default():
    yaml_text = (CONSOLE / "config" / "application.yaml").read_text(encoding="utf-8")
    assert re.search(r"^elements:.*\n  python:\n    enabled: \$\{DRISHTI_ELEMENTS_PYTHON:false\}", yaml_text, re.M)
    doc = (REPO / "docs" / "admin" / "CONFIGURATION.md").read_text(encoding="utf-8")
    assert "| `elements.python.enabled` | boolean | `false` | `DRISHTI_ELEMENTS_PYTHON` | console |" in doc
    assert B.enabled({}) is False and B.enabled({"elements.python.enabled": "true"}) is True


def test_the_sandbox_site_never_serves_a_worker_or_the_runtime():
    """The GenUI code sandbox's host filter (core/sandbox_edge.py) answers only its frame route: both workers and /pyodide/ are 404 there.
    Until that module is on this branch, the BI and gallery sandbox guards above stand alone."""
    edge = pytest.importorskip("core.sandbox_edge", reason="the GenUI sandbox host filter arrives with the S15 GenUI bridge")
    import asyncio

    seen = []

    async def inner(scope, receive, send):           # the console behind the filter: must never be reached on the sandbox host
        seen.append(scope["path"])

    app = SimpleNamespace(state=SimpleNamespace(sandbox_status={"answer": {"ok": True, "origin": "https://sandbox.test"}, "next": 1e18}))
    host = edge.SandboxHost(inner, owner=app)
    for path in A.WASM_WORKERS + ("/pyodide/314.0.7/pyodide.asm.wasm", "/pyodide/314.0.7/pyodide.mjs", "/api/elements/python",
                                  f"/static/modules/risk/{'0' * 64}/browser/var_preview.py"):
        out = []

        async def send(m):
            out.append(m)

        async def receive():
            return {"type": "http.request", "body": b""}

        scope = {"type": "http", "method": "GET", "path": path, "raw_path": path.encode(), "query_string": b"", "scheme": "https", "headers": [(b"host", b"sandbox.test")]}
        asyncio.run(host(scope, receive, send))
        start = next(m for m in out if m["type"] == "http.response.start")
        assert start["status"] == 404, (path, start)
        assert not any(b"wasm" in v for k, v in start.get("headers", []) if k == b"content-security-policy")
    assert seen == []


def test_the_sandbox_site_answers_503_until_its_status_is_known():
    """Before the first sandbox status answer, a request to any host is not handed to the console as the sandbox host could be it:
    the filter answers 503, never the console's page, worker or a module file."""
    edge = pytest.importorskip("core.sandbox_edge", reason="the GenUI sandbox host filter arrives with the S15 GenUI bridge")
    import asyncio

    seen = []

    async def inner(scope, receive, send):
        seen.append(scope["path"])

    class Down:                                                         # a server that does not answer yet: the status stays unknown
        async def sandbox_status(self, ident):
            raise ConnectionError("not up")

    app = SimpleNamespace(state=SimpleNamespace(sandbox_status={}, backend=Down(), auth=SimpleNamespace(service=lambda: None)))
    host = edge.SandboxHost(inner, owner=app)
    for path in A.WASM_WORKERS + (f"/static/modules/risk/{'0' * 64}/browser/var_preview.py", "/pyodide/314.0.7/pyodide.mjs"):
        out = []

        async def send(m):
            out.append(m)

        async def receive():
            return {"type": "http.request", "body": b""}

        scope = {"type": "http", "method": "GET", "path": path, "raw_path": path.encode(), "query_string": b"", "scheme": "https",
                 "headers": [(b"host", b"sandbox.test")]}
        asyncio.run(host(scope, receive, send))
        assert next(m for m in out if m["type"] == "http.response.start")["status"] == 503, path
    assert seen == []


def test_no_bi_page_names_the_runner():
    for t in sorted((CONSOLE / "web" / "templates" / "rupaka").glob("*.html")):
        text = t.read_text(encoding="utf-8")
        assert "drishti-python" not in text and "/api/elements/python" not in text and "PythonRunner" not in text, t.name


# ---- the table and the files ----------------------------------------------------------------------------------------------------------

GOOD = textwrap.dedent('''\
    # Copyright (c) 2026 the publisher. All rights reserved.
    """A browser preview of a quantile."""
    import math

    import numpy as np

    RULE = "R7"


    def _sorted(x):
        return np.sort(np.asarray(x, dtype=np.float64))


    def var_preview(pnl, level):
        s = _sorted(pnl)
        return {"var": float(-s[max(0, math.floor((1 - level) * len(s)) - 1)]), "tail": s[:3]}
    ''')


def _module(tmp: Path, source: str = GOOD, **decl) -> Path:
    folder = tmp / "risk"
    (folder / "browser").mkdir(parents=True, exist_ok=True)
    (folder / "browser" / "var_preview.py").write_text(source, encoding="utf-8")
    (folder / "browser" / "var_preview.vectors.json").write_text('{"cases": []}', encoding="utf-8")
    d = {"name": "var_preview", "file": "browser/var_preview.py", "packages": ["numpy"], "in": {"pnl": "float64[]", "level": "number"},
         "out": {"var": "number", "tail": "float64[]"}, "timeoutMs": 2000, "vectors": "browser/var_preview.vectors.json"}
    d.update(decl)
    import yaml
    (folder / "module.yaml").write_text(yaml.safe_dump({"id": "risk", "version": "1.0.0", "browser": {"python": [d]}}), encoding="utf-8")
    return folder


def _manifest(folder: Path):
    """The module's manifest as its reader has it (core/module_parts.py on the console, tools/drishti.py for an author's folder)."""
    import yaml
    return yaml.safe_load((folder / "module.yaml").read_text(encoding="utf-8"))


def _part(mid: str, folder: Path) -> SimpleNamespace:
    """A module part as core/module_parts.py makes it: its folder and its manifest's browser section."""
    m = _manifest(folder)
    return SimpleNamespace(id=mid, folder=folder, browser=dict(m["browser"]) if isinstance(m, dict) and isinstance(m.get("browser"), dict) else {})


def test_the_table_and_the_files_of_the_active_modules(tmp_path, python_on):
    folder = _module(tmp_path)
    sha = hashlib.sha256((folder / "browser" / "var_preview.py").read_bytes()).hexdigest()
    saved = python_on.app.state.module_parts

    class Parts:                                     # the module parts as the server answered them: one active module
        snapshot = SimpleNamespace(fingerprint="f1", parts={"risk": _part("risk", folder)})

        async def refresh(self, *a, **k):
            return None

        def __getattr__(self, name):                 # everything else as the console's own
            return getattr(saved, name)

    python_on.app.state.module_parts = Parts()
    import routes.browser_python_routes as R
    shown = R._shown
    R._shown = lambda request, module: True          # the module is in the distribution, listed and on (core/menus.py hosted_shown)
    try:
        t = python_on.get("/api/elements/python")
        assert t.status_code == 200 and t.headers["cache-control"] == "private, no-store"
        body = t.json()
        assert body["preview"] is True and body["workerUrl"] == A.PYTHON_WORKER
        assert body["runtimeBase"] == (python_on.app.state.calc.runtime.base if python_on.app.state.calc.runtime.installed else "")
        assert body["functions"] == [{"name": "risk.var_preview", "url": f"/static/modules/risk/{sha}/browser/var_preview.py", "sha256": sha,
                                      "file": "browser/var_preview.py", "packages": ["numpy"], "in": {"pnl": "float64[]", "level": "number"},
                                      "out": {"var": "number", "tail": "float64[]"}, "timeoutMs": 2000, "mirrors": None}]
        f = python_on.get(body["functions"][0]["url"])
        assert f.status_code == 200 and f.text == GOOD and "immutable" in f.headers["cache-control"]
        assert python_on.get(f"/static/modules/risk/{'0' * 64}/browser/var_preview.py").status_code == 404, "the address names the content"
        assert python_on.get(f"/static/modules/risk/{sha}/module.yaml").status_code == 404, "only a declared function's file"
        assert python_on.get(f"/static/modules/risk/{sha}/browser/var_preview.vectors.json").status_code == 404
        R._shown = lambda request, module: False     # not drawn for this request: neither in the table nor served
        assert python_on.get("/api/elements/python").json()["functions"] == []
        assert python_on.get(f"/static/modules/risk/{sha}/browser/var_preview.py").status_code == 404
    finally:
        R._shown = shown
        python_on.app.state.module_parts = saved


def test_the_real_hosted_shown_decides_what_is_offered(tmp_path, python_on, monkeypatch):
    """No stub of _shown: core/menus.py hosted_shown with the server's module list and the person's listing."""
    folder = _module(tmp_path)
    sha = hashlib.sha256((folder / "browser" / "var_preview.py").read_bytes()).hexdigest()
    saved = python_on.app.state.module_parts

    class Parts:
        snapshot = SimpleNamespace(fingerprint="f3", parts={"risk": _part("risk", folder)})

        async def refresh(self, *a, **k):
            return None

        def __getattr__(self, name):
            return getattr(saved, name)

    import core.menus as M
    eds = python_on.app.state.editions
    import dataclasses
    d = eds.distribution
    if not d.all and "risk" not in d.modules:                                     # the running distribution holds the module
        monkeypatch.setattr(eds, "distribution", dataclasses.replace(d, modules=tuple(d.modules) + ("risk",)) if dataclasses.is_dataclass(d) else d)
    monkeypatch.setattr(eds, "server_modules", {"risk": {}}, raising=False)
    monkeypatch.setattr(M.modules, "module_listed", lambda mid: mid == "risk")
    python_on.app.state.module_parts = Parts()
    try:
        names = [f["name"] for f in python_on.get("/api/elements/python").json()["functions"]]
        assert names == ["risk.var_preview"]
        url = f"/static/modules/risk/{sha}/browser/var_preview.py"
        assert python_on.get(url).status_code == 200
        monkeypatch.setattr(M.modules, "module_listed", lambda mid: False)          # switched off for this person
        assert python_on.get("/api/elements/python").json()["functions"] == []
        assert python_on.get(url).status_code == 404
        monkeypatch.setattr(M.modules, "module_listed", lambda mid: True)
        monkeypatch.setattr(eds, "server_modules", {}, raising=False)              # the server does not list it
        assert python_on.get("/api/elements/python").json()["functions"] == []
        assert python_on.get(url).status_code == 404
    finally:
        python_on.app.state.module_parts = saved


def test_every_address_of_the_table_carries_the_base_path(tmp_path, monkeypatch):
    """Behind a proxy at a sub-path the worker's fetch of a function file, the worker and the runtime are under the base."""
    import routes.browser_python_routes as R
    folder = _module(tmp_path)
    fns = B.Functions()
    fns.refresh(SimpleNamespace(snapshot=SimpleNamespace(fingerprint="fb", parts={"risk": _part("risk", folder)})))
    runtime = SimpleNamespace(base="/pyodide/314.0.7/", installed=True, version="314.0.7")
    st = SimpleNamespace(python_enabled=True, python_functions=fns, module_parts=None, calc=SimpleNamespace(runtime=runtime))
    request = SimpleNamespace(app=SimpleNamespace(state=st), scope={"app_root_path": "/drishti"})
    monkeypatch.setattr(R, "ident", lambda r: object())
    monkeypatch.setattr(R, "_shown", lambda r, m: True)
    monkeypatch.setattr(fns, "refresh", lambda parts: None)
    import asyncio
    import json
    body = json.loads(asyncio.run(R.python_table(request)).body)
    assert body["runtimeBase"] == "/drishti/pyodide/314.0.7/"
    assert body["workerUrl"].startswith("/drishti/static/vendor/drishti-elements/")
    assert body["functions"][0]["url"].startswith("/drishti/static/modules/risk/") and "module" not in body["functions"][0]


def test_a_module_id_with_an_underscore_is_written_as_the_runner_reads_names(tmp_path):
    folder = _module(tmp_path)
    fns = B.Functions()
    fns.refresh(SimpleNamespace(snapshot=SimpleNamespace(fingerprint="fu", parts={"reference_data": _part("reference_data", folder)})))
    row = fns.table()[0]
    assert row["name"] == "reference-data.var_preview" and re.match(r"^[a-z][a-z0-9-]*(\.[a-z_][a-z0-9_]*)+$", row["name"])
    assert row["url"].startswith("/static/modules/reference_data/") and fns.file("reference_data", row["sha256"], row["file"]) is not None


def test_one_malformed_module_or_declaration_never_takes_the_others_down(tmp_path):
    good = _module(tmp_path / "a")
    import yaml
    bad = tmp_path / "b" / "broken"
    bad.mkdir(parents=True)
    (bad / "module.yaml").write_text(yaml.safe_dump({"id": "broken", "browser": {"python": {"name": "x"}}}), encoding="utf-8")
    worse = tmp_path / "c" / "worse"
    worse.mkdir(parents=True)
    (worse / "module.yaml").write_text("- just\n- a list\n", encoding="utf-8")
    fns = B.Functions()
    fns.refresh(SimpleNamespace(snapshot=SimpleNamespace(fingerprint="fm", parts={
        "broken": _part("broken", bad), "risk": _part("risk", good),
        "worse": _part("worse", worse)})))
    assert [r["name"] for r in fns.table()] == ["risk.var_preview"]
    assert B.problems(bad, _manifest(bad)) == {"browser.python": ["browser.python is a list of function declarations"]}
    assert B.problems(worse, _manifest(worse)) == {"manifest": ["it is not a mapping"]}
    # in one module: a malformed entry is refused alone, the good one stays
    two = tmp_path / "d" / "risk"
    _module(tmp_path / "d")
    m = yaml.safe_load((two / "module.yaml").read_text(encoding="utf-8"))
    m["browser"]["python"] += ["not a mapping", {"name": "odd", "file": "browser/var_preview.py", "packages": 5, "in": ["pnl"], "out": {"x": 1},
                                                 "vectors": 7}]
    (two / "module.yaml").write_text(yaml.safe_dump(m), encoding="utf-8")
    found = B.problems(two, _manifest(two))
    assert found["var_preview"] == [] and found["entry 2"] and found["odd"]
    assert any("packages is a list" in w for w in found["odd"]) and any("vectors is a path" in w for w in found["odd"])


def test_a_refused_function_is_left_out_of_the_table(tmp_path):
    folder = _module(tmp_path, GOOD.replace("import math", "import os"))
    parts = SimpleNamespace(snapshot=SimpleNamespace(fingerprint="f2", parts={"risk": _part("risk", folder)}))
    fns = B.Functions()
    fns.refresh(parts)
    assert fns.table() == []


def test_the_rules_are_the_sdks_and_an_sdk_without_them_leaves_browser_python_off(tmp_path, monkeypatch):
    """The review rules' one home is the Drishti API's SDK (drishti_sdk._browser_python; each rule is proven there): the console holds no
    copy. An SDK too old to hold them leaves browser Python off: not enabled, and no function in the table."""
    from drishti_sdk import _browser_python as rules
    assert B.problems is rules.problems
    assert not any(hasattr(B, n) for n in ("source_problems", "declaration_problems", "ALLOWED_IMPORTS", "FORBIDDEN_NAMES"))
    folder = _module(tmp_path)
    parts = SimpleNamespace(snapshot=SimpleNamespace(fingerprint="f-old", parts={"risk": _part("risk", folder)}))
    monkeypatch.setattr(B, "problems", None)
    assert not B.rules_present() and not B.enabled({"elements.python.enabled": "true"})
    fns = B.Functions()
    fns.refresh(parts)
    assert fns.table() == []


def test_module_check_accepts_the_good_function_and_the_drishti_command_runs_it(tmp_path):
    folder = _module(tmp_path)
    assert B.problems(folder, _manifest(folder)) == {"var_preview": []}
    spec = importlib.util.spec_from_file_location("drishti_cli_for_test", REPO / "tools" / "drishti.py")
    assert "browser_python_problems" in (REPO / "tools" / "drishti.py").read_text(encoding="utf-8")
    bad = _module(tmp_path / "bad", GOOD.replace("import math", "import os"))
    import subprocess
    import sys
    code = ("import importlib.util, sys; sys.path.insert(0, %r); s = importlib.util.spec_from_file_location('d', %r); m = importlib.util.module_from_spec(s); "
            "s.loader.exec_module(m); sys.exit(m.browser_python_problems(%r) * 10 + m.browser_python_problems(%r))") % (
        str(REPO / "tools"), str(REPO / "tools" / "drishti.py"), str(bad), str(folder))
    r = subprocess.run([sys.executable, "-c", code], capture_output=True, text=True, cwd=REPO)
    assert r.returncode == 10, r.stderr
    assert "browser.python: browser/var_preview.py line 3: imports os" in r.stderr
    assert spec is not None


def test_the_elements_runtime_pin_equals_calcs():
    """Drishti Elements' installer (tools/elements/python_runtime.py: the vendored tree's, else a checkout beside this repository) pins the
    same Pyodide release as Calc's (tools/calcruntime.py). Temporary duplicate: in Elements 5.2 calcruntime.py calls the Elements installer."""
    calc = (REPO / "tools" / "calcruntime.py").read_text(encoding="utf-8")
    places = sorted((REPO / "vendor" / "drishti-elements").glob("*/tools/elements/python_runtime.py")) + [REPO.parent / "drishti-elements" / "tools" / "elements" / "python_runtime.py"]
    found = next((p for p in places if p.is_file()), None)
    if found is None:
        pytest.skip("no Drishti Elements 5.1 installer vendored or checked out beside this repository")
    el = found.read_text(encoding="utf-8")
    for key in ("VERSION", "SHA256"):
        a = re.search(rf'^{key} = "([^"]+)"', calc, re.M).group(1)
        b = re.search(rf'^{key} = "([^"]+)"', el, re.M).group(1)
        assert a == b, f"{key}: Calc pins {a}, Drishti Elements {b} ({found})"
    assert 'URL = f"https://github.com/pyodide/pyodide/releases/download/{VERSION}/pyodide-{VERSION}.tar.bz2"' in calc and \
        'URL = f"https://github.com/pyodide/pyodide/releases/download/{VERSION}/pyodide-{VERSION}.tar.bz2"' in el
    assert "Elements 5.2" in calc, "calcruntime.py names the 5.2 end of the duplicate"


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
