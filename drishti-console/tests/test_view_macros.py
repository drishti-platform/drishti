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

"""The view parts as macros (INTEGRATION_GUIDE.md › Drishti Elements: the design, step 5): the console's view page is rendered by them."""
import re


from conftest import CONSOLE

KIND, ID = "trade", "IRS-47102"


def test_the_console_page_keeps_its_help_links_and_downloads(client):
    page = client.get(f"/v/{KIND}/{ID}").text
    assert 'href="/help/panels#' in page and "data-export-panel=" in page
    assert client.get("/help/panels", follow_redirects=True).status_code == 200      # the link opens (help.yaml moved:), the #<kind> kept by the browser


def test_provenance_banners_come_from_the_macro_and_the_embed_has_no_console_link(client):
    env = client.app.state.templates.env
    parts = env.get_template("_macros/view.html").module
    vm = {"ref": {"id": "T-1"}, "provenance": {"source": "ledger", "stale": True, "updatedAt": "2026-10-06T10:00:00Z", "staleAfter": "PT5M"}}
    html = str(parts.provenance_banners(vm, "live", {}, True))
    assert "stale-banner" in html and "<b>ledger</b> is behind" in html and "5m" in html
    dated = {"ref": {"id": "T-1"}, "provenance": {"source": "ledger"}}
    assert "Back to live" in str(parts.provenance_banners(dated, "2026-10-01", {"selected": "2026-10-01"}, False, "/v/x"))
    assert "Back to live" not in str(parts.provenance_banners(dated, "2026-10-01", {"selected": "2026-10-01"}, True))
    partial = {"ref": {"id": "BOOK-X"}, "provenance": {"source": "trade-pages", "partial": True,
                                                       "missing": ["node drishti-c (dead): not asked: it cannot be reached now"]}}
    html = str(parts.provenance_banners(partial, "live", {}, True))          # Drishti*net: a grouped page with a node down says so
    assert "data-partial" in html and "<b>Partial</b>" in html and "drishti-c (dead)" in html
    assert "data-partial" not in str(parts.provenance_banners(vm, "live", {}, True))


def test_how_this_view_was_built_links_its_sutra_to_the_designer_and_its_source_to_the_connector():
    """The provenance panel: the Sutra that drew the page opens in the designer, the connector it was read from opens on its page."""
    from jinja2 import Environment, FileSystemLoader
    env = Environment(loader=FileSystemLoader(str(CONSOLE / "web" / "templates")), extensions=["jinja2.ext.do"])
    from core import base_path, half_up
    half_up.install(env)
    base_path.install(env)                      # BASE and the filter u (core/base_path.py)
    env.globals["design_on"] = lambda: True                 # the full product: Build and Studio on (the app sets it per request)
    t = env.from_string('{% from "_macros/panels.html" import panel %}{{ panel(p) }}')
    fields = [{"label": "Layout", "text": "Sutra endur-comswap v2 + inference"}, {"label": "Fingerprint", "text": "a1b2"},
              {"label": "Source", "text": "trade-endur, gen 4"}]
    h = t.render(p={"id": "built", "kind": "provenance", "title": "How this view was built", "data": {"fields": fields}})
    assert '<a data-prov-sutra href="/studio?sutra=endur-comswap%402"' in h and ">endur-comswap v2</a> + inference" in h
    assert '<a data-prov-source href="/admin/connectors/trade-endur"' in h and ">trade-endur</a>, gen 4" in h
    fields[0]["text"] = "inferred from the shape of the document"
    h = t.render(p={"id": "built", "kind": "provenance", "title": "How this view was built", "data": {"fields": fields}})
    assert "data-prov-sutra" not in h and "inferred from the shape of the document" in h


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['module', 'module_trading_systems']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
