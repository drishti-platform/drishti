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

"""How the console's tests are handed to pytest-xdist workers (docs/architecture/TEST_HARNESS.md, "Distribution by test").

The browser lane runs with ``--dist loadgroup``. Every test is a work unit of its own when it is marked ``spread`` (a small,
independent test that needs only the per-worker fixtures: the worker's browser, its stand-in console, the shared pack views); every
other test is grouped with the rest of its file (``xdist_group`` = the file), so a file that starts its own server or keeps state
between its tests still runs on one worker, in order, as under ``--dist loadfile``. The spread tests are queued after the file groups:
the groups are long and the planner orders them longest first, the spread tests are seconds each and fill the workers at the end.

Under any other ``--dist`` (the other lane, the gate) the marks change nothing. Imported by conftest.py, which re-exports the hooks."""
from __future__ import annotations

import os
import signal
from pathlib import Path

import pytest

MARKERS = (
    "spread: a small independent test; under --dist loadgroup it is a work unit of its own (TEST_HARNESS.md)",
    "browser: drives a browser (informational)",
    "xdist_group(name): run with the other tests of that group on one worker",
    "pristine: reads the lane's common server before any other test saved anything there (the page walk, the visual snapshots: shipped content only); the drill runs -m pristine first (TEST_HARNESS 3.32)",
    "serial: changes server-wide state on the lane's server (TEST_HARNESS.md, \"Lane servers\"): the drill runs it after the parallel run, -n 0, and it restores what it changed",
)


#: the test this worker runs next (pytest_runtest_teardown's ``nextitem``), known while the current test's fixtures are torn down: an own
#: server a group of files shares is kept for it when it is of the same group (wb_live.own_group_stack)
_NEXT: dict = {"item": None}


def next_item():
    """The test this worker runs after the one being torn down (None: the last, or not known)."""
    return _NEXT["item"]


@pytest.hookimpl(tryfirst=True)
def pytest_runtest_teardown(item, nextitem):
    _NEXT["item"] = nextitem


#: a test that runs longer than this fails (a hang then costs the test, not the drill); the setup of a test (a session server starting) gets the
#: longer limit. 0 turns the limit off. Linux/macOS: it is an alarm signal; on Windows the hooks do nothing.
TEST_LIMIT_S = int(os.environ.get("DRISHTI_TEST_TIMEOUT_S", "600"))
SETUP_LIMIT_S = int(os.environ.get("DRISHTI_SETUP_TIMEOUT_S", "900"))


def _limited(item, seconds, what):
    """Run until the block ends with an alarm of ``seconds`` that fails the test with a message saying where it stood."""
    if not seconds or not hasattr(signal, "SIGALRM"):
        yield
        return

    def fire(signum, frame):
        raise pytest.fail.Exception(f"{item.nodeid}: its {what} ran over {seconds}s (DRISHTI_TEST_TIMEOUT_S / DRISHTI_SETUP_TIMEOUT_S): a wait that never ends")

    old = signal.signal(signal.SIGALRM, fire)
    signal.alarm(seconds)
    try:
        yield
    finally:
        signal.alarm(0)
        signal.signal(signal.SIGALRM, old)


class _Limits:
    """The two hooks, registered by name in :func:`pytest_configure` (conftest.py has a ``pytest_runtest_setup`` of its own)."""

    @pytest.hookimpl(hookwrapper=True)
    def pytest_runtest_setup(self, item):
        yield from _limited(item, SETUP_LIMIT_S, "set-up")

    @pytest.hookimpl(hookwrapper=True)
    def pytest_runtest_call(self, item):
        yield from _limited(item, TEST_LIMIT_S, "run")


def configure(config) -> None:
    for m in MARKERS:
        config.addinivalue_line("markers", m)


def _set_nodeid(item, nodeid: str) -> None:
    """Sets a test's node id on any pytest: the structured ``_id`` (pytest 9.2) or ``_nodeid`` (before)."""
    if hasattr(item, "_id"):
        from _pytest.nodeid import coerce_node_id
        item._id = coerce_node_id(nodeid)
    else:
        item._nodeid = nodeid


def group_and_order(config, items: list) -> None:
    """Under --dist loadgroup: the file group on every test that is not spread, and the spread tests last (stable otherwise)."""
    if not (getattr(config.option, "loadgroup", False) or getattr(config.option, "dist", "") == "loadgroup"):
        return
    for item in items:
        if item.get_closest_marker("spread"):
            continue
        if not item.get_closest_marker("xdist_group"):
            item.add_marker(pytest.mark.xdist_group(name=Path(str(item.fspath)).name))
        # the group as xdist's scheduler reads it: the node id's "@group" suffix. pytest-xdist 3.8 writes it to item._nodeid, which
        # pytest 9.2 no longer reads (the id is item._id), so --dist loadgroup grouped nothing: a file's tests went to every worker
        # and each started the file's module fixtures (its servers) again (found 2026-11-22). Written here the way pytest reads it.
        if "@" not in item.nodeid:
            names = sorted({str(m.args[0] if m.args else m.kwargs.get("name", "default")) for m in item.iter_markers("xdist_group")})
            _set_nodeid(item, f"{item.nodeid}@{'_'.join(names)}")
    items.sort(key=lambda it: 1 if it.get_closest_marker("spread") else 0)


@pytest.hookimpl(tryfirst=True)
def pytest_collection_modifyitems(config, items):
    group_and_order(config, items)


def pytest_configure(config):
    configure(config)
    if not config.pluginmanager.has_plugin("drishti-test-limits"):
        config.pluginmanager.register(_Limits(), "drishti-test-limits")


def pytest_sessionfinish(session, exitstatus):
    """The session's end (the controller and every xdist worker): the lane servers this process holds are let go of, the last one out stops
    them (tools/lane_servers.py; item 24: no server outlives its run), then the controller's temp folder is removed (tools/tmpguard.py).
    conftest.py imports THIS hook: a second ``pytest_sessionfinish`` imported beside tmpguard's replaced one (item 34)."""
    try:
        import lane_servers
        lane_servers.pytest_sessionfinish(session, exitstatus)
    except Exception:  # noqa: BLE001 - a cleanup never fails the run
        pass
    import tmpguard
    tmpguard.pytest_sessionfinish(session, exitstatus)
