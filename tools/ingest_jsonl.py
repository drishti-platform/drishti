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

"""Load JSON Lines files into the Delta lake the Delta connector reads (business_date partitions, the layout the
pack declares), so a running server picks them up within its refresh interval.

    python tools/ingest_jsonl.py \\
        --from your-folder/ --pack config/packs/my-bank --lake /var/lib/drishti/delta

Input: --from is a folder (its *.jsonl; -r for subfolders) or one .jsonl file, repeatable; a line is a plain JSON document or the loader envelope
{"kind", "id", "doc"} (doc an object or JSON text, unwrapped). The kind is the file stem unless the envelope says one.

What is written where: <lake>/<domain>/<kind>/ with columns id, doc, business_date and the promoted columns of the layout. A pack's
child kinds (its `ingest:` block's `child-of` entries, tools/packgen/childkinds.py) are written beside their parent: each parent's array
(LEGS) as rows of the child kind (trade-leg), one per element, with its own id and the parent's id, under the parent's business date.
With --pack the domain, the layout (settings.layout.<kind>.columns/sort-by/file-rows/row-group-rows) come from the pack's
Delta connector, and the id field from its `ingest:` block ({kind: {key: FIELD, date: FIELD}}, written by
tools/packgen/pack_from_jsonl.py). Without --pack give --domain and per-kind --key (FIELD or kind=FIELD,...; dotted paths); the layout
is then the bare id, doc, business_date columns plus --columns.

The business date of a file, by the load rules (docs/guides/DATA_LAKE_GUIDE.md): --as-of, else its .ready file's business-date,
else the date in its name (trade.2026-11-03.jsonl), else the business today. Every row of the file goes under it. A date field
(--date FIELD or kind=FIELD,..., or the pack's ingest date) is optional: it only names the field whose rows that say another date are
counted, as lake build does; it never chooses the date.

--store iceberg --lake DIR writes Apache Iceberg tables instead of Delta ones, the same rows and columns (the id, doc, business_date and the
promoted columns of the layout), parent and child kinds alike, by Drishti's Iceberg loader in the server's exec jar (or LAKE_CLASSPATH;
--iceberg-set KEY=VALUE for its settings): --mode append (the default) adds the rows, replace-date replaces each business date of the input.

--store files --root DIR writes the File connector's layout instead (no Delta dependencies): <DIR>/<domain>/<date>/<kind>.jsonl,
one loader row per line ({"domain","kind","id","date","doc"}); overwrite-dates rewrites only the date files present, append adds lines.
Serve it with DRISHTI_FILES_ROOT=DIR (a pack declares plugin: file).

--mode replace-date replaces only the business dates present in the input, so a re-run is idempotent and other
dates are kept; append (default) adds the rows (a re-run duplicates them); replace rewrites the whole table. --dry-run prints the
counts and writes nothing. --batch-rows N writes at most N rows of a date per commit.
Documents without an id and lines that are not JSON are counted and reported (file:line), never written.
"""
from __future__ import annotations

import argparse
import json
import pathlib
import sys
from datetime import date, timedelta

HERE = pathlib.Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
sys.path.insert(0, str(HERE / "samplegen"))
import sutragen as SG  # noqa: E402  (reading, dotted paths, scalar option parsing)
sys.path.insert(0, str(HERE / "lake"))
import feedroute  # noqa: E402  (a file's .ready file)
import lakeconfig  # noqa: E402  (the one join of lake/domain/table: locate)
sys.path.insert(0, str(HERE / "packgen"))
import childkinds as CK  # noqa: E402  (a parent's array of objects as rows of its child kind: the one explode, shared with pack new)
import lakewheel  # noqa: F401  (the drishti-lake wheel on the path: tools/lake/lakewheel.py)
from drishti_lake import filedate  # noqa: E402  (the table and business date in a file's name, the Java loader's FileDates)

MODES = ("replace-date", "overwrite-dates", "append")      # replace-date is the word; overwrite-dates is the old word for it (refused from the release ReleaseNames.java names)


