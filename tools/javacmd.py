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

"""The one way Drishti's tools and tests start a JVM: ``java_cmd(java, [args...])`` puts ``-Djava.io.tmpdir=<a Drishti folder>`` first.

Since JDK 17 ``Files.createTempFile`` reads ``java.io.tmpdir`` once, at JVM start, so only the command line moves it. DuckDB (60 MB),
RocksDB and CatBoost unpack their native code that way; without the flag every JVM killed without a clean exit leaves its copy in the
system /tmp, which has a per-user quota (a full one crashes Chromium and the browser tests).

The folder: ``tmp`` when given (a test stack passes a folder under its own tmp_path), else the server's own temp base, as
``TempFiles.configuredBase`` computes it: ``DRISHTI_TMP_DIR``, else ``<DRISHTI_DATA_DIR or <Drishti folder>/data>/tmp/server``. The server removes
stale native copies from that base at start. The folder is made if absent (Java warns and the libraries fail on a missing one).
A ``-Djava.io.tmpdir=`` already in the arguments wins. Standard library only: the console tests load it through ``java_launch.py``.

The command lines (``cli_tmp``) get ``DRISHTI_TMP_DIR`` when set, else a fresh folder under ``<data dir>/tmp/cli``, removed when the command
ends; the Python side of ``drishti.py`` points ``tempfile`` at the same base. Never the system /tmp.

tests/test_java_launch_guard.py (drishti-console) fails when a file under drishti-console/tests or tools starts java without it."""
from __future__ import annotations

import contextlib
import os
import re
import shutil
import sys
import tempfile
from pathlib import Path

FLAG = "-Djava.io.tmpdir="

# The optional settings file (tools/settingsfile.py, --settings): when a tool was given one, every JVM it starts gets
# -Ddrishti.settings.file=<the same absolute path>, unless the arguments already carry one.
SETTINGS_FLAG = "-Ddrishti.settings.file="
_SETTINGS: list = []
#: the keys the settings files set (tools/settingsfile.py ``read_all``): a launch root they name is not added as a -D, which would beat them
_SETTINGS_KEYS: dict = {}


def set_settings(path, keys=None) -> None:
    """Remembers the settings files (``path``: one absolute path or several joined by commas, already checked) and the keys they set, for
    every ``java_cmd`` of this process; None clears them."""
    _SETTINGS[:] = [str(path)] if path else []
    _SETTINGS_KEYS.clear()
    if path and keys:
        _SETTINGS_KEYS.update(keys)


def settings() -> tuple:
    """(the settings files given to this process, as one comma-joined string or "", the keys they set): what ``drishti.py --settings``
    named, for a launcher that passes them on (``drishti.py start``)."""
    return (_SETTINGS[0] if _SETTINGS else ""), dict(_SETTINGS_KEYS)


def server_tmp(cwd=None, env=None) -> Path:
    """The server's temp base for a server started in ``cwd`` with ``env``: DRISHTI_TMP_DIR, else <data dir>/tmp/server."""
    env = os.environ if env is None else env
    base = Path(cwd) if cwd else REPO
    given = (env.get("DRISHTI_TMP_DIR") or "").strip()
    if given:
        p = Path(given)
    else:
        p = Path((env.get("DRISHTI_DATA_DIR") or "").strip() or _SETTINGS_KEYS.get("drishti.data.dir", "").strip() or "data") / "tmp" / "server"   # environment, then the settings file
    return (p if p.is_absolute() else base / p).resolve()


def drishti_tmp(cwd=None, env=None) -> Path:
    """The one temp folder of everything Drishti runs from Python: ``DRISHTI_TMP_DIR`` when set, else ``<data dir>/tmp`` (``DRISHTI_DATA_DIR`` or
    ``data``; the server's own part of it is ``tmp/server``). Created. Never the machine's /tmp."""
    env = os.environ if env is None else env
    p = server_tmp(cwd, env)
    if not (env.get("DRISHTI_TMP_DIR") or "").strip():
        p = p.parent
    p.mkdir(parents=True, exist_ok=True)
    return p


