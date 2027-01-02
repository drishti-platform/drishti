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

"""Lane servers: ONE server (and console) per test lane for every pytest worker of it (docs/architecture/TEST_HARNESS.md, "Lane servers").

A test lane used to start a server, a console and a data folder per pytest-xdist worker (4-6 GB each). Here the first process that asks
for a server of a given set-up (its key) starts it, under a file lock in the lane's folder, and writes ``state.json`` (pids, URLs, its
folder); every other process attaches to it. A process attaches once, by a file named after its pid under ``attached/``, and lets go when
it exits. The processes run in sessions of their own (a worker that crashes never takes them down for the others), so a watchdog
(``python lane_servers.py watch <dir>``, one per server) reaps them: once no attached process is alive and the lane's holder (the drill's
lane shell, ``DRISHTI_LANE_HOLDER_PID``) is gone, it stops the server and the console and removes the state. No orphan servers.

The holder (``DRISHTI_LANE_HOLDER_PID``) keeps the servers up for a drill only: it counts when ``DRISHTI_LANE_HOLDER_KIND=drill`` (drill.sh sets it);
a lane shell's pid never keeps a server up past its last attached process (item 34: one server per pytest run stayed for hours). ``python
tools/lane_servers.py reap [<registry>...]`` (and drill_monitor, :func:`reap_idle`) stops what no live process is attached to, whose
starter is gone and whose drill holder (if any) is gone, whatever its folder.

``DRISHTI_SERVERS_DIR``: the drill's ONE registry of servers (docs/architecture/TEST_HARNESS.md section 3.32: lanes share servers and lakes,
as in production; drill.sh exports ``$DRILL_TMP/servers`` once and sets ``DRISHTI_LANE_HOLDER_PID`` to its own pid), so every lane, pytest and
Java alike, asks the same server of a profile. Else ``DRISHTI_LANE_DIR``: the lane's folder (the lane's serial group, a second pytest run,
attaches to the very server the parallel run used); unset, the caller's default (the test run's shared folder). A server of a profile is
keyed by the profile, the exec jar's digest and the lake's hash (:func:`profile_key`): a rebuilt jar or another lake is another server.

``slot("own", 3)``: a server a test must have to itself (a start-time setting, or the start is the test) takes one of a few slots of the
registry first, so the drill never runs more than its profiles' servers plus three own ones. The slots are POSIX record locks (``lockf``) on
``<registry>/slots/<name>-<i>.lock``, the locks Java's ``FileChannel.lock`` takes on Linux and macOS, so a Java fork and a pytest worker
count against the same slots. ``DRISHTI_LANE_SERVERS=0`` turns lane servers off (every caller starts its own, as before).

``python tools/lane_servers.py stop <lane dir>``: stops every server of the lane (the drill, at the lane's end); ``stop-one <key dir>``: the
server of one key (the drill's S2 in-tree, before S2 starts as var-all).

``python tools/lane_servers.py ensure [--dir <registry>] --key <profile> --attach-pid <pid> [--attach-pid <pid>...] --cmd-file <json>``:
the same machinery for a process that is not Python (the Java ITs, TEST_HARNESS 3.32): under the registry's lock, the server of the
profile (keyed by :func:`profile_key` when the command file runs a ``-jar`` over ``DRISHTI_DELTA_ROOT``) is started from the command file
when none runs (or the one there is dead or unhealthy), its health asked until it answers, the given processes attached (a Java test fork
and the Maven run that forked it: the server outlives the fork, never the run), and the state printed as one JSON line. The
watchdog reaps it as it reaps every lane server: a killed fork leaves no orphan. The command file (:func:`start_from`): ``argv`` and ``env``
(only what the server needs: the helper's own settings and a short list of the caller's variables, never the caller's whole environment, which
holds its secrets), ``env_inherit`` (names, never values: variables whose names look secret, such as AWS_SECRET_ACCESS_KEY, which the start
takes from its own process environment instead of the file), ``dirs``, ``links`` and ``copies`` made in the server's own work folder, ``log``, ``health`` (paths that must answer
200), ``setup`` (paths POSTed once, in order, by the start after ``health`` answers: the server-wide state every user of the profile reads,
made before any of them asks), ``ready`` (paths that must answer 200 after ``setup``), ``authorization`` (a header, or none) and
``ready_seconds``; ``{work}`` and ``{port}`` in any string are the work folder and a free port."""
from __future__ import annotations