def _mode(word: str) -> str:
    """A load mode: replace (the whole table) is not one on any store. replace-date is returned as this tool's own word for it, overwrite-dates."""
    if word not in MODES:
        raise argparse.ArgumentTypeError(f"--mode {word} is not a load mode: use replace-date, append or overwrite-partitions (this tool writes the first two)"
                                         if word == "replace" else f"invalid mode {word!r}: use one of {', '.join(MODES)}")
    return "overwrite-dates" if word == "replace-date" else word


def _layout():
    """tools/samplegen/layout.py by its path, under a name of its own: another layout.py (tools/packgen/banking) may already be
    imported as "layout" in the same process (the tools tests in one pytest run)."""
    name = "drishti_samplegen_layout"
    if name not in sys.modules:
        import importlib.util
        spec = importlib.util.spec_from_file_location(name, HERE / "samplegen" / "layout.py")
        mod = importlib.util.module_from_spec(spec)
        sys.modules[name] = mod
        spec.loader.exec_module(mod)
    return sys.modules[name]


class Report:
    def __init__(self):
        self.rows: dict[tuple[str, str], int] = {}     # (kind, date) -> rows
        self.no_date: dict[str, int] = {}
        self.no_key: dict[str, int] = {}
        self.bad: list[str] = []
        self.file_dates: dict[str, date] = {}           # file -> its business date (every row of it loaded under it)
        self.date_sources: dict[str, object] = {}       # file -> filedate.Decided: where that date came from
        self.other_dates: dict[str, int] = {}           # file -> rows whose own date field said another date
        self.date_fields: dict[str, str] = {}           # file -> the date field those rows carried


def read_lines(inputs, recursive: bool, kind: str | None, report: Report, prefix: str = ""):
    """Yields (kind, doc, file) from the JSONL files; bad lines go to the report with file:line. A kind taken from a file's name is its
    table, the name's first segment (``trade.2026-11-03.jsonl`` is kind ``trade``)."""
    for k, doc, where in SG.read_records(SG.input_files(inputs, recursive), report.bad.append):
        f = _file_of(where)
        if not kind and k == _stem(f):
            n = filedate.parse(f)
            k = n.table if n.error is None and not n.tar else k
        yield prefix + (kind or k), doc, f


def _day(text) -> date | None:
    """A row's own date as this loader reads it (an ISO date, or YYYYMMDD), None when it is none."""
    if not text:
        return None
    s = str(text).strip()
    try:
        return date(int(s[:4]), int(s[4:6]), int(s[6:8])) if len(s) == 8 and s.isdigit() else date.fromisoformat(s[:10])
    except ValueError:
        return None


def _file_of(where: str) -> str:
    """The file of a ``file:line`` or ``file[n]`` place."""
    if where.endswith("]") and "[" in where:
        return where[: where.rindex("[")]
    return where.rsplit(":", 1)[0]


def _stem(f: str) -> str:
    p = pathlib.Path(f)
    return pathlib.Path(p.stem).stem if p.suffix.lower() == ".gz" else p.stem


def pack_children(pack: pathlib.Path) -> dict[str, list]:
    """parent kind -> its child kinds (childkinds.Child), from the pack's ``ingest:`` block."""
    import yaml
    m = yaml.safe_load((pack / "pack.yaml").read_text(encoding="utf-8")) or {}
    return CK.of_ingest(m.get("ingest"))


