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


"""H-T7 (i9b): Admin -> Health shows one Components table from the server's ``components`` (every engine, connector, pack and module on the
one health board, worst first): type, name, a status pill, the reasons, when it was checked. A DEGRADED engine shows its reason; a
SUSPENDED part has a calm tone of its own (an administrator's act, not a failure); a stream connector waiting for its broker is DEGRADED on
its row with "live updates paused", while the overall word stays UP (owner ruling 2026-11-30). The connector table stays."""
import re


def _flat(page: str) -> str:
    return " ".join(re.sub(r"<[^>]+>", "", page).split())


COMPONENTS = [
    {"type": "engine", "name": "market-risk", "status": "DEGRADED", "reasons": ["linear algebra: Java path serves, OpenBLAS not bound"],
     "checkedAt": "2026-11-30T09:14:00Z"},
    {"type": "connector", "name": "trades-live", "status": "DEGRADED", "reasons": ["live updates paused: broker not reachable at h:9092; retrying"],
     "checkedAt": "2026-11-30T09:14:01Z"},
    {"type": "module", "name": "sample-domain", "status": "SUSPENDED", "reasons": ["suspended by an administrator"], "checkedAt": "2026-11-30T09:14:02Z"},
    {"type": "pack", "name": "core", "status": "UP", "reasons": [], "checkedAt": "2026-11-30T09:14:03Z"},
]


def _health(client, backend, monkeypatch, components, **figures):
    data = {"status": "UP", "summary": {"sources": 1, "sourcesDown": 0, "sourcesDegraded": 0, "failedToStart": 0, "packs": 1, "packsWithProblems": 0},
            "server": {"version": "dev", "uptimeSeconds": 60, "java": "21", "heapUsedMb": 300, "heapMaxMb": 4000, "threads": 60, "cpus": 8},
            "sources": [{"name": "trades-live", "status": "DEGRADED", "health": "live updates paused: broker not reachable at h:9092; retrying",
                         "kinds": ["trade"], "reads": {}, "live": True}],
            "packs": [], "live": {}, "tmp": {}}
    data.update(figures)
    if components is not None:
        data["components"] = components

    async def admin(method, path, ident, body=None, **params):
        return {"connectors": []} if path == "/connectors" else data
    monkeypatch.setattr(backend, "admin", admin)
    return client.get("/admin/health").text


def test_the_components_table_lists_the_four_types_worst_first_with_their_reasons(client, backend, monkeypatch):
    page = _health(client, backend, monkeypatch, COMPONENTS)
    flat = _flat(page)
    assert "data-health-components" in page and "Components" in flat
    rows = re.findall(r'data-component="([a-z]+)/([^"]+)" data-status="([A-Z]+)"', page)
    assert rows == [("engine", "market-risk", "DEGRADED"), ("connector", "trades-live", "DEGRADED"), ("module", "sample-domain", "SUSPENDED"),
                    ("pack", "core", "UP")]
    assert {t for t, _, _ in rows} == {"engine", "connector", "module", "pack"}
    assert "linear algebra: Java path serves, OpenBLAS not bound" in flat          # a DEGRADED engine shows its reason
    assert "2026-11-30 09:14:00" in flat                                           # when it was checked
    assert re.search(r'hl-badge hl-off">SUSPENDED', page)                          # calm: an administrator's act
    assert re.search(r'hl-badge hl-warn">DEGRADED', page)


def test_a_connector_only_paused_for_live_updates_is_degraded_on_its_row_and_the_server_stays_ok(client, backend, monkeypatch):
    page = _health(client, backend, monkeypatch, COMPONENTS)
    flat = _flat(page)
    assert re.search(r'class="hl-badge hl-ok"><i class="bi bi-check-circle" aria-hidden="true"></i> UP', page)   # the overall word stays UP
    assert "live updates paused: broker not reachable at h:9092" in flat           # the connector table's row says why
    assert "WAITING" not in page                                                   # no fourth word any more


def test_a_server_without_components_shows_no_table(client, backend, monkeypatch):
    page = _health(client, backend, monkeypatch, None)
    assert "data-health-components" not in page


def test_a_modules_warnings_and_records_not_made_are_shown_whatever_the_module(client, backend, monkeypatch):
    """Every figure of a module that ends in Warnings or NotMade is drawn with its rows, titled by its key; an empty one and any other figure is not."""
    page = _health(client, backend, monkeypatch, None, sampleLevelWarnings={"colour": "not promoted, promote COLOUR"},
                   monthlyReportNotMade={"2026-09-30": "refused: one <load> was not complete", "2026-09-29": "given up"}, otherWarnings={}, sampleCount=3)
    flat = _flat(page)
    assert re.findall(r'data-module-note="([^"]+)"', page) == ["sampleLevelWarnings", "monthlyReportNotMade"]
    assert "Sample level warnings (colour): not promoted, promote COLOUR" in flat
    assert "Monthly report not made (2026-09-30): refused: one &lt;load&gt; was not complete" in flat and "Monthly report not made (2026-09-29): given up" in flat


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
