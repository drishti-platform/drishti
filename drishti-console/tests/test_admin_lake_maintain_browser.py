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

"""Admin → Lakes → Maintain in a real browser against a console whose server is a stand-in that keeps the maintenance state (the engine is
the server's: kernel tests and tools/lake/test_maintapi.py): a table another system published is listed with its checkbox disabled and the
reason in view, a dry run shows files and size before → after, Maintain now runs, polls and tells the readers, the history lists both, a
schedule is created with the day-and-time picker and paused, a table's page shows its commits, protocol and properties, and the page at
phone width scrolls no sideways. Chromium through Playwright; skipped when Playwright or its Chromium is missing.

UNRUN until the drill: written without a Playwright that has the console's dependencies.

DRISHTI_DOC_SHOTS=<folder> also saves the screenshots of docs/guides/OPERATIONS_GUIDE.md there."""
import os
import threading
import time
from pathlib import Path

import pytest


pytest.importorskip("playwright.sync_api", reason="needs Playwright (pip install playwright)")

from conftest import CONSOLE, FakeBackend  # noqa: E402
from core.backend import BackendError  # noqa: E402
from test_live_tabs_browser import browser  # noqa: E402,F401 - the shared browser fixture

ROOT = "/srv/lakes/demo"
SHOTS = os.environ.get("DRISHTI_DOC_SHOTS")
SETTINGS = {"keep-business-days": None, "target-file-mb": 128, "checkpoint": True, "vacuum-hours": 168, "own": []}


def _free_port() -> int:
    import socket
    with socket.socket() as s:
        s.bind(("127.0.0.1", 0))
        return s.getsockname()[1]


