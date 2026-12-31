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

"""The data map, DATAMAP (docs/guides/USER_GUIDE.md "The data map"): the page draws what the server infers (kinds, counts, contract joins and
their coverage), with domains from config/datamap.yaml (presentation only; a pack it does not name is a domain of its own), an automatic
layout, the commands that open each kind, and contract, guide and WHAT links that resolve; findings for joins whose ids mostly name nothing;
the reserved word DATAMAP with its focus; the Views menu; Help."""
import re

import pytest

from core import datamap


@pytest.fixture
def shipped(with_packs):
    with_packs("trading", "core", "counterparty-risk")


def test_the_map_draws_every_kind_the_server_infers_with_counts_joins_and_a_finding(client, shipped):
    page = client.get("/datamap").text
    for text in ("data-datamap", 'data-view="map"', 'data-layout="grouped"', "Data map", "DATAMAP", "15,000", "computed", "data-graph",
                 "1 finding", "Trade.PORTFOLIO → Book: 1 of 4 ids match (25%)", ">Trades<", ">Organisation<", "data-chip-set=\"counterparty-risk\"", "drishti_datamap.js",
                 "drishti_datamap.css", "drishti-graph-core/drishti_graph_core.js", "drishti-graph-core/drishti_graph-core.css", 'data-set-view="cards"', 'data-chip-set="trades"',
                 "stored in the lake", "computed on demand"):
        assert text in page, text
    assert "<svg" not in page.split("data-datamap", 1)[1].split("data-pane=\"cards\"", 1)[0], "the map is drishti-graph's, not a drawn svg"
    assert 'style="' not in page.split("data-datamap", 1)[1], "no inline style (CSP)"
    assert 'data-layout="layered"' in client.get("/datamap?layout=layered").text and 'data-layout="grouped"' in client.get("/datamap?layout=nonsense").text


def test_the_model_links_each_kind_to_its_command_contract_guide_and_what(client, shipped):
    m = client.get("/datamap/data").json()
    trade = next(k for k in m["kinds"] if k["kind"] == "trade")
    assert trade["commands"][0] == {"text": "TRD T-1", "href": "/go?q=TRD%20T-1"}, "the command registry's example"
    assert trade["open"] == "/go?q=TRD%20T-1"
    cpty = next(k for k in m["kinds"] if k["kind"] == "counterparty")      # a kind of a shipped pack (core): its contract is in Help
    labels = {l["label"]: l["href"] for l in cpty["links"]}
    assert labels["Data contract"].startswith("/help/docs-contracts-packs-core#cpty-counterparty"), labels
    cp = next(j for j in m["joins"] if j["field"] == "COUNTERPARTY")
    assert cp["text"] == "15,000 of 15,000 ids match (100%)" and not cp["low"] and cp["cross"]
    exp = next(j for j in m["joins"] if j["from"] == "exposure-result")
    assert exp["text"].startswith("computed on demand")
    for k in m["kinds"]:
        assert not {"x", "y", "w", "h"} & set(k), "the page lays the map out (drishti-graph); the server places nothing"
    names = [d["id"] for d in m["domains"]]
    assert names == ["trades", "organisation", "counterparty-risk"], "config/datamap.yaml's order"


@pytest.mark.needs_dmod
@pytest.mark.needs_jar
def test_the_core_pack_gives_a_kind_its_form_and_a_domain_its_sources(client, shipped):
    """The core pack's forms come from the pack manifest the Java resolver finds (tools/resolved.py asks the kernel jar): with no built jar the
    console knows no pack folder, hence no form, so the pack-folder answers of the map (the form, the README sources) are tested here, and this test needs the jar and says so instead of failing on an empty list."""
    import javacmd
    if javacmd.server_jar(required=False) is None:
        pytest.skip("no built kernel jar (python tools/drishti.py build jar): the resolver cannot say where the core pack is")
    m = client.get("/datamap/data").json()
    cpty = next(k for k in m["kinds"] if k["kind"] == "counterparty")
    assert cpty["commands"][0]["text"] == "FORM core counterparty", "a kind with no example: its form"
    org = next(d for d in m["domains"] if d["id"] == "organisation")
    assert org["sources"] and "Synthetic" in org["sources"][0], "comes from: the pack README's sources"
    assert {"id": "trades", "title": "Trades", "fields": ["COUNTERPARTY", "PORTFOLIO"]} in org["crosses"]


