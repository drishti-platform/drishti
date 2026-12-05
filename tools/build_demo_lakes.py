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
"""Every demo lake from start to finish, in one command (Windows, Linux, macOS).

1. ``drishti.py lake demo``: every dataset of the seven packs and of the us-equities, gleif and funds packs (their public-data snapshots,
   the same documents on every day), every business day of the committed test data (data/testdata), moved to end on ``--as-of``
   (default: the date of your newest ENDUR file when ``--endur-dir`` is given, else today's business date), and the connector files
   pointed at the lake. No pack's data is served by the demo connector: start the server with it off.
2. With ``--endur-dir``: the synthetic ENDUR trades are replaced by your files, named by the load rules
   (docs/guides/DATA_LAKE_GUIDE.md): one file per business date, ``trade_endur.YYYY-MM-DD.jsonl`` (or ``.jsonl.gz``,
   ``.jsonl.zip``: a zip of that date's JSON Lines), or a tar archive of ``trade_endur/YYYY-MM-DD/`` folders (``.tar``, ``.tgz``,
   ``.tar.gz``, ``.tar.zip``) holding any number of dates; a ``.ready`` file beside one is honoured. Each is loaded with
   ``drishti.py lake build`` (its dates from its name or folders, mode replace), exactly as the Windows QA guide's step 3.2 does.
   A name the rules refuse (the older ``YYYY-MM-DD.jsonl``, a file of another table) stops the run before anything is written, saying
   the name to give it.
3. A summary: the tables, the dates, your files and what to start next.

Examples::

    python tools/drishti.py lake demo-all
    python tools/drishti.py lake demo-all --endur-dir C:\\Users\\me\\drishti-private\\endur
    python tools/drishti.py lake demo-all --endur-dir ~/private/endur --as-of 2026-10-16 --dry-run

One part only, the rest of the lakes kept as they are::

    python tools/drishti.py lake demo-all --endur-dir C:\\…\\endur --files-only        # only your ENDUR files, nothing rebuilt
    python tools/drishti.py lake demo-all --source-dir C:\\…\\calypso --system calypso --files-only   # another system's files
    python tools/drishti.py lake demo-all --only trades/endur --as-of 2026-10-16          # only the synthetic ENDUR table
    python tools/drishti.py lake demo-all --only trades/calypso,trades/murex             # several datasets (folders of data/testdata)

Each source system's trades in Delta Lake (the default) or Apache Iceberg, chosen per system::

    python tools/drishti.py lake demo-all --store calypso=iceberg                          # CALYPSO in Iceberg, ENDUR and MUREX in Delta
    python tools/drishti.py lake demo-all --store endur=delta --store calypso=iceberg --store murex=iceberg
    python tools/drishti.py lake demo-all --store all=iceberg                              # every system in Iceberg
    python tools/drishti.py lake demo-all --only trades/calypso --store calypso=iceberg --as-of 2026-10-16   # one system moved

The risk domain (the market-risk pack's P&L vectors, scenario PVs, hierarchy and the rest of risk-store) in Iceberg instead of Delta::

    python tools/drishti.py lake demo-all --store risk=iceberg                             # every risk table copied into <data>/iceberg/risk
    python tools/drishti.py lake demo-all --only market-risk --store risk=delta            # back to Delta (the default)

Delta is the default for every table; Iceberg is only ever chosen this way (or by a connector file). The risk tables are built as Delta
by lake demo, copied by Drishti's Iceberg loader (vector columns as list<double>), their Delta copies removed, and the connector file
risk-store.yaml is written to read Iceberg (back to Delta: the file goes and the pack's own connector serves again).

An Iceberg system's table is <data>/iceberg/trading/trade_<system> (DRISHTI_ICEBERG_ROOT moves it), written by Drishti's own Iceberg
engine from the server's exec jar; its connector file trade-<system>.yaml is switched to plugin iceberg (and back to delta), so one
connector serves each system. A full build without --store puts every system in Delta, as before; a partial one (--only, --files-only)
keeps each system it does not name in the store it has.

A server that reads the lake::

    python tools/drishti.py lake demo-all --only trades/murex --server http://192.168.2.77:18480 --token-file ~/drishti-token.txt

No server is told by default (a build ran into the server on localhost:18480 whatever lake it built, QA3A-05): restart yours after a
build, or let it pick the tables up at its next refresh. ``--server`` names the server that reads this lake; it is told once at the end,
one data-load signal per table (its newest date), not one per table and day.

Your ENDUR files are read where they are and never copied into the project.
"""
from __future__ import annotations