import atexit
import contextlib
import hashlib
import json
import os
import re
import shutil
import signal
import socket
import stat
import subprocess
import tempfile
import sys
import time
import urllib.error
import urllib.request
from pathlib import Path
from typing import Callable

ENV_SERVERS, ENV_DIR, ENV_HOLDER, ENV_ON = "DRISHTI_SERVERS_DIR", "DRISHTI_LANE_DIR", "DRISHTI_LANE_HOLDER_PID", "DRISHTI_LANE_SERVERS"
ENV_HOLDER_KIND = "DRISHTI_LANE_HOLDER_KIND"   # "drill": the holder (the drill's shell) is a lease; any other holder is ignored (item 34: a lane shell's pid kept every server up)
POLL_SECONDS = 2.0
_HELD: set[Path] = set()


def enabled() -> bool:
    """Lane servers are on unless DRISHTI_LANE_SERVERS=0."""
    return os.environ.get(ENV_ON, "1") != "0"


def lane_dir(default: Path) -> Path:
    """The registry's folder: DRISHTI_SERVERS_DIR (the drill's, every lane), else DRISHTI_LANE_DIR (a lane's), else ``default``."""
    return Path(os.environ.get(ENV_SERVERS) or os.environ.get(ENV_DIR) or default)


_DIGESTS: dict[tuple, str] = {}
_SLOTS_HELD: set[Path] = set()


def jar_digest(jar: Path) -> str:
    """The SHA-256 of a server jar (once per path, size and time in this process)."""
    st = jar.stat()
    k = (str(jar.resolve()), st.st_size, st.st_mtime_ns)
    if k not in _DIGESTS:
        h = hashlib.sha256()
        with open(jar, "rb") as fh:
            for block in iter(lambda: fh.read(1 << 20), b""):
                h.update(block)
        _DIGESTS[k] = h.hexdigest()
    return _DIGESTS[k]


def lake_hash(lake: Path) -> str:
    """A lake-cache lake's identity: ``<hash>/<name>`` of ``<cache>/<hash>/<name>[/delta]`` (the hash of the data, generators and loader)."""
    p = Path(lake)
    if p.name == "delta":
        p = p.parent
    return f"{p.parent.name}/{p.name}"


def profile_key(profile: str, jar: Path, lake: Path) -> str:
    """The registry key of a profile's server: the profile, the exec jar's digest and the lake's hash."""
    return f"{profile}-{key_of(jar_digest(jar), lake_hash(lake))}"


@contextlib.contextmanager
def slot(name: str, n: int, base: Path | None = None, poll: float = 1.0, wait_s: float | None = None):
    """One of ``n`` slots ``name`` of the registry (``base``, else :func:`lane_dir` of a temporary default), held until the block ends: a
    POSIX record lock on ``<base>/slots/<name>-<i>.lock`` (what Java's FileChannel.lock takes), so Python and Java share the count.
    A wait for a free slot ends after ``wait_s`` (default ``DRISHTI_SLOT_WAIT_S``, 1800) with a TimeoutError naming the slots: held for good by a
    run that hung, they would otherwise block every later test for as long as that run lives."""
    limit = float(os.environ.get("DRISHTI_SLOT_WAIT_S", "1800")) if wait_s is None else wait_s
    began = time.monotonic()
    d = (base or lane_dir(Path(tempfile.gettempdir()) / "drishti-lane-servers")) / "slots"
    d.mkdir(parents=True, exist_ok=True)
    import fcntl
    while True:
        for i in range(n):
            f = d / f"{name}-{i}.lock"
            if f in _SLOTS_HELD:                             # a record lock is the process's: this process holds it already
                continue
            fh = open(f, "a+")
            try:
                fcntl.lockf(fh, fcntl.LOCK_EX | fcntl.LOCK_NB)
            except OSError:
                fh.close()
                continue
            _SLOTS_HELD.add(f)
            try:
                yield i
            finally:
                _SLOTS_HELD.discard(f)
                fcntl.lockf(fh, fcntl.LOCK_UN)
                fh.close()
            return
        if limit and time.monotonic() - began > limit:
            raise TimeoutError(f"no free '{name}' server slot in {limit:.0f}s: all {n} are held ({d}); a run that hung may still hold them")
        time.sleep(poll)   # wait-ok: every slot is held; polling until one is let go (bounded above)


