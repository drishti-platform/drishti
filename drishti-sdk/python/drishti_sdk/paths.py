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

"""Where things are: the framework, the application, the install's launch roots, the jar, the data folder and the Maven arguments.

Standard library only. Nothing here searches a folder: every answer comes from an argument, the settings files, one named environment
variable, or the framework the bootstrap registered. The resolver's answers (``Resolution``, packs, modules, connectors, resources) are
the next piece of this module and read the server jar; until then they are not part of the built surface."""
from __future__ import annotations

import os
import re
from collections.abc import Mapping
from pathlib import Path

from drishti_sdk import SdkError, _where

__all__ = ["Unbuilt", "application", "data_dir", "framework", "home", "launch_roots", "lib_dir", "maven_args", "sdk_dir", "server_jar",
           "stock_modules", "use_data_dir"]

LIB = "lib"
JAR_GLOB = "drishti-server-*-exec.jar"
#: the stock modules a framework install packs (``modules/<name>-*.dmod``)
_STOCK = ("reference-data", "market-data")
_override: str = ""


class Unbuilt(SdkError):
    """No server jar to ask, or the resolver refused."""


def framework() -> Path:
    """The framework folder the bootstrap found. The only way application code learns it."""
    fw = _where.framework()
    if fw is None:
        raise SdkError.of("the framework folder", "no bootstrap has run in this process",
                          "start with drishti_sdk_path.use() (tools/drishti_sdk_path.py of your application)")
    return fw


def application() -> Path | None:
    """The root of the application whose bootstrap ran (the folder above its ``tools/``); None inside the framework's own tools."""
    return _where.application()


def _keys(keys: dict[str, str] | None) -> dict[str, str]:
    return keys if keys is not None else {}


def home(explicit: str | os.PathLike[str] | None = None, env: Mapping[str, str] | None = None, keys: dict[str, str] | None = None) -> tuple[Path, str]:
    """The install folder and where it came from, in the Java order (``LaunchRoots``): ``explicit``, else ``drishti.home`` of the settings
    ``keys``, else ``DRISHTI_HOME``, else the framework the bootstrap registered."""
    env = os.environ if env is None else env
    for name, value in (("--home", str(explicit or "")), ("drishti.home in the settings file", (_keys(keys).get("drishti.home") or "").strip()),
                        ("DRISHTI_HOME", (env.get("DRISHTI_HOME") or "").strip())):
        if value:
            p = Path(value).expanduser()
            if not p.is_absolute():
                raise SdkError.of("the install folder", f"{name} is {value}, a relative path", "name the install folder as an absolute path")
            return p.resolve(), name
    fw = _where.framework()
    if fw is None:
        raise SdkError.of("the install folder", "nothing names it: no --home, no drishti.home, no DRISHTI_HOME, no bootstrap",
                          "set DRISHTI_HOME, or start with drishti_sdk_path.use()")
    return fw, "the framework the bootstrap found"


def lib_dir(home: Path | None = None) -> Path:
    """``<home>/lib``."""
    return (Path(home) if home else globals()["home"]()[0]) / LIB


def sdk_dir(home: Path | None = None) -> Path:
    """``<home>/sdk``."""
    return (Path(home) if home else globals()["home"]()[0]) / "sdk"


def _version_of(base: Path) -> str:
    try:
        found = re.search(r"-Drevision=(\S+)", (base / ".mvn" / "maven.config").read_text(encoding="utf-8"))
    except OSError:
        return ""
    return found.group(1) if found else ""


def server_jar(explicit: str | os.PathLike[str] | None = None, home: Path | None = None, required: bool = True) -> Path | None:
    """The one exec jar of the install: ``explicit``, else the single ``drishti-server-*-exec.jar`` in ``<home>/lib`` whose version is the
    install's. ``Unbuilt`` in words when there is none or more than one; None instead when ``required`` is false."""
    try:
        if explicit:
            p = Path(str(explicit)).expanduser()
            if not p.is_file():
                raise Unbuilt.of("the server jar", f"--jar {explicit} is no such file", "give the path of a server jar")
            return p.resolve()
        base = Path(home) if home else globals()["home"]()[0]
        jars = sorted((base / LIB).glob(JAR_GLOB))
        if not jars:
            raise Unbuilt.of("the server jar", f"no server jar in {base / LIB}", "python tools/drishti.py build jar")
        if len(jars) > 1:
            raise Unbuilt.of("the server jar", f"{base / LIB} holds {len(jars)} server jars ({', '.join(j.name for j in jars)})",
                             "remove all but the version to run (your own jars belong in lib/ext)")
        version = _version_of(base)
        if version and jars[0].name != f"drishti-server-{version}-exec.jar":
            raise Unbuilt.of("the server jar", f"lib/ holds {jars[0].name} but this install is {version}", "python tools/drishti.py build jar")
        return jars[0]
    except Unbuilt:
        if required:
            raise
        return None


