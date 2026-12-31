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

"""`drishti.py lake demo` on a tiny test data of its own (tiny_testdata below: a few counterparties and FX spots over seven business
days, a rate-fixing set dated by its files whose rows a ``generated:`` generator writes, a ``local-extras:`` builder): seven business days
per table, the generator's files loaded in place of the committed ones (``--exposure committed`` loads the committed files alone),
`--with-real` adding a made-up "real" extract's counterparty to the lake and never to the test data, and a connector file that pointed
elsewhere moved to the lake. Needs deltalake, pyarrow and PyYAML (python -m unittest tools/lake/test_demo.py).
"""
from __future__ import annotations

import contextlib
import gzip
import http.server
import io
import json
import os
import subprocess
import sys
import tempfile
import threading
import time
import unittest
from pathlib import Path
import pytest

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
sys.path.insert(0, str(HERE))

try:
    import deltalake  # noqa: F401
    import yaml  # noqa: F401
    HAVE = True
except ImportError:
    HAVE = False

#: the made-up "real" extract: a counterparty the test data does not have, and one whose id it has (the test data wins)
FAKE = [{"COUNTERPARTY_ID": "CP-MADE-UP-VAULTS", "NAME": "Made Up Vaults", "COUNTRY": "GB", "RATING": "A"},
        {"COUNTERPARTY_ID": "CP-ONE", "NAME": "NOT THE TEST DATA'S", "COUNTRY": "GB", "RATING": "D"}]

#: the generator a ``generated:`` dataset names: two fixings a business date, dated by their files (the committed folder holds one)
GENERATOR = '''
import json
from pathlib import Path


def write(testdata, out, dates, last, mode):
    folder = Path(out) / "market_data" / "rate-fixing"
    folder.mkdir(parents=True, exist_ok=True)
    for d in dates:
        rows = [{"INDEX_ID": i, "BUSINESS_DATE": d, "RATE": 0.04, "MODE": mode} for i in ("FIX-A", "FIX-B")]
        (folder / f"rate-fixing.{d}.jsonl").write_text("".join(json.dumps(r) + "\\n" for r in rows))
    return f"{len(dates)} dates ({mode})"
'''

#: the builder ``local-extras:`` names: the extract's counterparties by id
EXTRAS = '''
import json


def build(files):
    out = {}
    for f in files:
        for doc in json.loads(f.read_text()):
            out.setdefault("core/counterparty", {})[doc["COUNTERPARTY_ID"]] = json.dumps(doc, separators=(",", ":"))
    return out
'''


def _gz(path: Path, docs: list[dict]) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(gzip.compress("".join(json.dumps(d, separators=(",", ":")) + "\n" for d in docs).encode()))


def tiny_testdata(td: Path, dates: list[str]) -> Path:
    """A test data folder of its own (testdata.yaml and its files) for the stock packs: reference_data's counterparties and market_data's FX
    spots (the first day's snapshot, then one change a day), market_data's rate fixings dated by their files and ``generated:``
    (the committed folder holds the last date's one row), and a ``local-extras:`` builder."""
    cps = [{"COUNTERPARTY_ID": f"CP-{n}", "NAME": f"Counterparty {n.title()}", "COUNTRY": "GB", "RATING": "A", "NET_MTM": 1.0}
           for n in ("ONE", "TWO", "THREE")]
    fx = [{"PAIR": f"FX-{p}USD", "MID": 1.1, "SPOT_DATE": dates[0], "HISTORY": [{"DATE": dates[0], "MID": 1.1}]} for p in ("EUR", "GBP")]
    _gz(td / "core" / "counterparty" / f"counterparty.{dates[0]}.jsonl.gz", cps)
    _gz(td / "market_data" / "fx-spot" / f"fx-spot.{dates[0]}.jsonl.gz", fx)
    for i, d in enumerate(dates[1:], 1):
        _gz(td / "core" / "counterparty" / f"counterparty.{d}.jsonl.gz", [{**cps[0], "NET_MTM": float(i)}])
        _gz(td / "market_data" / "fx-spot" / f"fx-spot.{d}.jsonl.gz", [{**fx[0], "MID": 1.1 + i / 100}])
    _gz(td / "market_data" / "rate-fixing" / f"rate-fixing.{dates[-1]}.jsonl.gz",
        [{"INDEX_ID": "FIX-COMMITTED", "BUSINESS_DATE": dates[-1], "RATE": 0.04}])
    (td / "tools").mkdir(parents=True, exist_ok=True)
    (td / "tools" / "gen_fixings.py").write_text(GENERATOR)
    (td / "tools" / "extras.py").write_text(EXTRAS)
    manifest = {"business-dates": dates, "as-of": dates[-1],
                "local-extras": {"by": "tools/extras.py", "call": "build"},
                "datasets": [
                    {"folder": "core/counterparty", "pack": "core", "kind": "counterparty", "connector": "reference-store", "key": "COUNTERPARTY_ID"},
                    {"folder": "market_data/fx-spot", "pack": "market_data", "kind": "fx-spot", "connector": "market-store", "key": "PAIR"},
                    {"folder": "market_data/rate-fixing", "pack": "market_data", "kind": "rate-fixing", "connector": "market-store",
                     "key": "INDEX_ID", "dated-by": "BUSINESS_DATE", "generated": {"by": "tools/gen_fixings.py", "call": "write"}}]}
    (td / "testdata.yaml").write_text(yaml.safe_dump(manifest, sort_keys=False))
    return td


