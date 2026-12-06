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

"""The settings files' format and the options of a command line: the same rules as the Java ``SettingsFile`` (Drishti Tools,
``tools-settings``). One absolute path, or several joined by commas (a later file wins); never searched for, never relative to the working
folder. One ``key=value`` per line; blank lines and lines starting with ``#`` or ``;`` are comments; a section whose name has a dot
(``[lake.demo]``) is a namespace that prefixes its keys (``root=`` is ``lake.demo.root``), a section without a dot (``[roots]``) is a label
whose keys are full names. Standard library only."""
from __future__ import annotations

import os
from collections.abc import Mapping, Sequence
from pathlib import Path

PROPERTY = "drishti.settings.file"
#: the one settings key of the server's address: the console's server and every tool's ``--server`` default
SERVER_KEY = "console.backend.url"
#: a profile is a committed settings file of the install: <home>/config/profiles/<name>.ini
_PROFILES = ("config", "profiles")
_PROFILE_NAMES = Path("config") / "profiles" / "profile-names.json"


class SettingsError(ValueError):
    """A settings file is relative, missing, unreadable or malformed; the message says which and where."""


def check(path: str | os.PathLike[str]) -> Path:
    """The file as an absolute path that exists; ``SettingsError`` otherwise."""
    p = Path(str(path))
    if not p.is_absolute():
        raise SettingsError(f'{PROPERTY} must be a full absolute path, got "{path}" (it is never searched for and never relative to the '
                            "working folder)")
    if not p.is_file():
        raise SettingsError(f"{PROPERTY} names {p}, which is not a file")
    return p


def files(named: str) -> list[Path]:
    """The files a comma-joined value names, each checked."""
    return [check(part.strip()) for part in str(named).split(",") if part.strip()]


def read(path: str | os.PathLike[str]) -> dict[str, str]:
    """One file's entries in file order (a later duplicate key wins)."""
    p = check(path)
    out: dict[str, str] = {}
    prefix = ""
    for n, raw in enumerate(p.read_text(encoding="utf-8-sig").splitlines(), 1):      # utf-8-sig: a byte-order mark (Notepad) is dropped
        line = raw.strip()
        if not line or line.startswith(("#", ";")):
            continue
        if line.startswith("[") and line.endswith("]"):
            section = line[1:-1].strip()
            prefix = section + "." if "." in section else ""
            continue
        key, eq, value = line.partition("=")
        if not eq or not key.strip():
            raise SettingsError(f'{p}:{n}: expected key=value, got "{line}"')
        out[prefix + key.strip()] = value.strip()
    return out


def read_all(named: str) -> dict[str, str]:
    """The entries of every file named, a later file beating an earlier one."""
    out: dict[str, str] = {}
    for f in files(named):
        out.update(read(f))
    return out


def origins(named: str) -> dict[str, Path]:
    """Which file each key's winning value came from."""
    out: dict[str, Path] = {}
    for f in files(named):
        for key in read(f):
            out[key] = f
    return out


def _pop(argv: list[str], flag: str, need: str) -> tuple[list[str], list[str]]:
    rest: list[str] = []
    got: list[str] = []
    it = iter(argv)
    for a in it:
        if a == flag:
            v = next(it, None)
            if v is None:
                raise SettingsError(f"{flag} needs {need}")
            got.append(v)
        elif a.startswith(flag + "="):
            got.append(a.split("=", 1)[1])
        else:
            rest.append(a)
    return rest, got


def pop_option(argv: list[str]) -> tuple[list[str], str | None]:
    """``argv`` without ``--settings <path>`` / ``--settings=<path>``, and its value with every path checked (None when absent)."""
    rest, got = _pop(argv, "--settings", "the absolute path of the settings file")
    value = got[-1] if got else None
    if value is not None:
        files(value)
    return rest, value


