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

"""Pictures of tutorial 30, Frames and table steps (docs/tutorials/30-frames-and-table-steps.md), written to docs/tutorials/img/frame-engines/.
They need a scratch server with compute on (Polars in the Python of the workers, or the Java engine serves), signed in as the development administrator:

    python3 tools/docs/screenshots.py --guide frameengines

The pictures, in the tutorial's order: the `frames` figure of Admin -> Health (step 1), the pool `frames` of Admin -> Compute (step 4) and the `frame-run`
line of Admin -> Audit log (step 6), which a table step the script runs itself writes (the first table of the server with a text and a number column,
grouped by the text column and summed)."""
from __future__ import annotations

from _tut import ADMIN, OUT, SERVER_ENV as TUTORIAL_ENV, call, go, login  # noqa: F401
from shotlib import Ctx, register

shot = register("frameengines", OUT / "frame-engines")
SERVER_ENV = {**TUTORIAL_ENV, "DRISHTI_COMPUTE_ENABLED": "true"}


def plan(group: str, number: str) -> dict:
    """The plan of the tutorial's step 3: group by `group`, the sum of `number` as TOTAL, over the source named t."""
    col = lambda n: {"op": "col", "args": [], "attrs": {"name": n}}  # noqa: E731
    total = {"op": "alias", "args": [{"op": "sum", "args": [col(number)], "attrs": {}}], "attrs": {"name": "TOTAL"}}
    scan = {"op": "scan", "inputs": [], "exprs": [], "attrs": {"source": "t"}}
    return {"v": 1, "root": {"op": "group_by", "inputs": [scan], "exprs": [total], "attrs": {"keys": [group]}}}


def run_a_table_step(c: Ctx) -> str:
    """Runs the step on the first table that has a text and a number column; returns the table's name."""
    listed = call(c, "GET", "/api/rdp/tables")
    for t in listed if isinstance(listed, list) else listed.get("tables", []):
        name = t["name"]
        cols = (call(c, "GET", f"/api/rdp/tables/{name}") or {}).get("columns") or []
        text = next((x["name"] for x in cols if x.get("type") == "string" and not x.get("masked")), None)
        num = next((x["name"] for x in cols if x.get("type") in ("number", "integer") and not x.get("masked")), None)
        if text and num:
            call(c, "POST", f"/api/rdp/tables/{name}/query", {"frame": {"plan": plan(text, num), "sources": {"t": name}}, "limit": 20})
            return name
    raise RuntimeError("no table with a text and a number column: name one in this script")


@shot("01-health-frames.jpg")
def health(c: Ctx):
    login(c)
    go(c, "/admin/health", wait="main", settle=3000, height=1100)
    c.save("01-health-frames.jpg")


@shot("02-frames-pool.jpg")
def pool(c: Ctx):
    login(c)
    go(c, "/admin/compute", wait="[data-pools]", settle=3000, height=1100)
    c.save("02-frames-pool.jpg", locator="[data-pools]")


@shot("03-audit-frame-run.jpg")
def audit(c: Ctx):
    login(c)
    run_a_table_step(c)                                              # one run writes the line
    go(c, "/admin/audit", wait="main", settle=2500)
    c.save("03-audit-frame-run.jpg")
