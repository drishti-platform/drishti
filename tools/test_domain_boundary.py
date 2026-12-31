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

"""Guards G14 to G20 (tools/domain_boundary.py): the tree holds no more domain in the framework's root than the baseline says, and the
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


def test_the_vocabulary_comes_from_the_manifests(tmp_path, monkeypatch):
    """A domain module's words are its manifest's (the framework ships none: the domain applications live in their own repositories),
    so the test reads a domain module's manifest of its own: engine ids, packs and hyphenated kinds count, a plain word (var) does not."""
    (tmp_path / "modules" / "banking").mkdir(parents=True)
    (tmp_path / "modules" / "banking" / "module.yaml").write_text(
        "id: banking\ncompute:\n  engines: [frtb-sa, mr-cube, var]\npacks:\n  list: [market-risk]\n"
        "provides:\n  kinds:\n    market-risk: [scenario-set, var]\n", encoding="utf-8")
    (tmp_path / "modules" / "market_data").mkdir()
    (tmp_path / "modules" / "market_data" / "module.yaml").write_text("id: market_data\ncompute:\n  engines: [curve-builder]\n", encoding="utf-8")
    monkeypatch.setattr(db, "ROOT", tmp_path)
    v = db.vocabulary()
    assert set(v) == {"banking"}                                              # a stock module is no domain module
    assert {"frtb-sa", "mr-cube", "scenario-set"} <= v["banking"]
    assert "var" not in v["banking"] and "market-risk" not in v["banking"]



def test_the_word_file_holds_the_plan_lists():
    """G19 and G20 read their words from tools/domain_foreign_words.yaml (one list; nothing else names these words)."""
    w = db._words()
    t1, t2 = w["tier1_identity"], w["tier2_measures"]
    assert {"Drishti Banking", "drishti.risk.", "risklake", "var-official", "Endur", "SwapOne"} <= set(t1["as_written"])
    assert t1["any_case_outside_data"] == ["banking"]
    assert {"VaR", "PVAR", "MCUBE"} <= set(t2["as_written"])
    assert {"FRTB", "value at risk", "engines.frtb-sa", "var.route", "pre-deal"} <= set(t2["any_case"])
    assert w["foreign"]["any_case"] == ["genomic", "helixlab", "genomicist"]


def test_g20_matches_whole_words_and_respects_case():
    assert db.g20_hits("the VaR engine")["tier2"] == 1
    assert db.g20_hits("var x = 1; // JavaScript")["tier2"] == 0          # the word var of code is not VaR
    assert db.g20_hits("an accrual of interest")["tier2"] == 0            # not CCR inside another word
    assert db.g20_hits("the frtb engine")["tier2"] == 1                    # measure words: any case
    assert db.g20_hits("engines.frtb-sa is on")["tier2"] == 1
    assert db.g20_hits("Endur trades")["tier1"] == 1
    assert db.g20_hits("ENDUR")["tier1"] == 0                              # identity words: as written
    assert db.g20_hits("drishti.risk.jar")["tier1"] == 1                   # a word ending in a dot


def test_g20_the_bare_banking_word_is_not_checked_in_data_files():
    assert db.g20_hits("the banking sector series")["tier1"] == 1
    assert db.g20_hits("the banking sector series", data=True)["tier1"] == 0
    assert db.g20_hits("Drishti Banking", data=True)["tier1"] == 1


def test_g20_scopes_and_exemptions():
    assert db._g20_scope("kernel/drishti-server/src/main/java/A.java") == "shipped"
    assert db._g20_scope("kernel/drishti-server/src/test/java/ATest.java") == "other"
    assert db._g20_scope("modules/banking/module.yaml") == "shipped"
    assert db._g20_scope("docs/guides/X.md") == "shipped"
    assert db._g20_scope("docs/architecture/A.md") == "other"
    assert db._g20_scope("tools/domain_boundary.py") is None
    assert db._g20_scope("drishti-console/web/static/vendor/x.js") is None


def test_g20_names_new_stale_and_a_missing_ceiling():
    ceil = {f"G20.{t}.{s}": 5 for t in ("tier1", "tier2") for s in ("shipped", "other")}
    ok = {"tier1": {"shipped": 5, "other": 5}, "tier2": {"shipped": 5, "other": 5}}
    assert not db.g20_problems(ok, ceil)
    assert any(b.startswith("NEW") for b in db.g20_problems({**ok, "tier1": {"shipped": 6, "other": 5}}, ceil))
    assert any(b.startswith("STALE") for b in db.g20_problems({**ok, "tier2": {"shipped": 5, "other": 4}}, ceil))
    assert any("no ceiling" in b for b in db.g20_problems(ok, {}))


@pytest.mark.slow_test(seconds=240, reason="scans every tracked file of the repository for identity and measure words (measured 84 s on a loaded machine)")
def test_g20_tier1_shipped_is_zero_apart_from_the_named_allow_list():
    """The ceiling is 0; the documented exceptions are named files with their reason, never a raised ceiling."""
    assert db.ceilings()["G20.tier1.shipped"] == 0
    assert set(db.G20_TIER1_ALLOW) == {"config/lakes/demo.yaml", "docs/admin/TABLE_CATALOGUE.md",
                                       "kernel/drishti-server/src/main/resources/capacity/**",
                                       "kernel/drishti-common/src/main/resources/com/ash/drishtiplatform/framework/common/support/module-id-renames.properties",
                                       "config/docs-corpus.yaml"}
    assert all(r.startswith(("i9f: M2 Lake per-module tables", "i10: the table of module ids renamed", "the corpus lists every document by path")) for r in db.G20_TIER1_ALLOW.values())
    assert not [r for r in db.g20_scan() if r[0] == "tier1" and r[1] == "shipped"]


@pytest.mark.slow_test(seconds=240, reason="the same whole-repository scan as the G20 test (measured 42 s on a loaded machine)")
def test_the_tree_holds_no_more_identity_or_measure_words_than_the_ceilings():
    bad = db.g20_problems(db.g20_counts(), db.ceilings())
    assert not bad, "\n".join(bad)


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
