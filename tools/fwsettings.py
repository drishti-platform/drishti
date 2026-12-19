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

"""The framework's own settings helpers, on top of the Drishti API's SDK (``drishti_sdk.settings``: the file format, profiles, the server's
address, the layers of one install; ``drishti_sdk._launcher``: ``--settings``, ``--profile``, the retired names and the trust rule of the
launch roots). What is here is what only the framework's tools need: the launch roots a tool puts into its environment
(:func:`apply_roots`), the list-valued roots (:func:`folder_list`), the one list of profile names, the server a tool talks to
(:func:`named_server`), ``-Ddrishti.settings.file`` for a JVM, the dated folder setup moves old files into, and the checkout test
(:func:`other_home`). The SDK's names are imported from the SDK where they are used, never re-exported here. Standard library only."""
from __future__ import annotations

import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import sdkwheel  # noqa: E402,F401  (the pinned Drishti API wheel on the path: tools/sdkwheel.py)
from drishti_sdk import _launcher  # noqa: E402
from drishti_sdk.settings import PROPERTY, SettingsError, files, home_value, read_all, server_url  # noqa: E402

FLAG = "-D" + PROPERTY + "="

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
#: the environment values a settings file replaced: {variable: the old value}; none now (the environment beats the file), kept for the setup report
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
    """Puts the launch roots the files name into the environment the Python tools read, for each root the environment does not already
    name: command line > environment > settings file (the order of every launch setting), so a variable the operator exported is kept
    and the file's value fills the gap. The variables set, in order."""
    import os
    env = os.environ if environ is None else environ
    out = []
    home = (env.get("DRISHTI_HOME") or "").strip() or (entries.get("drishti.home") or "").strip() or str(Path(__file__).resolve().parents[1])
    for key in ROOTS:
        value = home_value((entries.get(key) or "").strip(), home)
        if not value:
            continue
        if key in LIST_ROOTS:
            folder_list(value, key)                  # each entry absolute; the value itself passes whole
        if (env.get(env_name(key)) or "").strip():
            continue                                 # the environment names it: kept
        env[env_name(key)] = value
        out.append(env_name(key))
    return out


def pop_option(argv: list[str]) -> tuple[list[str], str | None]:
    """``argv`` without ``--settings <path>`` / ``--settings=<path>`` and the path (None when absent); the paths are validated."""
    rest, path = _launcher.pop_option(argv)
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

