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


"""Failure details the moment a test fails (owner rule 2026-11-30; docs/architecture/TEST_HARNESS.md, "Live failures").

``pytest_runtest_makereport`` appends one block per failed setup or call to the live file (``$DRILL_LIVE_FAILURES``, else
``<run folder>/live-failures.log``, shared by the xdist workers, flushed and fsynced at once): a header line
``FAILED <nodeid> <worker> <time>`` and the short traceback (60 lines at most). For a browser test it also saves, into
``<failures folder>/<safe nodeid>/`` (``$DRILL_FAILURES_DIR``, else ``failures`` beside the live file): a screenshot of each open page,
the pages' console errors, the last 200 lines of the test's server logs and, when ``DRISHTI_LIVE_TRACE=1``, the Playwright trace.
Nothing here can fail a test: every step is caught and its error written to the live file instead. Test tooling only."""
from __future__ import annotations

import contextlib
import os
import re
import shutil
import time
from pathlib import Path

import pytest

MAX_TRACEBACK_LINES = 60
LOG_TAIL_LINES = 200
LIVE_TRACE = os.environ.get("DRISHTI_LIVE_TRACE", "") == "1"   # Playwright tracing: off unless asked (it costs a zip per context)

PAGES: list = []            # sync pages opened since the current test began (weak use: closed pages are skipped)
CONTEXTS: list = []         # sync contexts with tracing started
FAULTS: list = []           # Faults objects of the current test (risk_engine_stack.Faults)
SERVER_LOGS: list[Path] = []   # server and console logs of the stacks this worker started (wb_live)
STATE = {"nodeid": "", "folder": None}
_ERRORS: dict[int, list[str]] = {}


# ---- where things go -------------------------------------------------------------------------------------------------------------------

def live_file(config=None) -> Path:
    env = os.environ.get("DRILL_LIVE_FAILURES")
    if env:
        return Path(env)
    base = None
    with contextlib.suppress(Exception):
        base = config._tmp_path_factory.getbasetemp()
    base = base or Path(os.environ.get("TMPDIR", ".")) / "drishti-live"
    if os.environ.get("PYTEST_XDIST_WORKER"):
        base = base.parent
    return base / "shared" / "live-failures.log"


def failures_dir(config=None) -> Path:
    env = os.environ.get("DRILL_FAILURES_DIR")
    return Path(env) if env else live_file(config).parent / "failures"


def safe_name(nodeid: str) -> str:
    return re.sub(r"[^A-Za-z0-9._-]+", "_", nodeid.split("@")[0])[-150:].strip("_") or "test"


def append(text: str, config=None) -> None:
    """Appends at once: one write, flushed and fsynced, so a tail sees the block when the failure happens."""
    path = live_file(config)
    path.parent.mkdir(parents=True, exist_ok=True)
    with open(path, "a", encoding="utf-8") as fh:
        fh.write(text if text.endswith("\n") else text + "\n")
        fh.flush()
        os.fsync(fh.fileno())


def tail(path: Path, n: int = LOG_TAIL_LINES) -> str:
    try:
        return "".join(path.read_text(encoding="utf-8", errors="replace").splitlines(True)[-n:])
    except OSError as e:
        return f"(cannot read {path}: {e})\n"


# ---- registries (called from the harness: tests never call them) ---------------------------------------------------------------------

def register_server_log(path) -> None:
    p = Path(path)
    if p not in SERVER_LOGS:
        SERVER_LOGS.append(p)


def register_faults(faults) -> None:
    FAULTS.append(faults)


def register_page(page) -> None:
    """A sync page: kept for the failure screenshot, its console errors recorded (a list append per message)."""
    if any(p is page for p in PAGES):
        return
    PAGES.append(page)
    errors = _ERRORS.setdefault(id(page), [])
    with contextlib.suppress(Exception):
        page.on("pageerror", lambda e: errors.append(f"pageerror: {e}"))
        page.on("console", lambda m: errors.append(f"console: {m.text}") if m.type == "error" else None)


def register_context(ctx) -> None:
    """A sync context: tracing started when DRISHTI_LIVE_TRACE=1; the trace is written when the context closes and kept on failure."""
    if not LIVE_TRACE:
        return
    with contextlib.suppress(Exception):
        ctx.tracing.start(screenshots=True, snapshots=True)
        CONTEXTS.append(ctx)


def install_sync_close() -> None:
    """BrowserContext.close writes the trace of a traced context to the pending folder first (kept by the failure hook, else purged)."""
    try:
        from playwright.sync_api import BrowserContext
    except ImportError:
        return
    if getattr(BrowserContext, "_drishti_live_trace", False):
        return
    close = BrowserContext.close

    def wrapped(self, *a, **k):
        if self in CONTEXTS:
            with contextlib.suppress(Exception):
                CONTEXTS.remove(self)
                pending = pending_dir()
                pending.mkdir(parents=True, exist_ok=True)
                self.tracing.stop(path=str(pending / f"trace-{id(self)}.zip"))
        return close(self, *a, **k)

    BrowserContext.close = wrapped
    BrowserContext._drishti_live_trace = True


def pending_dir() -> Path:
    return Path(os.environ.get("TMPDIR", ".")) / f"drishti-live-trace-{os.getpid()}"