def key_of(*parts) -> str:
    """A short stable name for a server's set-up (the same on every worker)."""
    return hashlib.sha1(json.dumps(parts, sort_keys=True, default=str).encode()).hexdigest()[:12]


def alive(pid: int | None) -> bool:
    """True while the process runs (a zombie counts as gone)."""
    if not pid:
        return False
    try:
        os.kill(int(pid), 0)
    except (OSError, ValueError):
        return False
    with contextlib.suppress(OSError):
        for line in Path(f"/proc/{pid}/status").read_text().splitlines():
            if line.startswith("State:"):
                return "Z" not in line
    return True


@contextlib.contextmanager
def _locked(d: Path):
    d.mkdir(parents=True, exist_ok=True)
    with open(d / "lock", "a+") as fh:
        try:
            import fcntl
            fcntl.flock(fh, fcntl.LOCK_EX)
        except ImportError:                                  # Windows
            import msvcrt
            while True:
                try:
                    msvcrt.locking(fh.fileno(), msvcrt.LK_LOCK, 1)
                    break
                except OSError:
                    time.sleep(0.2)   # wait-ok: polling a file lock another process holds (Windows)
        yield


def _read(d: Path) -> dict | None:
    with contextlib.suppress(OSError, ValueError):
        return json.loads((d / "state.json").read_text(encoding="utf-8"))
    return None


def _write(d: Path, state: dict) -> None:
    tmp = d / "state.tmp"
    tmp.write_text(json.dumps(state), encoding="utf-8")
    tmp.replace(d / "state.json")


def _kill(pids: list[int]) -> None:
    """SIGTERM to each process's group (each runs in a session of its own), then SIGKILL to what is left after 5 s."""
    for sig, wait in ((signal.SIGTERM, 5.0), (getattr(signal, "SIGKILL", signal.SIGTERM), 5.0)):
        live = [p for p in pids if alive(p)]
        for p in live:
            with contextlib.suppress(OSError):
                if hasattr(os, "killpg"):
                    os.killpg(p, sig)
                else:
                    os.kill(p, sig)
        deadline = time.monotonic() + wait
        while any(alive(p) for p in live) and time.monotonic() < deadline:
            time.sleep(0.1)   # wait-ok: waiting for processes to exit
            for p in live:     # reap our own children so they do not stay zombies
                with contextlib.suppress(ChildProcessError, OSError):
                    os.waitpid(p, os.WNOHANG)


def _live_attached(d: Path) -> list[int]:
    out = []
    for f in (d / "attached").glob("*"):
        pid = int(f.name) if f.name.isdigit() else 0
        if alive(pid):
            out.append(pid)
        else:
            f.unlink(missing_ok=True)                        # a crashed worker's attachment
    return out


def _evidence_dir() -> Path | None:
    """DRISHTI_LANE_EVIDENCE_DIR: where a stopped lane server's heap evidence and log are kept (none named: nothing is kept)."""
    given = os.environ.get("DRISHTI_LANE_EVIDENCE_DIR")
    return Path(given).expanduser().resolve() if given else None


