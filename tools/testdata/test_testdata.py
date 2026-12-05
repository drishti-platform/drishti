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

"""Guards on the committed test data (data/testdata): small files, a manifest that matches them, 5,000 production-shaped trades per
source system with unique ids and real amendments, UPPER_SNAKE attributes everywhere, the six look-alike counterparties with their
netting sets, and NO real data: every counterparty is a fictitious CP- id, and when the user's real extracts are on this machine
(~/Downloads/endur.json, ComSwap.json) none of their trade ids or counterparty names appears anywhere in the test data. Stdlib and
PyYAML only.

    python3 -m unittest -q tools/testdata/test_testdata.py
"""
from __future__ import annotations

import json
import re
import sys
import unittest
from collections import Counter
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
TD = ROOT / "data" / "testdata"
sys.path.insert(0, str(ROOT / "tools" / "packgen" / "trades"))
sys.path.insert(0, str(ROOT / "tools" / "lake"))
sys.path.insert(0, str(ROOT / "tools"))
if str(ROOT / "tools") not in sys.path:
    sys.path.insert(0, str(ROOT / "tools"))
from make_testdata import pack_dir  # noqa: E402  (the Java resolver's answer, else an example pack: make_testdata.pack_dir)
import schema as TS  # noqa: E402
import feedfiles as FF  # noqa: E402  (our dated files and tars: DATA_LAKE_GUIDE.md section 5.2)
import lakewheel  # noqa: F401  (the drishti-lake wheel on the path: tools/lake/lakewheel.py)
from drishti_lake import filedate  # noqa: E402

UPPER = re.compile(r"^[A-Z][A-Z0-9_]*$")
REAL = [Path.home() / "Downloads" / "endur.json", Path.home() / "Downloads" / "ComSwap.json"]
LOOKALIKES = ("CP-VAULTGUARD", "CP-HARBOURLINE-LDN", "CP-HOUSE", "CP-METROEX", "CP-PRAIRIEGAS", "CP-NORTHPLAINS")


def manifest() -> dict:
    import yaml
    return yaml.safe_load((TD / "testdata.yaml").read_text(encoding="utf-8"))


def lines(path):
    """The documents of a file, a folder of feed files (every date), or a feedfiles.Part."""
    if hasattr(path, "lines"):
        for line in path.lines():
            yield json.loads(line)
        return
    for _day, line in FF.lines(path):
        yield json.loads(line)


def rebuild(folder: str, key: str, dates: list[str], upto: int | None = None) -> list[dict]:
    """The dataset's documents on day ``upto`` (default the last): the first day's snapshot, then each day's changes by key."""
    state: dict[str, dict] = {}
    parts = FF.read_table(TD / folder)
    for day in dates[: (len(dates) - 1 if upto is None else upto) + 1]:
        for p in parts.get(day, []):
            for d in lines(p):
                state[str(d[key])] = d
    return list(state.values())


def names(v):
    """Every key of a document, nested ones too; not inside `_meta` (the public-data packs' record metadata, as in their samples)."""
    if isinstance(v, dict):
        for k, x in v.items():
            if k == "_meta":
                continue
            yield k
            yield from names(x)
    elif isinstance(v, list):
        for x in v:
            yield from names(x)


