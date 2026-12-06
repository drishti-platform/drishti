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

"""One settings folder per install and its layered files (docs/guides/SDK_GUIDE.md, "Your application's settings file").

``DRISHTI_ENVS`` names the settings folder of one install, as an absolute path, with no default. The files and their order: ``base.ini``
(required; ``setup`` writes it once), ``console.ini`` (optional, the framework's), one ``<app>.ini`` per application in name order (the
application's own keys only), ``secrets.ini`` (optional, last; a person writes it). ``write_app`` is the only function of the SDK that
writes into the folder, and only the calling application's own file. Standard library only."""
from __future__ import annotations

import os
import re
import tempfile
from collections.abc import Collection, Mapping
from pathlib import Path

from drishti_sdk import SdkError, _where
from drishti_sdk.settings import _format
from drishti_sdk.settings._format import SettingsError

ENVS = "DRISHTI_ENVS"
BASE = "base.ini"
CONSOLE = "console.ini"
SECRETS = "secrets.ini"
#: file stems no application may use
RESERVED = frozenset({"base", "console", "secrets", "dev", "prod", "test"})
#: key prefixes an application file may not set (a prefix ending in a dot is a namespace, any other is the key itself)
FORBIDDEN_IN_APP: tuple[str, ...] = (
    "drishti.home", "drishti.data.dir", "drishti.modules.home", "drishti.lib.path", "drishti.site.dir", "drishti.python",
    "drishti.java.home", "drishti.profile", "drishti.settings.", "drishti.module.homes", "drishti.module.dir.", "server.", "console.")

_ID = re.compile(r"^[a-z][a-z0-9]*(-[a-z0-9]+)*$")
_SECRET_WORDS = frozenset({"secret", "secrets", "password", "passwd", "passphrase", "token", "key", "credential", "credentials", "apikey"})
_KNOWN_SECRETS = frozenset({"drishti.security.secret", "drishti.security.metrics-token", "spring.mail.password", "spring.datasource.password",
                            "drishti.identity.database-password", "drishti.identity.seed-password", "drishti.http.proxy.password"})
_MODULE_ID = re.compile(r"^id:\s*([A-Za-z0-9._-]+)\s*$", re.MULTILINE)


class WriteRefused(SdkError):
    """A write to a settings file the caller does not own; names the file and the owner."""


def _is_secret(key: str) -> bool:
    """The masking rule of the server (``EffectiveSettingsController.isSecret``): a known secret, or a word of the key that says so."""
    return key in _KNOWN_SECRETS or any(w in _SECRET_WORDS for w in re.split(r"[.\-_\[\]]+", key.lower()))


def envs_dir(environ: Mapping[str, str] | None = None) -> Path:
    """The settings folder ``DRISHTI_ENVS`` names (absolute), else a refusal that says what to set. No default folder."""
    given = (os.environ if environ is None else environ).get(ENVS, "").strip()
    if not given:
        raise SettingsError(f"{ENVS} is not set: set it to the settings folder of this install (an absolute path; run setup with "
                            "--envs-dir to make it), then start the tool again")
    folder = Path(given).expanduser()
    if not folder.is_absolute():
        raise SettingsError(f"{ENVS}={given} is not an absolute path: name your settings folder in full")
    return folder


def _folder(envs: Path | None, environ: Mapping[str, str] | None) -> Path:
    return Path(envs) if envs is not None else envs_dir(environ)


def _app_files(folder: Path) -> list[Path]:
    """The application files of a folder in name order: ``*.ini`` whose stem is a well-formed id and not reserved."""
    if not folder.is_dir():
        return []
    return sorted((f for f in folder.glob("*.ini") if f.is_file() and f.stem not in RESERVED and _ID.match(f.stem)), key=lambda f: f.name)


def layered(envs: Path | None = None, environ: Mapping[str, str] | None = None) -> list[Path]:
    """The layered list of a settings folder: ``base.ini``, ``console.ini`` if present, each application file in name order,
    ``secrets.ini`` if present."""
    folder = _folder(envs, environ)
    base = folder / BASE
    if not base.is_file():
        raise SettingsError(f"{folder} holds no {BASE}: run setup for this install (python tools/drishti.py setup --envs-dir {folder})")
    return [base] + [f for f in (folder / CONSOLE,) if f.is_file()] + _app_files(folder) + [f for f in (folder / SECRETS,) if f.is_file()]


def named(given: str | None = None, envs: Path | None = None, environ: Mapping[str, str] | None = None) -> str:
    """What a tool passes on: ``given`` (``--settings``) as it is, else ``layered()`` comma-joined."""
    if given is not None and str(given).strip():
        return str(given)
    return ",".join(str(f) for f in layered(envs, environ))


def app_file(app: str, envs: Path | None = None, environ: Mapping[str, str] | None = None) -> Path:
    """``<envs>/<app>.ini``; refuses a reserved or malformed name."""
    if app in RESERVED:
        raise WriteRefused.of(f"settings file {app}.ini", f"{app} is a reserved name ({', '.join(sorted(RESERVED))})",
                              "name the file after one of your module ids")
    if not _ID.match(app or ""):
        raise WriteRefused.of(f"settings file {app}.ini", f"{app!r} is not a module id (lower case words joined by -)",
                              "name the file after one of your module ids")
    return _folder(envs, environ) / f"{app}.ini"