def use_drishti_tmp(cwd=None, env=None) -> Path:
    """The entry hook of a tool's own command line (``if __name__ == "__main__"``): ``tempfile`` and ``TMPDIR`` point at :func:`drishti_tmp`, so every
    ``mkdtemp`` / ``TemporaryDirectory`` of the process and its children lands there. A temp folder already chosen (a test session's, ``drishti.py``'s)
    stays."""
    if tempfile.tempdir:
        return Path(tempfile.tempdir)
    folder = drishti_tmp(cwd, env)
    tempfile.tempdir = str(folder)
    os.environ["TMPDIR"] = str(folder)
    return folder


def tmp_flag(tmp=None, cwd=None, env=None) -> str:
    """``-Djava.io.tmpdir=<folder>``, the folder made."""
    folder = Path(tmp) if tmp else server_tmp(cwd, env)
    folder.mkdir(parents=True, exist_ok=True)
    return FLAG + str(folder)


# The JDK caches a temporary direct buffer per thread for every channel read into a heap buffer, as large as the read, unless capped:
# a server or loader with many threads then exhausts -XX:MaxDirectMemorySize (OPERATIONS_GUIDE.md, Direct memory). 256 KB.
CACHE_FLAG = "-Djdk.nio.maxCachedBufferSize="
CACHE_LIMIT = CACHE_FLAG + "262144"


# The heap of a JVM whose arguments name none (owner 2026-12-01: "heap should never go to 18 GB"): never the JVM's own default of a
# quarter of the machine. A command (sutra, module, tables, resolve, lakes) needs far less; a server or loader names its own (-Xmx from
# drishti.launch.heap, DRISHTI_LAKE_LOADER_HEAP). DRISHTI_JVM_DEFAULT_HEAP moves it.
HEAP_FLAGS = ("-Xmx", "-XX:MaxRAMPercentage=", "-XX:MaxRAM=")
DEFAULT_HEAP = "1536m"


def heap_flag(args, env=None) -> list:
    """``[-Xmx<default>]`` unless the arguments name a heap: every JVM a tool or a test starts has an explicit, modest one."""
    if any(str(a).startswith(HEAP_FLAGS) for a in args):
        return []
    env = os.environ if env is None else env
    return ["-Xmx" + ((env.get("DRISHTI_JVM_DEFAULT_HEAP") or "").strip() or DEFAULT_HEAP)]


# 2.9.7 (CLUSTER_GUIDE.md 5.4, D5): compact object headers (about 10% less heap), a product flag on Java 25 (JEP 519): always on.
COMPACT = "-XX:+UseCompactObjectHeaders"
# Java 25 warns (and a later JDK refuses) when a library loads native code (JNI System.load or FFM) without it: DuckDB, SQLite, RocksDB,
# zstd, the bundled OpenBLAS. The exec jar's manifest grants it to -jar starts; this covers every other start (-cp, a test, a tool).
NATIVE_ACCESS = "--enable-native-access=ALL-UNNAMED"
_VERSIONS: dict = {}


def java_version(java) -> int:
    """The feature version of a ``java`` binary (25, ...), asked once per binary; :data:`MIN_JAVA` when it cannot say."""
    key = str(java)
    if key not in _VERSIONS:
        import subprocess
        try:
            out = subprocess.run([key, "-XshowSettings:properties", "-version"], capture_output=True, text=True, timeout=30).stderr
            line = next((x for x in out.splitlines() if "java.specification.version" in x), "")
            _VERSIONS[key] = int(line.split("=")[1].strip().split(".")[0]) if line else MIN_JAVA
        except (OSError, ValueError, IndexError, subprocess.SubprocessError):
            _VERSIONS[key] = MIN_JAVA
    return _VERSIONS[key]


def version_flags(java, args=()) -> list:
    """The Java 25 flags Drishti wants that the arguments do not already decide: compact object headers and native access."""
    args = [str(a) for a in args]
    out = [] if any(a.startswith(("-XX:+UseCompactObjectHeaders", "-XX:-UseCompactObjectHeaders")) for a in args) else [COMPACT]
    return out + ([] if any(a.startswith("--enable-native-access") for a in args) else [NATIVE_ACCESS])


#: the repository this file is in: its modules/ are the modules a server started from here serves
REPO = Path(__file__).resolve().parent.parent


# ---- finding Java: ONE order for every tool (drishti.py start, setup, build, lake demo, lake build, the loaders, sutra, doctor) ----------
#: the Java Drishti runs on (Java 25 only: the bytecode is release 25)
MIN_JAVA = 25
#: the settings-file key naming the JDK the Python tools run Java from (the server in an IDE uses the project's JDK)
JAVA_HOME_KEY = "drishti.java.home"


