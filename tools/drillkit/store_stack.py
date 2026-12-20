#!/usr/bin/env python3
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
"""The store-stack harness (i12 storage T5): the whole stack on ONE store, and every number equal to the Delta run.

    python3 tools/drillkit/store_stack.py run --store iceberg --work DIR [--compare DELTA_RUN_DIR] [--port 18900] [--no-pytest] [--only PREFIXES]
    python3 tools/drillkit/store_stack.py compare A_DIR B_DIR

``run`` for a store (delta, iceberg, files, postgres, aerospike; the folders stores by lake files, the databases in a throw-away container started
and removed here by name):

1. the demo lake lives in the store: ``tools/lake/storelakes.py`` makes the lake files of the store (the lake file decides a table's store; the one
   plugin reads it), and the shared lake is built into ``<work>/cache`` by ``tools/drillkit/lake_cache.py`` with ``APP_TEST_LANE_STORE`` set, so the
   hash and the name of the lake cover the store;
2. one server over that lake (the exec jar; ports from ``--port`` up; the owner's 18480, 18791, 18792, 17480 and 8765 are refused) is asked for every
   table's row count and checksum per business date (``tools/lake/stack_parity.py``'s checks), written to ``<work>/checksums.json``;
3. ``pytest -m store_stack`` (the contract: the tests that read the stack's lake, marked in their files) runs with the same store, so each lane server
   they start reads the lake of the store;
4. ``summary.json``: the store, the stores the lake files name, wall seconds per phase, the checksums' tables, dates and rows, the pytest result.

``--compare DIR``: the run's checksums must equal those of the run in DIR (the Delta reference), table by table and date by date, no tolerance; the
first difference is printed and the exit code is 1. ``compare A B`` does only that. Exit 0: the stack ran and every check passed.

The processes started here are stopped by their own handles; containers by their ids; nothing else is touched. Lakes and logs stay under ``--work``
(``--clean`` removes the lake cache at the end). Standard library only (PyYAML through storelakes).
"""
from __future__ import annotations

import argparse
import json
import os
import re
import shutil
import subprocess
import sys
import time
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
sys.path.insert(0, str(ROOT / "tools"))
sys.path.insert(0, str(ROOT / "tools" / "lake"))
sys.path.insert(0, str(HERE))

import lane_profile  # noqa: E402 - the lakes beside the demo lake
import storelakes  # noqa: E402

FORBIDDEN = {18480, 18791, 18792, 17480, 8765}           # the owner's own stack and console: never touched
PG_IMAGE = "postgres:17-alpine"                           # the images the Lake's own kit pins (drishti-lake tools/tck/tck.py)
AS_IMAGE = "aerospike/aerospike-server:8.1.2.5"
PG_USER, PG_DB, PG_SCHEMA = "lake", "lake", "stack"
PG_PASSWORD = "lake-test"                                # a throw-away container's; passed to the processes by LAKE_PG_PASSWORD, never printed
AS_NAMESPACE = "test"
AS_STORAGE_GB = 16                                      # the image default (4 GB) is full after a fraction of the demo lake (stop-writes: Server memory error)
MARKER = "store_stack"


# ---- the database stores' containers ------------------------------------------------------------------------------------------------

