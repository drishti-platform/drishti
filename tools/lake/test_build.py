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

"""lake build: streamed reading, partitions, modes, the lock, exit codes, the summary and the signal, on small synthetic books.

    python -m pytest tools/lake/test_build.py -q
"""
import gzip
import http.server
import json
import os
import pathlib
import sys
import tempfile
import threading
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import build  # noqa: E402
import jsonstream  # noqa: E402
import scan  # noqa: E402
import pytest

DATES = ["2026-10-01", "2026-10-02", "2026-10-05"]
PRODUCTS = ["Swap", "Future", "Option"]


def deal(i: int, day: str) -> dict:
    """A synthetic deal: nested legs with cash flows, a classifier, a desk, numbers and blanks."""
    return {"TRADE_ID": 100000 + i, "TRADE_DATE": day, "PRODUCT_TYPE": PRODUCTS[(i // 3) % 3], "DESK": ["RATES", "ENERGY"][i % 2],
            "NOTIONAL": 1000.0 * (i + 1), "BOOK": {"NAME": f"BK-{i % 4}"}, "COMMENT": "",
            "LEGS": [{"LEG_ID": n, "CASH_FLOWS": [{"FLOW": k, "AMOUNT": k * 1.5} for k in range(2)]} for n in range(2)]}


def book(n: int, dates=DATES) -> list[dict]:
    return [deal(i, dates[i % len(dates)]) for i in range(n)]


_STORE = None


def setUpModule():
    """The BI-store stamp a build leaves goes to a temporary folder, never the repository's data/; the lakes the tests build count as the
    server's lake (DRISHTI_DELTA_ROOT is set per test), except where a test says otherwise."""
    global _STORE
    _STORE = tempfile.TemporaryDirectory()
    os.environ["DRISHTI_ITEMS_STORE"] = _STORE.name


def tearDownModule():
    os.environ.pop("DRISHTI_ITEMS_STORE", None)
    os.environ.pop("DRISHTI_DELTA_ROOT", None)
    _STORE.cleanup()


def args(**kw):
    a = build.build_parser().parse_args([])
    a.quiet = True
    for k, v in kw.items():
        setattr(a, k, v)
    return a


def quiet(*_):
    pass


class StreamTest(unittest.TestCase):

    def test_pretty_array_read_in_tiny_windows(self):
        with tempfile.TemporaryDirectory() as tmp:
            f = Path(tmp) / "book.json"
            docs = book(40)
            f.write_text(json.dumps(docs, indent=2), encoding="utf-8")
            got = [d for d, _ in jsonstream.Reader(f, chunk=37)]
            self.assertEqual(got, docs)                     # nested arrays intact, every element once
            self.assertEqual(len(got[0]["LEGS"][1]["CASH_FLOWS"]), 2)

    def test_jsonl_gzip_bad_lines_and_non_objects(self):
        with tempfile.TemporaryDirectory() as tmp:
            f = Path(tmp) / "book.jsonl.gz"
            lines = [json.dumps(d) for d in book(5)] + ["{not json", "[1, 2]", ""]
            with gzip.open(f, "wt", encoding="utf-8") as fh:
                fh.write("\n".join(lines) + "\n")
            got = list(jsonstream.Reader(f))
            self.assertEqual(sum(isinstance(d, dict) for d, _ in got), 5)
            bad = [d for d, _ in got if isinstance(d, jsonstream.Bad)]
            self.assertEqual([b.where for b in bad], ["book.jsonl.gz:6", "book.jsonl.gz:7"])
            self.assertIn("not JSON", bad[0].reason)
            self.assertEqual(bad[1].reason, "not a JSON object")

    def test_array_with_non_object_truncated_and_single_object(self):
        with tempfile.TemporaryDirectory() as tmp:
            t = Path(tmp)
            (t / "a.json").write_text('[{"a": 1}, 42, {"a": 2}', encoding="utf-8")
            got = list(jsonstream.Reader(t / "a.json", chunk=4))
            self.assertEqual([d for d, _ in got if isinstance(d, dict)], [{"a": 1}, {"a": 2}])
            reasons = [d.reason for d, _ in got if isinstance(d, jsonstream.Bad)]
            self.assertEqual(reasons[0], "not a JSON object")
            self.assertIn("not closed", reasons[1])
            (t / "one.json").write_text(json.dumps(deal(1, DATES[0]), indent=2), encoding="utf-8")
            self.assertEqual([d for d, _ in jsonstream.Reader(t / "one.json")], [deal(1, DATES[0])])
            self.assertEqual([p.name for p in jsonstream.input_files([t])], ["a.json", "one.json"])


class BuildTest(unittest.TestCase):

    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.root = Path(self.tmp.name)
        self.lake = self.root / "lake"
        self.src = self.root / "book"
        self.put(book(300), indent=1)

    def tearDown(self):
        self.tmp.cleanup()

    def put(self, docs, indent=None):
        """The documents as one file a business date (docs/guides/DATA_LAKE_GUIDE.md: the date is the file's, never a row's):
        deal.<date>.json, a document without a date in deal.json (the business today)."""
        import re
        import shutil
        shutil.rmtree(self.src, ignore_errors=True)
        self.src.mkdir()
        days: dict = {}
        for x in docs:
            d = x.get("TRADE_DATE") if isinstance(x, dict) else None
            days.setdefault(d if isinstance(d, str) and re.match(r"^\d{4}-\d{2}-\d{2}$", d) else None, []).append(x)
        for d, xs in days.items():
            (self.src / (f"deal.{d}.json" if d else "deal.json")).write_text(json.dumps(xs, indent=indent), encoding="utf-8")

    def base(self, **kw):
        os.environ["DRISHTI_DELTA_ROOT"] = str(self.lake)          # the server reads this lake: a build leaves the stamp
        d = dict(src=[str(self.src)], lake=str(self.lake), domain="trading", kind="deal", key="TRADE_ID", date="TRADE_DATE",
                 partition_by=["PRODUCT_TYPE"], promote=["NOTIONAL,BOOK.NAME"], engine="deltalake")
        d.update(kw)
        return args(**d)

    def table(self):
        from deltalake import DeltaTable
        return DeltaTable(str(self.lake / "trading" / "deal"))

    def test_dry_run_counts_partitions_and_rejects(self):
        docs = book(30) + [{"TRADE_ID": 9, "TRADE_DATE": "soon"}, {"TRADE_DATE": DATES[0]}, {"TRADE_ID": 7}]
        self.put(docs)
        code, s = build.run(self.base(dry_run=True), quiet)
        self.assertEqual(code, build.EXIT_PARTIAL)
        self.assertEqual((s["documents"], s["accepted"], s["rejected"]), (33, 32, 1))
        today = build.filedate.business_today().isoformat()
        self.assertEqual(s["rows"], {"2026-10-01": 10, "2026-10-02": 10, "2026-10-05": 10, today: 2})
        self.assertEqual(len(s["partitions"]), 10)
        self.assertEqual(set(s["rejects"]["byReason"]), {"no id (field 'TRADE_ID' is missing or empty)"})
        self.assertFalse(self.lake.exists())               # a dry run writes nothing

    def test_write_partitions_promoted_columns_and_hive_folders(self):
        code, s = build.run(self.base(), quiet)
        self.assertEqual(code, build.EXIT_OK, s.get("error"))
        self.assertEqual(s["engine"], self.base().engine)
        t = self.table()
        self.assertEqual(t.metadata().partition_columns, ["business_date", "PRODUCT_TYPE"])
        rows = t.to_pyarrow_table().to_pylist()
        self.assertEqual(len(rows), 300)
        r = next(x for x in rows if x["id"] == "100004")
        self.assertEqual((r["PRODUCT_TYPE"], r["NOTIONAL"], r["BOOK__NAME"]), ("Future", 5000.0, "BK-0"))
        self.assertEqual(json.loads(r["doc"])["LEGS"][1]["CASH_FLOWS"][1]["AMOUNT"], 1.5)
        self.assertTrue((self.lake / "trading" / "deal" / "business_date=2026-10-01" / "PRODUCT_TYPE=Swap").is_dir())
        last = json.loads((self.lake / "_drishti-lake" / "last-run.json").read_text())
        self.assertEqual(last["status"], "ok")
        log = (self.lake / "_drishti-lake" / "runs.log").read_text().strip().splitlines()
        self.assertEqual(len(log), 1)
        self.assertIn("lake-build ok exit=0", log[0])
        self.assertFalse(any((self.lake / "_drishti-lake" / "staging").glob("*")))

    def test_rerun_replaces_only_that_day_and_append_adds(self):
        self.assertEqual(build.run(self.base(), quiet)[0], 0)
        day2 = [dict(deal(i, "2026-10-02"), NOTIONAL=1.0) for i in range(7)]
        self.put(day2)
        self.assertEqual(build.run(self.base(mode="overwrite-dates"), quiet)[0], 0)
        by_day = {}
        for r in self.table().to_pyarrow_table().to_pylist():
            by_day.setdefault(str(r["business_date"]), []).append(r)
        self.assertEqual({d: len(v) for d, v in by_day.items()}, {"2026-10-01": 100, "2026-10-02": 7, "2026-10-05": 100})
        self.assertTrue(all(r["NOTIONAL"] == 1.0 for r in by_day["2026-10-02"]))
        self.assertEqual(build.run(self.base(mode="append"), quiet)[0], 0)
        self.assertEqual(len(self.table().to_pyarrow_table()), 214)

    def test_overwrite_partitions_keeps_the_days_other_partitions(self):
        self.assertEqual(build.run(self.base(), quiet)[0], 0)
        swaps = [dict(deal(i, "2026-10-01"), PRODUCT_TYPE="Swap") for i in range(3)]
        self.put(swaps)
        self.assertEqual(build.run(self.base(mode="overwrite-partitions"), quiet)[0], 0)
        rows = [r for r in self.table().to_pyarrow_table().to_pylist() if str(r["business_date"]) == "2026-10-01"]
        counts = {}
        for r in rows:
            counts[r["PRODUCT_TYPE"]] = counts.get(r["PRODUCT_TYPE"], 0) + 1
        self.assertEqual(counts["Swap"], 3)
        self.assertGreater(counts["Future"], 0)

    def duplicates(self, stamped: bool):
        """Two folders of JSON Lines files (b sorted after a): deal 100001 twice in a/ and once in b/ on 2026-10-01, deal 100002 in both,
        deal 100003 on two dates (not a duplicate); with ``stamped`` each copy carries a COMPUTED_AT, the latest not the last read."""
        folder = self.root / "drop"
        (folder / "a").mkdir(parents=True)
        (folder / "b").mkdir()

        def d(i, day, tag, at=None):
            x = dict(deal(i, day), TAG=tag)
            if stamped and at:
                x["COMPUTED_AT"] = at
            return json.dumps(x)
        (folder / "b" / "deal.2026-10-01.jsonl").write_text("\n".join([d(1, DATES[0], "b1", "2026-10-01T09:00:00Z"),
                                                                   d(2, DATES[0], "b2", "2026-10-01T12:00:00+02:00")]) + "\n", encoding="utf-8")
        (folder / "a" / "deal.2026-10-01.jsonl").write_text("\n".join([d(1, DATES[0], "a1", "2026-10-01T10:00:00Z"),
                                                                   d(2, DATES[0], "a2", "2026-10-01T10:30:00Z"),
                                                                   d(1, DATES[0], "a3", "2026-10-01T08:00:00Z"),
                                                                   d(3, DATES[0], "a4")]) + "\n", encoding="utf-8")
        (folder / "a" / "deal.2026-10-02.jsonl").write_text(d(3, DATES[1], "a5") + "\n", encoding="utf-8")
        code, s = build.run(self.base(src=[str(folder)], recursive=True, partition_by=None), quiet)
        self.assertEqual(code, build.EXIT_OK, s.get("error"))       # duplicates never fail a load
        rows = {(str(r["business_date"]), r["id"]): json.loads(r["doc"])["TAG"] for r in self.table().to_pyarrow_table().to_pylist()}
        return s, rows

    def test_duplicates_keep_the_last_read_in_file_then_line_order(self):
        s, rows = self.duplicates(stamped=False)
        self.assertEqual(rows, {("2026-10-01", "100001"): "b1", ("2026-10-01", "100002"): "b2", ("2026-10-01", "100003"): "a4",
                                ("2026-10-02", "100003"): "a5"})
        self.assertEqual(s["duplicates"], {"2026-10-01": 3})
        self.assertEqual(s["accepted"], 7)
        self.assertEqual(s["rows"], {"2026-10-01": 3, "2026-10-02": 1})
        f = "deal.2026-10-01.jsonl"
        self.assertEqual(s["duplicateExamples"], [{"date": "2026-10-01", "kept": f"{f}:1", "dropped": f"{f}:1"},
                                                  {"date": "2026-10-01", "kept": f"{f}:2", "dropped": f"{f}:2"},
                                                  {"date": "2026-10-01", "kept": f"{f}:1", "dropped": f"{f}:3"}])

    def test_duplicates_keep_the_latest_computed_at(self):
        s, rows = self.duplicates(stamped=True)
        # 100001: a1 at 10:00Z beats b1 at 09:00Z and a3 at 08:00Z; 100002: a2 at 10:30Z beats b2 at 12:00+02:00 (10:00Z)
        self.assertEqual(rows[("2026-10-01", "100001")], "a1")
        self.assertEqual(rows[("2026-10-01", "100002")], "a2")
        self.assertEqual(s["duplicates"], {"2026-10-01": 3})
        self.assertEqual(s["latestBy"], "COMPUTED_AT")
        self.assertEqual(s["duplicateExamples"][0], {"date": "2026-10-01", "kept": "deal.2026-10-01.jsonl:1", "dropped": "deal.2026-10-01.jsonl:3"})

    def test_the_timestamp_rule(self):
        import stage
        m = stage.instant_micros
        self.assertEqual(m("1970-01-01"), 0)
        self.assertEqual(m("1970-01-01T00:00:01.5Z"), 1_500_000)
        self.assertEqual(m("2026-10-01T12:00:00+02:00"), m("2026-10-01T10:00:00Z"))
        self.assertEqual(m("2026-10-01 10:00"), m("2026-10-01T10:00:00"))
        self.assertEqual(m("2026-10-01T10:00:00.1234567Z") - m("2026-10-01T10:00:00Z"), 123456)
        for bad in ("2026-13-01", "soon", 20261001, None, "2026-10-01T25:00:00"):
            self.assertIsNone(m(bad))

    def test_as_of_and_batches(self):
        code, s = build.run(self.base(date=None, as_of="2026-09-30", partition_by=None, batch_rows=40), quiet)
        self.assertEqual(code, 0, s.get("error"))
        self.assertEqual(s["rows"], {"2026-09-30": 300})
        self.assertGreaterEqual(s["commit"]["commits"], 8)

    def test_lock_held_exits_3_and_partitioning_mismatch_fails(self):
        with build.LakeLock(self.lake):
            code, s = build.run(self.base(), quiet)
        self.assertEqual(code, build.EXIT_LOCKED)
        self.assertIn("locked by", s["error"])
        self.assertEqual(build.run(self.base(), quiet)[0], 0)
        code, s = build.run(self.base(partition_by=["DESK"]), quiet)
        self.assertEqual(code, build.EXIT_FAILED)
        self.assertIn("partitioned by business_date, PRODUCT_TYPE", s["error"])

    @unittest.skipIf(os.name == "nt", "on Windows a build takes the whole lake")
    def test_builds_of_different_tables_run_side_by_side_but_not_of_one_table(self):
        code, s = build.run(self.base(), quiet)
        self.assertEqual(code, 0, s.get("error"))
        table = f"{pathlib.Path(s['table']).parent.name}/{pathlib.Path(s['table']).name}"
        with build.LakeLock(self.lake, table="trading/another_table"):          # another table loading: this one goes on
            self.assertEqual(build.run(self.base(), quiet)[0], 0)
        with build.LakeLock(self.lake, table=table):                            # this table loading: refused
            code, s = build.run(self.base(), quiet)
        self.assertEqual(code, build.EXIT_LOCKED)
        self.assertIn(f"table {table} is locked by", s["error"])
        with build.LakeLock(self.lake, table="trading/another_table"):          # lake maintain waits for every build
            with self.assertRaises(build.Locked):
                build.LakeLock(self.lake).__enter__()

    def test_usage_failures(self):
        self.assertEqual(build.run(self.base(partition_by=["id"]), quiet)[0], build.EXIT_FAILED)
        code, s = build.run(self.base(src=[str(self.root / "missing.json")]), quiet)
        self.assertEqual(code, build.EXIT_FAILED)
        self.assertIn("no such file", s["error"])

    @pytest.mark.needs_jar
    def test_pack_supplies_domain_key_date_and_promoted_columns(self):
        pack = self.root / "pack"
        pack.mkdir()
        (pack / "pack.yaml").write_text(
            "pack: synth-book\nconnectors:\n  book-store:\n    plugin: delta\n    kinds: [deal]\n    settings:\n      root: x\n      domain: book\n"
            "      layout:\n        deal:\n          columns: [NOTIONAL]\ningest:\n  deal: {key: TRADE_ID, date: TRADE_DATE}\n", encoding="utf-8")
        a = args(src=[str(self.src)], lake=str(self.lake), pack=str(pack), engine="deltalake")
        code, s = build.run(a, quiet)
        self.assertEqual(code, 0, s.get("error"))
        self.assertEqual((s["pack"], s["domain"], s["kind"], s["promote"]), ("synth-book", "book", "deal", ["NOTIONAL"]))
        self.assertTrue((self.lake / "book" / "deal" / "_delta_log").is_dir())

    @pytest.mark.needs_jar
    def test_a_kind_with_tables_in_two_domains_writes_the_pack_connectors_table(self):
        """A lake file with the kind in two domains (a shared kind): the load of a
        pack whose connector names its domain picks that domain's entry, never refused as ambiguous."""
        from unittest import mock
        lakes = self.root / "lakes"
        lakes.mkdir()
        (lakes / "two.yaml").write_text(f"lake: two\nformat: delta\nroot: {self.lake}\ntables:\n  other.deal: {{}}\n  book.deal: {{}}\n",
                                        encoding="utf-8")
        pack = self.root / "pack"
        pack.mkdir()
        (pack / "pack.yaml").write_text(
            "pack: synth-book\nconnectors:\n  book-store:\n    plugin: delta\n    kinds: [deal]\n    settings:\n      root: x\n      domain: book\n"
            "ingest:\n  deal: {key: TRADE_ID, date: TRADE_DATE}\n", encoding="utf-8")
        with mock.patch.dict(os.environ, {"LAKE_LAKES_DIR": str(lakes)}):
            p = build.plan(args(src=[str(self.src)], lake="two", pack=str(pack)))
            self.assertEqual((p["domain"], p["kind"], p["table"]), ("book", "deal", "deal"))
            with self.assertRaises(build.BuildError) as refused:           # no domain to go by: both tables named, nothing guessed
                build.plan(args(src=[str(self.src)], lake="two", kind="deal", key="TRADE_ID"))
            self.assertIn("more than one table", str(refused.exception))

    @pytest.mark.needs_jar
    def test_the_connectors_set_is_stamped_into_rows_that_lack_the_field(self):
        pack = self.root / "pack"
        pack.mkdir()
        (pack / "pack.yaml").write_text(
            "pack: synth-book\nconnectors:\n  book-store:\n    plugin: delta\n    kinds: [deal]\n    settings:\n      root: x\n      domain: book\n"
            "      set:\n        SOURCE_SYSTEM: SWAPONE\ningest:\n  deal: {key: TRADE_ID, date: TRADE_DATE}\n", encoding="utf-8")
        os.environ["DRISHTI_CONNECTORS_DIR"] = str(self.root / "no-site-connectors")
        self.addCleanup(os.environ.pop, "DRISHTI_CONNECTORS_DIR", None)
        a = args(src=[str(self.src)], lake=str(self.lake), pack=str(pack), engine="deltalake")
        code, s = build.run(a, quiet)
        self.assertEqual(code, 0, s.get("error"))
        from deltalake import DeltaTable
        rows = DeltaTable(str(self.lake / "book" / "deal")).to_pyarrow_table().to_pylist()   # the pack's connector names its domain: book
        self.assertTrue(rows)
        self.assertEqual({json.loads(r["doc"])["SOURCE_SYSTEM"] for r in rows}, {"SWAPONE"})

    @pytest.mark.needs_jar
    def test_the_pack_flattens_values_inside_lists_into_fields_and_columns(self):
        pack = self.root / "pack"
        pack.mkdir()
        (pack / "pack.yaml").write_text(
            "pack: synth-book\nconnectors:\n  book-store:\n    plugin: delta\n    kinds: [deal]\n    settings:\n      root: x\n      domain: book\n"
            "      layout:\n        deal:\n          columns: [FIRST_LEG, NOTIONAL]\n"
            "ingest:\n  deal:\n    key: TRADE_ID\n    date: TRADE_DATE\n    flatten: {FIRST_LEG: 'LEGS[0].LEG_ID', SECOND_FLOW: 'LEGS[1].CASH_FLOWS[1].AMOUNT', NOTIONAL: 'LEGS[0].LEG_ID', NONE: 'LEGS[5].LEG_ID'}\n",
            encoding="utf-8")
        a = args(src=[str(self.src)], lake=str(self.lake), pack=str(pack), engine="deltalake")
        code, s = build.run(a, quiet)
        self.assertEqual(code, 0, s.get("error"))
        from deltalake import DeltaTable
        t = DeltaTable(str(self.lake / "book" / "deal")).to_pyarrow_table().to_pylist()
        row = t[0]
        self.assertEqual(row["FIRST_LEG"], 0.0)                     # LEGS[0].LEG_ID, a column
        self.assertEqual(row["SECOND_FLOW"], 1.5)                   # LEGS[1].CASH_FLOWS[1].AMOUNT
        doc = json.loads(row["doc"])
        self.assertEqual(doc["SECOND_FLOW"], 1.5)                   # and a plain field of the document
        self.assertEqual(doc["NOTIONAL"], 1000.0 * (int(doc["TRADE_ID"]) - 100000 + 1))   # a field the document has is never replaced
        self.assertNotIn("NONE", doc)                               # a path that is not there adds nothing

    def test_signal_posts_each_date(self):
        got = []

        class H(http.server.BaseHTTPRequestHandler):
            def do_POST(self):
                got.append((self.path, json.loads(self.rfile.read(int(self.headers["Content-Length"]))), self.headers.get("Authorization")))
                self.send_response(201)
                self.send_header("Content-Type", "application/json")
                self.end_headers()
                self.wfile.write(b'{"verified": "verified"}')

            def log_message(self, *a):
                pass
        srv = http.server.HTTPServer(("127.0.0.1", 0), H)
        threading.Thread(target=srv.serve_forever, daemon=True).start()
        try:
            tok = self.root / "tok"
            tok.write_text("drk_secret\n")
            code, s = build.run(self.base(signal=f"http://127.0.0.1:{srv.server_port}", pack_name="synth-book", token_file=str(tok)), quiet)
        finally:
            srv.shutdown()
        self.assertEqual(code, 0, s)
        self.assertEqual(sorted(b["businessDate"] for _, b, _ in got), DATES)
        self.assertTrue(all(p == "/api/v1/packs/synth-book/loads" and t == "Bearer drk_secret" for p, _, t in got))
        self.assertNotIn("drk_secret", json.dumps(s))
        stamp = Path(os.environ["DRISHTI_ITEMS_STORE"]) / "lake-rebuilt.json"
        stamp.unlink(missing_ok=True)
        self.assertNotIn("stamp", s)                            # the server was told: no stamp
        code, s = build.run(self.base(signal="http://127.0.0.1:9", pack_name="synth-book"), quiet)
        self.assertEqual(code, build.EXIT_PARTIAL)              # written, but the server was not told
        self.assertEqual(s["stamp"], str(stamp))               # ... so its next start clears the BI columns read from the lake
        self.assertEqual(json.loads(stamp.read_text())["dates"], DATES)

    def test_without_a_signal_the_stamp_is_left_unless_asked_not_to(self):
        stamp = Path(os.environ["DRISHTI_ITEMS_STORE"]) / "lake-rebuilt.json"
        stamp.unlink(missing_ok=True)
        code, s = build.run(self.base(no_stamp=True), quiet)
        self.assertEqual(code, 0, s.get("error"))
        self.assertFalse(stamp.exists())
        code, s = build.run(self.base(), quiet)
        self.assertEqual(code, 0, s.get("error"))
        self.assertTrue(json.loads(stamp.read_text())["table"].endswith("deal"))
        stamp.unlink()
        base = self.base()
        os.environ["DRISHTI_DELTA_ROOT"] = str(self.root / "another-lake")   # a scratch lake the server does not read: no stamp
        code, s = build.run(base, quiet)
        self.assertEqual(code, 0, s.get("error"))
        self.assertFalse(stamp.exists())


class CommandLineTest(unittest.TestCase):

    def test_drishti_py_lake_build_scan_and_status(self):
        sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
        import contextlib
        import io
        import drishti
        with tempfile.TemporaryDirectory() as tmp:
            src, lake = Path(tmp) / "b.jsonl", Path(tmp) / "lake"
            src.write_text("\n".join(json.dumps(d) for d in book(12)) + "\n{}\n", encoding="utf-8")
            out = io.StringIO()
            with contextlib.redirect_stdout(out):
                code = drishti.main(["lake", "build", "--from", str(src), "--kind", "deal", "--key", "TRADE_ID", "--as-of", "2026-10-01",
                                     "--domain", "trading", "--lake", str(lake), "--engine", "deltalake", "--partition-by", "DESK"])
            self.assertEqual(code, 2, out.getvalue())                          # written, one reject
            self.assertIn("rejected 1: no id (field 'TRADE_ID' is missing or empty)", out.getvalue())
            self.assertIn("lake-build partial exit=2", out.getvalue())
            out = io.StringIO()
            with contextlib.redirect_stdout(out):
                self.assertEqual(drishti.main(["lake", "status", "--lake", str(lake)]), 0)
            self.assertIn("lock: free", out.getvalue())
            self.assertIn("lake-build partial", out.getvalue())
            # a lake's name resolves where its lake file says, as the other lake commands do (the rehearsal: --lake demo said "no tables")
            from unittest import mock
            with mock.patch.dict(os.environ, {"DRISHTI_DELTA_ROOT": str(lake), "LAKE_LAKES_DIR": tmp}):
                out = io.StringIO()
                with contextlib.redirect_stdout(out):
                    self.assertEqual(drishti.main(["lake", "status", "--lake", "demo"]), 0)
            self.assertIn(f"lake {lake}", out.getvalue())
            self.assertIn("tables (1):", out.getvalue())
            self.assertIn("trading/deal", out.getvalue())
            out = io.StringIO()
            with contextlib.redirect_stdout(out):
                self.assertEqual(drishti.main(["lake", "scan", str(src)]), 0)
            self.assertIn("suggested --key TRADE_ID", out.getvalue())
            self.assertIn("the rows' date field: TRADE_DATE (counted only", out.getvalue())


class ScanTest(unittest.TestCase):

    def test_suggestions(self):
        with tempfile.TemporaryDirectory() as tmp:
            f = Path(tmp) / "b.json"
            f.write_text(json.dumps(book(120)), encoding="utf-8")
            r = scan.scan([f])
            self.assertEqual(r["documents"], 120)
            self.assertEqual(r["suggest"]["key"][0], "TRADE_ID")
            self.assertEqual(r["suggest"]["date"][0], "TRADE_DATE")
            self.assertIn("PRODUCT_TYPE", r["suggest"]["partitionBy"])
            legs = next(x for x in r["fields"] if x["path"] == "LEGS")
            self.assertEqual(legs["types"], {"array": 120})


if __name__ == "__main__":
    unittest.main()


class IdsAreTextTest(unittest.TestCase):
    """Ids are text: a number in the file is read as its digits; any shape (letters, dashes, underscores, leading zeros) is an id."""

    IDS = [1000008, "1000009", "SWP-AB_12", "mx_2000-01", "007123", 1000010.0]
    WANT = ["1000008", "1000009", "SWP-AB_12", "mx_2000-01", "007123", "1000010"]

    def test_ids_of_every_shape_become_text_in_id_column_promoted_column_and_document(self):
        with tempfile.TemporaryDirectory() as tmp:
            src, lake = Path(tmp) / "book.jsonl", Path(tmp) / "lake"
            src.write_text("".join(json.dumps({"TRADE_ID": i, "TRADE_DATE": DATES[0], "PRODUCT_TYPE": "ComSwap", "SOURCE_SYSTEM": "ENDUR"}) + "\n"
                                   for i in self.IDS), encoding="utf-8")
            os.environ["DRISHTI_DELTA_ROOT"] = str(lake)
            a = args(src=[str(src)], lake=str(lake), domain="trading", kind="trade", key="TRADE_ID", date="TRADE_DATE",
                     partition_by=["PRODUCT_TYPE"], promote=["TRADE_ID,SOURCE_SYSTEM"], engine="deltalake")
            code, s = build.run(a, quiet)
            self.assertEqual(code, build.EXIT_OK, s.get("error"))
            self.assertEqual(s["columns"]["promoted"]["TRADE_ID"], "string")
            from deltalake import DeltaTable
            rows = DeltaTable(str(lake / "trading" / "trade")).to_pyarrow_table().to_pylist()
            self.assertEqual(sorted(r["id"] for r in rows), sorted(self.WANT))
            self.assertEqual(sorted(r["TRADE_ID"] for r in rows), sorted(self.WANT))
            self.assertEqual(sorted(json.loads(r["doc"])["TRADE_ID"] for r in rows), sorted(self.WANT))

    def test_an_older_table_with_a_number_trade_id_column_still_takes_rows(self):
        import stage
        import writers
        self.assertTrue(stage.is_id_field("TRADE_ID") and stage.is_id_field("counterparty__id") and stage.is_id_field("TRADE_IDS"))
        self.assertFalse(stage.is_id_field("PAID") or stage.is_id_field("NOTIONAL"))
        self.assertEqual(writers._cell("1000008", "double"), 1000008.0)        # the table keeps its type; the row is not lost
        self.assertEqual(stage.id_text(1000008.0), "1000008")
        self.assertEqual(stage.id_text("007123"), "007123")


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