class ResolveError(RuntimeError):
    """The ONE base of every "cannot find what to run" failure (no Java, a wrong install folder, no server jar): the text is the one shape
    ``<what>: <why>. Fix: <fix>`` (:func:`_failure`), so a caller catches this and prints the message as it is. ``what``, ``why`` and
    ``fix`` are the parts it was built from (a caller that lays them out itself, as ``doctor`` does, uses them and never parses the text)."""

    def __init__(self, text: str, what: str = "", why: str = "", fix: str = ""):
        super().__init__(text)
        self.what, self.why, self.fix = what, why, fix

    @classmethod
    def of(cls, what: str, why: str, fix: str) -> "ResolveError":
        """The error in the one shape, with its three parts."""
        return cls(_failure(what, why, fix), what, why.rstrip("."), fix)


class JavaError(ResolveError):
    """No usable Java: said in words (which place was looked at, what it holds, and what to do)."""


def java_binary(home) -> Path:
    """``<home>/bin/java`` (``java.exe`` on Windows)."""
    return Path(home) / "bin" / ("java.exe" if os.name == "nt" else "java")


def locate_java(explicit=None, java_home=None, env=None) -> tuple:
    """(the java to run, where it came from), in the one order: ``--java FILE`` (a binary; a JDK folder is taken as its home), ``--java-home
    DIR``, ``drishti.java.home`` of the settings file, ``DRISHTI_JAVA_HOME``, ``JAVA_HOME``, then ``java`` on the PATH; (None, why) when there is none. A place that is named but holds
    no java is refused in words (never silently skipped for the next one)."""
    env = os.environ if env is None else env
    if explicit:
        e = Path(str(explicit))
        if e.is_dir():
            return _home_java(e, "--java"), f"--java {explicit}"
        if e.is_file() or shutil.which(str(explicit)):
            return str(explicit) if e.is_file() else shutil.which(str(explicit)), f"--java {explicit}"
        raise JavaError.of("Java", f"--java {explicit} is no such file", f"give the java binary of a JDK {MIN_JAVA} (or --java-home <the JDK folder>)")
    from_file = (_SETTINGS_KEYS.get(JAVA_HOME_KEY) or "").strip()
    for name, home in (("--java-home", java_home), (f"{JAVA_HOME_KEY} (settings file)", from_file), ("DRISHTI_JAVA_HOME", (env.get("DRISHTI_JAVA_HOME") or "").strip()),
                       ("JAVA_HOME", (env.get("JAVA_HOME") or "").strip())):
        if home:
            return _home_java(Path(home), name), (f"{name}: {home}" if name.endswith("(settings file)") else f"{name}={home}")
    found = shutil.which("java", path=env.get("PATH"))
    if found:
        return found, "java on the PATH"
    return None, "none of --java, --java-home, drishti.java.home, DRISHTI_JAVA_HOME, JAVA_HOME names a JDK and no java is on the PATH"


def _failure(what: str, why: str, fix: str) -> str:
    """The text of a first-run failure in the one shape (procs.fail without its ``[FAIL] ``, which the funnel that prints it adds):
    ``<what>: <why>. Fix: <fix>``."""
    _cmd()                                      # puts tools/launch on the path
    import procs
    return procs.fail(what, why, fix)[len("[FAIL] "):]


def _settings_file() -> str:
    """The settings file a Fix names: the one given to this process, else this machine's ~/drishti-envs/dev.ini."""
    return settings()[0] or str(Path.home() / "drishti-envs" / "dev.ini")


def _java_fix() -> str:
    return (f"install Java {MIN_JAVA} (a JDK, e.g. Temurin) and set JAVA_HOME to its folder, or set drishti.java.home in "
            f"{_settings_file()}")


def _home_java(home: Path, name: str) -> str:
    b = java_binary(home)
    if not b.is_file():
        raise JavaError.of("Java", f"{name} is {home}, which has no {b.relative_to(home) if b.is_absolute() else b} (point it at a "
                                 f"JDK {MIN_JAVA} folder, the folder that holds bin{os.sep}java)", _java_fix())
    return str(b)