def pack_settings(pack: pathlib.Path, bare: bool = False) -> tuple[str, dict, dict, dict]:
    """(domain, {kind: Layout}, {kind: key}, {kind: date}) from a pack folder's pack.yaml; ``bare`` (the files store): a pack without a
    connector (a module's pack: the site binds it) gives its keys and dates, its name as the domain."""
    import yaml
    L = _layout()  # delta only
    import packlake                                   # tools/packlake.py: a lake-form template read with the pack's lake: entries
    m = packlake.view(yaml.safe_load((pack / "pack.yaml").read_text(encoding="utf-8")) or {})
    defs = m.get("connectors") if isinstance(m.get("connectors"), dict) else {}   # a pack names its connectors and suggests them as templates
    conns = [c for c in defs.values() if c.get("plugin") in ("delta", "lake", "file")]
    if not conns and bare:
        conns = [{"plugin": "file", "settings": {}}]
    if not conns:
        raise SystemExit(f"ingest_jsonl: {pack}/pack.yaml declares no delta or file connector (generate the pack with --lake or --files-root)")
    c = conns[0]
    st = c.get("settings") or {}
    layouts = {k: lay for k in (c.get("kinds") or []) if c.get("plugin") in ("delta", "lake") and (lay := L.Layout.from_settings(st, k)) is not None}
    ing = m.get("ingest") or {}
    keys = {k: v.get("key", "id") for k, v in ing.items()}
    dates = {k: v["date"] for k, v in ing.items() if v.get("date")}
    dates.update({k: SNAPSHOT for k, v in ing.items() if v.get("snapshot") is True and not v.get("date")})
    return st.get("domain") or m["pack"], layouts, keys, dates


def pack_stamp(pack: pathlib.Path) -> dict:
    """The constants the pack's first delta or file connector stamps into a row that lacks the field (its set:, site file first): the same
    as lake build's, so a SOURCE_SYSTEM is stored by every path and every store."""
    import yaml
    import packlake
    sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent / "lake"))
    import build as lakebuild
    m = packlake.view(yaml.safe_load((pack / "pack.yaml").read_text(encoding="utf-8")) or {})
    defs = m.get("connectors") if isinstance(m.get("connectors"), dict) else {}
    for name, c in defs.items():
        if c.get("plugin") in ("delta", "lake", "file"):
            return lakebuild.site_set(name, c.get("settings") or {})
    return {}


SNAPSHOT = "@snapshot"     # a kind whose documents carry no date field: nothing to count (the date is the file's, as for every kind)


def business_today() -> date:
    """Today, or the Friday before on a weekend (filedate.business_today: the one function, Python and Java)."""
    return filedate.business_today()


def collect(args, keys, dates, report: Report, children: dict | None = None) -> dict[str, dict[date, list]]:
    """kind -> business date -> [(id, doc json, doc)] for the kinds the pack knows. Each file's business date (DATA_LAKE_GUIDE.md): --as-of,
    else its .ready file's business-date, else its name's date, else the business today; a row's own date field never decides (rows
    that say another date are counted)."""
    out: dict[str, dict[date, list]] = {}
    as_of = date.fromisoformat(args.as_of) if getattr(args, "as_of", None) else None
    date_from = getattr(args, "date_from", None) or "auto"
    decided: dict[str, filedate.Decided] = {}
    for kind, doc, f in read_lines(args.src, args.recursive, args.kind, report, getattr(args, "kind_prefix", None) or ""):
        dfield = dates.get(kind)                         # optional: only the field whose differing rows are counted
        d = decided.get(f)
        if d is None:
            ready = None if as_of else feedroute.read_marker(f).get("business-date")
            d = filedate.decide(as_of or ready, filedate.of(f), date_from, None, f)
            if d.error:
                raise SystemExit(f"ingest_jsonl: {d.error} (nothing was loaded)")
            if ready is not None:
                d = filedate.Decided(d.date, "ready")
            decided[f] = d
            report.file_dates[f] = d.date
            report.date_sources[f] = d
        day = d.date
        own = _day(SG.doc_date(doc, dfield)) if dfield and dfield != SNAPSHOT else None
        if own is not None and own != day:
            report.other_dates[f] = report.other_dates.get(f, 0) + 1
            report.date_fields[f] = dfield
        stamp = getattr(args, "_stamp", None)
        if stamp and isinstance(doc, dict):               # the connector's set: constants, stored in a row that lacks the field
            lacking = {n: v for n, v in stamp.items() if n not in doc}
            if lacking:
                doc = {**doc, **lacking}
        kv = SG.get(doc, keys.get(kind, "id"))
        if kv is SG.MISSING or kv is None:
            report.no_key[kind] = report.no_key.get(kind, 0) + 1
            continue
        out.setdefault(kind, {}).setdefault(day, []).append((str(kv), _doc_json(doc), doc))
        for ch in (children or {}).get(kind, ()):          # its child kinds' rows, under the same business date
            for row in CK.explode(doc, ch):
                out.setdefault(ch.kind, {}).setdefault(day, []).append((str(row[ch.key]), _doc_json(row), row))
    return out