# ---- saving ----------------------------------------------------------------------------------------------------------------------------

def folder_for(nodeid: str, config=None) -> Path:
    d = failures_dir(config) / safe_name(nodeid)
    d.mkdir(parents=True, exist_ok=True)
    return d


async def save_async_page(page, error) -> None:
    """Screenshot and console errors of an async page whose test raised, before the harness resets the context. Never raises."""
    try:
        nodeid = STATE["nodeid"] or "unknown-test"
        d = folder_for(nodeid)
        n = len(list(d.glob("page-*.png"))) + 1
        with contextlib.suppress(Exception):
            await page.screenshot(path=str(d / f"page-{n}.png"), full_page=True, timeout=10000)
        lines = [f"url: {page.url}", f"raised: {type(error).__name__}: {str(error)[:300]}"]
        lines += [f"errors: {e}" for e in getattr(page, "errors", [])]
        lines += [f"network: {e}" for e in getattr(page, "network", [])]
        with open(d / f"page-{n}-console.txt", "w", encoding="utf-8") as fh:
            fh.write("\n".join(lines) + "\n")
    except Exception as e:  # noqa: BLE001
        with contextlib.suppress(Exception):
            append(f"live_traces: async page capture failed: {e!r}")


def save_browser_details(item, rep) -> list[str]:
    """Writes the failure folder of a test; returns its lines for the live block (what was saved)."""
    d = folder_for(item.nodeid, item.config)
    said = []
    shot = 0
    for page in list(PAGES):
        try:
            if page.is_closed():
                continue
            shot += 1
            page.screenshot(path=str(d / f"page-{shot}.png"), full_page=True, timeout=10000)
            errs = _ERRORS.get(id(page), [])
            (d / f"page-{shot}-console.txt").write_text(f"url: {page.url}\n" + "\n".join(errs) + "\n", encoding="utf-8")
        except Exception as e:  # noqa: BLE001
            said.append(f"  page {shot}: not saved ({str(e).splitlines()[0] if str(e) else e!r})")
    faults = [e for f in FAULTS for e in getattr(f, "errors", [])]
    if faults:
        (d / "faults.txt").write_text("\n".join(faults) + "\n", encoding="utf-8")
    for i, log in enumerate(SERVER_LOGS[-3:], 1):
        if log.exists():
            (d / f"{log.name.split('.')[0]}-{i}-last{LOG_TAIL_LINES}.log").write_text(f"# {log}\n" + tail(log), encoding="utf-8")
    pend = pending_dir()
    for ctx in list(CONTEXTS):                    # contexts still open: stop their traces into the folder now
        with contextlib.suppress(Exception):
            ctx.tracing.stop(path=str(d / f"trace-{id(ctx)}.zip"))
            CONTEXTS.remove(ctx)
    if pend.is_dir():
        for z in pend.glob("trace-*.zip"):
            with contextlib.suppress(Exception):
                shutil.move(str(z), str(d / z.name))
    files = sorted(p.name for p in d.iterdir())
    said.append(f"  saved in {d}: {', '.join(files) if files else '(nothing)'}")
    return said


def reset_for_test(nodeid: str) -> None:
    PAGES.clear()
    FAULTS.clear()
    CONTEXTS.clear()
    _ERRORS.clear()
    STATE["nodeid"] = nodeid
    with contextlib.suppress(Exception):
        shutil.rmtree(pending_dir(), ignore_errors=True)


# ---- the hooks ------------------------------------------------------------------------------------------------------------------------

@pytest.hookimpl(tryfirst=True)
def pytest_runtest_logstart(nodeid, location):
    with contextlib.suppress(Exception):
        reset_for_test(nodeid)


@pytest.hookimpl(hookwrapper=True)
def pytest_runtest_makereport(item, call):
    outcome = yield
    try:
        rep = outcome.get_result()
        if rep.when not in ("setup", "call") or not rep.failed:
            return
        worker = os.environ.get("PYTEST_XDIST_WORKER", "main")
        head = f"FAILED {item.nodeid.split('@')[0]} {worker} {time.strftime('%Y-%m-%d %H:%M:%S')}" + (" (setup)" if rep.when == "setup" else "")
        body = rep.longreprtext.splitlines() if getattr(rep, "longrepr", None) else []
        if len(body) > MAX_TRACEBACK_LINES:
            body = body[:MAX_TRACEBACK_LINES // 2] + [f"... ({len(body) - MAX_TRACEBACK_LINES} lines cut)"] + body[-MAX_TRACEBACK_LINES // 2:]
        extra = []
        try:
            extra = save_browser_details(item, rep) if (PAGES or FAULTS or SERVER_LOGS or _async_saved(item)) else []
        except Exception as e:  # noqa: BLE001
            extra = [f"  live_traces: saving details failed: {e!r}"]
        append("\n".join([head, *body, *extra]) + "\n", item.config)
    except Exception as e:  # noqa: BLE001 - the hook never fails a test
        with contextlib.suppress(Exception):
            append(f"live_traces: hook error on {getattr(item, 'nodeid', '?')}: {e!r}", item.config)


def _async_saved(item) -> bool:
    d = failures_dir(item.config) / safe_name(item.nodeid)
    return d.is_dir()