def find_java(explicit=None, java_home=None, env=None, required: bool = True):
    """The java every Drishti tool runs (:func:`locate_java`'s order), checked to be Java 25; an older one is refused in words.
    None when there is none and ``required`` is false; :class:`JavaError` otherwise."""
    java, why = locate_java(explicit, java_home, env)
    if not java:
        if not required:
            return None
        raise JavaError.of("Java", f"no Java found ({why})", _java_fix() + ", or pass --java-home")
    v = java_version(java)
    if v < MIN_JAVA:
        raise JavaError.of("Java", f"Drishti runs on Java {MIN_JAVA}; the java from {why} ({java}) is Java {v}",
                                 f"install Java {MIN_JAVA} and set drishti.java.home in {_settings_file()} (or DRISHTI_JAVA_HOME) to its "
                                 "folder (they come before JAVA_HOME and the PATH), or pass --java-home")
    return java


def describe_java(explicit=None, java_home=None, env=None) -> dict:
    """What :func:`find_java` would pick, for ``drishti.py setup`` and ``doctor``: {java, why, version, ok, problem}."""
    try:
        java, why = locate_java(explicit, java_home, env)
    except JavaError as e:
        return {"java": None, "why": "", "version": None, "ok": False, "problem": str(e)}
    if not java:
        return {"java": None, "why": why, "version": None, "ok": False, "problem": f"no Java found ({why})"}
    v = java_version(java)
    return {"java": java, "why": why, "version": v, "ok": v >= MIN_JAVA,
            "problem": "" if v >= MIN_JAVA else f"Java {v} is older than {MIN_JAVA}"}


class HomeError(ResolveError):
    """The install folder named is not the one the running tools come from (one release's tools against another's install)."""


def find_home(explicit=None, env=None, keys=None) -> tuple:
    """(the install folder, where it came from), the ONE install root of the Python commands, as the server's ``drishti.home``, in the Java
    order of every launch setting: ``--home``, else ``DRISHTI_HOME``, else ``drishti.home`` in the settings file, else the folder tools/drishti.py
    lives in. The install is read only;
    what Drishti writes goes to the data folder. The install is always the folder these tools come from (one release's tools never drive
    another release's install): an explicit ``--home`` naming another folder is refused in words; a settings file or ``DRISHTI_HOME``
    naming one (an old dev.ini or setx of an earlier copy) is a WARNING (the owner's rule: warn, never refuse) and is not used."""
    env = os.environ if env is None else env
    keys = _SETTINGS_KEYS if keys is None else keys
    for name, value in (("--home", explicit), ("DRISHTI_HOME", (env.get("DRISHTI_HOME") or "").strip()),
                        ("drishti.home in the settings file", (keys.get("drishti.home") or "").strip())):
        if value:
            if not Path(value).expanduser().is_absolute():   # explicit paths: never taken under the working folder
                raise HomeError.of("the install folder", f"{name} is {value}, a relative path",
                                         f"name the install folder as an absolute path (or unset {name.split(' ')[0]}; the default is the "
                                         "folder tools/drishti.py lives in)")
            home = Path(value).expanduser().resolve()
            if home != REPO.resolve():
                if name == "--home":
                    raise HomeError.of("the install folder", f"--home is {home}, but these tools come from {REPO} (one release's tools never "
                                             "drive another release's install)", f"run {home / 'tools' / 'drishti.py'} for that install")
                if name == "DRISHTI_HOME" and str(home) not in _WARNED:   # the settings file's case is said once by drishti.py itself
                    _WARNED.add(str(home))
                    print(f"WARNING: DRISHTI_HOME={home} names another folder than these tools ({REPO}): ignored, the install is {REPO}; "
                          "you may delete the variable (" + _cmd("setup") + " lists every such variable)", file=sys.stderr)
                return REPO.resolve(), f"the folder holding tools/drishti.py ({name} names {home}: ignored)"
            return home, name
    return REPO.resolve(), "the folder holding tools/drishti.py"


#: the foreign homes already warned about in this process (one line each)
_WARNED: set = set()


#: Every jar is under the install: Drishti's OWN jar(s) in <home>/lib (shipped, replaced on an upgrade) and the SITE's jars (JDBC drivers,
#: connector plugins, company libraries) in <home>/lib/ext (drishti.lib.path, DRISHTI_LIB_PATH; kept on an upgrade).
LIB = "lib"
JAR_GLOB = "drishti-server-*-exec.jar"


