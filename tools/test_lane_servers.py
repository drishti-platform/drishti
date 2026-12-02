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
the Java test JVMs (TEST_SERVERS_REPLAN (c)). A ``sleep`` (or Python's http.server) stands in
for the server."""
from __future__ import annotations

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
    pid = lane_servers.attach(tmp_path, "k", _start)["pids"][0]
    lane_servers.release(tmp_path / "k")
    assert lane_servers.alive(pid)                                  # the holder (this process) lives: kept for the serial group
    assert lane_servers.stop_all(tmp_path) == 1 and _gone(pid)


def test_the_watchdog_stops_the_server_of_a_killed_lane(tmp_path):
    code = (f"import sys, time; sys.path.insert(0, {str(HERE)!r}); import lane_servers, subprocess; from pathlib import Path\n"
            "def start(work):\n"
            "    p = subprocess.Popen(['sleep', '300'], start_new_session=True)\n"
            "    return {'pids': [p.pid]}\n"
            f"s = lane_servers.attach(Path({str(tmp_path)!r}), 'k', start)\n"
            "print(s['pids'][0], flush=True)\n"
            "time.sleep(300)\n")
    env = {k: v for k, v in os.environ.items() if k != lane_servers.ENV_HOLDER}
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
    env = {k: v for k, v in os.environ.items() if k != lane_servers.ENV_HOLDER}
    return subprocess.run(cmd, capture_output=True, text=True, env=env, timeout=120)


def _http_spec(tmp_path) -> dict:
    """A stand-in server: Python's http.server on the lane's port, healthy when its folder listing answers 200."""
    (tmp_path / "source.txt").write_text("copied")
    return {"argv": [sys.executable, "-m", "http.server", "{port}", "--bind", "127.0.0.1"], "env": dict(os.environ, MARK="{work}"),
            "dirs": ["jvm-tmp"], "links": [["config/linked", str(tmp_path)]], "copies": [["modules/source.txt", str(tmp_path / "source.txt")]],
            "log": "server.log", "health": ["/"], "ready_seconds": 60}


def test_ensure_starts_once_for_every_jvm_and_the_watchdog_reaps_it_when_they_are_gone(tmp_path):
    """TEST_SERVERS_REPLAN (c), proof P6 in small: two test JVMs (stand-ins) ask; one start, both attached; both killed: no orphan."""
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