class FakeServer:
    """A server that answers its health and records the data-load signals."""

    def __init__(self):
        got = self.got = []

        class H(http.server.BaseHTTPRequestHandler):
            def do_GET(self):
                self.send_response(200)
                self.end_headers()
                self.wfile.write(b'{"status":"UP"}')

            def do_POST(self):
                got.append((self.path, json.loads(self.rfile.read(int(self.headers["Content-Length"])))))
                self.send_response(201)
                self.send_header("Content-Type", "application/json")
                self.end_headers()
                self.wfile.write(b"{}")

            def log_message(self, *a):
                pass
        self.srv = http.server.HTTPServer(("127.0.0.1", 0), H)
        self.url = f"http://127.0.0.1:{self.srv.server_port}"
        threading.Thread(target=self.srv.serve_forever, daemon=True).start()

    def close(self):
        self.srv.shutdown()
        self.srv.server_close()


SEVEN = ["2026-09-22", "2026-09-23", "2026-09-24", "2026-09-25", "2026-09-28", "2026-09-29", "2026-09-30"]


@contextlib.contextmanager
def data_dir(path: Path):
    old = os.environ.get("DRISHTI_DATA_DIR")
    os.environ["DRISHTI_DATA_DIR"] = str(path)
    try:
        yield
    finally:
        os.environ.pop("DRISHTI_DATA_DIR") if old is None else os.environ.__setitem__("DRISHTI_DATA_DIR", old)


def rows_of(table: Path) -> list[dict]:
    from deltalake import DeltaTable
    return DeltaTable(str(table)).to_pyarrow_table().to_pylist()