class Container:
    """A throw-away database in docker, started and removed by its id (no other container is touched)."""

    def __init__(self, store: str, docker=subprocess.run):
        self.store, self.docker, self.id = store, docker, ""
        name = f"{os.environ.get('STORE_STACK_CONTAINER_PREFIX', 'drishti-store-stack')}-{store}-{os.getpid()}"    # a lane names its containers (STORE_STACK_CONTAINER_PREFIX)
        if store == "postgres":
            argv = ["docker", "run", "-d", "--rm", "--name", name, "-p", "127.0.0.1::5432", "-e", f"POSTGRES_USER={PG_USER}",
                    "-e", f"POSTGRES_PASSWORD={PG_PASSWORD}", "-e", f"POSTGRES_DB={PG_DB}", PG_IMAGE]
            inner = "5432/tcp"
        elif store == "aerospike":
            argv = ["docker", "run", "-d", "--rm", "--name", name, "--ulimit", "nofile=65536:65536", "-e", f"STORAGE_GB={AS_STORAGE_GB}",
                    "-p", "127.0.0.1::3000", AS_IMAGE]
            inner = "3000/tcp"
        else:
            raise ValueError(f"{store} runs in no container")
        p = docker(argv, capture_output=True, text=True)
        if p.returncode != 0:
            raise SystemExit(f"the {store} stack needs docker: " + p.stderr[-500:])
        self.id = p.stdout.strip()
        self.hostport = "127.0.0.1:" + docker(["docker", "port", self.id, inner], capture_output=True, text=True).stdout.split(":")[-1].strip()
        self._wait()

    def _wait(self) -> None:
        for _ in range(180):
            if self.store == "postgres":
                r = self.docker(["docker", "exec", self.id, "psql", "-U", PG_USER, "-d", PG_DB, "-tAc", "select 1"], capture_output=True, text=True)
                ok = r.stdout.strip() == "1"
            else:
                r = self.docker(["docker", "exec", self.id, "asinfo", "-v", "status"], capture_output=True, text=True)
                ok = r.stdout.strip() == "ok"
            if ok:
                time.sleep(2)                       # the postgres image restarts its server once after initialising; aerospike settles
                return
            time.sleep(1)
        self.stop()
        raise SystemExit(f"the {self.store} container did not answer in 3 minutes")

    def connection(self) -> dict:
        """What the lake file's ``database:`` block needs (storelakes.database_block)."""
        if self.store == "postgres":
            return {"url": f"jdbc:postgresql://{self.hostport}/{PG_DB}", "schema": PG_SCHEMA, "user": PG_USER}
        return {"hosts": self.hostport, "namespace": AS_NAMESPACE}

    def stop(self) -> None:
        if self.id:
            self.docker(["docker", "rm", "-f", self.id], capture_output=True)
            self.id = ""


# ---- the checks ----------------------------------------------------------------------------------------------------------------------

def load_checksums(folder: Path) -> dict:
    return json.loads((folder / "checksums.json").read_text(encoding="utf-8"))


def compare_checksums(a: dict, b: dict, what: str = "") -> str | None:
    """The first table or business date where two ``{table: {date: [rows, digest]}}`` maps differ, in words; None when they are the same. No tolerance."""
    for t in sorted(set(a) | set(b)):
        if t not in a or t not in b:
            return f"{what}table {t} is only in {'the first' if t in a else 'the second'}"
        for d in sorted(set(a[t]) | set(b[t])):
            if d not in a[t] or d not in b[t]:
                return f"{what}{t} {d} is only in {'the first' if d in a[t] else 'the second'}"
            if list(a[t][d]) != list(b[t][d]):
                return f"{what}{t} {d}: {a[t][d][0]} rows {str(a[t][d][1])[:16]} | {b[t][d][0]} rows {str(b[t][d][1])[:16]}"
    return None


def totals(sums: dict) -> dict:
    return {"tables": len(sums), "table_dates": sum(len(v) for v in sums.values()), "rows": sum(r for t in sums.values() for r, _ in t.values())}


#: the tables of the demo lake that hold no row, each with its reason; any other table without a row makes the run red
EMPTY_TABLES: dict[str, str] = {}


def empty_tables(sums: dict) -> list[str]:
    """The tables the server answered without one row, the named ones left out: two stores that both show nothing are equal and prove nothing."""
    return sorted(t for t, days in sums.items() if not sum(r for r, _ in days.values()) and t not in EMPTY_TABLES)


def parse_pytest(text: str) -> dict:
    """The counts of pytest's last summary line (``3 failed, 40 passed, 2 skipped in 12.3s``); {} when none."""
    last = [ln for ln in text.splitlines() if re.search(r"\b(passed|failed|error|errors|skipped|deselected)\b.* in [\d.]+s", ln)]
    if not last:
        return {}
    return {k.rstrip("s") if k == "errors" else k: int(n) for n, k in re.findall(r"(\d+) (passed|failed|errors?|skipped|xfailed|xpassed|deselected)", last[-1])}


def check_port(port: int) -> None:
    if port in FORBIDDEN:
        raise SystemExit(f"port {port} belongs to the owner's stack: choose another with --port")


# ---- the run -----------------------------------------------------------------------------------------------------------------------