import argparse
import gzip
import json
import os
import re
import shutil
import subprocess
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
DRISHTI = ROOT / "tools" / "drishti.py"
STORES_PY = ROOT / "tools" / "lake" / "stores.py"
sys.path.insert(0, str(ROOT / "tools" / "lake"))
import lakeconfig  # noqa: E402  (the one join of lake/domain/table: locate)
import stores  # noqa: E402  (tools/lake/stores.py: Delta or Iceberg per source system)
import feedroute  # noqa: E402  (tools/lake/feedroute.py: the data files' extensions)
sys.path.insert(0, str(ROOT / "tools" / "launch"))
import procs as _procs  # noqa: E402  (tools/launch/procs.py: the pasteable command line of this system)
import lakewheel  # noqa: F401  (the drishti-lake wheel on the path: tools/lake/lakewheel.py)
from drishti_lake import filedate  # noqa: E402  (tools/lake/filedate.py: the load rules' names and tar layout)
REPLACE = "overwrite-dates"                      # the load rules' mode replace (lake build --mode): each date loaded replaced


def system_pack(system: str) -> Path:
    """The pack folder of a source system's trades (its connector trade-<system>), where the pack resolver finds it: the module that ships
    the system brings it; none installed, the load stops saying so."""
    sys.path.insert(0, str(ROOT / "tools"))
    from resolved import pack_dir
    folder = pack_dir(system)
    if not (folder / "pack.yaml").is_file():
        raise SystemExit(f"no pack '{system}' is installed (a module that ships the {system.upper()} source system brings it): its files cannot be loaded")
    return folder


def endur_files(folder: Path, system: str = "endur") -> tuple[list[tuple[str, Path]], list[str]]:
    """Your files for ``system``'s table trade_<system> by the load rules, oldest first: ([(business date, path)], problems). A plain
    file's date is its name's (none: the business today); a tar's are its folders (its newest given). A file the rules refuse, or of
    another table, is a problem (with the name to give it): the run stops before anything is written. ``.ready`` files are skipped
    (lake build reads the one beside its file)."""
    from drishti_lake import archives
    table = f"trade_{system}"
    out, problems = [], []
    for p in sorted(folder.iterdir()):
        if not p.is_file() or p.name.startswith(".") or not p.name.lower().endswith(feedroute.DATA_EXTENSIONS):
            continue                                     # not a data file (a .ready file is read by lake build beside its own)
        n = filedate.parse(p.name)
        if n.tar:
            try:
                plan = archives.plan(p, layout="feed")
            except (ValueError, OSError) as e:
                problems.append(str(e))
                continue
            other = sorted(t for t in plan.datasets if t != table)
            if other:
                problems.append(f"{p.name}: folders {', '.join(other)} are not {table} (a tar of {table}/<YYYY-MM-DD>/ folders)")
                continue
            days = sorted({m.date.isoformat() for ms in plan.datasets.values() for m in ms})
            if days:
                out.append((days[-1], p))
            continue
        if n.error:
            problems.append(n.error)
            continue
        if n.table != table:
            old = re.fullmatch(r"(\d{4}-\d{2}-\d{2})", n.table or "")
            problems.append(f"{p.name}: the file of table {n.table}, not {table}" + (
                f"; name it {table}.{old.group(1)}{p.name[len(old.group(1)):]} (the load rules: <table>.<YYYY-MM-DD>.jsonl)" if old else ""))
            continue
        out.append(((n.date or filedate.business_today()).isoformat(), p))
    return sorted(out, key=lambda x: (x[0], x[1].name)), problems


HEARTBEAT_SECONDS = int(os.environ.get("DRISHTI_HEARTBEAT_SECONDS", "30"))
#: a trade each system's synthetic trades hold, for the closing lines' example commands
SAMPLE_TRADE = {"endur": "1000279", "calypso": "CLY-3000157", "murex": "MX-20000001"}
TRADE_ID = re.compile(rb'"TRADE_ID"\s*:\s*"?([A-Za-z0-9._-]+)')