EVIDENCE = _evidence_dir()


def _save_evidence(d: Path, state: dict) -> None:
    """Copies the stopped server's ``heap-evidence.json`` and ``server.log`` out of its work folder (which the lane's folder removal or a
    worktree's removal takes) to ``EVIDENCE/<server>/<work folder>.<file>`` (``DRISHTI_LANE_EVIDENCE_DIR``; unset: nothing is kept); never raises."""
    with contextlib.suppress(Exception):
        log = state.get("log")
        if not log or EVIDENCE is None:
            return
        work = Path(log).parent
        out = EVIDENCE / d.name
        out.mkdir(parents=True, exist_ok=True)
        for f in [Path(log), *work.glob("heap-evidence*.json")]:
            if f.is_file():
                shutil.copy2(f, out / f"{work.name}.{f.name}")   # per work folder: work-1's log never overwrites work-0's


UNSCOPED_AT_STOP: list[str] = []   # "<server> <count>" of each server stopped with drishti.hot.unscoped-reads above 0 (i12 H8-4 drill check)
_UNSCOPED = re.compile(r"^drishti_hot_unscoped_reads\S*\s+([0-9.eE+-]+)\s*$", re.MULTILINE)


def unscoped_reads(state: dict) -> float | None:
    """The server's ``drishti.hot.unscoped-reads`` (``/actuator/prometheus``), or None when it cannot be read (off, not answering, no such series)."""
    url = state.get("url")
    if not url:
        return None
    auth = state.get("authorization")
    req = urllib.request.Request(url + "/actuator/prometheus", headers={"Authorization": auth} if auth else {})
    try:
        with urllib.request.urlopen(req, timeout=10) as r:
            found = _UNSCOPED.findall(r.read().decode("utf-8", "replace"))
    except (urllib.error.URLError, OSError, ValueError):
        return None
    return max((float(v) for v in found), default=None)


def _unseal(work: str | None) -> None:
    """Gives the owner write permission back on a stopped server's work folder: the server keeps its engines' code and SDK copies
    read-only while it runs, and a clean of the lane (``mvn clean``) could not delete them. Only here: a running server's copies and an
    installation's stay sealed."""
    for root, _dirs, files in os.walk(work) if work else ():          # links are not followed
        for p in [root, *(os.path.join(root, f) for f in files)]:
            if not os.path.islink(p):
                with contextlib.suppress(OSError):
                    os.chmod(p, os.stat(p).st_mode | stat.S_IWUSR)


def _stop_locked(d: Path, state: dict | None) -> None:
    if state:
        n = unscoped_reads(state)
        if n:   # a refused read inside a swallowed background catch leaves no other trace: the drill fails on it
            UNSCOPED_AT_STOP.append(f"{d.name} {int(n)}")
        _kill([p for p in state.get("pids", []) if p])
        _save_evidence(d, state)
        _unseal(state.get("work"))
        wd = state.get("watchdog")
        if wd and wd != os.getpid():
            _kill([wd])
    (d / "state.json").unlink(missing_ok=True)


