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
"""What the console and tools tests need from the machine, checked before they run: a run over an incomplete environment is refused with one
line per missing item, instead of ending in failures that read like product failures.

* A test says what it reads with a marker (``NEEDS`` below): ``@pytest.mark.needs_jar``, or ``pytestmark = pytest.mark.needs_jar`` for a
  file. Only the items of the SELECTED tests are asked for, so a run of tests that need nothing runs anywhere.
* A selected test with a missing input: the session does not run (exit code 4), and prints ``lane-env: MISSING <item>: <why and what to
  do>`` per item: the items and the lines are those of the index kit's ``release/lane_env.py`` (its ``--fix`` supplies most of them).
* ``DRISHTI_TESTENV=skip-missing`` deselects the tests with a missing input instead, and prints how many.

An item is looked for where the tests read it: the variable, else the folder beside this checkout. ``TMPDIR`` is never missing: tools/tmpguard.py
moves a temporary folder under /tmp beside the checkout. Standard library only (pytest is the caller's).
"""
from __future__ import annotations

import json
import os
import re
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
JDK = "/usr/lib/jvm/java-25-openjdk-amd64"
JAR = "drishti-server-*-exec.jar"
BUNDLE = Path("js/packages/rachana/dist/rachana.runtime.js")
OPT_OUT, SKIP = "DRISHTI_TESTENV", "skip-missing"
KERNEL_API = ("com", "ash", "drishtiplatform", "api", "drishti-kernel-api")
ENGINES = "drishti-platform-engines"
#: variable: (the folders looked for beside the checkout, what it must hold, what it is)
SIBLINGS = {"DRISHTI_ENGINES_HOME": ((ENGINES,), Path("python/worker/src"), f"the {ENGINES} checkout"),
            "DRISHTI_API_HOME": (("drishti-api",), Path("java/drishti-api"), "the drishti-api checkout"),
            "DRISHTI_RACHANA_HOME": (("drishti-rachana",), Path("spec/1/rachana.lang.json"), "the drishti-rachana checkout"),
            "DRISHTI_TOOLS_HOME": (("drishti-tools",), Path("java/tools-net"), "the drishti-tools checkout")}
#: marker: (the items it asks for, what the test reads)
NEEDS = {
    "needs_java": (("JAVA_HOME",), "a JDK 25"),
    "needs_python": (("DRISHTI_PYTHON",), "the interpreter DRISHTI_PYTHON names"),
    "needs_jar": (("JAVA_HOME", "server jar"), "the server jar in lib/ and a JDK 25 to run it"),
    "needs_engines": (("DRISHTI_ENGINES_HOME",), "the platform engines checkout"),
    "needs_engines_built": (("DRISHTI_ENGINES_HOME", "platform engines built"), "the platform engines checkout, built"),
    "needs_api": (("DRISHTI_API_HOME",), "the drishti-api checkout"),
    "needs_api_built": (("DRISHTI_API_HOME", "drishti-api built"), "the drishti-api checkout, built"),
    "needs_rachana": (("DRISHTI_RACHANA_HOME",), "the drishti-rachana checkout"),
    "needs_rachana_built": (("DRISHTI_RACHANA_HOME", "rachana built"), "the drishti-rachana checkout, built"),
    "needs_tools": (("DRISHTI_TOOLS_HOME",), "the drishti-tools checkout"),
    "needs_maven_repo": (("DRISHTI_LOCAL_MAVEN_REPO",), "a Maven repository of its own holding the kernel API"),
    "needs_dmod": (("JAVA_HOME", "server jar", "module packages"), "the built module packages (modules/*.dmod)"),
}


def pom_pin(root: Path, prop: str) -> str:
    """A version the checkout's root pom pins (<drishti.api.version>); '' when it names none."""
    pom = root / "pom.xml"
    m = re.search(rf"<{re.escape(prop)}>\s*([^<\s]+)\s*<", pom.read_text(encoding="utf-8")) if pom.is_file() else None
    return m.group(1) if m else ""


