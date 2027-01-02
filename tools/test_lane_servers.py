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

"""Lane servers (tools/lane_servers.py; TEST_HARNESS.md, "Lane servers"): one server per lane for every process that asks, stopped by
the last one out, and by the watchdog when the processes attached to it were killed outright (no orphan servers); ``ensure`` does the same for
the Java test JVMs (TEST_HARNESS 3.32). A ``sleep`` (or Python's http.server) stands in
for the server."""
from __future__ import annotations

import importlib.util
import json
import os
import shutil
import subprocess
import sys
import time
from pathlib import Path

import pytest

sys.path.insert(0, str(Path(__file__).resolve().parent))
import lane_servers  # noqa: E402

pytestmark = pytest.mark.skipif(sys.platform == "win32", reason="process groups and /proc: Linux and macOS")

HERE = Path(__file__).resolve().parent


def _start(work: Path) -> dict:
    p = subprocess.Popen(["sleep", "300"], start_new_session=True)
    (work / "started").write_text(str(p.pid))
    return {"pids": [p.pid]}


def _gone(pid: int, seconds: float = 20) -> bool:
    deadline = time.monotonic() + seconds
    while time.monotonic() < deadline:
        with_reap(pid)
        if not lane_servers.alive(pid):
            return True
        time.sleep(0.2)   # wait-ok: waiting for the reaper
    return False


def with_reap(pid: int) -> None:
    try:
        os.waitpid(pid, os.WNOHANG)
    except (ChildProcessError, OSError):
        pass


def test_one_server_for_every_asker_and_the_last_one_out_stops_it(tmp_path, monkeypatch):
    monkeypatch.delenv(lane_servers.ENV_HOLDER, raising=False)
    a = lane_servers.attach(tmp_path, "k", _start)
    b = lane_servers.attach(tmp_path, "k", _start)                 # attached: no second start
    assert a["pids"] == b["pids"] and len(list(tmp_path.glob("k/work-*"))) == 1
    pid = a["pids"][0]
    lane_servers.release(tmp_path / "k")
    assert _gone(pid) and not (tmp_path / "k" / "state.json").exists()


def test_a_holder_keeps_it_until_stopped(tmp_path, monkeypatch):
    monkeypatch.setenv(lane_servers.ENV_HOLDER, str(os.getpid()))
    monkeypatch.setenv(lane_servers.ENV_HOLDER_KIND, "drill")
    pid = lane_servers.attach(tmp_path, "k", _start)["pids"][0]
    lane_servers.release(tmp_path / "k")
    assert lane_servers.alive(pid)                                  # the holder (this process) lives: kept for the serial group
    assert lane_servers.stop_all(tmp_path) == 1 and _gone(pid)


def _start_sealed(work: Path) -> dict:
    """A server that keeps a read-only copy in its work folder, as a server with a Python engine does."""
    copy = work / "engines" / "work" / "e" / "code" / "0af3"
    copy.mkdir(parents=True)
    (copy / "module.py").write_text("x = 1\n")
    for p in (copy / "module.py", copy):
        p.chmod(p.stat().st_mode & ~0o222)
    return _start(work)


def test_a_stopped_servers_sealed_copies_can_be_removed(tmp_path, monkeypatch):
    monkeypatch.setenv(lane_servers.ENV_HOLDER, str(os.getpid()))
    monkeypatch.setenv(lane_servers.ENV_HOLDER_KIND, "drill")
    lane = tmp_path / "lane"
    work = Path(lane_servers.attach(lane, "k", _start_sealed)["work"])
    lane_servers.release(lane / "k")
    copy = work / "engines" / "work" / "e" / "code" / "0af3"
    assert not copy.stat().st_mode & 0o200                          # sealed while it runs
    assert lane_servers.stop_all(lane) == 1
    shutil.rmtree(lane)
    assert not lane.exists()


