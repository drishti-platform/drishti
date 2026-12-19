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

"""``drishti.py launchers``: the IDE launchers generated from one table, ``tools/launch/launchers.yaml`` (LAUNCHER_REVIEW.md 4.2).

* ``launchers`` writes the Java launchers (Maven, and Remote JVM Debug attach to a server) into ``run-configs/*.run.xml`` (IntelliJ IDEA opens ``drishti``), the Python ones into
  ``drishti-console/run-configs/*.run.xml`` (PyCharm opens ``drishti/drishti-console``), the VS Code workspace
  ``drishti.code-workspace`` (both kinds) and the tables of ``docs/guides/IDE_GUIDE.md`` section 4; the files are committed (no ``.idea`` is ever
  in the source), never made only locally.
* ``launchers --check`` changes nothing and fails (exit 1) naming each committed file that differs from the table, a launcher file the
  table does not name, or a stale IDE_GUIDE section 4.
* ``launchers --list`` prints every committed launcher with the exact command it runs; ``launchers --run "<name>"`` runs it (tools/launch/launchrun.py).
* ``launchers --machine`` writes this machine's JVM arguments files, ``<settings folder>/jvm-<profile>.args``, which every server launcher
  names (``@…/jvm-demo.args``): the one function ``drishti.py start server`` runs (``serverstart.jvm_flags``), with this machine's data
  folder (from ``dev.ini`` and the profile), so the temp folder, heap dumps and GC log follow a moved data folder. ``setup`` runs it.

Every Python launcher (and the VS Code task) calls ``tools/ide_launch.py``, which reads the settings folder from the environment variable
``DRISHTI_ENVS`` and refuses clearly when it is unset: no launcher names a folder of anybody's machine. A server starts from PyCharm (or VS Code)
through it with a JDWP port, and IntelliJ IDEA attaches to that port.

Each IDE opens its own project and sees only its own launchers, read from that project's own ``run-configs/`` (the IDE's
place, so no project picks up another's): IntelliJ IDEA the Java ones (Maven, JAR Application); PyCharm, opening ``drishti-console``, the
Python ones, their paths from ``$PROJECT_DIR$/..`` (the install folder) and their interpreter the project's (the one the user chooses):
none names an environment or an interpreter path. Each launcher sits in the run-configuration folder of its step (``group`` of its row):
``GROUPS`` lists the allowed names per project, numbered in the order a person takes the steps. The VS Code workspace uses ``${userHome}``
and ``py -3.13`` on Windows, no machine-specific path.

A launcher carries what to run and its profile only (``config/profiles/<profile>.ini``); the development secrets are the one exception,
taken from ``serverstart.DEV`` (kept as they are, LAUNCHER_REVIEW.md D6)."""
from __future__ import annotations

import os
import shlex
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
if str(HERE) not in sys.path:
    sys.path.insert(0, str(HERE))
import procs  # noqa: E402
import serverstart  # noqa: E402
import sdkwheel  # noqa: F401  (the pinned Drishti API wheel on the path: tools/sdkwheel.py)
from drishti_sdk import settings as drishti_settings
from drishti_sdk import _launcher as launch_rules
import fwsettings
import javacmd  # noqa: E402

TABLE = HERE / "launchers.yaml"
GUIDE = "docs/guides/IDE_GUIDE.md"   # under the install folder (home / GUIDE)
BEGIN, END = "<!-- generated: launchers begin (python tools/drishti.py launchers) -->", "<!-- generated: launchers end -->"
#: under the install folder: IntelliJ IDEA opens `drishti` and reads run-configs/; PyCharm opens `drishti/drishti-console` and
#: reads drishti-console/run-configs/ (its install folder is $PROJECT_DIR$/..). No .idea is ever committed.
FOLDERS = {"intellij": "run-configs", "pycharm": "drishti-console/run-configs"}
#: the run-configuration folders (folderName), one per IDE and component, no step numbers: a row's ``group`` must be one of its project's
GROUPS = {"intellij": ("IntelliJ-drishti-build", "IntelliJ-drishti-run", "IntelliJ-drishti-test"),
          "pycharm": ("PyCharm-console-setup", "PyCharm-console-data", "PyCharm-console-run", "PyCharm-console-check")}