def stack_env(store: str, work: Path, container: Container | None) -> dict:
    """The environment of every process of the run: the store, its connection, the lake cache, a database's password variable."""
    env = {k: v for k, v in os.environ.items() if not (k.startswith("DRISHTI_") and "__" in k)}
    env["APP_TEST_LANE_STORE"] = store
    env["DRISHTI_LAKE_CACHE"] = str(work / "cache")
    if container is not None:
        env["APP_TEST_LANE_STORE_CONNECTION"] = json.dumps(container.connection())
        if store == "postgres":
            env[storelakes.PASSWORD_ENV[store]] = PG_PASSWORD
    return env


def build_lake(env: dict, work: Path) -> Path:
    """The shared demo lake of the store (``lake_cache.py shared`` under ``--work``/cache); its ``delta/`` folder."""
    r = subprocess.run([sys.executable, str(HERE / "lake_cache.py"), "shared"], env=env, cwd=ROOT, capture_output=True, text=True)
    (work / "logs").mkdir(parents=True, exist_ok=True)
    (work / "logs" / "lake-build.log").write_text(r.stdout + r.stderr, encoding="utf-8")
    if r.returncode != 0:
        raise SystemExit(f"the lake of the store did not build (see {work / 'logs' / 'lake-build.log'}): " + (r.stderr or r.stdout)[-600:])
    return Path(r.stdout.strip().splitlines()[-1])


def server_checksums(env: dict, work: Path, lake: Path, port: int, heap: str, modules: Path | None, jar: str | None) -> dict:
    """One server over the lake, asked for every table's rows per date (stack_parity's checks): {table: {date: [rows, digest]}}."""
    import stack_parity as sp
    d = work / "server"
    shutil.rmtree(d, ignore_errors=True)
    d.mkdir(parents=True)
    for name, target in (("lake", lake), ("data", lake.parent / "data"), ("connectors", lake.parent / "connectors"), ("lakes", lake.parent / "lakes")):
        if target.exists():
            (d / name).symlink_to(target, target_is_directory=True)
    for own in lane_profile.OWN_LAKES:                   # the lakes beside the demo lake: the server reads them below its data folder
        if (lake.parent / own).exists():
            at = d / "data" / "delta" / own
            at.parent.mkdir(parents=True, exist_ok=True)
            if not at.exists():
                at.symlink_to(lake.parent / own, target_is_directory=True)
    saved = dict(os.environ)
    os.environ.update({k: v for k, v in env.items() if k.startswith(("LAKE_", "APP_TEST_"))})
    if (d / "lakes").exists():                           # the lake files the build prepared for the store: without them the server reads config/lakes (Delta)
        os.environ["LAKE_LAKES_DIR"] = str(d / "lakes")
    try:
        server = sp.Server(work, "server", port, heap, modules, jar)
    finally:
        os.environ.clear()
        os.environ.update(saved)
    try:
        return {t: {day: list(v) for day, v in days.items()} for t, days in sp.checksums(server).items()}
    finally:
        server.stop()


def contract_files() -> list[str]:
    """The files that store_stack.txt names. Named to pytest one by one: a collection of the whole repository stops at two test files of one name in two folders."""
    lines = (Path(__file__).with_name("store_stack.txt")).read_text(encoding="utf-8").splitlines()
    return [f"drishti-console/tests/{n}" for n in (l.split("#", 1)[0].strip() for l in lines) if n]


def run_pytest(env: dict, work: Path, extra: list[str]) -> tuple[int, dict]:
    """``pytest -m store_stack`` over the lake of the store; (exit code, counts)."""
    log = work / "logs" / "pytest.log"
    log.parent.mkdir(parents=True, exist_ok=True)
    cmd = [sys.executable, "-m", "pytest", "-m", MARKER, "-q", "-p", "no:cacheprovider", *extra, *contract_files()]
    with open(log, "w", encoding="utf-8") as fh:
        r = subprocess.run(cmd, env=env, cwd=ROOT, stdout=fh, stderr=subprocess.STDOUT, text=True)
    return r.returncode, parse_pytest(log.read_text(encoding="utf-8", errors="replace"))


