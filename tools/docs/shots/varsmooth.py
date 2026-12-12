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

"""The picture of VAR_GUIDE 18.1a (the smoothed tail point): the MR lens with its Tail point selector on Smoothed (the Playground's tail weights are cells of its
workbook and have no screen of their own, so there is no picture of them). It are taken on a stack that is already running (the Simple theme, 1440 px; shipped demo data) and written to docs/guides/img/var/ of the sibling module checkout:

    python3 tools/docs/screenshots.py --guide varsmooth --base http://127.0.0.1:<console port>"""
from __future__ import annotations

import os
from pathlib import Path

from shotlib import ROOT, Ctx, register

# the sibling checkout of the module repository that owns these pictures (the one holding docs/guides/img/var), or DRISHTI_SHOTS_MODULE_REPO
_REPO = os.environ.get("DRISHTI_SHOTS_MODULE_REPO") or next(
    (str(p) for p in sorted(ROOT.parent.glob("drishti-*")) if (p / "docs" / "guides" / "img" / "var").is_dir()), "")
OUT = Path(_REPO or ROOT.parent) / "docs" / "guides" / "img" / "var"
shot = register("varsmooth", OUT)
ADMIN, PASSWORD = "drishti-dev-admin", "drishti-dev-admin123"


def _save(c: Ctx, name: str, clip=None):
    """The picture as a JPEG in the module repository that owns the pictures (c.save writes only below this repository)."""
    c.hush()
    OUT.mkdir(parents=True, exist_ok=True)
    c.page.screenshot(path=str(OUT / name), clip=clip, type="jpeg", quality=84)
    print("  wrote", OUT / name)


def _session(c: Ctx):
    c.page.context.add_init_script("try { localStorage.setItem('drishti.theme', 'simple'); } catch (e) {}")
    c.page.set_viewport_size({"width": 1440, "height": 900})
    c.page.context.clear_cookies()
    c.page.goto(c.base + "/login")
    c.page.fill("input[name=user]", ADMIN)
    c.page.fill("input[name=password]", PASSWORD)
    c.page.locator("form button[type=submit]").first.click()
    c.page.wait_for_url("**/t")


@shot("18-smoothed-tail-point.jpg")
def tail_point(c: Ctx):
    _session(c)
    c.page.goto(c.base + "/pivot?preset=mr&text=DESK%3ADESK-RATES")
    c.page.wait_for_selector('[data-mr-seg="rule"]', timeout=60000)
    c.page.locator('[data-mr-seg="rule"] button[data-v="smoothed"]').click()
    c.page.wait_for_timeout(6000)
    _save(c, "18-smoothed-tail-point.jpg", clip={"x": 0, "y": 60, "width": 1440, "height": 560})