def pop_profile(argv: list[str]) -> tuple[list[str], list[str]]:
    """``argv`` without ``--profile <name>`` / ``--profile=<name>`` (repeatable, or comma-joined), and the names in order."""
    rest, got = _pop(argv, "--profile", "a name (demo, samples, qa)")
    return rest, [x.strip() for v in got for x in v.split(",") if x.strip()]


def _profile_path(home: str | os.PathLike[str], name: str) -> Path:
    n = str(name).strip()
    if not n or not all(c.isalnum() or c in "-_" for c in n):
        raise SettingsError(f"--profile {name!r}: a profile is a name (demo, samples, qa), the file config/profiles/<name>.ini")
    p = Path(home).resolve().joinpath(*_PROFILES, n + ".ini")
    if not p.is_file():
        known = sorted(f.stem for f in p.parent.glob("*.ini")) if p.parent.is_dir() else []
        raise SettingsError(f"--profile {n}: no profile file {p} (the profiles: {', '.join(known) or 'none'})")
    return p


def with_profiles(named: str | None, home: str | os.PathLike[str], names: Sequence[str]) -> str | None:
    """The settings value with each profile's file appended (a later file wins), each once."""
    parts = [p.strip() for p in str(named or "").split(",") if p.strip()]
    for n in names or []:
        p = str(_profile_path(home, n))
        if p not in parts:
            parts.append(p)
    return ",".join(parts) or None


def java_flag(named: str) -> str:
    """``-Ddrishti.settings.file=<the absolute paths>`` for any JVM a tool starts."""
    return "-D" + PROPERTY + "=" + ",".join(str(f) for f in files(named))


def resolve(named: str, explicit: dict[str, str] | None = None) -> dict[str, str]:
    """The files' entries minus those the caller set explicitly (``explicit`` wins), as the Java side does with ``-D``."""
    given = explicit or {}
    return {k: v for k, v in read_all(named).items() if k not in given}


def env_name(key: str) -> str:
    """The environment variable of a key, as the Java side names it (``drishti.data.dir`` is ``DRISHTI_DATA_DIR``)."""
    return key.upper().replace(".", "_").replace("-", "_")


def server_url(entries: dict[str, str], host: str = "127.0.0.1") -> str | None:
    """The server's address the settings give: ``console.backend.url``, else ``http://<host>:<server.port>`` when a file moves the
    server's port, else None."""
    url = str(entries.get(SERVER_KEY) or "").strip()
    if url:
        return url.rstrip("/")
    port = str(entries.get("server.port") or "").strip()
    return f"http://{host}:{port}" if port.isdigit() else None


def named_server(given: str | None, keys: dict[str, str], host: str = "localhost") -> str | None:
    """The server a tool talks to: ``--server``, else ``DRISHTI_SERVER``, else the files'; None when nothing names one. Never an
    implicit localhost."""
    return (given or "").strip() or (os.environ.get("DRISHTI_SERVER") or "").strip() or server_url(keys, host) or None


def profile_of(keys: dict[str, str]) -> str:
    """The profile the settings name (``drishti.profile``, else ``DRISHTI_PROFILE``): its name by the framework's one list of spellings
    when the framework is known, else the text as typed lower case."""
    import json
    from drishti_sdk import _where
    raw = (keys.get("drishti.profile") or os.environ.get("DRISHTI_PROFILE") or "").strip().lower()
    base = _where.framework()
    f = base / _PROFILE_NAMES if base is not None else None
    if f is None or not f.is_file():
        return raw
    for name, other in json.loads(f.read_text(encoding="utf-8"))["names"].items():
        if raw == name.lower() or raw in (str(x).strip().lower() for x in other):
            return name.lower()
    return raw


def console_keys(entries: Mapping[str, str]) -> dict[str, str]:
    """The entries under ``console.`` with the prefix cut: all the console reads of the layered files."""
    return {k[len("console."):]: v for k, v in entries.items() if k.startswith("console.") and len(k) > len("console.")}
