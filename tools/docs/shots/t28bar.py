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

"""Pictures of tutorial 28, The phone top bar (docs/tutorials/28-the-phone-top-bar.md), written to docs/tutorials/img/t28-bar/. The Simple theme at 390 px:

    python3 tools/docs/screenshots.py --guide t28bar --base http://127.0.0.1:<console port>

The pictures, in the tutorial's order: the one row (step 1), the navigation sheet (step 2) and the more sheet (step 4)."""
from __future__ import annotations

from _tut import OUT, go, login, simple
from shotlib import Ctx, register

shot = register("t28bar", OUT / "t28-bar")
PHONE = (390, 844)


def phone(c: Ctx):
    simple(c)
    login(c, width=PHONE[0], height=PHONE[1])
    go(c, "/t", width=PHONE[0], height=PHONE[1], wait="[data-phone-bar]", settle=2500)


@shot("01-the-row.jpg")
def row(c: Ctx):
    phone(c)
    b = c.page.locator("[data-phone-bar]").first.bounding_box()
    c.save("01-the-row.jpg", clip={"x": 0, "y": 0, "width": PHONE[0], "height": round(b["y"] + b["height"])})


@shot("02-navigation-sheet.jpg")
def navigation(c: Ctx):
    phone(c)
    c.page.click('[data-phone-sheet="nav"]')
    c.page.locator("#" + c.page.get_attribute('[data-phone-sheet="nav"]', "aria-controls")).wait_for(state="visible")
    c.page.wait_for_timeout(600)
    c.save("02-navigation-sheet.jpg")


@shot("03-more-sheet.jpg")
def more(c: Ctx):
    phone(c)
    c.page.click('[data-phone-sheet="more"]')
    c.page.locator("#" + c.page.get_attribute('[data-phone-sheet="more"]', "aria-controls")).wait_for(state="visible")
    c.page.wait_for_timeout(600)
    c.save("03-more-sheet.jpg")
