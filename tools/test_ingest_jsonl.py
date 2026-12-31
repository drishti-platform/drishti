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

"""Unit tests of tools/ingest_jsonl.py: the files target (stdlib only) and, when deltalake is installed, the Delta target. Each file is one
kind and one business date (docs/guides/DATA_LAKE_GUIDE.md): --as-of, else its .ready business-date, else its name's date, else the
business today; a document's own date field never decides."""
import argparse
import json
import os
import pathlib
import sys
import tempfile
import unittest

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import ingest_jsonl as IJ  # noqa: E402
import pytest


def lines(*docs):
    return "".join(json.dumps(d) + "\n" for d in docs)


def args(src, **kw):
    a = IJ.build_parser().parse_args(["--from", str(src), "--domain", "dom", "--key", "id"])     # no date field: the files' names date them
    for k, v in kw.items():
        setattr(a, k, v)
    return a


QUIET = lambda *_: None  # noqa: E731


class IngestTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.t = pathlib.Path(self.tmp.name)
        self.src = self.t / "drop"
        self.src.mkdir()
        (self.src / "trade.2026-09-01.jsonl").write_text(lines({"id": "A", "bd": "2026-09-01"}, {"id": "B", "bd": "2026-09-01"}, {"id": "D"}) + "oops\n")
        (self.src / "trade.2026-09-02.jsonl").write_text(lines({"id": "C", "bd": "2026-09-02"}))
        self.root = self.t / "files"

    def tearDown(self):
        self.tmp.cleanup()

    def ids(self, day):
        f = self.root / "dom" / day / "trade.jsonl"
        return sorted(json.loads(x)["id"] for x in f.read_text().splitlines())

    def test_files_layout_idempotent_and_other_dates_untouched(self):
        r = IJ.ingest(args(self.src, store="files", root=self.root, mode="overwrite-dates"), QUIET)
        self.assertEqual((self.ids("2026-09-01"), self.ids("2026-09-02")), (["A", "B", "D"], ["C"]))
        self.assertEqual(len(r.bad), 1)
        row = json.loads((self.root / "dom/2026-09-01/trade.jsonl").read_text().splitlines()[0])
        self.assertEqual((row["domain"], row["kind"], row["date"], json.loads(row["doc"])["id"]), ("dom", "trade", "2026-09-01", "A"))
        again = self.t / "again" / "trade.2026-09-01.jsonl"       # one file, only 09-01, one id changed
        again.parent.mkdir()
        again.write_text(lines({"id": "A", "bd": "2026-09-01"}, {"id": "Z", "bd": "2026-09-01"}))
        a = args(again, store="files", root=self.root, mode="overwrite-dates")
        IJ.ingest(a, QUIET)
        IJ.ingest(a, QUIET)                   # idempotent
        self.assertEqual((self.ids("2026-09-01"), self.ids("2026-09-02")), (["A", "Z"], ["C"]))
        a.mode = None                         # the default: append
        IJ.ingest(a, QUIET)
        self.assertEqual(self.ids("2026-09-01"), ["A", "A", "Z", "Z"])
        before = {f: f.read_bytes() for f in sorted(self.root.rglob("*")) if f.is_file()}
        with self.assertRaises(argparse.ArgumentTypeError) as e:       # whole-table replace is not a load mode on any store: refused, nothing on disk changes
            IJ._mode("replace")
        self.assertIn("--mode replace is not a load mode: use replace-date, append or overwrite-partitions", str(e.exception))
        self.assertEqual(before, {f: f.read_bytes() for f in sorted(self.root.rglob("*")) if f.is_file()})
        self.assertEqual(self.ids("2026-09-02"), ["C"])
        a.mode = IJ._mode("replace-date")     # idempotence and the other dates: replace-date twice, byte-equal
        IJ.ingest(a, QUIET)
        once = {f: f.read_bytes() for f in sorted(self.root.rglob("*")) if f.is_file()}
        IJ.ingest(a, QUIET)
        self.assertEqual(once, {f: f.read_bytes() for f in sorted(self.root.rglob("*")) if f.is_file()})
        self.assertEqual((self.ids("2026-09-01"), self.ids("2026-09-02")), (["A", "Z"], ["C"]))
        self.assertEqual(once[self.root / "dom/2026-09-02/trade.jsonl"], before[self.root / "dom/2026-09-02/trade.jsonl"])

    def test_dry_run_writes_nothing_and_folder_input(self):
        r = IJ.ingest(args(self.src, store="files", root=self.root, dry_run=True), QUIET)
        self.assertEqual(sum(r.rows.values()), 4)
        self.assertFalse(self.root.exists())

    def test_the_business_date_is_from_outside_never_a_row(self):
        """--as-of > the .ready file > the name > the business today; a document's own date only counted; the kind is the name's table."""
        drop = self.t / "drop2"
        drop.mkdir()
        (drop / "trade.2026-11-03.jsonl").write_text(lines({"id": "A", "bd": "2026-11-03"}, {"id": "B", "bd": "20261102"}, {"id": "C"}))
        said = []
        r = IJ.ingest(args(drop, store="files", root=self.root, date="bd"), said.append)     # a date field: only counted
        self.assertEqual(self.ids("2026-11-03"), ["A", "B", "C"])
        self.assertEqual(r.other_dates, {str(drop / "trade.2026-11-03.jsonl"): 1})
        self.assertIn("1 row of trade.2026-11-03.jsonl carried another date in bd; loaded under 2026-11-03", said)
        self.assertIn("trade.2026-11-03.jsonl: business date 2026-11-03 from the file name", said)
        said = []
        r = IJ.ingest(args(drop, store="files", root=self.root, as_of="2026-10-01"), said.append)   # no date field: nothing counted
        self.assertEqual((self.ids("2026-10-01"), r.other_dates), (["A", "B", "C"], {}))
        self.assertIn("trade.2026-11-03.jsonl: business date 2026-10-01 from the command line", said)
        (drop / "trade.2026-11-03.jsonl.ready").write_text("business-date: 2026-10-02\n")
        said = []
        IJ.ingest(args(drop, store="files", root=self.root), said.append)
        self.assertEqual(self.ids("2026-10-02"), ["A", "B", "C"])
        self.assertIn("trade.2026-11-03.jsonl: business date 2026-10-02 from the .ready file", said)
        (drop / "trade.2026-11-03.jsonl.ready").unlink()
        (drop / "trade.2026-11-03.jsonl").rename(drop / "trade.jsonl")
        said = []
        IJ.ingest(args(drop, store="files", root=self.root), said.append)
        today = IJ.business_today().isoformat()
        self.assertEqual(self.ids(today), ["A", "B", "C"])
        self.assertIn(f"trade.jsonl: business date {today} (today: no date in the name)", said)
        with self.assertRaises(SystemExit) as e:
            IJ.ingest(args(drop, store="files", root=self.root, date_from="name"), QUIET)
        self.assertIn("date-from name, but the name carries no date", str(e.exception))

    def test_delta_overwrite_dates(self):
        try:
            import deltalake
        except ImportError:
            self.skipTest("deltalake not installed")
        lake = self.t / "lake"
        IJ.ingest(args(self.src, lake=lake, mode="overwrite-dates"), QUIET)
        again = self.t / "again2" / "trade.2026-09-01.jsonl"
        again.parent.mkdir()
        again.write_text(lines({"id": "X", "bd": "2026-09-01"}))
        a = args(again, lake=lake, mode="overwrite-dates")
        IJ.ingest(a, QUIET)
        IJ.ingest(a, QUIET)
        rows = deltalake.DeltaTable(str(lake / "dom" / "trade")).to_pyarrow_table().to_pylist()
        got = sorted((str(r["business_date"]), r["id"]) for r in rows)
        self.assertEqual(got, [("2026-09-01", "X"), ("2026-09-02", "C")])


