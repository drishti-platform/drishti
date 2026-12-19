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

"""``lake build --engine java``: the whole build done by the parallel lake loader (Drishti Lake's ``LakeLoad``, started as ``com.ash.drishtiplatform.framework.lakehost.DrishtiLakeCli load``
in the server's exec jar) instead of Python staging plus a Java writer: JSON Lines read, parsed, sorted and written as Parquet by many
threads, one commit per business date, Delta or Iceberg, memory bounded by ``memory.budget-mb`` (docs/architecture/DATA_ARCHITECTURE.md).

The run's options become the loader's configuration (a JSON file in the run's staging folder; docs/guides/CLI_REFERENCE.md section 4.13 lists
its keys); ``--loader-set KEY=VALUE`` adds any key (``memory.budget-mb=4096``, ``memory.spill-dir=/mnt/ebs/spill``,
``parallel.writers=16``, ``target.layout.sort-by=[LEGAL_ENTITY,DESK,id]``). This build holds the lake's lock and writes the run log and
summary as usual; the loader's summary (the same keys, plus throughput and memory) is merged into it.

The loader is the default: ``--engine auto`` tries it first (inputs JSON Lines, mode overwrite-dates, overwrite-partitions or append, and an exec jar or
LAKE_CLASSPATH that has it), then deltalake; the message says which jar was looked for when it falls back. Java is started
only through ``tools/javacmd.py``'s ``java_cmd``."""
from __future__ import annotations

import atexit
import contextlib
import gzip
import json
import os
import pathlib
import shutil
import subprocess
import sys
import zipfile

LOADER_MAIN = "com.ash.drishtiplatform.framework.lakehost.DrishtiLakeCli"     # Drishti Lake's loader with Drishti's catalog: `DrishtiLakeCli load ...`
LOADER_CLASS = "com/ash/drishtiplatform/framework/lakehost/DrishtiLakeCli.class"
SECRET_KEYS = {"access-key", "secret-key", "s3.access-key", "s3.secret-key", "session-token", "s3.session-token", "credential", "token"}
ROOT = pathlib.Path(__file__).resolve().parents[2]
if str(ROOT / "tools") not in sys.path:
    sys.path.append(str(ROOT / "tools"))
import javacmd  # noqa: E402
from javacmd import java_cmd  # noqa: E402


class LoaderError(RuntimeError):
    pass


def jar_has_loader(jar: str) -> bool:
    try:
        with zipfile.ZipFile(jar) as z:
            names = set(z.namelist())
            if LOADER_CLASS in names:
                return True
            return any(n.startswith("BOOT-INF/lib/drishti-lake-host-") and n.endswith(".jar") for n in names)
    except (OSError, zipfile.BadZipFile):
        return False


def command(jar: str | None, java: str | None) -> tuple[str, list[str]] | None:
    """(java, arguments before the loader's own): LAKE_CLASSPATH (development: ``-cp CP LakeLoad``), else the server's exec jar
    (``-Dloader.main=... -jar J``). The heap is DRISHTI_LAKE_LOADER_HEAP (default 4g); the loader's budget is half of it unless set."""
    java_bin = javacmd.find_java(java, required=False)
    if not java_bin:
        return None
    heap = "-Xmx" + os.environ.get("DRISHTI_LAKE_LOADER_HEAP", "4g")
    cp = os.environ.get("LAKE_CLASSPATH")
    if cp and not jar:
        return java_bin, [heap, "-cp", cp, LOADER_MAIN, "load"]
    j = javacmd.server_jar(jar, required=False)
    if j and jar_has_loader(str(j)):
        return java_bin, [heap, f"-Dloader.main={LOADER_MAIN}", "-jar", str(j), "load"]
    return None


