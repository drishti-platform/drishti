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

"""Pictures of tutorial 31, Kept builds and the build queue (docs/tutorials/31-kept-builds-and-the-build-queue.md), written to docs/tutorials/img/kept-builds/.
They need a scratch server with an engine that keeps images (the market-risk engine of Drishti Risk, installed in lib/engines). The build queue is held at one
slot (below), and DRISHTI_SHOTS_KEPT_PAGE names the console page that opens a book on a business date nobody has opened yet (a path such as /v/...); the second and
third pictures need it:

    DRISHTI_SHOTS_KEPT_PAGE=<path> python3 tools/docs/screenshots.py --guide keptbuilds

The pictures, in the tutorial's order: the `engine-images` figure of Admin -> Health (step 1), a page waiting for a build slot (step 3) and the same figure while a
large build runs, with `scratchBytes` on the engine's card (step 4)."""
from __future__ import annotations

import os

from _tut import ADMIN, OUT, SERVER_ENV as TUTORIAL_ENV, go, login  # noqa: F401
from shotlib import Ctx, register

shot = register("keptbuilds", OUT / "kept-builds")
SERVER_ENV = {**TUTORIAL_ENV, "DRISHTI_ENGINE_BUILDS_MAX": "1"}
PAGE = os.environ.get("DRISHTI_SHOTS_KEPT_PAGE", "")


def need_page() -> str:
    if not PAGE:
        raise RuntimeError("set DRISHTI_SHOTS_KEPT_PAGE to the page that opens a book on a date with no image yet (see this script's docstring)")
    return PAGE


@shot("01-engine-images.jpg")
def images(c: Ctx):
    login(c)
    go(c, "/admin/health", wait="main", settle=3000, height=1200)
    c.save("01-engine-images.jpg")


@shot("02-waiting.jpg")
def waiting(c: Ctx):
    login(c)
    go(c, need_page(), wait="main", settle=4000)        # the first open starts the build; a page opened while another build holds the one slot says ENG-5025
    c.save("02-waiting.jpg")


@shot("03-scratch-bytes.jpg")
def scratch(c: Ctx):
    login(c)
    c.page.goto(c.base + need_page())                    # the build starts and is not waited for
    go(c, "/admin/health", wait="main", settle=2500, height=1200)
    c.save("03-scratch-bytes.jpg")
