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

"""The named lakes besides the demo lake (newslake, worldlake, regulators, capitalmarket, referencelake) ship as definitions:
nothing shipped points at them (the product owner, 2026-11-07: "do not point anything to any of these lakes except the demo lake"), with three
exceptions by design: the data feeds (config/feeds/*.yaml) name the lake they load (the owner placed them, GLEIF in referencelake); the
public-sector module's packs read worldlake and newslake, which their daily feeds fill (docs/guides/WORLD_DATA_GUIDE.md); and two packs
keep one store each over what their own feed loads, beside their demo-lake store (FEED_STORES: quotes and headlines in newslake, prices
in capitalmarket). So those lake files hold exactly those connectors' tables, only they (and the feeds) name them, and the other lakes
ship empty."""
import pathlib
import re
import sys

import yaml
import module_layout  # noqa: E402  (the folders of a module resource kind in a checkout)

ROOT = pathlib.Path(__file__).resolve().parents[1]
if str(ROOT / "tools") not in sys.path:
    sys.path.insert(0, str(ROOT / "tools"))
from resolved import pack_dir  # noqa: E402  (where a pack is: the Java resolver's answer, tools/resolved.py)
import pytest
NAMED = ("newslake", "worldlake", "regulators", "capitalmarket", "referencelake")
EMPTY = ("regulators", "referencelake")
WORD = re.compile(r"\b(" + "|".join(NAMED) + r")\b")
# the public-sector packs and the lake each one's connector reads (config/packs/<pack>/pack.yaml)
PUBLIC_SECTOR = {"world-development": "worldlake", "central-banks": "worldlake", "national-statistics": "worldlake", "oecd": "worldlake",
                 "official-news": "newslake", "gdelt-events": "newslake"}
# the packs with one store over what their own feed loads (the pack: its connector, the lake, the feed), beside their demo-lake store
FEED_STORES = {"news-and-markets": ("news-feed-store", "newslake", "news-and-markets"),
               "us-equities": ("us-equities-price-store", "capitalmarket", "yahoo-prices")}
# the packs' live-lookup cache (written by the host on a person's lookup, never by a feed): the connector and the lake it reads
LOOKUP_CACHES = {"news-and-markets": ("news-lookup-cache", "newslake")}


def _connectors_lake_tables(lake: str) -> set[str]:
    out = set()
    for pack in (*PUBLIC_SECTOR, *FEED_STORES):
        m = yaml.safe_load((pack_dir(pack) / "pack.yaml").read_text(encoding="utf-8"))
        for c in (m.get("connectors") or {}).values():
            s = c.get("settings") or {}
            if s.get("lake") == lake:
                out |= {t.strip() for t in str(s.get("lake-tables", "")).split(",") if t.strip()}
    return out


def test_the_empty_lakes_ship_as_definitions_with_no_tables():
    for name in NAMED:
        f = ROOT / "config" / "lakes" / f"{name}.yaml"
        doc = yaml.safe_load(f.read_text(encoding="utf-8"))
        assert doc["lake"] == name, f
        if name in EMPTY:
            assert not doc.get("tables"), f


@pytest.mark.needs_jar
def test_the_read_lakes_hold_exactly_their_connectors_tables():
    for lake in ("worldlake", "newslake", "capitalmarket"):
        doc = yaml.safe_load(module_layout.resource_file("lakes", f"{lake}.yaml", ROOT).read_text(encoding="utf-8"))
        assert set(doc.get("tables") or {}) == _connectors_lake_tables(lake), lake
        for table, entry in doc["tables"].items():
            assert entry.get("id"), f"{lake}: {table} names no id"


@pytest.mark.needs_jar
def test_each_public_sector_pack_reads_its_lake_and_its_feed_loads_it():
    for pack, lake in PUBLIC_SECTOR.items():
        m = yaml.safe_load((pack_dir(pack) / "pack.yaml").read_text(encoding="utf-8"))
        module = pack_dir(pack).parent.parent.name          # the module that ships the pack (i8: external_data, news_and_events)
        assert m["domain"] == module, pack
        lakes = {(c.get("settings") or {}).get("lake") for c in (m.get("connectors") or {}).values()}
        assert lakes == {lake}, pack
        feed = yaml.safe_load((ROOT / "config" / "feeds" / f"{pack}.yaml").read_text(encoding="utf-8"))
        assert feed["lake"] == lake and feed["options"]["module"] == "economy", pack
        assert {d["pack"] for d in feed["datasets"].values()} == {pack}, pack
        assert {d["kind"] for d in feed["datasets"].values()} == set(m["kinds"]), pack


