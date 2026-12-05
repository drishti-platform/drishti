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

"""R6 (W19): where a pack's samples and Sutra test cases are. The Python twin reads the Java resolver's answer (``resolve --json``: ``samples`` and
``cases`` of each pack, from ``api.PackData``); the generators write to the folders the module's layout gives (``packgen/common/packdata.py``).
The two must agree for every pack of the checkout, and a pack outside a module (a site's own) keeps ``<pack>/samples`` and ``<pack>/tests``."""
from __future__ import annotations

import sys
from pathlib import Path

import pytest
import yaml

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "tools"))
sys.path.insert(0, str(ROOT / "tools" / "packgen" / "common"))
import packdata as PD  # noqa: E402
import resolved as R  # noqa: E402


@pytest.fixture(scope="module")
def repo():
    try:
        return R.repository()
    except R.Unbuilt as e:
        pytest.skip(str(e))


def test_the_resolver_answers_the_modules_testdata_folders(repo):
    trading = repo.packs.find("trading")
    assert trading.samples == ROOT / "modules" / "trading-systems" / "testdata" / "trading" / "samples"
    assert trading.cases == ROOT / "modules" / "trading-systems" / "testdata" / "trading" / "cases"
    assert R.samples_dir("trading") == trading.samples and R.cases_dir("trading") == trading.cases
    assert R.samples_dir("market-risk").is_dir()


def test_the_generators_rule_is_the_resolvers_answer_for_every_pack_in_a_module(repo):
    for p in repo.packs.all():
        if p.module is None or PD.home(p.folder) is None:
            continue
        named = yaml.safe_load(p.manifest.read_text(encoding="utf-8").replace("${module.dir}", "MODULE")) or {}
        if "samples" in named:
            assert p.samples == PD.samples(p.folder), p.name
        else:
            assert p.samples is None, p.name                      # a module's pack names none: no folder inside the pack is ever read
        if "cases" in named:
            assert p.cases == PD.cases(p.folder), p.name
        else:
            assert p.cases is None, p.name


def test_a_pack_outside_a_module_keeps_its_own_samples_and_tests_folders(tmp_path):
    pack = tmp_path / "acme"
    pack.mkdir()
    (pack / "pack.yaml").write_text("pack: acme\n", encoding="utf-8")
    try:
        site = R.site(tmp_path)
    except R.Unbuilt as e:
        pytest.skip(str(e))
    p = site.packs.find("acme")
    assert p.samples == pack / "samples" and p.cases == pack / "tests"
    assert PD.samples(pack) == pack / "samples" and PD.cases(pack) == pack / "tests" and PD.manifest_lines(pack) == {}


def test_a_generators_files_are_placed_under_the_modules_testdata(tmp_path):
    m = tmp_path / "modules" / "m"
    (m / "packs" / "p").mkdir(parents=True)
    (m / "module.yaml").write_text("id: m\n", encoding="utf-8")
    pack = m / "packs" / "p"
    placed = PD.place(pack, {pack / "samples" / "x.jsonl": "a", pack / "tests" / "s" / "cases.jsonl": "b", pack / "pack.yaml": "c"})
    assert placed == {m / "testdata" / "p" / "samples" / "x.jsonl": "a", m / "testdata" / "p" / "cases" / "s" / "cases.jsonl": "b", pack / "pack.yaml": "c"}
    assert PD.manifest_lines(pack, cases_too=True) == {"samples": "${module.dir}/testdata/p/samples", "cases": "${module.dir}/testdata/p/cases"}


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
