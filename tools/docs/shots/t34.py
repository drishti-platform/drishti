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

"""Pictures of tutorial 13, one file per lake (docs/tutorials/13-one-file-per-lake.md), written to docs/tutorials/img/t34/, in the light
theme, on a scratch stack on the demo lake with sign-in on:

    python3 tools/docs/screenshots.py --guide t34

The pictures, in the tutorial's order: Admin → Lakes, Admin → Connectors on market-store, and the lakes filtered to market.fx-spot."""
from __future__ import annotations

from _tut import OUT, SERVER_ENV, light, login  # noqa: F401
from shotlib import Ctx, register

shot = register("t34", OUT / "t34")
WIDE, HIGH = 1440, 900


def _open(c: Ctx, path: str) -> None:
    light(c)
    login(c, width=WIDE, height=HIGH)
    c.page.goto(c.base + path)
    c.page.wait_for_timeout(3000)


@shot("01-lakes.jpg")
def lakes(c: Ctx):
    _open(c, "/admin/lakes")
    c.save("01-lakes.jpg")


@shot("02-connector.jpg")
def connector(c: Ctx):
    _open(c, "/admin/connectors")
    c.page.fill("input[placeholder^='Filter by name']", "market-store")
    c.page.wait_for_timeout(1500)
    c.page.evaluate("() => { const h = Array.from(document.querySelectorAll('h1, h2')).find(x => /connectors/i.test(x.textContent)); if (h) { h.scrollIntoView({block: 'start'}); window.scrollBy(0, -20); } }")
    c.page.wait_for_timeout(500)
    c.save("02-connector.jpg")


@shot("03-fx-spot.jpg")
def fx_spot(c: Ctx):
    _open(c, "/admin/lakes")
    box = c.page.locator("input[placeholder*='ilter']").first
    box.fill("fx-spot")
    c.page.wait_for_timeout(1500)
    c.save("03-fx-spot.jpg")
