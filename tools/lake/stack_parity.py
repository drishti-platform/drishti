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
"""W5, the stack parity of the one source plugin: the same demo load into Delta and into Iceberg (built natively, W4) gives the same data,
and the risk module's var over each store is the same number to the last bit, and the same as the last release's.

    python3 tools/lake/stack_parity.py --work <work folder> --port 18770 \\
        [--testdata DIR] [--only PREFIXES] [--modules DIR --var] [--history-date YYYY-MM-DD] [--baseline FILE | --record FILE]

1. Two lakes from one test-data folder: ``lake demo`` into ``<work>/delta`` (the lake files as they are: Delta) and ``<work>/iceberg`` (the same lake files,
   built with ``--store all=iceberg``: the one format variable of config/lakes/demo.yaml, ``${lake.format:delta}``, is set to iceberg for the build and for the
   server as LAKE_FORMAT, and the build writes its connector files as ``plugin: lake`` with ``format: iceberg`` over the Iceberg root, plus ``--store NAME=iceberg`` for each name of ``--iceberg``); a second lake with no Iceberg table fails the run (never a vacuous pass),
   each with its own connector folder and data folder, the same ``--as-of`` (``data``: the data's last business date).
2. One server at a time (the exec jar, ports from ``--port`` up; the product owner's 18480, 18791, 18792, 17480 and 8765 are refused) over
   each lake. Per table and per business date, through the Data view's rows (the same checks and masks as a download): the row count and the
   SHA-256 of the sorted rows; per table, the SHA-256 of its per-date digests. The two stores must give the same tables, dates, counts and digests.
3. ``--var`` (needs ``--modules``, the folder of the risk module's ``.dmod`` packages): the firm's var on the last date, its three first drill-downs
   (the first three non-root nodes of the var tree, in id order) and one history date (``--history-date``, default the first date before the last),
   read over each store. An answer is its JSON without what differs by run, not by answer (timings, stamps, tier, paths); every other number
   is compared by its bits (``float.hex``): no tolerance, no rounding. The answers of Delta, Iceberg and ``--baseline`` (the answers an earlier
   release recorded with ``--record``) must be the same.
4. ``--trades-max`` (10,000 here; the lane's rule is 10K trades at most) refuses a lake whose var holds more trades.

Exit 0: the checksums are equal (and, with ``--var``, every var number is bit-equal). 1: the first difference is printed (its path and both
values) and the run stops there. Both lakes stay under ``--work`` (the next run of the benchmark reads them); ``--clean`` removes them.
"""
from __future__ import annotations

import argparse
import gzip
import hashlib
import json
import os
import pathlib
import shutil
import struct
import subprocess
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

HERE = pathlib.Path(__file__).resolve().parent
ROOT = HERE.parents[1]
sys.path.insert(0, str(HERE))
sys.path.insert(0, str(ROOT / "tools"))

FORBIDDEN = {18480, 18791, 18792, 17480, 8765}           # the product owner's own stack and console: never touched
#: what differs by run or by storage, not by answer: timings, stamps, cache and tier state, where a file lives
VOLATILE = {"elapsedMs", "millis", "ms", "loadMs", "tookMs", "timings", "timestamp", "updatedAt", "fetchedAt", "builtAt", "refreshedAt", "checkedAt",
            "dataVersion", "version", "generation", "etag", "cache", "cached", "tier", "plan", "signature", "path", "file", "location", "stamp",
            "asOfStamp", "heap", "bytes", "mapped", "resident", "node", "nodes_ms", "traceId"}


# ---- checksums ------------------------------------------------------------------------------------------------------------------

def day_digest(lines: list[str]) -> tuple[int, str]:
    """(rows, SHA-256 of the sorted rows): the order a store returns rows in is not part of the data."""
    h = hashlib.sha256()
    for line in sorted(lines):
        h.update(line.encode("utf-8"))
        h.update(b"\n")
    return len(lines), h.hexdigest()


def table_digest(days: dict[str, tuple[int, str]]) -> str:
    h = hashlib.sha256()
    for d in sorted(days):
        h.update(f"{d}:{days[d][0]}:{days[d][1]}\n".encode())
    return h.hexdigest()