class JarError(ResolveError):
    """No server jar where the install keeps it: said in words, with the command that makes one."""


def _cmd(*args: str) -> str:
    """A pasteable tools/drishti.py command for this system (tools/launch/procs.py command(): the running interpreter, quoted)."""
    launch = str(Path(__file__).resolve().parent / "launch")
    if launch not in sys.path:
        sys.path.insert(0, launch)
    import procs
    return procs.command(*args)


def lib_dir(home=None) -> Path:
    """<home>/lib: where every tool finds Drishti's own jars (the install root from :func:`find_home`)."""
    return (Path(home) if home else find_home()[0]) / LIB


def server_jar(explicit=None, home=None, required: bool = True):
    """The server's exec jar: ``explicit`` (a ``--jar`` for a one-off run), else the newest ``drishti-server-*-exec.jar`` in <home>/lib, the
    one place (``drishti.py build jar`` puts it there). :class:`JarError` in words when there is none, or more than one (a stale older
    version left by an upgrade: the server never guesses which to run). None instead of the error when ``required`` is false (a tool that
    has a fallback without the jar)."""
    try:
        return _server_jar(explicit, home)
    except JarError:
        if required:
            raise
        return None


def _server_jar(explicit, home) -> Path:
    if explicit:
        p = Path(str(explicit)).expanduser()
        if not p.is_file():
            raise JarError.of("the server jar", f"--jar {explicit} is no such file", f"give the path of a server jar, or leave --jar out ({_cmd('build', 'jar')} builds one)")
        return p.resolve()
    lib = lib_dir(home)
    jars = sorted(lib.glob(JAR_GLOB))
    if not jars:
        raise JarError.of("the server jar", f"no server jar in {lib} (build jar builds it and copies it there)", _cmd("build", "jar"))
    if len(jars) > 1:
        raise JarError.of("the server jar", f"{lib} holds {len(jars)} server jars ({', '.join(j.name for j in jars)}): an upgrade replaces "
                                "the old one", "remove all but the version to run (your own jars belong in lib/ext and are never touched)")
    version = _version_of(home)
    if version and jars[0].name != f"drishti-server-{version}-exec.jar":
        raise JarError.of("the server jar", f"lib/ holds {jars[0].name} but this checkout is {version} (build jar replaces the old "
                                "jar; your own jars in lib/ext are never touched)", _cmd("build", "jar"))
    return jars[0]


def _version_of(home=None) -> str:
    """The version in the one version file (.mvn/maven.config) of the install, or "" when it carries none (a bare lib folder)."""
    base = Path(home) if home else find_home()[0]
    try:
        found = re.search(r"-Drevision=(\S+)", (base / ".mvn" / "maven.config").read_text(encoding="utf-8"))
    except OSError:
        return ""
    return found.group(1) if found else ""


def _home_value(value: str, home) -> str:
    """``${drishti.home}`` in a root's value (a profile's drishti.data.dir=${drishti.home}/data/qa/data) is the install folder."""
    return str(value).replace("${drishti.home}", Path(home).as_posix())


def launch_roots(home=None, data_dir=None, env=None, keys=None) -> dict:
    """Every root a launcher uses, each {name: (path, where it came from)}, the ONE resolver of the Python side, in the Java order for every
    root (command line > environment > settings file > this checkout): ``home`` (:func:`find_home`), ``data`` (``--data-dir``, else
    ``DRISHTI_DATA_DIR``, else ``drishti.data.dir`` in the settings file, else <home>/data), ``modules`` (``DRISHTI_MODULES_HOME``, else
    ``drishti.modules.home`` in the settings file, else <home>/modules), ``config`` (<home>/config) and ``jar`` (the newest built server jar
    under <home>, or None). Nothing is made."""
    env = os.environ if env is None else env
    keys = _SETTINGS_KEYS if keys is None else keys
    h, why = find_home(home, env, keys)
    out = {"home": (h, why)}
    for name, given, key, var, default in (("data", data_dir, "drishti.data.dir", "DRISHTI_DATA_DIR", "data"),
                                           ("modules", None, "drishti.modules.home", "DRISHTI_MODULES_HOME", "modules")):
        if given:
            out[name] = (Path(given).expanduser().resolve(), f"--{name}-dir" if name == "data" else f"--{name}")
        elif (env.get(var) or "").strip():
            out[name] = _first_folder(name, _home_value(env[var].strip(), h), key, var, out)
        elif (keys.get(key) or "").strip():
            out[name] = _first_folder(name, _home_value(keys[key].strip(), h), key, f"{key} in the settings file", out)
        else:
            out[name] = (h / default, f"<home>/{default}")
    out["config"] = (h / "config", "<home>/config")
    jars = sorted((h / LIB).glob(JAR_GLOB))
    out["jar"] = (jars[0] if len(jars) == 1 else None, "<home>/lib/" + JAR_GLOB if len(jars) == 1 else
                  "none in <home>/lib yet: " + _cmd("build", "jar") if not jars else f"{len(jars)} server jars in <home>/lib: keep one")
    out["ext"] = (h / LIB / "ext", "<home>/lib/ext: your jars (drishti.lib.path)")
    return out