SUFFIX = ".run.xml"
WORKSPACE = "drishti.code-workspace"                                     # VS Code: a task or launch of every launcher's name
#: the one script every Python launcher calls: it reads the settings folder from the environment variable DRISHTI_ENVS (tools/ide_launch.py)
SCRIPT = "tools/ide_launch.py"
CONSOLE_ENV = (("PYTHONUNBUFFERED", "1"), ("DRISHTI_TOKEN_SECRET", serverstart.DEV["DRISHTI_TOKEN_SECRET"]),
               ("DRISHTI_SESSION_SECRET", serverstart.DEV["DRISHTI_SESSION_SECRET"]))
TOOL_ENV = (("PYTHONUNBUFFERED", "1"),)


class LauncherError(Exception):
    pass


def table(home: Path) -> dict:
    """The table, each row checked: a known kind, a name, a profile that is a file of config/profiles/."""
    import yaml
    doc = yaml.safe_load((home / "tools" / "launch" / "launchers.yaml").read_text(encoding="utf-8")) or {}
    for ide in FOLDERS:
        for row in doc.get(ide) or []:
            if row.get("kind") not in ("maven", "attach", "server", "console", "tool"):
                raise LauncherError(f"launchers.yaml: {row.get('name')}: kind {row.get('kind')!r} (maven, attach, server, console or tool)")
            if row.get("profile") and not (home / "config" / "profiles" / f"{row['profile']}.ini").is_file():
                raise LauncherError(f"launchers.yaml: {row['name']}: no profile config/profiles/{row['profile']}.ini")
            if row["kind"] in ("attach", "server") and not (row.get("profile") and (row.get("debug_port") or row["kind"] == "server")):
                raise LauncherError(f"launchers.yaml: {row['name']}: a server launcher names its profile (an attach launcher its debug_port too)")
            if row["kind"] == "attach" and ide != "intellij" or row["kind"] == "maven" and ide != "intellij":
                raise LauncherError(f"launchers.yaml: {row['name']}: a {row['kind']} launcher belongs to the intellij section")
            if row.get("group") not in GROUPS[ide]:
                raise LauncherError(f"launchers.yaml: {row['name']}: group {row.get('group')!r} is not one of {', '.join(GROUPS[ide])}")
    return doc


def header(home: Path, lines: list[str]) -> str:
    """The repository's notice as an XML comment, then what the launcher is, and that it is generated."""
    notice = (home / "tools" / "launch" / "launchers.py").read_text(encoding="utf-8").splitlines()[:13]
    body = [x[2:] if x.startswith("# ") else x.lstrip("#") for x in notice]
    return "<!--\n" + "\n".join(("  " + x) if x else "" for x in body) + "\n\n" + "\n".join("  " + x for x in lines) + "\n-->\n"


def esc(v: str) -> str:
    return v.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace('"', "&quot;")


def q(v: str) -> str:
    """One argument, quoted when it holds a macro path (a user folder with a space keeps it whole)."""
    return f'"{v}"' if "$" in v or " " in v else v


def envs(pairs) -> str:
    return "    <envs>\n" + "".join(f'      <env name="{esc(k)}" value="{esc(v)}" />\n' for k, v in pairs) + "    </envs>\n"


def python_params(row: dict) -> str:
    """The arguments of tools/ide_launch.py for a Python launcher: its kind, profile and the rest (setup, which makes the settings file,
    is a row with ``settings: false``)."""
    kind = {"console": "console", "server": "server"}.get(row["kind"], "drishti")
    parts = [kind] + ([f"--profile {row['profile']}"] if row.get("profile") else [])
    if kind == "server":
        parts += [f"--debug-port {row['debug_port']}"] if row.get("debug_port") else []
    elif kind == "drishti" and not row.get("settings", True):
        parts.append("--no-settings")
    rest = list(row.get("args") or []) if kind == "console" else row["command"].split() if kind == "drishti" else []
    if rest:
        parts += ["--"] + [q(w) if w.startswith("$") else w for w in rest]
    return " ".join(parts)


