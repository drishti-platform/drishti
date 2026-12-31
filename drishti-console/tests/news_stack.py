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

"""A real scratch stack for the news-and-markets sample pack: the built server jar on :18993 and the console on :17993. The server never
calls out: quotes and headlines are the lake's (the committed snapshot in the shared test lake), or nothing when there is no lake.
Everything lives in a scratch directory; ports that are already in use are never touched (the stack refuses to start)."""
from __future__ import annotations

import os
from testenv import clean_env  # noqa: E402 - the one environment scrub (tools/testenv.py)
import socket
import subprocess
import sys
from pathlib import Path
from java_launch import java_cmd, server_jars
from scratch_ports import worker_port
from rupaka_stack import wait_ready  # the one readiness wait (rupaka_stack.py)

ROOT = Path(__file__).resolve().parents[2]
CONSOLE = ROOT / "drishti-console"
# Each pytest-xdist worker collects every test file first, so the first file's setdefault of the ports wins on every worker:
# without an offset two workers would start (or reuse) one server on the same ports. gw0 keeps the ports, gw1 adds 100, …
SERVER_PORT = worker_port(int(os.environ.get("DRISHTI_NEWS_SERVER_PORT", 18993)))
CONSOLE_PORT = worker_port(int(os.environ.get("DRISHTI_NEWS_CONSOLE_PORT", 17993)))
SERVER = f"http://127.0.0.1:{SERVER_PORT}"
CONSOLE_URL = f"http://127.0.0.1:{CONSOLE_PORT}"
FORBIDDEN = {5432, 9092, 5672, 61616, 6379, 2181, 18480, 17480}


def listening(port: int) -> bool:
    with socket.socket() as s:
        s.settimeout(0.3)
        return s.connect_ex(("127.0.0.1", port)) == 0


def wait(url: str, seconds: float | None = None, proc=None) -> None:
    """rupaka_stack.wait: until the address answers, at most ``seconds`` (default its START_S), failing at once when ``proc`` has exited."""
    import rupaka_stack
    rupaka_stack.wait(url, rupaka_stack.START_S if seconds is None else seconds, proc)


class Stack:
    def __init__(self, tmp: Path, offline: bool = False, lake: bool = False, shared: Path | None = None, env: dict | None = None):
        """``lake``: over a demo lake of the news-and-markets pack built from the committed snapshot (the ONE shared read-only test lake,
        var_stack.shared_folder). ``offline``: the same lake with DRISHTI_OFFLINE=true. Neither: no lake at all (the pack's samples only).
        ``env``: more of the server's settings (the live lookup's switches and its stand-in addresses)."""
        self.tmp, self.procs, self.offline, self.lake = tmp, {}, offline, lake or offline
        self.env = dict(env or {})
        self.shared = shared            # the shared lake's cache folder (var_stack.shared_folder): its delta/ and connectors/

    def start(self) -> "Stack":
        for port in (SERVER_PORT, CONSOLE_PORT):
            assert port not in FORBIDDEN and not listening(port), f"port {port} is in use: stop whatever listens there"
        jars = server_jars()
        java = os.environ.get("JAVA_HOME", "/usr/lib/jvm/java-25-openjdk-amd64") + "/bin/java"
        if not jars or not Path(java).exists():
            raise FileNotFoundError("needs the built server: ./mvnw -o -q package -DskipTests -pl :drishti-app -am")
        work = self.tmp / "server"
        work.mkdir(parents=True)
        env = clean_env(DRISHTI_PACKS="news-and-markets", DRISHTI_PACKS_SAMPLES="visible",
                   DRISHTI_CONNECTORS_DIR=str(work / "connectors"), DRISHTI_GRAPH_LINK_BUDGET="3s")
        if self.lake:
            from var_stack import SHARED_TODAY, shared_connectors
            folder = Path(self.shared)                                                      # the ONE shared read-only lake (var_stack.shared_folder)
            lake = folder / "delta"
            shared_connectors(folder, work / "connectors")
            env.update(DRISHTI_DELTA_ROOT=str(lake), DRISHTI_DATA_DIR=str(work / "data"), **SHARED_TODAY)   # its today: the lake's last date
            if self.offline:
                env["DRISHTI_OFFLINE"] = "true"
        env.update(self.env)
        self.procs["server"] = subprocess.Popen(java_cmd(java, ["-Xmx768m", "-jar", jars[0], f"--server.port={SERVER_PORT}"], tmp=self.tmp / "jvm-tmp", cwd=work, env=env), cwd=work, env=env,
                                                stdout=open(self.tmp / "server.log", "ab"), stderr=subprocess.STDOUT)
        wait_ready(SERVER, proc=self.procs["server"])
        cenv = clean_env()
        self.procs["console"] = subprocess.Popen([sys.executable, str(CONSOLE / "run_drishti_web.py"), f"--server.port={CONSOLE_PORT}", f"--backend.url={SERVER}"], env=cenv,
                                                 stdout=open(self.tmp / "console.log", "ab"), stderr=subprocess.STDOUT)
        wait(CONSOLE_URL + "/healthz", proc=self.procs["console"])
        return self

    def close(self) -> None:
        for p in self.procs.values():
            p.terminate()
        for p in self.procs.values():
            try:
                p.wait(20)
            except subprocess.TimeoutExpired:
                p.kill()


if __name__ == "__main__":      # python news_stack.py: start the stack, print its addresses, stop on Enter
    import tempfile

    stack = Stack(Path(tempfile.mkdtemp(prefix="news-stack-"))).start()
    print(CONSOLE_URL, SERVER)
    try:
        input()
    finally:
        stack.close()