def lake_progress(lake: Path, now: float | None = None) -> str:
    """The lake's size on disk and the table folder written most recently: what a heartbeat line says. A table is said to be
    being written only while files still land in it; past a heartbeat with nothing new the line says how long nothing was written
    (the step is then waiting, for instance on the server it tells; QA3A-07)."""
    total, newest, newest_t = 0, None, 0.0
    if lake.is_dir():
        for f in lake.rglob("*"):
            try:
                st = f.stat()
            except OSError:
                continue
            if f.is_file():
                total += st.st_size
                # the build's own working folders (_drishti-lake/staging, locks) change all the time: name the table, not them (DOCS2-01)
                if st.st_mtime > newest_t and not f.relative_to(lake).parts[0].startswith("_"):
                    newest_t, newest = st.st_mtime, f
    where = ""
    if newest is not None:
        rel = newest.relative_to(lake).parts
        table = '/'.join(rel[:2]) + (f" {rel[2]}" if len(rel) > 2 and rel[2].startswith("business_date=") else "")
        idle = (time.time() if now is None else now) - newest_t
        where = f", writing {table}" if idle <= HEARTBEAT_SECONDS else f", nothing written for {idle:,.0f} s (the last: {table})"
    return f"{total / 1e6:,.0f} MB in the lake{where}"


def run(cmd: list[str], dry: bool, step: str = "", lake: Path | None = None, capture: bool = False) -> str:
    """Runs one command; while it runs, a heartbeat every HEARTBEAT_SECONDS says it is alive and how far the lake has grown. With
    {capture}, its output is shown as it comes and also returned (what lake demo says of the server: QA4-06)."""
    print("  $ " + " ".join(f'"{c}"' if " " in c else c for c in cmd), flush=True)
    if dry:
        return ""
    import threading
    t0, done = time.time(), threading.Event()

    def beat():
        while not done.wait(HEARTBEAT_SECONDS):
            extra = f"; {lake_progress(lake)}" if lake else ""
            print(f"  … {step} still running: {time.time() - t0:,.0f} s{extra}", flush=True)
    threading.Thread(target=beat, daemon=True).start()
    try:
        if not capture:
            subprocess.run(cmd, check=True, cwd=ROOT)
            return ""
        lines = []
        with subprocess.Popen(cmd, cwd=ROOT, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, encoding="utf-8",
                              errors="replace", bufsize=1) as proc:
            for line in proc.stdout:
                print(line, end="", flush=True)
                lines.append(line)
        if proc.returncode:
            raise subprocess.CalledProcessError(proc.returncode, cmd)
        return "".join(lines)
    finally:
        done.set()


def outcome(said: str) -> str:
    """What a line about the server says happened: told, dry (a dry run), none (nothing listening), refused, busy (no answer in time),
    partly (some taken), or ''."""
    s = said.strip()
    if not s:
        return ""
    if s.startswith("not sent (dry run)"):
        return "dry"
    if s == "told" or " told: " in s:
        return "told"
    if s.startswith("no server at") or s.startswith("no answer"):
        return "none"
    if s.startswith("refused"):
        return "refused"
    m = re.search(r"took (\d+) of (\d+) data-load signals", s)
    if m:
        if m.group(1) == "0":
            return "refused" if "refused" in s else "busy"            # reachable, but no answer in time
        return "partly"
    return ""


def server_said(out: str) -> str:
    """lake demo's line about the server (its summary's "Server: ..."), or ''."""
    for line in out.splitlines():
        if line.startswith("Server: "):
            return line[len("Server: "):]
    return ""


def first_trade(path: Path) -> str | None:
    """The first TRADE_ID in one of your files (its first megabyte; an archive's first member), for the closing lines' example command."""
    try:
        from drishti_lake import archives
        if archives.is_archive(path.name):
            plan = archives.plan(path, layout="feed" if filedate.is_tar(path.name) else "rows")
            with archives.Archive(plan) as a, a.open(plan.members()[-1]) as f:
                m = TRADE_ID.search(f.read(1 << 20))
            return m.group(1).decode() if m else None
        opener = gzip.open if path.name.endswith(".gz") else open
        with opener(path, "rb") as f:
            m = TRADE_ID.search(f.read(1 << 20))
        return m.group(1).decode() if m else None
    except (OSError, EOFError, ValueError, IndexError):
        return None


