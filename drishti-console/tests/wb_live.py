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

"""A real Drishti server and a console in front of it, for the workbench's browser tests (the stand-in server cannot apply
operations; the real one is what makes "the YAML changes and the comments stay" a true statement).

Not collected as tests (the name does not start with ``test_``); ``test_workbench_browser.py`` imports the fixtures. The server is
the server jar in ``<home>/lib`` (``python tools/drishti.py build jar`` puts it there) run on a free port (or DRISHTI_WB_SERVER_PORT / DRISHTI_WB_CONSOLE_PORT) in a scratch directory; when the jar or a JDK is missing the
tests that need it are skipped, never failed."""
import atexit
import json
import os
import testenv  # noqa: E402 - the one environment scrub and the drill-aware skip (tools/testenv.py)
from testenv import clean_env  # noqa: E402
import re
from pathlib import Path
import socket
import subprocess
import sys
import threading
import time
import urllib.error
import urllib.request

import pytest

from conftest import CONSOLE
import lane_profile  # noqa: E402 - tools/ (conftest puts it on the path): the lane's one configuration
from java_launch import java_cmd, server_jars

ROOT = CONSOLE.parent
# The site's own configuration (git-ignored, written by a running server and Admin): a checkout someone runs a server from has them,
# e.g. its connectors (stale ones from older pack templates among them) and Drishti*net membership. The test server never sees them,
# or what it serves (sources, caches, timings) depends on that checkout's history, not on the code under test.
SITE_CONFIG = {"connectors", "net"}
EXAMPLES = ROOT / "docs" / "guides" / "examples"


def _java() -> Path:
    """A JDK 25 (the server is Java 25 bytecode): JAVA_HOME when it is one, else the usual places."""
    for home in (os.environ.get("JAVA_HOME", ""), "/usr/lib/jvm/java-25-openjdk-amd64", "/usr/lib/jvm/java-25-openjdk-arm64"):
        rel = Path(home) / "release" if home else None
        m = re.search(r'JAVA_VERSION="(\d+)', rel.read_text()) if rel and rel.exists() else None
        if m and int(m.group(1)) >= 25:
            return Path(home) / "bin" / "java"
    return Path("/nonexistent/java")


JAVA = _java()


def launch() -> list[str]:
    """How a test server's JVM finds the server: the class-data archive the drill builds once (DRISHTI_TEST_SERVER_CDS: the extracted jar
    and its archive, tools/drillkit/server_cds.py; about a quarter of every start), else the built jar as it is."""
    cds = Path(os.environ.get("DRISHTI_TEST_SERVER_CDS") or "/nonexistent")
    app = sorted((cds / "app").glob("drishti-server-*-exec.jar")) if (cds / "app").is_dir() else []
    if app and (cds / "app.jsa").is_file():
        return [f"-XX:SharedArchiveFile={cds / 'app.jsa'}", "-Xshare:auto", "-Xlog:cds=off", "-Xlog:cds+dynamic=off", "-jar", str(app[-1])]
    return ["-jar", str(jar())]

# How long a browser test waits for the workbench to draw (milliseconds). Generous on purpose: the drill and the builders run
# the browser suite beside Maven builds, and a loaded machine once took over 20 s to draw a preview that takes 1 s alone.
BROWSER_WAIT_MS = int(os.environ.get("DRISHTI_BROWSER_WAIT_MS", "30000"))
TOKEN_SECRET = lane_profile.TOKEN_SECRET


class Stack(str):
    """The console's URL (a string) that also knows the server's scratch directory, ``.work``, and the server's own URL, ``.server``."""

    def __new__(cls, url, work, server=None):
        s = super().__new__(cls, url)
        s.work = Path(work)
        s.server = server
        return s


NETWORK_CHANGED = "net::ERR_NETWORK_CHANGED"


def should_reload(network, reloaded: bool) -> bool:
    """Whether a wait that timed out is worth one reload: Chromium cancels the requests in flight when the machine's network
    interfaces change (Docker starting or stopping a container does it), so a page can sit unstarted with ERR_NETWORK_CHANGED in
    its failed requests. Once per page, and only for that cause: any other timeout is a real failure."""
    return (not reloaded) and any(NETWORK_CHANGED in str(n) for n in (network or []))


def record_reload(url: str) -> None:
    """In a drill run (``DRILL_LIVE_FAILURES`` set), one line in that run's ``flakes.log``: a reload is a repeat, and the run's judge lists it."""
    live = os.environ.get("DRILL_LIVE_FAILURES")
    if live:
        test = os.environ.get("PYTEST_CURRENT_TEST", "?").split(" ")[0]
        with open(Path(live).parent / "flakes.log", "a", encoding="utf-8") as fh:
            fh.write(f"{time.strftime('%Y-%m-%dT%H:%M:%S%z')} reloaded once after ERR_NETWORK_CHANGED: {test} {url}\n")


