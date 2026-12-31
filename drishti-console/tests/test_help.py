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

"""Help centre and About: catalogue, rendering, in-help links, search, F1 context, and the About page."""
from pathlib import Path
import re

import yaml

from conftest import help_pages
from core.auth import Identity
from core import elements_pin  # noqa: E402  (the vendored Drishti Elements)

CONSOLE = Path(__file__).resolve().parent.parent


def _catalogue() -> dict:
    """help.yaml with every module's Help sections (plugins/<module>/help.yaml) in Help's order: what the help centre is built from."""
    from core import menus, modules
    data = yaml.safe_load((CONSOLE / "config" / "help.yaml").read_text())
    by_id = {s["id"]: s for s in [*data["sections"], *modules.help_pages()]}
    return {**data, "sections": [by_id[h["id"]] for h in menus.help_sections(CONSOLE) if h["id"] in by_id]}


def _pages(catalogue: dict) -> list:
    """Every page entry of help.yaml, in order: sections, then groups, then pages (2.9.11.a)."""
    return [g for s in catalogue["sections"] for grp in s["groups"] for g in grp["guides"]]


def test_every_catalogued_guide_exists_and_renders(client):
    catalogue = _catalogue()
    slugs = [g["slug"] for g in _pages(catalogue)]
    index = client.get("/help")
    assert index.status_code == 200 and "data-help-hub" in index.text and "data-help-tiles" in index.text
    for slug in slugs:
        r = client.get(f"/help/{slug}")
        assert r.status_code == 200, slug
        assert 'class="help-article"' in r.text, slug
        assert not re.search(r'<(?:td|th)[^>]*\sstyle=', r.text), slug                 # aligned columns are classes: the CSP drops inline styles
    assert len(slugs) == len(set(slugs)) >= 25


def test_guides_render_examples_boxes_toc_and_internal_links(client):
    page = client.get("/help/operations-start").text
    assert 'class="help-example"' in page and "data-copy" in page
    assert "On this page" in page and 'href="/help/user-guide"' in page
    assert 'class="help-box tip"' in client.get("/help/build-guide-pack").text   # its deep-documents section (was NESTED_DOCUMENTS.md) has a tip box
    ref = client.get("/help/rachana-reference-kinds").text
    assert "DRS-2101" in ref and "panel kinds" in ref.lower()
    arch = client.get("/help/docs-architecture-architecture").text
    assert 'href="/help/rachana-reference-kinds"' in arch


def test_search_and_missing_guides(client):
    r = client.get("/help/search", params={"q": "lockout"})
    assert r.status_code == 200 and "/help/admin" in r.text
    missing = client.get("/help/no-such-guide")
    assert missing.status_code == 404 and "There is no guide" in missing.text


def test_f1_and_the_short_addresses_of_the_240_and_250_pages_open_their_sections(client):
    """BI Studio, the theme designer, the Notebook and Transforms have their own F1 target, and the new pages a short help address."""
    for screen, page, anchor in (("bi-designer", "bi-reports", "7-bi-studio-and-the-report-designer"),
                                 ("bi-theme-designer", "bi-report-file", "23-themes"),
                                 ("bi-transform", "bi-python-notebook", "5-data-prep-the-transform-editor"),
                                 ("bi-notebook", "bi-python-notebook", "2-the-notebook")):
        target = client.get(f"/help/context/{screen}", follow_redirects=False).headers["location"]
        assert target == f"/help/{page}" + (f"#{anchor}" if anchor else ""), (screen, target)
        if anchor:
            assert f'id="{anchor}"' in client.get(f"/help/{page}").text, (screen, anchor)


def test_f1_context_and_panel_help(client):
    assert client.get("/help/context/view", follow_redirects=False).headers["location"] == "/help/user-guide"
    assert client.get("/help/context/studio", follow_redirects=False).headers["location"] == "/help/rachana-reference-designer"
    view = client.get("/v/trade/IRS-48213").text
    assert 'data-screen="view"' in view and 'href="/help/panels#table"' in view
    kinds = client.get("/help/rachana-reference-panels").text
    for kind in ("kv", "table", "tabs", "line", "area", "hbar", "ladder", "links", "status", "provenance", "markdown", "gauge"):
        assert f'id="{kind}"' in kinds, kind