def test_the_watchdog_stops_the_server_of_a_killed_lane(tmp_path):
    code = (f"import sys, time; sys.path.insert(0, {str(HERE)!r}); import lane_servers, subprocess; from pathlib import Path\n"
            "def start(work):\n"
            "    p = subprocess.Popen(['sleep', '300'], start_new_session=True)\n"
            "    return {'pids': [p.pid]}\n"
            f"s = lane_servers.attach(Path({str(tmp_path)!r}), 'k', start)\n"
            "print(s['pids'][0], flush=True)\n"
            "time.sleep(300)\n")
    env = {k: v for k, v in os.environ.items() if k not in (lane_servers.ENV_HOLDER, lane_servers.ENV_HOLDER_KIND)}
    worker = subprocess.Popen([sys.executable, "-c", code], stdout=subprocess.PIPE, text=True, env=env)
    pid = int(worker.stdout.readline())
    assert lane_servers.alive(pid)
    worker.kill()                                                   # a worker killed outright: no clean-up of its own
    worker.wait()
    assert _gone(pid), "the watchdog left the server running"
    state = tmp_path / "k" / "state.json"                          # the watchdog kills first, then removes the state (so a stop cut short
    deadline = time.monotonic() + 20                               # never orphans a server): the state goes right after the server
    while state.exists() and time.monotonic() < deadline:
        time.sleep(0.2)   # wait-ok: the watchdog removes the state after the kill
    assert not state.exists(), "the watchdog left the lane's state behind"


def test_the_watchdog_stops_the_server_when_the_registry_folder_is_gone(tmp_path, monkeypatch):
    monkeypatch.setenv(lane_servers.ENV_HOLDER, str(os.getpid()))   # a live holder: only the vanished folder can end it
    monkeypatch.setenv(lane_servers.ENV_HOLDER_KIND, "drill")
    reg = tmp_path / "reg"
    pid = lane_servers.attach(reg, "k", _start)["pids"][0]
    shutil.rmtree(reg)                                              # a lane's clean-up took the registry (item 24: the server outlived it by hours)
    assert _gone(pid), "the watchdog left the server of a deleted registry running"


def test_the_session_end_lets_go_of_the_servers_it_holds(tmp_path, monkeypatch):
    monkeypatch.delenv(lane_servers.ENV_HOLDER, raising=False)
    pid = lane_servers.attach(tmp_path, "k", _start)["pids"][0]
    lane_servers.pytest_sessionfinish()
    assert _gone(pid) and not (tmp_path / "k" / "state.json").exists()


def test_a_dead_server_is_replaced(tmp_path, monkeypatch):
    monkeypatch.setenv(lane_servers.ENV_HOLDER, str(os.getpid()))
    first = lane_servers.attach(tmp_path, "k", _start)["pids"][0]
    os.killpg(first, 9)
    assert _gone(first)
    second = lane_servers.attach(tmp_path, "k", _start)["pids"][0]
    assert second != first and lane_servers.alive(second)
    lane_servers.stop_all(tmp_path)
    assert _gone(second)


def _ensure(tmp_path, attach: list[int], spec: dict, key: str = "java") -> subprocess.CompletedProcess:
    f = tmp_path / f"{key}.cmd.json"
    f.write_text(json.dumps(spec))
    cmd = [sys.executable, str(HERE / "lane_servers.py"), "ensure", "--dir", str(tmp_path / "lane"), "--key", key, "--cmd-file", str(f)]
    for p in attach:
        cmd += ["--attach-pid", str(p)]
    env = {k: v for k, v in os.environ.items() if k not in (lane_servers.ENV_HOLDER, lane_servers.ENV_HOLDER_KIND)}
    return subprocess.run(cmd, capture_output=True, text=True, env=env, timeout=120)


def _http_spec(tmp_path) -> dict:
    """A stand-in server: Python's http.server on the lane's port, healthy when its folder listing answers 200."""
    (tmp_path / "source.txt").write_text("copied")
    return {"argv": [sys.executable, "-m", "http.server", "{port}", "--bind", "127.0.0.1"], "env": dict(os.environ, MARK="{work}"),
            "dirs": ["jvm-tmp"], "links": [["config/linked", str(tmp_path)]], "copies": [["modules/source.txt", str(tmp_path / "source.txt")]],
            "log": "server.log", "health": ["/"], "ready_seconds": 60}


