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

"""Rupaka phase 3 (docs/architecture/ARCHITECTURE.md §28 › Rūpaka: the original design and every phase as built, sections 8 and 9), the console's routes for reports: the viewer, the designer, its start page and the Model view are
shells drawn by drishti_rupaka-report.js and bi-design*.js; ``BI <report> <GO>`` opens the viewer; the same-origin JSON reaches the server's report paths under the
caller's identity and nothing else does; no page carries a script, handler or style of its own (the strict CSP of the BI pages)."""
import re
from pathlib import Path

from rupaka_backend import REPORT_ID
from test_rupaka import go, make
from code_cap import CODE_LINE_CAP  # noqa: E402  (tools/code_cap.py: the one line cap of a code file)
import rupaka_assets as RA  # noqa: E402

WEB = Path(__file__).resolve().parent.parent / "web"


def test_the_viewer_is_a_shell_with_the_toolbar_and_the_scripts_in_order():
    client, _ = make()
    r = client.get("/bi/r/" + REPORT_ID)
    assert r.status_code == 200
    assert f'data-item="{REPORT_ID}"' in r.text and 'data-bi-page="report"' in r.text
    for hook in ("data-pages", "data-grid", "data-date", "data-bookmarks", "data-mode", "data-reset", "data-chips", "data-back", "data-problems", "data-controls"):
        assert hook in r.text, hook
    scripts = re.findall(r"/static/js/drishti_([a-z-]+)\.js", r.text)
    assert scripts.index("rupaka-lib") < scripts.index("rupaka-visuals") < scripts.index("rupaka-grids") < scripts.index("rupaka-frame") < scripts.index("rupaka-report")
    assert "/static/vendor/drishti-elements/4.2.1/elements/drishti-inputs-core/drishti_inputs_core.js" in r.text and "/static/vendor/drishti-elements/4.2.1/vendor/echarts/echarts.min.js" in r.text and "drishti_rupaka-report.css" in r.text


def test_the_viewer_takes_a_page_after_the_id():
    client, _ = make()
    r = client.get(f"/bi/r/{REPORT_ID}/counterparty")
    assert r.status_code == 200 and f'data-item="{REPORT_ID}"' in r.text


def test_the_designer_start_and_one_draft_and_the_model_view_are_real_pages():
    client, _ = make()
    start = client.get("/bi/designer")
    assert start.status_code == 200 and "data-new" in start.text and "data-drafts" in start.text and "Not built yet" not in start.text
    d = client.get("/bi/design/bi-77")
    assert d.status_code == 200 and 'data-item="bi-77"' in d.text
    for hook in ("data-canvas-grid", "data-fields-tree", "data-types", "data-build", "data-format", "data-filters", "data-yaml"):
        assert hook in d.text, hook
    studio = (RA.asset("drishti_rupaka-studio.js")).read_text(encoding="utf-8")   # the header actions are the Studio shell actions
    for hook in ("data-undo", "data-redo", "data-check", "data-save", "data-preview"):
        assert "'" + hook + "': ''" in studio, hook
    scripts = re.findall(r"/static/js/drishti_([a-z-]+)\.js", d.text)
    assert scripts.index("rupaka-design") < scripts.index("rupaka-design-canvas") < scripts.index("rupaka-design-panes") and "cm-yaml" not in scripts
    assert "/static/vendor/drishti-elements/4.2.1/elements/drishti-designer/drishti_designer.js" in d.text           # the canvas, the undo history and the YAML editor are the designer kit's


def test_the_designer_is_in_the_rail_without_a_phase_label():
    client, _ = make()
    r = client.get("/bi/designer")
    assert "Designer" in r.text and "phase 3" not in r.text


def test_the_keyword_opens_a_report_in_the_viewer():
    client, _ = make()
    assert go(client, "RUPAKA bi-1").headers["location"] == "/bi/r/bi-1"
    assert go(client, "bi desk p&l").headers["location"] == "/bi/r/bi-1"