def open_ready(page, url: str, selector: str, seconds: float = BROWSER_WAIT_MS / 1000) -> None:
    """Loads ``url`` and waits until ``selector`` is visible. A page whose script or first call Chromium cancelled because the network changed
    (``should_reload``) never gets ready however long it is waited for: it is loaded once more, as soon as the cancellation is seen."""
    failed: list[str] = []
    page.on("requestfailed", lambda r: failed.append(f"request failed: {r.url} ({r.failure})"))
    page.goto(url)
    target, reloaded, deadline = page.locator(selector).first, False, time.monotonic() + seconds
    while not target.is_visible():
        if should_reload(failed, reloaded):
            reloaded, deadline = True, time.monotonic() + seconds
            failed.clear()
            record_reload(url)
            page.reload()
        elif time.monotonic() >= deadline:
            raise AssertionError(f"{selector} not visible after {seconds}s at {page.url}; failed requests: {failed}")
        else:
            page.wait_for_timeout(100)   # wait-ok: polling for the element beside the failed requests


def free_port(env: str = "") -> int:
    """A free port, or the one the environment variable ``env`` names (a run that must stay on fixed scratch ports sets DRISHTI_WB_SERVER_PORT and
    DRISHTI_WB_CONSOLE_PORT; only one such stack may then be up at a time)."""
    if env and os.environ.get(env):
        return int(os.environ[env])
    with socket.socket() as s:
        s.bind(("127.0.0.1", 0))
        return s.getsockname()[1]


def jar() -> Path | None:
    found = server_jars()
    return Path(found[0]) if found else None


@pytest.fixture(scope="session")          # the lane's common server for every browser file that needs no set-up of its own
def live_console(tmp_path_factory):
    """The console's URL, with the lane's common server behind it (this worker signed in as its desk user)."""
    yield lane_stack(tmp_path_factory)


@pytest.fixture(scope="module")
def live_ship_console(tmp_path_factory):
    """As :func:`live_console`: the profile has Studio saving and development file binding on, Sutras written under the server's folder (step 8)."""
    yield lane_stack(tmp_path_factory)


@pytest.fixture(scope="module")
def live_auth_console(tmp_path_factory):
    """As :func:`live_console` (sign-in is on for the lane; the development administrator: drishti-dev-admin / drishti-dev-admin123)."""
    yield lane_stack(tmp_path_factory)


#: what a server writes while it only serves reads (its log, its temp and cache folders, the VaR engine's hot files and the official
#: capture it makes of the newest date at start, from the lake it reads, now kept in the file store with its sequence; the audit of the
#: reads; the derived trade pages; the personal BI workspace made on a person's first visit): a shared server's data folder is compared
#: without these (TEST_HARNESS.md, "Shared read-only servers")
DERIVED = re.compile(r"(^|/)(server\.log|jvm-tmp|tmp|logs|dumps|var-hot|var/hot|var/official|ccr/official|cache|caches|diskcache|derived"
                     r"|fstore/items/var/captures(-seq)?|fstore/items/audit|fstore/items/audit-heads|fstore/items/bi/workspaces)(/|$)"
                     r"|\.(lock|log|tmp|pid)$")


def fingerprint(work: Path) -> dict[str, tuple[int, int]]:
    """{path under work: (size, modified ns)} of every file a test could have written there (DERIVED left out)."""
    out: dict[str, tuple[int, int]] = {}
    for p in work.rglob("*"):
        rel = p.relative_to(work).as_posix()
        if DERIVED.search(rel) or p.is_symlink() or rel.startswith("config/") and not rel.startswith("config/connectors/"):
            continue
        try:
            st = p.stat()
        except OSError:
            continue
        if p.is_file():
            out[rel] = (st.st_size, st.st_mtime_ns)
    return out


def written(before: dict, after: dict) -> list[str]:
    """The files added, changed or removed between two fingerprints."""
    return sorted(k for k in set(before) | set(after) if before.get(k) != after.get(k))


INBOX = "data/fstore/items/collab/inbox/"
INBOX_COUNTERS = ("data/fstore/items/collab/counters/inbox", "data/fstore/items/collab/inbox-seq/")


def without_platform_alerts(work: Path, wrote: list[str]) -> list[str]:
    """``wrote`` less the server's own platform alerts: an alert rule that fired while the file ran (the memory budget squeezed, a slow
    disk) writes a notice to the administrator's inbox, as a server does whatever is asked of it (drill of 2026-11-15). Only when every
    row of every inbox file written is such an alert are the inbox files and its counters left out; a share, a comment or any other
    notice a test made is still a write."""
    boxes = [k for k in wrote if k.startswith(INBOX)]
    if not boxes:
        return wrote
    for k in boxes:
        try:
            rows = json.loads((work / k).read_text(encoding="utf-8")).get("rows") or []
        except (OSError, ValueError):
            return wrote
        if not rows or any(r.get("type") != "alert" or r.get("kind") != "platform" for r in rows):
            return wrote
    return [k for k in wrote if not k.startswith(INBOX) and not k.startswith(INBOX_COUNTERS)]