@pytest.mark.needs_jar
@unittest.skipUnless(HAVE, "needs deltalake and PyYAML")
class LakeDemo(unittest.TestCase):
    def test_seven_days_per_table_generated_and_real_extras_only_in_the_lake_and_connector_files_moved(self):
        import demo
        with tempfile.TemporaryDirectory() as tmp:
            tmp = Path(tmp)
            td, lake, conn, data = tiny_testdata(tmp / "testdata", SEVEN), tmp / "lake", tmp / "connectors", tmp / "data"
            real = tmp / "real.json"
            real.write_text(json.dumps(FAKE))
            conn.mkdir()
            (conn / "market-store.yaml").write_text("plugin: delta\nkinds: [fx-spot, rate-fixing]\nsettings:\n  root: /nowhere/else\n"
                                                    "  domain: market\n")
            server = FakeServer()
            try:
                with data_dir(data):
                    a = demo.build_parser().parse_args(["--testdata", str(td), "--lake", str(lake), "--connectors-dir", str(conn), "--with-real", str(real),
                                                        "--as-of", "2026-10-30", "-q", "--server", server.url])
                    with contextlib.redirect_stdout(io.StringIO()) as out:
                        self.assertEqual(demo.run(a), 0)
                    # no server: the stamp the server reads at its next start, in its BI store
                    b = demo.build_parser().parse_args(["--testdata", str(td), "--lake", str(lake), "--connectors-dir", str(conn), "--only", "market_data/fx-spot",
                                                        "--as-of", "2026-10-30", "-q", "--server", "http://127.0.0.1:9"])
                    with contextlib.redirect_stdout(io.StringIO()) as out2:
                        self.assertEqual(demo.run(b), 0)
            finally:
                server.close()
            # the seven days moved to end on --as-of: the seven USNY business days up to 2026-10-30
            dates = ["2026-10-22", "2026-10-23", "2026-10-26", "2026-10-27", "2026-10-28", "2026-10-29", "2026-10-30"]
            for table in ("reference/counterparty", "market/fx-spot", "market/rate-fixing"):
                self.assertEqual(sorted({str(r["business_date"]) for r in rows_of(lake / table)}), dates, table)
            last = [r for r in rows_of(lake / "reference" / "counterparty") if str(r["business_date"]) == dates[-1]]
            self.assertEqual(sorted(r["id"] for r in last), ["CP-MADE-UP-VAULTS", "CP-ONE", "CP-THREE", "CP-TWO"])   # three and the made-up real one
            one = json.loads(next(r["doc"] for r in last if r["id"] == "CP-ONE"))
            self.assertEqual((one["NAME"], one["NET_MTM"]), ("Counterparty One", 6.0))   # the test data wins over an extract of the same id
            self.assertFalse(any(b"MADE UP VAULTS" in gzip.decompress(f.read_bytes()).upper() for f in td.rglob("*.jsonl.gz")))
            spot = json.loads(next(r["doc"] for r in rows_of(lake / "market" / "fx-spot") if str(r["business_date"]) == dates[0]))
            self.assertEqual(spot["SPOT_DATE"], dates[0])                        # the documents' dates moved with the days
            # the generated dataset: the generator's two fixings a date, never the committed one, each row's date its file's
            fixings = rows_of(lake / "market" / "rate-fixing")
            self.assertEqual(sorted({r["id"] for r in fixings}), ["FIX-A", "FIX-B"])
            self.assertEqual(len(fixings), 2 * 7)
            self.assertTrue(all(json.loads(r["doc"])["BUSINESS_DATE"] == str(r["business_date"]) for r in fixings))
            self.assertIn(f"root: {json.dumps(str(lake.resolve()))}", (conn / "market-store.yaml").read_text())
            # the file is rewritten in place (its root only): no history copy (connector files are the site's; git keeps their past)
            self.assertFalse((data / "connectors" / "history").exists())
            self.assertTrue((conn / "reference-store.yaml").is_file())       # a lake elsewhere: the missing files are written
            self.assertFalse((data / "build" / "lake-demo").exists())        # staging removed
            self.assertTrue((data / "feeds" / "fixing.jsonl").is_file())     # the sample feed, JSON Lines (tools/lake/samplefeed.py)
            self.assertIn("Demo lake ready", out.getvalue())
            # the server told: each table written, each of the seven dates
            told = {(path.split("/")[4], body["kind"], body["businessDate"]) for path, body in server.got}
            self.assertIn(("market_data", "rate-fixing", "2026-10-30"), told)
            self.assertIn(("core", "counterparty", "2026-10-22"), told)
            self.assertEqual(len(server.got), 3 * 7, sorted(told))
            self.assertIn("data-load signals", out.getvalue())
            stamp = data / "bi-store" / "lake-rebuilt.json"
            self.assertEqual(json.loads(stamp.read_text())["tables"], ["market/fx-spot"])
            self.assertIn("no server at http://127.0.0.1:9", out2.getvalue())

    def test_exposure_committed_loads_the_committed_files_alone(self):
        import demo
        with tempfile.TemporaryDirectory() as tmp:
            tmp = Path(tmp)
            td, lake, conn = tiny_testdata(tmp / "testdata", SEVEN[-3:]), tmp / "lake", tmp / "connectors"
            conn.mkdir()
            with data_dir(tmp / "data"):
                a = demo.build_parser().parse_args(["--testdata", str(td), "--lake", str(lake), "--connectors-dir", str(conn), "--only",
                                                    "market_data/rate-fixing", "--exposure", "committed", "--as-of", "data", "-q", "--no-signal"])
                with contextlib.redirect_stdout(io.StringIO()):
                    self.assertEqual(demo.run(a), 0)
            fixings = rows_of(lake / "market" / "rate-fixing")
            self.assertEqual([(r["id"], str(r["business_date"])) for r in fixings], [("FIX-COMMITTED", SEVEN[-1])])


