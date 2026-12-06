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

"""The one script every IDE launcher runs (IntelliJ IDEA, PyCharm, VS Code): it finds this machine's settings folder from the environment
variable ``DRISHTI_ENVS`` and starts the framework tool with the settings file in it, so no launcher names a folder of anybody's machine
(IntelliJ and PyCharm do not expand environment variables in a run configuration, so the launcher calls this script).

    python tools/ide_launch.py drishti [--profile P] [--no-settings] -- COMMAND...   tools/drishti.py with --settings $DRISHTI_ENVS/dev.ini
    python tools/ide_launch.py console [--profile P] -- ARGS...                       drishti-console/run_drishti_web.py, the same settings
    python tools/ide_launch.py server --profile P [--debug-port N]                    drishti.py start server in the foreground, with a debug
                                                                                      port a Remote JVM Debug launcher attaches to

``DRISHTI_ENVS`` is the settings folder (absolute; it holds ``dev.ini`` once ``setup`` has run, and ``setup`` writes there). It unset, or
not an absolute folder, or without ``dev.ini`` (setup excepted): the script stops with one line that says what to set. The generated
launchers are ``python tools/drishti.py launchers`` (tools/launch/launchers.yaml)."""
from __future__ import annotations

import argparse
import os
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
ENV = "DRISHTI_ENVS"


def envs_dir(environ=None) -> Path:
    """The settings folder named by DRISHTI_ENVS (absolute), else a clear stop."""
    given = (os.environ if environ is None else environ).get(ENV, "").strip()
    if not given:
        raise SystemExit(f"{ENV} is not set: set it to your settings folder (the one setup writes dev.ini into; docs/guides/IDE_GUIDE.md "
                         "section 2), then start the IDE or this terminal again")
    folder = Path(given).expanduser()
    if not folder.is_absolute():
        raise SystemExit(f"{ENV}={given} is not an absolute path: name your settings folder in full")
    return folder


def settings_file(folder: Path, needed: bool) -> Path:
    ini = folder / "dev.ini"
    if needed and not ini.is_file():
        raise SystemExit(f"{ENV}={folder} holds no dev.ini: run the setup launcher (or python tools/drishti.py setup --envs-dir {folder}) first")
    return ini


def command(argv: list[str], environ=None) -> tuple[list[str], dict]:
    """(the command line, the environment it adds) for these arguments."""
    p = argparse.ArgumentParser(prog="ide_launch.py", description=__doc__.split("\n\n")[0])
    p.add_argument("kind", choices=("drishti", "console", "server"))
    p.add_argument("--profile")
    p.add_argument("--no-settings", action="store_true", help="drishti only: setup, which makes the settings file")
    p.add_argument("--debug-port", type=int, help="server only: the JDWP port a Remote JVM Debug launcher attaches to")
    mine, rest = (argv[:argv.index("--")], argv[argv.index("--") + 1:]) if "--" in argv else (argv, [])
    a = p.parse_args(mine)
    if a.kind == "server" and not a.profile:
        raise SystemExit("ide_launch.py server: --profile is required")
    folder = envs_dir(environ)
    py = sys.executable
    if a.kind == "console":
        return [py, str(ROOT / "drishti-console" / "run_drishti_web.py"), "--settings", str(settings_file(folder, True)),
                *(["--profile", a.profile] if a.profile else []), *rest], {}
    head = [py, str(ROOT / "tools" / "drishti.py")]
    if a.kind == "server":
        # the debug port answers this machine only: a JDWP port on every interface would run code for anyone on the network
        opt = ["--java-opt=-agentlib:jdwp=transport=dt_socket,server=y,suspend=n,address=127.0.0.1:%d" % a.debug_port] if a.debug_port else []
        return [*head, "--settings", str(settings_file(folder, True)), "--profile", a.profile, "start", "server", *opt, *rest], {}
    if a.no_settings:                                    # setup: it makes the settings file, in the folder DRISHTI_ENVS names
        return [*head, *rest, "--envs-dir", str(folder)], {}
    return [*head, "--settings", str(settings_file(folder, True)), *(["--profile", a.profile] if a.profile else []), *rest], {}


def main(argv: list[str]) -> int:
    cmd, extra = command(argv)
    return subprocess.call(cmd, cwd=str(ROOT), env={**os.environ, **extra})


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