def _first_folder(name: str, value: str, key: str, why: str, out: dict) -> tuple:
    """The root a value names: its folder resolved; for the modules root a list of folders ``a,b`` gives the first as the root (where a tool
    builds into) and the whole list, as written, under ``modules_list`` (what the server is given): nothing joins or anchors the list as one path."""
    import settingsfile
    parts = settingsfile.folder_list(value, key) if name == "modules" else [value]
    if name == "modules":
        out["modules_list"] = (",".join(parts), why)
    return (Path(parts[0]).expanduser().resolve(), why)


def modules_value(roots: dict) -> str:
    """The modules folders as the server's setting holds them: the list as written (``a,b``), or the one folder."""
    return roots["modules_list"][0] if "modules_list" in roots else str(roots["modules"][0])


def modules_folders(roots: dict) -> list:
    """The modules folders of the roots, in order, as paths."""
    return [Path(x).expanduser().resolve() for x in modules_value(roots).split(",") if x.strip()]


def java_home_of(java) -> str:
    """The JDK folder of a java binary (``<home>/bin/java``): what JAVA_HOME is set to for Maven."""
    return str(Path(java).resolve().parent.parent)


def _named(key: str, envs: tuple, args: list, env) -> bool:
    """Whether a setting is given: as a -D or --flag in the arguments, or as one of its environment variables."""
    env = os.environ if env is None else env
    return any(a.startswith(f"-D{key}=") or a.startswith(f"--{key}=") for a in args) or any((env.get(e) or "").strip() for e in envs) \
        or (key in _SETTINGS_KEYS and not any(a.startswith(SETTINGS_FLAG) for a in args))


def _env_over_file(key: str, var: str, args: list, env) -> list:
    """``[-D<key>=<the variable's value>]`` when the environment variable names a root the settings file names differently and no -D gives it:
    the JVM reads the settings file as system properties (above its environment), the launch order is command line > environment > file, so
    the environment's value goes as the explicit -D (which beats every file). Else []."""
    env = os.environ if env is None else env
    value, filed = (env.get(var) or "").strip(), (_SETTINGS_KEYS.get(key) or "").strip()
    if value and filed and value != filed and not any(a.startswith(f"-D{key}=") for a in args):
        return [f"-D{key}={_home_value(value, (env.get('DRISHTI_HOME') or '').strip() or REPO)}"]
    return []


