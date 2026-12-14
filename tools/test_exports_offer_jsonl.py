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

"""Every export and download offers JSON Lines (2.9.4, docs/guides/DATA_GUIDE.md › Data formats: JSON Lines is the standard, section 4): the server's export endpoints and
format parameters, the cluster's forwarding allow-list, the console's download routes (each CSV route has a .jsonl twin), every UI menu
and button that offers CSV or Excel, and the command-line flags. Read from the source, so a new export without JSONL fails here.

    python3 -m unittest -q tools/test_exports_offer_jsonl.py
"""
from __future__ import annotations

import os
import re
import unittest
from pathlib import Path

import pytest

pytestmark = pytest.mark.static   # a quick file check: the drill's gate runs it (TEST_HARNESS.md, "Quick file checks")

ROOT = Path(__file__).resolve().parents[1]
_SERVER_ROOTS = [ROOT / "kernel/drishti-server/src/main/java/com/ash/drishtiplatform/framework/server",
                 *sorted(ROOT.glob("capabilities/*/src/main/java/com/ash/drishtiplatform/framework/server"))]     # the server and its capability jars


class _ServerSources:
    """``SERVER / "pkg/File.java"``: the file under the server's own folder or the capability jar that holds its package."""

    def __truediv__(self, rel):
        for r in _SERVER_ROOTS:
            if (r / rel).exists():
                return r / rel
        return _SERVER_ROOTS[0] / rel


SERVER = _ServerSources()
CONSOLE = ROOT / "drishti-console"
_KIT = Path(os.environ.get("APP_TEST_RUPAKA") or ROOT.parent / "drishti-rupaka")
_SERVER_ROOTS += sorted(_KIT.glob("modules/*/java/*/src/main/java/com/ash/drishtiplatform/rupaka"))      # the rupaka module's controllers (statements, since i10)
PLUGIN = _KIT / "console-plugin" / "rupaka"      # the rupaka module's console part (pages, scripts): where the BI menus and buttons live since i10


def ui_file(rel: str) -> Path | None:
    """A console file by its path under ``drishti-console``: the console's own, else the rupaka console part's (``web/templates/x`` is ``templates/x`` there); None when neither exists."""
    mine = CONSOLE / rel
    if mine.exists():
        return mine
    theirs = PLUGIN / rel.removeprefix("web/")
    return theirs if theirs.exists() else None


def text(path: Path) -> str:
    return path.read_text(encoding="utf-8")


class Server(unittest.TestCase):
    #: file -> what proves JSON Lines is offered there
    WANT = {"api/SearchController.java": '@GetMapping(path = "/jsonl"',
            "analytics/items/sql/SqlController.java": 'case "jsonl" ->',
            "analytics/items/runs/RunsController.java": 'format.equals("jsonl")',
            "dist/ContentExporter.java": "JSONL(JsonlWriter.MEDIA_TYPE",
            "dist/StatementController.java": 'format.equals("jsonl")',
            "dist/SubscriptionService.java": '"html", "pdf", "xlsx", "jsonl"',
            "reports/ReportService.java": 'format.equals("jsonl")',
            "net/ViewForwardFilter.java": 'Set.of("csv", "jsonl", "compare")'}

    def test_every_server_export_offers_jsonl(self):
        for rel, proof in self.WANT.items():
            with self.subTest(rel):
                self.assertIn(proof, text(SERVER / rel))
        self.assertIn('"jsonl".equalsIgnoreCase(format)', text(SERVER / "analytics/items/runs/RunsController.java"))           # a stored result

    def test_the_compliance_export_is_jsonl(self):
        export = text(SERVER / "collab/compliance/ExportService.java")
        self.assertNotIn(".ndjson", export)
        for name in ("shares", "threads", "chains", "holds", "inbox", "outbox"):
            self.assertIn(f'"{name}.jsonl"', export)


class Console(unittest.TestCase):
    def test_every_csv_download_route_has_a_jsonl_twin(self):
        routes = []
        for f in sorted(list((CONSOLE / "routes").glob("*.py")) + list((CONSOLE / "plugins").glob("*/routes/*.py"))):   # the core's and each module's
            routes += re.findall(r'@router\.(?:get|post)\("([^"]+)"\)', text(f))
        csv = [r for r in routes if r.endswith(".csv")]
        self.assertGreaterEqual(len(csv), 4)
        for r in csv:
            with self.subTest(r):
                self.assertIn(r[:-4] + ".jsonl", routes, f"{r} has no .jsonl twin")
        self.assertIn("/export/search.{fmt}", routes)                         # one route for both
        self.assertIn('FORMATS = ("pdf", "png", "xlsx", "csv", "jsonl")', text(CONSOLE / "routes" / "dist_routes.py"))
        self.assertIn("def to_jsonl(", text(CONSOLE / "core" / "export.py"))

    #: every UI menu or button that offers CSV or Excel: the file and what proves JSON Lines is offered beside it
    UI = {"web/static/js/drishti_table-chart.js": "self.grid('jsonl')",
          "web/templates/terminal/pivot.html": 'data-pv-export="jsonl"',
          "web/static/js/drishti_rupaka-runs.js": "b('jsonl', 'Export JSONL')",
          "web/templates/rupaka/report.html": 'data-export-fmt="jsonl"',
          "web/static/js/drishti_rupaka-statement.js": "'.jsonl?page='",
          "web/templates/terminal/view.html": 'data-export-fmt="jsonl"',
          "web/templates/_macros/panels.html": 'data-export-ext="jsonl"',
          "web/static/js/drishti_view.js": "data-export-ext",
          "web/templates/terminal/history.html": 'data-hx-export="jsonl"',
          "web/templates/terminal/search.html": "/export/search.jsonl",
          "web/templates/terminal/form.html": "/export/search.jsonl",
          "web/templates/subscribe.html": 'value="jsonl"',
          "web/templates/reports.html": 'value="jsonl"'}

    def test_every_ui_export_offers_jsonl(self):
        for rel, proof in self.UI.items():
            with self.subTest(rel):
                found = ui_file(rel)
                if found is None:
                    self.skipTest(f"{rel} is the rupaka console part's and its checkout is not found (set APP_TEST_RUPAKA)")
                self.assertIn(proof, text(found))


class CommandLine(unittest.TestCase):
    def test_every_cli_export_offers_jsonl(self):
        tools = ROOT / "tools"
        self.assertIn('p.add_argument("--jsonl"', text(tools / "historycmd.py"))
        self.assertIn('choices=("csv", "json", "jsonl", "arrow", "parquet")', text(tools / "biruns.py"))
        self.assertIn('choices=("csv", "xlsx", "jsonl")', text(tools / "biruns.py"))
        self.assertIn('choices=["table", "json", "csv", "jsonl"]', text(tools / "bilang.py"))
        self.assertIn('choices=("pdf", "xlsx", "jsonl")', text(tools / "bistatement.py"))


if __name__ == "__main__":
    unittest.main()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