class Worker:
    """One loader JVM (``DrishtiLakeCli serve``) that runs many loads, one after the other: a job is a line of JSON (the ``load`` arguments), its
    answer a line of JSON (``exit`` and what the load printed). A lake build of hundreds of tables starts a few of these, not a JVM a table (the
    start-up and the warm-up of the JVM were most of a small table's time). One worker serves one process; a worker whose JVM died is
    replaced at the next job."""

    def __init__(self, cmd: list[str], env: dict, tmp: pathlib.Path):
        self.tmp = tmp
        # the JVM's own stderr (logging, warnings) is this process's: a lake build's log has it
        self.proc = subprocess.Popen(cmd, stdin=subprocess.PIPE, stdout=subprocess.PIPE, text=True, encoding="utf-8", env=env)

    def alive(self) -> bool:
        """The JVM runs and its temp folder still exists: a JVM whose folder was removed under it (a test's data folder, a cleaned temp base)
        cannot unpack a native library it loads later (zstd-jni: 'Cannot unpack libzstd-jni'), so it is replaced, not reused."""
        return self.proc.poll() is None and self.tmp.is_dir()

    def job(self, args: list[str]) -> tuple[int, str]:
        """(exit code, output) of one load; (-1, why) when the JVM died or answered nothing."""
        try:
            self.proc.stdin.write(json.dumps(args) + "\n")
            self.proc.stdin.flush()
            for line in self.proc.stdout:                           # anything but an answer line is ignored
                if line.startswith('{"exit"'):
                    got = json.loads(line)
                    return int(got["exit"]), got.get("out", "")
        except (OSError, ValueError):
            pass
        self.close()
        return -1, f"the loader JVM ended without an answer (exit {self.proc.returncode})"

    def close(self) -> None:
        for f in (self.proc.stdin, self.proc.stdout):
            with contextlib.suppress(OSError, ValueError):
                f.close()
        try:
            self.proc.wait(timeout=30)
        except subprocess.TimeoutExpired:
            self.proc.kill()
            self.proc.wait()
        shutil.rmtree(self.tmp, ignore_errors=True)


_WORKERS: dict[tuple, Worker] = {}          # (process, JVM command, secrets) -> its worker: a forked child never uses its parent's


def worker(base: tuple[str, list[str]], env: dict) -> Worker:
    """This process's worker for these loader options: started once, then reused by every load."""
    java_bin, args = base
    secrets = tuple(sorted((k, v) for k, v in env.items() if k.startswith("DRISHTI_LOADER_SECRET_")))
    key = (os.getpid(), java_bin, tuple(args), secrets)
    w = _WORKERS.get(key)
    if w is None or not w.alive():
        if w is not None:
            w.close()                                           # a JVM that died or lost its temp folder: ended, then replaced
        if not _WORKERS:
            atexit.register(close_workers)
        tmp = javacmd.cli_base(env=env) / f"loader-{os.getpid()}-{len(_WORKERS)}"     # the JVM's own scratch: stable, ended with the worker
        tmp.mkdir(parents=True, exist_ok=True)
        cmd = java_cmd(java_bin, [*args[:-1], "serve"], tmp=tmp, env=env)       # args end with "load": the worker's command is serve
        w = _WORKERS[key] = Worker(cmd, env, tmp)
    return w


def close_workers() -> None:
    """Ends this process's workers (a forked child's end: the parent's are left to the parent)."""
    for key in [k for k in _WORKERS if k[0] == os.getpid()]:
        _WORKERS.pop(key).close()


def is_jsonl(path: pathlib.Path) -> bool:
    """Whether a file holds JSON Lines (its first character that is not blank is ``{``), read through gzip when it is gzipped. An
    archive's member (``archives.Member``) by its name: ``.jsonl`` and ``.ndjson``, plain or compressed (the loader reads it in place)."""
    if not isinstance(path, (str, os.PathLike)):
        return str(path.name).lower().split(".gz")[0].split(".zst")[0].endswith((".jsonl", ".ndjson"))
    try:
        with open(path, "rb") as raw:
            head = raw.read(2)
            raw.seek(0)
            fh = gzip.open(raw) if head == b"\x1f\x8b" else raw
            text = fh.read(4096).lstrip(b"\xef\xbb\xbf \t\r\n")
            return text[:1] == b"{"
    except OSError:
        return False