def attach(base: Path, key: str, start: Callable[[Path], dict], healthy: Callable[[dict], bool] | None = None,
           pids: list[int] | None = None) -> dict:
    """The lane's server ``key``: started by ``start(work)`` when none runs (or the one there is dead or unhealthy), else the running one.
    ``start`` starts its processes in sessions of their own and returns the state (``pids``: every process to stop; anything else the
    caller needs: URLs, ports). This process stays attached until it exits; ``pids``: these processes are attached instead (``ensure``:
    the asking JVM and its Maven run), each until it exits, and this one is not."""
    d = base / key
    with _locked(d):
        state = _read(d)
        if state and not (all(alive(p) for p in state.get("pids", [])) and (healthy is None or healthy(state))):
            _stop_locked(d, state)                           # a dead or hung server of an earlier run: replaced
            state = None
        if state is None:
            d.mkdir(parents=True, exist_ok=True)
            n = len(list(d.glob("work-*")))
            while True:                                      # the first unused index, claimed atomically (leftovers may be non-contiguous)
                work = d / f"work-{n}"
                try:
                    work.mkdir()
                    break
                except FileExistsError:
                    n += 1
            state = start(work)
            state.update(work=str(work), holder=_holder(), started_by=os.getpid(), key=key)
            _write(d, state)
            wd = subprocess.Popen([sys.executable, str(Path(__file__).resolve()), "watch", str(d)], stdin=subprocess.DEVNULL,
                                  env={**os.environ, "DRISHTI_WATCH_PIDS": ",".join(str(p) for p in state.get("pids", []) if p)},
                                  stdout=subprocess.DEVNULL, stderr=(d / "watchdog.log").open("a"), start_new_session=True)
            state["watchdog"] = wd.pid
            _write(d, state)
        (d / "attached").mkdir(exist_ok=True)
        for pid in pids or [os.getpid()]:
            (d / "attached" / str(pid)).touch()
    if pids is None:
        _HELD.add(d)
        _install_signals()
    return state


def _holder() -> int:
    """The drill's lease pid (``DRISHTI_LANE_HOLDER_PID`` when ``DRISHTI_LANE_HOLDER_KIND=drill``), else 0: no other holder keeps a server up."""
    return int(os.environ.get(ENV_HOLDER) or 0) if os.environ.get(ENV_HOLDER_KIND) == "drill" else 0


def idle(d: Path, state: dict | None) -> bool:
    """True when nothing needs the server of ``d``: no live attached process, the starter gone, no live drill holder."""
    return bool(state) and not _live_attached(d) and not alive(state.get("started_by")) and not alive(state.get("holder"))


def reap_idle(d: Path) -> bool:
    """Stops the server of ``d`` when :func:`idle` (under its lock); True when it did. Whatever folder the registry is in."""
    if not (d / "state.json").exists():
        return False
    with _locked(d):
        state = _read(d)
        if idle(d, state):
            _stop_locked(d, state)
            return True
    return False


def reap(base: Path) -> int:
    """:func:`reap_idle` over every server under ``base``; returns how many it stopped."""
    return sum(reap_idle(p.parent) for p in sorted(base.glob("*/state.json")))


def release(d: Path) -> None:
    """This process lets go of the lane server in ``d``; the last one out (with no holder alive) stops it."""
    _HELD.discard(d)
    if not d.is_dir():
        return
    with _locked(d):
        (d / "attached" / str(os.getpid())).unlink(missing_ok=True)
        state = _read(d)
        if state and not _live_attached(d) and not alive(state.get("holder")):
            _stop_locked(d, state)


@atexit.register
def _release_all() -> None:
    """This process lets go of every lane server it holds (exit, pytest's session end, a signal)."""
    for d in list(_HELD):
        with contextlib.suppress(Exception):
            release(d)


def _on_signal(signum, _frame) -> None:
    """SIGTERM / SIGINT / SIGHUP: let go of the held servers, then die of the signal as it would have (no orphan after a killed run)."""
    _release_all()
    signal.signal(signum, signal.SIG_DFL)
    os.kill(os.getpid(), signum)


def _install_signals() -> None:
    """Once, in the main thread, for the signals still at their default (a handler a test run set stays)."""
    for name in ("SIGTERM", "SIGINT", "SIGHUP"):
        sig = getattr(signal, name, None)
        with contextlib.suppress(ValueError, OSError):       # not the main thread
            if sig is not None and signal.getsignal(sig) in (signal.SIG_DFL, signal.default_int_handler):
                signal.signal(sig, _on_signal)


def pytest_sessionfinish(session=None, exitstatus=None) -> None:
    """The pytest hook (re-exported by the test harness plugin): the session's end lets go of the servers it holds."""
    _release_all()