def _hv(value: str, base: Path) -> str:
    return value.replace("${drishti.home}", base.as_posix())


def launch_roots(home: Path | None = None, data_dir: Path | None = None, env: Mapping[str, str] | None = None,
                 keys: dict[str, str] | None = None) -> dict[str, tuple[Path, str]]:
    """Every root a launcher uses, each with where it came from, in the Java order: explicit option, settings file, environment, the
    install. ``home``, ``data``, ``modules``, ``config``, ``jar`` (None when there is not exactly one) and ``ext``. Nothing is made."""
    env = os.environ if env is None else env
    k = _keys(keys)
    h, why = globals()["home"](home, env, k)
    out: dict = {"home": (h, why)}
    for name, given, key, var, default in (("data", data_dir, "drishti.data.dir", "DRISHTI_DATA_DIR", "data"),
                                           ("modules", None, "drishti.modules.home", "DRISHTI_MODULES_HOME", "modules")):
        if given:
            out[name] = (Path(given).expanduser().resolve(), f"--{name}-dir" if name == "data" else f"--{name}")
        elif (k.get(key) or "").strip():
            out[name] = (Path(_hv(k[key].strip(), h)).expanduser().resolve(), f"{key} in the settings file")
        elif (env.get(var) or "").strip():
            out[name] = (Path(env[var].strip()).expanduser().resolve(), var)
        else:
            out[name] = (h / default, f"<home>/{default}")
    out["config"] = (h / "config", "<home>/config")
    jars = sorted((h / LIB).glob(JAR_GLOB))
    out["jar"] = (jars[0] if len(jars) == 1 else None,
                  f"<home>/lib/{JAR_GLOB}" if len(jars) == 1 else "none in <home>/lib yet" if not jars else f"{len(jars)} server jars in <home>/lib: keep one")
    out["ext"] = (h / LIB / "ext", "<home>/lib/ext: your jars (drishti.lib.path)")
    return out


def stock_modules(home: Path | None = None) -> list[Path]:
    """The packed stock ``.dmod`` files of the install, sorted; ``Unbuilt`` naming a stock module that is not packed."""
    base = Path(home) if home else globals()["home"]()[0]
    found = [p for s in _STOCK for p in sorted((base / "modules").glob(f"{s}-*.dmod"))]
    missing = [s for s in _STOCK if not any(p.name.startswith(s + "-") for p in found)]
    if missing:
        raise Unbuilt.of("the stock modules", f"{', '.join(missing)} are not packed in {base / 'modules'}", "the framework install's packaging step")
    return found


def data_dir() -> Path:
    """The data folder: ``--data-dir`` (``use_data_dir``), else the settings files' ``drishti.data.dir``, else ``DRISHTI_DATA_DIR``, else
    ``<home>/data``. Under the production profile the last is refused: nothing writes into a release."""
    from drishti_sdk import settings
    keys: dict[str, str] = {}
    try:
        keys = settings.read_all(settings.named(None))
    except settings.SettingsError:
        pass                                                    # no settings named: environment and default apply
    roots = launch_roots(data_dir=Path(_override) if _override else None, keys=keys)
    if roots["data"][1].startswith("<home>") and settings.profile_of(keys) == "production":
        raise SdkError.of("the data folder", "none is named under the production profile: the tools would write into the release's data/",
                          "name it with --data-dir, drishti.data.dir in the settings file, or DRISHTI_DATA_DIR")
    return roots["data"][0]


def use_data_dir(path: str | os.PathLike[str] | None) -> Path | None:
    """A command's ``--data-dir``, for this process and what it starts (``DRISHTI_DATA_DIR``). Without one nothing changes."""
    global _override
    if not path:
        return None
    p = Path(path).expanduser().resolve()
    _override = str(p)
    os.environ["DRISHTI_DATA_DIR"] = str(p)
    return p


def maven_args(local_repo: str | os.PathLike[str], revision: str, home: Path | None = None, tail: str | None = None, offline: bool = False) -> list[str]:
    """The Maven arguments an application build needs; the local repository is named, never ``~/.m2``."""
    if not str(local_repo or "").strip():
        raise SdkError.of("the Maven local repository", "none is named", "give --maven-repo or DRISHTI_LOCAL_MAVEN_REPO (never ~/.m2)")
    base = Path(home) if home else globals()["home"]()[0]
    args = ["-B", f"-Drevision={revision}", "-s", str(base / "sdk" / "settings.xml"), f"-Dmaven.repo.local={local_repo}",
            f"-Ddrishti.framework={base}"]
    if tail:
        args.append(f"-Dmaven.repo.local.tail={tail}")
    if offline:
        args.append("-o")
    return args