def _doc_json(doc) -> str:
    """The one serialisation of a document column on every store: compact, non-ASCII kept (the same text the Java loader and Iceberg write)."""
    return json.dumps(doc, ensure_ascii=False, separators=(",", ":"))


def write(lake: pathlib.Path, domain: str, data: dict[str, dict[date, list]], layouts: dict, mode: str, batch: int,
          report: Report, say=print) -> None:
    L = _layout()
    for kind in sorted(data):
        table = lakeconfig.locate(lake, domain, kind)
        lay = layouts.get(kind) or None
        by_day = data[kind]
        for day in sorted(by_day):
            rows = sorted(by_day[day], key=lambda r: r[0])
            for i in range(0, len(rows), batch):
                chunk = rows[i:i + batch]
                if mode == "append":
                    m = "append"
                else:       # overwrite-dates: the first chunk of a date replaces it (the table is created if need be)
                    m = "overwrite-partition" if i == 0 and L.table_types(table) is not None else "append"
                L.write_days(table, {day: chunk}, lay, m) if m != "overwrite-partition" else L.write_partition(table, day, chunk, lay, m)
            report.rows[(kind, day.isoformat())] = len(rows)
            say(f"  {kind} {day}: {len(rows)} rows")


def write_files(root: pathlib.Path, domain: str, data: dict, mode: str, report: Report, say=print) -> None:
    """The File connector's layout: <root>/<domain>/<date>/<kind>.jsonl, a loader row per line. Each file is written beside
    itself and moved into place, so a running server never reads half a file."""
    import os
    for kind in sorted(data):
        for day in sorted(data[kind]):
            rows = sorted(data[kind][day], key=lambda r: r[0])
            target = lakeconfig.locate_path(root, domain) / day.isoformat() / f"{kind}.jsonl"
            target.parent.mkdir(parents=True, exist_ok=True)
            tmp = target.with_name(target.name + ".tmp")
            with open(tmp, "w" if mode != "append" else "a", encoding="utf-8") as fh:
                for id_, body, _ in rows:
                    fh.write(json.dumps({"domain": domain, "kind": kind, "id": id_, "date": day.isoformat(), "doc": body}) + "\n")
            if mode == "append" and target.exists():
                with open(target, "a", encoding="utf-8") as out:
                    out.write(tmp.read_text(encoding="utf-8"))
                tmp.unlink()
            else:
                os.replace(tmp, target)
            report.rows[(kind, day.isoformat())] = len(rows)
            say(f"  {kind} {day}: {len(rows)} rows -> {target}")


def write_iceberg(lake, domain: str, data: dict, layouts: dict, args, report: Report, say=print) -> None:
    """Iceberg tables: <lake>/<domain>/<kind>, rows as the Delta tables have them, written by the one Iceberg writer (tools/lake/loaderows.py)."""
    sys.path.insert(0, str(HERE / "lake"))
    import loaderows
    import writers
    L = _layout()
    import tempfile
    for kind in sorted(data):
        lay = layouts.get(kind) or None
        by_day = {d: sorted(rows, key=lambda r: r[0]) for d, rows in data[kind].items()}

        def lines(kind=kind, lay=lay, by_day=by_day):
            for day in sorted(by_day):
                for id_, body, doc in by_day[day]:
                    cols = {k: loaderows.cell(k, v, set()) for k, v in (L.promote(doc, lay).items() if lay else []) if v is not None}
                    yield json.dumps({"domain": domain, "kind": kind, "id": id_, "date": day.isoformat(), "doc": body, "columns": cols},
                                     ensure_ascii=False, separators=(",", ":")) + "\n"
        work = pathlib.Path(tempfile.mkdtemp(prefix="drishti-iceberg-"))
        try:
            loaderows.write_lines(lake, domain, kind, lines(), sorted(d.isoformat() for d in by_day), work, getattr(args, "jar", None),
                                  getattr(args, "java", None), settings=getattr(args, "iceberg_set", None), mode=args.mode)
        except writers.WriteError as e:
            raise SystemExit(f"ingest_jsonl: {e}") from None
        finally:
            import shutil
            shutil.rmtree(work, ignore_errors=True)
        for day, rows in by_day.items():
            report.rows[(kind, day.isoformat())] = len(rows)
            say(f"  {kind} {day}: {len(rows)} rows")