@unittest.skipUnless(HAVE, "needs deltalake and PyYAML")
class DatabaseLakeConnectors(unittest.TestCase):
    def test_a_database_lake_gets_no_root_override(self):
        """A postgres lake has no folder: the build writes no connector with a root: (it would win over the lake file and the server would look for a folder)."""
        import demo
        with tempfile.TemporaryDirectory() as d:
            lakes = Path(d)
            (lakes / "demo.yaml").write_text("lake: demo\nformat: postgres\ndatabase: {url: x, schema: s, user: u}\n", encoding="utf-8")
            (lakes / "plain.yaml").write_text("lake: plain\nformat: delta\nroot: /x\n", encoding="utf-8")
            old = os.environ.get("LAKE_LAKES_DIR")
            os.environ["LAKE_LAKES_DIR"] = d
            try:
                dl = demo.DemoLake.__new__(demo.DemoLake)
                dl.lake_name = "demo"
                self.assertTrue(dl.database_lake())
                dl.lake_name = "plain"
                self.assertFalse(dl.database_lake())
            finally:
                if old is None:
                    del os.environ["LAKE_LAKES_DIR"]
                else:
                    os.environ["LAKE_LAKES_DIR"] = old


@pytest.mark.needs_jar
class KeepOtherDates(unittest.TestCase):
    """2.9.7: ``--keep-other-dates`` adds a dated table's dates to the lake: the dates already there stay (the data's three, 2026-09-28 to
    2026-09-30), the new ones are the data moved back (each date written replaced); without it the table is rebuilt."""

    def test_a_second_date_is_added_and_the_first_kept(self):
        import demo
        with tempfile.TemporaryDirectory() as tmp:
            tmp = Path(tmp)
            td, lake, conn = tiny_testdata(tmp / "testdata", SEVEN[-3:]), tmp / "lake", tmp / "connectors"
            conn.mkdir()
            base = ["--testdata", str(td), "--lake", str(lake), "--connectors-dir", str(conn), "--only", "market_data/rate-fixing", "-q", "--no-signal"]
            with data_dir(tmp / "data"):
                for extra in (["--as-of", "data"], ["--as-of", "2026-09-29", "--keep-other-dates"]):
                    with contextlib.redirect_stdout(io.StringIO()):
                        self.assertEqual(demo.run(demo.build_parser().parse_args(base + extra)), 0)
                rows = rows_of(lake / "market" / "rate-fixing")
                # the data's 2026-09-28 .. 09-30 moved back a day (09-30's onto 09-29, replacing it) beside the 09-30 already there
                self.assertEqual(sorted({str(r["business_date"]) for r in rows}), ["2026-09-25", "2026-09-28", "2026-09-29", "2026-09-30"])
                self.assertTrue(all(json.loads(r["doc"])["BUSINESS_DATE"] == str(r["business_date"]) for r in rows))
                with contextlib.redirect_stdout(io.StringIO()):
                    self.assertEqual(demo.run(demo.build_parser().parse_args(base + ["--as-of", "data"])), 0)   # without it: rebuilt
                self.assertEqual({str(r["business_date"]) for r in rows_of(lake / "market" / "rate-fixing")}, set(SEVEN[-3:]))


