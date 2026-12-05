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

"""The us-equities pack's generator: make.py --check passes with no network and no cache, the annual values are read from XBRL facts
as documented, and the pack commits no prices, no index weights and no GICS."""
from __future__ import annotations

import json
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
from resolved import pack_dir, samples_dir  # noqa: E402  (where a pack is: the Java resolver's answer, not a literal path that a module move would break)
GEN = ROOT / "tools" / "packgen" / "us_equities"
PACK = pack_dir("us-equities")
SAMPLES = samples_dir("us-equities")                           # the pack's samples: the module\'s testdata/<pack>/samples
sys.path[:0] = [str(ROOT / "tools" / "loaders" / "external"), str(ROOT / "tools" / "loaders" / "common")]
from us_equities import F  # noqa: E402  (the generator's fetch.py by path: tools/realdata has a fetch module too)
sys.path.insert(0, str(ROOT / "tools" / "testdata"))
import publicsnap as SNAP  # noqa: E402  (the pack's data: data/testdata/us-equities/<kind>/)


def test_make_check_passes_without_a_cache(tmp_path):
    r = subprocess.run([sys.executable, str(GEN / "make.py"), "--check", "--cache", str(tmp_path / "none")], capture_output=True, text=True)
    assert r.returncode == 0, r.stdout + r.stderr
    assert "matches its generator" in r.stdout


def test_annual_values_take_a_year_long_10k_period_the_latest_filing_and_the_first_tag():
    facts = {"us-gaap": {
        "Revenues": {"units": {"USD": [
            {"start": "2023-01-01", "end": "2023-12-31", "val": 100, "form": "10-K", "filed": "2024-02-01", "accn": "a"},
            {"start": "2023-01-01", "end": "2023-12-31", "val": 101, "form": "10-K", "filed": "2025-02-01", "accn": "b"},   # restated: wins
            {"start": "2023-10-01", "end": "2023-12-31", "val": 30, "form": "10-K", "filed": "2024-02-01", "accn": "a"},    # a quarter: no
            {"start": "2024-01-01", "end": "2024-12-31", "val": 120, "form": "10-Q", "filed": "2025-02-01", "accn": "q"}]}},  # not a 10-K
        "SalesRevenueNet": {"units": {"USD": [
            {"start": "2022-01-01", "end": "2022-12-31", "val": 90, "form": "10-K", "filed": "2023-02-01", "accn": "c"},
            {"start": "2023-01-01", "end": "2023-12-31", "val": 999, "form": "10-K", "filed": "2024-02-01", "accn": "d"}]}}}}
    rows = F._annual(facts, ["Revenues", "SalesRevenueNet"], "USD", False)
    assert [(r["year"], r["value"], r["tag"]) for r in rows] == [(2022, 90, "SalesRevenueNet"), (2023, 101, "Revenues")]


def test_the_pack_commits_no_prices_weights_or_gics():
    snap = SNAP.TESTDATA / "us-equities"
    assert {p.name for p in snap.iterdir()} == {"us-company", "index-membership", "filing-feed", "filing", "financial-fact"}
    names = {p.name for p in SAMPLES.iterdir()}
    assert not any(n.startswith("price-history") for n in names)
    catalog = [json.loads(x) for x in (SAMPLES / "catalog.jsonl").read_text(encoding="utf-8").splitlines()]   # one entry a line
    assert {e["kind"] for e in catalog} <= {"us-company", "index-membership", "sic-sector", "filing-feed", "filing", "financial-fact"}
    cos = SNAP.kind_docs("us-equities", "us-company")
    assert len(cos) > 400
    assert not any(k in d for d in cos for k in ("PRICE", "CLOSE", "WEIGHT", "GICS", "MARKET_CAP"))
    assert all("WEIGHT" not in json.dumps(d) for d in SNAP.kind_docs("us-equities", "index-membership"))
    size = sum(p.stat().st_size for p in snap.rglob("*.jsonl.gz"))         # compressed
    assert size < 6_000_000, size
    assert sum(p.stat().st_size for p in SAMPLES.iterdir()) < 1_000_000   # reference documents only