def test_every_link_of_the_map_resolves(client, shipped):
    m = client.get("/datamap/data").json()
    hrefs = {l["href"] for k in m["kinds"] for l in k["links"]} | {l["href"] for d in m["domains"] for l in d["links"]}
    assert hrefs
    for href in hrefs:
        r = client.get(href.split("#")[0], follow_redirects=True)
        assert r.status_code == 200, href
        anchor = href.split("#")[1] if "#" in href else ""
        if anchor and href.startswith("/help/"):
            assert f'id="{anchor}"' in r.text, href


def test_a_pack_no_configuration_names_is_a_domain_of_its_own_and_is_laid_out():
    server = {"state": "ready", "packs": [{"name": "trading", "title": "Trading"}, {"name": "acme", "title": "Acme widgets"}],
              "kinds": [{"kind": "trade", "pack": "trading", "label": "Trade", "count": 3, "computed": False},
                        {"kind": "widget", "pack": "acme", "label": "Widget", "count": 2, "computed": False},
                        {"kind": "maker", "pack": "acme", "label": "Maker", "count": 1, "computed": False}],
              "joins": [{"from": "widget", "field": "MAKER", "to": "maker", "state": "checked", "rows": 2, "filled": 2, "values": 2, "matched": 2},
                        {"from": "widget", "field": "TRADE_ID", "to": "trade", "state": "checked", "rows": 2, "filled": 2, "values": 2, "matched": 0}]}
    m = datamap.build(server, {}, {"domains": [{"id": "trades", "title": "Trades", "packs": ["trading"]}]}, [])
    assert [(d["id"], d["title"]) for d in m["domains"]] == [("trades", "Trades"), ("acme", "Acme widgets")]
    widget = next(k for k in m["kinds"] if k["kind"] == "widget")
    assert widget["domain"] == "acme" and widget["degree"] == 2
    assert [f["field"] for f in m["findings"]] == ["TRADE_ID"], "0 of 2 ids match: a finding"
    assert datamap.build(server, {}, {}, [])["domains"][0]["title"] == "Trading", "no configuration at all: one domain per pack"


def test_a_pack_guide_resolves_through_the_help_of_its_module():
    """A module's help page that names its pack (``pack:`` in its help file; slug ``module-<id>-<n>``) is the pack's guide link."""
    from types import SimpleNamespace as NS

    server = {"state": "ready", "packs": [{"name": "acme", "title": "Acme widgets"}],
              "kinds": [{"kind": "widget", "pack": "acme", "label": "Widget", "count": 2, "computed": False}], "joins": []}
    lib = NS(guides={"module-acme-1": NS(slug="module-acme-1", title="Acme guide", pack="acme", packs=()),
                     "module-other-1": NS(slug="module-other-1", title="Other", pack="other", packs=())}, by_file={}, moved={})
    kind = datamap.build(server, {}, {}, [], lib=lib)["kinds"][0]
    assert {"label": "Acme guide", "href": "/help/module-acme-1"}.items() <= next(l for l in kind["links"] if l["href"] == "/help/module-acme-1").items()
    bare = datamap.build(server, {}, {}, [], lib=NS(guides={}, by_file={}, moved={}))["kinds"][0]
    assert not any(l["href"].startswith("/help/module-") for l in bare["links"])


def test_one_edge_per_pair_of_joined_kinds_the_same_every_time(client, shipped):
    a = client.get("/datamap/data").json()
    b = client.get("/datamap/data").json()
    assert a["lines"] == b["lines"] and [k["kind"] for k in a["kinds"]] == [k["kind"] for k in b["kinds"]]
    pairs = [(l["from"], l["to"]) for l in a["lines"]]
    assert len(pairs) == len(set(pairs)), "one edge per pair, whatever the number of fields joining them"
    trade = next(l for l in a["lines"] if (l["from"], l["to"]) == ("trade", "counterparty"))
    assert trade["fields"] == ["COUNTERPARTY"] and trade["cross"] and not trade["low"]
    assert any(l["low"] for l in a["lines"]), "the finding's edge"
    assert not {"x1", "y1", "x2", "y2"} & set(trade), "no coordinates: the page lays it out"


@pytest.mark.parametrize("typed,where", [("DATAMAP <GO>", "/datamap"), ("datamap", "/datamap"), ("DATAMAP trade", "/datamap?q=trade"),
                                         ("DataMap counterparty credit", "/datamap?q=counterparty%20credit")])
