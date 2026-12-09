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

"""Guard: the committed IDE run configurations work on Windows, macOS and Linux without editing.

Two projects, each with only its own launchers: IntelliJ IDEA opens the repository (`drishti`) and sees run-configs/, the Java launchers
(the Maven builds and the JAR Application servers, folderName="IntelliJ-drishti-<purpose>"); PyCharm opens `drishti/drishti-console` and sees
drishti-console/run-configs/, the Python ones (the consoles, the distributions' consoles, setup, the tools; folderName="PyCharm-console-<purpose>"),
which reach the install folder as $PROJECT_DIR$/... No Python launcher in run-configs/, no Java one in drishti-console/run-configs/,
no environment or interpreter path in any. The server launchers are Python (tools/ide_launch.py, which reads DRISHTI_ENVS) with a Remote JVM Debug launcher in IntelliJ. A Python run configuration uses the project interpreter
(SDK_HOME empty, IS_MODULE_SDK false: PyCharm's "Project Default"), never a path to an interpreter, which does not
exist on Windows and is never made (Drishti makes no venv). Every configuration runs from the repository root (IntelliJ $PROJECT_DIR$,
PyCharm $PROJECT_DIR$/..) and parses as XML.
docs/architecture/TEST_HARNESS.md and docs/guides/IDE_GUIDE.md rely on this.
"""
import pathlib
import unittest
import xml.etree.ElementTree as ET

import pytest

pytestmark = pytest.mark.static   # a quick file check: the drill's gate runs it (TEST_HARNESS.md, "Quick file checks")

ROOT = pathlib.Path(__file__).resolve().parent.parent
JAVA_DIR, PYTHON_DIR = ROOT / "run-configs", ROOT / "drishti-console" / "run-configs"      # IntelliJ's project, PyCharm's project
CONFIGS = sorted(JAVA_DIR.glob("*.run.xml")) + sorted(PYTHON_DIR.glob("*.run.xml"))


def _type(f) -> str:
    return ET.parse(f).getroot().find("configuration").get("type")


def _name(f) -> str:
    return ET.parse(f).getroot().find("configuration").get("name")


JAVA = sorted(JAVA_DIR.glob("*.run.xml"))
PYTHON = sorted(PYTHON_DIR.glob("*.run.xml"))
INTELLIJ = ("Drishti: build all", "Drishti: test", "Drishti: build modules", "Drishti: debug server (demo)", "Drishti: debug server (built-in samples)",
            "Drishti: debug server (QA, port 18580)")
PYCHARM = ("Drishti: run server (demo)", "Drishti: run server (built-in samples)", "Drishti: run server (QA, port 18580)", "Drishti: run console", "Drishti: run console (QA, port 17580)", "Drishti: run console (Finance)", "Drishti: build demo lakes",
           "Drishti: run loader (file into the lake)", "Drishti: check environment", "Drishti: check environment (QA)",
           "Drishti: setup", "Drishti: check setup", "Drishti: check acceptance")


def options(conf: ET.Element) -> dict:
    return {o.get("name"): o.get("value") for o in conf.findall("option")}