def render(home: Path, ide: str, row: dict) -> str:
    """One launcher's run-configuration file. A Python one is PyCharm's, whose project is drishti-console: the install folder is $PROJECT_DIR$/..."""
    name, kind = row["name"], row["kind"]
    console = ide == "pycharm"
    root = "$PROJECT_DIR$/.." if console else "$PROJECT_DIR$"       # the install folder, from the project the IDE opened
    why = [f"{name}: {row['what']}.", f"Use it when: {row['when']}."]
    if console:
        why += ["PyCharm: open drishti/drishti-console as the project (the install folder is $PROJECT_DIR$/..); it runs on the project",
                "interpreter you choose (Settings, Project, Python Interpreter), the one setup prepared."]
    if kind == "server":
        why += [f"The profile config/profiles/{row['profile']}.ini holds its settings; the JVM options are the function drishti.py start server runs.",
                "The server jar Drishti build all installed (lib/drishti-server-exec.jar): the jar the modules are stamped for; nothing is built before launch.",
                f"The JVM listens for a debugger on port {row['debug_port']}: Drishti: debug server in IntelliJ IDEA attaches to it."]
    elif kind == "attach":
        why += [f"Remote JVM Debug to localhost:{row['debug_port']}, the port the server of the profile {row['profile']} listens on when it runs from PyCharm or the terminal."]
    if kind != "maven" and kind != "attach":
        why += ["The settings folder is the environment variable DRISHTI_ENVS (set it where the IDE starts; docs/guides/IDE_GUIDE.md section 2): no machine path is written here."]
    if kind in ("console", "tool") and row.get("profile"):
        why += [f"The profile config/profiles/{row['profile']}.ini (after your dev.ini) holds its settings."]
    if row.get("prompt"):
        why += ["It asks for the file when it runs (the $Prompt$ macro of PyCharm): nothing to edit, no file of yours is named here."]
    why += ["Generated from tools/launch/launchers.yaml by python tools/drishti.py launchers: never edit this file, edit the table."]
    out = [header(home, why), '<component name="ProjectRunConfigurationManager">\n']
    if kind == "maven":
        goals = "".join(f'              <option value="{esc(g)}" />\n' for g in row["goals"].split())
        out.append(f'  <configuration default="false" name="{esc(name)}" type="MavenRunConfiguration" factoryName="Maven" folderName="{esc(row['group'])}">\n'
                   "    <MavenSettings>\n      <option name=\"myGeneralSettings\" />\n      <option name=\"myRunnerSettings\" />\n"
                   "      <option name=\"myRunnerParameters\">\n        <MavenRunnerParameters>\n          <option name=\"profiles\">\n"
                   "            <set />\n          </option>\n          <option name=\"goals\">\n            <list>\n" + goals +
                   "            </list>\n          </option>\n          <option name=\"pomFileName\" />\n          <option name=\"profilesMap\">\n"
                   "            <map />\n          </option>\n          <option name=\"resolveToWorkspace\" value=\"false\" />\n"
                   "          <option name=\"workingDirPath\" value=\"$PROJECT_DIR$\" />\n        </MavenRunnerParameters>\n      </option>\n"
                   "    </MavenSettings>\n    <method v=\"2\" />\n  </configuration>\n")
    elif kind == "attach":
        port = row["debug_port"]
        out.append(f'  <configuration default="false" name="{esc(name)}" type="Remote" factoryName="Remote" folderName="{esc(row['group'])}">\n'
                   '    <option name="USE_SOCKET_TRANSPORT" value="true" />\n    <option name="SERVER_MODE" value="false" />\n'
                   f'    <option name="SHMEM_ADDRESS" />\n    <option name="HOST" value="localhost" />\n    <option name="PORT" value="{port}" />\n'
                   '    <option name="AUTO_RESTART" value="false" />\n'
                   f'    <RunnerSettings RunnerId="Debug">\n      <option name="DEBUG_PORT" value="{port}" />\n      <option name="LOCAL" value="false" />\n    </RunnerSettings>\n'
                   '    <method v="2" />\n  </configuration>\n')
    else:
        script = f"{root}/{SCRIPT}"
        out.append(f'  <configuration default="false" name="{esc(name)}" type="PythonConfigurationType" factoryName="Python" folderName="{esc(row['group'])}">\n'
                   f'    <module name="{"drishti-console" if console else "drishti"}" />\n    <option name="ENV_FILES" value="" />\n'
                   '    <option name="INTERPRETER_OPTIONS" value="" />\n    <option name="PARENT_ENVS" value="true" />\n'
                   + envs(CONSOLE_ENV if kind in ("console", "server") else TOOL_ENV) +
                   f'    <option name="SDK_HOME" value="" />\n    <option name="WORKING_DIRECTORY" value="{root}" />\n'
                   '    <option name="IS_MODULE_SDK" value="false" />\n    <option name="ADD_CONTENT_ROOTS" value="true" />\n'
                   '    <option name="ADD_SOURCE_ROOTS" value="true" />\n'
                   f'    <option name="SCRIPT_NAME" value="{script}" />\n'
                   f'    <option name="PARAMETERS" value="{esc(python_params(row))}" />\n'
                   '    <option name="SHOW_COMMAND_LINE" value="false" />\n    <option name="EMULATE_TERMINAL" value="false" />\n'
                   '    <option name="MODULE_MODE" value="false" />\n    <option name="REDIRECT_INPUT" value="false" />\n'
                   '    <option name="INPUT_FILE" value="" />\n    <method v="2" />\n  </configuration>\n')
    out.append("</component>\n")
    return "".join(out)


