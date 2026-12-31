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

"""The live lookup's cache tables (news-and-markets: lookup-news, lookup-quote in newslake) hold what a person looked up, internal only:
the committed test data has no dataset of them, and ``lake demo`` refuses one in words before it writes anything. (make_bundle.py lives in
the index repository and is checked there.)"""
import sys
from pathlib import Path
from types import SimpleNamespace

import pytest
import yaml

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
sys.path.insert(0, str(HERE))
sys.path.insert(0, str(ROOT / "tools"))

import demo  # noqa: E402

NEWS = ROOT / "modules" / "news_and_events" / "packs" / "news-and-markets" / "pack.yaml"


def _packs():
    return SimpleNamespace(raw={"news-and-markets": yaml.safe_load(NEWS.read_text(encoding="utf-8"))})


def test_the_news_packs_lookup_names_its_two_cache_kinds():
    assert demo.lookup_cache_kinds(_packs().raw) == {"lookup-news": "news-and-markets", "lookup-quote": "news-and-markets"}


def test_lake_demo_refuses_a_dataset_of_a_cache_kind_in_words():
    datasets = [{"folder": "news-and-markets/quote", "kind": "quote"}, {"folder": "news-and-markets/lookup-quote", "kind": "lookup-quote"}]
    with pytest.raises(SystemExit) as refused:
        demo.refuse_lookup_caches(datasets, _packs())
    words = str(refused.value)
    assert "news-and-markets/lookup-quote (lookup-quote)" in words and "internal only" in words and "never committed" in words
    assert "news-and-markets/quote (quote)" not in words
    demo.refuse_lookup_caches(datasets[:1], _packs())                      # the snapshot's own kinds pass


def test_the_committed_test_data_holds_no_cache_kind():
    doc = yaml.safe_load((ROOT / "data" / "testdata" / "testdata.yaml").read_text(encoding="utf-8"))
    demo.refuse_lookup_caches(doc["datasets"], _packs())
    assert not list((ROOT / "data" / "testdata" / "news-and-markets").glob("lookup-*"))


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