def test_about_page(client):
    r = client.get("/about")
    assert r.status_code == 200
    for text in ("1.2.0", 'id="what"', 'id="problem"', 'id="features"', 'id="performance"', 'id="capabilities"', 'id="competitive"',
                 'id="stack"', 'id="use-cases"', 'id="author"', 'id="legal"', "Ashutosh Sinha", "Documentation", "/help/third-party-notices",
                 "/help/benchmark", "System details for admins", 'href="/admin/health"'):
        assert text in r.text, text
    # a product page: no Sutra, source or pack listing
    for text in ("irs-vanilla v3", "Sutras loaded", "Domain packs</dt>", "<dt>Java</dt>", "pnl-code"):
        assert text not in r.text, text
    assert 'href="/help/capability-statement"' in r.text                 # security off: the acting user is an administrator


def test_the_capability_statement(client):
    """The capability statement, a Help guide: the old comparison page's address leads to it, and About, the Help centre and the Help
    menu link it (for administrators; test_an_admin_only_page_is_shown_to_administrators_and_hidden_from_everyone_else for the rest)."""
    r = client.get("/about/competitive", follow_redirects=False)
    assert r.status_code == 301 and r.headers["location"] == "/help/capability-statement"
    assert 'href="/help/capability-statement"' in client.get("/about").text and 'href="/help/capability-statement"' in client.get("/help").text
    assert "/about/competitive" not in client.get("/help").text
    assert not (CONSOLE / "config" / "competitive.yaml").exists()
    assert not (CONSOLE.parent / "docs" / "strategy" / "COMPETITIVE_ANALYSIS.md").exists()


def test_mobile_ready(client):
    html = client.get("/v/trade/IRS-48213").text
    assert "viewport-fit=cover" in html and 'rel="manifest"' in html and "apple-touch-icon" in html
    m = client.get("/static/drishti_manifest.webmanifest")
    assert m.status_code == 200 and '"start_url": "/t"' in m.text
    css = client.get("/static/css/drishti_terminal.css").text
    assert "@media (max-width: 640px)" in css and "safe-area-inset-bottom" in css and "font-size: var(--d-fs-16)" in css   # 16px: iOS does not zoom
    assert "--d-fs-16: 16px;" in client.get(elements_pin.static_url("css/drishti_tokens.css")).text


SUTRA_GUIDE = Path(__file__).resolve().parents[2] / "docs" / "guides" / "BUILD_GUIDE.md"
KINDS = ("kv table tabs line area hbar ladder links status provenance markdown gauge surface waterfall histogram scatter candlestick graph "
         "timeline pivot metric").split()


def test_the_sutra_developer_guide_is_a_help_card_with_screenshots(client):
    import re
    index = help_pages(client)
    assert "Screen developer guide" in index and "/help/build-guide-designer#11-what-a-sutra-is-and-when-one-applies" in index
    pages = [client.get(f"/help/{s}") for s in ("build-guide-designer", "build-guide-ship")]
    assert all(p.status_code == 200 and "data-unavailable" not in p.text for p in pages)
    srcs = set(re.findall(r'<img[^>]*\bsrc="([^"]+)"', "".join(p.text for p in pages)))
    assert sum(s.startswith("/help/files/guides/img/sutras/") for s in srcs) >= 5 and all(s.startswith("/help/files/") for s in srcs), srcs
    for src in srcs:
        assert client.get(src).status_code == 200, src