def first_difference(a: dict, b: dict, what: str = "") -> str | None:
    """The first table or date where two {table: {date: (rows, digest)}} maps differ, in words; None when they are the same."""
    for t in sorted(set(a) | set(b)):
        if t not in a or t not in b:
            return f"{what}table {t} is only in {'the first' if t in a else 'the second'}"
        for d in sorted(set(a[t]) | set(b[t])):
            if d not in a[t] or d not in b[t]:
                return f"{what}{t} {d} is only in {'the first' if d in a[t] else 'the second'}"
            if tuple(a[t][d]) != tuple(b[t][d]):
                return f"{what}{t} {d}: {a[t][d][0]} rows {a[t][d][1][:16]} | {b[t][d][0]} rows {b[t][d][1][:16]}"
    return None


# ---- var answers, compared by their bits ------------------------------------------------------------------------------------------

def strip(v):
    """An answer without what differs by run (VOLATILE keys), floats kept exactly."""
    if isinstance(v, dict):
        return {k: strip(x) for k, x in sorted(v.items()) if k not in VOLATILE}
    if isinstance(v, list):
        return [strip(x) for x in v]
    return v


def bits(x: float) -> str:
    return struct.pack(">d", x).hex()


def first_bit_difference(a, b, path: str = "") -> str | None:
    """The first path where two answers differ; floats by their 64 bits (-0.0 against 0.0, NaN payloads and the last ulp all differ)."""
    if isinstance(a, bool) or isinstance(b, bool) or a is None or b is None:
        return None if a is b or a == b and type(a) is type(b) else f"{path}: {a!r} | {b!r}"
    if isinstance(a, float) or isinstance(b, float):
        if isinstance(a, (int, float)) and isinstance(b, (int, float)) and bits(float(a)) == bits(float(b)):
            return None
        return f"{path}: {a!r} ({bits(float(a)) if isinstance(a, (int, float)) else '-'}) | {b!r} ({bits(float(b)) if isinstance(b, (int, float)) else '-'})"
    if type(a) is not type(b):
        return f"{path}: {str(a)[:100]} | {str(b)[:100]}"
    if isinstance(a, dict):
        for k in sorted(set(a) | set(b)):
            if k not in a or k not in b:
                return f"{path}.{k}: only in {'the first' if k in a else 'the second'}"
            d = first_bit_difference(a[k], b[k], f"{path}.{k}")
            if d:
                return d
        return None
    if isinstance(a, list):
        if len(a) != len(b):
            return f"{path}: {len(a)} items | {len(b)} items"
        for i, (x, y) in enumerate(zip(a, b)):
            d = first_bit_difference(x, y, f"{path}[{i}]")
            if d:
                return d
        return None
    return None if a == b else f"{path}: {str(a)[:100]} | {str(b)[:100]}"


def drill_downs(tree: dict, n: int = 3) -> list[str]:
    """The first ``n`` non-root nodes of the var tree, in id order (a node with no parent is the root)."""
    nodes = [x for x in tree.get("nodes", []) if isinstance(x, dict) and x.get("id") and x.get("parent") not in (None, "")]
    if not nodes:
        nodes = [x for x in tree.get("nodes", []) if isinstance(x, dict) and x.get("id") and str(x["id"]).upper() != "BANK"]
    return [str(x["id"]) for x in sorted(nodes, key=lambda x: str(x["id"]))[:n]]


def check_port(port: int) -> None:
    if port in FORBIDDEN:
        raise SystemExit(f"port {port} belongs to the product owner's stack: choose another with --port")


# ---- the lakes and the servers ----------------------------------------------------------------------------------------------------------

def copy_into_iceberg(d: pathlib.Path) -> int:
    """The older way (stores.py copy), kept only until it is proven equal to the native build: every Delta table of the demo lake under ``d/lake`` copied into
    ``<data>/iceberg`` and then removed. The number of tables copied."""
    import stores
    lake, data = d / "lake", d / "data"
    ice = stores.iceberg_root(lake)
    n = 0
    for log in sorted(lake.rglob("_delta_log")):
        t = log.parent
        domain = t.relative_to(lake).parts[0]
        subprocess.run([sys.executable, str(ROOT / "tools" / "lake" / "stores.py"), "--from", str(t), "--root", str(ice), "--table", t.name, "--domain", domain,
                        "--data-dir", str(data), "--replace"], check=True, cwd=ROOT, stdout=subprocess.DEVNULL)
        shutil.rmtree(t)
        n += 1
    import demo
    import yaml
    for f in sorted((d / "connectors").glob("*.yaml")):          # the connector files the Delta build wrote now read the Iceberg store (the native build writes them itself)
        demo.write_iceberg_connector(f.stem, f, (yaml.safe_load(f.read_text(encoding="utf-8")) or {}).get("template") or "", ice)
    for t in sorted((ice / "trading").glob("trade_*")):          # the source systems' trade-<system> connectors: a source module's templates
        demo.write_iceberg_connector("trade-" + t.name[len("trade_"):], d / "connectors" / f"trade-{t.name[len('trade_'):]}.yaml", "pack trading", ice)
    return n