def test_ensure_starts_once_for_every_jvm_and_the_watchdog_reaps_it_when_they_are_gone(tmp_path):
    """TEST_HARNESS 3.32, proof P6 in small: two test JVMs (stand-ins) ask; one start, both attached; both killed: no orphan."""
    jvms = [subprocess.Popen(["sleep", "300"], start_new_session=True) for _ in range(2)]
    spec = _http_spec(tmp_path)
    first = _ensure(tmp_path, [jvms[0].pid], spec)
    assert first.returncode == 0, first.stderr
    second = _ensure(tmp_path, [jvms[1].pid], spec)                  # another JVM: attaches, no second start
    assert second.returncode == 0, second.stderr
    a, b = (json.loads(r.stdout.strip().splitlines()[-1]) for r in (first, second))
    assert a["pids"] == b["pids"] and a["url"] == b["url"] and len(list((tmp_path / "lane" / "java").glob("work-*"))) == 1
    work = Path(a["work"])
    assert (work / "config" / "linked").is_symlink() and (work / "modules" / "source.txt").read_text() == "copied" and (work / "jvm-tmp").is_dir()
    assert sorted(int(p.name) for p in (tmp_path / "lane" / "java" / "attached").iterdir()) == sorted(j.pid for j in jvms)
    pid = a["pids"][0]
    jvms[0].kill()
    jvms[0].wait()
    time.sleep(3 * lane_servers.POLL_SECONDS)   # wait-ok: the reaper's polls pass with one JVM still attached
    assert lane_servers.alive(pid), "the server went while a JVM was still attached"
    jvms[1].kill()                                                    # the last JVM killed outright: no clean-up of its own
    jvms[1].wait()
    assert _gone(pid), "the watchdog left the server running"


def test_ensure_replaces_a_dead_server_and_says_why_a_start_failed(tmp_path):
    jvm = subprocess.Popen(["sleep", "300"], start_new_session=True)
    try:
        spec = _http_spec(tmp_path)
        first = json.loads(_ensure(tmp_path, [jvm.pid], spec).stdout.strip().splitlines()[-1])
        os.killpg(first["pids"][0], 9)
        assert _gone(first["pids"][0])
        again = _ensure(tmp_path, [jvm.pid], spec)                    # dead: started again
        assert again.returncode == 0, again.stderr
        second = json.loads(again.stdout.strip().splitlines()[-1])
        assert second["pids"] != first["pids"] and lane_servers.alive(second["pids"][0])
        bad = _ensure(tmp_path, [jvm.pid], dict(spec, argv=[sys.executable, "-c", "print('no such server'); raise SystemExit(3)"]), key="broken")
        assert bad.returncode == 1 and "ended (3)" in bad.stderr and "no such server" in bad.stderr
        assert lane_servers.stop_all(tmp_path / "lane") == 1 and _gone(second["pids"][0])
    finally:
        jvm.kill()
        jvm.wait()


def test_a_profiles_server_is_keyed_by_the_profile_the_jars_digest_and_the_lakes_hash(tmp_path):
    jar = tmp_path / "server-exec.jar"
    jar.write_bytes(b"one")
    lake = tmp_path / "cache" / "0123abcd" / "shared-lake" / "delta"
    key = lane_servers.profile_key("open", jar, lake)
    assert key.startswith("open-") and key == lane_servers.profile_key("open", jar, lake.parent)   # the lake folder or its delta/
    assert lane_servers.profile_key("in-tree", jar, lake) != key
    assert lane_servers.profile_key("open", jar, tmp_path / "cache" / "4567efef" / "shared-lake") != key   # another lake hash
    jar.write_bytes(b"two")
    os.utime(jar, ns=(1, 1))
    assert lane_servers.profile_key("open", jar, lake) != key                                                # a rebuilt jar


def test_the_registry_is_the_drills_then_the_lanes_then_the_default(tmp_path, monkeypatch):
    monkeypatch.delenv(lane_servers.ENV_SERVERS, raising=False)
    monkeypatch.delenv(lane_servers.ENV_DIR, raising=False)
    assert lane_servers.lane_dir(tmp_path / "d") == tmp_path / "d"
    monkeypatch.setenv(lane_servers.ENV_DIR, str(tmp_path / "lane"))
    assert lane_servers.lane_dir(tmp_path / "d") == tmp_path / "lane"
    monkeypatch.setenv(lane_servers.ENV_SERVERS, str(tmp_path / "drill"))
    assert lane_servers.lane_dir(tmp_path / "d") == tmp_path / "drill"


def test_own_slots_are_counted_across_processes(tmp_path):
    """slot("own", n): POSIX record locks (what Java's FileChannel.lock takes): a process holding the one slot keeps the next asker waiting."""
    code = (f"import sys, time; sys.path.insert(0, {str(HERE)!r}); import lane_servers; from pathlib import Path\n"
            f"with lane_servers.slot('own', 1, Path({str(tmp_path)!r})) as i:\n"
            "    print(i, flush=True); time.sleep(4)\n")
    holder = subprocess.Popen([sys.executable, "-c", code], stdout=subprocess.PIPE, text=True)
    assert holder.stdout.readline().strip() == "0"
    t0 = time.monotonic()
    with lane_servers.slot("own", 1, tmp_path, poll=0.2) as i:
        waited = time.monotonic() - t0
    holder.wait()
    assert i == 0 and waited > 2, "the second asker did not wait for the one slot"
    with lane_servers.slot("own", 2, tmp_path) as a, lane_servers.slot("own", 2, tmp_path) as b:
        assert {a, b} == {0, 1}


