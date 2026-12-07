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

"""The optional settings file, Python side: the same file and rules as the Java ``SettingsFile`` (Drishti Tools, `tools-settings`).

``--settings /absolute/path/drishti.ini[,/absolute/path/secrets.ini]`` on a tool's command line (``-Ddrishti.settings.file=`` for a JVM).
The paths are never discovered: no environment search, no home folder, no working folder; a relative path is refused and a missing file is
an error. Format: one ``key=value`` per line; blank lines and lines starting with ``#`` or ``;`` are comments; a section whose name has a
dot (``[lake.demo]``) is a namespace that prefixes its keys (``root=`` is ``lake.demo.root``), a section without a dot (``[roots]``) is a
label whose keys are full names. A later file beats an earlier one; an explicit argument or ``-D`` beats every file; the files beat the
defaults. Standard library only."""
from __future__ import annotations

import importlib.util
from pathlib import Path

# the format itself, one reader for the console and the tools: drishti-console/core/settings_ini.py (standard library only)
_SPEC = importlib.util.spec_from_file_location("drishti_settings_ini", Path(__file__).resolve().parents[1] / "drishti-console" / "core" / "settings_ini.py")
_INI = importlib.util.module_from_spec(_SPEC)
_SPEC.loader.exec_module(_INI)

PROPERTY = _INI.PROPERTY
FLAG = "-D" + PROPERTY + "="
SettingsError = _INI.SettingsError
check, files, read, read_all = _INI.check, _INI.files, _INI.read, _INI.read_all
profile_path, pop_profile, with_profiles, home_value = _INI.profile_path, _INI.pop_profile, _INI.with_profiles, _INI.home_value
server_url = _INI.server_url
retired_env, NO_DEFAULT_TARGET, RETIRED_ENV = _INI.retired_env, _INI.NO_DEFAULT_TARGET, _INI.RETIRED_ENV
names_home = _INI.names_home   # the one test of "this settings file is this checkout's" (the tools and the console)

#: the one list of profile names (shared with the server, built into its jar, and the console), under an install's home
PROFILE_NAMES = Path("config") / "profiles" / "profile-names.json"


def profile_spellings(home: Path | None = None) -> dict[str, str]:
    """Every accepted spelling of a profile name (lower case) to the name, from ``<home>/config/profiles/profile-names.json`` (this
    checkout's when ``home`` has none): the tools' one reader of the list."""
    import json
    f = Path(home) / PROFILE_NAMES if home is not None and (Path(home) / PROFILE_NAMES).is_file() else Path(__file__).resolve().parents[1] / PROFILE_NAMES
    out: dict[str, str] = {}
    for name, other in json.loads(f.read_text(encoding="utf-8"))["names"].items():
        out[name.lower()] = name.lower()
        out.update({str(x).strip().lower(): name.lower() for x in other})
    return out


def profile_of(keys: dict) -> str:
    """The profile the settings name (``drishti.profile``, else ``DRISHTI_PROFILE``): its name by the one list, or the text as typed when the
    list does not know it (the server and the console refuse it)."""
    import os
    raw = (keys.get("drishti.profile") or os.environ.get("DRISHTI_PROFILE") or "").strip().lower()
    return profile_spellings().get(raw, raw)


#: what a command that talks to a server says when nothing names one: there is no implicit server (owner rule: no implicit targets)
NO_SERVER = ("no server named: give --server, set DRISHTI_SERVER, or name it in the settings file (console.backend.url, or a profile's "
             "server.port); there is no default server")


def named_server(given: str | None, keys: dict, host: str = "localhost") -> str | None:
    """The server a tool talks to: ``--server`` (``given``), else ``DRISHTI_SERVER``, else the settings files' (``console.backend.url``, or
    ``http://<host>:<server.port>``); None when nothing names one. The one rule for every tool; never an implicit localhost:18480."""
    import os
    return (given or "").strip() or (os.environ.get("DRISHTI_SERVER") or "").strip() or server_url(keys, host) or None


def resolve(named, explicit: dict[str, str] | None = None) -> dict[str, str]:
    """The files' entries minus those the caller set explicitly (``explicit`` wins), as the Java side does with -D."""
    given = explicit or {}
    return {k: v for k, v in read_all(named).items() if k not in given}


def java_flag(named) -> str:
    """``-Ddrishti.settings.file=<the absolute paths>``, for any java the tool launches."""
    return FLAG + ",".join(str(f) for f in files(named))


#: the launch roots whose value is a list of folders (comma-joined, absolute): they pass whole, nothing joins or anchors them as one path
LIST_ROOTS = ("drishti.modules.home",)


def folder_list(value: str, key: str = "drishti.modules.home", check: bool = True) -> list[str]:
    """The folders of a list-valued setting (``drishti.modules.home``, ``drishti.engine-lib.path``): comma-split, each entry stripped, as written.
    One entry is as it always was; with two or more, each must be an absolute path (a list is never anchored): else a refusal in words (``check=False`` only splits)."""
    parts = [x.strip() for x in str(value).split(",") if x.strip()]
    if check and len(parts) > 1:
        for x in parts:
            if not (x.startswith("/") or x.startswith("\\\\") or (len(x) > 2 and x[1] == ":" and x[2] in "/\\") or x.startswith("${drishti.home}")):
                raise SettingsError(f"{key} names '{x}', a relative path, in a list of {len(parts)} folders: give each folder as an absolute path")
    return parts