def tell(server: str, token: str | None, pack: str, kind: str, day: str, dry: bool) -> str:
    """One data-load signal to the server --server names; the line that says what came of it."""
    url = server.rstrip("/") + f"/api/v1/packs/{urllib.parse.quote(pack, safe='')}/loads"
    print(f"  tell {url}: {kind} {day}", flush=True)
    if dry:
        return "not sent (dry run)"
    headers = {"Content-Type": "application/json", "Accept": "application/json"}
    if token:
        headers["Authorization"] = "Bearer " + token
    body = {"kind": kind, "businessDate": day, "status": "ready", "source": "build_demo_lakes", "batchId": f"build-demo-lakes-{int(time.time())}"}
    try:
        with urllib.request.urlopen(urllib.request.Request(url, data=json.dumps(body).encode(), headers=headers, method="POST"), timeout=60):  # noqa: S310
            return "told"
    except urllib.error.HTTPError as e:
        hint = " (a token with loads:write: --token-file or DRISHTI_TOKEN)" if e.code in (401, 403) else ""
        return f"refused: {e.code} {e.read().decode('utf-8', 'replace')[:160]}{hint}"
    except (urllib.error.URLError, OSError) as e:
        return f"no answer: {getattr(e, 'reason', e)}"


def add_arguments(ap: argparse.ArgumentParser) -> None:
    """The words of ``drishti.py lake demo-all``."""
    ap.add_argument("--endur-dir", type=Path, help="a folder of your ENDUR files by the load rules: trade_endur.YYYY-MM-DD.jsonl (or "
                                                       ".jsonl.gz, .jsonl.zip) one per business date, or tars of trade_endur/YYYY-MM-DD/ folders")
    ap.add_argument("--source-dir", type=Path, help="the same for the system --system names (the same as --endur-dir with --system endur)")
    ap.add_argument("--system", default="endur", choices=("endur", "calypso", "murex"),
                    help="whose files --source-dir holds: they go into trading/trade_<system> through connector trade-<system> (default endur)")
    ap.add_argument("--files-only", action="store_true",
                    help="load only your files into their system's table; every other table of the lake stays as it is (no lake demo)")
    ap.add_argument("--only", help="rebuild only these datasets of the test data (lake demo --only: folders such as trades/endur, "
                                   "trades/calypso, core/counterparty, or a pack name); the other tables stay as they are")
    ap.add_argument("--as-of", help="the last business date of the lakes (default: your newest ENDUR file's date, else today)")
    ap.add_argument("--lake", type=Path, help="the demo lake's root, what the server reads "
                    "(default data/delta/demo: config/lakes/demo.yaml; a demo lake built directly in data/delta is moved there once)")
    ap.add_argument("--connectors-dir", type=Path, help="the connector files' folder (default: as lake demo, config/connectors)")
    ap.add_argument("--keep-synthetic-endur", "--keep-synthetic", dest="keep_synthetic_endur", action="store_true",
                    help="add your files beside the system's synthetic trades instead of replacing them")
    ap.add_argument("--server", help="the server that reads this lake: told once at the end, one data-load signal per table (its newest "
                                     "date), not per table and day. Default: no server is told; restart yours, or let it pick the "
                                     "tables up at its next refresh")
    ap.add_argument("--token-file", type=Path, help="with --server: the API token (loads:write) for the signals (default: DRISHTI_TOKEN)")
    ap.add_argument("--store", action="append", metavar="SYSTEM=delta|iceberg",
                    help="where a source system's trades are stored: endur=delta, calypso=iceberg, all=iceberg (repeatable; all first, then "
                         "each system over it); risk=iceberg puts every table of the risk domain in Iceberg ("
                         "risk-store.yaml switched; risk=delta back). Default: Delta everywhere on a full build; a partial build (--only, "
                         "--files-only) keeps the store each system it does not name has. The connector file trade-<system>.yaml is switched to match")
    ap.add_argument("--dry-run", action="store_true", help="say every step, change nothing (and print the names mapping)")
    ap.add_argument("--names", type=Path, default=ROOT / "config" / "demo" / "names.yaml",
                    help="the bank's own names (default config/demo/names.yaml): passed to lake demo, which renames them as it loads")