class StackPool:
    """This worker's real servers (docs/architecture/TEST_HARNESS.md, "The server pool"). Every server a browser test starts through
    ``_stack`` passes here: the pool counts and times the starts (DRISHTI_BROWSER_PROFILE), and keeps at most one idle server, so servers
    never pile up on a worker. A stack asked for with ``shared=True`` is kept when its file is done and handed to the next file on this
    worker that asks for the same settings (same environment, sign-in, heap); any other start stops the idle one first.

    A shared server is read-only for the files that share it: its data folder is fingerprinted when a file gets it and again when the
    file is done; a file that wrote anything there (a saved basket, an upload, a setting) fails in its teardown with the files it wrote,
    and the server is stopped rather than handed on, so no later file ever sees another file's data."""

    def __init__(self):
        self.idle: dict[tuple, tuple] = {}
        self.starts = 0

    def stop_idle(self) -> None:
        for key in list(self.idle):
            gen, _st = self.idle.pop(key)
            next(gen, None)                    # the stack's own teardown: console stopped, server terminated


POOL = StackPool()


def _stop_pool():
    POOL.stop_idle()


atexit.register(_stop_pool)


def _stack(tmp_path_factory, extra_env, work=None, auth=False, heap="768m", shared=False, ready=None, lane=False, own_console=False, fixtures=False):
    """A real server and a console in front of it, from this worker's pool (StackPool): yields the Stack, stops it (or keeps it idle for the
    next file asking the same, when ``shared``) when the caller's fixture ends. ``ready(stack)``: run once after a start, before a shared
    server's folder is fingerprinted (what the server does by itself at start is never counted against the file)."""
    import lane_servers
    if "trading" in (extra_env.get("DRISHTI_PACKS") or ""):          # kind trade's routes are the source-system packs' (pack_views)
        from pack_views import with_source_packs
        extra_env = {**extra_env, "DRISHTI_PACKS": with_source_packs(extra_env["DRISHTI_PACKS"])}
    if lane_servers.enabled() and work is None and (shared or lane or (not extra_env and not auth)):
        # the lane's common server (TEST_HARNESS 3.32): the default set-up, and a shared one whose settings are the profile's own
        # (var_stack.var_server's); the file keeps its own names on it. Any other setting is refused: the file starts its own server.
        profile = lane_profile.profile_of(extra_env)
        if profile is None:
            pytest.fail("a shared server with settings the lane profile does not hold (tools/lane_profile.py): "
                        + ", ".join(sorted(k for k in extra_env if k not in lane_profile.SAME_AS_PROFILE)), pytrace=False)
        if extra_env.get("DRISHTI_DELTA_ROOT"):            # the profile holds the names of the settings; the lake must be the ONE shared lake too
            from var_stack import shared_lake
            if Path(extra_env["DRISHTI_DELTA_ROOT"]).resolve() != shared_lake(tmp_path_factory).resolve():
                pytest.fail(f"a shared server over another lake ({extra_env['DRISHTI_DELTA_ROOT']}): the lane's servers read the one shared lake; "
                            "a lake of a file's own is an own server (wb_live.own_shared_stack)", pytrace=False)
        st = lane_stack(tmp_path_factory, profile)
        if ready:
            ready(st)
        if own_console:      # the file's console reads settings from this process's environment: a console of its own in front of the lane's server
            for url in _console_in_process(st.server, profile in lane_profile.SIGN_IN):
                yield Stack(url, st.work, st.server)
        else:
            yield st
        return
    key = (tuple(sorted(extra_env.items())), auth, heap, fixtures)
    if shared and work is None and key in POOL.idle:
        gen, st = POOL.idle.pop(key)
        POOL.shared_hits = getattr(POOL, "shared_hits", 0) + 1
    else:
        POOL.stop_idle()
        from browser_harness import Phases
        ph = Phases("server-start")
        gen = _own_slot(_start_stack(tmp_path_factory, extra_env, work, auth, heap, fixtures))
        st = next(gen)
        if ready:
            ready(st)
        ph.mark("ready")
        ph.done()
        POOL.starts += 1
    keep = shared and work is None
    before = fingerprint(Path(st.work)) if keep else None
    try:
        yield st
    finally:
        wrote = without_platform_alerts(Path(st.work), written(before, fingerprint(Path(st.work)))) if keep else []
        if wrote:
            next(gen, None)          # never handed on: the next file would see this one's data
            pytest.fail("this file shares its server (shared=True) but wrote to it; a file that changes data starts its own server:\n  "
                        + "\n  ".join(wrote[:20]), pytrace=False)
        if keep:
            POOL.idle[key] = (gen, st)
        else:
            next(gen, None)


#: the drill's own-server slots (tools/lane_servers.py slot("own", OWN_SLOTS); TEST_HARNESS 3.32): a
#: server a file must have to itself waits for one, so the drill never runs more than its profiles' servers plus these
OWN_SLOTS = 3


