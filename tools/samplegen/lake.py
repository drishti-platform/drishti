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

"""Writes a pack's sample history as dated loader rows (JSON Lines), then loads them into Delta Lake tables for the server's Delta
connector: one table per kind, partitioned by business date, with a history of business days. Past dates vary the documents'
market-sensitive numbers with a deterministic random walk, so moving the date in the console changes what you see. Generating and
loading are separate steps (docs/guides/DATA_GUIDE.md): this writes JSONL; tools/samplegen/load_rows.py loads it.

    python tools/samplegen/lake.py \\
        --samples examples/packs/finance/samples --root data/delta/demo --domain finance --days 10 [--as-of 2026-09-30] [--rows DIR] [--no-load]

Rows (--rows DIR, default <root>/../build/lake-rows), by the load rules (docs/guides/DATA_LAKE_GUIDE.md: a file is one table and
one date, a tar holds several): <name>-history.tar, every business date of every kind as <table>/<YYYY-MM-DD>/rows.jsonl, and
<name>-restated.tar, the newest date's correction of one document per kind, which the loader writes as a second commit so time
travel ("as known at") has something to show. --no-load stops after the rows. A row:
{"domain", "kind", "table", "id", "date", "doc"} (doc: the document as JSON text, with its businessDate; date: its folder's date).

Layout (what the connector reads):  <root>/<domain>/<kind>/_delta_log/…
                                    <root>/<domain>/<kind>/business_date=YYYY-MM-DD/part-….parquet
Delta rows: id STRING, doc STRING (the JSON document), business_date DATE (the partition), plus the columns of the kind's
layout when a pack declares one for the domain (samplegen/layout.py: promoted paths, sorted by id, large files).
Build-time tooling only: the console never reads the lake.
"""
from __future__ import annotations

import argparse
import copy
import hashlib
import json
import math
import pathlib
import random
import sys
from datetime import date, timedelta

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent.parent))
from samplegen.dates import Calendar  # noqa: E402
from samplegen.layout import Layout  # noqa: E402
from samplegen import load_rows  # noqa: E402  (the loader: JSONL rows into Delta)
sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent.parent / "packgen" / "common"))
import packsamples  # noqa: E402  (samples/<kind>.jsonl or samples/<kind>/<id>.json)

VARY = {"MTM", "NET_MTM", "DV01", "PV", "NPV", "SPOT", "LAST_PRICE", "PRICE", "LEVEL", "MID",
        "UTILISATION", "USED", "COLLATERAL_POSTED", "CVA", "FIXING", "RATE", "ZERO_RATE",
        # the retired example packs still write the short names (exposure peaks among them; the domain application's packs store none since 2.9.0)
        "mtm", "netMtm", "dv01", "pv", "npv", "eePeak", "pfe95Peak", "pfePeak", "spot", "lastPrice", "price", "level", "mid",
        "utilisation", "used", "collateralPosted", "cva", "fixing", "rate", "zeroRate"}


def walk(doc, key: str, steps: int, rnd: random.Random):
    """A copy of doc with the varying numbers moved back `steps` business days."""
    out = copy.deepcopy(doc)

    def visit(node):
        if isinstance(node, dict):
            for k, v in node.items():
                if isinstance(v, (int, float)) and not isinstance(v, bool) and k in VARY and v != 0:
                    # math.fsum, not sum(): the built-in sum of floats differs at the last bit between Python versions, and
                    # round(nv, 6) of a large amount shows it (QA-OPEN-01)
                    drift = math.fsum(rnd.gauss(0, 0.012) for _ in range(steps))
                    nv = v * (1 + drift) if abs(v) > 1 else v + drift * 0.01 * max(abs(v), 0.01)
                    node[k] = round(nv) if isinstance(v, int) else round(nv, 6)
                else:
                    visit(v)
        elif isinstance(node, list):
            for x in node:
                visit(x)

    visit(out)
    return out


def business_days(end: date, n: int, cal: Calendar) -> list[date]:
    out, d = [], end
    while len(out) < n:
        if cal.is_business_day(d):
            out.append(d)
        d -= timedelta(days=1)
    return sorted(out)


def history_rows(kinds: dict[str, dict[str, dict]], end: date, days: int, cal: Calendar):
    """(kind, id, business_date, json) for `days` business days ending at `end`: past dates walk the market-sensitive
    numbers back deterministically. The same history goes to every store (Delta Lake, PostgreSQL, Aerospike)."""
    dates = business_days(end, days, cal)
    for kind, docs in sorted(kinds.items()):
        for i, d in enumerate(dates):
            steps = len(dates) - 1 - i
            for id_, doc in docs.items():
                rnd = random.Random(int(hashlib.sha256(f"{kind}/{id_}".encode()).hexdigest()[:12], 16))
                body = walk(doc, id_, steps, rnd) if steps else copy.deepcopy(doc)
                body.pop("_meta", None)
                body["businessDate"] = d.isoformat()
                yield kind, id_, d, json.dumps(body, ensure_ascii=False)


def restatement(docs: dict[str, dict], end: date) -> tuple[str, str]:
    """The correction the lake records for the newest date, after the fact: (id, document JSON). The lake writes it
    as a second commit (so "known at" time travel has something to show); stores without versions load it directly,
    so every store ends in the same state."""
    first = next(iter(docs))
    fixed = copy.deepcopy(docs[first])
    fixed.pop("_meta", None)
    fixed["businessDate"] = end.isoformat()
    fixed["restated"] = {"reason": "End-of-day correction", "version": 2}
    return first, json.dumps(fixed, ensure_ascii=False)