def summary(report: Report, dry: bool, say=print) -> None:
    say(f"{'kind':<20}{'business date':<16}{'rows':>9}" + ("   (dry run)" if dry else ""))
    for (k, d), n in sorted(report.rows.items()):
        say(f"{k:<20}{d:<16}{n:>9}")
    say(f"total rows: {sum(report.rows.values())}")
    for label, d in (("without a business date (skipped)", report.no_date), ("without an id (skipped)", report.no_key)):
        if d:
            say(f"{sum(d.values())} document(s) {label}: " + ", ".join(f"{k}={n}" for k, n in sorted(d.items())))
    for f, d in sorted(report.date_sources.items()):                  # the same words as lake build's
        say(f"{pathlib.Path(f).name}: business date {filedate.words(d)}")
    for f, n in sorted(report.other_dates.items()):
        say(filedate.other_date_note(n, pathlib.Path(f).name, report.date_fields.get(f), report.file_dates[f]))
    for b in report.bad[:20]:
        say("bad line " + b)
    if len(report.bad) > 20:
        say(f"... and {len(report.bad) - 20} more bad lines")


def ingest(args, say=print) -> Report:
    """The whole run; returns the report (used by pack_from_jsonl and the tests)."""
    report = Report()
    layouts: dict = {}
    if not args.src:
        raise SystemExit("ingest_jsonl: give --from (a folder or .jsonl file) or --watch DIR")
    if args.mode is None:
        args.mode = "append"
    children: dict = {}
    if args.pack:
        domain, layouts, keys, dates = pack_settings(args.pack, bare=args.store == "files")
        domain = args.domain or domain
        children = pack_children(args.pack)
        args._stamp = pack_stamp(args.pack)
    else:
        L = _layout()
        if not args.domain:
            raise SystemExit("ingest_jsonl: give --pack, or --domain")
        domain = args.domain
        kd, kk = SG.parse_scalar(args.key)
        dd, dk = SG.parse_scalar(args.date)
        keys = {"*": kd or "id", **kk}
        dates = {"*": dd, **dk} if dd or dk else {}
        cols = [c for c in (args.columns or "").split(",") if c]
        if cols:
            layouts = {"*": L.Layout(columns=cols)}

    class _Lookup(dict):          # "*" is the default for any kind
        def get(self, k, d=None):
            return super().get(k, super().get("*", d))
    keys, dates, layouts = _Lookup(keys), _Lookup(dates), _Lookup(layouts)
    data = collect(args, keys, dates, report, children)
    for kind, days in data.items():
        for day, rows in days.items():
            report.rows[(kind, day.isoformat())] = len(rows)
    if args.dry_run:
        summary(report, True, say)
        return report
    report.rows.clear()
    if args.store == "files":
        if not args.root:
            raise SystemExit("ingest_jsonl: --store files needs --root")
        write_files(args.root, domain, data, args.mode, report, say)
    elif args.store == "iceberg":
        if not args.lake:
            raise SystemExit("ingest_jsonl: --store iceberg needs --lake")
        write_iceberg(args.lake, domain, data, layouts, args, report, say)
    else:
        if not args.lake:
            raise SystemExit("ingest_jsonl: --store delta needs --lake")
        write(args.lake, domain, data, layouts, args.mode, args.batch_rows, report, say)
    summary(report, False, say)
    return report