def watch(d: Path) -> None:
    """The reaper: stops the server once nothing attached is alive and the holder is gone, or cleans up once the server died."""
    signal.signal(signal.SIGTERM, lambda *_: sys.exit(0))
    idle = 0
    known: list[int] = [int(p) for p in os.environ.get("DRISHTI_WATCH_PIDS", "").split(",") if p.isdigit()]   # the server's processes, remembered: the state goes with its folder
    while True:
        time.sleep(POLL_SECONDS)   # wait-ok: the reaper's poll
        if not d.is_dir():                                   # the registry folder is gone (a lane or run cleaned up): nothing left to find the server by
            _kill([p for p in known if p])
            return
        with _locked(d):
            state = _read(d)
            if not state and not (d / "state.json").exists():
                _kill([p for p in known if p])               # the folder went between the check above and the lock (which made it again): as gone
                return
            if not state or state.get("watchdog") not in (None, os.getpid()):
                return                                       # stopped, or replaced by a newer server with its own watchdog
            known = [p for p in state.get("pids", []) if p]
            if not all(alive(p) for p in state.get("pids", [])):
                _stop_locked(d, state)                       # the server or console died: the rest stopped, the next asker starts anew
                return
            busy = _live_attached(d) or alive(state.get("holder"))   # (the holder is the drill's lease or 0: _holder)
            idle = 0 if busy else idle + 1
            if idle >= 2:
                _stop_locked(d, state)
                return


def stop_all(base: Path) -> int:
    """Stops every lane server under ``base``; returns how many it stopped."""
    n = 0
    for d in sorted(p.parent for p in base.glob("*/state.json")):
        with _locked(d):
            state = _read(d)
            if state:
                _stop_locked(d, state)
                n += 1
    return n


def stop_one(d: Path) -> bool:
    """Stops the server of one key's folder ``d`` (the drill, between its windows: S2 in-tree before S2 var-all). True when one ran."""
    if not (d / "state.json").exists():
        return False
    with _locked(d):
        state = _read(d)
        if state:
            _stop_locked(d, state)
            return True
    return False


def _fill(value, work: Path, port: int):
    """``{work}`` and ``{port}`` in every string of ``value`` (lists and dictionaries walked)."""
    if isinstance(value, str):
        return value.replace("{work}", str(work)).replace("{port}", str(port))
    if isinstance(value, list):
        return [_fill(v, work, port) for v in value]
    if isinstance(value, dict):
        return {k: _fill(v, work, port) for k, v in value.items()}
    return value


def free_port() -> int:
    with socket.socket() as s:
        s.bind(("127.0.0.1", 0))
        return s.getsockname()[1]


def answers(url: str, paths: list[str], authorization: str | None = None, timeout: float = 30) -> bool:
    """True when every path of ``paths`` answers 200 at ``url``."""
    for path in paths:
        req = urllib.request.Request(url + path, headers={"Authorization": authorization} if authorization else {})
        try:
            with urllib.request.urlopen(req, timeout=timeout) as r:
                if r.status != 200:
                    return False
        except (urllib.error.URLError, OSError, ValueError):
            return False
    return True


def post(url: str, path: str, authorization: str | None = None, timeout: float = 600) -> None:
    """POSTs an empty JSON object to ``path`` at ``url``; RuntimeError unless it answers 2xx."""
    headers = {"Content-Type": "application/json", **({"Authorization": authorization} if authorization else {})}
    req = urllib.request.Request(url + path, data=b"{}", headers=headers, method="POST")
    try:
        with urllib.request.urlopen(req, timeout=timeout) as r:
            if r.status // 100 != 2:
                raise RuntimeError(f"POST {path} answered {r.status}")
    except urllib.error.HTTPError as e:
        raise RuntimeError(f"POST {path} answered {e.code}: {e.read()[:300]!r}") from e
    except (urllib.error.URLError, OSError, ValueError) as e:
        raise RuntimeError(f"POST {path} failed: {e}") from e