def run(a: argparse.Namespace) -> int:
    store = storelakes.check(a.store)
    check_port(a.port)
    work = Path(a.work).expanduser().resolve()
    work.mkdir(parents=True, exist_ok=True)
    summary: dict = {"store": store, "started": time.strftime("%FT%T"), "wall_s": {}}
    t0 = time.monotonic()
    container = Container(store) if store in storelakes.DATABASES else None
    try:
        env = stack_env(store, work, container)
        t = time.monotonic()
        lake = build_lake(env, work)
        summary["wall_s"]["build"] = round(time.monotonic() - t)
        summary["lake_files"] = storelakes.stores_of(lake.parent / "lakes") if (lake.parent / "lakes").is_dir() else {"delta": 0}
        t = time.monotonic()
        modules = Path(a.modules) if a.modules else (ROOT / "modules" if any((ROOT / "modules").glob("*.dmod")) else None)    # all modules ON: the packages this checkout built
        summary["modules"] = len(list(modules.glob("*.dmod"))) if modules else 0
        sums = server_checksums(env, work, lake, a.port, a.heap, modules, a.jar)
        summary["wall_s"]["checksums"] = round(time.monotonic() - t)
        (work / "checksums.json").write_text(json.dumps(sums, indent=1, sort_keys=True), encoding="utf-8")
        summary["checksums"] = totals(sums)
        code = 0
        if not sums:
            print("the server answered no table: nothing was checked (are the module packages built? python3 tools/drishti.py build modules)")
            code = 1
        if store != "delta" and summary["lake_files"].get(store, 0) == 0:
            print(f"the lake files name no {store} table: nothing ran on the store")
            code = 1
        summary["empty"] = empty_tables(sums)
        if summary["empty"]:
            print(f"{len(summary['empty'])} tables answered without a row: {', '.join(summary['empty'])} (does the server see their lake? its log: {work / 'server' / 'logs' / 'server.log'})")
            code = 1
        if a.compare:
            diff = compare_checksums(load_checksums(Path(a.compare)), sums, "reference | " + store + ": ")
            summary["compare"] = diff or "equal"
            if diff:
                print("checksums differ, first: " + diff)
                code = 1
        if not a.no_pytest:
            t = time.monotonic()
            rc, counts = run_pytest(env, work, a.pytest_arg)
            summary["wall_s"]["pytest"] = round(time.monotonic() - t)
            summary["pytest"] = {"exit": rc, **counts}
            if rc != 0:
                code = 1
        summary["wall_s"]["total"] = round(time.monotonic() - t0)
        summary["exit"] = code
        (work / "summary.json").write_text(json.dumps(summary, indent=1, sort_keys=True), encoding="utf-8")
        print(json.dumps(summary, sort_keys=True))
        if a.clean:
            shutil.rmtree(work / "cache", ignore_errors=True)
        return code
    finally:
        if container is not None:
            container.stop()


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(description=__doc__.split("\n\n")[0], formatter_class=argparse.RawDescriptionHelpFormatter, epilog=__doc__.split("\n\n", 1)[1])
    sub = ap.add_subparsers(dest="cmd", required=True)
    r = sub.add_parser("run", help="the stack on one store")
    r.add_argument("--store", required=True, choices=storelakes.STORES)
    r.add_argument("--work", required=True, help="the run's folder (outside the repository)")
    r.add_argument("--compare", help="the run folder of the Delta reference: every checksum must equal")
    r.add_argument("--port", type=int, default=18900)
    r.add_argument("--heap", default="4g")
    r.add_argument("--modules", help="the folder of the .dmod packages the server starts with (DRISHTI_MODULES_HOME)")
    r.add_argument("--jar", help="the server's exec jar (default: the newest in <home>/lib)")
    r.add_argument("--no-pytest", action="store_true", help="the checksums only")
    r.add_argument("--pytest-arg", action="append", default=[], help="an argument added to pytest (repeatable), e.g. a test path to run one file")
    r.add_argument("--clean", action="store_true", help="remove the lake cache at the end")
    c = sub.add_parser("compare", help="two runs' checksums, no tolerance")
    c.add_argument("a")
    c.add_argument("b")
    a = ap.parse_args(argv)
    if a.cmd == "compare":
        diff = compare_checksums(load_checksums(Path(a.a)), load_checksums(Path(a.b)), "first | second: ")
        print(diff or "equal")
        return 1 if diff else 0
    return run(a)


if __name__ == "__main__":
    sys.exit(main())
