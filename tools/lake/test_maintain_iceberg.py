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

"""Iceberg lakes in lake maintain and Admin -> Lakes (Delta stays the default): the Iceberg tables found beside Delta ones and listed with
their format, the command each gets (the floor of the risk domains raised and passed as --floor-days, orphan files at 72 hours at least,
a dry run), the ownership rule, the history; and, where Java and the server's exec jar (or LAKE_CLASSPATH) are at hand, a real
table built with lake build --format iceberg, an orphan listed by a dry run and removed by the run.

    python3 -m pytest tools/lake/test_maintain_iceberg.py -q
"""
import io
import json
import os
import subprocess
import sys
import tempfile
import time
import unittest
from contextlib import redirect_stderr, redirect_stdout
from datetime import date
from pathlib import Path
from unittest import mock

sys.path.insert(0, str(Path(__file__).resolve().parent))
import build  # noqa: E402
import lakeconfig  # noqa: E402
import laketables  # noqa: E402
import maintain  # noqa: E402
import maintain_iceberg  # noqa: E402
import maintconfig  # noqa: E402
import ownership  # noqa: E402
from test_vectors import iceberg_loader  # noqa: E402
import pytest


def quiet(fn, *a, **kw):
    with redirect_stdout(io.StringIO()), redirect_stderr(io.StringIO()):
        return fn(*a, **kw)


def fake_table(root: Path, name: str, days=("2026-10-15", "2026-10-16"), owned: bool = True) -> Path:
    """An Iceberg table's folders as the loader leaves them: a metadata file whose current snapshot counts rows and files, a data folder a
    business date."""
    t = root / name
    (t / "metadata").mkdir(parents=True)
    snap = {"snapshot-id": 7, "timestamp-ms": 1_790_000_000_000, "summary": {"operation": "overwrite", "total-records": "40", "total-data-files": "2"}}
    (t / "metadata" / "v2.metadata.json").write_text(json.dumps({"format-version": 2, "table-uuid": "u-1", "location": str(t),
                                                                 "current-snapshot-id": 7, "snapshots": [snap]}))
    (t / "metadata" / "version-hint.text").write_text("2")
    for d in days:
        (t / "data" / f"business_date={d}").mkdir(parents=True)
        (t / "data" / f"business_date={d}" / "00000-a.parquet").write_bytes(b"x" * 100)
    if owned:
        ownership.record(root, {"table": str(t), "pack": "market-risk", "kind": name.split("/")[1], "finishedAt": "2026-10-16T10:00:00", "run": "r1"})
    return t