@pytest.mark.needs_jar
@unittest.skipUnless(HAVE, "needs deltalake and PyYAML")
class TheDemoLakesOwnFolder(unittest.TestCase):
    """The demo lake is built where its lake file says, config/lakes/demo.yaml: <data>/delta/demo/<domain>/<table> (every lake in its own
    folder, DATA_LAKE_GUIDE.md section 2), with no --lake given; nothing directly under <data>/delta but the lake's folder; and a lake still in the
    older layout (its tables directly in <data>/delta) is not built over: it is moved first."""

    def test_lake_demo_writes_under_data_delta_demo(self):
        import demo
        with tempfile.TemporaryDirectory() as tmp:
            tmp = Path(tmp)
            conn, data = tmp / "connectors", tmp / "data"
            td = tiny_testdata(tmp / "testdata", SEVEN[-3:])
            conn.mkdir()
            saved = {k: os.environ.get(k) for k in ("DRISHTI_DATA_DIR", "DRISHTI_DELTA_ROOT")}
            os.environ["DRISHTI_DATA_DIR"] = str(data)
            os.environ.pop("DRISHTI_DELTA_ROOT", None)
            try:
                a = demo.build_parser().parse_args(["--testdata", str(td), "--connectors-dir", str(conn), "--only", "market_data/rate-fixing", "-q",
                                                    "--no-signal", "--as-of", "data"])
                with contextlib.redirect_stdout(io.StringIO()):
                    self.assertEqual(demo.run(a), 0)
                self.assertTrue(list((data / "delta" / "demo" / "market").glob("rate-fixing*/_delta_log")))
                self.assertEqual(sorted(p.name for p in (data / "delta").iterdir()), ["demo"])
                # the older layout in the way: refused, nothing built over it
                old = data / "delta2"
                (old / "market" / "rate-fixing" / "_delta_log").mkdir(parents=True)
                import stores
                self.assertEqual(stores.older_layout(old / "demo"), [])                  # not a <data>/delta folder: nothing to say
                fresh = tmp / "other" / "delta"
                (fresh / "market").mkdir(parents=True)
                self.assertEqual(stores.older_layout(fresh / "demo"), ["market"])
                self.assertIn("build again", stores.older_layout_words(fresh / "demo", ["market"]))
            finally:
                for k, v in saved.items():
                    os.environ.pop(k, None) if v is None else os.environ.__setitem__(k, v)


class ResultsReaders(unittest.TestCase):
    """2.9.5: the readers of the official results (a connector of domain risk-results) are left to the server, which writes them stamped,
    so they follow the official format (OfficialReaders); a file an earlier lake demo wrote (no stamp: it counted as edited) is moved away."""

    def test_the_server_writes_them_and_an_old_unstamped_file_goes_to_the_history(self):
        import demo
        with tempfile.TemporaryDirectory() as tmp:
            tmp = Path(tmp)
            d = object.__new__(demo.DemoLake)
            d.data = tmp / "data"
            conn = tmp / "connectors"
            conn.mkdir()
            self.assertIn("generated by the server", d.results_reader("official-results", conn / "official-results.yaml"))
            self.assertFalse((conn / "official-results.yaml").exists())
            old = conn / "other-results.yaml"
            old.write_text("# Written by drishti.py lake demo from the connector template of pack 'some-pack': reads the demo lake /x.\n"
                           "plugin: delta\n")
            self.assertIn("removed", d.results_reader("other-results", old))
            self.assertFalse(old.exists())
            self.assertFalse((d.data / "connectors" / "history").exists())         # no history folder anywhere
            mine = conn / "official-results.yaml"
            mine.write_text("# drishti-template: pack=some-pack template=1 text=2\nplugin: delta\n")
            self.assertIn("left as it is", d.results_reader("official-results", mine))
            self.assertTrue(mine.exists())