def tail(log: Path, n: int = 6000) -> str:
    with contextlib.suppress(OSError):
        text = log.read_text(encoding="utf-8", errors="replace")
        return text if len(text) <= 2 * n else text[:n] + "\n...\n" + text[-n:]
    return f"(no log {log})"


def start_from(spec: dict) -> Callable[[Path], dict]:
    """The start of a server from a command file (see the module's text): its work folder made, the process started in a session of its
    own with its output in ``log``, and its health asked every second until every ``health`` path answers 200, or ``ready_seconds`` pass
    (then it is stopped and RuntimeError names the log's tail)."""
    def start(work: Path) -> dict:
        port = free_port()
        s = _fill(spec, work, port)
        for rel in s.get("dirs", []):
            (work / rel).mkdir(parents=True, exist_ok=True)
        for rel, target in s.get("links", []):
            (work / rel).parent.mkdir(parents=True, exist_ok=True)
            (work / rel).symlink_to(target)
        for rel, source in s.get("copies", []):
            (work / rel).parent.mkdir(parents=True, exist_ok=True)
            if Path(source).is_dir():
                shutil.copytree(source, work / rel, dirs_exist_ok=True)
            else:
                shutil.copy2(source, work / rel)
        argv = own_jar(s["argv"], work)
        log = work / s.get("log", "server.log")
        with open(log, "ab") as out:
            env = {**s["env"], **{k: os.environ[k] for k in s.get("env_inherit", []) if k in os.environ}}   # secrets by name: handed over, never written
            p = subprocess.Popen(argv, cwd=work, env=env, stdin=subprocess.DEVNULL, stdout=out, stderr=subprocess.STDOUT,
                                 start_new_session=True)
        url = f"http://127.0.0.1:{port}"
        deadline = time.monotonic() + float(s.get("ready_seconds", 600))

        def wait(paths: list[str]) -> None:
            while not answers(url, paths, s.get("authorization"), timeout=10):
                if p.poll() is not None or time.monotonic() > deadline:
                    why = f"ended ({p.returncode})" if p.poll() is not None else f"not ready in {s.get('ready_seconds', 600)} s"
                    _kill([p.pid])
                    raise RuntimeError(f"the lane server {why}: {tail(log)}")
                time.sleep(1)   # wait-ok: polling the server's health while it starts

        wait(s.get("health", []))
        try:
            for path in s.get("setup", []):
                post(url, path, s.get("authorization"))
        except RuntimeError as e:
            _kill([p.pid])
            raise RuntimeError(f"the lane server's setup failed: {e}: {tail(log)}") from e
        wait(s.get("ready", []))
        return {"pids": [p.pid], "url": url, "port": port, "log": str(log), "jar": _jar_of(argv), "authorization": s.get("authorization")}
    return start


def _jar_of(argv: list[str]) -> str | None:
    return argv[argv.index("-jar") + 1] if "-jar" in argv and argv.index("-jar") + 1 < len(argv) else None


def own_jar(argv: list[str], work: Path) -> list[str]:
    """``argv`` with the ``-jar`` file copied into the server's own work folder and run from there: a server never runs from the build copy
    of the part that asked for it (the drill removes that copy when the part ends while the shared server lives on, and a JVM that
    re-reads its deleted jar faults for good)."""
    jar = _jar_of(argv)
    if jar is None:
        return list(argv)
    own = work / "server-exec.jar"
    if not own.exists():
        shutil.copy2(jar, own)
    out = list(argv)
    out[out.index("-jar") + 1] = str(own)
    return out


def ensure(base: Path, key: str, pids: list[int], spec: dict) -> dict:
    """The lane's server ``key`` for processes that are not this one (see the module's text): started from ``spec`` unless a live, healthy
    one runs; ``pids`` attached. Returns the state."""
    def healthy(state: dict) -> bool:   # a busy server answers slowly: only one that does not answer in two minutes is replaced
        if state.get("jar") and not Path(state["jar"]).is_file():
            return False                # its jar is gone: it can fault at any first touch, so it is replaced
        return answers(state.get("url", ""), spec.get("health", []), spec.get("authorization"), timeout=120)
    return attach(base, key, start_from(spec), healthy, pids=pids)


