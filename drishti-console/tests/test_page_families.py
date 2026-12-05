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


"""The coverage ratchet of the shadow-render harness (i9d lane D1): every Jinja template is classified into one of the thirteen page
families (page_families.FAMILIES), so a new template cannot appear without a family, and Jinja cannot grow something Sutra has no
family for. A quick file check (no server, no browser)."""
from __future__ import annotations

import pytest

import page_families as F

pytestmark = pytest.mark.static

THIRTEEN = ["shell", "entity-view", "terminal-lists", "state-pages", "admin", "bi", "build-designer", "help", "personal", "auth-embed", "genui",
            "banking", "mail"]


def test_there_are_thirteen_families():
    assert list(F.FAMILIES) == THIRTEEN


def test_no_template_is_in_two_families():
    seen: dict[str, str] = {}
    for fam, ts in F.FAMILIES.items():
        for t in ts:
            assert t not in seen, f"{t} is in {seen[t]} and {fam}"
            seen[t] = fam


def test_every_template_on_disk_is_classified():
    missing = sorted(set(F.discover()) - set(F.OF))
    assert not missing, f"templates with no family (add each to page_families.FAMILIES): {missing}"


def test_every_classified_template_exists():
    gone = sorted(set(F.OF) - set(F.discover()))
    assert not gone, f"classified templates that are gone (remove them from page_families.FAMILIES): {gone}"


def test_the_mails_are_the_only_out_of_scope_family():
    assert all(F.kind_of(t) == "mail" for t in F.FAMILIES["mail"])
    assert not [t for f, ts in F.FAMILIES.items() if f != "mail" for t in ts if F.kind_of(t) == "mail"]


def test_the_table_adds_up():
    t = F.table()
    total = t.pop("total")
    assert "UNCLASSIFIED" not in t
    assert total["files"] == len(F.discover()) == sum(r["files"] for r in t.values())
    assert total["pages"] == total["skeleton"] + total["real"]
    assert total["files"] == total["pages"] + total["partial"] + total["macro"] + total["layout"] + total["mail"]


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