def test_the_reserved_word_datamap_opens_the_page(client, typed, where):
    r = client.get("/go", params={"q": typed}, follow_redirects=False)
    assert r.status_code == 303 and r.headers["location"] == where


@pytest.mark.parametrize("words,where", [("trade", "/datamap?kind=trade"), ("CPTY", "/datamap?kind=counterparty"),
                                         ("counterparty", "/datamap?kind=counterparty"), ("organisation", "/datamap?domain=organisation"),
                                         ("counterparty-risk", "/datamap?domain=counterparty-risk"), ("LEI", "/datamap?find=LEI")])
def test_datamap_words_focus_a_kind_or_a_domain(client, shipped, words, where):
    r = client.get("/datamap", params={"q": words}, follow_redirects=False)
    assert r.status_code == 303 and r.headers["location"] == where


def test_the_view_and_the_selection_come_from_the_address(client, shipped):
    page = client.get("/datamap", params={"view": "cards", "kind": "trade"}).text
    assert 'data-view="cards" data-kind="trade" data-domain="trades"' in page
    assert re.search(r'<section class="dmap-map" data-pane="map" aria-label="Map"\s+hidden>', page)
    assert 'class="dm-card on" href="/datamap?view=cards&amp;domain=trades"' in page
    assert 'value="DATAMAP trade"' in page, "the command line says what is open"


def test_the_page_follows_the_server_while_it_is_still_checking(client, backend, shipped):
    backend.datamap_state = "checking"
    page = client.get("/datamap").text
    assert "Counting and checking the data" in page
    assert client.get("/datamap/data").json()["state"] == "checking"


def test_datamap_in_the_type_ahead_the_views_menu_and_help(client, shipped):
    s = client.get("/api/search", params={"in": "command", "q": "DATAMAP coun"}).json()["items"]
    assert s[0]["mnemonic"] == "DATAMAP" and s[0]["href"] == "/datamap?q=coun" and s[0]["complete"] == "DATAMAP coun"
    page = client.get("/t").text
    assert 'href="/datamap"' in page and "Every kind of data, how it joins and how much there is · also DATAMAP &lt;GO&gt;" in page
    where = client.get("/help/address", params={"target": "cli-guide#205-the-data-map"}).json()["href"]       # the Help split: the page that holds the heading
    guide = client.get("/help/" + where.partition("#")[0]).text
    assert 'id="205-the-data-map"' in guide


def test_a_modules_contract_pages_give_the_map_links_into_its_help(tmp_path):
    """A hosted module's ``docs/contracts/`` pages (listed in its help.yaml) feed the map's contract links, after the framework's own."""
    from types import SimpleNamespace
    fw, mod = tmp_path / "docs", tmp_path / "modules" / "greeter" / "docs"
    (fw / "contracts" / "packs").mkdir(parents=True)
    (mod / "contracts" / "packs").mkdir(parents=True)
    page = mod / "contracts" / "packs" / "greeter.md"
    page.write_text("# Greeter\n\n## GRT: Greeting (`greeter-greeting`)\n", encoding="utf-8")
    own = mod / "contracts" / "GRT.md"
    own.write_text("# GRT\n", encoding="utf-8")
    lib = SimpleNamespace(by_file={page.resolve(): "module-greeter-1", own.resolve(): "module-greeter-2"}, guides={}, moved={})
    server = {"state": "ready", "packs": [{"name": "greeter", "title": "Greeter"}],
              "kinds": [{"kind": "greeter-greeting", "pack": "greeter", "code": "GRT", "label": "Greeting", "count": 1},
                        {"kind": "greeter-other", "pack": "greeter", "label": "Other", "count": 1}], "joins": []}
    none = datamap.build(server, {}, {}, [], lib, None, {}, fw)
    assert all(not k["links"] for k in none["kinds"]), "the framework's docs alone know no contract page of the module"
    m = datamap.build(server, {}, {}, [], lib, None, {}, fw, [mod])
    by = {k["kind"]: k["links"] for k in m["kinds"]}
    assert by["greeter-greeting"] == [{"label": "Data contract", "href": "/help/module-greeter-2"}], "its own page by code"
    assert by["greeter-other"] == [{"label": "Data contract", "href": "/help/module-greeter-1"}]   # no page of its own: the pack's page, no section
    assert m["domains"][0]["links"] == [{"label": "Data contracts", "href": "/help/module-greeter-1"}]


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