class SeriesMoved(unittest.TestCase):
    """QA1-10: a document's embedded market series moves with the business dates, by the same number of business days."""

    def lake(self, old, new):
        import demo
        d = object.__new__(demo.DemoLake)
        d.manifest = type("M", (), {"dates": old})()
        d.dates = new
        d.shift = {o: n for o, n in zip(old, new) if o != n}
        return d

    def test_series_points_move_with_the_days_and_points_before_them_keep_their_distance(self):
        old = ["2026-09-28", "2026-09-29", "2026-09-30"]
        new = ["2026-10-16", "2026-10-19", "2026-10-20"]
        d = self.lake(old, new)
        doc = {"TICKER": "EQ-X", "AS_OF": "2026-09-30", "BUILT_AT": "2026-09-30T18:02:41Z", "PRICE": 21.84,
               "HISTORY": [{"DATE": "2026-09-25", "CLOSE": 21.0}, {"DATE": "2026-09-28", "CLOSE": 21.5}, {"DATE": "2026-09-30", "CLOSE": 21.84}],
               "OHLC": [{"DATE": "2026-09-29", "OPEN": 1, "CLOSE": 2}], "COUPONS": [{"DATE": "2027-03-15", "AMOUNT": 2.5}],
               "HOLIDAYS": [{"DATE": "2026-12-25", "NAME": "Christmas"}]}
        out = json.loads(d.redate(json.dumps(doc, separators=(",", ":"))))
        self.assertEqual(out["AS_OF"], "2026-10-20")
        self.assertEqual(out["BUILT_AT"], "2026-10-20T18:02:41Z", "a curve is built on its own day (QA2-201)")
        # 09-25 is the business day before the data's first (09-28): it lands on the business day before the lake's first (10-16)
        self.assertEqual([p["DATE"] for p in out["HISTORY"]], ["2026-10-15", "2026-10-16", "2026-10-20"])
        self.assertEqual(out["OHLC"][0]["DATE"], "2026-10-19")
        self.assertEqual(out["COUPONS"][0]["DATE"], "2027-03-15", "a coupon schedule is real dates")
        self.assertEqual(out["HOLIDAYS"][0]["DATE"], "2026-12-25")

    def test_an_fx_spot_value_date_and_a_curve_pillar_maturity_move_with_the_days(self):
        # the data's 2026-09-30 spot settles 2026-10-02 (T+2): moved to 2026-10-26 it settles 2026-10-28, never the data's date
        old = ["2026-09-28", "2026-09-29", "2026-09-30"]
        new = ["2026-10-22", "2026-10-23", "2026-10-26"]
        d = self.lake(old, new)
        fx = {"PAIR": "FX-EURUSD", "MID": 1.174, "SPOT_DATE": "2026-10-02", "HISTORY": [{"DATE": "2026-09-30", "MID": 1.174}]}
        out = json.loads(d.redate(json.dumps(fx, separators=(",", ":"))))
        self.assertEqual(out["SPOT_DATE"], "2026-10-28")
        crv = {"CURVE_ID": "CRV-USD-OIS", "AS_OF": "2026-09-30", "POINTS": [{"TENOR": "1M", "MATURITY": "2026-10-30", "ZERO_RATE": 3.9}]}
        out = json.loads(d.redate(json.dumps(crv, separators=(",", ":"))))
        self.assertEqual(out["AS_OF"], "2026-10-26")
        self.assertGreater(out["POINTS"][0]["MATURITY"], "2026-11-20")

    def test_a_dated_records_maturity_moves_with_its_dates(self):
        # a date move must not mature a record that is live on the test data's own date
        d = self.lake(["2026-09-28", "2026-09-29", "2026-09-30"], ["2026-11-05", "2026-11-06", "2026-11-09"])
        out = d.redate_dated({"BUSINESS_DATE": "2026-09-30", "MATURITY_DATE": "2026-09-30"})
        self.assertEqual(out["BUSINESS_DATE"], "2026-11-09")
        self.assertEqual(out["MATURITY_DATE"], "2026-11-09")
        self.assertGreater(d.redate_dated({"MATURITY_DATE": "2026-10-30"})["MATURITY_DATE"], "2026-11-30")

    def test_a_fixed_windows_dates_stay_and_its_business_date_moves(self):
        # a set of type STRESS names a fixed period of history: its window and its dates keep their days; a normal set's slide
        d = self.lake(["2026-09-28", "2026-09-29", "2026-09-30"], ["2026-11-05", "2026-11-06", "2026-11-09"])
        fixed = d.redate_dated({"SET_TYPE": "STRESS", "BUSINESS_DATE": "2026-09-30", "WINDOW_START": "2008-07-01",
                                "WINDOW_END": "2009-06-30", "SCENARIO_DATES": ["2008-07-01", "2008-07-02"]})
        self.assertEqual((fixed["BUSINESS_DATE"], fixed["WINDOW_START"], fixed["WINDOW_END"], fixed["SCENARIO_DATES"]),
                         ("2026-11-09", "2008-07-01", "2009-06-30", ["2008-07-01", "2008-07-02"]))
        moving = d.redate_dated({"BUSINESS_DATE": "2026-09-30", "SCENARIO_DATES": ["2026-09-29", "2026-09-30"]})
        self.assertEqual(moving["SCENARIO_DATES"], ["2026-11-06", "2026-11-09"])

    def test_a_trades_maturity_moves_with_the_days(self):
        # the trade feed keeps step with the VaR records: a date move matures no live trade
        d = self.lake(["2026-09-28", "2026-09-29", "2026-09-30"], ["2026-11-05", "2026-11-06", "2026-11-09"])
        out = json.loads(d.redate(json.dumps({"TRADE_ID": "T1", "MATURITY_DATE": "2026-09-30"}, separators=(",", ":"))))
        self.assertEqual(out["MATURITY_DATE"], "2026-11-09")
        out = json.loads(d.redate(json.dumps({"TRADE_ID": "T2", "MATURITY_DATE": "2026-10-30"}, separators=(",", ":"))))
        self.assertGreater(out["MATURITY_DATE"], "2026-11-30")

    def test_nothing_moves_when_the_dates_are_the_data_own(self):
        d = self.lake(["2026-09-30"], ["2026-09-30"])
        line = '{"HISTORY":[{"DATE":"2026-09-29","CLOSE":1}]}'
        self.assertEqual(d.redate(line), line)


