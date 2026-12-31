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

"""The lake tools against a running server (split from test_lake_tools_e2e.py, whose helpers and fixtures these are): the data inbox
(dataload ready/run/status), data landed, data get, lake delete with its signal. The server is this file's OWN (TEST_HARNESS.md 3.35): its
data folder and its lake are the subject (the inbox loads into them, the delete removes from them), so it can be no shared server, which reads
the ONE lake read only. It starts in one of the drill's three own-server slots (tools/lane_servers.py slot("own", 3))."""
from __future__ import annotations

import json
import subprocess

import pytest

import lane_servers
from javacmd import java_cmd
from test_lake_tools_e2e import HOME, cli, jar, work  # noqa: F401 - jar and work are fixtures

pytestmark = pytest.mark.needs_jar

# ---- a running server: the data inbox (dataload ready/run/status), data landed, data get, lake delete with its signal -----------------------

def _free_port() -> int:
    import socket
    with socket.socket() as s:
        s.bind(("127.0.0.1", 0))
        return s.getsockname()[1]


@pytest.fixture
def server(work, jar):
    with lane_servers.slot("own", 3):                    # one of the drill's three own-server slots, held while the server runs
        yield from _own_server(work, jar)


def _own_server(work, jar):
    import time
    import urllib.request
    port = _free_port()
    data = work.dir / "srv"
    (data / "tmp").mkdir(parents=True)
    env = {**work.env, "DRISHTI_HOME": str(HOME), "DRISHTI_PORT": str(port), "DRISHTI_DATA_DIR": str(data), "DRISHTI_CONNECTORS_DIR": str(data / "connectors"),
           "DRISHTI_DEMO_ENABLED": "false", "DRISHTI_OFFLINE": "true", "DRISHTI_PACKS": "core,trading", "DRISHTI_DATALOAD_ENABLED": "true",
           "DRISHTI_DATALOAD_STABLE_SECONDS": "1", "DRISHTI_SERVER": f"http://127.0.0.1:{port}", "DRISHTI_USER": "admin"}
    log = open(data / "server.log", "w")
    proc = subprocess.Popen(java_cmd("java", ["-Xmx1g", f"-Ddrishti.data.dir={data}", "-jar", jar], tmp=data / "tmp", cwd=str(work.dir), env=env), env=env, cwd=str(work.dir), stdout=log,
                            stderr=subprocess.STDOUT)
    try:
        for _ in range(120):
            assert proc.poll() is None, f"the server stopped: see {data / 'server.log'}"
            try:
                urllib.request.urlopen(f"http://127.0.0.1:{port}/actuator/health", timeout=2).close()
                break
            except OSError:
                time.sleep(1)
        else:
            raise AssertionError("the server did not start")
        work.env = env
        work.ini.write_text(f"drishti.data.dir={data}\n", encoding="utf-8")        # the CLI talks to this server and its data folder
        yield work
    finally:
        proc.terminate()
        try:
            proc.wait(timeout=60)
        except subprocess.TimeoutExpired:
            proc.kill()
        log.close()


def _rows_of(w, kind: str, day: str) -> int:
    out = cli(w, "data", "get", kind, "--date", day, "--count").stdout
    return int(out.split("rows ")[1].split(" of")[0])


@pytest.mark.slow_test(seconds=240, reason="loads through the inbox, then the server catches up and hears of the delete (each step polled, three CLI JVM starts)")
def test_the_inbox_loads_a_file_the_server_reads_it_and_delete_removes_it(server, jar):
    import time
    w = server
    day = "2026-07-08"
    src = HOME / "data" / "testdata" / "core" / "desk" / f"desk.{day}.jsonl.gz"
    assert src.is_file(), src
    f = w.dir / src.name
    f.write_bytes(src.read_bytes())
    cli(w, "dataload", "ready", "--file", f, "--table", "desk", "--check", "--push")
    cli(w, "dataload", "run")
    for _ in range(90):
        status = json.loads(cli(w, "dataload", "status", "--json").stdout)
        if status["failed"] or any(x for c in status.get("cycles", []) for x in c.get("files", [])):
            break
        time.sleep(2)
        cli(w, "dataload", "run")                 # a cycle that ran before the file was stable took nothing: Load now again
    assert not status["failed"], status["failed"]
    files = [x for c in status["cycles"] for x in c.get("files", [])]
    assert files and files[0]["outcome"] == "loaded" and files[0]["rows"] == 10
    for _ in range(60):                       # the server reads the new version once its caches have heard of the load (as for the delete below): 0 rows until then
        if _rows_of(w, "desk", day) == 10:
            break
        time.sleep(1)
    assert _rows_of(w, "desk", day) == 10
    assert cli(w, "data", "landed", "--pack", "core", "--kind", "desk", "--date", day, "--rows", "10", "--batch", "e2e").returncode == 0
    assert "desk" in cli(w, "data", "loads", "--pack", "core").stdout
    cli(w, "lake", "delete", "--lake", w.dir / "srv" / "delta" / "demo", "--table", "reference/desk", "--date", day, "--yes", "--pack", "core", "--jar", jar)       # tells the server (the lake by its folder: DRISHTI_DATA_DIR, a folder outside the checkout, is ignored)
    for _ in range(60):                       # the server has heard of the delete when it no longer finds the date: 0 rows, or no such folder
        p = cli(w, "data", "get", "desk", "--date", day, "--count", ok=False)
        if p.returncode != 0 or int(p.stdout.split("rows ")[1].split(" of")[0]) == 0:
            break
        time.sleep(0.5)
    else:
        raise AssertionError("the server still reads the deleted date: " + p.stdout[-300:])
    assert p.returncode != 0 or _rows_of(w, "desk", day) == 0


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