def _own_slot(gen):
    """``gen`` (a stack's start, its teardown on the next ``next``) run inside one of the drill's own-server slots, held until it is stopped."""
    import lane_servers
    if not lane_servers.enabled():
        yield from gen
        return
    with lane_servers.slot("own", OWN_SLOTS):
        yield from gen


# ---- an own server several files share (the drill design of 2026-12-01 08:46, item 7) -------------------------------------------------
# A setting fixed at start that no profile holds (the demo ticker of the live BI files, a fake SMTP host, the embed host, the trade-grain
# lake) keeps an own server; the files that need the same one are one xdist group (``pytest.mark.xdist_group("own-<name>")`` on each:
# --dist loadgroup runs them on one worker, one after another), and the server is kept on that worker from the group's first file to its
# last (harness_plugin's teardown hook names the next test), inside one of the drill's own-server slots. One start for the group.

#: group -> (key, the stack's generator, the stack): the own server kept on this worker for the next file of its group
_KEPT: dict[str, tuple] = {}


def _group_of(item) -> str | None:
    m = item.get_closest_marker("xdist_group") if item is not None else None
    return str(m.args[0] if m.args else m.kwargs.get("name", "")) if m else None


def stop_kept(group: str | None = None) -> None:
    """Stops the own server kept for ``group`` (every kept one when None)."""
    for g in [g for g in list(_KEPT) if group is None or g == group]:
        _key, gen, _st = _KEPT.pop(g)
        next(gen, None)


atexit.register(stop_kept)


def own_stack(tmp_path_factory, extra_env: dict, auth: bool = False, heap: str = "768m", ready=None):
    """A server of its own, started at once (never the lane's, never the pool's idle one): for :func:`own_group_stack`'s ``make``, which
    holds the own-server slot around it. Yields the stack once; stopped on the next ``next``."""
    gen = _start_stack(tmp_path_factory, extra_env, None, auth, heap)
    st = next(gen)
    try:
        if ready:
            ready(st)
        yield st
    finally:
        next(gen, None)


def own_group_stack(request, group: str, key, make):
    """The own server of ``group`` (an ``xdist_group`` mark the file carries, ``own-<name>``) for this file: the one kept on this worker when
    its ``key`` (the settings) is the same, else ``make()`` (a generator: yields the stack once, stops it on the next ``next``) started inside
    one of the drill's own-server slots. Use as ``yield from own_group_stack(...)`` in a module fixture: when the file is done the server
    is kept if the next test is of the same group, else stopped (the slot let go)."""
    if _group_of(request.node) != group:
        raise ValueError(f"{request.node.nodeid}: an own group server needs the file marked pytest.mark.xdist_group({group!r}), so the "
                         "group's files run on one worker one after another")
    kept = _KEPT.get(group)
    if kept and kept[0] != key:
        stop_kept(group)
        kept = None
    if kept is None:
        POOL.stop_idle()
        stop_kept()                                       # one own server a worker: another group's is never left holding a slot
        gen = _own_slot(make())
        kept = (key, gen, next(gen))
        _KEPT[group] = kept
    try:
        yield kept[2]
    finally:
        import harness_plugin
        if _group_of(harness_plugin.next_item()) != group:
            stop_kept(group)


def _prepare_work(work: Path) -> None:
    """The server's folder: the committed config linked in (the site's own parts never), the module folders beside it."""
    if (ROOT / "config").exists():                 # the server reads config beside where it runs; its data stays in the scratch directory
        (work / "config").mkdir()
        for sub in (ROOT / "config").iterdir():    # each committed part linked; the site's own parts never (SITE_CONFIG)
            if sub.name not in SITE_CONFIG:
                (work / "config" / sub.name).symlink_to(sub)
        site_packs = work / "config" / "packs"      # the site's packs folder: the committed one (if any) and the examples' compute-demo (a pack of
        if site_packs.is_symlink():                 # no module: examples/packs holds it, a test enables it by name)
            site_packs.unlink()
        site_packs.mkdir(exist_ok=True)
        for src in ((ROOT / "config" / "packs").iterdir() if (ROOT / "config" / "packs").is_dir() else []):
            (site_packs / src.name).symlink_to(src)
        if (ROOT / "examples" / "packs" / "compute-demo").is_dir() and not (site_packs / "compute-demo").exists():
            (site_packs / "compute-demo").symlink_to(ROOT / "examples" / "packs" / "compute-demo")
        (work / "config" / "connectors").mkdir()   # empty: the server writes the packs' connector files there at its first start, as in a
                                                   # clean checkout, and a deployed test pack's file lands in the scratch copy
    for name in ("modules", "lib"):                # the module folders (the kernel's packs and jars) beside the config, as the server reads them
        if (ROOT / name).exists() and not (work / name).exists():
            (work / name).symlink_to(ROOT / name, target_is_directory=True)


