"""drishti_sdk.run.procs and run.host: real child processes (a sleeping python), pid files, loopback rules."""
from __future__ import annotations

import os
import stat
import subprocess
import sys
import time

import pytest

from drishti_sdk.run import host, procs


def test_env_file(tmp_path, capsys):
    f = tmp_path / "e.env"
    f.write_text("# c\nA=1\nexport B='two'\nbad line\n1X=3\n C = \"3\" \n")
    assert procs.read_env_file(f) == {"A": "1", "B": "two", "C": "3"}
    assert capsys.readouterr().err.count("warning:") == 2
    with pytest.raises(procs.LaunchError) as e:
        procs.read_env_file(tmp_path / "none")
    assert e.value.code == 2


def test_pid_file_roundtrip_and_mode(tmp_path):
    f = tmp_path / "run" / "s.pid"
    procs.write_pid(f, 4242, port="18480", stop="k")
    assert procs.read_pid(f) == (4242, {"port": "18480", "stop": "k"})
    if os.name != "nt":
        assert stat.S_IMODE(f.stat().st_mode) == 0o600
    assert procs.read_pid(tmp_path / "none") == (None, {})


def test_ports():
    p = procs.free_port()
    assert 0 < p < 65536 and not procs.port_in_use(p)
    import socket
    s = socket.socket()
    s.bind(("127.0.0.1", 0))
    s.listen()
    assert procs.port_in_use(s.getsockname()[1])
    s.close()


def _sleeper(tmp_path):
    return procs.spawn([sys.executable, "-c", "import time; time.sleep(60)  # drishti-test-mark"], tmp_path, dict(os.environ), tmp_path / "log" / "x.log")


@pytest.mark.skipif(os.name == "nt", reason="the command-line mark is read from /proc or ps here")
def test_alive_is_by_mark_and_stop_only_when_ours(tmp_path):
    proc = _sleeper(tmp_path)
    try:
        for _ in range(100):                                          # the child has the parent's command line until it execs
            if procs.alive(proc.pid, "drishti-test-mark"):
                break
            time.sleep(0.05)
        assert procs.running(proc.pid) and procs.alive(proc.pid, "drishti-test-mark")
        assert not procs.alive(proc.pid, "some-other-mark") and not procs.alive(None, "x")
        pf = tmp_path / "s.pid"
        procs.write_pid(pf, proc.pid)
        procs.stop_pid_file(pf, "other", "not-our-mark", 1)          # not ours: nothing is signalled
        assert proc.poll() is None and not pf.exists()
        procs.write_pid(pf, proc.pid)
        procs.stop_pid_file(pf, "ours", "drishti-test-mark", 2)
        assert proc.wait(timeout=10) is not None and not pf.exists()
    finally:
        if proc.poll() is None:
            proc.kill()
        proc.wait()


def test_terminate_force(tmp_path):
    proc = _sleeper(tmp_path)
    assert procs.terminate(proc.pid, force=True) is True
    assert proc.wait(timeout=10) != 0


def test_wait_health_stops_when_process_ends(tmp_path):
    done = subprocess.Popen([sys.executable, "-c", "pass"])
    done.wait()
    t = time.monotonic()
    assert procs.wait_health("http://127.0.0.1:1/x", 30, done) is False and time.monotonic() - t < 5
    assert procs.http_ok("http://127.0.0.1:1/") is False


def test_fail_shape():
    assert procs.fail("a", "b.", "c") == "[FAIL] a: b. Fix: c"


@pytest.mark.parametrize("h,bad", [("localhost", True), ("127.0.0.1", True), ("0.0.0.0", True), ("::1", True), ("127.1", True),
                                    ("10.1.2.3", False)])
def test_loopback_rule(h, bad):
    assert host.loopback_or_wildcard(h) is bad


def test_urls_and_refusal():
    assert host.loopback_url("http://localhost:8080/x") and not host.loopback_url("http://10.1.2.3:8080")
    assert host.callable_url("http://10.1.2.3:1") and not host.callable_url("http://0.0.0.0:1")
    assert "http://localhost:1" in host.refusal("the seed", "http://localhost:1")


def test_advertise(monkeypatch):
    assert host.advertise("10.1.2.3") == "10.1.2.3"
    with pytest.raises(procs.LaunchError, match="loopback or wildcard") as e:
        host.advertise("127.0.0.1")
    assert e.value.code == 2
    monkeypatch.setattr(host, "primary_ipv4", lambda: None)
    with pytest.raises(procs.LaunchError, match="no address but loopback"):
        host.advertise()
    monkeypatch.setattr(host, "primary_ipv4", lambda: "10.9.9.9")
    assert host.advertise() == "10.9.9.9"
