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

"""The layered settings of one install and one application (the module model, section 8.2): ``base.ini``, then ``<app>.ini``, then ``secrets.ini``,
all from the folder the environment variable ``DRISHTI_ENVS`` names (an absolute folder; no default).

``python tools/drishti.py --app banking start server`` reads ``base.ini,banking.ini,secrets.ini``; with no application the list is ``base.ini,secrets.ini``
(the Shell). ``base.ini`` and the named ``<app>.ini`` must exist (a missing one is refused in words naming the file and the command that makes it);
``secrets.ini`` is optional, as in the Python SDK. **An application writes only its own file**: :func:`write_app` refuses a reserved or malformed
name, a key that belongs to the install (``base.ini``) or is a secret (``secrets.ini``), and a file of another application.

One implementation: the names, the reserved words and the forbidden-key rule are those of ``drishti_sdk.settings`` (the Python SDK, branch
w33-sdk). The SDK lists every application file of the folder (``layered()``); this module lists one (``layered(app)``). When the SDK is merged into
this line (W35) ``layered`` gains an ``app`` argument there and the bodies below become imports of it; the names here already match, so no caller
changes. Standard library only."""
from __future__ import annotations

import os
import re
import tempfile
from collections.abc import Collection, Mapping
from pathlib import Path

import settingsfile

ENVS = "DRISHTI_ENVS"
BASE = "base.ini"
SECRETS = "secrets.ini"
#: file stems no application may use
RESERVED = frozenset({"base", "console", "secrets", "dev", "prod", "test"})
#: key prefixes an application file may not set (a prefix ending in a dot is a namespace, any other is the key itself): they belong to the install
FORBIDDEN_IN_APP: tuple[str, ...] = (
    "drishti.home", "drishti.data.dir", "drishti.modules.home", "drishti.lib.path", "drishti.site.dir", "drishti.python",
    "drishti.java.home", "drishti.profile", "drishti.settings.", "drishti.module.homes", "drishti.module.dir.", "server.", "console.")
#: the keys an application's installer sets: the application's folders and its distribution (lists are comma-joined absolute paths)
#: (the one exception to the forbidden list: an application owns its module and engine folders, section 8.3)
APP_KEYS = ("drishti.distribution", "drishti.modules.home", "drishti.engine-lib.path")

#: an application id is a module id: the character class of ``ModuleIds.PATTERN`` (``[a-z0-9][a-z0-9_-]{0,63}``) with at least one letter
_ID = re.compile(r"^(?=.*[a-z])[a-z0-9][a-z0-9_-]{0,63}$")
_SECRET_WORDS = frozenset({"secret", "secrets", "password", "passwd", "passphrase", "token", "key", "credential", "credentials", "apikey"})
_KNOWN_SECRETS = frozenset({"drishti.security.secret", "drishti.security.metrics-token", "spring.mail.password", "spring.datasource.password",
                            "drishti.identity.database-password", "drishti.identity.seed-password", "drishti.http.proxy.password"})


class LayerError(settingsfile.SettingsError):
    """A settings folder or file that is missing or not allowed; the text says what to set or run."""


def _is_secret(key: str) -> bool:
    """The masking rule of the server (``EffectiveSettingsController.isSecret``): a known secret, or a word of the key that says so."""
    return key in _KNOWN_SECRETS or any(w in _SECRET_WORDS for w in re.split(r"[.\-_\[\]]+", key.lower()))


def envs_dir(environ: Mapping[str, str] | None = None) -> Path:
    """The settings folder ``DRISHTI_ENVS`` names (absolute), else a refusal that says what to set. No default folder."""
    given = (os.environ if environ is None else environ).get(ENVS, "").strip()
    if not given:
        raise LayerError(f"{ENVS} is not set: set it to the settings folder of this install (an absolute path; python tools/drishti.py setup "
                         "--envs-dir makes one), then run the command again")
    folder = Path(given).expanduser()
    if not folder.is_absolute():
        raise LayerError(f"{ENVS}={given} is not an absolute path: name your settings folder in full")
    return folder


