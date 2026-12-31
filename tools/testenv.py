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
"""The one environment scrub of the test harness (E6): a test, a stack fixture or a tool a test starts never inherits the caller's
``DRISHTI_*`` settings (the owner's stack: its data folder, ports, packs, routes, secrets).

* ``scrub()`` runs at the top of the conftests, in the pytest controller (workers inherit the clean environment): it deletes every
  ``DRISHTI_*`` that is not a harness variable (a name the harness itself reads or the drill sets: ``HARNESS_KEEP``).
* ``clean_env(**more)`` is the environment a server or console subprocess of a test gets: a scrubbed copy of ``os.environ`` plus ``more``.
  Hand-copying ``dict(os.environ, ...)`` is refused by ``drishti-console/tests/test_clean_env_guard.py``.
Standard library only.
"""
from __future__ import annotations

import os
import re
from collections.abc import Mapping, MutableMapping

#: harness variables: the drill sets them or a test or helper reads them as an opt-in input (never a product setting); the *_HOME ones name a sibling checkout
#: (the drill's folders have no sibling layout, so the tests that need the engines' worker package, the AI examples or Rachana's sources read them)
HARNESS_KEEP = frozenset({
    "DRISHTI_PYTHON", "DRISHTI_OTHER_PYTHON", "DRISHTI_JAVA_HOME", "DRISHTI_LAKE_CACHE", "DRISHTI_LAKE_HASH", "DRISHTI_RESOLVED_CACHE", "DRISHTI_PAGELOAD_LOG",
    "DRISHTI_LAKE_NO_BUILD", "DRISHTI_SERVERS_DIR",   # the drill: no lane builds a lake; the ONE registry of the shared servers (TEST_HARNESS 3.32)
    "DRISHTI_MAIN_CHECKOUT", "DRISHTI_LOCAL_MAVEN_REPO", "DRISHTI_UI_DESIGNER", "DRISHTI_DEMO_LAKE",
    "DRISHTI_CAPTURES", "DRISHTI_COUNT_TABLE", "DRISHTI_BINDING_MAP", "DRISHTI_DZ_BASE", "DRISHTI_RECIPES_OUT", "DRISHTI_WAVEC_REUSE",
    "DRISHTI_PG_URL", "DRISHTI_PG_PASSWORD", "DRISHTI_DOCTOR_PORTS", "DRISHTI_SCRATCH_PORTS", "DRISHTI_ANYWHERE_TMP", "DRISHTI_PYTEST_TMP",
    "DRISHTI_HAMMER_TOKEN", "DRISHTI_CI_TOKEN", "DRISHTI_LOADER_SECRET_1", "DRISHTI_AWS_ENV", "DRISHTI_API_REPO", "DRISHTI_EXAMPLES_JAVA_CP",
    "DRISHTI_VAR_REG_LAKE", "DRISHTI_FLIGHT_URL", "DRISHTI_TOOLS_HOME", "DRISHTI_RISK_HOME", "DRISHTI_API_HOME", "DRISHTI_ENGINES_HOME", "DRISHTI_AI_HOME", "DRISHTI_RACHANA_HOME", "DRISHTI_COMPUTE_FILE", "DRISHTI_CONSOLE_URL", "DRISHTI_HARNESS_SCRUBBED", "DRISHTI_TESTENV",
    "DRISHTI_BANKING_MODULE", "DRISHTI_LARGE_EXPOSURES_MODULE", "DRISHTI_GOLDEN_REQUIRED", "DRISHTI_ELEMENTS_KINDS",   # GenUiGoldenAppTest (the drill sets them)
    "DRISHTI_MINIO_BIN",   # the MinIO binary of the S3 tests (tools/lake/s3sim.py and the Java testkit's MinioServer read it)
})
HARNESS_KEEP_PREFIX = ("DRISHTI_DRILL_", "DRISHTI_LANE_", "DRISHTI_SNAPSHOT_", "DRISHTI_SWEEP_", "DRISHTI_PAGEWALK_", "DRISHTI_SHOT",
                       "DRISHTI_TEST_", "DRISHTI_LIVE_", "DRISHTI_FIRSTRUN_", "DRISHTI_BROWSER", "DRISHTI_AUDIT_", "DRISHTI_ARROW_BENCH",
                       "DRISHTI_FIGURES_", "DRISHTI_FAKE_", "DRISHTI_ELEMENTS_RESULTS", "DRISHTI_T3")
#: a harness-chosen port of a stack (DRISHTI_RUPAKA_REPORT_SERVER_PORT, DRISHTI_ELEMENTS2_HOST_PORT, ...), and a docs-shot switch (DRISHTI_*_SHOTS)
_HARNESS_RE = re.compile(r"^DRISHTI_[A-Z0-9]+(_[A-Z0-9]+)*_(SERVER|CONSOLE|HOST)_PORT$|^DRISHTI_[A-Z_]*SHOTS(_[A-Z_]+)?$")


