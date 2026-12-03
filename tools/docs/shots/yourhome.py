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

"""Pictures of tutorial 26, Your Home (docs/tutorials/26-your-home.md), written to docs/tutorials/img/yourhome/."""
from __future__ import annotations

from _tut import ADMIN, ADMIN_PASSWORD, OUT, SERVER_ENV, go, login  # noqa: F401
from shotlib import Ctx, register

shot = register("yourhome", OUT / "yourhome")


@shot("01-home.jpg")
def home(c: Ctx):
    login(c)
    go(c, "/home", wait="[data-role-home], .role-home, main", settle=3000)
    c.save("01-home.jpg")


@shot("03-arrange.jpg")
def arrange(c: Ctx):
    login(c)
    go(c, "/home", wait="[data-role-home-arrange]", settle=2500)
    c.page.locator("[data-role-home-arrange]").first.click()
    c.page.wait_for_timeout(800)
    c.save("03-arrange.jpg")


@shot("07-phone.jpg")
def phone(c: Ctx):
    login(c)
    go(c, "/home", width=390, height=844, wait="main", settle=3000)
    c.save("07-phone.jpg")