def java_major(home: str) -> str:
    try:
        said = subprocess.run([str(Path(home) / "bin" / "java"), f"-Djava.io.tmpdir={tempfile.gettempdir()}", "-version"], capture_output=True, text=True, timeout=30).stderr
    except OSError:
        return ""
    m = re.search(r'version "(\d+)', said)
    return m.group(1) if m else ""


def _level(text: str) -> tuple[int, ...]:
    return tuple(int(n) for n in text.split("."))


def shadow_level(shadows: Path) -> str:
    """The newest language level a page shadow in this folder (``<page>/<name>.sutra.yaml``) is written for (its ``rachana:`` line); ''
    when there is none."""
    said = [m.group(1) for y in shadows.glob("*/*.sutra.yaml")
            for m in [re.search(r"^rachana:\s*['\"]?(\d+\.\d+)", y.read_text(encoding="utf-8"), re.M)] if m]
    return max(said, key=_level, default="")


def bundle_level(bundle: Path) -> str:
    """The newest language level the built runtime reads, as the runtime says it (``levels()``, asked in Node as the page shadows run it);
    '' when it does not say."""
    script = "const rt = await import(process.argv[1]); process.stdout.write(String(rt.levels()));"
    try:
        said = subprocess.run(["node", "--input-type=module", "-e", script, bundle.resolve().as_uri()], capture_output=True, text=True, timeout=60)
        return max(json.loads(said.stdout)["levels"], key=_level, default="")
    except (OSError, subprocess.TimeoutExpired, ValueError, KeyError):
        return ""


def missing_packages(root: Path) -> list[str]:
    ids = []
    for y in sorted((root / "modules").glob("*/module.yaml")):
        m = re.search(r"^id:\s*(\S+)", y.read_text(encoding="utf-8"), re.M)
        ids.append(m.group(1) if m else y.parent.name)
    return [i for i in ids if not list((root / "modules").glob(f"{i}-*.dmod"))]