def _unscoped_verdict() -> int:
    """1 (and says which servers) when a server stopped just now had read hot books with no reader scope; else 0."""
    if UNSCOPED_AT_STOP:
        print(f"lane servers: FAILED: drishti.hot.unscoped-reads above 0 at the end: {', '.join(UNSCOPED_AT_STOP)}", file=sys.stderr)
        return 1
    return 0


def main(argv: list[str]) -> int:
    if argv and argv[0] == "ensure":
        import argparse
        ap = argparse.ArgumentParser(prog="lane_servers.py ensure")
        ap.add_argument("--dir", type=Path, help="the registry (default: DRISHTI_SERVERS_DIR, else DRISHTI_LANE_DIR)")
        ap.add_argument("--key", required=True, help="the profile: the server's key is it, the exec jar's digest and the lake's hash")
        ap.add_argument("--attach-pid", type=int, action="append", required=True)
        ap.add_argument("--cmd-file", required=True, type=Path)
        a = ap.parse_args(argv[1:])
        base = a.dir or (lane_dir(Path()) if os.environ.get(ENV_SERVERS) or os.environ.get(ENV_DIR) else None)
        if base is None:
            print("lane servers: ensure needs --dir, DRISHTI_SERVERS_DIR or DRISHTI_LANE_DIR", file=sys.stderr)
            return 2
        spec = json.loads(a.cmd_file.read_text(encoding="utf-8"))
        argv_ = spec.get("argv", [])
        jar = Path(argv_[argv_.index("-jar") + 1]) if "-jar" in argv_ else None
        lake = spec.get("env", {}).get("DRISHTI_DELTA_ROOT")
        key = profile_key(a.key, jar, Path(lake)) if jar and lake else a.key
        try:
            state = ensure(base, key, a.attach_pid, spec)
        except RuntimeError as e:
            print(f"lane servers: {key}: {e}", file=sys.stderr)
            return 1
        print(json.dumps(state), flush=True)
        return 0
    if len(argv) == 2 and argv[0] == "watch":
        watch(Path(argv[1]))
        return 0
    if len(argv) == 2 and argv[0] == "stop":
        print(f"lane servers: {stop_all(Path(argv[1]))} stopped under {argv[1]}")
        return _unscoped_verdict()
    if len(argv) == 2 and argv[0] == "stop-one":
        print(f"lane servers: {'stopped' if stop_one(Path(argv[1])) else 'none running in'} {argv[1]}")
        return _unscoped_verdict()
    if argv and argv[0] == "reap":
        bases = [Path(a) for a in argv[1:]] or [lane_dir(Path())] if (argv[1:] or os.environ.get(ENV_SERVERS) or os.environ.get(ENV_DIR)) else []
        print(f"lane servers: {sum(reap(b) for b in bases)} idle stopped under {', '.join(map(str, bases)) or '(no registry)'}")
        return 0
    if len(argv) == 2 and argv[0] == "list":
        for p in sorted(Path(argv[1]).glob("*/state.json")):
            s = json.loads(p.read_text(encoding="utf-8"))
            print(p.parent.name, s.get("pids"), s.get("url", ""), "attached:", len(_live_attached(p.parent)))
        return 0
    print("usage: lane_servers.py watch|stop|list <lane dir> | reap [<registry>...] | stop-one <key dir> | ensure --dir D --key K --attach-pid P --cmd-file F", file=sys.stderr)
    return 2


if __name__ == "__main__":
    __import__("sys").path.append(str(__import__("pathlib").Path(__file__).resolve().parents[0])); import javacmd; javacmd.use_drishti_tmp()   # the temp folder is Drishti's, never /tmp
    sys.exit(main(sys.argv[1:]))