def final_rows(kinds: dict[str, dict[str, dict]], end: date, days: int, cal: Calendar):
    """history_rows with the newest date's restatement applied: the latest knowledge, for stores without versions."""
    fixes = {kind: restatement(docs, end) for kind, docs in kinds.items() if docs}
    for kind, id_, d, body in history_rows(kinds, end, days, cal):
        fix = fixes.get(kind)
        yield kind, id_, d, fix[1] if fix and d == end and id_ == fix[0] else body


def write_rows(out: pathlib.Path, name: str, tables, end: date, days: int, cal: Calendar) -> tuple[pathlib.Path, pathlib.Path, int]:
    """Writes out/<name>-history.tar (history_rows of every table) and out/<name>-restated.tar (each table's restatement of its newest
    date), tars of <table>/<YYYY-MM-DD>/rows.jsonl (the load rules: tools/lake/feedfiles.py). tables: (domain, table, kind,
    {id: document}) in load order; the table name seeds the walk, so a kind split into tables (trade_endur ...) walks as its tables. A
    table name is a tar's folder: two domains with a table of one name are refused. Returns (history tar, restated tar, history rows)."""
    sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent.parent / "lake"))
    import feedfiles
    out.mkdir(parents=True, exist_ok=True)
    hist: dict[str, dict[str, list[str]]] = {}
    fixes: dict[str, dict[str, list[str]]] = {}
    owner: dict[str, str] = {}
    n = 0
    for domain, table, kind, docs in tables:
        if not docs:
            continue
        if owner.setdefault(table.lower(), domain) != domain:
            raise SystemExit(f"write_rows: table {table} in domains {owner[table.lower()]} and {domain}: a tar's folder names one table")
        for _, id_, d, body in history_rows({table: docs}, end, days, cal):
            hist.setdefault(table, {}).setdefault(d.isoformat(), []).append(
                json.dumps({"domain": domain, "kind": kind, "table": table, "id": id_, "date": d.isoformat(), "doc": body}, ensure_ascii=False))
            n += 1
        first, fixed = restatement(docs, end)
        fixes.setdefault(table, {}).setdefault(end.isoformat(), []).append(
            json.dumps({"domain": domain, "kind": kind, "table": table, "id": first, "date": end.isoformat(), "doc": fixed}, ensure_ascii=False))
    history, restated = out / feedfiles.tar_name(f"{name}-history"), out / feedfiles.tar_name(f"{name}-restated")
    feedfiles.rows_tar(history, hist)
    feedfiles.rows_tar(restated, fixes)
    return history, restated, n


def rows_dir(root: pathlib.Path) -> pathlib.Path:
    """Where the lake's loader rows go by default: <data>/build/lake-rows (data/delta/demo or data/delta -> data/build/lake-rows)."""
    root = root.resolve()
    data = root.parent.parent if root.parent.name == "delta" and root.name != "delta" else root.parent
    return data / "build" / "lake-rows"


def write_tables(out: pathlib.Path, kinds: dict[str, dict[str, dict]], end: date, days: int, cal: Calendar,
                 layouts: dict[str, Layout] | None = None, rows: pathlib.Path | None = None) -> int:
    """One Delta table per kind under `out` (out is <root>/<domain>): the kinds' history written as JSONL rows (write_rows, in
    `rows` or a temporary folder), then loaded (load_rows.load), the newest date's restatement as a second commit. A kind with a
    layout in `layouts` is written in it (none: every kind plain). Returns the number of rows written."""
    import tempfile

    tables = [(out.name, kind, kind, docs) for kind, docs in sorted(kinds.items())]
    with tempfile.TemporaryDirectory() as tmp:
        history, restated, _ = write_rows(rows or pathlib.Path(tmp), out.name, tables, end, days, cal)
        return load_rows.load([history], out.parent, [restated], layouts or {})


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--samples", required=True)
    ap.add_argument("--root", default=(__import__("os").environ.get("DRISHTI_DATA_DIR") or str(__import__("pathlib").Path(__file__).resolve().parents[2] / "data")) + "/delta")
    ap.add_argument("--domain", required=True)
    ap.add_argument("--days", type=int, default=10)
    ap.add_argument("--as-of", default=None)
    ap.add_argument("--calendar", default="USNY")
    ap.add_argument("--rows", default=None, help="where the JSONL rows go (default <root>/../build/lake-rows)")
    ap.add_argument("--no-load", action="store_true", help="write the JSONL rows only")
    a = ap.parse_args()
    cal = Calendar.of(*a.calendar.split("+"))
    end = date.fromisoformat(a.as_of) if a.as_of else date.today()
    while not cal.is_business_day(end):
        end -= timedelta(days=1)
    root = pathlib.Path(a.root)
    kinds = packsamples.read(pathlib.Path(a.samples))
    tables = [(a.domain, kind, kind, docs) for kind, docs in sorted(kinds.items())]
    history, restated, n = write_rows(pathlib.Path(a.rows) if a.rows else rows_dir(root), a.domain, tables, end, a.days, cal)
    print(f"rows: {n} in {history} (restatements in {restated.name})")
    if not a.no_load:
        total = load_rows.load([history], root, [restated])
        print(f"{total} rows ({a.calendar})")


if __name__ == "__main__":
    __import__("sys").path.append(str(__import__("pathlib").Path(__file__).resolve().parents[1])); import javacmd; javacmd.use_drishti_tmp()   # the temp folder is Drishti's, never /tmp
    main()