def lake_dir(work: pathlib.Path, name: str) -> pathlib.Path:
    """Where a lake's tables are: ``<work>/<name>/lake`` (Delta), and for the Iceberg lake the Iceberg root beside it (``<data>/iceberg``: the native build writes straight there)."""
    d = work / name
    return d / "iceberg" if name == "iceberg" and (d / "iceberg").is_dir() else d / "lake"


def iceberg_tables(lake: pathlib.Path) -> tuple[int, int]:
    """(Iceberg tables, Delta tables) under a lake folder: a table is a folder with metadata/ (Iceberg) or _delta_log/ (Delta)."""
    return (sum(1 for _ in lake.rglob("metadata") if _.is_dir() and any(_.glob("*.metadata.json"))), sum(1 for _ in lake.rglob("_delta_log") if _.is_dir()))


def build(work: pathlib.Path, name: str, stores: list[str], a) -> None:
    d = work / name
    if (d / "lake").exists() and not a.rebuild:
        print(f"{name}: lake built already ({d / 'lake'}); --rebuild builds it again")
        return
    shutil.rmtree(d, ignore_errors=True)
    cmd = [sys.executable, str(ROOT / "tools" / "drishti.py"), "lake", "demo", "--lake", str(d / "lake"), "--connectors-dir", str(d / "connectors"),
           "--data-dir", str(d / "data"), "--testdata", str(a.testdata), "--as-of", "data", "--no-signal", "-q"]
    if a.only:
        cmd += ["--only", a.only]
    cmd += a.demo_arg
    native = name == "iceberg" and a.second == "native"
    for st in ([f"all={name}"] if native else []) + stores:      # the lake file states the format once (${lake.format:delta}); all=iceberg sets it for the build
        cmd += ["--store", st]
    subprocess.run(cmd, check=True, cwd=ROOT, env=dict(os.environ))
    if name == "iceberg" and not native:
        copy_into_iceberg(d)


class Server:
    def __init__(self, work: pathlib.Path, name: str, port: int, heap: str, modules: pathlib.Path | None, jar: str | None = None, settings: pathlib.Path | None = None):
        import javacmd
        import lakeconfig
        from javacmd import java_cmd
        d = work / name
        (d / "logs").mkdir(parents=True, exist_ok=True)
        env = {k: v for k, v in os.environ.items() if not (k.startswith("DRISHTI_") and "__" in k)}
        env.update({"DRISHTI_PORT": str(port), "DRISHTI_DATA_DIR": str(d / "data"), "DRISHTI_CONNECTORS_DIR": str(d / "connectors"),
                    lakeconfig.DEMO_ROOT_ENV: str(lake_dir(work, name)), "DRISHTI_NET_DIR": str(d / "net"), "DRISHTI_MCP_DIR": str(d / "mcp"),
                    "DRISHTI_DEMO_ENABLED": "false", "DRISHTI_OFFLINE": "true"})
        if modules:
            env["DRISHTI_MODULES_HOME"] = str(modules)
        if name == "iceberg":                       # the lake file's one format variable (config/lakes/demo.yaml): the server reads the demo lake as Iceberg
            env["LAKE_FORMAT"] = "iceberg"
        env.pop("DRISHTI_ICEBERG_ROOT", None)
        cmd = java_cmd(javacmd.find_java(), [f"-Xmx{heap}", "--add-opens=java.base/java.nio=ALL-UNNAMED", *([f"-Ddrishti.settings.file={settings}"] if settings else []),
                                                "-jar", str(javacmd.server_jar(jar))],
                       tmp=d / "tmp" / "server", cwd=ROOT, env=env)
        self.base = f"http://127.0.0.1:{port}"
        self.log = open(d / "logs" / "server.log", "w")
        self.proc = subprocess.Popen(cmd, cwd=ROOT, env=env, stdout=self.log, stderr=subprocess.STDOUT)
        for _ in range(600):
            if self.proc.poll() is not None:
                raise SystemExit(f"the server over {name} stopped: see {d / 'logs' / 'server.log'}")
            try:
                urllib.request.urlopen(self.base + "/actuator/health", timeout=2).close()
                return
            except OSError:
                time.sleep(1)
        self.stop()
        raise SystemExit(f"the server over {name} did not start in 10 minutes: see {d / 'logs' / 'server.log'}")

    def raw(self, path: str, timeout: float = 1800) -> bytes:
        try:
            with urllib.request.urlopen(urllib.request.Request(self.base + path), timeout=timeout) as r:
                return r.read()
        except urllib.error.HTTPError as e:
            raise RuntimeError(f"{path}: HTTP {e.code} {e.reason}") from e

    def get(self, path: str):
        return json.loads(self.raw(path))

    def stop(self) -> None:
        self.proc.terminate()                              # this process only, by its own handle
        try:
            self.proc.wait(timeout=60)
        except subprocess.TimeoutExpired:
            self.proc.kill()
        self.log.close()