class RunConfigs(unittest.TestCase):
    def test_the_launcher_set_is_exactly_the_table(self):
        """One launcher per real job (LAUNCHER_REVIEW.md 4.3, G11): a new launcher is a row of tools/launch/launchers.yaml, never a copy."""
        self.assertEqual(sorted(_name(f) for f in JAVA), sorted(INTELLIJ))
        self.assertEqual(sorted(_name(f) for f in PYTHON), sorted(PYCHARM))

    def test_each_project_holds_only_its_own_launchers_and_none_names_a_venv(self):
        """i7g: IntelliJ's run-configs/ holds no Python launcher, PyCharm's drishti-console/run-configs/ no Java one; no interpreter path."""
        for f in JAVA:
            self.assertNotEqual(_type(f), "PythonConfigurationType", f"{f.name}: a Python launcher belongs in drishti-console/run-configs/")
        for f in PYTHON:
            self.assertEqual(_type(f), "PythonConfigurationType", f"{f.name}: a Java launcher belongs in run-configs/")
        for f in [*CONFIGS, ROOT / "drishti.code-workspace"]:
            self.assertNotIn("." + "venv", f.read_text(encoding="utf-8"), f"{f.name}: names a virtual environment")
        self.assertEqual([p for p in ROOT.rglob("*.run.xml") if p.parent not in (JAVA_DIR, PYTHON_DIR)
                          and not {"node_modules", "target", "vendor", ".git", "data"} & set(p.parts)], [])

    def test_launchers_are_grouped_by_folder(self):
        """Every Maven and JAR Application launcher is in an IntelliJ-drishti-<purpose> folder, every Python one in a PyCharm-console-<purpose> folder."""
        for f in CONFIGS:
            conf = ET.parse(f).getroot().find("configuration")
            want = "PyCharm-console-" if conf.get("type") == "PythonConfigurationType" else "IntelliJ-drishti-"
            self.assertTrue(conf.get("folderName", "").startswith(want), f.name)
            import launchers
            self.assertIn(conf.get("folderName"), launchers.GROUPS["pycharm" if want.startswith("PyCharm") else "intellij"], f.name)

    def test_the_loader_asks_for_its_file(self):
        """No file only one person has: the loader launcher takes its file from PyCharm's prompt macro."""
        f = PYTHON_DIR / "Drishti run loader (file into the lake).run.xml"
        params = options(ET.parse(f).getroot().find("configuration")).get("PARAMETERS", "")
        self.assertIn('--from "$Prompt$"', params)
        self.assertTrue(params.startswith("drishti --profile") or params.startswith("drishti -- "), params)
        self.assertNotIn("drishti-private", params)

    def test_intellij_holds_no_python_configuration(self):
        """IntelliJ builds with Maven and attaches its debugger to the server (Remote JVM Debug): run-configs/ holds no Python launcher."""
        for f in JAVA:
            conf = ET.parse(f).getroot().find("configuration")
            self.assertIn(conf.get("type"), ("Remote", "MavenRunConfiguration"), f"{f.name}: a Python configuration is a PyCharm one")
            text = ET.tostring(conf, encoding="unicode")                 # what IntelliJ runs (a comment may name a PyCharm step)
            self.assertNotIn("PythonConfigurationType", text, f"{f.name}: a before-launch step on a Python configuration")
            self.assertNotIn("drishti.py", text, f.name)

    def test_python_configurations_use_the_project_interpreter(self):
        python = 0
        for f in PYTHON:
            conf = ET.parse(f).getroot().find("configuration")
            self.assertEqual(conf.get("type"), "PythonConfigurationType", f"{f.name}: PyCharm's drishti-console/run-configs/ holds Python configurations")
            python += 1
            o = options(conf)
            self.assertEqual(o.get("SDK_HOME"), "", f"{f.name}: SDK_HOME must be empty (the project interpreter), not {o.get('SDK_HOME')}")
            self.assertEqual(o.get("IS_MODULE_SDK"), "false", f"{f.name}: IS_MODULE_SDK must be false (the project interpreter)")
            # PyCharm's project is drishti-console: the repository root (the install folder) is $PROJECT_DIR$/..
            self.assertEqual(o.get("WORKING_DIRECTORY"), "$PROJECT_DIR$/..", f"{f.name}: runs from the repository root")
            script = o.get("SCRIPT_NAME") or ""
            self.assertEqual(script, "$PROJECT_DIR$/../tools/ide_launch.py", f"{f.name}: every Python launcher calls the one script, which reads DRISHTI_ENVS")
            self.assertNotIn("/bin/python", f.read_text(encoding="utf-8"), f.name)
            self.assertNotRegex(o.get("PARAMETERS", ""), r"\bbuild (jar|modules|all)\b", f"{f.name}: building is IntelliJ's (Maven) or the terminal's")
        self.assertEqual(python, len(PYCHARM))

    def test_the_distributions_consoles_are_pycharm_s(self):
        for d in ("Finance",):
            f = PYTHON_DIR / f"Drishti run console ({d}).run.xml"
            o = options(ET.parse(f).getroot().find("configuration"))
            self.assertEqual(o.get("SCRIPT_NAME"), "$PROJECT_DIR$/../tools/ide_launch.py", f.name)
            self.assertTrue(o.get("PARAMETERS", "").startswith("console "), f.name)
            self.assertIn(f"--distribution={d.lower()}", o.get("PARAMETERS", ""), f.name)

    def test_the_maven_builds_are_one_command_each_and_never_install(self):
        """Drishti: build all / server jar / modules: the Maven commands drishti.py build runs (Maven itself installs the jar into lib/ and
        the packages into modules/)."""
        want = {"Drishti: build all": "clean package -DskipTests -pl :drishti-app,:drishti-modules -am",
                "Drishti: build modules": "clean package -DskipTests -pl :drishti-modules -am -Pmodules-only"}
        for name, goals in want.items():
            conf = ET.parse(JAVA_DIR / f"{name.replace(':', '')}.run.xml").getroot().find("configuration")
            self.assertEqual(conf.get("type"), "MavenRunConfiguration", name)
            self.assertEqual(conf.get("name"), name)
            got = [o.get("value") for o in conf.find("MavenSettings").iter("option") if o.get("name") is None and o.get("value")]
            self.assertEqual(" ".join(got), goals, name)
            params = conf.find("MavenSettings").find("option[@name='myRunnerParameters']").find("MavenRunnerParameters")
            self.assertEqual(options(params).get("workingDirPath"), "$PROJECT_DIR$", name)

    def test_application_configurations_run_from_the_repository_root(self):
        for f in CONFIGS:
            conf = ET.parse(f).getroot().find("configuration")
            if conf.get("type") in ("Application", "JarApplication", "MavenRunConfiguration"):
                self.assertIn(f, JAVA, f"{f.name}: a Java configuration belongs in run-configs/ (IntelliJ's project)")
            if conf.get("type") == "JarApplication":
                self.assertEqual(options(conf).get("WORKING_DIRECTORY"), "$PROJECT_DIR$", f.name)

    def test_no_launcher_names_a_folder_of_a_machine(self):
        """The settings folder is the environment variable DRISHTI_ENVS, read by tools/ide_launch.py: no launcher holds $USER_HOME$, a
        --settings path, a JVM arguments file or a -D option (IntelliJ and PyCharm do not expand environment variables in a run configuration)."""
        checked = 0
        for f in CONFIGS:
            conf = ET.parse(f).getroot().find("configuration")
            text = ET.tostring(conf, encoding="unicode")
            for bad in ("$USER_HOME$", "drishti-envs", "--settings", "jvm-", "-Ddrishti.", "VM_PARAMETERS"):
                self.assertNotIn(bad, text, f"{f.name}: {bad}")
            if conf.get("type") == "PythonConfigurationType":
                o = options(conf)
                self.assertTrue(o.get("PARAMETERS", "").split()[0] in ("drishti", "console", "server"), f.name)
                checked += 1
        self.assertEqual(checked, len(PYCHARM))


