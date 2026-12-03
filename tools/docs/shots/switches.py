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

"""Pictures of tutorial 27, Switches and connector edits (docs/tutorials/27-switches-and-connector-edits.md), written to docs/tutorials/img/switches/."""
from __future__ import annotations

from _tut import ADMIN, ADMIN_PASSWORD, OUT, SERVER_ENV, go, login  # noqa: F401
from shotlib import Ctx, register

shot = register("switches", OUT / "switches")


@shot("01-engine-off.jpg")
def engine_off(c: Ctx):
    login(c)
    go(c, "/admin/engines", wait="main", settle=3000)
    c.save("01-engine-off.jpg")


@shot("02-connectors.jpg")
def connectors(c: Ctx):
    login(c)
    go(c, "/admin/connectors", wait="main", settle=3000, height=1300)
    c.page.wait_for_selector("table tbody tr td .status, table tbody tr td [class*=status], table tbody tr:nth-child(5)", timeout=30000)
    c.page.wait_for_timeout(3000)
    c.save("02-connectors.jpg")


@shot("03-modules.jpg")
def modules(c: Ctx):
    login(c)
    go(c, "/admin/modules", wait="main", settle=3000)
    c.save("03-modules.jpg")