def test_the_sutra_developer_guide_teaches_writing_end_to_end_and_links_the_catalogue():
    text = SUTRA_GUIDE.read_text()
    for s in ("What a Sutra is", "Matching several Sutras", "Reading other entities: `source:`", "Expandable row groups", "Dates, live data",
              "Sutra and inference together", "Testing: `expect.yaml`", "The Build workbench", "Checklist", "Common mistakes"):
        assert re.search(rf"^## \d+\. .*{re.escape(s)}", text, re.M), s
    for kind in KINDS:
        assert f"](RACHANA_REFERENCE.md#{kind})" in text, kind
    assert "/studio?" not in text and "Open Studio" not in text and "twenty panel" not in text
    assert "RACHANA_REFERENCE.md#screen-designer-and-the-build-workbench" in text
    assert len(text.splitlines()) < 5500     # the build guide holds packs, schema to pack, Sutras, forms and phones (2.9.11.h)


def test_the_retired_sutra_guides_are_gone():
    docs = SUTRA_GUIDE.parent
    for old in ("RACHANA_GUIDE.md", "SUTRA_CLI.md"):
        assert not (docs / old).exists(), old
    assert not (SUTRA_GUIDE.parents[2] / "drishti-console" / "web" / "guides" / "sutra-guide.md").exists()


def test_no_sutra_guide_tells_the_reader_to_open_studio():
    root = SUTRA_GUIDE.parents[2]
    for f in (SUTRA_GUIDE, root / "docs" / "guides" / "RACHANA_REFERENCE.md", root / "docs" / "guides" / "BUILD_GUIDE.md"):
        text = f.read_text()
        assert "Open Studio" not in text and "(`/studio`)" not in text and "twenty panel" not in text, f.name


def test_the_build_menu_learn_links_point_at_the_new_guides(client):
    html = client.get("/t").text
    for slug in ("rachana-reference-designer", "build-guide-designer#11-what-a-sutra-is-and-when-one-applies", "rachana-reference", "build-guide"):
        assert f'href="/help/{slug}"' in html, slug
    assert "/help/sutra-guide" not in html and "/help/build-a-pack" not in html


def test_guide_screenshots_fit_their_column_and_open_full_size(client):
    """UX-03: a guide's screenshots are wrapped in a link to the image itself, and drishti_help.css fits them to the column."""
    import re
    page = client.get("/help/build-guide-designer").text + client.get("/help/build-guide-ship").text
    imgs = re.findall(r'(<a [^>]*>)?\s*<img [^>]*src="(/help/files/guides/img/sutras/[^"]+)"', page)
    assert len(imgs) >= 5
    css = client.get("/static/css/drishti_help.css").text
    assert re.search(r"\.help-article img \{[^}]*max-width: 100%;[^}]*height: auto;", css)


def test_a_help_page_has_one_h1_whatever_the_guide_headings_are(client):
    for slug in ("release-notes", "developer-guide"):
        html = client.get(f"/help/{slug}").text
        assert html.count("<h1") == 1, slug