def _launch_server(work: Path, port: int, extra_env: dict, heap: str, own_session: bool = False, args=()) -> subprocess.Popen:
    env = {"PATH": os.environ.get("PATH", ""), "HOME": str(work), "DRISHTI_PORT": str(port), "DRISHTI_PYTHON": sys.executable,
           "DRISHTI_MARKET_RISK_REQUEST_SECONDS": "300",   # the engine's deadline (30 s by default) is the load's, not the test's; extra_env below wins
           **{k: os.environ[k] for k in ("DRISHTI_DISK_MINFREEGB", "DRISHTI_DISK_MINFREEPERCENT") if k in os.environ}, **extra_env}  # conftest's guard
    # a lake folder given relative (var_stack.own_folders(shared=True): "data/var/official") is a place inside this server's own folder; lake uris
    # must be absolute, so it is resolved against the server's working folder here, one place, before the process starts
    for k, v in list(env.items()):
        if k.startswith(("LAKE_", "DRISHTI_")) and k.endswith(("_ROOT", "_HOT_DIR")) and v and not os.path.isabs(v) and "://" not in v:
            env[k] = str(work / v)
    # the server's heap: 768 MB for a page's worth of data; a file whose server holds a year of VaR history says so (heap="1536m")
    import live_traces
    live_traces.register_server_log(work / "server.log")   # the failure hook saves its tail (live_traces.py)
    return subprocess.Popen(java_cmd(str(JAVA), [f"-Xmx{heap}", *launch(), *args], tmp=work / "jvm-tmp", cwd=work, env=env), cwd=work, env=env,
                            stdout=(work / "server.log").open("w"), stderr=subprocess.STDOUT, start_new_session=own_session)


def _wait_server(proc: subprocess.Popen, port: int, work: Path) -> None:
    """Waits until the server is ready: skips when it exited, fails when it never answers."""
    # a server that is still starting is waited for (on a loaded machine a cold start takes minutes): only one that exited is skipped, and one
    # that never answers fails rather than skipping every test of the file in silence. Ready is Spring's own readiness state, which turns
    # UP only after the start's last step (the distribution's modules installed and recorded in data/modules/registry.json): the web
    # layer answers seconds earlier, and a shared server fingerprinted then saw its own start's registry write as the file's (drill of
    # 2026-11-16), and a page of a module still loading (a domain module's EXP) had no console part yet (as rupaka_stack.wait_ready).
    deadline = time.monotonic() + 600
    while time.monotonic() < deadline:
        if proc.poll() is not None:
            pytest.fail("the server did not start: " + (work / "server.log").read_text()[-400:])
        try:
            urllib.request.urlopen(f"http://127.0.0.1:{port}/actuator/health/readiness", timeout=2).read(10)
            return
        except urllib.error.HTTPError as e:      # 503: listening, still starting
            if e.code != 503:
                return                           # sign-in on (401): the server answering
            time.sleep(0.5)   # wait-ok: polling a server that is still starting
        except OSError:
            time.sleep(0.5)   # wait-ok: polling a server that is still starting
    pytest.fail("the server did not answer within 10 minutes: " + (work / "server.log").read_text()[-400:])


def _console_settings(backend: str, auth: bool):
    from lane_console import console_settings
    return console_settings(backend, auth, TOKEN_SECRET)


def _console_in_process(backend: str, auth: bool):
    """A console in this process (a thread) in front of ``backend``: yields its URL, stops it after."""
    import uvicorn

    from core.app import create_app

    app = create_app(_console_settings(backend, auth))
    cport = free_port("DRISHTI_WB_CONSOLE_PORT")
    server = uvicorn.Server(uvicorn.Config(app, host="127.0.0.1", port=cport, log_level="warning", timeout_graceful_shutdown=2))
    thread = threading.Thread(target=server.run, daemon=True)
    thread.start()
    deadline = time.monotonic() + 20
    while not server.started and time.monotonic() < deadline:
        time.sleep(0.05)
    assert server.started, "the console did not start"
    try:
        yield f"http://127.0.0.1:{cport}"
    finally:
        server.should_exit = True
        thread.join(10)


def fixture_kinds(work: Path) -> None:
    """The neutral trade kinds of the lane fixture (tools/lane_profile.py: ``trade`` and ``trade-valuation`` over 60 trades x 2 days, the pack
    ``test-trades``) in an own server's folder: for a file that needs rows of a kind and no domain module's."""
    config = work / "config"
    lake = work / "test-lake"
    lane_profile.write_lake(lake)
    connectors = config / "connectors"
    connectors.mkdir(parents=True, exist_ok=True)
    (connectors / "test-valuations.yaml").write_text(lane_profile.VALUATION_CONNECTOR.format(root=lake / "risk"), encoding="utf-8")
    (connectors / "test-trades.yaml").write_text(lane_profile.TRADE_CONNECTOR.format(root=lake / "trade"), encoding="utf-8")
    lane_profile.fixture_pack(config)