class MaintenanceServer(FakeBackend):
    """The server's lake answers: two tables (one lake build made, one another system published), runs that finish on the second poll,
    schedules and settings kept in memory, and a table with commits, protocol and properties."""

    def __init__(self):
        super().__init__()
        self.announced, self.schedules, self.history, self.polls, self.saved = [], [], [], 0, {}

    def tables(self):
        return [{"lake": "demo", "root": ROOT, "name": f"{d}.{k}", "kind": k, "location": f"{ROOT}/{d}/{k}", "format": "delta", "how": "configured", "domain": d,
                 "folder": k, "rows": 120, "files": 6, "bytes": 1 << 20, "dates": 3, "firstDate": "2026-10-14", "latestDate": "2026-10-16", "version": 5,
                 "lastBuild": "2026-10-16 21:30:00Z"} for d, k in (("trading", "trade"), ("risk", "published"))]

    def overview(self):
        rows = [{"root": ROOT, "table": f"{d}/{k}", "lake": "demo", "name": f"{d}.{k}", "domain": d, "format": "delta", "owned": own,
                 "owner": {"pack": "trading"} if own else None, "reason": None if own else "maintained by its publisher: not built by drishti.py lake build",
                 "settings": {**SETTINGS, **self.saved}, "files": 6, "size": "1.0 MB", "bytes": 1 << 20, "error": None}
                for d, k, own in (("trading", "trade", True), ("risk", "published", False))]
        return {"tables": rows, "schedules": self.schedules, "history": list(reversed(self.history)), "configFile": "/srv/data/lakes/lake-maintenance.yaml",
                "historyFile": "/srv/data/lakes/maintenance-history.jsonl", "zone": "America/New_York", "vacuumSafeHours": 168,
                "defaults": {"target-file-mb": 128, "checkpoint": True, "vacuum-hours": 168}, "running": []}

    async def admin(self, method, path, ident, body=None, timeout=None, headers=None, **params):
        if path == "/lakes/tables":
            return {"tables": self.tables()}
        if path.startswith("/lakes/tables/detail"):
            return {**self.tables()[0], "partitionColumns": [], "idColumn": "id", "byDate": [], "columns": [], "loads": [],
                    "history": [{"version": 5, "committed": "2026-10-16T21:30:00Z", "operation": "OPTIMIZE", "parameters": {}, "metrics": {"numRemovedFiles": "3"},
                                 "engine": "Drishti Lake 0.9.3"}],
                    "protocol": {"applicable": True, "readerVersion": 1, "writerVersion": 2, "readerFeatures": [], "writerFeatures": [], "words": "Delta protocol 1/2"},
                    "properties": {"delta.appendOnly": "false"}}
        if path == "/lakes/maintenance":
            return self.overview()
        if path == "/lakes/maintenance/command":
            return {"command": "python3 tools/drishti.py lake maintain --config x --once --tables trading/trade --dry-run", "configFile": "x"}
        if path == "/lakes/maintenance/runs" and method == "POST":
            self.dry = bool(body.get("dryRun"))
            self.polls = 0
            return {"id": "r1", "state": "running", "dryRun": self.dry, "done": 0, "total": 1, "results": [], "by": ident.user}
        if path == "/lakes/maintenance/runs/r1":
            self.polls += 1
            if self.polls < 2:
                return {"id": "r1", "state": "running", "dryRun": self.dry, "done": 0, "total": 1, "results": [], "current": "trading/trade"}
            res = {"name": "trading/trade", "root": ROOT, "before": {"files": 6, "mb": 1.0}, "dryRun": self.dry}
            res["estimate" if self.dry else "after"] = {"files": 3, "mb": 0.5}
            if not self.dry:
                res["signal"] = [{"ok": True, "date": "2026-10-16"}]
                self.announced.append("lake maintain")
            self.history.append({"at": "2026-10-16T21:31:00-04:00", "by": "ash", "schedule": None, "dryRun": self.dry, "outcome": "ok", "tables": [res]})
            return {"id": "r1", "state": "done", "dryRun": self.dry, "done": 1, "total": 1, "results": [res], "entry": self.history[-1]}
        if path == "/lakes/maintenance/schedules":
            when = "30 2 * * 2,3,4,5,6"
            self.schedules.append({"name": body["name"], "when": when, "friendly": "Tue–Sat 02:30", "next": "Tue 2026-10-20 02:30", "tables": list(body["tables"][ROOT]),
                                   "root": ROOT, "paused": False, "by": "ash"})
            return {"name": body["name"], "when": when, "friendly": "Tue–Sat 02:30", "root": ROOT, "tables": list(body["tables"][ROOT])}
        if path == "/lakes/maintenance/schedules/pause":
            for s in self.schedules:
                if s["name"] == body["name"]:
                    s["paused"] = bool(body["paused"])
            return {"name": body["name"], "paused": bool(body["paused"])}
        if path == "/lakes/maintenance/settings":
            self.saved.update(body["settings"])
            return {"saved": body["settings"], "warnings": [], "tables": 1}
        if path in ("/status", "/lakes/files", "/lakes/memory") or path.startswith(("/lakes/runs", "/connectors")):
            return {} if path != "/lakes/runs" and not path.startswith("/lakes/runs") else {"runs": []}
        raise BackendError(404, "DRS-1001", f"no {path}")


@pytest.fixture(scope="module")
def maint_console():
    import uvicorn

    from core.app import create_app
    from core.config import load_settings

    app = create_app(load_settings(CONSOLE / "config"))
    app.state.backend = MaintenanceServer()
    port = _free_port()
    server = uvicorn.Server(uvicorn.Config(app, host="127.0.0.1", port=port, log_level="warning", timeout_graceful_shutdown=2))
    thread = threading.Thread(target=server.run, daemon=True)
    thread.start()
    deadline = time.monotonic() + 15
    while not server.started and time.monotonic() < deadline:
        time.sleep(0.05)
    assert server.started, "the console did not start"
    yield f"http://127.0.0.1:{port}", app.state.backend
    server.should_exit = True
    thread.join(10)


def shot(page, name, locator=None):
    if SHOTS:
        Path(SHOTS).mkdir(parents=True, exist_ok=True)
        (locator or page).screenshot(path=str(Path(SHOTS) / name))


