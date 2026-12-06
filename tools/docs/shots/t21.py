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

"""Pictures of tutorial 5, An entity over time (docs/tutorials/05-an-entity-over-time.md), written to docs/tutorials/img/t21/: the range
suggestions, the history table of the euro-dollar pair, changes only, the DIFF view, an equity's chart and the export menu."""
from __future__ import annotations

from _tut import OUT, SERVER_ENV, command, go, login  # noqa: F401
from shotlib import Ctx, register

shot = register("t21", OUT / "t21")
FX = "/v/fx-spot/FX-EURUSD/history?days=30"


@shot("01-range-suggestions.jpg")
def suggestions(c: Ctx):
    login(c)
    go(c, "/t", wait=".cmd-input")
    c.page.locator("#cmdInput").click()
    c.page.keyboard.type("FX FX-EURUSD ", delay=30)
    c.page.wait_for_timeout(1500)
    c.save("01-range-suggestions.jpg", clip={"x": 0, "y": 0, "width": 1280, "height": 420})


@shot("02-fx-history.jpg", also=("03-changes-only.jpg", "04-diff.jpg"))
def history(c: Ctx):
    login(c)
    go(c, FX, wait="table", settle=1500)
    c.save("02-fx-history.jpg")
    c.page.keyboard.press("c")
    c.page.wait_for_timeout(1200)
    c.save("03-changes-only.jpg")
    c.page.keyboard.press("c")
    c.page.keyboard.press("d")
    c.page.wait_for_timeout(1500)
    c.save("04-diff.jpg")


@shot("05-equity-history.jpg")
def equity(c: Ctx):
    login(c)
    go(c, "/v/equity/EQ-CSCA/history?range=3M", wait="table", settle=2000)
    c.save("05-equity-history.jpg")


@shot("06-export.jpg")
def export(c: Ctx):
    login(c)
    go(c, FX, wait="table", settle=1500)
    c.page.keyboard.press("e")
    c.page.wait_for_timeout(1000)
    c.save("06-export.jpg")