#: set by ``scrub()`` on ``os.environ``: from then on every ``DRISHTI_*`` in it is the harness's own
SCRUBBED = "DRISHTI_HARNESS_SCRUBBED"


def is_harness(name: str) -> bool:
    return name in HARNESS_KEEP or name.startswith(HARNESS_KEEP_PREFIX) or bool(_HARNESS_RE.match(name))


def scrubbed(environ: Mapping[str, str]) -> dict[str, str]:
    """``environ`` without the ``DRISHTI_*`` settings that are not harness variables."""
    return {k: v for k, v in environ.items() if not k.startswith("DRISHTI_") or is_harness(k)}


def scrub(environ: MutableMapping[str, str] | None = None) -> list[str]:
    """Delete the caller's product settings from ``environ`` (default ``os.environ``); a pytest-xdist worker leaves the controller's
    already clean environment alone. Returns the names removed (sorted)."""
    env = os.environ if environ is None else environ
    if environ is None and env.get("PYTEST_XDIST_WORKER"):
        return []
    gone = sorted(k for k in env if k.startswith("DRISHTI_") and not is_harness(k))
    for k in gone:
        del env[k]
    if environ is None:
        env[SCRUBBED] = "1"      # the conftests' own settings that follow (data folders, backend url, disk guard) are the harness's: clean_env keeps them
    return gone


def clean_env(**more: str) -> dict[str, str]:
    """The environment of a server, console or tool a test starts: this process's plus ``more``. After ``scrub()`` (the conftests) every
    ``DRISHTI_*`` in it is the harness's, so it is copied whole; a process that never scrubbed (a tool run by hand) gets it scrubbed here."""
    env = dict(os.environ) if os.environ.get(SCRUBBED) else scrubbed(os.environ)
    env.update(more)
    return env


#: the only DRISHTI_* a test that runs a release the way an operator does (an unpacked install, a modules folder beside a jar) passes on: the
#: interpreter, the Java and the caches the drill prepared; every other setting comes from the install's own folders
INSTALL_KEEP = frozenset({"DRISHTI_JAVA_HOME", "DRISHTI_LAKE_CACHE", "DRISHTI_PYTHON", "DRISHTI_RESOLVED_CACHE"})


def install_env(home: str | os.PathLike[str] | None = None, **more: str) -> dict[str, str]:
    """The environment of an operator's command in a test (as ``tools/drillkit/dropin.clean_env``): no ``DRISHTI_*`` but ``INSTALL_KEEP``; with
    ``home`` the home folder is that scratch folder (the caller's the real settings folder and cache folder are never read), the Python's user site
    and uv's cache (UV_CACHE_DIR, when the caller sets it) kept."""
    env = {k: v for k, v in os.environ.items() if not k.startswith("DRISHTI_") or k in INSTALL_KEEP}
    if home is not None:
        real = env.get("HOME") or os.path.expanduser("~")
        env.setdefault("PYTHONUSERBASE", os.path.join(real, ".local"))
        os.makedirs(home, exist_ok=True)
        env["HOME"] = env["USERPROFILE"] = str(home)
    env.update(more)
    return env


#: the roots the conftests export to every test process (tools/conftest.py, drishti-console/tests/conftest.py): a test's own data and temp folders
CONFTEST_ROOTS = ("DRISHTI_DATA_DIR", "DRISHTI_TMP_DIR", "DRISHTI_MODULES_HOME", "DRISHTI_HOME", "DRISHTI_TEST_DATA_DIR_PID")


def settings_env(**more: str) -> dict[str, str]:
    """The environment of a command whose roots a test names in a SETTINGS FILE it wrote (``drishti.data.dir=...``): command line > environment > settings file, so the
    roots the conftest exports would beat the file the test names (test-kit review 2026-12-15, item 5: the pack-make and lake tests). ``clean_env`` without them."""
    env = clean_env(**more)
    for name in CONFTEST_ROOTS:
        if name not in more:
            env.pop(name, None)
    return env


def in_drill() -> bool:
    """True when the test runs inside tools/drill.sh (it exports DRILL_COMMIT to every lane)."""
    return bool(os.environ.get("DRILL_COMMIT"))


def missing(reason: str):
    """A test that needs an artefact the machine lacks (the server jar, a JDK, Playwright's Chromium, a built lake): a developer's run skips it with
    the reason; a drill FAILS it with the reason, because a lane that skipped its tests is green having proved nothing."""
    import pytest
    if in_drill():
        pytest.fail(f"drill: {reason}", pytrace=False)
    pytest.skip(reason)
