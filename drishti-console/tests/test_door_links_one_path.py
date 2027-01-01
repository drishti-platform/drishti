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
#: every site that draws HTML outside render(), by (file, what it draws): the template it renders or the response it builds, and why no
#: door link in it is drawn live. A fragment a page script inserts is swept by drishti_closed-links.js as it appears; a fragment placed into
#: a page that render() draws is swept with that page. (Lines as of this commit; a site that goes away fails the stale check.)
SITES = {
    ("routes/build_routes.py", "studio/_preview.html"): "line 323: the Build preview fragment, inserted by the page script (closed-links.js sweeps it)",
    ("routes/build_routes.py", "build/_diff.html"): "line 618: a draft's diff, inserted by the page script; no menu",
    ("routes/help_routes.py", "help/_examples.html"): "line 393: the Examples body, placed into framed_page(), which render() draws",
    ("routes/help_routes.py", "help/_developer.html"): "line 427: the Developer page head, placed into framed_page(), which render() draws",
    ("routes/pack_routes.py", "studio/_preview.html"): "line 309: a pack view's preview fragment, inserted by the page script",
    ("routes/ship_routes.py", "studio/_preview.html"): "line 220: the Ship preview fragment, inserted by the page script",
    ("routes/studio_routes.py", "studio/_preview.html"): "line 212: the Studio preview fragment (returned by HTMLResponse), inserted by the page script",
    ("routes/studio_routes.py", "studio/_summary.html"): "line 267: the Studio Summary tab, inserted by the page script; no menu",
    ("routes/studio_routes.py", "HTMLResponse("): "line 213: returns the Studio preview fragment above",
    ("routes/embed_signin_routes.py", "TemplateResponse("): "line 126: the embedded sign-in window: no menu, no module link",
}
TEMPLATE = re.compile(r"""get_template\(\s*["']([^"']+)["']\s*\)(\s*\.module\b)?""")
RESPONSE = re.compile(r"(?<![\w])(HTMLResponse|TemplateResponse)\(")


def _sites() -> set:
    found = set()
    for f in sorted((ROOT / "routes").glob("*.py")) + sorted((ROOT / "core").glob("*.py")):
        rel = f.relative_to(ROOT).as_posix()
        if rel == "routes/common.py":
            continue
        text = f.read_text(encoding="utf-8")
        for m in TEMPLATE.finditer(text):
            if not m.group(2):                                   # a macro module (``.module``) draws nothing by itself
                found.add((rel, m.group(1)))
        for m in RESPONSE.finditer(text):
            if not text[max(0, m.start() - 7):m.start()].endswith("import "):
                found.add((rel, m.group(1) + "("))
    return found


def test_every_page_is_drawn_through_the_one_render_that_closes_doors():
    found = _sites()
    assert found <= set(SITES), f"HTML drawn outside routes/common.py render(), not listed with its reason: {sorted(found - set(SITES))}"


def test_no_listed_site_is_stale():
    assert set(SITES) <= _sites(), f"listed sites no longer in the code (remove them): {sorted(set(SITES) - _sites())}"


def test_the_menus_are_drawn_only_by_the_base_page_that_render_fills():
    users = sorted(p.relative_to(ROOT).as_posix() for p in (ROOT / "web" / "templates").rglob("*.html")
                   if re.search(r"""include\s+["'][^"']*(topbar|menus?)[^"']*\.html""", p.read_text(encoding="utf-8")))
    assert users, "the top-bar menu template is included somewhere"
    for u in users:
        assert "embed/" not in u, f"{u}: an embedded page draws the top-bar menu outside the closed-doors render"


#: inline navigation in an event attribute (onclick="location.href=...", window.open(...)): the closed-links sweep cannot see it, so a template
#: navigates only through href, data-href, formaction or a form's action (core/closed_links.py)
INLINE_NAVIGATION = re.compile(r"""\son[a-z]+\s*=\s*(["'])[^"']*?(location\b|window\.open\s*\(|\.navigate\s*\()""", re.I)


def test_no_template_navigates_from_an_inline_event_attribute():
    found = []
    for p in sorted((ROOT / "web" / "templates").rglob("*.html")):
        for n, line in enumerate(p.read_text(encoding="utf-8").splitlines(), 1):
            if INLINE_NAVIGATION.search(line):
                found.append(f"{p.relative_to(ROOT).as_posix()}:{n}")
    assert not found, f"inline navigation the closed-links sweep cannot draw disabled (use href or data-href): {found}"


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