def test_every_new_page_needs_the_bi_power():
    client, _ = make(powers=())
    for path in ("/bi/r/" + REPORT_ID, "/bi/designer", "/bi/design/bi-77"):
        assert client.get(path).status_code == 403, path


def test_the_json_for_the_viewer_and_the_designer_is_passed_on():
    client, backend = make()
    assert client.get("/bi/api/reports/" + REPORT_ID).json()["report"]["pages"][0]["visuals"][0]["id"] == "mtm"
    body = {"page": "overview", "visual": "by-desk", "state": {"slicers": {}, "drill": []}}
    answer = client.post(f"/bi/api/reports/{REPORT_ID}/query", json=body).json()
    assert answer["visual"] == "by-desk" and answer["echo"] == body
    assert client.get("/bi/api/reports/catalogue").json()["reserved"] == ["map"]
    assert client.post("/bi/api/reports/validate", json={"yaml": "report: x\n", "quality": True}).json()["valid"] is True
    assert client.post("/bi/api/reports/format", json={"report": {"report": "x"}}).json()["yaml"].startswith("report:")
    assert client.get("/bi/api/reports/dataset", params={"ref": "trades-basic"}).json()["name"] == "trades-basic"
    assert [c[1] for c in backend.bi_calls if c[0] == "POST"][-3:] == [f"/reports/{REPORT_ID}/query", "/reports/validate", "/reports/format"]
    assert ("GET", "/reports/dataset", None, {"ref": "trades-basic"}) in backend.bi_calls


def test_a_write_to_the_report_paths_checks_the_origin_and_the_body():
    client, _ = make()
    assert client.post(f"/bi/api/reports/{REPORT_ID}/query", json={"page": "p", "visual": "v"}, headers={"origin": "https://evil.example"}).status_code == 403
    assert client.post(f"/bi/api/reports/{REPORT_ID}/query", content="x=1", headers={"content-type": "text/plain"}).status_code in (400, 415, 422)


def test_the_servers_refusals_for_reports_come_back_with_their_codes():
    client, backend = make()
    backend.refuse = ("DRS-9035", 422, "page 'nope' has no visual 'v'")
    r = client.post(f"/bi/api/reports/{REPORT_ID}/query", json={"page": "overview", "visual": "v"})
    assert r.status_code == 422 and r.json() == {"code": "DRS-9035", "detail": "page 'nope' has no visual 'v'"}
    backend.refuse = ("DRS-9034", 422, "no dataset 'x'")
    assert client.get("/bi/api/reports/" + REPORT_ID).json()["code"] == "DRS-9034"


def test_the_new_scripts_and_stylesheets_exist_and_carry_no_cdn_or_inline_code():
    for rel in ("js/drishti_rupaka-lib.js", "js/drishti_rupaka-visuals.js", "js/drishti_rupaka-grids.js", "js/drishti_rupaka-frame.js", "js/drishti_rupaka-report.js", "js/drishti_rupaka-design.js", "js/drishti_rupaka-design-canvas.js", "js/drishti_rupaka-design-panes.js",
                "css/drishti_rupaka-report.css", "css/drishti_rupaka-design.css"):
        text = (RA.overlay("static") / rel).read_text(encoding="utf-8")
        assert "http://" not in text.replace("http://www.w3.org/2000/svg", "") and "https://" not in text, rel
        assert "innerHTML" not in text and "document.write" not in text and "eval(" not in text, rel
        assert len(text.splitlines()) <= CODE_LINE_CAP, rel
    for rel in ("report.html", "design.html", "designer.html"):
        html = (RA.overlay("templates") / "rupaka" / rel).read_text(encoding="utf-8")
        assert " onclick=" not in html and "<style" not in html and " style=" not in html, rel
        assert not re.search(r"<script(?![^>]*\bsrc=)", html), rel