def test_the_help_centre_has_the_nine_heads_and_the_glossary():
    """Help's structure: the nine heads and the Glossary, Administer for administrators; an application's
    module adds its own section through its plugin's help.yaml (none ships with the framework)."""
    from core import menus, modules
    core_catalogue = yaml.safe_load((CONSOLE / "config" / "help.yaml").read_text())
    by_id = {s["id"]: s for s in [*core_catalogue["sections"], *modules.help_pages()]}
    heads = [h for h in menus.help_sections(CONSOLE) if not h["id"].startswith("module-")]   # the sitemap's sections (a hosted module's own Help section is its own)
    catalogue = {**core_catalogue, "sections": [by_id[h["id"]] for h in heads]}
    assert [c["id"] for c in catalogue["sections"]] == ["get-started", "use", "analyse", "administer", "build-modules", "build-apps",
                                                         "reference", "tutorials", "whats-new", "knowledge"]
    assert [c["name"] for c in heads] == ["Get started", "Use", "Analyse", "Administer", "Build modules", "Build apps", "Reference",
                                          "Tutorials", "What's new", "Glossary"]
    assert next(c for c in heads if c["id"] == "administer")["roles"] == ["admin"]
    total = len(_pages(catalogue))
    # 47: the 45 pages plus VaR's two (the VaR guide and tutorial 2, Part A), the product owner's request of 2026-10-26: VaR help is two pages.
    # 49: plus exposure's two (the exposure guide and tutorial 3), the same rule (each measure has exactly two documents and two entries).
    # 51: plus the groupings and analytics' two (the guide and tutorial 6, 2.9.2), the same rule.
    # 52: plus External data (docs/guides/WORLD_DATA_GUIDE.md, 2.9.1), the product owner's request of 2026-10-26: a separate help page for
    # external data extraction, with examples.
    # 54: plus the funds pack's two (the funds and ETFs guide and tutorial 13, Part C, 2.9.2), the same rule (two documents, two entries).
    # 62: plus Knowledge (the product owner's request of 2026-10-26), a section of its own at the top: the home with the glossary and
    # the seven domain pages (docs/knowledge/, WHAT <GO>).
    # 63: plus the eighth Knowledge page, Companies, funds and ETFs (2.9.3).
    # 64: plus Using Drishti with Databricks Delta Lake or Apache Iceberg (docs/guides/DATA_GUIDE.md, 2.9.5), the product owner's
    # request of 2026-10-28: one page, under Data beside the connector guides.
    # 66: plus the lake configuration's two (the lake guide and tutorial 16, Part B) and Data out's two (the Arrow Flight guide and tutorial 17),
    # 2.9.11.c, the same rule (a feature's guide and tutorial, two entries); Flight's reference and client pages are reached from its guide.
    # 2.9.11.b's data inbox, custom functions and MR cube tutorials raised the ceiling to 70; 2.9.11.c's lake and Flight pages to 72.
    # 73: plus Schema to pack (docs/guides/BUILD_GUIDE.md, 2.9.11.c), split from the data guide when it passed 1,500 lines.
    # 75: plus virtual tables' two (the tables guide and tutorial 44, 2.9.11.d), the same rule (a feature's guide and tutorial).
    # 77: plus the public sector's two (the Public sector guide and tutorial 46, 2.9.11.g), the same rule (a domain's guide and tutorial).
    # 76: the docs fold (2.9.11.g): the in-memory lake guide became a section of the data lake guide; the cap is the count, so a new
    # listed page needs a page folded first.
    # 80: the 2.9.11.h docs rewrite (builder D): six build and analyse guides fold into five (Reports, Notebook, Approvals, Build, Embed,
    # plus the Developer guide), each beside its tutorial (10, 14, 24, 5, 16) on its row; the tutorial fold of the same release brings it down.
    assert 30 <= total <= 80, total


def test_every_help_page_belongs_to_exactly_one_section():
    """help.yaml: each page once, in one section and one group; a pair names a tutorial of the same group; a section's id is unique
    and every document folder names a section."""
    catalogue = _catalogue()
    ids = [s["id"] for s in catalogue["sections"]]
    assert len(ids) == len(set(ids))
    seen: dict[str, str] = {}
    for s in catalogue["sections"]:
        for grp in s["groups"]:
            slugs = {g["slug"] for g in grp["guides"]}
            for g in grp["guides"]:
                assert g["slug"] not in seen, f"{g['slug']} in {seen.get(g['slug'])} and {s['id']}"
                seen[g["slug"]] = s["id"]
                if g.get("pair"):
                    assert g["pair"] in slugs, (g["slug"], g["pair"])
                    pair = next(x for x in grp["guides"] if x["slug"] == g["pair"])
                    assert pair.get("kind") == "tutorial" and pair.get("engine") == g.get("engine"), g["slug"]
    assert set(catalogue["documents"].values()) <= set(ids)
    for m in catalogue["most-used"]:
        assert m["slug"] in seen, m