def check_app(app: str) -> str:
    """``app`` when it is a well-formed, unreserved application id (lower case words joined by -), else a refusal."""
    if app in RESERVED:
        raise LayerError(f"--app {app}: {app} is a reserved name ({', '.join(sorted(RESERVED))}); name the application after its module id")
    if not _ID.match(app or ""):
        raise LayerError(f"--app {app}: not an application id (a module id: lower case letters, digits, - and _, at least one letter, e.g. banking)")
    return app


def app_file(app: str, envs: Path | None = None, environ: Mapping[str, str] | None = None) -> Path:
    """``<envs>/<app>.ini``; refuses a reserved or malformed name."""
    return (Path(envs) if envs is not None else envs_dir(environ)) / f"{check_app(app)}.ini"


def layered(app: str | None = None, envs: Path | None = None, environ: Mapping[str, str] | None = None) -> list[Path]:
    """``base.ini``, ``<app>.ini`` (when an application is named; required), ``secrets.ini`` (when present), in that order: later wins."""
    folder = Path(envs) if envs is not None else envs_dir(environ)
    base = folder / BASE
    if not base.is_file():
        raise LayerError(f"{base} is missing: {BASE} holds the install's own settings (framework folder, data folder, ports); copy "
                         f"config/settings.examples/base.ini into {folder} and edit it, or run python tools/drishti.py setup --envs-dir {folder}")
    out = [base]
    if app:
        mine = app_file(app, folder)
        if not mine.is_file():
            raise LayerError(f"{mine} is missing: it is written by the {app} application's installer. Fix: run python tools/app.py install "
                             f"in the {app} folder (or write {mine} by hand), then start again")
        out.append(mine)
    secrets = folder / SECRETS
    if secrets.is_file():
        out.append(secrets)
    return out


def named(app: str | None = None, envs: Path | None = None, environ: Mapping[str, str] | None = None) -> str:
    """The settings value a tool passes on: the layered files comma-joined (absolute paths)."""
    return ",".join(str(f) for f in layered(app, envs, environ))


def forbidden(key: str) -> str | None:
    """The file a key belongs in when it may not be in an application file, else None."""
    if key in APP_KEYS:
        return None
    for prefix in FORBIDDEN_IN_APP:
        if key == prefix.rstrip(".") or (prefix.endswith(".") and key.startswith(prefix)) or key.startswith(prefix + "."):
            return "base.ini" if not key.startswith("console.") else "base.ini or console.ini"
    if _is_secret(key):
        return "secrets.ini"
    return None


def write_app(app: str, entries: Mapping[str, str], envs: Path | None = None, environ: Mapping[str, str] | None = None,
              modules: Collection[str] | None = None) -> Path:
    """Writes the application's own ``<app>.ini`` (atomically, keys sorted) and nothing else. ``modules`` are the module ids of the
    application being installed: when given, ``app`` must be one of them (an installer cannot write another application's file).
    Refuses a forbidden key and a value with a line break. Never touches ``base.ini`` or ``secrets.ini``."""
    target = app_file(app, envs, environ)
    if modules is not None and app not in set(modules):
        raise LayerError(f"{target}: {app} is not a module id of the application being installed (its modules: {', '.join(sorted(modules)) or 'none'}); "
                         "an application writes only its own settings file")
    for key, value in entries.items():
        where = forbidden(key)
        if where:
            raise LayerError(f"{target}: {key} does not belong in an application file; put it in {where}")
        if "\n" in str(value) or "\r" in str(value) or "\n" in key or "=" in key:
            raise LayerError(f"{target}: {key} has a line break or an = in it: one line per value")
        if key in APP_KEYS:
            for part in str(value).split(","):
                if part.strip() and not Path(part.strip()).is_absolute():
                    raise LayerError(f"{target}: {key} must hold absolute paths ({part.strip()} is not); no folder is fixed or relative")
    target.parent.mkdir(parents=True, exist_ok=True)
    lines = [f"# {app}: written by the {app} installer (tools/app.py install); the whole list is written each time; edit by hand if you need to",
             f"[{app}]"]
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


def app_problems(path: Path) -> list[str]:
    """What an application file may not hold: one line per forbidden key naming the file that should hold it."""
    return [f"{path}: {k} does not belong in an application file; put it in {w}" for k in settingsfile.read(path) if (w := forbidden(k))]