def workspace(doc: dict) -> str:
    """The VS Code workspace: a task for every launcher (Maven through mvnw, the Python ones through the interpreter, a server through
    drishti.py start server) and a debugpy launch of the same name for every Python one; JDK 25 (LAUNCHER_STANDARD.md section 4)."""
    import json
    tasks, launches = [], []
    for ide in FOLDERS:
        for r in doc.get(ide) or []:
            name, kind = r["name"], r["kind"]
            if kind == "maven":
                tasks.append({"label": name, "type": "shell", "command": " ".join(["./mvnw", *r["goals"].split()]),
                              "windows": {"command": " ".join(["mvnw.cmd", *r["goals"].split()])}, "options": {"cwd": "${workspaceFolder}"},
                              "group": "test" if name.endswith(": test") else "build", "problemMatcher": []})
                continue
            if kind == "attach":
                launches.append({"name": name, "type": "java", "request": "attach", "hostName": "localhost", "port": r["debug_port"]})
                continue
            args = ["tools/ide_launch.py"] + python_params(r).replace("$Prompt$", "${input:file}").split()
            line = " ".join(f'"{a}"' if "${input" in a else a for a in args)
            tasks.append({"label": name, "type": "shell", "command": "python3 " + line, "windows": {"command": "py -3.13 " + line},
                          "linux": {"command": "python3 " + line}, "osx": {"command": "python3 " + line},
                          "options": {"cwd": "${workspaceFolder}"}, "problemMatcher": []})
            if kind != "server":
                launches.append({"name": name, "type": "debugpy", "request": "launch", "cwd": "${workspaceFolder}", "console": "integratedTerminal",
                                 "program": "${workspaceFolder}/" + args[0], "args": args[1:]})
    head = ("// Project Drishti. Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. Proprietary: see LICENSE.\n"
            "//\n// Drishti in VS Code: File, Open Workspace from File. The tasks and launch configurations carry the SAME names as the JetBrains run\n"
            "// configurations in run-configs/ (the launcher standard: docs/plans/LAUNCHER_STANDARD.md). Generated from tools/launch/launchers.yaml by\n"
            "// python tools/drishti.py launchers: never edit this file, edit the table. The settings folder is the environment variable DRISHTI_ENVS; Python is py -3.13 on Windows and\n"
            "// python3 elsewhere; Java is the JDK 25 of JAVA_HOME (no machine path here).\n"
            "// Build and run in the IDE: README.md#build-and-run-in-the-ide.\n")
    body = {"folders": [{"name": "drishti", "path": "."}],
            "extensions": {"recommendations": ["ms-python.python", "ms-python.debugpy", "vscjava.vscode-java-pack", "redhat.vscode-yaml"]},
            "settings": {"files.exclude": {"**/__pycache__": True}},
            "tasks": {"version": "2.0.0", "tasks": tasks,
                      "inputs": [{"id": "file", "type": "promptString", "description": "The file of yours to load into the demo lake"}]},
            "launch": {"version": "0.2.0", "configurations": launches,
                       "inputs": [{"id": "file", "type": "promptString", "description": "The file of yours to load into the demo lake"}]}}
    return head + json.dumps(body, indent=2) + "\n"