def main(argv: list[str] | None = None) -> int:
    """The same through ``drishti.py lake demo-all`` (a test calls this with the words)."""
    ap = argparse.ArgumentParser(prog="drishti.py lake demo-all", description=__doc__.split("\n\n")[0],
                                 formatter_class=argparse.RawDescriptionHelpFormatter, epilog=__doc__.split("\n\n", 1)[1])
    add_arguments(ap)
    return demo_all(ap.parse_args(argv), ap)


def demo_all(a: argparse.Namespace, ap: argparse.ArgumentParser | None = None) -> int:
    if ap is None:                                    # from drishti.py: the usage errors name this command
        ap = argparse.ArgumentParser(prog="drishti.py lake demo-all")
        add_arguments(ap)
    py = sys.executable
    try:                                              # lake demo writes with the deltalake package (the console's environment has it)
        import deltalake  # noqa: F401
        import pyarrow  # noqa: F401
    except ImportError as e:
        ap.error(f"this Python ({py}) lacks {e.name}: run the script with a Python that has the libraries "
                 "(python tools/drishti.py setup checks them; you install them with the pip commands it prints), as the Windows QA guide shows")
    files: list[tuple[str, Path]] = []
    if a.endur_dir and a.source_dir:
        ap.error("give --endur-dir or --source-dir, not both")
    src = a.endur_dir or a.source_dir
    system = "endur" if a.endur_dir else a.system
    if a.files_only and not src:
        ap.error("--files-only needs --endur-dir or --source-dir")
    if a.files_only and a.only:
        ap.error("--files-only loads only your files; leave out --only")
    if src:
        folder = src.expanduser().resolve()
        if not folder.is_dir():
            ap.error(f"{'--endur-dir' if a.endur_dir else '--source-dir'} {folder} is not a folder")
        files, problems = endur_files(folder, system)
        if problems:
            ap.error(f"{folder}: {len(problems)} file{'s' if len(problems) > 1 else ''} the load rules refuse, nothing was loaded:\n  "
                     + "\n  ".join(problems))
        if not files:
            ap.error(f"no file named trade_{system}.YYYY-MM-DD.jsonl (or .jsonl.gz, .jsonl.zip; or a tar of trade_{system}/YYYY-MM-DD/ "
                     f"folders) in {folder}")
    if a.token_file and not a.server:
        ap.error("--token-file goes with --server")
    token = None
    if a.server:
        token = (a.token_file.expanduser().read_text(encoding="utf-8").strip() if a.token_file else None) or os.environ.get("DRISHTI_TOKEN")
    as_of = a.as_of or (files[-1][0] if files else "today")
    lake = (a.lake.expanduser() if a.lake else Path(stores.lakeconfig.root("demo"))).resolve()   # unset: config/lakes/demo.yaml's root
    try:                                              # the arguments are checked first: a wrong --store is refused whatever the lake holds
        systems, domains = stores.split_domains(a.store)
        named = stores.parse(systems)
    except ValueError as e:
        ap.error(str(e))
    older = stores.older_layout(lake)
    if older:
        print("build_demo_lakes: " + stores.older_layout_words(lake, older), file=sys.stderr)
        return 1
    if not a.files_only and not a.only:                     # a full build: every domain in Delta unless named (as the systems)
        for d in stores.DOMAIN_STORES:
            if d not in domains and stores.current_domain(stores.connectors_dir(a.connectors_dir), d) == "iceberg":
                domains[d] = "delta"
    plan = StorePlan(a, named, lake, system if files else None)
    if plan.problem:
        ap.error(plan.problem)
    if plan.added:
        a.only = ",".join([x for x in (a.only or "").split(",") if x.strip()] + plan.added)
        print(f"  --store moves {', '.join(x.split('/')[1].upper() for x in plan.added)} to another store: rebuilt too (--only {a.only})")
    t0 = time.time()
    outcomes: list[str] = []                             # what each step's signals came to (QA4-06): the closing line says it

    if a.files_only:
        print(f"1/3 the demo lakes: kept as they are (--files-only)")
    else:
        what = f"only {a.only}" if a.only else "every dataset"
        print(f"1/3 the demo lakes: {what}, every business day, ending {as_of} → {lake}")
        # lake demo would otherwise tell a running server of every table and date (66 tables x 60 days = 3,960 signals), each making it
        # read the data again (QA 2026-10-20, QA3A-01/05): no server is told unless --server names one, and then once per table
        cmd = [py, str(DRISHTI), "lake", "demo", "--as-of", as_of, "--lake", str(lake)]
        cmd += ["--server", a.server, "--signal-once"] if a.server else ["--no-signal"]
        if a.server and a.token_file:
            cmd += ["--token-file", str(a.token_file.expanduser().resolve())]
        if a.only:
            cmd += ["--only", a.only]
        if a.connectors_dir:
            cmd += ["--connectors-dir", str(a.connectors_dir.expanduser().resolve())]
        cmd += ["--names", str(a.names.expanduser().resolve())]
        if a.dry_run:                                     # the mapping the step would apply
            sys.path.insert(0, str(ROOT / "tools"))
            import demonames
            print("\n".join("  " + x for x in demonames.DemoNames.load(a.names.expanduser()).lines()))
        said = server_said(run(cmd, a.dry_run, "1/3 lake demo", lake, capture=bool(a.server)))
        if a.server:
            outcomes.append(outcome(said) or ("dry" if a.dry_run else ""))
        for s in sorted(plan.rebuilt):
            if plan.target[s] == "iceberg" and not (files and s == system and not a.keep_synthetic_endur):
                plan.to_iceberg(s, lake / "trading" / f"trade_{s}", replace=True)

    if files:
        iceberg = plan.target[system] == "iceberg"
        into = plan.stage if iceberg else lake                 # Iceberg: built as Delta in a staging folder, then copied
        table = stores.table(plan.target[system], system, lake, plan.ice)
        print(f"2/3 your {system.upper()} files ({len(files)}: {files[0][0]} … {files[-1][0]}) into {table}" + (" (Iceberg)" if iceberg else ""))
        if not a.keep_synthetic_endur:
            print(f"  the synthetic {system.upper()} table is removed first: {table}")
            if not a.dry_run and table.exists():
                shutil.rmtree(table)
        if iceberg and not a.dry_run:
            shutil.rmtree(into, ignore_errors=True)
        for day, path in files:                          # each file's dates from its name (a tar's from its folders): the load rules
            run([py, str(DRISHTI), "lake", "build", "--from", str(path),
                 "--pack", str(system_pack(system)), "--connector", f"trade-{system}", "--key", "TRADE_ID",
                 "--mode", REPLACE, "--lake", "demo", "--lake-root", str(into)], a.dry_run,     # the layout: config/lakes/demo.yaml
                f"2/3 {path.name} ({day})", into / "trading" / f"trade_{system}")
        if iceberg:
            plan.to_iceberg(system, into / "trading" / f"trade_{system}", replace=False)
            if not a.dry_run:
                shutil.rmtree(into, ignore_errors=True)
                plan.tidy_stage()
    else:
        print("2/3 no --endur-dir or --source-dir: the synthetic trades stay")
    plan.finish()
    domain_lines = [move_domain(d, store, a, plan) for d, store in sorted(domains.items())]

    told = None
    if a.server and (files or plan.copied):              # your files, or trades copied into Iceberg: one signal, the trades' newest date
        told = tell(a.server, token, "trading", "trade", files[-1][0] if files else (plan.newest or as_of), a.dry_run)
        print(f"  the server: {told}")
        outcomes.append(outcome(told))
    print(f"3/3 done in {time.time() - t0:.0f} s{' (dry run: nothing changed)' if a.dry_run else ''}.")
    for line in plan.lines() + domain_lines + closing(a, system, files, outcomes):
        print(line)
    return 0