def _start_stack(tmp_path_factory, extra_env, work=None, auth=False, heap="768m", fixtures=False):
    if jar() is None or not JAVA.exists():
        testenv.missing("needs the server jar (python tools/drishti.py build jar) and JDK 25")
    port = free_port("DRISHTI_WB_SERVER_PORT")
    work = work or tmp_path_factory.mktemp("wb-server")
    _prepare_work(work)
    if fixtures:
        fixture_kinds(work)
    proc = _launch_server(work, port, extra_env, heap)
    try:
        _wait_server(proc, port, work)
        for url in _console_in_process(f"http://127.0.0.1:{port}", auth):
            yield Stack(url, work, f"http://127.0.0.1:{port}")
    finally:
        # a scratch server need not drain: its graceful shutdown waits for requests still open (a page's live channel) and took the full
        # 15 s the tests used to wait on every VaR file; 3 s, then it is killed (its folder is thrown away)
        proc.terminate()
        try:
            proc.wait(3)
        except subprocess.TimeoutExpired:
            proc.kill()
            proc.wait(10)


# ---- the lane's common server (docs/architecture/TEST_HARNESS.md section 3.32) --------------------------------------
# ONE server and one console per lane for every worker, started from the lane profile (tools/lane_profile.py), sign-in on. A test never
# adds settings: lane_stack takes a profile name and nothing else. Each worker signs in once as its own user (t-<lane>-<n>, an
# administrator): its browser contexts carry that session (worker_cookies, added by conftest and browser_harness to every context), and
# its urllib calls to the lane's console and server carry the session and a token (the opener installed by _sign_in_worker).

#: the environment as the test run set it, before any file changed it for a console of its own: the lane console's
_BASE_ENV = clean_env()
#: this worker's signed-in session on the lane's console, once signed in: the cookies every browser context starts with
_WORKER = {"cookies": [], "console": None, "server": None}


def worker_cookies() -> list[dict]:
    """The cookies of this worker's desk user on the lane's console (none before the lane's server is asked for)."""
    return list(_WORKER["cookies"])


def worker_user() -> str:
    """This worker's desk user on the lane's server."""
    return lane_profile.desk_user()


def _lane_base(tmp_path_factory) -> Path:
    import lane_servers
    from browser_harness import run_dir
    return lane_servers.lane_dir(run_dir(tmp_path_factory) / "lane")


def _api(server: str, method: str, path: str, body=None, user: str = "drishti-dev-admin", roles=("admin",)):
    """The lane server's API as ``user`` (a token signed with the profile's secret). Returns (status, json)."""
    from core.auth import mint_token
    data = None if body is None else json.dumps(body).encode()
    req = urllib.request.Request(server + "/api/v1" + path, data, {"Authorization": "Bearer " + mint_token(user, list(roles), lane_profile.TOKEN_SECRET, 300),
                                                                    "Content-Type": "application/json"}, method=method)
    try:
        with urllib.request.build_opener().open(req, timeout=60) as r:
            raw = r.read()
            return r.status, (json.loads(raw) if raw else {})
    except urllib.error.HTTPError as e:
        raw = e.read()
        return e.code, (json.loads(raw) if raw else {})


def seed_cast(server: str) -> None:
    """The profile's roles and users (the BI people, one desk user per worker), once, when the server starts."""
    for role, body in lane_profile.ROLES.items():
        s, r = _api(server, "PUT", f"/admin/role-definitions/{role}", body)
        assert s == 200, (role, r)
    for user, (roles, desk) in lane_profile.users().items():
        s, r = _api(server, "POST", "/admin/users", lane_profile.user_body(user, roles, desk))
        assert s in (200, 201, 409), (user, r)


def _profile_ready(backend: str, console: str) -> None:
    """What a server of the profile does by itself at start is done before any file gets it: the VaR engine answers the bank's VaR (the
    Delta connector comes up a moment after the server), the official exposure capture of the newest date is written, and the connectors that
    were waiting for it have retried (no first request waits out their back-off)."""
    deadline = time.monotonic() + 180
    while time.monotonic() < deadline:
        s, _ = _api(backend, "GET", "/risk/var/scope?scope=BANK")
        if s in (200, 404, 400):
            break
        time.sleep(1)   # wait-ok: polling the VaR engine's first answer, a deadline not a pause
    while time.monotonic() < deadline:
        s, body = _api(backend, "GET", "/risk/exposure/official")
        if s != 404 or "no official exposure record" not in json.dumps(body):
            break
        time.sleep(1)   # wait-ok: polling the server's background capture at start
    _connectors_recovered(backend)


