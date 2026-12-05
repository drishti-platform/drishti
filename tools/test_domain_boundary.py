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

"""Guards G14 to G19 (tools/domain_boundary.py): the tree holds no more domain in the framework's root than the baseline says, and the
baseline only shrinks (its ceilings are edited by hand, down)."""
from __future__ import annotations

import sys
from pathlib import Path

import pytest

sys.path.insert(0, str(Path(__file__).resolve().parent))
import domain_boundary as db  # noqa: E402

pytestmark = pytest.mark.static


def test_the_framework_holds_no_more_domain_than_the_baseline():
    bad = db.problems(db.found(), db.baseline(), db.ceilings())
    assert not bad, "\n".join(bad)


def test_the_check_names_new_stale_and_a_raised_ceiling():
    assert any(b.startswith("NEW") for b in db.problems(["G14 a"], [], {g: 0 for g in db.GUARDS}))
    assert any(b.startswith("STALE") for b in db.problems([], ["G14 a"], {**{g: 0 for g in db.GUARDS}, "G14": 1}))
    assert any("ceiling" in b for b in db.problems(["G14 a"], ["G14 a"], {g: 0 for g in db.GUARDS}))
    assert not db.problems(["G14 a"], ["G14 a"], {**{g: 0 for g in db.GUARDS}, "G14": 1})


def test_the_framework_names_no_domain_application():
    """G19: the mothership names none of the applications that live in their own repositories (no baseline: it is empty)."""
    assert db.g19() == []
    assert db.FOREIGN.search("Genomics") and db.FOREIGN.search("a genomicist") and not db.FOREIGN.search("banking")


def test_every_owner_pattern_is_real():
    assert db.owners() and all(db.owners().values())
    assert db._glob_match("config/homes/banking/a.yaml", "config/**/banking/**")
    assert db._glob_match("config/engines/var.yaml", "config/engines/var.yaml")
    assert not db._glob_match("config/engines/var2.yaml", "config/engines/var.yaml")
    assert not db._glob_match("tools/pvgen/x/y.py", "tools/pvgen/*")


def test_the_vocabulary_comes_from_the_manifests():
    v = db.vocabulary()
    assert "frtb-sa" in v["banking"] and "mr-cube" in v["banking"]
    assert "var" not in v["banking"]


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['module', 'module_banking']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