def checksums(s: Server) -> dict[str, dict[str, tuple[int, str]]]:
    out: dict[str, dict[str, tuple[int, str]]] = {}
    for d in s.get("/api/v1/data")["datasets"]:
        kind = d["kind"]
        meta = s.get("/api/v1/data/" + urllib.parse.quote(kind))
        dates = meta.get("dates") or [None]
        out[kind] = {}
        for day in dates:
            q = "" if day is None else "?date=" + day
            body = gzip.decompress(s.raw(f"/api/v1/data/{urllib.parse.quote(kind)}/rows{q}")).decode("utf-8")
            out[kind][day or "current"] = day_digest([x for x in body.split("\n") if x])
    return out


def var_answers(s: Server, history_date: str | None) -> dict:
    dates = sorted({x for t in s.get("/api/v1/data")["datasets"] if t["kind"] in ("trade", "pnl-vector", "position") for x in
                    s.get("/api/v1/data/" + urllib.parse.quote(t["kind"])).get("dates", [])})
    if not dates:
        raise SystemExit("the var has no business date in this lake: nothing to compare")
    last = dates[-1]
    history = history_date or (dates[-2] if len(dates) > 1 else last)
    q = lambda scope, day: "/api/v1/risk/var/scope?" + urllib.parse.urlencode({"scope": scope, "asOf": day})   # noqa: E731
    bank = s.get(q("BANK", last))
    out = {"BANK " + last: strip(bank)}
    tree = s.get("/api/v1/risk/var/tree?" + urllib.parse.urlencode({"asOf": last, "exact": "true"}))
    out["tree " + last] = strip(tree)
    for scope in drill_downs(tree):
        out[f"{scope} {last}"] = strip(s.get(q(scope, last)))
    out["BANK " + history] = strip(s.get(q("BANK", history)))
    out["trades"] = ((bank.get("provenance") or {}).get("trades"))
    return out


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(description=__doc__.split("\n\n")[0], formatter_class=argparse.RawDescriptionHelpFormatter, epilog=__doc__.split("\n\n", 1)[1])
    ap.add_argument("--work", type=pathlib.Path, required=True, help="the folder of both lakes (outside the repository's data/)")
    ap.add_argument("--port", type=int, default=18770, help="the first server's port; the second takes the next (default 18770)")
    ap.add_argument("--testdata", type=pathlib.Path, default=ROOT / "data" / "testdata", help="the test-data folder both lakes are built from")
    ap.add_argument("--only", help="only these datasets (a folder prefix or a pack name)")
    ap.add_argument("--jar", help="the server's exec jar (default: the one in <home>/lib)")
    ap.add_argument("--heap", default="4g", help="each server's heap (default 4g)")
    ap.add_argument("--modules", type=pathlib.Path, help="the folder of the risk module's .dmod packages (DRISHTI_MODULES_HOME of both servers)")
    ap.add_argument("--settings", type=pathlib.Path, help="the settings file of both servers (-Ddrishti.settings.file): the application's modules, distribution and engine folders (a risk module: its own settings file)")
    ap.add_argument("--var", action="store_true", help="also compare the risk module's var (needs --modules)")
    ap.add_argument("--history-date", help="the history date of the var (default: the date before the last)")
    ap.add_argument("--trades-max", type=int, default=10_000, help="the most trades the var may hold (default 10,000)")
    ap.add_argument("--baseline", type=pathlib.Path, help="the var answers an earlier release recorded with --record: the same bits are required")
    ap.add_argument("--record", type=pathlib.Path, help="write the Delta var answers here (the baseline of the next release)")
    ap.add_argument("--iceberg", default="", help="systems or domains also built with --store NAME=iceberg in the second lake, comma separated "
                    "(the lake files decide the tables they name)")
    ap.add_argument("--second", choices=("native", "copy"), default="native", help="how the second lake is made: native (lake demo --store all=iceberg, the one way) or copy "
                    "(lake demo in Delta, then every table copied into Iceberg by stores.py and its Delta table removed: the older way, proven equal before it is deleted)")
    ap.add_argument("--demo-arg", action="append", default=[], metavar="ARG", help="one more argument of both lake demo builds (repeatable; e.g. --demo-arg=--settings --demo-arg=FILE)")
    ap.add_argument("--rebuild", action="store_true", help="build both lakes again (default: a lake that exists under --work is kept)")
    ap.add_argument("--reuse", action="store_true", help="build nothing, whatever exists")
    ap.add_argument("--clean", action="store_true", help="remove the lakes at the end (default: keep them)")
    a = ap.parse_args(argv)
    for p in (a.port, a.port + 1):
        check_port(p)
    if a.var and not a.modules:
        ap.error("--var needs --modules")
    work = a.work.expanduser().resolve()
    work.mkdir(parents=True, exist_ok=True)
    if not a.reuse:
        build(work, "delta", [], a)
        build(work, "iceberg", [f"{n.strip()}=iceberg" for n in a.iceberg.split(",") if n.strip()], a)
    ice, dlt = iceberg_tables(lake_dir(work, "iceberg"))      # before any server starts: a second lake with no Iceberg table is never a pass
    if ice == 0:
        print("the second lake holds no Iceberg table: nothing to compare (the lake files or --iceberg did not reach it)")
        return 1
    got, var = {}, {}
    for i, name in enumerate(("delta", "iceberg")):
        s = Server(work, name, a.port + i, a.heap, a.modules, a.jar, a.settings)
        try:
            got[name] = checksums(s)
            if a.var:
                var[name] = var_answers(s, a.history_date)
        finally:
            s.stop()
    print(f"the second lake holds {ice} Iceberg tables and {dlt} Delta tables; the first {iceberg_tables(lake_dir(work, 'delta'))[0]} Iceberg tables")
    rows = sum(r for t in got["delta"].values() for r, _ in t.values())
    diff = first_difference(got["delta"], got["iceberg"], "Delta | Iceberg: ")
    for name in ("delta", "iceberg"):
        (work / f"{name}-checksums.json").write_text(json.dumps({t: {d: list(v) for d, v in days.items()} for t, days in got[name].items()}, indent=1))
    if diff:
        print("checksums differ, first: " + diff)
        return 1
    print(f"{len(got['delta'])} tables, {sum(len(t) for t in got['delta'].values())} table-dates, {rows} rows: Delta and Iceberg checksums are equal")
    if a.var:
        n = var["delta"].get("trades")
        if isinstance(n, int) and n > a.trades_max:
            print(f"the var holds {n} trades, over --trades-max {a.trades_max}: build the lakes from a smaller test-data folder")
            return 1
        d = first_bit_difference(var["delta"], var["iceberg"], "Delta | Iceberg: ")
        if d:
            print("var differs, first: " + d)
            return 1
        if a.baseline:
            d = first_bit_difference(var["delta"], json.loads(a.baseline.read_text()), "now | baseline: ")
            if d:
                print("var differs from the baseline, first: " + d)
                return 1
        if a.record:
            a.record.write_text(json.dumps(var["delta"], indent=1, sort_keys=True))
        print(f"var bit-equal over Delta and Iceberg ({len(var['delta'])} answers)" + (" and to the baseline" if a.baseline else ""))
    if a.clean:
        shutil.rmtree(work, ignore_errors=True)
    return 0


if __name__ == "__main__":
    sys.exit(main())