def guide_section(doc: dict) -> str:
    """The tables of IDE_GUIDE section 4, from the table."""
    def rows(ide, kinds):
        return [r for r in doc.get(ide) or [] if r["kind"] in kinds]

    def runs(r):
        if r["kind"] == "maven":
            return f"Maven `{r['goals']}`"
        if r["kind"] == "attach":
            return f"Remote JVM Debug, localhost:{r['debug_port']}"
        if r["kind"] == "server":
            return f"`ide_launch.py server`, profile `{r['profile']}.ini`, debugger port {r['debug_port']}"
        p = f"profile `{r['profile']}.ini`" if r.get("profile") else "`dev.ini` only"
        if r["kind"] == "console":
            return "`run_drishti_web.py`, " + p + (", `" + " ".join(r["args"]) + "`" if r.get("args") else "")
        return f"`drishti.py {r['command'].split(' --from')[0]}`, " + p
    out = [BEGIN]
    for n, (ide, title) in enumerate((("intellij", "IntelliJ IDEA: open `drishti` (`run-configs/`)"),
                                      ("pycharm", "PyCharm: open `drishti\\drishti-console` (`drishti-console/run-configs/`)")), 1):
        out += ["", f"### 4.{n} {title}"]
        for group in GROUPS[ide]:
            members = [r for r in doc.get(ide) or [] if r.get("group") == group]
            if not members:
                continue
            out += ["", f"**{group}**", "", "| Name | What it runs | What it is | Use it when |", "|---|---|---|---|"]
            out += [f"| **{r['name']}** | {runs(r)} | {r['what']} | {r['when']} |" for r in members]
    out += ["", END]
    return "\n".join(out)


#: the deployment targets' JVM arguments files (committed, generated, checked): the systemd unit and the server images run java @<file>
DEPLOY = {"deploy/jvm/server-service.args": ("the systemd unit (deploy/systemd/prod/drishti-server.service): /opt/drishti/lib/server.args", "4g"),
          "deploy/jvm/server-container.args": ("the server images (deploy/docker/server.Dockerfile, ecs/server.Dockerfile): /opt/drishti/lib/server.args", "75%")}


def deploy_args(heap: str, why: str) -> str:
    """A deployment target's arguments file: serverstart.jvm_flags for the install /opt/drishti, ZGC (the GC choice is this one line)."""
    from pathlib import PurePosixPath
    return serverstart.argfile_text(serverstart.jvm_flags(PurePosixPath("/opt/drishti/data"), heap, gc="zgc"), f"The JVM options of {why}") \
        .replace(" (setup runs it); never edit it: run that command again.", "; generated from serverstart.jvm_flags and committed: never edit it.") \
        .replace("Written by python tools/drishti.py launchers --machine", "Written by python tools/drishti.py launchers")