def test_a_foreign_banks_annual_report_is_a_20f_or_40f_in_its_own_currency():
    facts = {"ifrs-full": {"Assets": {"units": {"CAD": [
        {"end": "2024-10-31", "val": 2_000, "form": "40-F", "filed": "2024-12-04", "accn": "a"},
        {"end": "2025-10-31", "val": 2_100, "form": "40-F", "filed": "2025-12-03", "accn": "b"},
        {"end": "2025-07-31", "val": 2_050, "form": "6-K", "filed": "2025-08-27", "accn": "q"}]}}}}     # a quarter's 6-K: no
    rows = F._annual(facts, ["Assets", "ifrs-full:Assets"], "USD", True)
    assert [(r["year"], r["value"], r["unit"], r["form"]) for r in rows] == [(2024, 2_000, "CAD", "40-F"), (2025, 2_100, "CAD", "40-F")]
    assert F._unit({"GBP/shares": [], "USD/shares": []}, "USD/shares") == "USD/shares"       # USD when the filer gives it
    assert F._unit({"GBP/shares": []}, "USD/shares") == "GBP/shares"


def test_the_bank_lists_are_in_the_pack_with_their_currencies():
    idx = {d["INDEX"]: d for d in SNAP.kind_docs("us-equities", "index-membership")}
    assert {"BANKS-US", "BANKS-CA", "BANKS-UK"} <= set(idx)
    assert {"RY", "TD", "BNS", "BMO", "CM"} <= {r["TICKER"] for r in idx["BANKS-CA"]["ROWS"]}
    assert {"HSBC", "BCS", "LYG", "NWG"} <= {r["TICKER"] for r in idx["BANKS-UK"]["ROWS"]}
    assert {"JPM", "BAC", "C", "WFC", "GS", "MS"} <= {r["TICKER"] for r in idx["BANKS-US"]["ROWS"]}
    cos = {d["TICKER"]: d for d in SNAP.kind_docs("us-equities", "us-company")}
    assert cos["RY"]["CURRENCY"] == "CAD" and cos["RY"]["ECONOMY"] == "ECON-CAN" and cos["RY"]["ASSETS"]
    assert cos["JPM"]["CURRENCY"] == "USD"


def test_the_index_members_are_what_the_tracking_etfs_hold(tmp_path):
    """S&P 500, Nasdaq-100 and Dow membership comes from SPY's, QQQ's and DIA's Form N-PORT (trackers.py), not Wikidata's out-of-date
    lists: Exxon Mobil and BlackRock are S&P 500 members, NVIDIA and Meta Nasdaq-100 members, and each index page names its filing."""
    docs = SNAP.read(ROOT / "data" / "testdata", "us-equities")
    idx = docs["index-membership"]
    members = {code: {r["TICKER"] for r in idx[code]["ROWS"]} for code in ("SP500", "NDX", "DJIA")}
    assert {"XOM", "BLK", "NVDA"} <= members["SP500"] and {"NVDA", "META", "CRWD"} <= members["NDX"] and len(members["DJIA"]) == 30
    for code, fund in (("SP500", "SPY"), ("NDX", "QQQ"), ("DJIA", "DIA")):
        assert f"SEC Form N-PORT of {fund}" in idx[code]["PROVENANCE"]["SOURCE"], code
    import importlib.util
    spec = importlib.util.spec_from_file_location("us_equities_trackers", GEN / "trackers.py")
    T = importlib.util.module_from_spec(spec)
    sys.modules["fetch"], old = F, sys.modules.get("fetch")
    try:
        spec.loader.exec_module(T)
    finally:
        if old is not None:
            sys.modules["fetch"] = old
    assert T._norm("LyondellBasell Industries NV") == T._norm("LyondellBasell Industries N.V.")
    assert T._norm("Travelers Cos Inc/The") == T._norm("TRAVELERS COS INC")
    assert T.extract(tmp_path / "no-funds", tmp_path, log=lambda *_: None) == {}, "no funds cache: keep what there is"


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