def move_domain(domain: str, store: str, a, plan: "StorePlan") -> str:
    """Every table of the domain into the store (``--store risk=iceberg``): each Delta table copied into Iceberg and removed, or, back to
    Delta, the Iceberg copies removed once the Delta tables are there; then the domain's connector file switched. The closing line."""
    lake, ice = plan.lake, plan.ice
    delta_tables = sorted(p for p in lakeconfig.locate_path(lake, domain).iterdir() if (p / "_delta_log").is_dir()) if lakeconfig.locate_path(lake, domain).is_dir() else []
    if store == "iceberg":
        if not delta_tables:
            print(f"  every {domain} table of {lakeconfig.locate(lake, domain, "")} into Iceberg ({lakeconfig.locate(ice, domain, "")})" + ("" if a.dry_run else ": none in Delta now"))
        for t in delta_tables:
            print(f"  {domain}/{t.name} into Iceberg: {t} -> {lakeconfig.locate(ice, domain, t.name)}", flush=True)
            run([sys.executable, str(STORES_PY), "--from", str(t), "--root", str(ice), "--table", t.name, "--domain", domain,
                 "--data-dir", str(plan.data), "--replace"], a.dry_run, f"{domain}/{t.name} into Iceberg", None, capture=True)
            if not a.dry_run:
                shutil.rmtree(t, ignore_errors=True)               # one store per domain: the Delta copy goes
    elif delta_tables and lakeconfig.locate_path(ice, domain).is_dir():
        print(f"  the {domain} domain is in Delta now: its Iceberg tables are removed ({lakeconfig.locate(ice, domain, "")})")
        if not a.dry_run:
            shutil.rmtree(lakeconfig.locate_path(ice, domain))
    said = stores.switch_domain(plan.folder, domain, store, lake, ice, plan.data, a.dry_run)
    return f"  {domain.capitalize()} domain: {store} {lakeconfig.locate(ice if store == 'iceberg' else lake, domain, '')}; {said}"