def build_parser(add_help: bool = True) -> argparse.ArgumentParser:
    p = argparse.ArgumentParser(description=__doc__.split("\n\n")[0], formatter_class=argparse.RawDescriptionHelpFormatter,
                                epilog=__doc__.split("\n\n", 1)[1], add_help=add_help)
    p.add_argument("--from", dest="src", type=pathlib.Path, action="append", help="a folder of *.jsonl or one .jsonl file; repeatable (or use --watch)")
    p.add_argument("-r", "--recursive", action="store_true")
    p.add_argument("--pack", type=pathlib.Path, help="pack folder: domain, layouts, key and date fields and child kinds come from its pack.yaml "
                                                     "(--domain names another domain)")
    p.add_argument("--domain", help="lake domain (without --pack)")
    p.add_argument("--kind", help="kind for every document (default: file stem or envelope kind)")
    p.add_argument("--kind-prefix", help="put this before every kind (as `pack new --kind-prefix` named them)")
    p.add_argument("--key", help="id field: FIELD or kind=FIELD,... (default id)")
    p.add_argument("--date", help="optional: the field the documents carry their own date in (FIELD or kind=FIELD,...); only counted when "
                                  "it differs from the file's business date, never the date they are stored under")
    p.add_argument("--columns", help="promoted columns without --pack: a,b,c")
    p.add_argument("--lake", type=pathlib.Path, help="the Delta root (DRISHTI_DELTA_ROOT) for --store delta; the Iceberg root for --store iceberg")
    p.add_argument("--store", choices=("delta", "iceberg", "files"), default="delta",
                   help="delta (default), iceberg (the same rows in Iceberg tables; needs the server's exec jar) or the File connector's layout")
    p.add_argument("--iceberg-set", action="append", metavar="KEY=VALUE", help="--store iceberg: a setting of the Iceberg loader (s3.region=..., catalog=rest, uri=...)")
    p.add_argument("--jar", help="--store iceberg: the drishti-server exec jar (default: the newest in <home>/lib)")
    p.add_argument("--java", help="--store iceberg: the java binary")
    p.add_argument("--root", type=pathlib.Path, help="the files root (DRISHTI_FILES_ROOT) for --store files")
    p.add_argument("--mode", type=_mode, help="append (the default: the documents are added), replace-date (each business date of the "
                                                 "input replaced); whole-table replace is not a load mode")
    p.add_argument("--as-of", help="YYYY-MM-DD: the business date of every document (over a file's .ready business-date and its name's date; "
                                   "without any, the business today); a document's own date field never decides (docs/guides/DATA_LAKE_GUIDE.md)")
    p.add_argument("--date-from", choices=filedate.DATE_FROM, default="auto",
                   help="auto (default): --as-of, else the file's .ready business-date, else its name's date (trade.2026-11-03.jsonl: kind trade), "
                        "else the business today; name: a file whose name carries no date is refused")
    p.add_argument("--dry-run", action="store_true")
    p.add_argument("--batch-rows", type=int, default=250_000)
    w = p.add_argument_group("watch a drop folder (see tools/ingest_watch.py)")
    w.add_argument("--watch", type=pathlib.Path, metavar="DIR", help="poll DIR for new or changed *.jsonl and ingest each once (instead of --from)")
    w.add_argument("--once", action="store_true", help="with --watch: one pass, then exit (for cron); exit 1 if a file failed or had bad lines")
    w.add_argument("--interval", type=float, default=10, help="with --watch: seconds between passes (default 10)")
    w.add_argument("--stable-seconds", type=float, default=2, help="with --watch: a file is read only once its size and mtime have not changed for this long (default 2)")
    w.add_argument("--done-dir", type=pathlib.Path, help="with --watch: move each ingested file here (default: leave it, the state file marks it)")
    w.add_argument("--state", type=pathlib.Path, help="with --watch: the state file (default <lake or files root>/.drishti-ingest-state.json)")
    return p


def ingest_watch_run(args) -> int:
    import ingest_watch
    return ingest_watch.watch(args, ingest)


def main(argv=None) -> int:
    args = build_parser().parse_args(argv)
    if args.watch:
        return ingest_watch_run(args)
    r = ingest(args)
    return 1 if r.bad else 0


if __name__ == "__main__":
    __import__("sys").path.append(str(__import__("pathlib").Path(__file__).resolve().parents[0])); import javacmd; javacmd.use_drishti_tmp()   # the temp folder is Drishti's, never /tmp
    sys.exit(main())