def check(wanted: set[str], root: Path = ROOT, env=None, shadows: Path | None = None) -> dict[str, str]:
    """``{item: line}`` for those of ``wanted`` that are missing, in the order of the kit's check; a line is ``<item>: <why and what to do>``.
    ``shadows``: the page shadows' folder its conftest names (a built Rachana must read their newest level); none, no level is asked."""
    env = os.environ if env is None else env
    out: dict[str, str] = {}

    def miss(item: str, why: str) -> None:
        if item in wanted and item not in out:
            out[item] = f"{item}: {why}"

    if "JAVA_HOME" in wanted:
        tried = [h for h in (env.get("JAVA_HOME"), env.get("DRILL_JAVA_HOME"), JDK) if h]
        if not any(java_major(h) == "25" for h in tried):
            miss("JAVA_HOME", f"no JDK 25 (tried {', '.join(tried)}): set JAVA_HOME")
    py = env.get("DRISHTI_PYTHON", "")
    if not (py and os.access(py, os.X_OK)):
        miss("DRISHTI_PYTHON", f"{'not executable: ' + py if py else 'not set'} (the test interpreter)")
    homes = {}
    for var, (names, inside, what) in SIBLINGS.items():
        given = env.get(var, "").strip()
        cands = [Path(given).expanduser()] if given else [root.parent / n for n in names]
        homes[var] = next((p for p in cands if (p / inside).exists()), None)
        if homes[var] is None:
            miss(var, f"{what} not found ({', '.join(str(p) for p in cands)}; it must hold {inside}): clone it beside {root.name} or set {var}")
    api_v = pom_pin(root, "drishti.api.version")
    if "DRISHTI_LOCAL_MAVEN_REPO" in wanted:
        opts = re.search(r"-Dmaven\.repo\.local=(\S+)", env.get("MAVEN_OPTS", ""))
        given = env.get("DRISHTI_LOCAL_MAVEN_REPO", "").strip() or (opts.group(1) if opts else "")
        m2 = Path(given).expanduser() if given else None
        if m2 is None:
            miss("DRISHTI_LOCAL_MAVEN_REPO", "not set: name a Maven repository of the checkout's own (never ~/.m2)")
        elif m2.resolve().is_relative_to((Path(env.get("HOME") or Path.home()) / ".m2").resolve()):
            miss("DRISHTI_LOCAL_MAVEN_REPO", f"{m2} is under ~/.m2 (never read or written): name one of the checkout's own")
        elif api_v and not m2.joinpath(*KERNEL_API, api_v).is_dir():
            miss("DRISHTI_LOCAL_MAVEN_REPO", f"{m2} holds no drishti-kernel-api {api_v} (the version pom.xml pins): install drishti-api {api_v} there "
                                             f"(cd <drishti-api>/java; ./mvnw -o install -DskipTests -Dmaven.repo.local={m2})")
    if homes["DRISHTI_API_HOME"] and api_v:
        built = homes["DRISHTI_API_HOME"] / "java" / "drishti-kernel-api" / "target" / f"drishti-kernel-api-{api_v}.jar"
        if not built.is_file():
            miss("drishti-api built", f"no {built} (the SDK test copies the kernel API from that build): build drishti-api {api_v} (./mvnw -o package -DskipTests)")
    if "rachana built" in wanted:      # where the page shadows read it (tests/shadow_sutra.py): the test variable wins
        given = env.get("DRISHTI_TEST_RACHANA_HOME", "").strip()
        rachana = Path(given).expanduser() if given else homes["DRISHTI_RACHANA_HOME"]
        if rachana:
            bundle, rebuild = rachana / BUNDLE, "build Drishti Rachana (cd <drishti-rachana>; python3 tools/js/build_js.py)"
            need = shadow_level(shadows) if shadows else ""
            if not bundle.is_file():
                miss("rachana built", f"no {bundle} (the page shadows are compiled by it): {rebuild}")
            elif need:
                reads = bundle_level(bundle)
                if not reads or _level(reads) < _level(need):
                    said = f"reads Rachana up to {reads}" if reads else "could not be asked in Node for the levels it reads"
                    miss("rachana built", f"{bundle} {said}, the page shadows need {need}: {rebuild}")
    if not list((root / "lib").glob(JAR)):
        miss("server jar", f"no lib/{JAR} in {root} (--fix --jar FILE, or --fix to build it)")
    eng_v = pom_pin(root, "drishti.engines.version")
    engines = homes["DRISHTI_ENGINES_HOME"]
    if engines and eng_v:
        jars = (engines / "java" / "engine-capacity" / "target" / f"engine-capacity-{eng_v}.jar",
                engines / "java" / "engine-indicators" / "target" / f"engine-indicators-{eng_v}.jar",
                engines / "python" / "engine" / "target" / f"engines-python-{eng_v}.jar")
        absent = [p.name for p in jars if not p.is_file()]
        if absent:
            miss("platform engines built", f"{eng_v} is not built at {engines} (no {', '.join(absent)}): build an engines checkout of your own at {eng_v} "
                                           "(cd java; ./mvnw package -DskipTests) and name it (--engines-home or DRISHTI_ENGINES_HOME)")
    if "module packages" in wanted:
        gone = missing_packages(root)
        if gone:
            miss("module packages", f"no modules/<id>-*.dmod for {', '.join(gone)} (--fix builds them: tools/drishti.py build modules)")
    return out


def items_of(item) -> set[str]:
    """The items one collected test asks for (its ``needs_*`` markers)."""
    return {name for marker, (names, _) in NEEDS.items() if item.get_closest_marker(marker) for name in names}


