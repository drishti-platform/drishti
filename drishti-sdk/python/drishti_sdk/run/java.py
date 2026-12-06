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

"""The one way a JVM is found and started: ``command(java, [args...])`` puts ``-Djava.io.tmpdir=<a Drishti folder>`` first. Standard
library only.

Since JDK 17 ``Files.createTempFile`` reads ``java.io.tmpdir`` once, at JVM start, so only the command line moves it; without the flag every
JVM killed without a clean exit leaves its native code in the system temp folder. The folder is ``tmp`` when given, else ``DRISHTI_TMP_DIR``,
else ``<data folder>/tmp``. A ``-Djava.io.tmpdir=`` already in the arguments wins. Java is found in one order (``locate``) and must be
21 or newer (``find``). Settings come from the layered folder of ``DRISHTI_ENVS`` when it is set: ``-Ddrishti.settings.file=`` is passed on."""
from __future__ import annotations

import os
import shutil
import subprocess
import tempfile
from collections.abc import Mapping, Sequence
from pathlib import Path

from drishti_sdk import SdkError, _where

__all__ = ["DEFAULT_HEAP", "JavaError", "MIN_JAVA", "binary", "command", "describe", "find", "home_of", "locate", "tmp", "use_tmp", "version"]

MIN_JAVA: int = 21
#: the heap of a JVM whose arguments name none (never the JVM's own default of a quarter of the machine); DRISHTI_JVM_DEFAULT_HEAP moves it
DEFAULT_HEAP: str = "1536m"
JAVA_HOME_KEY = "drishti.java.home"
_TMP_FLAG = "-Djava.io.tmpdir="
_SETTINGS_FLAG = "-Ddrishti.settings.file="
_CACHE_FLAG = "-Djdk.nio.maxCachedBufferSize="
_CACHE_LIMIT = _CACHE_FLAG + "262144"
_HEAP_FLAGS = ("-Xmx", "-XX:MaxRAMPercentage=", "-XX:MaxRAM=")
_COMPACT = "-XX:+UseCompactObjectHeaders"
_VERSIONS: dict[str, int] = {}


class JavaError(SdkError):
    """No usable Java, said in words: which place was looked at, what it holds, and what to do."""


def _settings() -> tuple[str, dict[str, str]]:
    """(the settings files of this process comma-joined or "", the keys they set); none when no settings folder is named."""
    from drishti_sdk import settings
    try:
        named = settings.named(None)
        return named, settings.read_all(named)
    except settings.SettingsError:
        return "", {}


def _base(cwd: str | os.PathLike[str] | None) -> Path:
    if cwd:
        return Path(cwd).resolve()
    fw = _where.framework()
    if fw is None:
        raise SdkError.of("the install folder", "no working folder was given and no bootstrap has run",
                          "pass cwd, or start with drishti_sdk_path.use()")
    return fw


def binary(home: str | os.PathLike[str]) -> Path:
    """``<home>/bin/java`` (``java.exe`` on Windows)."""
    return Path(home) / "bin" / ("java.exe" if os.name == "nt" else "java")


def _fix() -> str:
    where = _settings()[0] or "your settings file"
    return f"install Java {MIN_JAVA} (a JDK, e.g. Temurin) and set JAVA_HOME to its folder, or set {JAVA_HOME_KEY} in {where}"


def _home_java(home: Path, name: str) -> str:
    b = binary(home)
    if not b.is_file():
        raise JavaError.of("Java", f"{name} is {home}, which has no {b.relative_to(home) if b.is_absolute() else b} (point it at a "
                                   f"JDK {MIN_JAVA} folder, the folder that holds bin{os.sep}java)", _fix())
    return str(b)


