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

"""One path for every link to a door: a page is drawn only by routes/common.py render(), which draws every link the server closes to the
person (GET /api/v1/me/console ``closed``: the door gates, the record kinds of the modules' doors among them) disabled with the server's
words. A route that builds HTML another way would draw a top-bar menu, a card or a module's link live; it must be listed here with why it
draws no door."""
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
#: HTML built outside render(), each a fragment or window that draws no menu and no door
NO_DOORS = {
    ("routes/studio_routes.py", "HTMLResponse("): "the Studio preview: one fragment of the author's YAML, no menu",
    ("routes/embed_signin_routes.py", "TemplateResponse("): "the embedded sign-in window: no menu, no module link",
}


def test_every_page_is_drawn_through_the_one_render_that_closes_doors():
    found = set()
    for f in sorted((ROOT / "routes").glob("*.py")) + sorted((ROOT / "core").glob("*.py")):
        rel = f.relative_to(ROOT).as_posix()
        if rel == "routes/common.py":
            continue
        text = f.read_text(encoding="utf-8")
        for call in ("HTMLResponse(", "TemplateResponse("):
            if re.search(r"(?<![\w.])" + re.escape(call) + r"|\." + re.escape(call), text):
                found.add((rel, call))
    assert found <= set(NO_DOORS), f"HTML drawn outside routes/common.py render(): {sorted(found - set(NO_DOORS))}"


def test_the_menus_are_drawn_only_by_the_base_page_that_render_fills():
    users = sorted(p.relative_to(ROOT).as_posix() for p in (ROOT / "web" / "templates").rglob("*.html")
                   if re.search(r"""include\s+["'][^"']*(topbar|menus?)[^"']*\.html""", p.read_text(encoding="utf-8")))
    assert users, "the top-bar menu template is included somewhere"
    for u in users:
        assert "embed/" not in u, f"{u}: an embedded page draws the top-bar menu outside the closed-doors render"
