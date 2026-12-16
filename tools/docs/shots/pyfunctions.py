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

"""Pictures of tutorial 29, Python functions in a pack (docs/tutorials/29-python-functions-in-a-pack.md), written to docs/tutorials/img/python-functions/.
They need a scratch server with the compute workers on and the compute-demo pack loaded (the environment below), signed in as the development administrator:

    python3 tools/docs/screenshots.py --guide pyfunctions

The pictures, in the tutorial's order: the Functions table of Admin -> Compute (step 1), a panel whose value a pack function computes, shown in a design
preview of the Build page (step 5), and the control that runs a pack's package check again beside the table (step 7)."""
from __future__ import annotations

from _tut import ADMIN, OUT, SERVER_ENV as TUTORIAL_ENV, go, login  # noqa: F401
from shotlib import ROOT, Ctx, register

shot = register("pyfunctions", OUT / "python-functions")
SERVER_ENV = {**TUTORIAL_ENV, "DRISHTI_COMPUTE_ENABLED": "true", "DRISHTI_PACKS": "core,market_data,world-economy,news-and-markets,compute-demo",
              "DRISHTI_PACKS_EXTRA_DIRS": str(ROOT / "examples" / "packs")}     # the sample pack is not in the images (BUILD_GUIDE: Example packs)
# the panel of step 5: three records of PNL summed by the function of the compute-demo pack
SUTRA = """rachana: 1.6
sutra: call-panel
version: 1
match: { kind: call-demo, priority: 10 }
title: { pill: "Tutorial 29", id: $.ID }
panels:
  - id: path-total
    kind: metric
    title: "Three days of a path, summed by a Python function"
    value: "call('compute-demo/path-sum@1', {values: [{PNL: 100}, {PNL: -250}, {PNL: 75}]})[0].SUM"
    label: "SUM of PNL"
    fmt: amount2
"""


def functions(c: Ctx):
    login(c)
    go(c, "/admin/compute", wait="[data-functions]", settle=3000, height=1100)
    c.page.locator("[data-functions]").scroll_into_view_if_needed()
    c.page.wait_for_selector("[data-function='compute-demo/path-sum@1']", timeout=30000)


@shot("01-functions-table.jpg")
def table(c: Ctx):
    functions(c)
    c.save("01-functions-table.jpg")


@shot("02-call-panel.jpg")
def call_panel(c: Ctx):
    login(c)
    c.open(c.design("Tutorial 29: call panel", files={"call-demo.json": '{"ID": "CALL-1"}'}, sutra=SUTRA, kind="call-demo"))
    c.save("02-call-panel.jpg")


@shot("03-check-packages.jpg")
def check(c: Ctx):
    functions(c)
    c.save("03-check-packages.jpg", locator=".cmp-fn-check")