def test_the_report_page_holds_no_writable_slicer_state():
    """A9b (review 2026-12-19, ruling 3): a slicer is a control of the page's controls row; a pick goes through Elements' bind to the page route, whose answer is
    the slicers' one state. The page never turns a control's value into slicer state: no control-change listener, no setSlicer, no write into state.slicers."""
    text = (RA.overlay("static") / "js" / "drishti_rupaka-report.js").read_text(encoding="utf-8")
    code = re.sub(r"/\*.*?\*/|//[^\n]*", "", text, flags=re.S)                     # what runs, not what the comments say
    assert "control-change" not in code
    assert "setSlicer" not in code and "ctx.slicer" not in code and "slicer:" not in code
    assert not re.search(r"\.slicers\s*\[[^\]]*\]\s*=(?!=)", code), "a write into .slicers[...]"
    assert not re.search(r"state\.slicers\s*=(?!=)", code), "a write of state.slicers"
    assert "/pages/" in code and "panels: []" in code                                # the row is asked of the page route, controls only


def test_a_stale_answer_never_paints_over_or_blocks_a_newer_one():
    """A visual's questions are numbered per visual id across grid redraws: an answer is drawn only when its question is the newest of that visual and its frame
    is still on the page. Reset draws the grid once (one question per visual: asking every visual and then drawing the grid let the older question cancel
    the newer one at the server), and a newest question the server cancelled as replaced is asked once more (inline and as a run card)."""
    text = (RA.overlay("static") / "js" / "drishti_rupaka-report.js").read_text(encoding="utf-8")
    code = re.sub(r"/\*.*?\*/|//[^\n]*", "", text, flags=re.S)
    assert "token !== entry.token" not in code and "token === entry.token" not in code, "an answer checked against its frame only, not the visual's newest question"
    assert "function newestAsk(id, entry, token)" in code and "askSeq.get(id) === token" in code and "frames.get(id) === entry" in code
    assert "entry.token = nextAsk(spec.id)" in code
    reset = code[code.index("function reset()"):code.index("function bar()")]
    assert "refreshAll" not in reset and reset.count("drawGrid()") == 1, "Reset asks each visual once"
    assert "replacedByNewer(e) && !retried" in code
    assert "alive: () => newestAsk(spec.id, entry, token)" in code
    runs = (RA.overlay("static") / "js" / "drishti_rupaka-runs.js").read_text(encoding="utf-8")
    assert "onEnd: ended" in runs and "newer selection" in runs


def test_no_class_the_bi_pages_define_is_a_bootstrap_icons_glyph():
    """``bi-`` is also the icon prefix: a class named like an icon (``bi-grid``, ``bi-type``) paints that glyph on the element; the pages use their own names."""
    glyphs = set(re.findall(r"\.(bi-[a-z0-9-]+)::before", (RA.overlay("static") / "vendor" / "bootstrap-icons" / "bootstrap-icons.css").read_text(encoding="utf-8")))
    used: set[str] = set()
    for rel in ("js/drishti_rupaka-visuals.js", "js/drishti_rupaka-grids.js", "js/drishti_rupaka-frame.js", "js/drishti_rupaka-report.js", "js/drishti_rupaka-design.js", "js/drishti_rupaka-design-canvas.js", "js/drishti_rupaka-design-panes.js"):
        text = (RA.overlay("static") / rel).read_text(encoding="utf-8")
        for m in re.finditer(r"class: '([^']+)'", text):                      # an element's own class list, not the icon helper's names
            used.update(c for c in m.group(1).split() if c.startswith("bi-"))
    for rel in ("report.html", "design.html", "designer.html"):
        for m in re.finditer(r'<(?!i\b)[a-z0-9]+[^>]*class="([^"]+)"', (RA.overlay("templates") / "rupaka" / rel).read_text(encoding="utf-8")):         # not the <i class="bi bi-x"> icons
            used.update(c for c in m.group(1).split() if c.startswith("bi-") and c != "bi")
    clashes = sorted(c for c in used & glyphs if c != "bi")
    assert not clashes, f"classes that are also icon names: {clashes}"


pytestmark = RA.requires_rupaka_pages     # the module's pages are the rupaka console part's (tests/rupaka_assets.py)


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