def expected(home: Path) -> dict:
    """{repository-relative path: the text it must hold}: every launcher file, the deployment arguments files and IDE_GUIDE.md with its
    section 4 regenerated."""
    doc = table(home)
    out = {p: deploy_args(heap, why) for p, (why, heap) in DEPLOY.items()}
    for ide, folder in FOLDERS.items():
        for row in doc.get(ide) or []:
            out[f"{folder}/{row['name'].replace(':', '')}{SUFFIX}"] = render(home, ide, row)
    out[WORKSPACE] = workspace(doc)
    text = (home / GUIDE).read_text(encoding="utf-8")
    if BEGIN not in text or END not in text:
        raise LauncherError(f"{GUIDE}: the markers of the generated section 4 are missing ({BEGIN} ... {END})")
    i, j = text.index(BEGIN), text.index(END) + len(END)
    out[str(GUIDE)] = text[:i] + guide_section(doc) + text[j:]
    return out


def check(home: Path) -> list[str]:
    """What differs from the table, each in words; [] when the committed files are what the table generates."""
    want = expected(home)
    problems = [f"{p}: differs from tools/launch/launchers.yaml (python tools/drishti.py launchers rewrites it)"
                for p, text in want.items() if not (home / p).is_file() or (home / p).read_text(encoding="utf-8") != text]
    for folder in sorted(set(FOLDERS.values())):
        for f in sorted((home / folder).glob("*" + SUFFIX)):
            if f"{folder}/{f.name}" not in want:
                problems.append(f"{folder}/{f.name}: a launcher the table does not name (add a row to tools/launch/launchers.yaml, or delete it)")
    return problems


def write(home: Path) -> list[str]:
    """Writes every generated file that differs and deletes launcher files the table does not name; the paths changed."""
    want = expected(home)
    changed = []
    for p, text in want.items():
        f = home / p
        if not f.is_file() or f.read_text(encoding="utf-8") != text:
            f.parent.mkdir(parents=True, exist_ok=True)
            f.write_text(text, encoding="utf-8", newline="\n")
            changed.append(p)
    for folder in sorted(set(FOLDERS.values())):
        for f in sorted((home / folder).glob("*" + SUFFIX)):
            if f"{folder}/{f.name}" not in want:
                f.unlink()
                changed.append(f"{folder}/{f.name} (removed)")
    return changed


def profiles_of_servers(home: Path) -> list[str]:
    doc = table(home)
    return sorted({r["profile"] for ide in FOLDERS for r in doc.get(ide) or [] if r["kind"] in ("attach", "server")})


def machine_files(home: Path, envs_dir: Path, dev_ini: Path | None, keys: dict | None = None) -> dict:
    """This machine's arguments files, one per server profile, as {file: (text, the data folder it names)}: serverstart.jvm_flags with the
    data folder ``dev.ini`` (or ``keys``, the entries of a dev.ini about to be written) and the profile give (no ``DRISHTI_*`` folder variable
    is read: an IDE's arguments file is the settings file's alone). Nothing is written and no folder is made."""
    out = {}
    clean = {k: v for k, v in os.environ.items() if k not in launch_rules.ROOT_VARS}
    for profile in profiles_of_servers(home):
        if keys is None:
            got = drishti_settings.read_all(drishti_settings.with_profiles(str(dev_ini) if dev_ini and dev_ini.is_file() else None, home, [profile]))
        else:
            got = {**keys, **drishti_settings.read_all(drishti_settings.with_profiles(None, home, [profile]))}
        data = javacmd.launch_roots(home, None, clean, got)["data"][0]
        heap = (got.get(serverstart.HEAP_KEY) or "").strip() or serverstart.DEFAULT_HEAP
        flags = serverstart.jvm_flags(data, heap, "server", "server", home)
        out[envs_dir / f"jvm-{profile}.args"] = (serverstart.argfile_text(flags, f"The JVM options of the IDE's server launchers on the {profile} "
                                                                           f"profile, on this machine (data folder {data.as_posix()})."), data)
    return out


#: the folders the arguments files name under a data folder (made by setup and by start server, never by :func:`machine`)
ARGS_FOLDERS = ("tmp/server", "dumps/server", "logs", "run")