@unittest.skipUnless((TD / "testdata.yaml").is_file(), "no data/testdata")
class TestData(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.m = manifest()
        cls.dates = cls.m["business-dates"]

    def test_files_are_small_and_the_whole_within_budget(self):
        files = [f for f in TD.rglob("*") if f.is_file() and f.name.endswith((".jsonl.gz", ".tar"))]
        big = [f"{f.relative_to(TD)} {f.stat().st_size / 1e6:.1f} MB" for f in files
               if f.stat().st_size > (25 if f.name.endswith(".tar") else 10) * 1024 * 1024]
        self.assertEqual(big, [], "a file above 10 MB (a tar of one date above 25 MB)")
        total = sum(f.stat().st_size for f in files)
        # sixty days, the VaR data's three business dates about 182 MB, the genomics showcase's two packs about 3 MB; GitHub refuses files
        # over 100 MB, none is over 25
        self.assertLess(total, 200e6, f"{total / 1e6:.1f} MB committed")
        self.assertEqual(sorted(p.name for p in TD.iterdir() if p.is_file()), ["README.md", "testdata.yaml"])

    def test_the_docs_quote_as_many_demo_tables_as_lake_demo_builds(self):
        """QA2-205: `lake demo` builds one table per dataset of the manifest; every doc that quotes its count says that many."""
        want = len({(d["pack"], d["kind"], d.get("table") or d.get("connector")) for d in self.m["datasets"]})     # one table each, a shared one (trades_shared) once
        said = re.compile(r"(?m)(?:Demo lake ready: [^\n]*?: |the same |each of the |`gleif` \(|`funds` \(|`civic` \(|minutes\), |\(943 s\): |^\s+)(\d+) (?:Delta )?tables")
        wrong = []
        for rel in ("data/testdata/README.md", "docs/DEPLOYMENT_AND_QA_GUIDE.md", "docs/guides/BUILD_GUIDE.md",
                    "docs/tutorials/01-first-15-minutes.md"):
            text = (ROOT / rel).read_text(encoding="utf-8")
            found = [int(n) for n in said.findall(text)]
            self.assertTrue(found, f"{rel} no longer quotes the count: update this test")
            wrong += [f"{rel}: {n} tables" for n in found if n != want]
        self.assertEqual(wrong, [], f"lake demo builds {want} tables")

    def test_the_manifest_matches_the_files_and_the_packs(self):
        import yaml
        self.assertEqual(len(self.dates), 60)
        packs = {}
        for ds in self.m["datasets"]:
            spec = packs.setdefault(ds["pack"], yaml.safe_load((pack_dir(ds["pack"]) / "pack.yaml").read_text(encoding="utf-8")))
            import packlake                                  # the connectors of the source modules (modules/source-*/connectors/delta.yaml)
            conn = packlake.with_modules(spec)["connectors"][ds["connector"]]
            self.assertEqual(conn["plugin"], "delta", ds)
            self.assertIn(ds["kind"], conn["kinds"], ds)
            if "samples" in ds:
                self.assertTrue((ROOT / ds["samples"]).is_dir(), ds)
                continue
            folder = TD / ds["folder"]
            # every file named by the load rules: <table>.<YYYY-MM-DD>.jsonl.gz, or a tar of <table>/<YYYY-MM-DD>/ folders
            for f in FF.files(folder):
                n = filedate.parse(f.name)
                self.assertIsNone(n.error, f"{ds['folder']}/{f.name}: {n.error}")
                self.assertTrue(n.tar or n.date is not None, f"{ds['folder']}/{f.name}: no date in its name")
            days = FF.read_table(folder)
            if "snapshot" in ds:
                self.assertEqual(sorted(f.name for f in FF.files(folder)), sorted(ds["files"]), ds["folder"])
                self.assertEqual(max(days), ds["captured"][:10], ds["folder"])
                continue
            if ds.get("dated-by"):                          # the VaR data: dated by its files, within the test data's days or before
                self.assertEqual(sorted(f.name for f in FF.files(folder)), sorted(ds["files"]), ds["folder"])
                self.assertEqual((min(days), max(days)), (ds["first-date"], ds["last-date"]), ds["folder"])
                self.assertLessEqual(ds["last-date"], self.dates[-1], ds["folder"])
                continue
            self.assertEqual(list(days), self.dates, ds["folder"])            # one file a day (a day without a change: an empty one)
            self.assertEqual(sorted(f.name for f in FF.files(folder)), sorted(f for d in ds["days"] for f in d["files"]), ds["folder"])
            self.assertTrue(days.get(self.dates[0]), ds["folder"])
        self.assertEqual({ds["pack"] for ds in self.m["datasets"]},
                         {"core", "market-data", "trading", "counterparty-risk", "market-risk", "world-economy", "news-and-markets",
                          "us-equities", "gleif", "funds", "compute-demo", "genomics", "genomics-showcase", "protein-engineering",
                          "central-banks", "national-statistics", "oecd", "world-development", "official-news", "gdelt-events"})

    def test_three_source_systems_of_5000_production_shaped_trades_amended_over_the_days(self):
        ids: list[str] = []
        for system in ("endur", "calypso", "murex"):
            last = rebuild(f"trades/{system}", "TRADE_ID", self.dates)
            first = {str(t["TRADE_ID"]): t for t in rebuild(f"trades/{system}", "TRADE_ID", self.dates, 0)}
            self.assertEqual(len(last), 5000, system)
            self.assertEqual({t["SOURCE_SYSTEM"] for t in last}, {system.upper()})
            problems = [p for t in last for p in TS.problems(t)]
            self.assertEqual(problems[:5], [], system)
            amended = [t for t in last if str(t["TRADE_ID"]) in first and t["TRADE_VERSION"] != first[str(t["TRADE_ID"])]["TRADE_VERSION"]]
            self.assertGreater(len(amended), 500, f"{system}: amendments across the days")
            self.assertGreater(len(last) - len(first), 0, f"{system}: trades booked after the first day")
            ids += [str(t["TRADE_ID"]) for t in last]
            if system == "endur":
                self.assertEqual(set(Counter(t["PRODUCT_TYPE"] for t in last)), {"ComSwap", "ComFut", "Cash", "CallNot", "Commodity"})
        self.assertEqual(len(ids), len(set(ids)), "trade ids unique across the systems")

    def test_a_days_change_follows_the_price_and_is_not_one_figure_every_day(self):
        """QA1-10: CHANGE_1D is the day's move of the walked price (equity PRICE, index LEVEL, FX MID), not the last day's figure on all."""
        for folder, key, price in (("market-data/equity", "TICKER", "PRICE"), ("market-data/equity-index", "INDEX_ID", "LEVEL"),
                                   ("market-data/fx-spot", "PAIR", "MID")):
            days = [{str(d[key]): d for d in rebuild(folder, key, self.dates, i)} for i in range(5)]
            some = sorted(days[0])[0]
            changes = {days[i][some]["CHANGE_1D"] for i in range(5)}
            self.assertGreater(len(changes), 3, f"{folder} {some}: {changes}")
            for i in range(1, 5):
                today, before = days[i][some], days[i - 1][some]
                self.assertAlmostEqual(today["CHANGE_1D"], today[price] / before[price] - 1, places=4, msg=f"{folder} {some} day {i}")

    def test_every_committed_data_file_is_gzipped_and_small(self):
        """Git hosts and a Windows checkout stay comfortable: every data file under data/testdata is gzipped JSON Lines, alone or in a
        plain tar (only the manifest and the README are not), and no file of rows is over 5 MB; a large kind is cut into parts
        (tools/testdata/publicsnap.py PART_BYTES), a date's parts one tar."""
        plain, big = [], []
        for f in sorted(TD.rglob("*")):
            if not f.is_file() or f.parent == TD and f.name in ("README.md", "testdata.yaml"):
                continue
            if f.name.endswith(".tar"):
                import tarfile
                with tarfile.open(f) as t:
                    for m in t.getmembers():
                        if not m.name.endswith(".gz"):
                            plain.append(f"{f.relative_to(TD)}!/{m.name}")
                        elif m.size > 5 * 1024 * 1024:
                            big.append(f"{f.relative_to(TD)}!/{m.name} ({m.size / 1e6:.1f} MB)")
            elif not f.name.endswith(".gz"):
                plain.append(str(f.relative_to(TD)))
            elif f.stat().st_size > 5 * 1024 * 1024:
                big.append(f"{f.relative_to(TD)} ({f.stat().st_size / 1e6:.1f} MB)")
        self.assertEqual(plain, [], "data files not gzipped")
        self.assertEqual(big, [], "data files over 5 MB: cut them into parts")

    def test_every_attribute_is_upper_snake(self):
        for ds in self.m["datasets"]:
            if "folder" not in ds or ds.get("native"):          # a mocked source system writes its own native style (tools/samplegen/src_*.py)
                continue
            got = FF.read_table(TD / ds["folder"])
            f = got[min(got)][0]                                # the first date's first file
            for n, d in enumerate(lines(f)):
                bad = sorted({k for k in names(d) if not UPPER.match(k)})
                self.assertEqual(bad, [], f"{ds['folder']}: {bad[:5]}")
                if n > 200:
                    break

    def test_the_lookalike_counterparties_with_netting_sets_of_endur_trades(self):
        cps = {d["COUNTERPARTY_ID"]: d for d in rebuild("core/counterparty", "COUNTERPARTY_ID", self.dates)}
        sets = {d["NETTING_SET_ID"]: d for d in rebuild("counterparty-risk/netting-set", "NETTING_SET_ID", self.dates)}
        endur = {str(t["TRADE_ID"]): t for t in rebuild("trades/endur", "TRADE_ID", self.dates)}
        for cp in LOOKALIKES:
            d = cps[cp]
            self.assertTrue(d["UEN"].startswith("UEN") and d["COUNTRY_OF_RISK"] and d["LEGAL_ENTITY"].startswith("LE-"), d)
            mine = [sets[s["ID"]] for s in d["NETTING_SETS"]]
            held = [t for s in mine for t in s["TRADE_IDS"] if t in endur]
            self.assertTrue(held, f"{cp}: a netting set holding ENDUR trades")
            self.assertTrue(all(endur[t]["COUNTERPARTY"] == cp for t in held))
        uens = [d["UEN"] for d in cps.values()]
        self.assertEqual(len(uens), len(set(uens)), "UEN unique")

    def latest_trades(self) -> dict[str, dict]:
        out = {}
        for system in ("endur", "calypso", "murex"):
            out.update({str(t["TRADE_ID"]): t for t in rebuild(f"trades/{system}", "TRADE_ID", self.dates)})
        return out

    def test_a_netting_set_holds_live_trades_only(self):
        """A cancelled or matured trade (its latest version in the booking system) is in no netting set's members or rows, so it
        neither nets nor drives exposure: the live statuses are the market-risk pack's live-statuses, VaR's (NEW, VALIDATED, AMENDED)."""
        trades = self.latest_trades()
        live = {"NEW", "VALIDATED", "AMENDED"}
        dead = []
        for s in rebuild("counterparty-risk/netting-set", "NETTING_SET_ID", self.dates):
            ids = set(s["TRADE_IDS"]) | {r["TRADE_ID"] for r in s.get("TRADES") or []}
            dead += [f"{s['NETTING_SET_ID']} {t} {trades[t]['TRADE_STATUS']}" for t in sorted(ids) if trades[t]["TRADE_STATUS"] not in live]
            self.assertEqual(s["TRADE_COUNT"], len(s["TRADE_IDS"]), s["NETTING_SET_ID"])
        self.assertEqual(dead[:5], [], f"{len(dead)} members not live")
        self.assertEqual(trades["CLY-4000879"]["TRADE_STATUS"], "CANCELLED")         # the Knowledge writer's case (2026-10-26)

    def test_a_valuation_values_the_trades_latest_version(self):
        """TVAL-<id> carries its trade's status and first-leg notional of the day: never an older version's (TVAL-1000001, AMENDED v7)."""
        trades = self.latest_trades()
        vals = rebuild("market-risk/trade-valuation", "VALUATION_ID", self.dates)
        wrong = [v["VALUATION_ID"] for v in vals if v["TRADE_STATUS"] != trades[str(v["TRADE_ID"])]["TRADE_STATUS"]]
        self.assertEqual(wrong[:5], [], f"{len(wrong)} valuations of an older status")
        v = next(v for v in vals if v["VALUATION_ID"] == "TVAL-1000001")
        t = trades["1000001"]
        self.assertEqual((v["TRADE_STATUS"], v["NOTIONAL"]), (t["TRADE_STATUS"], t["LEGS"][0]["NOTIONAL"]))
        # an earlier day: the valuation of that day values the version of that day
        i = len(self.dates) // 2
        then = {str(x["TRADE_ID"]): x for s in ("endur", "calypso", "murex") for x in rebuild(f"trades/{s}", "TRADE_ID", self.dates, i)}
        old = [v for v in rebuild("market-risk/trade-valuation", "VALUATION_ID", self.dates, i)]
        self.assertEqual([v["VALUATION_ID"] for v in old if v["TRADE_STATUS"] != then[str(v["TRADE_ID"])]["TRADE_STATUS"]][:5], [])

    def test_an_fx_spot_value_date_follows_its_business_date(self):
        """SPOT_DATE (T+2) and an IR curve's pillar maturities move with the day: the 2026-09-29 spot does not settle on 09-30's date."""
        last = {d["PAIR"]: d for d in rebuild("market-data/fx-spot", "PAIR", self.dates)}
        before = {d["PAIR"]: d for d in rebuild("market-data/fx-spot", "PAIR", self.dates, len(self.dates) - 2)}
        pair = "FX-EURUSD" if "FX-EURUSD" in last else sorted(last)[0]
        self.assertGreater(last[pair]["SPOT_DATE"], self.dates[-1])
        self.assertLess(before[pair]["SPOT_DATE"], last[pair]["SPOT_DATE"])
        self.assertGreater(before[pair]["SPOT_DATE"], self.dates[-2])

    def test_the_captured_market_snapshot_covers_every_company_and_topic(self):
        snaps = {ds["kind"]: ds for ds in self.m["datasets"] if "snapshot" in ds and ds["pack"] == "news-and-markets"
                 and ds["kind"] in ("quote", "news")}
        if not snaps:
            self.skipTest("no captured market snapshot (tools/testdata/capture_market.py)")
        self.assertEqual(set(snaps), {"quote", "news"})
        sys.path.insert(0, str(ROOT / "tools" / "testdata"))
        import capture_market as CM
        want = CM.targets(ROOT / "modules" / "news-and-events" / "packs" / "news-and-markets")
        for kind, ds in snaps.items():
            self.assertEqual((ds["pack"], ds["connector"]), ("news-and-markets", "news-store"))
            docs = {d[ds["key"]]: d for d in lines(TD / ds["folder"])}
            self.assertEqual(len(docs), ds["documents"])
            self.assertEqual(len(ds["files"]), 1, ds["files"])
            self.assertTrue(re.fullmatch(kind + r"\.\d{4}-\d{2}-\d{2}\.jsonl\.gz", ds["files"][0]), ds["files"])
            self.assertLess(ds["bytes"], 3 * 1024 * 1024, "keep the snapshot small")
            gone = [i for i in want[kind] if i not in docs]
            self.assertLessEqual(len(gone), len(want[kind]) // 10, f"{kind}: not captured {gone}")
            for d in docs.values():
                self.assertTrue(d["SNAPSHOT"].startswith("Snapshot captured ") and d["SNAPSHOT_CAPTURED_AT"].endswith("Z"), d[ds["key"]])
                self.assertIn("SNAPSHOT", d["PROVENANCE"])
        quotes = [d for d in lines(TD / snaps["quote"]["folder"])]
        self.assertTrue(all(len(q["HISTORY"]) >= 200 for q in quotes), "about a year of daily bars per company")

    def test_no_real_data_in_the_test_data(self):
        cps = {d["COUNTERPARTY_ID"] for d in rebuild("core/counterparty", "COUNTERPARTY_ID", self.dates)}
        self.assertTrue(all(c.startswith("CP-") for c in cps), sorted(c for c in cps if not c.startswith("CP-")))
        for system in ("endur", "calypso", "murex"):
            for t in rebuild(f"trades/{system}", "TRADE_ID", self.dates):
                self.assertTrue(str(t["COUNTERPARTY"]).startswith("CP-"), t["TRADE_ID"])
        real = [p for p in REAL if p.is_file()]
        if not real:
            self.skipTest("no real extract on this machine: the structural checks above stand alone")
        ids, parties = set(), set()
        for p in real:
            rows = json.loads(p.read_text(encoding="utf-8"))
            for t in rows if isinstance(rows, list) else [rows]:
                ids.add(str(t.get("TRADE_ID")))
                for f in ("COUNTERPARTY", "ORIGINAL_COUNTERPARTY"):
                    if t.get(f):
                        parties.add(str(t[f]))
        ours = {str(t["TRADE_ID"]) for s in ("endur", "calypso", "murex") for t in lines(TD / "trades" / s)}
        self.assertEqual(sorted(ids & ours), [], "a real trade id is in data/testdata")
        needles = [json.dumps(p).encode() for p in parties]
        for folder in sorted({f.parent for f in TD.rglob("*") if f.is_file() and f.name.endswith((".jsonl.gz", ".tar"))}):
            for label, body in FF.contents(folder).items():
                hits = [n for n in needles if n in body]
                self.assertEqual(hits, [], f"{folder.relative_to(TD)}/{label} names a real counterparty")


if __name__ == "__main__":
    unittest.main()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['module', 'module_trading_systems']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