@pytest.mark.needs_jar
def test_a_feed_store_reads_the_lake_its_feed_loads_and_only_it_and_a_lookup_cache_leave_the_demo_lake():
    for pack, (store, lake, feed) in FEED_STORES.items():
        m = yaml.safe_load((pack_dir(pack) / "pack.yaml").read_text(encoding="utf-8"))
        lakes = {name: (c.get("settings") or {}).get("lake") for name, c in m["connectors"].items() if (c.get("settings") or {}).get("lake")}
        assert lakes.pop(store) == lake, pack
        if pack in LOOKUP_CACHES:
            cache, cache_lake = LOOKUP_CACHES[pack]
            assert lakes.pop(cache) == cache_lake, pack
            assert not set(m["connectors"][cache]["kinds"]) & set(m["routes"]), f"{cache}: its kinds are never in a routed chain"
        assert set(lakes.values()) == {"demo"}, pack
        spec = yaml.safe_load((ROOT / "config" / "feeds" / f"{feed}.yaml").read_text(encoding="utf-8"))
        assert spec["lake"] == lake, feed
        kinds = set(m["connectors"][store]["kinds"])
        assert kinds <= {d["kind"] for d in spec["datasets"].values()}, f"{store} serves a kind its feed {feed} does not load"
        assert all(m["routes"][k] == store for k in kinds), f"{pack}: what the feed loaded is asked first"


@pytest.mark.needs_jar
def test_a_feed_store_is_healthy_while_empty_and_only_the_news_one_is_on_as_shipped():
    on = {"news-and-markets": "true", "us-equities": "false"}          # prices are internal use only: off until someone turns them on
    for pack, (store, _lake, _feed) in FEED_STORES.items():
        c = yaml.safe_load((pack_dir(pack) / "pack.yaml").read_text(encoding="utf-8"))["connectors"][store]
        assert c["settings"]["may-be-empty"] is True, f"{store}: nothing is loaded until its feed has run"
        assert str(c["enabled"]).endswith(":" + on[pack] + "}"), f"{store} enabled: {c['enabled']}"


def test_the_server_jar_ships_the_lake_of_every_feed_store():
    """A home with no lake file of its own (a jar beside its modules) still knows the lake: the store is empty, not failed."""
    res = ROOT / "lake" / "drishti-lake-host" / "src" / "main" / "resources" / "drishti" / "lakes"
    listed = {x.strip() for x in (res / "shipped.txt").read_text(encoding="utf-8").splitlines() if x.strip() and not x.startswith("#")}
    for _pack, (store, lake, _feed) in FEED_STORES.items():
        assert lake in listed, f"{store}: the jar does not list lake {lake}"
        assert (res / f"{lake}.yaml").read_bytes() == (ROOT / "config" / "lakes" / f"{lake}.yaml").read_bytes(), lake


@pytest.mark.needs_jar
def test_nothing_else_shipped_points_at_them():
    places = [*ROOT.glob("config/connectors/*.yaml"), *ROOT.glob("config/engines/*.yaml"), ROOT / "config" / "dataload.yaml",
              *ROOT.glob("config/packs/**/*.yaml"), *ROOT.glob("modules/**/packs/**/*.yaml"), *ROOT.glob("kernel/drishti-server/src/main/resources/**/*.yaml"),
              *ROOT.glob("deploy/stack/*.yaml")]
    allowed = {pack_dir(p) for p in (*PUBLIC_SECTOR, *FEED_STORES)}    # the public-sector packs' own files, and the two feed stores'
    hits = []
    for f in places:
        if not f.is_file() or any(f.is_relative_to(a) for a in allowed):
            continue
        for n, line in enumerate(f.read_text(encoding="utf-8", errors="replace").splitlines(), 1):
            code = line.split("#", 1)[0]
            if WORD.search(code) and re.search(r"lake\s*[:=]|DATALOAD_LAKE", code):
                hits.append(f"{f.relative_to(ROOT)}:{n}: {line.strip()}")
    assert not hits, "a shipped file points at a named lake that only the public-sector packs may read:\n" + "\n".join(hits)


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