def test_dry_run_maintain_foreign_disabled_and_a_schedule(browser, maint_console):
    url, backend = maint_console
    page = browser.new_page(viewport={"width": 1400, "height": 1000})
    page.goto(url + "/admin/lakes")
    foreign = page.locator('[data-lake-table="risk/published"]')
    assert foreign.locator("input[type=checkbox]").is_disabled()
    assert "Maintained by its publisher" in foreign.inner_text()
    page.locator('[data-lake-table="trading/trade"] [data-select-box]').check()           # drishti-grid's row selection
    assert page.locator("[data-mt-count]").inner_text() == "1 table selected"
    page.wait_for_function("() => document.querySelector('[data-mt-cli]').textContent.includes('--tables trading/trade')")
    shot(page, "lake-maintain-tables.png", page.locator("[data-maint]"))

    page.locator("[data-mt-dry]").click()
    page.wait_for_function("() => document.querySelector('[data-mt-run-text]').textContent.startsWith('Dry run finished')", timeout=60000)
    row = page.locator("[data-mt-result] tbody tr").first.inner_text()
    assert "6 → 3 (estimate)" in row
    shot(page, "lake-maintain-dry-run.png", page.locator("[data-mt-runbox]"))

    page.locator("[data-mt-run]").click()
    page.wait_for_function("() => document.querySelector('[data-mt-run-text]').textContent.startsWith('Finished')", timeout=60000)
    row = page.locator("[data-mt-result] tbody tr").first.inner_text()
    assert "6 → 3" in row and "readers told (2026-10-16)" in row, row
    assert backend.announced == ["lake maintain"]
    page.wait_for_function("() => document.querySelectorAll('[data-mt-history] tbody tr').length === 2")
    assert "dry run" in page.locator("[data-mt-history] tbody tr").nth(1).inner_text()

    page.locator("[data-mt-sched-panel] summary").click()
    page.locator("[data-mt-sname]").fill("nightly")
    page.locator("[data-mt-add]").click()
    sched = page.locator('[data-mt-schedule="nightly"]')
    sched.wait_for()
    assert "Tue–Sat 02:30" in sched.inner_text() and "trading/trade" in sched.inner_text()
    shot(page, "lake-maintain-schedules.png", page.locator("[data-mt-sched-panel]"))
    sched.locator("[data-mt-pause]").click()
    page.wait_for_function("() => document.querySelector('[data-mt-schedule=\"nightly\"]').textContent.includes('paused')")
    assert page.locator('[data-mt-schedule="nightly"] [data-mt-pause]').inner_text() == "Resume"
    page.locator("[data-mt-settings-panel] summary").click()
    page.locator('[data-mt-set="vacuum-hours"]').fill("24")
    assert page.locator("[data-mt-vacuum-warn]").is_visible()
    shot(page, "lake-maintain-settings.png", page.locator("[data-mt-settings-panel]"))
    shot(page, "lake-maintain-history.png", page.locator("[data-mt-history]"))
    page.close()


def test_a_tables_page_has_commits_protocol_and_properties(browser, maint_console):
    url, _ = maint_console
    page = browser.new_page(viewport={"width": 1400, "height": 1000})
    page.goto(url + "/admin/lakes/table?lake=demo&table=trading.trade")
    assert "OPTIMIZE" in page.locator("[data-lt-commits]").inner_text()
    assert "Delta protocol 1/2" in page.locator("[data-lt-protocol]").inner_text()
    assert "delta.appendOnly" in page.locator("[data-lt-properties]").inner_text()
    page.close()


def test_phone_width_has_no_sideways_scroll(browser, maint_console):
    url, _ = maint_console
    page = browser.new_page(viewport={"width": 390, "height": 844})
    page.goto(url + "/admin/lakes")
    page.locator("[data-mt-sched-panel] summary").click()
    assert page.evaluate("document.documentElement.scrollWidth <= window.innerWidth + 1")
    for sel in ("[data-mt-dry]", "[data-mt-run]", '[data-lake-table="trading/trade"] [data-select-box]'):
        box = page.locator(sel).locator("xpath=ancestor-or-self::*[self::button or self::label][1]").bounding_box()
        assert box and box["height"] >= 40, sel
    page.close()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