def test_the_library_puts_every_page_and_pack_guide_in_one_section(client):
    import asyncio

    from routes.common import library

    class _Req:
        app = client.app
        state = type("S", (), {"identity": None})()

    lib = asyncio.run(library(_Req()))
    listed = [g for c in lib.categories for g in c["guides"]]
    assert len(listed) == len({g.slug for g in listed}), "a page in two sections"
    for c in lib.categories:
        assert all(g.category == c["id"] for g in c["guides"]), c["id"]
        assert [g for grp in c["groups"] for g in grp["guides"]] == c["guides"], c["id"]


def test_the_front_door_has_search_most_used_and_a_tile_per_section(client):
    hub = client.get("/help").text
    assert 'action="/help/search"' in hub and "data-help-q" in hub and "F1" in hub
    assert "data-help-tasks" in hub and "data-help-release" in hub
    most = hub[hub.index("data-help-most"):hub.index("data-help-asked")]
    assert re.findall(r'href="/help/([\w-]+)"', most) == ["user-guide", "tutorials-index", "release-notes"]
    assert "What&#39;s new" in most or "What's new" in most
    tiles = hub[hub.index("data-help-tiles"):]
    assert re.findall(r'data-section="([\w-]+)"', tiles) == ["get-started", "use", "analyse", "administer", "build-modules", "build-apps",
                                                            "reference", "tutorials", "whats-new", "knowledge"]
    assert "data-help-sections=" in hub and "get-started" in hub[hub.index("data-help-sections="):hub.index("data-help-sections=") + 600]


def test_an_old_section_address_goes_to_the_head_that_holds_it(client):
    for old, new in (("analytics", "analyse"), ("data", "administer"), ("build", "build-apps"), ("operate", "administer")):
        r = client.get(f"/help/section/{old}", follow_redirects=False)
        assert r.status_code == 301 and r.headers["location"] == f"/help/section/{new}", old


def test_an_inner_page_has_the_rail_the_release_and_previous_and_next(client):
    page = client.get("/help/cluster").text
    for text in ('class="hc-rail"', "data-help-release", "data-help-toc", 'rel="prev"', 'rel="next"'):
        assert text in page, text
    assert "fixing the file fixes this page" not in page                              # customer words, not the builder's
    assert 'href="/help/docs-tutorials-22-a-cluster-of-three"' in page[page.index("data-help-related"):]


def test_the_tutorials_head_has_paths_and_tracks(client):
    page = client.get("/help/tutorials").text
    assert "data-help-paths" in page and 'data-track="start"' in page and 'href="/help/docs-tutorials-01-first-15-minutes"' in page


def test_the_f1_panel_answers_the_screens_section_with_open_in_help(client):
    panel = client.get("/help/peek/pivot")
    assert panel.status_code == 200 and "data-help-peek-doc" in panel.text and 'href="/help/bi-pivot"' in panel.text
    anchored = client.get("/help/peek/monitor").text
    assert 'id="monitors"' in anchored and 'href="/help/user-guide#monitors"' in anchored


def test_a_section_page_lists_its_guides_and_searches_only_itself(client):
    page = client.get("/help/section/administer").text
    assert "Clusters and scale" in page and "Install and operate" in page
    assert 'name="section" value="administer"' in page
    hits = client.get("/help/search", params={"q": "cluster", "section": "administer"}).text
    found = set(re.findall(r'<li><a href="/help/([\w-]+)"', "".join(re.findall(r'<ol class="help-results">(.*?)</ol>', hits, re.S))))
    mine = {x["slug"] for g in _pages({"sections": [s for s in _catalogue()["sections"] if s["id"] == "administer"]}) for x in (g, *g.get("children", ()))}
    assert found and found <= mine, found
    assert "data-section-search" in hits and 'href="/help/section/administer"' in hits


def test_an_unknown_section_is_not_found_and_a_guide_links_its_section(client):
    assert client.get("/help/section/no-such-section").status_code == 404
    guide = client.get("/help/cluster").text
    assert 'href="/help/section/administer">Administer</a>' in guide                    # the breadcrumb opens its head
    assert client.get("/help/context/pivot", follow_redirects=False).headers["location"] == "/help/bi-pivot"   # F1


