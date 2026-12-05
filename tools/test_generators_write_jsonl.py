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

"""The guard of the data standard (2.9.4, docs/guides/DATA_GUIDE.md): every generator under tools/ writes JSON Lines and nothing
else as data. Generating and loading are separate steps, so a generator never writes Delta, Parquet, CSV or a JSON array of records.

Two checks:
* run the cheap generators into a temporary folder and look at every file they write (comswap_synth, note_synth, make_trades,
  bulk_trades --no-lake, make_data --lake --no-load and its feed, samplegen/lake.py --no-load, a retired pack's make.py with
  DRISHTI_PACKS_OUT, the samples and Sutra-case writers): every data file is .jsonl or .jsonl.gz and every line one JSON object;
* read the source of every generator (the GENERATORS globs) for what a data write would look like: a Delta or Parquet writer, a CSV
  writer, or a file written under a .csv, .tsv, .parquet, .ndjson or .json name that is not on the allow-list below.

The allow-list is what is not data and stays as it is: manifests, application state, download caches, test oracles, map GeoJSON,
run reports, the Iceberg conformance fixtures, the loaders (they write the stores, which is their job) and human-facing exports.

    python3 -m unittest -q tools/test_generators_write_jsonl.py
"""
from __future__ import annotations

import gzip
import json
import os
import re
import subprocess
import tarfile
import sys
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PY = sys.executable

#: the generators whose source is read (data generators; tests and fixtures under them are skipped)
GENERATORS = ["tools/packgen/**/*.py", "tools/samplegen/*.py", "tools/testdata/*.py", "tools/realdata/*.py", "tools/loaders/common/*.py", "tools/loaders/external/*.py", "tools/loaders/news/*.py",
              "tools/sutragen.py", "tools/schemapack.py", "tools/bench/trades.py", "tools/convertcmd.py", "tools/pvgen/*.py",
              "modules/*/packs/*/tools/*.py", "modules/banking/packs/*/tools/*.py", "config/packs/*/*/tools/*.py",
              "examples/packs/*/tools/*.py"]

#: files that write a store on purpose: the loaders (generating and loading are separate steps; these are the loading step)
LOADERS = {"tools/samplegen/layout.py", "tools/samplegen/load_rows.py"}

#: written file names that are not data: manifests, state, download caches, test oracles and run summaries (they stay as they are)
ALLOWED_NAMES = {"MANIFEST.json", "manifest.json", "meta.json", "cache-index.json", "testdata.yaml", "trackers.json", "factbook_ref.json",
                 "fetch.json", "rr.json", "wikidata.json", "reference.json", "last-run.json", "help-coverage.txt", "expect.yaml",
                 "index.json"}   # index.json: the recorded responses' index (request key -> raw response file) of a feed's test fixtures
                                 # (tools/loaders/common/publicsector.py Recorder), a manifest like cache-index.json, not data

#: non-data files a pack generator writes beside its samples (the pack itself, its docs)
NON_DATA_SUFFIXES = (".yaml", ".yml", ".md", ".txt", ".sutra.yaml", ".svg", ".png", ".jpg", ".html", ".css", ".js", ".py")

#: exempt from the rule altogether, with the reason (docs/guides/DATA_GUIDE.md › Data formats: JSON Lines is the standard, section 5)
EXEMPT = {"tools/iceberg/fixtures.py": "writes real Iceberg tables: it tests the Iceberg reader itself",
          "tools/packgen/designer_job.py": "the Pack designer job's answers to the console page (analysis.json, mapping.json, result.json beside "
                                           "request.json and status.json): one JSON document each, not data records",
          "tools/packi18n.py": "a translation sheet for people (CSV), not data",
          "tools/historycmd.py": "human-facing export (--csv beside --jsonl)",
          "tools/biruns.py": "human-facing export (csv beside jsonl)"}

FORBIDDEN_CALL = re.compile(r"write_deltalake\(|write_days\(|write_partition\(|write_file\(|\.to_parquet\(|pq\.write_table\(|csv\.writer\(|"
                            r"csv\.DictWriter\(")
WRITE_CALL = re.compile(r"write_text\(|write_bytes\(|open\([^)]*['\"](?:w|wt|wb|a|at|x)['\"]|json\.dump\(")
DATA_NAME = re.compile(r"['\"]([^'\"]*\.(?:csv|tsv|json|parquet|ndjson))['\"]")
FILE_MAP = re.compile(r"\[[^\]]*['\"][^'\"]*\.(?:json|csv|parquet|tsv)['\"]\]\s*=[^=]")