class FoundAndListedTest(unittest.TestCase):

    def test_an_iceberg_table_is_listed_with_its_format_beside_delta_ones(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            fake_table(root, "risk/pnl-vector")
            got = laketables.tables(root)
            self.assertEqual([t["table"] for t in got], ["risk/pnl-vector"])
            t = got[0]
            self.assertEqual((t["format"], t["rows"], t["files"], t["dates"], t["latestDate"]), ("iceberg", 40, 2, 2, "2026-10-16"))
            self.assertEqual(laketables.detail(root / "risk" / "pnl-vector")["format"], "iceberg")
            self.assertEqual(maintain_iceberg.tables(str(root), ["*"]), [str(root / "risk" / "pnl-vector")])
            self.assertEqual(maintain_iceberg.tables(str(root), ["trading"]), [])


class CommandTest(unittest.TestCase):

    def command(self, conf, dry=False, floor=0):
        with mock.patch("stores.loader_command", lambda data, jar=None, java=None, main=None: ["<launcher>", main]):
            return maintain.lake_command("/l/risk/pnl-vector", conf, date(2026, 10, 16), dry, False, floor, bool(conf.get("compact")),
                                         Path("/d"), fmt="iceberg")

    def test_the_current_metadata_is_found_as_the_java_engine_finds_it(self):
        import gzip
        import json
        with tempfile.TemporaryDirectory() as tmp:
            m = Path(tmp) / "t" / "metadata"
            m.mkdir(parents=True)
            (m / "v1.metadata.json").write_text(json.dumps({"v": 1}), encoding="utf-8")
            (m / "v2.gz.metadata.json").write_bytes(gzip.compress(json.dumps({"v": 2}).encode()))
            (m / "version-hint.text").write_text("2", encoding="utf-8")
            self.assertEqual(maintain_iceberg.current_metadata(m.parent), {"v": 2})     # the hint names a gzip-compressed version
            (m / "version-hint.text").unlink()
            self.assertEqual(maintain_iceberg.current_metadata(m.parent), {"v": 2})     # no hint: the highest version
            c = Path(tmp) / "c" / "metadata"                                            # a catalog's NNNNN-uuid names (pyiceberg, JDBC, Glue)
            c.mkdir(parents=True)
            for n in (1, 3, 2):
                (c / f"0000{n}-6418b978-aec7-43d5-b905-ef8a020e82db.metadata.json").write_text(json.dumps({"v": n}), encoding="utf-8")
            self.assertEqual(maintain_iceberg.current_metadata(c.parent), {"v": 3})

    def test_the_settings_become_the_maintenance_options(self):
        cmd = self.command({"keep-business-days": 260, "compact": True, "vacuum-hours": 168,
                            "storage-options": {"AWS_ENDPOINT_URL": "http://127.0.0.1:9000", "AWS_REGION": "us-east-1"}}, dry=True, floor=2557)
        self.assertEqual(cmd[:2], ["<launcher>", maintain.LAKE_MAINTAIN])
        text = " ".join(cmd)
        for want in ("--lake /l --format iceberg --table risk/pnl-vector --as-of 2026-10-16 --json", "--keep-days 260", "--compact",
                     "--vacuum-hours 168", "--floor-days 2557", "--dry-run"):
            self.assertIn(want, text)
        none = " ".join(self.command({"vacuum-hours": None}))
        self.assertNotIn("--vacuum-hours", none)
        self.assertNotIn("--keep-days", none)

    def test_a_rest_catalog_lake_names_its_tables_and_is_refused_by_lake_maintain(self):
        glue = {"catalog": "rest", "uri": "https://glue.eu-west-2.amazonaws.com/iceberg", "catalog.rest.signing-name": "glue"}
        lake = {"root": "s3://b/iceberg", "format": "iceberg", "iceberg-settings": glue, "tables": {"risk/pnl-vector": {}}}
        self.assertEqual(maintain_iceberg.catalog_tables(lake, None), ["s3://b/iceberg/risk/pnl-vector"])
        self.assertEqual(maintain_iceberg.catalog_tables(lake, {"risk/x"}), ["s3://b/iceberg/risk/x"])
        self.assertIsNone(maintain_iceberg.catalog_tables({"root": "s3://b/iceberg"}, None))
        with self.assertRaisesRegex(RuntimeError, "REST catalog"):
            maintain_iceberg.maintain("s3://b/iceberg/risk/pnl-vector", {"iceberg-settings": glue}, date(2026, 10, 16), True)

    def test_the_floor_days_of_the_risk_domains(self):
        self.assertEqual(maintconfig.floor_days("risk/pnl-vector"), 2557)
        self.assertEqual(maintconfig.floor_days("risk-results/var-official"), 2557)
        self.assertEqual(maintconfig.floor_days("trading/trade_endur"), 0)
        self.assertEqual(maintconfig.floor_days("risk/x", {"risk": 0}), 0)

    def test_orphan_hours_is_retired_and_names_the_vacuum_window(self):
        for call in (lambda: maintconfig.clean_settings({"orphan-hours": "96"}),
                     lambda: maintconfig.from_lake_entry({"maintenance": {"orphan-hours": 96}}),
                     lambda: maintconfig.from_lake_entry({"orphan-hours": 96})):
            with self.assertRaisesRegex(ValueError, "orphan-hours is retired.*vacuum-hours"):
                call()


class RunTest(unittest.TestCase):
    """lake maintain over a lake with an Iceberg table: dispatched to the Iceberg maintenance with the floor, kept in the history."""

    def test_dispatch_floor_ownership_and_history(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp) / "ice"
            fake_table(root, "risk/pnl-vector")
            fake_table(root, "risk/published", owned=False)
            seen = []

            def fake_run(cmd, **kw):
                if any("LakesCli" in str(c) or "DrishtiLakeCli" in str(c) for c in cmd):      # the lake files read (config/lakes/): none here
                    return subprocess.CompletedProcess(cmd, 0, "{}\n", "")
                if "-XshowSettings:properties" in cmd:          # javacmd asking the JVM's version (when a lake reader is found)
                    return subprocess.CompletedProcess(cmd, 0, "", "java.specification.version = 21\n")
                seen.append(cmd)
                line = {"table": "risk/pnl-vector", "dryRun": "--dry-run" in cmd, "before": {"files": 2, "mb": 1.0, "dates": 2},
                        "after": {"files": 2, "mb": 1.0, "dates": 2, "latestDate": "2026-10-16", "latestRows": 20},
                        "keepDays": {"from": "2026-10-02", "dates": [], "rows": 0},
                        "vacuum": {"hours": 61368, "files": 1, "bytes": 10, "first": ["x"]}}
                return subprocess.CompletedProcess(cmd, 0, json.dumps(line) + "\n", "")
            cfg = {"lakes": [{"root": str(root), "format": "iceberg", "keep-business-days": 10, "vacuum-hours": 168}],
                   "history": str(Path(tmp) / "history.jsonl")}
            # no module brings a lake file here: the resolver (java -jar ... resolve --json, run by lakeconfig when the process has no cached answer and a
            # jar is built) is not asked, so the only command the fake sees is the maintenance's own
            with mock.patch("maintain_iceberg.subprocess.run", fake_run), mock.patch("stores.loader_command", lambda *a, **k: ["java"]), \
                    mock.patch.object(lakeconfig, "module_lake_files", lambda: []):
                report = quiet(maintain.run_detailed, cfg, True, date(2026, 10, 16))
            by = {t["name"]: t for t in report["tables"]}
            self.assertEqual(report["failures"], 0)
            self.assertIn("maintained by its publisher", by["risk/published"]["skipped"])     # the ownership rule, as for Delta
            t = by["risk/pnl-vector"]
            self.assertEqual(t["format"], "iceberg")
            self.assertTrue(any("raised to 1827" in n for n in t["retention-floor"]))         # 7 years of business dates
            self.assertEqual(len(seen), 1, seen)
            text = " ".join(seen[0])
            self.assertIn("--keep-days 1827", text)
            self.assertIn("--floor-days 2557", text)
            self.assertIn("--vacuum-hours 61368", text)                                       # vacuum-hours raised to 7 years too
            self.assertIn("--dry-run", text)
            self.assertEqual(t["vacuum"]["files"], 1)
            entry = maintain.history_entry(report, True, "admin")
            kept = {x["name"]: x for x in entry["tables"]}["risk/pnl-vector"]
            self.assertEqual((kept["format"], kept["vacuum"]["files"]), ("iceberg", 1))


@pytest.mark.needs_jar
@unittest.skipUnless(iceberg_loader(), "needs Java and the server's exec jar (or LAKE_CLASSPATH)")
class RealTableTest(unittest.TestCase):
    """A table lake build --format iceberg wrote: a dry run lists an old orphan and drops nothing, the run removes it."""

    def test_dry_run_then_run(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp) / "ice"
            os.environ["DRISHTI_ITEMS_STORE"] = str(Path(tmp) / "bi")
            try:
                src = Path(tmp) / "in"                             # one file a business date, dated by its name (the load rules)
                src.mkdir()
                for d in ("2026-10-14", "2026-10-15", "2026-10-16"):
                    (src / f"trade.{d}.jsonl").write_text("\n".join(json.dumps({"TRADE_ID": f"T-{d}-{i}", "TRADE_DATE": d, "QUANTITY": i})
                                                                    for i in range(10)))
                out, err = io.StringIO(), io.StringIO()      # a failure under load names its cause (the loader's own words), never a bare exit code
                with redirect_stdout(out), redirect_stderr(err):
                    code = build.main(["--from", str(src), "--lake", str(root), "--domain", "trading", "--kind", "trade", "--key", "TRADE_ID",
                                       "--format", "iceberg", "--pack-name", "trading", "-q", "--no-stamp"])
                self.assertEqual(code, 0, (out.getvalue() + err.getvalue())[-2000:])
            finally:
                os.environ.pop("DRISHTI_ITEMS_STORE", None)
            dead = root / "trading" / "trade" / "data" / "dead.parquet"
            dead.write_bytes(b"left by a load that died")
            old = time.time() - 200 * 3600                           # older than the vacuum window (168 h) and the 72 hours a file no snapshot names must outlive
            os.utime(dead, (old, old))
            cfg = {"lakes": [{"root": str(root), "keep-business-days": 1, "vacuum-hours": 168}], "history": str(Path(tmp) / "h.jsonl")}
            dry = quiet(maintain.run_detailed, cfg, True, date(2026, 10, 16), force_drop=True)
            t = dry["tables"][0]
            self.assertEqual(dry["failures"], 0, t)
            self.assertEqual((t["format"], t["vacuum"]["files"], t["retention"]["dates"]), ("iceberg", 1, ["2026-10-14"]))
            self.assertTrue(dead.exists())
            done = quiet(maintain.run_detailed, cfg, False, date(2026, 10, 16), force_drop=True)
            t = done["tables"][0]
            self.assertEqual(done["failures"], 0, t)
            self.assertEqual((t["vacuum"]["files"], t["retention"]["dates"], t["after"]["dates"]), (1, ["2026-10-14"], 2))
            self.assertFalse(dead.exists())


if __name__ == "__main__":
    unittest.main()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