def test_a_lane_shells_holder_never_keeps_a_server_up(tmp_path, monkeypatch):
    """Item 34: DRISHTI_LANE_HOLDER_PID without the drill's kind (a lane shell that lives for hours) is ignored."""
    monkeypatch.setenv(lane_servers.ENV_HOLDER, str(os.getpid()))
    monkeypatch.delenv(lane_servers.ENV_HOLDER_KIND, raising=False)
    pid = lane_servers.attach(tmp_path, "k", _start)["pids"][0]
    lane_servers.release(tmp_path / "k")
    assert _gone(pid) and not (tmp_path / "k" / "state.json").exists()


def test_reap_stops_a_server_nothing_uses_whatever_its_folder(tmp_path, monkeypatch):
    monkeypatch.delenv(lane_servers.ENV_HOLDER, raising=False)
    live = subprocess.Popen(["sleep", "300"])
    try:
        a = lane_servers.attach(tmp_path, "idle", _start)["pids"][0]
        b = lane_servers.attach(tmp_path, "used", _start, pids=[live.pid])["pids"][0]
        (tmp_path / "idle" / "attached" / str(os.getpid())).unlink()
        state = lane_servers._read(tmp_path / "idle")
        state["started_by"] = 2 ** 22 + 1                           # its starter is gone (no such pid)
        lane_servers._write(tmp_path / "idle", state)
        lane_servers._HELD.clear()
        assert lane_servers.reap(tmp_path) == 1                    # only the idle one
        assert _gone(a) and lane_servers.alive(b)
        assert (tmp_path / "idle" / "state.json").exists() is False
        monkeypatch.setenv(lane_servers.ENV_HOLDER, str(os.getpid()))   # a live drill holder keeps a server nothing is attached to
        monkeypatch.setenv(lane_servers.ENV_HOLDER_KIND, "drill")
        c = lane_servers.attach(tmp_path, "held", _start)["pids"][0]
        (tmp_path / "held" / "attached" / str(os.getpid())).unlink()
        lane_servers._HELD.clear()
        assert lane_servers.reap(tmp_path) == 0 and lane_servers.alive(c)
        assert subprocess.run([sys.executable, str(HERE / "lane_servers.py"), "reap", str(tmp_path)], capture_output=True, text=True).returncode == 0
    finally:
        live.kill()
        live.wait()
        lane_servers.stop_all(tmp_path)


_PROBE = """
import subprocess, lane_servers
from wb_live import _lane_base

def _start(work):
    p = subprocess.Popen(["sleep", "302"], start_new_session=True)
    return {"pids": [p.pid]}

def test_a(tmp_path_factory):
    st = lane_servers.attach(_lane_base(tmp_path_factory), "probe34", _start)
    print("SERVER", st["pids"][0], st["work"], flush=True)

def test_b(tmp_path_factory):
    test_a(tmp_path_factory)
"""


#: the console's conftest needs the console's own packages: an interpreter without them (the tools' uv environment) reads DRISHTI_PYTHON
_CONSOLE_PYTHON = [pytest.mark.needs_python] if importlib.util.find_spec("fastapi") is None else []