def data_files(folder: Path) -> list[Path]:
    return sorted(p for p in folder.rglob("*") if p.is_file() and not p.name.endswith(NON_DATA_SUFFIXES) and p.name not in ALLOWED_NAMES)


class SourceRule(unittest.TestCase):
    def test_no_generator_writes_a_data_file_other_than_jsonl(self):
        files = sorted({f for g in GENERATORS for f in ROOT.glob(g)})
        self.assertGreater(len(files), 50)
        bad = []
        for f in files:
            rel = f.relative_to(ROOT).as_posix()
            if f.name.startswith("test_") or "/tests/" in rel or rel in LOADERS or rel in EXEMPT:
                continue
            for n, line in enumerate(f.read_text(encoding="utf-8").splitlines(), 1):
                code = line.split("#", 1)[0]
                if FORBIDDEN_CALL.search(code) or FILE_MAP.search(code):
                    bad.append(f"{rel}:{n}: {line.strip()[:120]}")
                elif WRITE_CALL.search(code):
                    names = [Path(m.group(1)).name for m in DATA_NAME.finditer(code)]
                    if any(n_ not in ALLOWED_NAMES for n_ in names):
                        bad.append(f"{rel}:{n}: {line.strip()[:120]}")
        self.assertEqual(bad, [], "a generator writes data that is not JSON Lines (DATA_GUIDE.md); write .jsonl and load it as a "
                                  "separate step, or add a non-data file to ALLOWED_NAMES with a reason")


