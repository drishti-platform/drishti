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

"""The tools' tests: the Java resolver's answers the tools read (tools/resolved.py) are cached in the test process's own folder
(``DRISHTI_RESOLVED_CACHE``), inherited by the tools a test starts, never under the repository's data/tmp/resolved, which the drill
checks is left unchanged (docs/architecture/TEST_HARNESS.md, section 3.15)."""
import atexit
import os
import shutil
import tempfile

import tmpguard
from tmpguard import pytest_sessionfinish  # noqa: F401 - the session end: its temp folder removed (tools/tmpguard.py)

tmpguard.install()      # first: every temp path of this session, its workers and its children is inside one folder removed at the end
import testenv  # noqa: E402
import testneeds  # noqa: E402
import sdkwheel  # noqa: E402,F401 - the pinned Drishti API wheel on the path for every tools test (tools/sdkwheel.py)

import liveports  # noqa: E402

testenv.scrub()         # E6: the caller's DRISHTI_* (the owner's stack) never reach a test or a tool it starts (tools/testenv.py)
liveports.install()      # a test never connects to the owner's live ports, also by the LAN address (tools/liveports.py)

# B4 (docs/architecture/TEST_HARNESS.md 3.35): a lake a tools test builds is tiny (a builder test's own, under its tmp_path), so its build
# takes one CPU: lake demo runs one loader JVM with one writer (tools/lake/demo.py cpu_budget). The ONE shared lake is the gate's, never a
# lane's; a test that checks the budget itself patches the variable.
os.environ["DRISHTI_LAKE_BUILD_THREADS"] = "1"

if not os.environ.get("DRISHTI_RESOLVED_CACHE"):
    _RESOLVED = tempfile.mkdtemp(prefix="drishti-resolved-")
    os.environ["DRISHTI_RESOLVED_CACHE"] = _RESOLVED
    atexit.register(shutil.rmtree, _RESOLVED, True)
_OWNER = "DRISHTI_TEST_DATA_DIR_PID"
if os.environ.get(_OWNER) != str(os.getpid()):   # a caller's DRISHTI_DATA_DIR is never honoured
    # the module boot of every Java command the tests start unpacks the packages into <data>/cache/modules: that data folder is this
    # process's own (also when the drill has set DRISHTI_RESOLVED_CACHE), never the repository's data/, which the drill checks is left unchanged
    _DATA = tempfile.mkdtemp(prefix="drishti-data-")
    os.environ["DRISHTI_DATA_DIR"] = _DATA
    os.environ[_OWNER] = str(os.getpid())
    atexit.register(shutil.rmtree, _DATA, True)
    # DRISHTI_DATA_DIR outside the checkout is ignored by the commands (the trust rule), so it does not keep a command's scratch (<data>/tmp/cli: the JVM's
    # temp folder, the data folder CliLauncher makes in it, the sqlite-jdbc library) out of <checkout>/data: DRISHTI_TMP_DIR does, for every test
    # that runs a command in this process; a test that names its own (env=...) is unaffected
    _TMP = tempfile.mkdtemp(prefix="drishti-tmp-")
    os.environ["DRISHTI_TMP_DIR"] = _TMP
    atexit.register(shutil.rmtree, _TMP, True)


def pytest_sessionstart(session):
    """R2: refuse a session over packages older than their module folders (the tests would pass on old content), naming the fix."""
    testneeds.register(session.config)                               # the inputs the selected tests read (tools/testneeds.py)
    if os.environ.get("PYTEST_XDIST_WORKER"):
        return                                                       # the controller already asked
    import sys
    from pathlib import Path
    launch = str(Path(__file__).resolve().parents[1] / "tools" / "launch")
    tools = str(Path(__file__).resolve().parents[1] / "tools")
    for d in (tools, launch):
        if d not in sys.path:
            sys.path.insert(0, d)
    import modulesbuild
    said = modulesbuild.session_refusal(Path(__file__).resolve().parents[1])
    if said:
        import pytest
        pytest.exit(said, returncode=3)


import pytest  # noqa: E402


@pytest.fixture(autouse=True)
def _tests_home(tmp_path_factory, monkeypatch):
    """E7: the tools' tests run with their own HOME and USERPROFILE, so ``drishti.py`` never reads the caller's ``~/drishti-envs/dev.ini``
    or writes ``~/.cache/drishti``. The caches the tests still want (uv, Playwright) are the caller's own, named in the environment."""
    # the caches the tests still want from the real home (uv, Playwright) come from the caller's environment only: the drill's env file sets
    # UV_CACHE_DIR and PLAYWRIGHT_BROWSERS_PATH explicitly; nothing here builds a hidden path
    for name in ("UV_CACHE_DIR", "PLAYWRIGHT_BROWSERS_PATH"):
        if os.environ.get(name):
            monkeypatch.setenv(name, os.environ[name])
    home = tmp_path_factory.mktemp("home")
    monkeypatch.setenv("HOME", str(home))
    monkeypatch.setenv("USERPROFILE", str(home))


@pytest.fixture(autouse=True)
def _no_data_dir_from_an_earlier_test(monkeypatch):
    """A command's ``--data-dir`` holds for the rest of its process (lakeconfig.use_data_dir: DRISHTI_DATA_DIR and the module's override). The
    drill's tools lanes run many files per process (pytest-xdist), so each test starts from the caller's data folder, never one an earlier test
    named: the variable is restored after the test and the override cleared before it."""
    import sys
    if os.environ.get("DRISHTI_DATA_DIR") is None:
        monkeypatch.delenv("DRISHTI_DATA_DIR", raising=False)
    else:
        monkeypatch.setenv("DRISHTI_DATA_DIR", os.environ["DRISHTI_DATA_DIR"])
    lc = sys.modules.get("lakeconfig")
    if lc is not None and getattr(lc, "_OVERRIDE", ""):
        monkeypatch.setattr(lc, "_OVERRIDE", "")
        if hasattr(lc, "_table"):
            lc._table.cache_clear()


import testlimits  # noqa: E402


def pytest_configure(config):
    testlimits.register(config)     # a test over its time limit fails with a stack dump (tools/testlimits.py)