def root_flags(args: list, cwd=None, env=None) -> list:
    """The launch roots of a Drishti JVM (a server or the command line, ``-jar`` a Drishti jar or a Drishti main class), as absolute paths, each only when not
    already given (docs/admin/CONFIGURATION.md, "Launch roots"): ``drishti.home``, the folder it runs in (``cwd``; this repository when
    none); ``drishti.data.dir``, ``<home>/data``; ``drishti.modules.home``, this repository's ``modules/``. The server never takes a root
    from its process's folder, so a launcher names them."""
    jar = "-jar" in args and any(Path(a).name.startswith("drishti") and a.endswith(".jar") for a in args)
    main = any(a.startswith("com.ash.drishtiplatform.framework.") for a in args)        # a Drishti main class on a class path (LAKE_CLASSPATH)
    if not jar and not main:
        return []
    home = (Path(cwd) if cwd else REPO).resolve()
    out = []
    for key, var in (("drishti.data.dir", "DRISHTI_DATA_DIR"), ("drishti.modules.home", "DRISHTI_MODULES_HOME")):
        out += _env_over_file(key, var, args, env)       # the environment beats the settings file (the file's value is a system property in the JVM)
    if not _named("drishti.home", ("DRISHTI_HOME",), args, env):
        out.append(f"-Ddrishti.home={home}")
    if not _named("drishti.data.dir", ("DRISHTI_DATA_DIR",), args, env):
        out.append(f"-Ddrishti.data.dir={home / 'data'}")
    if not _named("lake.data.dir", ("LAKE_DATA_DIR",), args, env):       # Drishti Lake's name of the same folder (lake files: ${lake.data.dir})
        given = next((a.split("=", 1)[1] for a in args if a.startswith("-Ddrishti.data.dir=")), "")   # the data folder named in the arguments, the settings file, the environment
        out.append(f"-Dlake.data.dir={given or ((os.environ if env is None else env).get('DRISHTI_DATA_DIR') or '').strip() or (_SETTINGS_KEYS.get('drishti.data.dir') or '').strip() or home / 'data'}")
    if not _named("drishti.modules.home", ("DRISHTI_MODULES_HOME",), args, env):
        out.append(f"-Ddrishti.modules.home={REPO / 'modules'}")
    # the platform UI kit (fragments such as series-line@1): a server whose working folder is not this repository has no <home>/config/ui-kit,
    # and UiKitDir finds the kit only there or beside drishti.packs.dir; this repository's kit is the default then (a site's own kit wins)
    if not _named("drishti.ui-kit.dir", ("DRISHTI_UI_KIT_DIR",), args, env) and not (home / "config" / "ui-kit" / "fragments").is_dir() \
            and (REPO / "config" / "ui-kit" / "fragments").is_dir():
        out.append(f"-Ddrishti.ui-kit.dir={REPO / 'config' / 'ui-kit'}")
    return out


def java_cmd(java, args, tmp=None, cwd=None, env=None) -> list:
    """``[java, -Djava.io.tmpdir=<folder>, -Xmx<default unless named>, -Djdk.nio.maxCachedBufferSize=262144, <launch roots>, *args]``; ``cwd`` and ``env`` are the
    ones the JVM will run with (they decide the default folder and the launch roots: :func:`root_flags`). A flag already in the
    arguments wins. ``-XX:+UseCompactObjectHeaders`` (2.9.7) and ``--enable-native-access=ALL-UNNAMED`` too."""
    args = [str(a) for a in args]
    cache = [] if any(a.startswith(CACHE_FLAG) for a in args) else [CACHE_LIMIT]
    compact = version_flags(java, args)
    roots = root_flags(args, cwd, env)
    settings = [SETTINGS_FLAG + _SETTINGS[0]] if _SETTINGS and not any(a.startswith(SETTINGS_FLAG) for a in args) else []
    heap = [] if any(a in ("-version", "--version") or a.startswith("-XshowSettings") for a in args) else heap_flag(args, env)
    if any(a.startswith(FLAG) for a in args):
        return [str(java), *settings, *compact, *heap, *cache, *roots, *args]
    return [str(java), tmp_flag(tmp, cwd, env), *settings, *compact, *heap, *cache, *roots, *args]


def cli_base(cwd=None, env=None) -> Path:
    """The folder one command line's scratch lives in: ``DRISHTI_TMP_DIR`` when set, else ``<data dir>/tmp/cli`` (a sibling of the server's
    ``tmp/server``, which the server cleans at start). Same resolution order as :func:`server_tmp`; never the system /tmp."""
    env = os.environ if env is None else env
    if (env.get("DRISHTI_TMP_DIR") or "").strip():
        return server_tmp(cwd, env)
    return server_tmp(cwd, env).parent / "cli"


@contextlib.contextmanager
def cli_tmp(env=None):
    """The JVM temp folder of one command line (``sutra``, ``module``, ``tables``...): ``DRISHTI_TMP_DIR`` when set, else a fresh folder
    under :func:`cli_base`, removed afterwards."""
    env = os.environ if env is None else env
    base = cli_base(env=env)
    base.mkdir(parents=True, exist_ok=True)
    if (env.get("DRISHTI_TMP_DIR") or "").strip():
        yield base
        return
    folder = Path(tempfile.mkdtemp(prefix="drishti-cli-", dir=base))
    try:
        yield folder
    finally:
        shutil.rmtree(folder, ignore_errors=True)