class RunTheGenerators(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.d = Path(self.tmp.name)

    def tearDown(self):
        self.tmp.cleanup()

    def run_tool(self, *args, env=None, timeout=600):
        # the data folder is the test's own: a generator that writes beside its rows (make_data.py's feed, <data>/feeds/fixing.jsonl) never
        # reaches the repository's data/
        r = subprocess.run([PY, *map(str, args)], cwd=ROOT, capture_output=True, text=True, timeout=timeout,
                           env={**os.environ, "DRISHTI_DATA_DIR": str(self.d), **(env or {})})
        self.assertEqual(r.returncode, 0, r.stdout[-2000:] + r.stderr[-2000:])
        return r

    def assert_jsonl(self, folder: Path, at_least: int = 1):
        files = data_files(folder)
        self.assertGreaterEqual(len(files), at_least, f"nothing written under {folder}")
        for f in files:
            if f.name.endswith(".tar"):                      # a tar of <table>/<YYYY-MM-DD>/ JSON Lines (DATA_LAKE_GUIDE.md): its members
                import io
                import tarfile
                with tarfile.open(f) as t:
                    for m in t.getmembers():
                        self.assertTrue(m.name.endswith((".jsonl", ".jsonl.gz")) and m.name.count("/") == 2, f"{f.name}!/{m.name}")
                        data = t.extractfile(m).read()
                        text = gzip.decompress(data) if m.name.endswith(".gz") else data
                        for line in io.BytesIO(text).read().decode("utf-8").splitlines():
                            if line.strip():
                                self.assertIsInstance(json.loads(line), dict, f"{f.name}!/{m.name} is not JSON Lines")
                continue
            self.assertTrue(f.name.endswith((".jsonl", ".jsonl.gz")), f"{f.relative_to(folder)} is not JSON Lines")
            opener = gzip.open if f.name.endswith(".gz") else open
            with opener(f, "rt", encoding="utf-8") as fh:
                for n, line in enumerate(fh, 1):
                    if line.strip():
                        self.assertIsInstance(json.loads(line), dict, f"{f.name}:{n} is not one JSON object")

    def test_the_synthetic_exports(self):
        out = self.d / "synth"
        out.mkdir()
        self.run_tool("tools/packgen/comswap_synth.py", "--deals", "3", "--out", out / "deals.jsonl")
        self.run_tool("tools/packgen/note_synth.py", "--notes", "2", "--out", out / "notes.jsonl")
        self.assert_jsonl(out, 2)

    def test_the_stand_in_pricing_system(self):
        """tools/pvgen (VAR_GUIDE.md section 15.12): the intraday batches as JSON Lines, loaded only with --lake."""
        self.run_tool("tools/pvgen/intraday.py", "--batches", "2", "--trades-per-batch", "4", "--out", self.d / "pv")
        self.run_tool("tools/pvgen/intraday.py", "--batches", "1", "--trades-per-batch", "3", "--grain", "position", "--gzip",
                      "--out", self.d / "pv-positions")
        self.assert_jsonl(self.d / "pv", 2)
        self.assert_jsonl(self.d / "pv-positions")

    def test_the_trade_books(self):
        self.run_tool("tools/packgen/trades/make_trades.py", "--trades", "3", "--days", "1", "--systems", "ENDUR", "--out", self.d / "trades")
        self.run_tool("tools/samplegen/bulk_trades.py", "--trades", "20", "--days", "1", "--workers", "1", "--no-lake", "--out", self.d / "bulk",
                      "--root", self.d / "lake")
        self.assert_jsonl(self.d / "trades")
        self.assert_jsonl(self.d / "bulk")
        self.assertFalse((self.d / "lake").exists(), "bulk_trades --no-lake loaded the lake")

    def test_the_banking_history_and_feed_are_rows_then_loaded(self):
        self.run_tool("tools/packgen/banking/make_data.py", "--lake", self.d / "delta", "--no-load", "--days", "1", "--rows", self.d / "rows",
                      "--data-dir", self.d)
        self.assert_jsonl(self.d / "rows", 2)
        self.assert_jsonl(self.d / "feeds")
        self.assertFalse((self.d / "delta").exists(), "the generator wrote the lake itself")
        self.run_tool("tools/samplegen/lake.py", "--samples", "examples/packs/finance/samples", "--root", self.d / "delta2", "--domain", "finance",
                      "--days", "1", "--as-of", "2026-09-30", "--no-load", "--rows", self.d / "rows2")
        self.assert_jsonl(self.d / "rows2", 2)

    def test_the_store_loaders_rows_are_tars_of_kind_and_date_folders(self):
        """The load rules (docs/guides/DATA_LAKE_GUIDE.md): rows of several kinds or days go in a tar of <kind>/<YYYY-MM-DD>/
        folders, each row in its own date's folder; a plain file is one kind and one day."""
        (self.d / "store").mkdir()
        self.run_tool("tools/packgen/banking/make_data.py", "--jsonl", self.d / "store" / "banking.tar")
        self.run_tool("tools/samplegen/bulk_trades.py", "--trades", "20", "--days", "2", "--workers", "1", "--jsonl", self.d / "store" / "bulk.tar")
        self.assert_jsonl(self.d / "store", 2)
        for tar in ("banking.tar", "bulk.tar"):
            with tarfile.open(self.d / "store" / tar) as t:
                for m in t.getmembers():
                    kind, day, _ = m.name.split("/")
                    for line in t.extractfile(m).read().decode().splitlines():
                        row = json.loads(line)
                        self.assertEqual((row["kind"], row["date"][:10]), (kind, day), f"{tar}!/{m.name}")
        r = subprocess.run([PY, "tools/samplegen/bulk_trades.py", "--trades", "5", "--days", "2", "--jsonl", str(self.d / "two.jsonl")],
                           cwd=ROOT, capture_output=True, text=True, timeout=300)
        self.assertNotEqual(r.returncode, 0)
        self.assertIn("tar", r.stderr)
        r = subprocess.run([PY, "tools/packgen/banking/make_data.py", "--jsonl", str(self.d / "banking.jsonl")],
                           cwd=ROOT, capture_output=True, text=True, timeout=300, env={**os.environ, "DRISHTI_DATA_DIR": str(self.d)})
        self.assertNotEqual(r.returncode, 0, "several kinds and days in one plain file")

    def test_a_pack_generator_writes_jsonl_samples_and_sutra_cases(self):
        self.run_tool("tools/packgen/genomics/make.py", env={"DRISHTI_PACKS_OUT": str(self.d / "packs")})
        pack = next(self.d.glob("packs/*/genomics-fixture"))             # written in its domain's folder, <out>/<domain>/genomics-fixture
        self.assert_jsonl(pack / "samples", 3)
        self.assertTrue((pack / "samples" / "catalog.jsonl").is_file())
        if (pack / "tests").is_dir():
            self.assert_jsonl(pack / "tests")

    def test_the_writers_of_samples_and_cases(self):
        sys.path.insert(0, str(ROOT / "tools" / "packgen" / "common"))
        import packsamples
        import sutracases
        names = packsamples.files({"trade": {"T-1": {"TRADE_ID": "T-1"}}}, [{"kind": "trade", "id": "T-1", "title": "T-1", "subtitle": ""}])
        self.assertEqual(sorted(names), ["catalog.jsonl", "trade.jsonl"])
        self.assertEqual(json.loads(sutracases.text([("T-1", {"TRADE_ID": "T-1"})]))["case"], "T-1")


if __name__ == "__main__":
    unittest.main()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['module', 'module_genomics']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
