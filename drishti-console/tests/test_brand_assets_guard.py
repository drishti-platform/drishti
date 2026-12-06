#   Project Drishti · Any data. Any domain. One grammar.
#
#   Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
#   All rights reserved.
#
#   PROPRIETARY AND CONFIDENTIAL.
#
#   This file is the confidential and proprietary property of Ashutosh Sinha.
#   Unauthorised copying, use, modification, distribution or disclosure of this
#   file, via any medium, is strictly prohibited except with the express prior
#   written permission of the copyright holder.
#
#   See the LICENSE file in the root of this repository for the full terms.


"""No logo, favicon or app-icon file is named outside the branding defaults (core/brand_assets.py): a white label overrides the
logo through ui.logo / ui.favicon / ui.apple_touch_icon or an edition's branding, and a hard-coded path would defeat it."""
import re
from pathlib import Path



CONSOLE = Path(__file__).resolve().parent.parent
# the framework mark's files, by prefix, and the old names
NAMED = re.compile(r"drishti_(logo|favicon|apple-touch-icon|icon[-.]|mark\.svg)|favicon\.svg|icons/icon-")
ALLOWED = {CONSOLE / "core" / "brand_assets.py"}
SUFFIXES = {".py", ".html", ".js", ".css", ".yaml", ".yml"}


def _sources():
    for root in ("core", "routes", "plugins", "web/templates", "web/static/js", "web/static/css", "config"):
        for p in (CONSOLE / root).rglob("*"):
            if p.is_file() and p.suffix in SUFFIXES and "vendor" not in p.parts and p not in ALLOWED:
                yield p


def test_no_logo_path_outside_the_branding_defaults():
    hits = [f"{p.relative_to(CONSOLE)}:{n}" for p in _sources() for n, line in enumerate(p.read_text(encoding="utf-8", errors="ignore").splitlines(), 1)
            if NAMED.search(line)]
    assert not hits, "name the logo, favicon or icon through core/brand_assets.py (and the branding config), not here: " + ", ".join(hits)


def test_the_default_files_exist_and_the_logo_variants_are_the_framework_mark():
    from core import brand_assets as b
    web = CONSOLE / "web"
    for src in (b.LOGO, b.LOGO_ON_LIGHT, b.LOGO_ON_DARK, b.FAVICON_SVG, b.APPLE_TOUCH_ICON, *[i["src"] for i in b.APP_ICONS]):
        assert (web / src.lstrip("/")).is_file(), src
    assert b.FAVICON_ICO_FILE.is_file()
    light = (web / b.LOGO_ON_LIGHT.lstrip("/")).read_text(encoding="utf-8")
    dark = (web / b.LOGO_ON_DARK.lstrip("/")).read_text(encoding="utf-8")
    assert "#E39B2D" in light and "#16233F" in light and "#E39B2D" in dark and "#FFFFFF" in dark.upper()   # the { eye } brand: amber braces, navy or white outline


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