class StorePlan:
    """Where each source system's trades go in this run (``--store``), what is rebuilt, and the switch of the connector files."""

    def __init__(self, a, named: dict[str, str], lake: Path, files_system: str | None):
        import demo
        self.a, self.lake, self.dry = a, lake, a.dry_run
        self.data = demo.demo_data_dir(argparse.Namespace(data_dir=None), lake)
        self.ice = stores.iceberg_root(lake)
        self.stage = self.data / "build" / "iceberg-stage"
        self.folder = stores.connectors_dir(a.connectors_dir)
        self.now = stores.current(self.folder)
        self.copied: list[str] = []
        self.newest: str | None = None
        self.notes: list[str] = []
        self.problem, self.added = "", []
        only = [x.strip() for x in (a.only or "").split(",") if x.strip()]
        full = not a.files_only and not only
        if a.files_only:
            self.rebuilt = {files_system} if files_system else set()
        elif full:
            self.rebuilt = set(stores.SYSTEMS)
        else:
            self.rebuilt = {s for s in stores.SYSTEMS if any(f"trades/{s}".startswith(x) or x == "trading" for x in only)}
        self.target = {s: named.get(s) or ("delta" if full else self.now[s]) for s in stores.SYSTEMS}
        for s in stores.SYSTEMS:
            if self.target[s] == self.now[s] or (s in self.rebuilt and not (a.files_only and a.keep_synthetic_endur)):
                continue
            if a.files_only:
                keep = "with --keep-synthetic " if s in self.rebuilt else ""
                self.problem = (f"--store {s}={self.target[s]}: {s.upper()}'s trades are in {self.now[s]} now and --files-only {keep}does not "
                                f"rebuild them: move them first (--only trades/{s} --store {s}={self.target[s]}), then load your files")
                return
            self.added.append(f"trades/{s}")
            self.rebuilt.add(s)

    def to_iceberg(self, s: str, delta_table: Path, replace: bool) -> None:
        """Copies a system's Delta table into Iceberg (a heartbeat while it runs), then removes the Delta table."""
        print(f"  {s.upper()} into Iceberg: {delta_table} → {stores.table('iceberg', s, self.lake, self.ice)}", flush=True)
        cmd = [sys.executable, str(STORES_PY), "--from", str(delta_table), "--root", str(self.ice), "--table", f"trade_{s}",
               "--data-dir", str(self.data)] + (["--replace"] if replace else [])
        out = run(cmd, self.dry, f"{s.upper()} into Iceberg", None, capture=True)   # the loader says its own progress
        m = re.search(r"newest business date (\d{4}-\d{2}-\d{2})", out)
        if m and (self.newest is None or m.group(1) > self.newest):
            self.newest = m.group(1)
        self.copied.append(s)
        if not self.dry and delta_table.is_relative_to(self.lake):
            shutil.rmtree(delta_table, ignore_errors=True)        # one store per system: the Delta copy goes

    def tidy_stage(self) -> None:
        for p in (self.stage, self.stage.parent):
            try:
                p.rmdir()
            except OSError:
                pass

    def finish(self) -> None:
        """Each rebuilt system's table in the other store removed, and the connector files switched to the store each system uses."""
        for s in sorted(self.rebuilt):
            gone = "delta" if self.target[s] == "iceberg" else "iceberg"
            other = stores.table(gone, s, self.lake, self.ice)
            if other.exists():
                print(f"  {s.upper()} is in {self.target[s]} now: its {gone} table is removed ({other})")
                if not self.dry:
                    shutil.rmtree(other)
        self.notes = [stores.switch(self.folder, s, self.target[s], self.lake, self.ice, self.data, self.dry) for s in stores.SYSTEMS]

    def lines(self) -> list[str]:
        """The closing lines on storage: which store each system uses, and its connector file."""
        out = ["  Stores (each source system's trades):"]
        for s in stores.SYSTEMS:
            out.append(f"    {s.upper():8} {self.target[s]:8} {stores.table(self.target[s], s, self.lake, self.ice)}")
        out += ["  Connector files:"] + [f"    {n}" for n in self.notes]
        if any(self.target[s] != self.now[s] for s in stores.SYSTEMS) and not self.dry:
            out.append("  A running server restarts the switched connectors by itself (live reload); its pages then read the new stores.")
        return out