class DataFolder(unittest.TestCase):
    """QA2-21: the demo's feeds (and staging) go to the server's data folder, never the repository's when another is named."""

    def folder(self, args, env=None):
        import demo
        import lakeconfig
        lakeconfig._OVERRIDE = ""                       # a --data-dir of an earlier call in this process is not this call's
        old = os.environ.pop("DRISHTI_DATA_DIR", None)
        if env:
            os.environ["DRISHTI_DATA_DIR"] = env
        try:
            a = demo.build_parser().parse_args(args)
            return demo.demo_data_dir(a, Path(a.lake).resolve())
        finally:
            os.environ.pop("DRISHTI_DATA_DIR", None)
            if old is not None:
                os.environ["DRISHTI_DATA_DIR"] = old

    def test_the_data_folder_follows_the_server_not_the_repository(self):
        with tempfile.TemporaryDirectory() as tmp:
            tmp = Path(tmp).resolve()
            self.assertEqual(self.folder(["--lake", str(tmp / "srv" / "delta")]), tmp / "srv")
            self.assertEqual(self.folder(["--lake", str(tmp / "srv" / "delta" / "demo")]), tmp / "srv")   # every lake's own folder
            self.assertEqual(self.folder(["--lake", str(tmp / "x"), "--data-dir", str(tmp / "d")]), tmp / "d")
            self.assertEqual(self.folder(["--lake", str(tmp / "srv" / "delta")], env=str(tmp / "e")), tmp / "e")
            self.assertEqual(self.folder(["--lake", str(tmp / "elsewhere")]), (ROOT / "data").resolve())

    def test_the_sample_feed_takes_the_data_folder_too(self):
        with tempfile.TemporaryDirectory() as tmp:
            code = ("import sys; sys.path.insert(0, 'tools/lake'); import samplefeed as m; "
                    "print(m.data_dir()); print(m.write_feeds(m.data_dir() / 'feeds'))")
            env = {k: v for k, v in os.environ.items() if k != "DRISHTI_DATA_DIR"}
            r = subprocess.run([sys.executable, "-c", code, "--data-dir", tmp], cwd=ROOT, env=env, capture_output=True, text=True, timeout=120)
            self.assertEqual(r.returncode, 0, r.stderr)
            self.assertEqual(r.stdout.split("\n")[0], tmp)
            self.assertTrue((Path(tmp) / "feeds" / "fixing.jsonl").is_file())

