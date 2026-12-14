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

"""Boards as a report layout (R7, 2.4.0) in the console: the 2.3 board addresses send people to the report viewer and the report designer, a board is made on the
designer's start page as a report with a board page, the report designer has the tile editor and the Studio shell, and the scripts keep the page policy."""
import re

import pytest
from fastapi.testclient import TestClient

from rupaka_backend import BiBackend
from conftest import CONSOLE
from core.app import CSP, create_app
from core.config import load_settings
from code_cap import CODE_LINE_CAP  # noqa: E402  (tools/code_cap.py: the one line cap of a code file)
import rupaka_assets as RA  # noqa: E402

STATIC = RA.overlay("static")
TEMPLATES = RA.overlay("templates") / "rupaka"


@pytest.fixture()
def client():
    app = create_app(load_settings(CONSOLE / "config"))
    app.state.backend = BiBackend()
    return TestClient(app)


def test_a_board_address_opens_the_report_designer(client):
    design = client.get("/bi/design/board/file:board:desk-wall", follow_redirects=False)
    assert design.status_code == 307 and design.headers["location"] == "/bi/design/file:report:desk-wall"
    for gone in ("board.html", "design_board.html"):
        assert not (TEMPLATES / gone).exists(), gone
    for gone in ("js/bi-board.js", "js/bi-design-board.js", "css/bi-design-board.css"):
        assert not (STATIC / gone).exists(), gone


def test_the_report_viewer_draws_board_pages_with_a_kiosk(client):
    page = client.get("/bi/r/file:report:desk-wall")
    assert page.status_code == 200 and page.headers["content-security-policy"] == CSP
    assert "data-kiosk" in page.text and "data-rotate-note" in page.text and "/static/js/drishti_rupaka-report-board.js" in page.text and "/static/js/drishti_rupaka-tooltips.js" in page.text
    viewer = (RA.asset("drishti_rupaka-report.js")).read_text(encoding="utf-8")
    assert "B.reportBoard(" in viewer and "board.load(" in viewer and "bindKiosk" in viewer


def test_the_start_page_makes_a_board_as_a_report_with_a_board_page(client):
    page = client.get("/bi/designer")
    assert page.status_code == 200
    assert "data-board-start" in page.text and "data-new-board" in page.text and "data-board-drafts" in page.text and "/bi/design/theme/new" in page.text
    js = (RA.asset("drishti_rupaka-design.js")).read_text(encoding="utf-8")
    assert "layout: board" in js and "data-new-board" in js and "i.board" in js


def test_the_report_designer_is_in_the_studio_and_edits_tiles(client):
    page = client.get("/bi/design/bi-1")
    assert page.status_code == 200 and page.headers["content-security-policy"] == CSP
    assert 'data-studio data-studio-kind="report"' in page.text and "/static/vendor/drishti-elements/4.0.1/elements/drishti-designer/drishti_designer.js" in page.text
    studio = (RA.asset("drishti_rupaka-studio.js")).read_text(encoding="utf-8")     # BI Studio is the kit's DesignerShell: Explorer, open items, dock
    for part in ("new K.DesignerShell(", "docs: true", "collapsible: true", "{ id: 'problems', label: 'Problems' }", "{ id: 'query', label: 'Query' }", "shell.setObjects(", "shell.setDocs("):
        assert part in studio, part
    for script in ("drishti_rupaka-studio.js", "drishti_rupaka-format-pane.js", "drishti_rupaka-format-rules.js", "drishti_rupaka-design-v2.js", "drishti_rupaka-matrix.js", "drishti_rupaka-visuals-format.js"):
        assert "/static/js/" + script in page.text, script
    v2 = (RA.asset("drishti_rupaka-design-v2.js")).read_text(encoding="utf-8")
    for hook in ("data-tile-report", "data-tile-visual", "'data-tile-' + name + '-op'", "data-page-layout", "data-page-tooltip", "data-interaction", "data-report-theme", "data-board-rotate"):
        assert hook in v2, hook


def test_the_new_scripts_have_no_cdn_inline_code_or_markup_string():
    for name in ("drishti_rupaka-studio.js", "drishti_rupaka-format-pane.js", "drishti_rupaka-format-rules.js", "drishti_rupaka-design-v2.js", "drishti_rupaka-matrix.js", "drishti_rupaka-visuals-format.js", "drishti_rupaka-tooltips.js",
                 "drishti_rupaka-report-board.js", "drishti_rupaka-theme-designer.js"):
        text = (STATIC / "js" / name).read_text(encoding="utf-8")
        assert "http://" not in text and "https://" not in text and "innerHTML" not in text and "insertAdjacentHTML" not in text and "eval(" not in text, name
        assert not re.search(r"\bon[a-z]+\s*=\s*['\"]", text), name
        assert len(text.splitlines()) <= CODE_LINE_CAP, name
        assert text.startswith("/*\n * Project Drishti"), name
    assert not (TEMPLATES / "_studio.html").exists()                                  # the hand-made Explorer, tabs and dock: deleted
    for tmpl in ("design.html", "designer.html", "design_theme.html", "report.html"):
        html = (TEMPLATES / tmpl).read_text(encoding="utf-8")
        assert "<script>" not in html and " style=" not in html and not re.search(r"\sonclick=", html), tmpl
    css = (RA.asset("drishti_rupaka-studio.css")).read_text(encoding="utf-8")
    assert "min-height: 44px" in css and "@media" in css and "http" not in css and ".bi-studio-rail" not in css and ".bi-studio-dock" not in css


pytestmark = RA.requires_rupaka_pages     # the module's pages are the rupaka console part's (tests/rupaka_assets.py)


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