@pytest.mark.parametrize("workers", [pytest.param(w, marks=_CONSOLE_PYTHON) for w in ("0", "2")])
def test_a_real_pytest_run_leaves_no_lane_server(tmp_path, workers):
    """Item 34, the reproduction: a real pytest run with the console's conftest (xdist -n 0 and -n 2), a lane shell's holder pid and a
    registry of the lane's in the environment. The session end lets the server go (the conftest registers the hook), the holder is ignored,
    and a second run attaches to the server of the first while one is up (same registry, same key)."""
    console = HERE.parent / "drishti-console"
    probe = console / "tests" / f"test_zz_probe34_{workers}.py"
    probe.write_text(_PROBE)
    reg = tmp_path / "reg"
    env = {**os.environ, "DRISHTI_SERVERS_DIR": str(reg), "DRISHTI_LANE_HOLDER_PID": str(os.getpid()), "TMPDIR": str(tmp_path)}
    env.pop("DRISHTI_PYTEST_TMP", None)
    env.pop(lane_servers.ENV_HOLDER_KIND, None)
    env["PYTHONPATH"] = os.pathsep.join(filter(None, [str(HERE), str(console / "tests"), env.get("PYTHONPATH", "")]))
    # the console's conftest needs the console's own packages (fastapi...): the interpreter the drill prepared for the console (DRISHTI_PYTHON),
    # not the tools' uv environment this test itself runs in (which has none of them)
    console_python = env.get("DRISHTI_PYTHON") or sys.executable
    cmd = [console_python, "-m", "pytest", str(probe), "-n", workers, "--dist", "loadgroup", "-q", "-s", "-p", "no:cacheprovider"]
    try:
        r = subprocess.run(cmd, cwd=console, env=env, capture_output=True, text=True, timeout=300)
        assert " passed" in r.stdout, r.stdout[-2000:] + r.stderr[-1000:]
        pids = {int(line.split()[1]) for line in r.stdout.splitlines() if line.startswith("SERVER")} if workers == "0" else set()
        left = [p for p in reg.glob("*/state.json")] if reg.is_dir() else []
        deadline = time.monotonic() + 20
        while left and time.monotonic() < deadline:
            time.sleep(0.5)   # wait-ok: the last worker out stops it
            left = [p for p in reg.glob("*/state.json")]
        assert not left, "the run left its lane server up: " + r.stdout[-500:]
        assert all(_gone(p) for p in pids)
    finally:
        probe.unlink(missing_ok=True)
        if reg.is_dir():
            lane_servers.stop_all(reg)


def test_a_second_run_attaches_to_the_running_server(tmp_path, monkeypatch):
    """Item 34 (2): the registry lookup is by key: a later process (another pytest run of the lane) finds the running server, no second start."""
    monkeypatch.setenv(lane_servers.ENV_HOLDER, str(os.getpid()))
    monkeypatch.setenv(lane_servers.ENV_HOLDER_KIND, "drill")
    code = (f"import sys; sys.path.insert(0, {str(HERE)!r}); import lane_servers; from pathlib import Path\n"
            "import subprocess\n"
            "def start(work):\n    raise SystemExit('started a second server')\n"
            f"s = lane_servers.attach(Path({str(tmp_path)!r}), 'k', start)\nprint(s['pids'][0])\n")
    pid = lane_servers.attach(tmp_path, "k", _start)["pids"][0]
    r = subprocess.run([sys.executable, "-c", code], capture_output=True, text=True, timeout=60)
    try:
        assert r.returncode == 0 and int(r.stdout) == pid, r.stderr
        assert len(list(tmp_path.glob("k/work-*"))) == 1
    finally:
        lane_servers.stop_all(tmp_path)


def test_a_lane_server_runs_from_a_jar_in_its_own_folder_so_removing_the_askers_copy_never_hurts_it(tmp_path):
    """The i9b drill's fault: the part's build copy (and the exec jar the shared server ran from) was deleted when the part ended."""
    copy = tmp_path / "N-java-drill-copies" / "copy"
    copy.mkdir(parents=True)
    jar = copy / "server-exec.jar"
    jar.write_bytes(b"jar")
    jvm = subprocess.Popen(["sleep", "300"], start_new_session=True)
    try:
        spec = _http_spec(tmp_path)
        spec["argv"] = ["python3", "-c", "import sys,http.server as h;h.HTTPServer(('127.0.0.1',int(sys.argv[1])),h.SimpleHTTPRequestHandler).serve_forever()", "{port}", "-jar", str(jar)]
        r = _ensure(tmp_path, [jvm.pid], spec)
        assert r.returncode == 0, r.stderr
        st = json.loads(r.stdout.strip().splitlines()[-1])
        own = Path(st["jar"])
        assert own.parent == Path(st["work"]) and own.read_bytes() == b"jar", "the server must run from a jar under its own work folder"
        shutil.rmtree(copy.parent)                                    # the part ends: its copy goes
        assert own.is_file() and lane_servers.answers(st["url"], ["/"], timeout=10)
        again = json.loads(_ensure(tmp_path, [jvm.pid], spec).stdout.strip().splitlines()[-1])
        assert again["pids"] == st["pids"], "the still-good server is attached, not replaced"
    finally:
        lane_servers.stop_all(tmp_path / "lane")
        jvm.kill()
        jvm.wait()


