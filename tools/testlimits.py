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

"""A hard time limit on every Python test (owner 2026-12-07: a test running for hours is excessive; a hung one fails in minutes).

Standard library only (``signal.alarm`` plus ``faulthandler``): no plugin to install. A test that runs over its limit fails with the stack of
every thread dumped to stderr and a message naming the limit. The limits: a browser test (marker ``browser``, a file named ``*browser*``, or a
test using a browser fixture) 120 s, any other test 60 s, a test's set-up (a lane server starting) 300 s. A test that legitimately needs more
says so, with a reason, and gets exactly the time it names::

    @pytest.mark.slow_test(seconds=300, reason="loads the 10K-trade sample into the lake")

``slow_test`` without a reason is refused at collection. Linux/macOS only (an alarm signal); on Windows the hooks do nothing.
Limits are overridable for a debugging session: DRISHTI_TEST_TIMEOUT_S, DRISHTI_BROWSER_TEST_TIMEOUT_S, DRISHTI_SETUP_TIMEOUT_S (0 = off)."""
from __future__ import annotations

import faulthandler
import os
import io
import signal
import sys

import pytest

UNIT_S = int(os.environ.get("DRISHTI_TEST_TIMEOUT_S", "60"))
BROWSER_S = int(os.environ.get("DRISHTI_BROWSER_TEST_TIMEOUT_S", "120"))
SETUP_S = int(os.environ.get("DRISHTI_SETUP_TIMEOUT_S", "300"))
#: fixtures that mean the test drives a browser
BROWSER_FIXTURES = frozenset({"page", "pg", "browser", "browsers", "context", "browser_context", "new_page"})
MARKER = ("slow_test(seconds, reason): this test legitimately runs longer than the default limit (browser 120 s, other 60 s); "
          "it gets exactly `seconds`, and `reason` says why (testlimits.py)")


def is_browser(item) -> bool:
    return (item.get_closest_marker("browser") is not None or "browser" in os.path.basename(str(item.fspath)).lower()
            or bool(BROWSER_FIXTURES & set(getattr(item, "fixturenames", ()))))


def limit_for(item) -> int:
    """The seconds the body of ``item`` may run (0: no limit)."""
    slow = item.get_closest_marker("slow_test")
    if slow is not None:
        return int(slow.kwargs.get("seconds", slow.args[0] if slow.args else 0))
    return BROWSER_S if is_browser(item) else UNIT_S


def _limited(item, seconds, what):
    if not seconds or not hasattr(signal, "SIGALRM"):
        yield
        return

    def fire(signum, frame):
        sys.stderr.write(f"\n[testlimits] {item.nodeid}: {what} over {seconds}s; the stack of every thread:\n")
        try:
            faulthandler.dump_traceback(file=sys.stderr, all_threads=True)
        except (OSError, ValueError, io.UnsupportedOperation):   # a captured stderr has no file descriptor: the real one then
            faulthandler.dump_traceback(file=sys.__stderr__, all_threads=True)
        raise pytest.fail.Exception(f"{item.nodeid}: its {what} ran over {seconds}s (a wait that never ends; a test that needs more says so with "
                                    f"@pytest.mark.slow_test(seconds=..., reason=...))")

    old = signal.signal(signal.SIGALRM, fire)
    signal.alarm(seconds)
    try:
        yield
    finally:
        signal.alarm(0)
        signal.signal(signal.SIGALRM, old)


class Limits:
    """The hooks, registered by name (a conftest may have hooks of its own)."""

    @pytest.hookimpl(hookwrapper=True)
    def pytest_runtest_setup(self, item):
        slow = item.get_closest_marker("slow_test")   # a class whose set-up legitimately runs long says so with the same marker
        yield from _limited(item, max(SETUP_S, limit_for(item)) if slow is not None else SETUP_S, "set-up")

    @pytest.hookimpl(hookwrapper=True)
    def pytest_runtest_call(self, item):
        yield from _limited(item, limit_for(item), "run")

    def pytest_collection_modifyitems(self, config, items):
        for item in items:
            slow = item.get_closest_marker("slow_test")
            if slow is not None and not (slow.kwargs.get("reason") and slow.kwargs.get("seconds")):
                raise pytest.UsageError(f"{item.nodeid}: @pytest.mark.slow_test needs seconds= and reason=")


def register(config) -> None:
    """Adds the marker and the hooks (once)."""
    config.addinivalue_line("markers", MARKER)
    if not config.pluginmanager.has_plugin("drishti-test-limits"):
        config.pluginmanager.register(Limits(), "drishti-test-limits")