class TellServer(unittest.TestCase):
    """QA3A-07: a signal the server did not answer in time is not "refused", and the token hint is only for 401/403; --signal-once tells
    each table once (QA3A-05)."""

    def lake(self, url, tmp, once=False):
        import argparse
        import demo
        d = object.__new__(demo.DemoLake)
        d.a = argparse.Namespace(no_signal=False, server=url, token_file=None, signal_once=once, quiet=True)
        d.written = [("market_data", "fx-spot", "market/fx-spot"), ("core", "counterparty", "reference/counterparty")]
        d.dates = ["2026-10-19", "2026-10-20"]
        d.run_id = "t"
        d.data = Path(tmp)
        d.lake = Path(tmp) / "delta"
        return d

    def server(self, answer):
        got = []

        class H(http.server.BaseHTTPRequestHandler):
            def do_GET(self):
                self.send_response(200)
                self.end_headers()

            def do_POST(self):
                got.append(json.loads(self.rfile.read(int(self.headers["Content-Length"]))))
                answer(self, len(got))

            def log_message(self, *a):
                pass
        srv = http.server.ThreadingHTTPServer(("127.0.0.1", 0), H)
        threading.Thread(target=srv.serve_forever, daemon=True).start()
        return srv, got

    def test_no_server_is_told_unless_one_is_named(self):
        """No implicit server (pre-gate S13): with no --server, DRISHTI_SERVER or settings file nobody is told, whatever listens on
        localhost; the stamp is left for the next start. A named server is told."""
        import demo
        srv, got = self.server(lambda h, n: (h.send_response(201), h.end_headers()))
        old_env = os.environ.pop("DRISHTI_SERVER", None)
        try:
            with tempfile.TemporaryDirectory() as tmp:
                d = self.lake(None, tmp)
                d.a.data_dir = tmp
                note = d.tell_server()
                self.assertTrue((Path(tmp) / "bi-store" / demo.REBUILT_STAMP).is_file())
                d.a.data_dir = None
                self.assertIn("none named", d.tell_server())
                self.assertEqual(got, [])
                d.a.server = f"http://127.0.0.1:{srv.server_port}"
                d.tell_server()
                self.assertTrue(got, "a named server is told")
        finally:
            if old_env is not None:
                os.environ["DRISHTI_SERVER"] = old_env
            srv.shutdown()
            srv.server_close()
        self.assertIn("none named", note)

    def test_signal_once_tells_each_table_on_its_newest_date(self):
        def ok(h, n):
            h.send_response(201)
            h.end_headers()
        srv, got = self.server(ok)
        try:
            with tempfile.TemporaryDirectory() as tmp:
                note = self.lake(f"http://127.0.0.1:{srv.server_port}", tmp, once=True).tell_server()
        finally:
            srv.shutdown()
            srv.server_close()
        self.assertEqual(sorted((b["kind"], b["businessDate"]) for b in got), [("counterparty", "2026-10-20"), ("fx-spot", "2026-10-20")])
        self.assertIn("told: 2 data-load signals", note)
        self.assertIn("each table once", note)

    def test_a_signal_that_times_out_is_not_called_refused(self):
        import demo

        def slow_then_401(h, n):
            if n == 1:
                time.sleep(1.5)                                   # longer than the signal's time-out below
            h.send_response(401 if n == 2 else 201)
            h.end_headers()
            if n == 2:
                h.wfile.write(b"DRS-5010 missing bearer token")
        srv, got = self.server(slow_then_401)
        old = demo.SIGNAL_TIMEOUT
        demo.SIGNAL_TIMEOUT = 0.5
        try:
            with tempfile.TemporaryDirectory() as tmp:
                note = self.lake(f"http://127.0.0.1:{srv.server_port}", tmp).tell_server()
        finally:
            demo.SIGNAL_TIMEOUT = old
            srv.shutdown()
            srv.server_close()
        self.assertIn("took 2 of 4 data-load signals", note)
        self.assertIn("refused 1 (401", note)
        self.assertIn("loads:write", note)                    # a 401: the token hint
        self.assertIn("did not answer 1 within 0.5 s", note)
        self.assertNotIn("refused 2", note)

    def test_no_token_hint_when_nothing_was_refused(self):
        import demo

        def slow(h, n):
            time.sleep(1.0)
            h.send_response(201)
            h.end_headers()
        srv, got = self.server(slow)
        old = demo.SIGNAL_TIMEOUT
        demo.SIGNAL_TIMEOUT = 0.3
        try:
            with tempfile.TemporaryDirectory() as tmp:
                d = self.lake(f"http://127.0.0.1:{srv.server_port}", tmp, once=True)
                note = d.tell_server()
        finally:
            demo.SIGNAL_TIMEOUT = old
            srv.shutdown()
            srv.server_close()
        self.assertIn("did not answer 2", note)
        self.assertNotIn("refused", note)
        self.assertNotIn("loads:write", note)


if __name__ == "__main__":
    unittest.main()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