def test_a_lens_hides_no_help_page():
    """A lens is a workspace (ADMIN_GUIDE.md 12): it hides nothing, so Help shows inside a lens what the full product shows."""
    from pathlib import Path as _P
    from core.edition import Edition
    from core.guides import Guide
    from routes.help_routes import shown
    page = Guide("p", "P", "", "x", "guide", "analytics", _P("x.md"))
    assert shown(Edition(), page)
    assert shown(Edition("risk", {}, lens=True), page)
    assert shown(Edition("world", {}, lens=True), page)


def test_a_big_page_renders_once_per_source_version_and_answers_fast(tmp_path):
    """A big page renders once per version of its source, however many ask together: the second answer is a cache hit."""
    import threading
    import time

    from core import guides

    doc = tmp_path / "BIG.md"
    doc.write_text("# Big\n\n" + "\n".join(f"## Symbol {i}\n\nText of {i} with `code`.\n" for i in range(300)), encoding="utf-8")
    lib = guides.Library.__new__(guides.Library)
    g = guides.Guide("big", "Big", "", "book", "document", "c", doc, listed=False)
    lib.guides = {"big": g}
    renders = []
    real = guides.Library._html
    lib._html = lambda *a, **k: (renders.append(1), real(lib, *a, **k))[1]
    out = []
    threads = [threading.Thread(target=lambda: out.append(lib.render("big"))) for _ in range(4)]
    [t.start() for t in threads]
    [t.join() for t in threads]
    assert len(renders) == 1, "four requests at once render the page once"
    t0 = time.perf_counter()
    assert lib.render("big") is out[0]
    assert time.perf_counter() - t0 < 0.05
    doc.write_text(doc.read_text(encoding="utf-8") + "\n## New\n", encoding="utf-8")
    assert "New" in lib.render("big")["html"] and len(renders) == 2, "a changed source renders again"


#: The most one help page may weigh as HTML. A phone loads a page whole: the Elements API reference as one 1.4 MB page (about 1,900 tables) never
#: finished loading there. The largest page of the split reference is 320 KB; a page above this is split into pages (help.yaml ``children:`` with
#: ``section:``), never raised.
HELP_PAGE_BUDGET = 350 * 1024


def test_no_help_page_is_above_the_size_budget():
    from pathlib import Path as _P
    from core.guides import Library
    console = _P(__file__).resolve().parents[1]
    lib = Library(console, console / "config" / "help.yaml", console.parent / "docs", [])
    big = {}
    for slug in lib.guides:
        kb = len(lib.render(slug)["html"].encode("utf-8")) / 1024
        if kb > HELP_PAGE_BUDGET // 1024:
            big[slug] = round(kb)
    assert not big, f"help pages above their size budget ({HELP_PAGE_BUDGET // 1024} KB; split them: help.yaml children + section): {big}"


def test_the_elements_api_reference_is_one_page_per_library_under_an_index():
    import re
    from pathlib import Path as _P
    from core.guides import Library
    console = _P(__file__).resolve().parents[1]
    lib = Library(console, console / "config" / "help.yaml", console.parent / "docs", [])
    api = lib.guides["elements-api"].path                                   # the index: one table row per library, a page of docs/api/ each
    libraries = re.findall(r"^\| \[(drishti-[a-z-]+)\]\(api/\1\.md\)", api.read_text(encoding="utf-8"), re.M)
    assert libraries, "the API index lists a page per library"
    index = lib.render("elements-api")["html"]
    kids = {c.path.stem: c for c in lib.guides.values() if c.parent == "elements-api"}
    assert set(kids) == set(libraries), "one help page for each library of the API index, no more"
    assert {p.stem for p in (api.parent / "api").glob("*.md")} == set(libraries), "every page of docs/api/ is listed in the index"
    for name in libraries:
        assert f'href="/help/{kids[name].slug}"' in index, f"the index links {name}"
        page = lib.render(kids[name].slug)
        assert page["html"] and name in page["text"]
    symbols = set()
    for name in libraries:
        symbols.update(re.findall(r"^#### `([A-Za-z_][\w]*)", (api.parent / "api" / f"{name}.md").read_text(encoding="utf-8"), re.M))
    covered = " ".join(lib.render(c.slug)["text"] for c in kids.values())
    assert all(sym in covered for sym in symbols), "every public symbol is on a library page (and so in the Help search)"