if __name__ == "__main__":
    unittest.main()


def test_every_server_is_started_by_ide_launch_and_attached_by_a_remote_debug_launcher():
    """A server starts from PyCharm (or VS Code, or the terminal) through tools/ide_launch.py, which runs drishti.py start server: the jar
    Drishti: build all installed into lib/ (the one the modules are stamped for), the profile's settings and this machine's JVM options, the
    JVM listening on a debug port. IntelliJ IDEA attaches its debugger to that port (Remote JVM Debug, localhost), the same port per profile."""
    attach = {_name(f): options(ET.parse(f).getroot().find("configuration")) for f in JAVA if _type(f) == "Remote"}
    assert len(attach) == 3
    for f in sorted(PYTHON_DIR.glob("Drishti run server*.run.xml")):
        o = options(ET.parse(f).getroot().find("configuration"))
        words = o["PARAMETERS"].split()
        assert words[0] == "server" and words[1] == "--profile" and words[3] == "--debug-port", f.name
        want = _name(f).replace("run server", "debug server")
        assert attach[want]["PORT"] == words[4] and attach[want]["HOST"] == "localhost", f.name
    for f in JAVA:   # no class-path launcher at all: every Java configuration of IntelliJ is a Maven build or a debugger attach
        assert _type(f) in ("Remote", "MavenRunConfiguration"), f.name
    # the name is the one Maven installs (ModulePack.IDE_JAR), and the tools' pattern for the versioned jar never matches it
    pack = (ROOT / "kernel" / "drishti-module-runtime" / "src" / "main" / "java" / "com" / "ash" / "drishtiplatform" / "framework" / "module" / "runtime" / "ModulePack.java")
    assert 'IDE_JAR = "drishti-server-exec.jar"' in pack.read_text(encoding="utf-8")
    import fnmatch
    assert not fnmatch.fnmatch("drishti-server-exec.jar", "drishti-server-*-exec.jar")


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
