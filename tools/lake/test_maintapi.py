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

"""The server's lake-maintenance entry (maintapi.py), as the Java service uses it: a verb, a JSON request, a JSON answer; the ownership
rule, the roots a request may name, settings and schedules in the one YAML, a timed schedule listed and fired, an after-build one due once, a run with
its progress file, its history, and a cancel file.

    python -m unittest tools/lake/test_maintapi.py
"""
import io
import json
import os
import sys
import tempfile
import unittest
from contextlib import redirect_stderr, redirect_stdout
from datetime import datetime
from pathlib import Path
from zoneinfo import ZoneInfo

sys.path.insert(0, str(Path(__file__).resolve().parent))
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import build  # noqa: E402
import maintapi  # noqa: E402
import yaml  # noqa: E402
import pytest

NY = ZoneInfo("America/New_York")


def quiet(fn, *a, **kw):
    with redirect_stdout(io.StringIO()), redirect_stderr(io.StringIO()):
        return fn(*a, **kw)


def _engine_here() -> bool:
    import javacmd
    return bool(os.environ.get("LAKE_CLASSPATH") or javacmd.server_jar(required=False))


class MaintApiTest(unittest.TestCase):

    def setUp(self):
        self._tmp = tempfile.TemporaryDirectory()
        self.tmp = Path(self._tmp.name)
        self.root = self.tmp / "lake"
        self.data = self.tmp / "data"
        for k, d in enumerate(("2026-10-14", "2026-10-15", "2026-10-16", "2026-10-14", "2026-10-15", "2026-10-16")):
            src = self.tmp / f"trade.{d}.{k}" / f"trade.{d}.jsonl"                    # the business date from the name (the load rules)
            src.parent.mkdir()
            src.write_text("\n".join(json.dumps({"TRADE_ID": f"T-{d}-{k}-{i}", "TRADE_DATE": d, "QUANTITY": i}) for i in range(20)))
            self.assertEqual(quiet(build.main, ["--from", str(src), "--lake", str(self.root), "--domain", "trading", "--kind", "trade", "--key", "TRADE_ID",
                                                "--engine", "deltalake", "--pack-name", "trading", "--mode", "append", "-q"]), 0)
        import pyarrow as pa
        from datetime import date
        from deltalake import write_deltalake
        write_deltalake(str(self.root / "risk" / "published"), pa.table({"id": ["A"], "doc": ["{}"], "business_date": pa.array([date(2026, 10, 16)], pa.date32())}),
                        partition_by=["business_date"])
        self.sel = {str(self.root): ["trading/trade"]}

    def tearDown(self):
        self._tmp.cleanup()

    def call(self, verb, req, cancel=None):
        req = {"roots": [str(self.root)], **req}
        i, o = self.tmp / "in.json", self.tmp / f"out-{verb}.json"
        i.write_text(json.dumps(req))
        argv = [verb, "--data", str(self.data), "--in", str(i), "--out", str(o)] + (["--cancel", str(cancel)] if cancel else [])
        self.assertEqual(maintapi.main(argv), 0)
        return json.loads(o.read_text())

    def figures(self):
        import laketables
        return [{**t, "lake": "demo", "root": str(self.root), "name": f"{t['domain']}.{t['kind']}"} for t in laketables.tables(self.root)]

    def test_overview_owner_and_a_foreign_table_read_only(self):
        o = self.call("overview", {"figures": self.figures()})
        by = {t["table"]: t for t in o["tables"]}
        self.assertTrue(by["trading/trade"]["owned"] and by["trading/trade"]["owner"]["pack"] == "trading")
        self.assertFalse(by["risk/published"]["owned"])
        self.assertIn("maintained by its publisher", by["risk/published"]["reason"])
        self.assertTrue(o["configFile"].endswith("lakes/lake-maintenance.yaml"))
        self.assertEqual(o["history"], [])
        self.assertEqual(self.call("check", {"tables": {str(self.root): ["risk/published"]}})["error"]["status"], 403)
        self.assertEqual(self.call("check", {"tables": {"/etc": ["trading/trade"]}})["error"]["status"], 400)

    def test_settings_and_schedules_live_in_the_shared_yaml(self):
        r = self.call("settings", {"tables": self.sel, "settings": {"keep-business-days": "260", "vacuum-hours": "24"}})
        self.assertTrue(r["warnings"] and "168" in r["warnings"][0])
        doc = yaml.safe_load((self.data / "lakes" / "lake-maintenance.yaml").read_text())
        self.assertEqual(doc["lakes"][0]["tables"]["trading/trade"], {"keep-business-days": 260, "vacuum-hours": 24})
        self.assertEqual(self.call("settings", {"tables": self.sel, "settings": {"keep-business-days": "-3"}})["error"]["status"], 400)
        # the server reads the time (days and time, cron text, after-build) and hands it over as ``when``, or why it cannot as ``whenError``
        add = lambda name, **time: self.call("schedule-add", {"body": {"name": name, "tables": self.sel}, "by": "ash", "roles": ["admin"], **time})  # noqa: E731
        self.assertEqual(add("nightly", when="30 2 * * 2,3,4,5,6")["when"], "30 2 * * 2,3,4,5,6")
        self.assertEqual(add("nightly", when="after-build")["error"]["status"], 409)
        self.assertEqual(add("bad", whenError="the minute is 0 to 59")["error"]["status"], 400)
        self.assertEqual(add("none")["error"]["status"], 400)
        self.assertTrue(self.call("schedule-pause", {"root": str(self.root), "name": "nightly", "paused": True})["paused"])
        self.assertEqual(self.call("schedule-pause", {"root": "/etc", "name": "nightly", "paused": True})["error"]["status"], 400)
        self.assertEqual(self.call("schedule-delete", {"root": str(self.root), "name": "none"})["error"]["status"], 404)
        self.assertTrue(self.call("schedule-delete", {"root": str(self.root), "name": "nightly"})["deleted"])

    def test_a_timed_schedule_is_listed_with_its_last_fire_and_fired_and_after_build_is_due_once(self):
        add = lambda name, when: self.call("schedule-add", {"body": {"name": name, "tables": self.sel}, "by": "ash", "roles": ["admin"], "when": when})  # noqa: E731
        add("nightly", "30 2 * * 2,3,4,5,6")
        add("after", "after-build")
        now = lambda *a: datetime(*a, tzinfo=NY).isoformat()                      # noqa: E731
        d = self.call("due", {"now": now(2026, 10, 15, 12, 0)})
        self.assertEqual(d["due"], [])                                          # new: remembered
        self.assertEqual([(t["name"], t["when"], t["since"]) for t in d["timed"]], [("nightly", "30 2 * * 2,3,4,5,6", now(2026, 10, 15, 12, 0))])
        f = self.call("fire", {"root": str(self.root), "name": "nightly", "now": now(2026, 10, 16, 2, 30)})["fire"]
        self.assertEqual((f["schedule"], f["tables"], f["by"]), ("nightly", ["trading/trade"], "ash"))
        self.assertIsNone(self.call("fire", {"root": str(self.root), "name": "after"})["fire"])     # not a timed schedule
        import ownership                                                        # a later build's record (its stamps are whole seconds: one is written here)
        ownership.record(self.root, {"table": str(self.root / "trading" / "trade"), "finishedAt": "2099-01-01T00:00:00+00:00"})
        d = self.call("due", {"now": now(2026, 10, 17, 9, 0)})
        self.assertEqual([x["schedule"] for x in d["due"]], ["after"])           # a table was built again
        self.assertEqual(d["timed"][0]["since"], now(2026, 10, 16, 2, 30))      # where a catch-up starts: its last fire
        self.assertEqual(self.call("due", {"now": now(2026, 10, 17, 9, 1)})["due"], [])   # once

    @pytest.mark.needs_jar
    @unittest.skipUnless(_engine_here(), "a run starts Lake's LakeMaintain: needs the server's exec jar in lib/ (drishti.py build jar) or LAKE_CLASSPATH")
    def test_a_run_keeps_progress_history_and_signals_and_a_cancel_file_stops_it(self):
        dry = self.call("run", {"id": "r1", "by": "ash", "tables": self.sel, "dryRun": True})          # run writes its progress file
        out = json.loads((self.tmp / "out-run.json").read_text())
        self.assertEqual((out["state"], out["entry"]["outcome"]), ("done", "ok"))
        t = out["results"][0]
        self.assertEqual((t["before"]["files"], t["dryRun"]), (6, True))
        self.assertLess(t["estimate"]["files"], 6)                                                      # the small files of a date become fewer
        self.assertEqual(out["signals"], [])
        self.call("run", {"id": "r2", "by": "ash", "tables": self.sel})
        real = json.loads((self.tmp / "out-run.json").read_text())
        self.assertEqual((real["state"], real["results"][0]["after"]["files"]), ("done", t["estimate"]["files"]))     # the estimate is what the run did
        (s,) = real["signals"]
        self.assertEqual((s["pack"], s["body"]["kind"], s["body"]["businessDate"], s["body"]["rows"], s["body"]["source"]),
                         ("trading", "trade", "2026-10-16", 40, "lake maintain"))
        hist = self.call("overview", {"figures": []})["history"]
        self.assertEqual([h["dryRun"] for h in hist], [False, True])
        self.assertEqual(hist[0]["by"], "ash")
        stop = self.tmp / "cancel"
        stop.write_text("")
        self.call("run", {"id": "r3", "by": "ash", "tables": self.sel}, cancel=stop)
        self.assertEqual(json.loads((self.tmp / "out-run.json").read_text())["state"], "cancelled")


if __name__ == "__main__":
    unittest.main()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
