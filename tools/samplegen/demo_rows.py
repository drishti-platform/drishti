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

"""The demo data of the INSTALLED modules as loader rows: the one source ``drishti.py data load`` loads into every store. No application
is named here; what is loaded is what the installed modules bring:

* **stock data**: each installed pack's own samples (``<pack>/samples/<kind>.jsonl``), written as a history of business days
  (samplegen/lake.py: past days walk the market-sensitive numbers back deterministically), one table a kind under the pack's domain;
* **a module's own generator**: a module that holds ``<module>/data/demo/rows.py`` is asked for its rows (``rows.py --out DIR --days N
  --as-of YYYY-MM-DD [--trades N]``: it writes one or more ``*.tar`` of ``<table>/<YYYY-MM-DD>/`` folders under DIR, the last day being
  ``--as-of``, a business day). It runs with ``DRISHTI_FRAMEWORK`` set to the folder of this framework, so it reaches the framework's
  generators (tools/bench/schemagen.py, samplegen/layout.py) without a path of its own. A module that has none brings only its stock
  data. ``--trades N`` (a generated trade book) is for such a module alone: with none installed it is refused in words.

All the rows are written as ONE tar of ``<table>/<YYYY-MM-DD>/<member>.jsonl`` folders (docs/guides/DATA_LAKE_GUIDE.md), the form every
store's loader reads.

    python tools/samplegen/demo_rows.py --out data/build/loader-rows/demo.tar [--days 10] [--trades N] [--as-of YYYY-MM-DD] [--columns]

``--columns`` adds each row's promoted columns (the stores that keep them beside the document)."""
from __future__ import annotations

import argparse
import json
import os
import subprocess
import sys
import tarfile
import tempfile
from datetime import date, timedelta
from pathlib import Path

HERE = Path(__file__).resolve().parent
TOOLS = HERE.parent
for p in (TOOLS, TOOLS / "lake", TOOLS / "packgen" / "common"):
    if str(p) not in sys.path:
        sys.path.insert(0, str(p))

HOOK = Path("data") / "demo" / "rows.py"               # a module's own demo-rows generator, if it brings one


class NoRows(RuntimeError):
    """Said in words: nothing installed brings demo data, or an option no installed module serves."""


def domain_of(pack_yaml: Path) -> str | None:
    import yaml
    return (yaml.safe_load(pack_yaml.read_text(encoding="utf-8")) or {}).get("domain")


def stock_packs(packs) -> list[tuple[str, str, Path]]:
    """(pack, domain, samples folder) of every pack that has samples; ``packs`` are resolver Pack objects (name, folder, manifest)."""
    out = []
    for p in packs:
        samples = Path(p.folder) / "samples"
        domain = domain_of(Path(p.manifest)) if samples.is_dir() else None
        if domain:
            out.append((p.name, domain, samples))
    return out


def hooks(modules) -> list[tuple[str, Path]]:
    """(module id, rows.py) of every module that is on and brings its own generator."""
    return [(m.id, Path(m.folder) / HOOK) for m in modules if m.on and m.folder and (Path(m.folder) / HOOK).is_file()]


def business_end(as_of: str | None) -> date:
    from samplegen.dates import Calendar
    cal = Calendar.of("USNY")
    end = date.fromisoformat(as_of) if as_of else date.today()
    while not cal.is_business_day(end):
        end -= timedelta(days=1)
    return end