#: the launch roots a Python tool reads from its environment (DRISHTI_HOME, DRISHTI_DATA_DIR, DRISHTI_MODULES_HOME, DRISHTI_LIB_PATH)
ROOTS = ("drishti.home", "drishti.data.dir", "drishti.modules.home", "drishti.lib.path")
#: every DRISHTI_* variable that names a folder, the test of "outside this checkout" and the trust rule: one copy, the console's reader
ROOT_VARS, inside, foreign_vars, drop_foreign_vars = _INI.ROOT_VARS, _INI.inside, _INI.foreign_vars, _INI.drop_foreign_vars
#: the environment values :func:`apply_roots` replaced with the file's (the file wins): {variable: the old value}
REPLACED: dict[str, str] = {}


def env_name(key: str) -> str:
    """The environment variable of a key, as the Java side names it (``drishti.data.dir`` is ``DRISHTI_DATA_DIR``)."""
    return key.upper().replace(".", "_").replace("-", "_")



def dated_folder(edir: Path, now=None) -> Path:
    """A new folder ``replaced-YYYY-MM-DD-HHMM`` in the settings folder (``-2``, ``-3`` ... when it exists; made atomically, so two runs
    in the same second never share one): where setup and ``launchers --machine`` move a file they would otherwise overwrite."""
    import datetime
    stamp = (now or datetime.datetime.now()).strftime("%Y-%m-%d-%H%M")
    n = 1
    while True:
        folder = edir / (f"replaced-{stamp}" if n == 1 else f"replaced-{stamp}-{n}")
        try:
            folder.mkdir(parents=True)
            return folder
        except FileExistsError:
            n += 1


def move_to_dated(files, edir: Path, folder: Path | None = None) -> Path:
    """Moves ``files`` into ``folder`` (a new :func:`dated_folder` of ``edir`` when None) and returns it; nothing is overwritten or
    deleted. A file another program holds open (Windows) raises :class:`MovedError` naming it, the files before it already moved."""
    import shutil
    try:
        folder = folder or dated_folder(edir)
    except OSError as e:                            # the settings folder itself may not be written (read only, another account's)
        names = ", ".join(str(f) for f in files)
        raise MovedError(f"{names} could not be moved: {edir} is not writable ({e.strerror or e}). Fix: check you may write to {edir} "
                         f"(or move {names} away yourself) and run the command again") from None
    for f in files:
        try:
            shutil.move(str(f), str(folder / Path(f).name))
        except OSError as e:
            raise MovedError(f"{f} could not be moved to {folder} ({e.strerror or e}). Fix: close the program that has {Path(f).name} "
                             f"open, or check you may write to {folder}, and run the command again") from None
    return folder


class MovedError(OSError):
    """A settings-folder file could not be moved aside (open in another program): said in one line naming the file."""


def apply_roots(entries: dict[str, str], environ=None) -> list[str]:
    """Puts the launch roots the files name into the environment the Python tools read, the Java order: the settings file beats the
    environment (as ``LaunchRoots`` does: -D, then the file, then the environment), so a stale ``DRISHTI_DATA_DIR`` from an old ``setx``
    never overrides a correct dev.ini. A value replaced is kept in :data:`REPLACED`; the variables set, in order."""
    import os
    env = os.environ if environ is None else environ
    out = []
    home = (entries.get("drishti.home") or "").strip() or (env.get("DRISHTI_HOME") or "").strip() or str(Path(__file__).resolve().parents[1])
    for key in ROOTS:
        value = home_value((entries.get(key) or "").strip(), home)
        if not value:
            continue
        if key in LIST_ROOTS:
            folder_list(value, key)                  # each entry absolute; the value itself passes whole
        old = (env.get(env_name(key)) or "").strip()
        if old and old != value:
            REPLACED[env_name(key)] = old
        if old != value:
            env[env_name(key)] = value
            out.append(env_name(key))
    return out


def pop_option(argv: list[str]) -> tuple[list[str], str | None]:
    """``argv`` without ``--settings <path>`` / ``--settings=<path>`` and the path (None when absent); the paths are validated."""
    rest, path = _INI.pop_option(argv)
    if path is not None:
        files(path)
    return rest, path


def other_home(entries: dict[str, str], checkout: Path | None = None) -> str | None:
    """A WARNING when the settings file names a drishti.home other than this checkout (an old settings file from an earlier copy): the
    tools then read and write that other folder's data and modules. None when they agree or when the file names no drishti.home."""
    import os
    named = (entries.get("drishti.home") or "").strip()
    if not named:
        return None
    here = (checkout or Path(__file__).resolve().parents[1])
    a, b = Path(named).expanduser(), here
    try:
        if a.exists() and os.path.samefile(a, b):
            return None
    except OSError:
        pass
    norm = lambda p: os.path.normcase(os.path.normpath(str(p.expanduser().absolute()))).rstrip("\\/")
    if norm(a) == norm(b):
        return None
    return (f"WARNING: your settings file names drishti.home={named}, but these tools are in {here}: their data and modules come from"
            f" {named}. If that is not what you want, run python tools/drishti.py setup: it moves the old settings files to a dated folder in"
            f" drishti-envs and writes fresh ones for this checkout.")