def looked_for(jar: str | None) -> str:
    """Exactly which jar the loader was looked for in, and what was wrong with it (named in the fallback message)."""
    if jar:
        return f"the jar given with --jar ({jar})" + (" does not carry the parallel loader" if os.path.isfile(jar) else ": no such file")
    try:
        found = javacmd.server_jar(None)
    except javacmd.JarError as e:                 # none, two, or one of another version: the error says which, and the fix
        return f"{javacmd.lib_dir() / javacmd.JAR_GLOB}: {e}"
    return f"{found} (found, but it does not carry the parallel loader: drishti-lake-host is missing from it)"


def wanted(a, files: list[pathlib.Path], jar: str | None, java: str | None) -> tuple[bool, str]:
    """(use the loader, why) for ``--engine auto``, the default: the parallel loader first; when its exec jar (or Java) is missing the
    message names the jar looked for and the engine used instead."""
    if a.mode not in (None, "overwrite-dates", "overwrite-partitions", "append"):
        return False, f"--mode {a.mode} is the Python path's"
    if not all(is_jsonl(f) for f in files):
        return False, "an input is not JSON Lines"
    if not command(jar, java):
        import writers
        try:
            engine = writers.choose("auto", jar, java)[0]
        except writers.WriteError:
            engine = "none (no other engine is available)"
        return False, (f"the parallel loader was not found: looked for {looked_for(jar)}, or Java 25 (--java, JAVA_HOME): "
                       f"fell back to the {engine} engine")
    return True, "the parallel lake loader (the default engine)"


def config(a, p: dict, as_of, lake: str, non_delta: bool, workdir: pathlib.Path, env: dict) -> dict:
    """The loader's configuration for this build. A secret among --iceberg-set (a REST catalog's token or credential) goes to the
    loader through its environment, never into the file."""
    import writers
    partition = list(p["partition_by"])
    promote = list(p["promote"])
    if non_delta:                                  # a table of any store but Delta keeps partition fields as columns, as loaderows does
        promote = partition + [x for x in promote if x not in partition]
        partition = []
    src = {"files": [str(s) for s in a.src], "recursive": bool(a.recursive), "id": p["key"], "promote": promote,
           "vectors": list(p.get("vectors") or []), "flatten": dict(p.get("flatten") or {}), "partition-by": partition,
           "latest-by": p.get("latest_by") or ""}
    if getattr(a, "pack", None):                   # the pack's layout.<kind>.sort-by too (the options above win over the rest of it)
        src["pack"] = str(pathlib.Path(a.pack).resolve())
        if p.get("connector"):
            src["connector"] = p["connector"]
    marked = {m.get("business-date") for m in (getattr(a, "_markers", None) or {}).values() if m.get("business-date")}
    if not as_of and len(marked) > 1:
        raise LoaderError("the files' .ready markers give different business dates: load them one at a time")
    as_of = as_of or (marked.pop() if marked else None)
    if as_of:
        src["as-of"] = as_of.isoformat()
    if p["date"]:
        src["date"] = p["date"]                         # each row's own date field: only counted when it differs (FileDates)
    src["date-from"] = p.get("date_from") or "auto"
    if getattr(a, "_tar_table", None):
        src["dataset"] = a._tar_table                   # the one table of the tar this run loads
    mode = getattr(a, "mode", None)
    if mode:
        target_mode = {"append": "append", "overwrite-partitions": "overwrite-partitions"}.get(mode, "replace-date")
    else:
        target_mode = None
    path = lake.rstrip("/") + "/" + p["domain"] + "/" + (p.get("table") or p["kind"])
    named = bool(p.get("lake_name") and not getattr(a, "lake_root", None))
    if named:
        # a lake of config/lakes/ (lake build --lake NAME): the loader reads the same lake file, by name; the layout and the load mode
        # are the file's (the one source of a table's settings); the load rules give the table and the business date
        target = {"lake": p["lake_name"], "kind": p["kind"]}
        if getattr(a, "_mode_given", False) and target_mode:
            target["mode"] = target_mode                    # --mode or a .ready file's mode:, over the entry's (the table's default)
        for k in ("promote", "vectors", "flatten", "partition-by", "latest-by"):
            src.pop(k, None)
        if not p.get("key") or p["key"] == "id":
            src.pop("id", None)                         # the lake file's id: (else the pack's key, which the loader reads itself)
        # else --key, or the lake entry's id: (lake_layout took it): the loader checks it agrees with the entry, and an entry without
        # id: (a lake made by its first load before it took the kind's key) loads with it instead of rejecting every row
    else:                                          # a folder (--lake DIR, or --lake-root): the table's path, its layout given here
        target = {"format": getattr(a, "format", None) or ("iceberg" if non_delta else "delta"), "path": path, "domain": p["domain"], "kind": p["kind"]}
        if target_mode:
            target["mode"] = target_mode
    if p.get("table"):
        target["table"] = p["table"]
    if getattr(a, "batch_id", None):              # an append's batch: each date's commit records it, never appended twice
        target["batch-id"] = a.batch_id
    if not non_delta:
        props = writers.retention_properties(path)
        if props:
            target["properties"] = props
    ice = {}
    for n, kv in enumerate(getattr(a, "iceberg_set", None) or []):
        if "=" not in kv:
            raise LoaderError(f"--iceberg-set {kv}: give KEY=VALUE")
        k, v = kv.split("=", 1)
        if k.strip() in SECRET_KEYS:
            name = f"DRISHTI_LOADER_SECRET_{n}"
            env[name] = v
            v = "${" + name + "}"
        ice[k.strip()] = v
    if ice:
        target["iceberg"] = ice
    return {"source": src, "target": target, "memory": {"spill-dir": str(workdir / "spill")},
            "rejects": {"file": str(workdir / "rejects.jsonl")}}


