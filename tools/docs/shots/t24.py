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

"""Pictures of tutorial 24, Customize a live page (docs/tutorials/24-customize-a-live-page.md), written to docs/tutorials/img/t24/: the page of an
economy in Customize, and the same draft in Outline and in Grid. The console runs with the Sutra designer on (DRISHTI_UI_DESIGNER=true)."""
from __future__ import annotations

from _tut import OUT, SERVER_ENV, go, login  # noqa: F401
from shotlib import Ctx, register

shot = register("t24", OUT / "t24")
ECON = "kind=economy&id=ECON-ABW"


@shot("01-customize.jpg")
def customize(c: Ctx):
    login(c, height=900)
    go(c, "/v/economy/ECON-ABW", height=900, wait="[data-panel]", settle=1500)
    c.page.locator("[data-customize-open]").click()
    c.until("document.querySelector('[data-dz-ready]')")
    c.page.wait_for_timeout(800)
    c.save("01-customize.jpg")
    c.page.locator("[data-dz-cancel]").click()


@shot("02-outline.jpg")
def outline(c: Ctx):
    login(c, height=900)
    c.page.goto(c.base + f"/designer/outline?{ECON}")
    c.page.locator("[data-ol-panel]").first.wait_for(timeout=30000)
    c.page.locator("[data-ol-panel]").first.click()
    c.page.wait_for_timeout(600)
    c.save("02-outline.jpg")
    c.page.locator("[data-ol-cancel]").click()


@shot("03-grid.jpg")
def grid(c: Ctx):
    login(c, height=900)
    c.page.goto(c.base + f"/designer/grid?{ECON}")
    c.page.locator('[data-gd-cell="A1"]').wait_for(timeout=30000)
    c.page.locator('[data-gd-cell="A1"]').click()
    c.page.wait_for_timeout(600)
    c.save("03-grid.jpg")
    c.page.locator("[data-gd-cancel]").click()