def locate(explicit: str | None = None, java_home: str | None = None, env: Mapping[str, str] | None = None) -> tuple[str | None, str]:
    """The java to run and where it came from, in the one order: ``--java FILE`` (a JDK folder is taken as its home), ``--java-home DIR``,
    ``drishti.java.home`` of the settings, ``DRISHTI_JAVA_HOME``, ``JAVA_HOME``, then ``java`` on the PATH; (None, why) when there is
    none. A place that is named but holds no java is refused in words, never skipped for the next one."""
    env = os.environ if env is None else env
    if explicit:
        e = Path(str(explicit))
        if e.is_dir():
            return _home_java(e, "--java"), f"--java {explicit}"
        if e.is_file() or shutil.which(str(explicit)):
            return (str(explicit) if e.is_file() else shutil.which(str(explicit))), f"--java {explicit}"
        raise JavaError.of("Java", f"--java {explicit} is no such file", f"give the java binary of a JDK {MIN_JAVA} (or --java-home <the JDK folder>)")
    from_file = (_settings()[1].get(JAVA_HOME_KEY) or "").strip()
    for name, home in (("--java-home", java_home), (f"{JAVA_HOME_KEY} (settings file)", from_file),
                       ("DRISHTI_JAVA_HOME", (env.get("DRISHTI_JAVA_HOME") or "").strip()), ("JAVA_HOME", (env.get("JAVA_HOME") or "").strip())):
        if home:
            return _home_java(Path(home), name), (f"{name}: {home}" if name.endswith("(settings file)") else f"{name}={home}")
    found = shutil.which("java", path=env.get("PATH"))
    if found:
        return found, "java on the PATH"
    return None, "none of --java, --java-home, drishti.java.home, DRISHTI_JAVA_HOME, JAVA_HOME names a JDK and no java is on the PATH"


def version(java: str | os.PathLike[str]) -> int:
    """The feature version of a java binary (21, 25, ...), asked once per binary; 21 when it cannot say."""
    key = str(java)
    if key not in _VERSIONS:
        try:
            out = subprocess.run([key, "-XshowSettings:properties", "-version"], capture_output=True, text=True, timeout=30).stderr
            line = next((x for x in out.splitlines() if "java.specification.version" in x), "")
            _VERSIONS[key] = int(line.split("=")[1].strip().split(".")[0]) if line else 21
        except (OSError, ValueError, IndexError, subprocess.SubprocessError):
            _VERSIONS[key] = 21
    return _VERSIONS[key]


def find(explicit: str | None = None, java_home: str | None = None, env: Mapping[str, str] | None = None, required: bool = True) -> str | None:
    """The java every tool runs, checked to be 21 or newer; an older one is refused in words. None when there is none and ``required`` is
    false."""
    java, why = locate(explicit, java_home, env)
    if not java:
        if not required:
            return None
        raise JavaError.of("Java", f"no Java found ({why})", _fix() + ", or pass --java-home")
    v = version(java)
    if v < MIN_JAVA:
        raise JavaError.of("Java", f"Drishti runs on Java {MIN_JAVA} or newer; the java from {why} ({java}) is Java {v}",
                           f"install Java {MIN_JAVA} and set {JAVA_HOME_KEY} (or DRISHTI_JAVA_HOME) to its folder (they come before JAVA_HOME "
                           "and the PATH), or pass --java-home")
    return java


def describe(explicit: str | None = None, java_home: str | None = None, env: Mapping[str, str] | None = None) -> dict:
    """What ``find`` would pick: ``{java, why, version, ok, problem}``."""
    try:
        java, why = locate(explicit, java_home, env)
    except JavaError as e:
        return {"java": None, "why": "", "version": None, "ok": False, "problem": str(e)}
    if not java:
        return {"java": None, "why": why, "version": None, "ok": False, "problem": f"no Java found ({why})"}
    v = version(java)
    return {"java": java, "why": why, "version": v, "ok": v >= MIN_JAVA, "problem": "" if v >= MIN_JAVA else f"Java {v} is older than {MIN_JAVA}"}


def home_of(java: str | os.PathLike[str]) -> str:
    """The JDK folder of a java binary (``<home>/bin/java``): what JAVA_HOME is set to for Maven."""
    return str(Path(java).resolve().parent.parent)


def _server_tmp(cwd: str | os.PathLike[str] | None, env: Mapping[str, str]) -> Path:
    given = (env.get("DRISHTI_TMP_DIR") or "").strip()
    if given:
        p = Path(given)
    else:
        data = (env.get("DRISHTI_DATA_DIR") or "").strip() or _settings()[1].get("drishti.data.dir", "").strip() or "data"
        p = Path(data) / "tmp" / "server"
    return (p if p.is_absolute() else _base(cwd) / p).resolve()


def tmp(cwd: str | os.PathLike[str] | None = None, env: Mapping[str, str] | None = None) -> Path:
    """The one temp folder of everything started from Python: ``DRISHTI_TMP_DIR`` when set, else ``<data folder>/tmp``. Created. Never the
    machine's /tmp."""
    env = os.environ if env is None else env
    p = _server_tmp(cwd, env)
    if not (env.get("DRISHTI_TMP_DIR") or "").strip():
        p = p.parent
    p.mkdir(parents=True, exist_ok=True)
    return p


