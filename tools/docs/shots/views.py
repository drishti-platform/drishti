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

"""The pictures of the views guide (docs/guides/VIEWS_GUIDE.md), written to docs/guides/img/views/.

The Sutra is read from the guide itself (its first `rachana: 1.4` block), so the page in the picture is the page the guide shows. The server builds its ViewModel over the showcase trade (Sutra Studio's preview route) and the
console's Drishti Render playground paints it with the Elements painter, which draws everything of contract 1.5.

    python3 tools/docs/screenshots.py --guide views
"""
from __future__ import annotations

import json
import re
import urllib.request

from shotlib import ROOT, SERVER_PORT, Ctx, register, showcase

shot = register("views")
PLAYGROUND = "3.6.0-dev"                      # the Render playground folder the console serves (static/render/<version>/)


def guide_sutra() -> str:
    text = (ROOT / "docs" / "guides" / "VIEWS_GUIDE.md").read_text(encoding="utf-8")
    m = re.search(r"```yaml\n(rachana: 1\.4\n.*?)```", text, re.S)
    if not m:
        raise RuntimeError("the views guide has no level 1.4 Sutra block")
    return m.group(1)


def view_model(sutra: str, query: str = "") -> dict:
    """The ViewModel the server builds for the Sutra over the showcase trade (POST /api/v1/studio/preview, which saves nothing)."""
    json_text, _ = showcase()
    req = urllib.request.Request(f"http://127.0.0.1:{SERVER_PORT}/api/v1/studio/preview{query}", headers={"Content-Type": "application/json"},
                                 data=json.dumps({"yaml": sutra, "kind": "trade", "id": "DEMO-BOND-1", "document": json.loads(json_text)}).encode())
    return json.load(urllib.request.urlopen(req, timeout=60))


def paint(c: Ctx, vm: dict) -> None:
    """Paints a ViewModel in the Drishti Render playground of the console (the Elements painter of contract 1.5, from pasted JSON)."""
    c.page.goto(f"{c.base}/static/render/{PLAYGROUND}/demo.html")
    c.page.locator("details summary").first.click()
    c.page.fill("textarea[name=json]", json.dumps(vm))
    c.page.locator("[data-paste]").click()
    c.page.locator("#screen [data-panel], #screen .dv-alert, #screen [role=alert]").first.wait_for(timeout=30000)
    c.page.wait_for_timeout(1500)


@shot("v01-review-page.jpg")
def review_page(c: Ctx):
    paint(c, view_model(guide_sutra()))
    c.save("v01-review-page.jpg", locator="#screen")


@shot("v02-needs-args.jpg")
def needs_args(c: Ctx):
    sutra = re.sub(r"focus: \{ type: text, default: books.*\}\n",
                   'focus: { type: text, required: true, options: [books, netting], label: Focus, missing: "Choose what to read first" }\n', guide_sutra())
    paint(c, view_model(sutra))
    c.save("v02-needs-args.jpg", locator="#screen")
