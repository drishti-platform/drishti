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

"""Pictures of tutorial 32, A live table from an MCP stream (docs/tutorials/32-live-tables-from-an-mcp-stream.md), written to docs/tutorials/img/mcp-feeds/.
They need a scratch server with Drishti AI on and the fixtures of tools/docs/shots/mcpfeeds_fixtures/: a server file `mcp/sajha.yaml` (SAJHA's default address,
the feed `fx-quotes` followed, a second feed `fx-quotes-off` bound but not allowed) and the declarations `blotters/fx-quotes.live.yaml` and `fx-quotes-off.live.yaml`.
With a SAJHA 8.22 on that address that has the tool `fx_quotes_stream` (and SAJHA_API_KEY set) the first table is live; with nothing listening it is waiting, and the
second is off either way:

    python3 tools/docs/screenshots.py --guide mcpfeeds

The pictures, in the tutorial's order: the live table (step 4), a feed that is off (step 5) and the `mcp-feeds` figure of Admin -> Health (step 7)."""
from __future__ import annotations

import os
from pathlib import Path

from _tut import ADMIN, OUT, SERVER_ENV as TUTORIAL_ENV, go, login  # noqa: F401
from shotlib import Ctx, register

shot = register("mcpfeeds", OUT / "mcp-feeds")
FIX = Path(__file__).parent / "mcpfeeds_fixtures"
SERVER_ENV = {**TUTORIAL_ENV, "DRISHTI_AI_ENABLED": "true", "DRISHTI_MCP_ENABLED": "true", "DRISHTI_MCP_DIR": str(FIX / "mcp"),
              "SAJHA_API_KEY": os.environ.get("SAJHA_API_KEY", "scratch-key"), "JAVA_TOOL_OPTIONS": f"-Ddrishti.live-sets.dir={FIX / 'blotters'}"}


@shot("01-live.jpg")
def live(c: Ctx):
    login(c)
    go(c, "/live/fx-quotes", wait="main", settle=6000)
    c.save("01-live.jpg")


@shot("02-feed-off.jpg")
def feed_off(c: Ctx):
    login(c)
    go(c, "/live/fx-quotes-off", wait="main", settle=4000)
    c.save("02-feed-off.jpg")


@shot("03-health-mcp-feeds.jpg")
def health(c: Ctx):
    login(c)
    go(c, "/live/fx-quotes", wait="main", settle=3000)           # a reader opens the feed, so it is in the figure
    go(c, "/admin/health", wait="main", settle=3000, height=1200)
    c.save("03-health-mcp-feeds.jpg")