def use_tmp(cwd: str | os.PathLike[str] | None = None, env: Mapping[str, str] | None = None) -> Path:
    """The entry hook of a tool's own command line: ``tempfile`` and ``TMPDIR`` point at ``tmp()``, so every temp folder of the process and
    its children lands there. A temp folder already chosen stays."""
    if tempfile.tempdir:
        return Path(tempfile.tempdir)
    folder = tmp(cwd, env)
    tempfile.tempdir = str(folder)
    os.environ["TMPDIR"] = str(folder)
    return folder


def _named(key: str, envs: tuple[str, ...], args: list[str], env: Mapping[str, str], keys: Mapping[str, str]) -> bool:
    """Whether a setting is given: as a -D or --flag in the arguments, or as one of its environment variables, or by the settings files."""
    return any(a.startswith(f"-D{key}=") or a.startswith(f"--{key}=") for a in args) or any((env.get(e) or "").strip() for e in envs) \
        or (key in keys and not any(a.startswith(_SETTINGS_FLAG) for a in args))


def _root_flags(args: list[str], cwd: str | os.PathLike[str] | None, env: Mapping[str, str], keys: Mapping[str, str]) -> list[str]:
    """The launch roots of a Drishti JVM (``-jar`` a Drishti jar, or a Drishti main class), each only when not already given."""
    jar = "-jar" in args and any(Path(a).name.startswith("drishti") and a.endswith(".jar") for a in args)
    if not jar and not any(a.startswith("com.ash.drishti.") for a in args):
        return []
    home = _base(cwd)
    out = []
    if not _named("drishti.home", ("DRISHTI_HOME",), args, env, keys):
        out.append(f"-Ddrishti.home={home}")
    if not _named("drishti.data.dir", ("DRISHTI_DATA_DIR",), args, env, keys):
        out.append(f"-Ddrishti.data.dir={home / 'data'}")
    if not _named("lake.data.dir", ("LAKE_DATA_DIR",), args, env, keys):
        given = next((a.split("=", 1)[1] for a in args if a.startswith("-Ddrishti.data.dir=")), "")
        out.append(f"-Dlake.data.dir={given or (keys.get('drishti.data.dir') or '').strip() or (env.get('DRISHTI_DATA_DIR') or '').strip() or home / 'data'}")
    if not _named("drishti.modules.home", ("DRISHTI_MODULES_HOME",), args, env, keys):
        out.append(f"-Ddrishti.modules.home={home / 'modules'}")
    kit = home / "config" / "ui-kit"
    if not _named("drishti.ui-kit.dir", ("DRISHTI_UI_KIT_DIR",), args, env, keys) and (kit / "fragments").is_dir():
        out.append(f"-Ddrishti.ui-kit.dir={kit}")
    return out


def command(java: str | os.PathLike[str], args: Sequence[str], tmp: Path | None = None, cwd: str | os.PathLike[str] | None = None,
            env: Mapping[str, str] | None = None) -> list[str]:
    """``[java, -Djava.io.tmpdir=<folder>, settings, -Xmx<default unless named>, -Djdk.nio.maxCachedBufferSize, <launch roots>, *args]``.
    ``cwd`` and ``env`` are the ones the JVM will run with. A flag already in the arguments wins; Java 25 and later adds compact object
    headers."""
    env = os.environ if env is None else env
    argv = [str(a) for a in args]
    named, keys = _settings()
    cache = [] if any(a.startswith(_CACHE_FLAG) for a in argv) else [_CACHE_LIMIT]
    compact = [_COMPACT] if version(java) >= 25 and not any(a.startswith(("-XX:+UseCompactObjectHeaders", "-XX:-UseCompactObjectHeaders")) for a in argv) else []
    roots = _root_flags(argv, cwd, env, keys)
    flag = [_SETTINGS_FLAG + named] if named and not any(a.startswith(_SETTINGS_FLAG) for a in argv) else []
    if any(a in ("-version", "--version") or a.startswith("-XshowSettings") for a in argv) or any(a.startswith(_HEAP_FLAGS) for a in argv):
        heap: list[str] = []
    else:
        heap = ["-Xmx" + ((env.get("DRISHTI_JVM_DEFAULT_HEAP") or "").strip() or DEFAULT_HEAP)]
    if any(a.startswith(_TMP_FLAG) for a in argv):
        return [str(java), *flag, *compact, *heap, *cache, *roots, *argv]
    folder = Path(tmp) if tmp else _server_tmp(cwd, env)
    folder.mkdir(parents=True, exist_ok=True)
    return [str(java), _TMP_FLAG + str(folder), *flag, *compact, *heap, *cache, *roots, *argv]
