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

"""Tests of `drishti.py dataload status|run|retry|undo` (docs/guides/DATA_LAKE_GUIDE.md section 3.1) against an in-process stand-in for
the server: the status as text and JSON, Load now started and skipped while a run loads, Retry, a retry of an unknown file (exit 1) and
the inbox off on every server (DRS-1020, exit 3)."""
import json
import pathlib
import sys
import threading
import unittest
from http.server import ThreadingHTTPServer

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
from test_drishti_cli import FakeServer, run  # noqa: E402

STATUS = {"on": True, "owner": True, "node": "drishti-main", "dir": "/srv/data/dataload", "interval": "PT10M",
          "nextCycleAt": "2026-11-03T15:10:00Z", "running": None,
          "lock": {"run": "20261103T150000Z-drishti-main", "node": "drishti-main", "pid": 4242, "heartbeat": "2026-11-03T15:01:00Z"},
          "waiting": [{"file": "trades-endur-2026-11-03.jsonl.gz", "size": 2_400_000, "modified": "2026-11-03T14:59:00Z",
                       "state": "not stable yet: changed less than 30 s ago"},
                      {"file": "positions.jsonl", "size": 120, "modified": "2026-11-03T14:00:00Z", "state": "no positions.jsonl.ready yet"}],
          "markersWithoutFile": ["gone.jsonl.ready"], "readyAll": False,
          "failed": [{"file": "mystery.jsonl", "day": "2026-11-03", "run": "20261103T140000Z-drishti-main",
                      "reason": "no routing rule matches mystery.jsonl"}],
          "cycles": [{"run": "20261103T150000Z-drishti-main", "trigger": "schedule", "started": "2026-11-03T15:00:00Z", "state": "done",
                      "files": [{"file": "a.jsonl", "outcome": "loaded",
                                 "dateNote": "2 rows of a.jsonl carried another date in BUSINESS_DATE; loaded under 2026-11-03 from the file name"},
                                {"file": "b.jsonl", "outcome": "loaded"},
                                {"file": "c.jsonl", "outcome": "duplicate"}], "notices": []},
                     {"run": "-", "trigger": "by a.sinha", "started": "2026-11-03T14:55:00Z", "state": "skipped",
                      "why": "run 20261103T144000Z-drishti-main still loading (15 min)", "files": [], "notices": []}],
          "board": {"waiting": [{"file": "trades-endur-2026-11-03.jsonl.gz", "rule": {"date": "2026-11-03 from the name"}}]}}


