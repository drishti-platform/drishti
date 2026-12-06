"""run.harness pure checks, and run.server with a fake JDK whose java script serves the readiness answer from a tiny python server."""
from __future__ import annotations

import json
import os
import stat
import sys
from pathlib import Path

import pytest

from drishti_sdk import _where
from drishti_sdk.run import harness, java
from drishti_sdk.run.procs import LaunchError
from drishti_sdk.run.server import server


def test_check():
    about = {"product": "Drishti"}
    man = {"modules": [{"id": "core"}, {"id": "banking"}]}
    assert harness.check(about, man, ["banking"], True, []) == []
    assert harness.check(about, man, ["risk"], True, []) == ["module 'risk' is not loaded (listed: core, banking)", "module 'banking' is loaded but not expected"]
    assert harness.check(about, man, [], False, ["BANKING"]) == ["the public answers name 'BANKING'"]
    assert harness.check({}, man, [], False, []) == ["the about answer is empty"]


def test_leaks_modes_and_classes(tmp_path):
    f = tmp_path / "w.json"
    f.write_text(json.dumps({"identity": [["Acme", "word"], ["foo", "word_any"], ["xyz", "sub_any"]], "foreign": [["zzz", "word"]]}))
    words = harness.load_leak_words(["identity"], f)
    assert harness.leaks("Acme acmes FOO fooey aXYZb", words) == ["identity:Acme", "identity:foo", "identity:xyz"]
    assert harness.leaks("acme", words) == []
    with pytest.raises(LaunchError, match="no leak class nope"):
        harness.load_leak_words(["nope"], f)


def test_probe_failures():
    words = [("c", "bad", "word")]
    out = harness.probe_failures([("!GET /a", 200, "ok"), ("!GET /b", 500, ""), ("GET /c", 404, ""), ("GET /d", 0, ""), ("GET /e", 200, "a bad b")], words)
    assert out == ["probe GET /b answered 500 (required)", "probe GET /d answered nothing", "probe GET /e names c:bad"]


def test_not_ready_report_and_refused():
    log = "start\nERROR DRS-1 boom\n\tat x.y\nAPPLICATION FAILED TO START\nDescription:\n\nThe port is used\nmodule refused: m-1 stamped for another jar\n" + "z" * 3000
    rep = harness.not_ready_report(log, 50)
    assert "ERROR DRS-1 boom" in rep and "The port is used" in rep and "at x.y" not in rep and rep.endswith("z" * 50)
    assert harness.refused(log) == ["m-1 stamped for another jar"]
    assert "no refusal line" in harness.not_ready_report("quiet")


pytestmark2 = pytest.mark.skipif(os.name == "nt", reason="fake JDK is a shell script")


@pytest.fixture()
def fake_install(tmp_path, monkeypatch):
    for v in list(os.environ):
        if v.startswith(("DRISHTI_", "LAKE_")):
            monkeypatch.delenv(v)
    java._VERSIONS.clear()
    home = tmp_path / "home"
    (home / "lib").mkdir(parents=True)
    (home / "lib" / "drishti-server-1-exec.jar").write_text("x")
    _where.register(home)
    jdk = tmp_path / "jdk" / "bin"
    jdk.mkdir(parents=True)
    # the fake "java": answers -version, else runs a tiny HTTP server on DRISHTI_PORT that says ready (or stays silent for 'silent' modules)
    server_py = tmp_path / "fake_server.py"
    server_py.write_text("import os, http.server\n"
                         "class H(http.server.BaseHTTPRequestHandler):\n"
                         "    def log_message(self, *a): pass\n"
                         "    def do_GET(self):\n"
                         "        self.send_response(200); self.end_headers(); self.wfile.write(b'{}')\n"
                         "http.server.HTTPServer(('127.0.0.1', int(os.environ['DRISHTI_PORT'])), H).serve_forever()\n")
    script = jdk / "java"
    script.write_text('#!/bin/sh\ncase "$*" in *-version*) echo "    java.specification.version = 21" >&2; exit 0;; esac\n'
                      'if [ -n "$FAKE_FAIL" ]; then echo "module refused: bad.dmod" ; exit 1; fi\n'
                      'exec %s %s\n' % (sys.executable, server_py))
    script.chmod(script.stat().st_mode | stat.S_IXUSR)
    monkeypatch.setenv("DRISHTI_JAVA_HOME", str(tmp_path / "jdk"))
    return home


@pytestmark2
def test_server_starts_serves_and_stops(fake_install, tmp_path):
    dmod = tmp_path / "m-1.dmod"
    dmod.write_text("x")
    with server(fake_install, [dmod], seconds=30, work=tmp_path / "work", env={**os.environ, "PATH": os.environ["PATH"]}) as s:
        assert s.url.startswith("http://127.0.0.1:") and (s.work / "modules" / "m-1.dmod").is_file() and s.proc.poll() is None
        pid = s.proc.pid
    assert s.proc.poll() is not None
    assert (tmp_path / "work" / "server.log").is_file()
    try:
        os.kill(pid, 0)
        alive = True
    except ProcessLookupError:
        alive = False
    assert not alive


@pytestmark2
def test_server_that_exits_raises_with_the_log(fake_install, tmp_path, monkeypatch):
    monkeypatch.setenv("FAKE_FAIL", "1")
    with pytest.raises(LaunchError, match="did not become ready") as e:
        server(fake_install, seconds=10, env={**os.environ, "FAKE_FAIL": "1"})
    assert "module refused: bad.dmod" in str(e.value)


def test_environment_drops_foreign_settings():
    from drishti_sdk.run import server as srv
    env = srv._environment({"DRISHTI_HOME": "/other", "LAKE_X": "1", "PATH": "/bin"}, 1234, "risk")
    assert env == {"PATH": "/bin", "DRISHTI_PORT": "1234", "DRISHTI_DISTRIBUTION": "risk", "DRISHTI_DEMO_ENABLED": "false", "DRISHTI_OFFLINE": "true"}
