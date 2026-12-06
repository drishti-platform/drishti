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

"""Boot an install with given modules on a free port in a scratch data folder. Standard library only.

``server()`` starts the install's server jar read-only: the modules given are copied into a scratch ``modules`` folder (never the
install's), everything the server writes goes under ``work``, the demo, the network and the console are off, and nothing of the caller's
``DRISHTI_*`` or ``LAKE_*`` environment reaches it. It returns when readiness answers; a start that does not come up raises
``LaunchError`` with the reasons from the log. The server is stopped by its exact process id (then its own session group if it hangs)."""
from __future__ import annotations

import os
import shutil
import subprocess
import tempfile
import time
import urllib.error
import urllib.request
from collections.abc import Mapping, Sequence
from pathlib import Path

from drishti_sdk import paths
from drishti_sdk.run import harness, java
from drishti_sdk.run.procs import LaunchError, free_port

__all__ = ["Server", "server"]

READY = "/actuator/health/readiness"


class Server:
    """A started server; a context manager that stops it (and removes a scratch folder it made)."""

    def __init__(self, url: str, port: int, log: Path, work: Path, proc: subprocess.Popen, owns_work: bool = False):
        self.url, self.port, self.log, self.work, self.proc = url, port, log, work, proc
        self._owns_work = owns_work

    def stop(self) -> None:
        """Stops the server by the exact pid this process started; a hang is ended through its session group."""
        if self.proc.poll() is None:
            self.proc.terminate()
            try:
                self.proc.wait(timeout=30)
            except subprocess.TimeoutExpired:
                if os.name != "nt":
                    os.killpg(self.proc.pid, 9)
                else:
                    self.proc.kill()
                self.proc.wait(timeout=10)
        if self._owns_work:
            shutil.rmtree(self.work, ignore_errors=True)

    def __enter__(self) -> "Server":
        return self

    def __exit__(self, *exc: object) -> None:
        self.stop()


def _command(exe: str, home: Path, work: Path, heap: str, jar: Path) -> list[str]:
    """The server's command line: the install read-only, everything it writes under ``work``."""
    return [exe, f"-Xmx{heap}", f"-Djava.io.tmpdir={work / 'tmp'}", f"-Ddrishti.home={home}", f"-Ddrishti.data.dir={work / 'data'}",
            f"-Ddrishti.modules.home={work / 'modules'}", "-jar", str(jar)]


def _environment(base: Mapping[str, str], port: int, distribution: str) -> dict[str, str]:
    env = {k: v for k, v in base.items() if not (k.startswith("DRISHTI_") or k.startswith("LAKE_"))}
    env.update({"DRISHTI_PORT": str(port), "DRISHTI_DISTRIBUTION": distribution, "DRISHTI_DEMO_ENABLED": "false", "DRISHTI_OFFLINE": "true"})
    return env


def _ready(base: str) -> bool:
    try:
        with urllib.request.urlopen(base + READY, timeout=5) as r:
            return r.status == 200
    except (urllib.error.URLError, OSError, TimeoutError):
        return False


def server(home: Path | None = None, modules: Sequence[Path] = (), distribution: str | None = None, settings: str | None = None,
           work: Path | None = None, heap: str = "1024m", seconds: float = 180.0, env: Mapping[str, str] | None = None) -> Server:
    """Starts the install read-only with the modules given; everything it writes goes under ``work`` (a new temporary folder, removed on
    stop, when none is given). ``settings`` is one more settings value passed as ``-Ddrishti.settings.file``. ``LaunchError`` with the reasons
    from the log when it does not come up."""
    base_home = Path(home).resolve() if home else paths.home()[0]
    jar = paths.server_jar(home=base_home)
    exe = java.find(None, None, env)
    own = work is None
    folder = Path(work).resolve() if work else Path(tempfile.mkdtemp(prefix="drishti-sdk-server-", dir=java.tmp(cwd=base_home)))
    for sub in ("modules", "tmp", "data"):
        (folder / sub).mkdir(parents=True, exist_ok=True)
    for dmod in modules:
        shutil.copy2(dmod, folder / "modules" / Path(dmod).name)           # dropped in, as an administrator would
    port = free_port()
    cmd = _command(str(exe), base_home, folder, heap, jar)
    if settings:
        cmd.insert(1, f"-Ddrishti.settings.file={settings}")
    log = folder / "server.log"
    with log.open("wb") as out:
        proc = subprocess.Popen(cmd, env=_environment(os.environ if env is None else env, port, distribution or "kernel"), stdout=out,
                                stderr=subprocess.STDOUT, cwd=folder, start_new_session=os.name != "nt")
    started = Server(f"http://127.0.0.1:{port}", port, log, folder, proc, own)
    end = time.monotonic() + seconds
    while time.monotonic() < end and proc.poll() is None:
        if _ready(started.url):
            return started
        time.sleep(1.0)
    text = log.read_text(errors="replace") if log.is_file() else ""
    started.stop()
    raise LaunchError(f"the server did not become ready in {seconds:.0f} s (log {log}):\n{harness.not_ready_report(text)}")