def _connectors_recovered(backend: str, seconds: float = 90, stable: float = 10) -> None:
    """The connectors that read the official results (``var-results``, ``exposure-results``) started before the capture wrote them and wait out
    a retry back-off of about two minutes: with the capture done they are told to retry now (Admin -> Retry, ``POST /admin/retry/connectors``),
    and the server is ready when none is retrying any more. One that keeps failing (a connector to a system that is not there) does not hold the
    start: the wait ends when the set of those retrying has not changed for ``stable`` seconds, or after ``seconds``."""
    s, snap = _api(backend, "GET", "/admin/retry")
    if s != 200 or not snap.get("connectors"):
        return
    _api(backend, "POST", "/admin/retry/connectors")
    deadline = time.monotonic() + seconds
    last, since = None, time.monotonic()
    while time.monotonic() < deadline:
        s, snap = _api(backend, "GET", "/admin/retry")
        retrying = sorted((snap.get("connectors") or {}) if s == 200 else [])
        if not retrying:
            return
        if retrying != last:
            last, since = retrying, time.monotonic()
        elif time.monotonic() - since >= stable:
            return
        time.sleep(1)   # wait-ok: polling the connectors' recovery after a retry-now, a deadline not a pause


def _lane_start(profile: str, lake: Path):
    def start(work: Path) -> dict:
        _prepare_work(work)
        lane_profile.prepare(work, lake)
        port = free_port()
        proc = _launch_server(work, port, lane_profile.env(profile, work, lake), lane_profile.HEAP, own_session=True, args=lane_profile.args(work))
        try:
            _wait_server(proc, port, work)
            backend = f"http://127.0.0.1:{port}"
            if profile in lane_profile.SIGN_IN:
                seed_cast(backend)
        except BaseException:
            proc.kill()
            raise
        con, url = _start_console(work, backend, profile in lane_profile.SIGN_IN, proc)
        _profile_ready(backend, url)
        return {"pids": [proc.pid, con.pid], "url": url, "server": backend, "profile": profile}
    return start


def _start_console(work: Path, backend: str, signin: bool, proc: subprocess.Popen):
    """The console process (lane_console.py) in front of ``backend``, in a session of its own; (its Popen, its URL) once it answers. On a
    failure the server ``proc`` is killed with it."""
    cport = free_port()
    cdir = work / "console"
    env = {**_BASE_ENV, "DRISHTI_CONSOLE_DATA_DIR": str(cdir / "data"), "DRISHTI_CONSOLE_TMP_DIR": str(cdir / "tmp"),
           "DRISHTI_DATA_DIR": str(cdir / "java-data"), "PYTHONPATH": os.pathsep.join([str(CONSOLE), str(Path(__file__).resolve().parent)])}
    env.pop("DRISHTI_CONSOLE_TEST_DATA_PID", None)
    env.pop("DRISHTI_TEST_DATA_DIR_PID", None)
    for k in ("data", "tmp", "java-data"):
        (cdir / k).mkdir(parents=True, exist_ok=True)
    con = subprocess.Popen([sys.executable, str(Path(__file__).resolve().parent / "lane_console.py"), backend, str(cport), "1" if signin else "0",
                            lane_profile.TOKEN_SECRET], cwd=str(CONSOLE), env=env, stdin=subprocess.DEVNULL,
                           stdout=(work / "console.log").open("w"), stderr=subprocess.STDOUT, start_new_session=True)
    url = f"http://127.0.0.1:{cport}"
    deadline = time.monotonic() + 120
    while True:
        if con.poll() is not None or time.monotonic() > deadline:
            proc.kill()
            con.kill()
            pytest.fail("the lane console did not start: " + (work / "console.log").read_text()[-600:])
        try:
            urllib.request.build_opener().open(url + "/healthz", timeout=2).read(10)
            break
        except urllib.error.HTTPError:
            break                                    # answering
        except OSError:
            time.sleep(0.2)   # wait-ok: polling a console that is still starting
    return con, url


def _healthy(state: dict) -> bool:
    try:
        urllib.request.build_opener().open(state["server"] + "/actuator/health/readiness", timeout=5).read(10)
        return True
    except urllib.error.HTTPError as e:
        return e.code == 401
    except OSError:
        return False


class _LaneAuth(urllib.request.BaseHandler):
    """This worker's identity on the lane: its session cookie on a request to the lane's console, a token of its desk user on one to the
    lane's server (unless the request carries its own)."""
    handler_order = 100

    def http_request(self, req):
        url = req.full_url
        if _WORKER["console"] and url.startswith(_WORKER["console"] + "/") and not req.has_header("Cookie"):
            req.add_unredirected_header("Cookie", "; ".join(f"{c['name']}={c['value']}" for c in _WORKER["cookies"]))
        elif _WORKER["server"] and url.startswith(_WORKER["server"] + "/") and not req.has_header("Authorization"):
            from core.auth import mint_token
            req.add_unredirected_header("Authorization", "Bearer " + mint_token(worker_user(), ["admin"], lane_profile.TOKEN_SECRET, 300))
        return req

    https_request = http_request