def refusal(lines) -> str:
    return "\n".join(["this run's environment is incomplete; the selected tests need:", *(f"lane-env: MISSING {x}" for x in lines),
                      f"Set them, or run with {OPT_OUT}={SKIP} to leave out the tests that need them."])


def _optional(hook):
    """A hook of pytest-xdist: accepted also where xdist is not loaded (pytest's marker attribute, set without importing pytest)."""
    hook.pytest_impl = {"optionalhook": True, "hookwrapper": False, "wrapper": False, "tryfirst": False, "trylast": False, "specname": None}
    return hook


class _Plugin:
    """The check as a pytest plugin, registered by the conftests. Under pytest-xdist the workers collect, so a worker that finds an item
    missing runs nothing and tells the controller, which prints the refusal once and ends with exit code 4."""

    def __init__(self, config):
        self.config, self.lines, self.skipped, self._missing, self.shadows = config, {}, 0, {}, None

    def _say(self, session) -> None:
        import pytest
        if not self.lines:
            return
        worker = getattr(self.config, "workeroutput", None)
        if worker is None:
            pytest.exit(refusal(self.lines.values()), returncode=4)
        worker["drishti_testneeds"] = self.lines
        session.items[:] = []

    def pytest_collection_finish(self, session):      # after -k and -m have deselected: only what would run is asked about
        if not session.items or self.config.option.collectonly:
            return
        wanted = set().union(*(items_of(i) for i in session.items))
        missing = check(wanted, shadows=self.shadows)
        if not missing:
            return
        if os.environ.get(OPT_OUT) == SKIP:
            out = [i for i in session.items if items_of(i) & missing.keys()]
            gone = set(out)
            session.items[:] = [i for i in session.items if i not in gone]
            self.config.hook.pytest_deselected(items=out)
            self.skipped = len(out)
            worker = getattr(self.config, "workeroutput", None)
            if worker is None:
                self._report_skipped(missing)
            else:
                worker["drishti_testneeds_skipped"] = (self.skipped, missing)
            return
        self.lines = missing
        self._say(session)

    def _report_skipped(self, missing) -> None:
        reporter = self.config.pluginmanager.get_plugin("terminalreporter")
        text = f"{OPT_OUT}={SKIP}: {self.skipped} tests left out, their inputs missing:\n" + "\n".join(f"lane-env: MISSING {x}" for x in missing.values())
        if reporter:
            reporter.write_line("\n" + text)
        else:
            print(text)

    # ---- the controller of an xdist run -----------------------------------------------------------------------------------------
    @_optional
    def pytest_testnodedown(self, node, error):
        said = getattr(node, "workeroutput", {})
        self.lines = self.lines or said.get("drishti_testneeds", {})
        if "drishti_testneeds_skipped" in said and not self.skipped:
            self.skipped, self._missing = said["drishti_testneeds_skipped"]

    def pytest_terminal_summary(self, terminalreporter):
        if getattr(self.config, "workeroutput", None) is not None or not self.config.pluginmanager.hasplugin("dsession"):
            return
        if self.lines:
            terminalreporter.write_line(refusal(self.lines.values()), red=True)
        elif self.skipped:
            self._report_skipped(self._missing)

    def pytest_sessionfinish(self, session):
        if self.lines and getattr(self.config, "workeroutput", None) is None:
            session.exitstatus = 4


def register(config, shadows: Path | None = None) -> None:
    """Add the check to this session (once, whichever conftest asks first); the workers of an xdist run call it too. ``shadows``: the page
    shadows' folder of the conftest that has them (kept whichever conftest came first)."""
    for marker, (_, reads) in NEEDS.items():
        config.addinivalue_line("markers", f"{marker}: reads {reads}; a run that selects it without is refused (tools/testneeds.py)")
    if not config.pluginmanager.has_plugin("drishti_testneeds"):
        config.pluginmanager.register(_Plugin(config), "drishti_testneeds")
    if shadows is not None:
        config.pluginmanager.get_plugin("drishti_testneeds").shadows = shadows