class Dataload(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.httpd = ThreadingHTTPServer(("127.0.0.1", 0), FakeServer)
        cls.url = f"http://127.0.0.1:{cls.httpd.server_address[1]}"
        threading.Thread(target=cls.httpd.serve_forever, daemon=True).start()

    @classmethod
    def tearDownClass(cls):
        cls.httpd.shutdown()

    def setUp(self):
        FakeServer.requests, FakeServer.routes = [], {}
        self.env = {"DRISHTI_SERVER": self.url, "DRISHTI_TOKEN": "drk_secret"}
        FakeServer.routes[("GET", "/api/v1/admin/dataload")] = (200, STATUS)

    def go(self, *argv):
        return run(*argv, env=self.env)

    def test_status_shows_the_waiting_files_the_failures_and_the_cycles(self):
        code, out, _ = self.go("dataload", "status")
        self.assertEqual(0, code, out)
        self.assertIn("data inbox on, node drishti-main, every PT10M, folder /srv/data/dataload", out)
        self.assertIn("folder lock held by drishti-main (process 4242)", out)
        self.assertRegex(out, r"trades-endur-2026-11-03\.jsonl\.gz\s+2\.3 MB\s+not stable yet")
        self.assertIn("gone.jsonl.ready", out)
        self.assertRegex(out, r"mystery\.jsonl\s+2026-11-03\s+no routing rule matches mystery\.jsonl")
        self.assertRegex(out, r"20261103T150000Z-drishti-main\s+done\s+1 duplicate, 2 loaded")
        self.assertRegex(out, r"-\s+skipped\s+run 20261103T144000Z-drishti-main still loading \(15 min\)")
        self.assertIn("business date: 2026-11-03 from the name", out)
        self.assertIn("2 rows of a.jsonl carried another date in BUSINESS_DATE; loaded under 2026-11-03 from the file name", out)

    def test_status_json_is_the_servers_answer(self):
        code, out, _ = self.go("dataload", "status", "--json")
        self.assertEqual(0, code)
        self.assertEqual(STATUS["failed"], json.loads(out)["failed"])

    def test_run_says_whether_a_cycle_started_or_a_run_still_loads(self):
        FakeServer.routes[("POST", "/api/v1/admin/dataload/run")] = (200, {"started": True, "by": "admin"})
        code, out, _ = self.go("dataload", "run")
        self.assertEqual(0, code)
        self.assertIn("Load now: a cycle started", out)
        self.assertIn("stability window (drishti.dataload.stable-seconds, 30 s by default", out)   # without --wait: says why a fresh file is not loaded yet
        self.assertIn("Add --wait", out)
        FakeServer.routes[("POST", "/api/v1/admin/dataload/run")] = (200, {"started": False, "by": "admin",
                                                                          "skipped": "skipped: run 20261103T150000Z-drishti-main still loading (3 min)"})
        code, out, _ = self.go("dataload", "run")
        self.assertEqual(0, code)
        self.assertIn("Load now: skipped: run 20261103T150000Z-drishti-main still loading (3 min) (runs never overlap", out)

    def test_run_wait_is_loud_about_rejected_rows_and_failures(self):
        import dataloadcli
        ok = {"run": "R1", "state": "done", "files": [{"file": "a.jsonl", "outcome": "loaded", "rows": 10, "rejected": 0}], "notices": []}
        self.assertEqual(0, dataloadcli.cycle_exit(ok)[0])
        why = "loaded with rejects: 2 of 12 rows rejected: no id (field 'TRADE_ID' is missing or empty) (2)"
        rej = {"run": "R2", "state": "done", "notices": ["b.jsonl: " + why],
               "files": [{"file": "b.jsonl", "outcome": "loaded", "rows": 10, "rejected": 2, "reason": why}]}
        code, lines = dataloadcli.cycle_exit(rej)
        self.assertEqual(2, code)
        text = "\n".join(lines)
        self.assertIn("2 of 12 rows rejected: no id", text)
        self.assertIn("exit 2: loaded WITH REJECTED ROWS", text)
        failed = {"run": "R3", "state": "done", "files": [{"file": "c.jsonl", "outcome": "failed", "reason": "bad"}] + rej["files"]}
        self.assertEqual(1, dataloadcli.cycle_exit(failed)[0])

    def test_retry_sends_the_file_and_an_unknown_one_exits_1(self):
        FakeServer.routes[("POST", "/api/v1/admin/dataload/retry")] = (200, {"file": "mystery.jsonl", "from": "failed/2026-11-03/r/mystery.jsonl",
                                                                            "to": "inbox/mystery.jsonl", "next": "the next cycle loads it (or Load now)"})
        code, out, _ = self.go("dataload", "retry", "mystery.jsonl")
        self.assertEqual(0, code, out)
        self.assertIn("mystery.jsonl: back in the inbox (from failed/2026-11-03/r/mystery.jsonl)", out)
        self.assertEqual({"file": "mystery.jsonl"}, json.loads(FakeServer.requests[-1][5]))
        FakeServer.routes[("POST", "/api/v1/admin/dataload/retry")] = (404, {"code": "DRS-1001", "detail": "DRS-1001 no failed file is named x"})
        code, _, err = self.go("dataload", "retry", "x.jsonl")
        self.assertEqual(1, code)
        self.assertIn("no failed file is named x.jsonl", err)

    def _ready_routes(self, checks):
        item = {"id": "i1", "file": "trade.2026-11-02.jsonl", "source": "upload", "state": "ready", "tar": False, "sha256": "ab" * 32, "rows": 2}
        table = {"table": "trade", "kind": "trade", "pack": "trading", "connector": None, "key": "TRADE_ID", "label": "trade · trade · trading"}
        FakeServer.routes[("GET", "/api/v1/admin/dataload/choices")] = (200, {"tables": [table]})
        FakeServer.routes[("POST", "/api/v1/admin/dataload/upload")] = (200, item)
        FakeServer.routes[("POST", "/api/v1/admin/dataload/ready/preview")] = (200, {"text": "table: trade\nmode: append\n", "errors": {}})
        FakeServer.routes[("POST", "/api/v1/admin/dataload/ready/check")] = (200, checks)
        FakeServer.routes[("POST", "/api/v1/admin/dataload/ready/push")] = (200, {"file": item["file"], "node": "drishti-main"})

    def test_ready_prints_the_text_uses_the_tables_list_and_stops_on_a_refusal(self):
        import tempfile
        with tempfile.TemporaryDirectory() as d:
            f = pathlib.Path(d) / "trade.2026-11-02.jsonl"
            f.write_text("{}\n")
            self._ready_routes({"checks": [{"status": "pass", "text": "every required field is there"}], "blocked": False, "tick": False})
            code, out, _ = self.go("dataload", "ready", "--file", str(f), "--table", "trade", "--push")
            self.assertEqual(0, code, out)
            self.assertIn("table: trade", out)
            self.assertIn("pushed trade.2026-11-02.jsonl", out)
            sent = json.loads([r for r in FakeServer.requests if "ready/push" in r[1]][-1][5])
            self.assertEqual(("trade", "trading", "append"), (sent["table"], sent["pack"], sent["mode"]))
            self._ready_routes({"checks": [{"status": "refused", "text": "DRS-5210 clash", "fix": "use replace"}], "blocked": True, "tick": False})
            pushes = len([r for r in FakeServer.requests if "ready/push" in r[1]])
            code, out, _ = self.go("dataload", "ready", "--file", str(f), "--push")
            self.assertEqual(1, code, out)
            self.assertIn("DRS-5210 clash", out)
            self.assertEqual(pushes, len([r for r in FakeServer.requests if "ready/push" in r[1]]))

    def test_undo_is_a_dry_run_unless_yes_and_names_the_loads_lake(self):
        answer = {"loadId": "20261107T101740.754-1.1", "lake": "risklake", "lakeFrom": "ledger", "undone": False,
                  "lines": [{"table": "risk/var-limit", "date": "2026-11-06", "removed": 26, "restored": 0, "replaced": False}],
                  "text": "would undo in risklake: 1 table date; confirm with the load id to undo"}
        FakeServer.routes[("POST", "/api/v1/admin/dataload/undo")] = (200, answer)
        code, out, _ = self.go("dataload", "undo", "20261107T101740.754-1.1")
        self.assertEqual(0, code, out)
        self.assertIn("risk/var-limit 2026-11-06: 26 rows removed", out)
        self.assertIn("would undo in risklake", out)
        self.assertEqual({"loadId": "20261107T101740.754-1.1"}, json.loads(FakeServer.requests[-1][5]))
        code, out, _ = self.go("dataload", "undo", "20261107T101740.754-1.1", "--yes", "--lake", "risklake")
        self.assertEqual(0, code, out)
        self.assertEqual({"loadId": "20261107T101740.754-1.1", "confirm": "20261107T101740.754-1.1", "lake": "risklake"},
                         json.loads(FakeServer.requests[-1][5]))

    def test_the_inbox_off_everywhere_exits_3(self):
        FakeServer.routes[("GET", "/api/v1/admin/dataload")] = (404, {"code": "DRS-1020", "engine": "dataload",
                                                                     "detail": "DRS-1020 Data inbox is not running on this server, and no other server of this cluster runs it."})
        code, _, err = self.go("dataload", "status")
        self.assertEqual(3, code, err)
        self.assertIn("Data inbox is not running on this server", err)


if __name__ == "__main__":
    unittest.main()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