def _split_library(tmp_path, body: str, rows: str, pack: int | None = None):
    """A library over one document written to ``tmp_path``, listed by ``rows`` (help.yaml guide rows)."""
    import core.guides as guides
    from core.guides import Library
    docs = tmp_path / "docs"
    docs.mkdir(exist_ok=True)
    (docs / "D.md").write_text(body, encoding="utf-8")
    cat = tmp_path / "help.yaml"
    cat.write_text("sections:\n  - id: build\n    groups:\n      - title: G\n        guides:\n" + rows, encoding="utf-8")
    sections = [{"id": "build", "name": "Build"}]
    if pack is not None:
        guides.AUTO_PACK = pack
    return Library(tmp_path, cat, docs, [], sections)


DOC = ("# Doc\n\nIntro words. [one](#one) [two](#two-deep) [three](#three)\n\n## Contents\n\nIndex.\n\n## One\n\nBody one.\n\n### Same\n\nx\n\n"
       "## Two\n\n#### Two deep\n\n````\n```\n## Fenced\n```\n## Not a heading\n````\n\n### Same\n\ny [back](#one)\n\n## Three\n\nBody three.\n")
ROWS = ("          - { slug: d, doc: D.md, title: D, children: [\n"
        "              { slug: d-one, doc: D.md, title: One, section: One, until: Two },\n"
        "              { slug: d-two, doc: D.md, title: Two, section: Two, until: \"@end\" } ], section: \"@intro\" }\n")


def test_a_page_runs_from_its_heading_until_another_and_a_fence_keeps_its_own_marker(tmp_path):
    lib = _split_library(tmp_path, DOC, ROWS)
    one, two = lib.render("d-one")["text"], lib.render("d-two")["text"]
    assert "Body one" in one and "Body three" not in one and "Two deep" not in one
    assert "Body three" in two and "Not a heading" in two, "until @end runs to the end; the four-backtick block is code, not headings"
    assert "Fenced" in two and "Intro words" in lib.render("d")["text"] and "Body one" not in lib.render("d")["text"]


def test_anchors_follow_the_split_in_links_contextual_targets_and_repeats(tmp_path):
    lib = _split_library(tmp_path, DOC, ROWS)
    assert lib.address("d#two-deep") == "d-two#two-deep" and lib.address("d#same-1") == "d-two#same-1" and lib.address("d#same") == "d-one#same"
    assert lib.address("d#two") == "d-two" and lib.address("d#contents") == "d#contents" and lib.address("elsewhere#x") == "elsewhere#x"
    parent = lib.render("d")["html"]
    assert 'href="/help/d-one"' in parent and 'href="/help/d-two#two-deep"' in parent
    two = lib.render("d-two")["html"]
    assert 'href="/help/d-one"' in two and 'id="same-1"' in two and 'id="two-deep"' in two, "a repeated heading keeps its document-wide anchor on its page"


def test_split_auto_packs_the_sections_of_a_big_document_into_pages_that_cover_it_once(tmp_path):
    import core.guides as guides
    saved = guides.AUTO_PACK
    try:
        lib = _split_library(tmp_path, DOC, "          - { slug: d, doc: D.md, title: D, split: auto }\n", pack=60)
        kids = [g for g in lib.guides.values() if g.parent == "d"]
        assert [k.slug for k in kids][:1] == ["d-2"] and all(k.title.startswith("D: ") and " to " in k.title for k in kids)
        pages = [lib.render(s)["text"] for s in ("d", *[k.slug for k in kids])]
        for word in ("Intro words", "Body one", "Body three", "Not a heading"):
            assert sum(word in t for t in pages) == 1, word
        assert 'href="/help/d-2"' in lib.render("d")["html"], "the first page lists the others"
    finally:
        guides.AUTO_PACK = saved