def closing(a, system: str, files: list[tuple[str, Path]], outcomes: list[str] | None = None) -> list[str]:
    """What to do next, for the run that was made (QA3A-08): the system loaded, what came of telling the server (QA4-06: it said "was told"
    when nothing listened or every signal was refused), and ids that exist."""
    out = []
    got = [o for o in (outcomes or []) if o]
    if a.server and got and all(o == "dry" for o in got):
        out.append(f"  The server at {a.server} would be told once per table it reads (dry run: nothing was sent).")
    elif a.server and got and all(o == "told" for o in got):
        out.append(f"  The server at {a.server} was told once per table it reads (see the lines above); it reads the new data now.")
    elif a.server and got and all(o == "none" for o in got):
        out.append(f"  The server at {a.server} was not told: nothing answered there. Start it (it clears its stored BI columns at start, from the")
        out.append("  stamp left above) or check --server; a running server picks the new tables up by itself at its next refresh.")
    elif a.server and got and all(o == "busy" for o in got):
        out.append(f"  The server at {a.server} did not answer the signals in time (see the lines above): it is busy, and re-reads a rebuilt")
        out.append("  table by itself; restart it to be sure it reads all the new data.")
    elif a.server and got and all(o in ("refused", "none") for o in got):
        out.append(f"  The server at {a.server} was not told: it refused the signals (see the lines above). Give a token with loads:write")
        out.append("  (--token-file or DRISHTI_TOKEN) and run again, or restart the server; a running server also re-reads a rebuilt table by itself.")
    elif a.server and got:
        out.append(f"  The server at {a.server} was told of only some tables (see the lines above): restart it to be sure it reads all the")
        out.append("  new data; a running server also re-reads a rebuilt table by itself.")
    elif a.server:
        out.append(f"  The server at {a.server}: see the lines above for what it was told; restart it to be sure it reads the new data.")
    elif a.files_only:
        out.append("  A running server reads the replaced table by itself within about 10 s (its refresh-seconds): no restart is needed.")
    else:
        out.append(f"  Next: start the server (Drishti: run server (demo), or {_procs.command('start', 'all', '--demo')}) and the console.")
        out.append("  A server already running picks the new tables up by itself at its next refresh; restart it to be sure, or pass --server next time.")
    trade = (first_trade(files[-1][1]) if files else None) or SAMPLE_TRADE.get(system, SAMPLE_TRADE["endur"])
    if a.files_only:
        out.append(f"  Then try:  TRD {trade} 60  ·  TRD {trade} 60 DIFF  ({system.upper()} trades, from your files)")
    else:
        out.append(f"  Then try:  TRD {trade} 60  ·  TRD {trade} 60 DIFF  ·  EQ EQ-CSCA 3M  ·  CPTY CP-NORTHPLAINS 30")
    return out