def test_a_server_whose_jar_is_gone_is_not_healthy_and_is_replaced(tmp_path):
    jar = tmp_path / "x.jar"
    jar.write_bytes(b"j")
    jvm = subprocess.Popen(["sleep", "300"], start_new_session=True)
    try:
        spec = _http_spec(tmp_path)
        first = json.loads(_ensure(tmp_path, [jvm.pid], spec).stdout.strip().splitlines()[-1])
        state = json.loads((tmp_path / "lane" / "java" / "state.json").read_text())
        state["jar"] = str(tmp_path / "vanished.jar")
        (tmp_path / "lane" / "java" / "state.json").write_text(json.dumps(state))
        second = json.loads(_ensure(tmp_path, [jvm.pid], spec).stdout.strip().splitlines()[-1])
        assert second["pids"] != first["pids"] and second["work"].endswith("work-1")
    finally:
        lane_servers.stop_all(tmp_path / "lane")
        jvm.kill()
        jvm.wait()


def test_evidence_logs_are_named_by_work_folder(tmp_path, monkeypatch):
    monkeypatch.setattr(lane_servers, "EVIDENCE", tmp_path / "evidence")
    d = tmp_path / "reg" / "key"
    for n in (0, 1):
        w = d / f"work-{n}"
        w.mkdir(parents=True)
        (w / "server.log").write_text(f"log {n}")
        lane_servers._save_evidence(d, {"log": str(w / "server.log")})
    assert (tmp_path / "evidence" / "key" / "work-0.server.log").read_text() == "log 0"
    assert (tmp_path / "evidence" / "key" / "work-1.server.log").read_text() == "log 1"


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]


def _metrics_server(body: str):
    import http.server
    import threading

    class H(http.server.BaseHTTPRequestHandler):
        def do_GET(self):
            data = body.encode()
            self.send_response(200)
            self.send_header("Content-Length", str(len(data)))
            self.end_headers()
            self.wfile.write(data)

        def log_message(self, *a):
            pass

    srv = http.server.HTTPServer(("127.0.0.1", 0), H)
    threading.Thread(target=srv.serve_forever, daemon=True).start()
    return srv


@pytest.mark.parametrize("value,verdict", [("0.0", 0), ("3.0", 1)])
def test_the_stop_fails_when_a_server_ends_with_unscoped_hot_reads(tmp_path, monkeypatch, value, verdict):
    """i12 H8-4 drill check: drishti.hot.unscoped-reads must be 0 on every server at the end."""
    srv = _metrics_server(f"# HELP x\ndrishti_hot_unscoped_reads {value}\n")
    p = subprocess.Popen(["sleep", "300"], start_new_session=True)
    d = tmp_path / "k"
    d.mkdir()
    (d / "state.json").write_text(json.dumps({"pids": [p.pid], "url": f"http://127.0.0.1:{srv.server_port}"}))
    monkeypatch.setattr(lane_servers, "UNSCOPED_AT_STOP", [])
    try:
        assert lane_servers.main(["stop", str(tmp_path)]) == verdict
        assert _gone(p.pid)
    finally:
        srv.shutdown()
        with_reap(p.pid)


def test_the_command_file_never_holds_a_secret_and_a_secret_name_still_reaches_the_server(tmp_path, monkeypatch):
    """The caller's secrets stay out of every file of the lane folder; a name in ``env_inherit`` reaches the server through the process environment."""
    monkeypatch.setenv("CLAUDE_X_TOKEN", "tok-value-9f3")
    monkeypatch.setenv("FOO_SECRET", "sec-value-7a1")
    jvm = subprocess.Popen(["sleep", "300"], start_new_session=True)
    try:
        spec = _http_spec(tmp_path)
        spec["env"] = {k: v for k, v in spec["env"].items() if k not in ("CLAUDE_X_TOKEN", "FOO_SECRET")}
        spec["env_inherit"] = ["FOO_SECRET"]
        res = _ensure(tmp_path, [jvm.pid], spec)
        assert res.returncode == 0, res.stderr
        state = json.loads(res.stdout.strip().splitlines()[-1])
        environ = Path(f"/proc/{state['pids'][0]}/environ").read_bytes()
        assert b"FOO_SECRET=sec-value-7a1" in environ and b"CLAUDE_X_TOKEN" not in environ
        for f in list((tmp_path / "lane").rglob("*")) + list(tmp_path.glob("*.cmd.json")):   # the lane folder and the command file
            if f.is_file():
                text = f.read_bytes()
                assert b"tok-value-9f3" not in text and b"sec-value-7a1" not in text, f
        assert lane_servers.stop_all(tmp_path / "lane") == 1
    finally:
        jvm.kill()
        jvm.wait()