def _sign_in_worker(st: "Stack") -> None:
    """Signs this worker's desk user in to the lane's console once (the console's own sign-in form): its cookie goes on every browser
    context (worker_cookies) and, with a token for the server, on this process's urllib calls to the lane (_LaneAuth)."""
    if _WORKER["console"] == str(st):
        return
    import http.cookiejar
    import urllib.parse
    jar = http.cookiejar.CookieJar()
    op = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(jar))
    form = urllib.parse.urlencode({"user": worker_user(), "password": lane_profile.PASSWORD, "next": "/t"}).encode()
    req = urllib.request.Request(str(st) + "/login", data=form, headers={"Origin": str(st), "Content-Type": "application/x-www-form-urlencoded"})
    deadline = time.monotonic() + 120
    while True:
        try:
            op.open(req, timeout=60).read()
        except urllib.error.HTTPError:
            pass
        except OSError:
            if time.monotonic() > deadline:
                raise
            time.sleep(1)   # wait-ok: the server behind the console is still coming up
            continue
        got = [c for c in jar if c.name == "drishti_session"]
        if got or time.monotonic() > deadline:
            break
        time.sleep(1)       # wait-ok: sign-in refused while the server is still starting
    assert got, f"the desk user {worker_user()} could not sign in to the lane console {st}"
    _WORKER.update(console=str(st), server=st.server, cookies=[{"name": c.name, "value": c.value, "url": str(st)} for c in got])
    urllib.request.install_opener(urllib.request.build_opener(_LaneAuth()))


def lane_stack(tmp_path_factory, profile: str = "auth", **refused) -> "Stack":
    """The shared server (and console) of ``profile`` (tools/lane_profile.py: auth, the browser lane's; open; in-tree; var-all), started by
    the first process that asks, attached to by every other; on a sign-in profile this worker signed in as its own user (t-<lane>-<n>).
    The registry is tools/lane_servers.py (the drill's, revision 3: one server a profile for the whole drill). Settings, a heap or a folder of a file's own are refused: a file that needs them keeps a
    server of its own and is listed in own-browser-servers.txt."""
    import lane_servers
    if refused:
        raise TypeError(f"lane_stack takes a profile, never settings of a file's own: {sorted(refused)} (TEST_HARNESS 3.32)")
    if profile not in lane_profile.PROFILES:
        raise ValueError(f"no lane profile {profile!r}: one of {lane_profile.PROFILES}")
    if jar() is None or not JAVA.exists():
        testenv.missing("needs the server jar (python tools/drishti.py build jar) and JDK 25")
    from var_stack import shared_lake
    lake = shared_lake(tmp_path_factory)
    key = lane_servers.key_of("wb", profile, lane_profile.HEAP, str(lake))
    st = lane_servers.attach(_lane_base(tmp_path_factory), key, _lane_start(profile, lake), _healthy)
    stack = Stack(st["url"], Path(st["work"]), st["server"])
    if profile in lane_profile.SIGN_IN:
        _sign_in_worker(stack)
    return stack


def lane_rows(server: str, mnemonic: str, limit: int = 200, where: dict | None = None) -> list[dict]:
    """Rows of a kind on a lane server (its mnemonic's table, ``where`` a filter of the query API), as dictionaries: a test that needs an
    entity of the shared lake (a trade to open) takes one from here, never an id written for the demo source."""
    from urllib.parse import quote
    with urllib.request.urlopen(server + f"/api/v1/rdp/kinds/{quote(mnemonic)}", timeout=120) as r:
        table = json.loads(r.read())["table"]
    req = urllib.request.Request(server + f"/api/v1/rdp/tables/{quote(table)}/query", json.dumps({"limit": limit, **({"filter": where} if where else {})}).encode(),
                                 {"Content-Type": "application/json"}, method="POST")
    with urllib.request.urlopen(req, timeout=120) as r:
        page = json.loads(r.read())
    cols = [c["name"] if isinstance(c, dict) else c for c in page.get("columns") or []]
    return [dict(zip(cols, v)) for v in page.get("values") or []]


def post(page, url: str, body: dict) -> dict:
    r = page.request.post(url, data=json.dumps(body), headers={"Content-Type": "application/json"})
    return {**(r.json() if r.headers.get("content-type", "").startswith("application/json") else {}), "http": r.status}


def new_design(page, base: str, name: str, *, sutra: str | None = None, files: dict | None = None, kind: str = "trade") -> str:
    """A Design made through the console: from ``sutra`` or an empty one, with ``files`` ({name: text}) as its samples. Returns its id."""
    made = post(page, base + "/build/designs", {"name": name, "kind": kind, **({"sutra": sutra} if sutra else {"empty": True})})
    assert made["http"] == 201, made
    if files:
        sent = post(page, f"{base}/build/designs/{made['id']}/files", {"files": [{"name": n, "text": t} for n, t in files.items()]})
        assert sent["http"] == 200, sent
    return made["id"]


def showcase_json() -> str:
    return (EXAMPLES / "all-panels-showcase.json").read_text()


def showcase_sutra() -> str:
    return (EXAMPLES / "all-panels-showcase.sutra.yaml").read_text()