def run(a, p: dict, as_of, lake: str, non_delta: bool, workdir: pathlib.Path, progress_file: str | None = None) -> dict:
    """Runs the loader for this build (the lock is the caller's); returns its summary. Raises LoaderError with the loader's own words
    when it fails (nothing of a date that did not commit changed)."""
    base = command(getattr(a, "jar", None), getattr(a, "java", None))
    if not base:
        raise LoaderError("--engine java needs the server's exec jar with the parallel loader (--jar, or <home>/lib: "
                          "python tools/drishti.py build jar; or LAKE_CLASSPATH) and Java 25")
    workdir.mkdir(parents=True, exist_ok=True)
    env = dict(os.environ)
    cfg = config(a, p, as_of, lake, non_delta, workdir, env)
    cfg_file = workdir / "loader.json"
    cfg_file.write_text(json.dumps(cfg, indent=1), encoding="utf-8")
    summary_file = workdir / "loader-summary.json"
    job = ["--config", str(cfg_file), "--summary", str(summary_file), "--no-lock", "--no-run-log", "-q"]
    for kv in getattr(a, "loader_set", None) or []:
        job += ["--set", kv]
    if progress_file:
        job += ["--progress", progress_file]
    w = worker(base, env)
    code, out = w.job(job)
    if code == -1:                                     # the JVM died (killed, out of memory): this load failed, the next one starts a fresh JVM
        raise LoaderError("the parallel loader did not finish: " + out)
    said = [x for x in out.splitlines() if x.strip() and not x.startswith("SLF4J")]
    if not summary_file.is_file():
        raise LoaderError("the parallel loader did not finish: " + (said[-1] if said else f"exit {code}"))
    s = json.loads(summary_file.read_text(encoding="utf-8"))
    s["exitCode"] = code
    if code in (1, 3) or s.get("status") == "failed":
        raise LoaderError(s.get("error") or (said[-1] if said else f"the parallel loader failed (exit {code})"))
    return s


MERGED = ("rows", "partitions", "documents", "accepted", "rejected", "rejects", "duplicates", "duplicateExamples", "latestBy", "files", "sampleId", "sampleDate",
          "dateFrom", "fileDates", "otherDateRows", "dateNotes", "emptyFiles", "loads", "commit", "columns", "throughput", "memory", "sortBy", "manifestFile", "peakMemoryMb")


def merge(summary: dict, loaded: dict) -> None:
    """The loader's counts into lake build's summary (its own keys: the same words)."""
    for k in MERGED:
        if k in loaded:
            summary[k] = loaded[k]
    t = loaded.get("timings") or {}
    summary.setdefault("timings", {}).update({"readSeconds": t.get("readSeconds"), "writeSeconds": t.get("writeSeconds")})