@pytest.mark.needs_jar
class StampTest(unittest.TestCase):
    """The connector's set: constants are stored in a row that lacks the field, by every store (the same as lake build's)."""

    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.t = pathlib.Path(self.tmp.name)
        self.src = self.t / "drop"
        self.src.mkdir()
        (self.src / "trade.2026-09-01.jsonl").write_text(lines({"id": "A"}, {"id": "B", "SOURCE_SYSTEM": "OWN"}))
        self.pack = self.t / "pack"
        self.pack.mkdir()
        (self.pack / "pack.yaml").write_text("pack: stamped\nconnectors:\n  trade-x:\n    plugin: delta\n    kinds: [trade]\n    settings:\n"
                                              "      domain: dom\n      set:\n        SOURCE_SYSTEM: SWAPONE\ningest:\n  trade: {key: id}\n", encoding="utf-8")
        os.environ["DRISHTI_CONNECTORS_DIR"] = str(self.t / "no-site-connectors")

    def tearDown(self):
        os.environ.pop("DRISHTI_CONNECTORS_DIR", None)
        self.tmp.cleanup()

    def test_the_files_store_stamps_a_row_that_lacks_the_field_and_keeps_one_that_has_it(self):
        root = self.t / "files"
        IJ.ingest(args(self.src, store="files", root=root, mode="overwrite-dates", pack=self.pack, domain=None), QUIET)
        rows = [json.loads(json.loads(x)["doc"]) for x in (root / "dom" / "2026-09-01" / "trade.jsonl").read_text().splitlines()]
        self.assertEqual({r["id"]: r["SOURCE_SYSTEM"] for r in rows}, {"A": "SWAPONE", "B": "OWN"})

    def test_the_delta_store_stamps_the_same(self):
        try:
            import deltalake
        except ImportError:
            self.skipTest("deltalake is not installed")
        lake = self.t / "lake"
        IJ.ingest(args(self.src, lake=lake, mode="overwrite-dates", pack=self.pack, domain=None), QUIET)
        rows = deltalake.DeltaTable(str(lake / "dom" / "trade")).to_pyarrow_table().to_pylist()
        self.assertEqual({r["id"]: json.loads(r["doc"])["SOURCE_SYSTEM"] for r in rows}, {"A": "SWAPONE", "B": "OWN"})


if __name__ == "__main__":
    unittest.main()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