def stock_rows(stock, days: int, end: date, columns: bool = False) -> dict[str, dict[str, list[str]]]:
    """{table: {date: [row line]}} of the stock packs' samples: a table a kind, a table name used by two domains refused."""
    import packsamples
    from samplegen.dates import Calendar
    from samplegen.lake import history_rows
    cal = Calendar.of("USNY")
    owner: dict[str, str] = {}
    by_table: dict[str, dict[str, list[str]]] = {}
    for pack, domain, samples in stock:
        layouts = {}
        if columns:
            from samplegen.layout import layouts_for_domain, promote
            layouts = layouts_for_domain(domain)
        for kind, docs in sorted(packsamples.read(samples).items()):
            if not docs:
                continue
            if owner.setdefault(kind, domain) != domain:
                raise NoRows(f"the kind {kind} has samples in domains {owner[kind]} and {domain}: a tar's folder names one table")
            for _, id_, d, body in history_rows({kind: docs}, end, days, cal):
                row = {"domain": domain, "kind": kind, "table": kind, "id": id_, "date": d.isoformat(), "doc": body}
                lay = layouts.get(kind)
                if lay:
                    names = dict(zip(lay.names, lay.columns))
                    row["columns"] = {names[k]: v for k, v in promote(json.loads(body), lay).items()}
                by_table.setdefault(kind, {}).setdefault(d.isoformat(), []).append(json.dumps(row, ensure_ascii=False))
    return by_table


def merge_tars(out: Path, parts: list[Path]) -> int:
    """One tar of every member of ``parts`` (a name two tars share is renamed ``<stem>-<n>``); the members, the same bytes. Returns their count."""
    seen: set[str] = set()
    n = 0
    with tarfile.open(out, "w", format=tarfile.USTAR_FORMAT) as dst:
        for part in parts:
            with tarfile.open(part) as src:
                for m in sorted(src.getmembers(), key=lambda x: x.name):
                    if not m.isfile():
                        continue
                    name = m.name
                    k = 1
                    while name in seen:
                        stem, dot, ext = m.name.rpartition(".")
                        name = f"{stem}-{k}{dot}{ext}"
                        k += 1
                    seen.add(name)
                    info = tarfile.TarInfo(name)
                    info.size, info.mtime, info.mode = m.size, 0, 0o644
                    dst.addfile(info, src.extractfile(m))
                    n += 1
    return n


def build(out: Path, packs, modules, *, days: int = 10, trades: int = 0, end: date | None = None, columns: bool = False,
          python: str | None = None, say=print) -> int:
    """Writes the one tar ``out`` from the installed packs and modules; returns its member count. NoRows when there is nothing to write
    or ``trades`` is asked and no installed module serves it."""
    end = end or business_end(None)
    brought = hooks(modules)
    if trades and not brought:
        raise NoRows("--trades needs an installed module that brings a trade generator (<module>/data/demo/rows.py); none is installed")
    stock = stock_rows(stock_packs(packs), days, end, columns)
    out.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=out.parent) as tmp:
        parts: list[Path] = []
        if stock:
            from feedfiles import rows_tar
            parts.append(rows_tar(Path(tmp) / "stock.tar", stock))
        for mid, script in brought:
            d = Path(tmp) / f"module-{mid}"
            d.mkdir()
            cmd = [python or sys.executable, str(script), "--out", str(d), "--days", str(days), "--as-of", end.isoformat()] \
                + (["--trades", str(trades)] if trades else [])
            say(f"demo rows: module {mid}: {script.name}")
            env = {**os.environ, "DRISHTI_FRAMEWORK": str(TOOLS.parent)}      # the one place a module's generator learns where the framework is
            if subprocess.run(cmd, cwd=str(Path(script).parent), env=env).returncode != 0:
                raise NoRows(f"the demo-rows generator of module {mid} failed (see above)")
            parts += sorted(d.glob("*.tar"))
        if not parts:
            raise NoRows("no installed module brings demo data (no pack has samples and no module has data/demo/rows.py)")
        return merge_tars(out, parts)


def main(argv=None) -> int:
    ap = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    ap.add_argument("--out", required=True, help="the tar to write (<name>.tar)")
    ap.add_argument("--days", type=int, default=10)
    ap.add_argument("--trades", type=int, default=0)
    ap.add_argument("--as-of", default=None)
    ap.add_argument("--columns", action="store_true")
    a = ap.parse_args(argv)
    import resolved
    try:
        res = resolved.current()
        n = build(Path(a.out), res.packs.all(), res.modules_on(), days=a.days, trades=a.trades, end=business_end(a.as_of), columns=a.columns)
    except (NoRows, resolved.Unbuilt) as e:
        print(f"demo rows: {e}", file=sys.stderr)
        return 1
    print(f"demo rows: {n} files in {a.out}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