def machine(home: Path, envs_dir: Path, dev_ini: Path | None) -> list[Path]:
    """Writes :func:`machine_files` into the settings folder (the only folder made), as setup does: a file that is there and differs is
    first MOVED into a dated folder there (``replaced-YYYY-MM-DD-HHMM``, never overwritten), an identical one is left alone. A dev.ini
    naming another checkout's drishti.home is said in a WARNING first. The folders the files name are never made here (setup makes them
    under the data folder it resolved; the server and start server make their own). The files written."""
    if dev_ini and dev_ini.is_file():
        warning = fwsettings.other_home(drishti_settings.read_all(str(dev_ini)), home)
        if warning:
            print(warning, file=sys.stderr)
    envs_dir.mkdir(parents=True, exist_ok=True)
    want = machine_files(home, envs_dir, dev_ini)
    differ = [f for f, (text, _) in want.items() if f.is_file() and f.read_text(encoding="utf-8") != text]
    if differ:
        folder = fwsettings.move_to_dated(differ, envs_dir)
        procs.say(f"moved {', '.join(f.name for f in differ)} to {folder}  (they differ from what is written now)")
    written = []
    for f, (text, _data) in want.items():
        if not f.is_file():
            f.write_text(text, encoding="utf-8", newline="\n")
            written.append(f)
    return written


def argv(xml: Path, home: Path, user_home: Path) -> tuple[list[str], dict]:
    """The command line a committed launcher runs, as the IDE builds it: (argv, the environment it adds). A JarApplication becomes
    ``java <VM options> -jar <jar> <program args>`` (``java`` is the first word: the caller's JDK); a Python configuration becomes
    ``python <script> <parameters>``. Macros: $PROJECT_DIR$ is the repository, $USER_HOME$."""
    import xml.etree.ElementTree as ET
    conf = ET.parse(xml).getroot().find("configuration")
    o = {e.get("name"): e.get("value") for e in conf.findall("option")}
    env = {e.get("name"): e.get("value") for e in conf.iter("env")}
    # the project the IDE opened: the repository root (IntelliJ), or drishti-console (PyCharm, its launchers in drishti-console/run-configs)
    project = home / "drishti-console" if xml.resolve().parent == (home / FOLDERS["pycharm"]).resolve() else home

    def expand(s: str) -> str:
        return (s or "").replace("$PROJECT_DIR$", project.as_posix()).replace("$USER_HOME$", user_home.as_posix())
    if conf.get("type") == "JarApplication":
        # the IDE's own java is the first word (a description of the line, never run from here)
        return ["java"] + [*shlex.split(expand(o.get("VM_PARAMETERS"))), "-jar", expand(o["JAR_PATH"]), *shlex.split(expand(o.get("PROGRAM_PARAMETERS")))], env
    if conf.get("type") == "PythonConfigurationType":
        return ["python", expand(o["SCRIPT_NAME"]), *shlex.split(expand(o.get("PARAMETERS")))], env
    raise LauncherError(f"{xml.name}: a {conf.get('type')} has no command line of its own")


def main(a) -> int:
    home = javacmd.launch_roots(None, None, None, javacmd.settings()[1])["home"][0]
    if getattr(a, "list", False) or getattr(a, "run", None) is not None:
        import launchrun
        return launchrun.main(a, home)
    try:
        if a.machine:
            import envsetup
            envs_dir = Path(a.envs_dir).expanduser().resolve() if a.envs_dir else envsetup.envs_dir().resolve()
            try:
                for f in machine(home, envs_dir, envs_dir / "dev.ini"):
                    procs.say(f"written {f}")
            except fwsettings.MovedError as e:
                print(f"drishti: {e}", file=sys.stderr)
                return 1
            return 0
        if a.check:
            problems = check(home)
            for p in problems:
                print(f"launchers: {p}", file=sys.stderr)
            if not problems:
                procs.say("launchers: every launcher and IDE_GUIDE section 4 is what tools/launch/launchers.yaml generates")
            return 1 if problems else 0
        for p in write(home):
            procs.say(f"written {p}")
        return 0
    except LauncherError as e:
        print(f"drishti: {e}", file=sys.stderr)
        return 2
