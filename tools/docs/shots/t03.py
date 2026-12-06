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

"""Pictures of tutorial 1, Part C, Query by form (docs/tutorials/01-first-15-minutes.md), written to docs/tutorials/img/t03/."""
from __future__ import annotations

import urllib.parse

from _tut import OUT, SERVER_ENV, go, login  # noqa: F401
from shotlib import Ctx, register

shot = register("t03", OUT / "t03")
FORM = "/form/world-economy?kind=economy"
RESULT = ("/form/world-economy?kind=economy&op.REGION_NAME=in&v.REGION_NAME=Europe+%26+Central+Asia&op.INCOME_NAME=in&v.INCOME_NAME=High+income"
          "&op.GROWTH=%3E%3D&v.GROWTH=2&op.INFLATION=%3C%3D&v.INFLATION=3&run=1")
REGEX = "ECON where matches(NAME, '^(Canada|Germany)$') limit 100"
REFUSED = "ECON where matches(NAME, '(a)\\1') limit 100"


def open_form(c: Ctx, path: str = FORM, height: int = 1100):
    login(c)
    go(c, path, height=height, wait="[data-qform]", settle=900)


def field(c: Ctx, name: str):
    return c.page.locator(f'.qf-field[data-field="{name}"]')


def pick(c: Ctx, name: str, typed: str, option: str):
    """Opens a choice field's dropdown, types into its filter box and ticks the option."""
    field(c, name).locator(".di-ms-control").click()
    c.page.keyboard.type(typed)
    c.page.wait_for_timeout(300)
    c.page.get_by_role("option", name=option).first.click()
    c.page.wait_for_timeout(300)


def compare(c: Ctx, name: str, op: str, value: str):
    field(c, name).locator(".di-select-control").click()
    c.page.get_by_role("option", name=op, exact=True).first.click()
    field(c, name).locator('input[data-qf-v]').fill(value)


@shot("01-empty-form.jpg", also=("02-filled.jpg", "03-checkbox-dropdown.jpg"))
def fill(c: Ctx):
    open_form(c)
    c.save("01-empty-form.jpg", clip={"x": 0, "y": 56, "width": 1280, "height": 760})
    pick(c, "REGION_NAME", "europe", "Europe & Central Asia")
    c.save("03-checkbox-dropdown.jpg", clip={"x": 0, "y": 56, "width": 1280, "height": 900})
    c.page.keyboard.press("Escape")
    pick(c, "INCOME_NAME", "high", "High income")
    c.page.keyboard.press("Escape")
    compare(c, "GROWTH", "≥", "2")
    compare(c, "INFLATION", "≤", "3")
    c.page.wait_for_timeout(300)
    c.save("02-filled.jpg", clip={"x": 0, "y": 56, "width": 1280, "height": 900})


@shot("04-results.jpg", also=("05-save-and-watch.jpg",))
def results(c: Ctx):
    open_form(c, RESULT, height=1500)
    c.page.locator("[data-qf-command]").wait_for(timeout=30000)
    c.page.wait_for_timeout(800)
    top = c.page.locator(".qf-command").bounding_box()
    c.save("04-results.jpg", clip={"x": 0, "y": 56, "width": 1280, "height": 760})
    keep = c.page.locator(".qf-keep").bounding_box()
    c.save("05-save-and-watch.jpg", clip={"x": 0, "y": max(0, keep["y"] - 20), "width": 1280, "height": keep["height"] + 40})


@shot("06-regex.jpg", also=("07-regex-refused.jpg",))
def regex(c: Ctx):
    # Edit as text, then a regular expression in the search box (Search by value)
    login(c)
    go(c, "/s?q=" + urllib.parse.quote(REGEX), height=1500, wait=None, settle=4000)
    c.save("06-regex.jpg", clip={"x": 0, "y": 56, "width": 1280, "height": 760})
    go(c, "/s?q=" + urllib.parse.quote(REFUSED), height=1500, wait="p.asof-banner[role=alert]", settle=500)
    box = c.page.locator("p.asof-banner[role=alert]").bounding_box()
    c.save("07-regex-refused.jpg", clip={"x": 0, "y": max(0, box["y"] - 60), "width": 1280, "height": 260})


@shot("08-saved-search.jpg", also=("09-monitor.jpg",))
def keep(c: Ctx):
    open_form(c, RESULT, height=1500)
    c.page.locator("[data-qf-save]").wait_for(timeout=30000)
    c.page.fill("#qfName", "Steady growth in Europe")
    c.page.locator("[data-qf-save] button").click()
    c.page.locator("[data-qf-saved]:not(:empty)").wait_for(timeout=30000)
    c.page.wait_for_timeout(400)
    box = c.page.locator(".qf-keep").bounding_box()
    c.save("08-saved-search.jpg", clip={"x": 0, "y": max(0, box["y"] - 20), "width": 1280, "height": box["height"] + 40})
    c.page.fill("#qfWatch", "Europe growth watch")
    c.page.locator(".srch-watch button", has_text="Watch as a monitor").click()
    c.page.wait_for_load_state()
    c.page.wait_for_timeout(2500)
    c.save("09-monitor.jpg")