def test_every_split_document_is_on_its_pages_once_and_its_targets_resolve():
    from pathlib import Path as _P
    import yaml
    from core.guides import INTRO, Library, _scan, _span
    console = _P(__file__).resolve().parents[1]
    lib = Library(console, console / "config" / "help.yaml", console.parent / "docs", [])
    for slug, g in lib.guides.items():
        if g.section != INTRO or not g.children:
            continue
        lines = g.path.read_text(encoding="utf-8").splitlines()
        heads = _scan(lines)
        covered = []
        beside = [o for o in lib.guides.values() if o.path == g.path and not o.parent and o.slug != slug and o.section and o.section != INTRO]
        for page in (g, *[c for c in g.children if c.path == g.path], *beside):   # a child with a document of its own (the API pages) is whole
            span = _span(lines, heads, page.section, page.until)
            assert span, f"{page.slug}: heading not found: {page.section!r} until {page.until!r}"
            covered += list(range(span[2], span[3]))
        h2 = [k for k, h in enumerate(heads) if h[1] == 2]
        assert not [k for k in h2 if covered.count(k) != 1], f"{slug}: every ## section is on exactly one page"
    data = yaml.safe_load((console / "config" / "help.yaml").read_text(encoding="utf-8"))
    for table in ("contextual", "knowledge"):
        for key, target in (data.get(table) or {}).items():
            where = lib.address(str(target))
            page, _, anchor = where.partition("#")
            assert page in lib.guides, f"{table}.{key}: {target} -> {where}: no such page"
            if anchor and lib.guides[page].kind != "document" or anchor and "#" in where:
                ids = lib.render(page)["html"]
                assert f'id="{anchor}"' in ids, f"{table}.{key}: {target} -> {where}: the page has no such anchor"


def test_administer_page_opens_by_link_for_a_plain_user_but_is_not_offered(client, monkeypatch):
    """A section's roles: means not offered (no rail, list or search; its own page 404); a guide's roles: means secret (help.yaml)."""
    async def plain(cookie, _backend):
        return Identity("pat", "Pat", ("viewer",), None)
    monkeypatch.setattr(client.app.state.auth, "current", plain)
    for slug in ("deployment-qa", "configuration"):
        r = client.get(f"/help/{slug}")
        assert r.status_code == 200, slug
        assert 'href="/help/section/administer"' not in r.text and "data-cfg-admin" not in r.text, slug
        assert ">Administer</span>" in r.text, slug
    assert client.get("/help/section/administer").status_code == 404
    found = set(re.findall(r'<li><a href="/help/([\w-]+)', "".join(re.findall(r'<ol class="help-results">(.*?)</ol>',
                                                                            client.get("/help/search", params={"q": "cluster"}).text, re.S))))
    mine = {x["slug"] for s in _catalogue()["sections"] if s["id"] == "administer" for g in _pages({"sections": [s]}) for x in (g, *g.get("children", ()))}
    assert found and not found & mine, found & mine
    assert client.get("/help/capability-statement").status_code == 404


def test_the_help_targets_name_the_pages_a_person_opens_only_by_link(client, monkeypatch):
    """GET /help/api/targets ``by_link``: the pages of a section not offered to the person (Administer, children too), never a secret page;
    nothing for an administrator, who is offered every section (the doors check opens each by direct link)."""
    assert client.get("/help/api/targets").json()["by_link"] == []

    async def plain(cookie, _backend):
        return Identity("pat", "Pat", ("viewer",), None)
    monkeypatch.setattr(client.app.state.auth, "current", plain)
    by_link = set(client.get("/help/api/targets").json()["by_link"])
    assert {"deployment-qa", "configuration", "stores-aerospike", "load-market-data", "operations-start", "benchmark"} <= by_link, by_link
    assert "capability-statement" not in by_link and len(by_link) >= 40


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