def _forbidden(key: str, modules: Collection[str] | None) -> str | None:
    for prefix in FORBIDDEN_IN_APP:
        if key == prefix.rstrip(".") or (prefix.endswith(".") and key.startswith(prefix)) or key.startswith(prefix + "."):
            return "base.ini" if not key.startswith("console.") else "base.ini or console.ini"
    if _is_secret(key):
        return "secrets.ini"
    parts = key.split(".")
    if modules and len(parts) > 3 and parts[:2] == ["drishti", "module"] and parts[2] not in modules:
        return f"the settings file of the application that owns module {parts[2]}"
    return None


def app_problems(path: Path, modules: Collection[str]) -> list[str]:
    """What an application file may not hold: a forbidden key, another module's key; one line each naming the file that should hold it."""
    out = []
    for key in _format.read(path):
        where = _forbidden(key, modules)
        if where:
            out.append(f"{path}: {key} does not belong in an application file; put it in {where}")
    return out


def _module_ids(root: Path) -> list[str]:
    """The ``id:`` of every ``module.yaml`` under an application root (three folders deep at most, hidden folders skipped)."""
    ids: list[str] = []
    stack = [(root, 0)]
    while stack:
        folder, depth = stack.pop()
        try:
            entries = sorted(folder.iterdir())
        except OSError:
            continue
        for e in entries:
            if e.name == "module.yaml" and e.is_file():
                m = _MODULE_ID.search(e.read_text(encoding="utf-8", errors="replace"))
                if m:
                    ids.append(m.group(1))
            elif e.is_dir() and depth < 3 and not e.name.startswith(".") and e.name not in ("node_modules", "target", "tests", "__pycache__"):
                stack.append((e, depth + 1))
    return sorted(set(ids))


def write_app(app: str, entries: Mapping[str, str], envs: Path | None = None, environ: Mapping[str, str] | None = None) -> Path:
    """Writes the calling application's own ``<app>.ini`` (atomically, keys sorted). Refuses any other file, any forbidden key and an
    ``app`` that is not a module id of the application whose bootstrap ran."""
    root = _where.application()
    if root is None:
        raise WriteRefused.of(f"write {app}.ini", "no application is registered: the framework's own tools may not write an application's file",
                              "call it from an application's tools, after its bootstrap ran")
    target = app_file(app, envs, environ)
    ids = _module_ids(root)
    if app not in ids:
        owner = ", ".join(ids) or "none"
        raise WriteRefused.of(f"write {target}", f"{app} is not a module id of the application at {root} (its modules: {owner}); "
                              "the file belongs to another application", "write only your own application's file")
    for key, value in entries.items():
        where = _forbidden(key, ids)
        if where:
            raise WriteRefused.of(f"write {target}", f"{key} does not belong in an application file", f"put it in {where}")
        if "\n" in str(value) or "\r" in str(value) or "\n" in key or "=" in key:
            raise WriteRefused.of(f"write {target}", f"{key} has a line break or an = in it", "use one line per value")
    target.parent.mkdir(parents=True, exist_ok=True)
    lines = [f"# {app}: written by {app}'s tools through drishti_sdk.settings.write_app; edit by hand if you need to", f"[{app}]"]
    lines += [f"{k}={entries[k]}" for k in sorted(entries)]
    fd, tmp = tempfile.mkstemp(prefix=f".{app}-", suffix=".tmp", dir=str(target.parent))
    try:
        with os.fdopen(fd, "w", encoding="utf-8", newline="\n") as out:
            out.write("\n".join(lines) + "\n")
        os.replace(tmp, target)
    except BaseException:
        Path(tmp).unlink(missing_ok=True)
        raise
    return target


def problems(envs: Path | None = None, environ: Mapping[str, str] | None = None) -> list[str]:
    """``settings check``: no ``base.ini``, a stray file, an application file with a forbidden key, a key two application files set."""
    folder = _folder(envs, environ)
    out: list[str] = []
    if not folder.is_dir():
        return [f"{folder} is not a folder: run setup for this install"]
    if not (folder / BASE).is_file():
        out.append(f"{folder} holds no {BASE}: run setup for this install")
    apps = _app_files(folder)
    for f in sorted(folder.glob("*.ini")):
        if f not in apps and f.stem not in RESERVED:
            out.append(f"{f}: not read: the name is not a module id (lower case words joined by -)")
    seen: dict[str, Path] = {}
    for f in apps:
        try:
            keys = _format.read(f)
        except SettingsError as e:
            out.append(str(e))
            continue
        out += app_problems(f, ())
        for k in keys:
            if k in seen:
                out.append(f"{k} is set by both {seen[k]} and {f}: keep it in one file")
            seen.setdefault(k, f)
    return out
