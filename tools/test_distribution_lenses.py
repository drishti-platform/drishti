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

"""Every lens a shipped distribution (config/distributions/*.yaml) names is a lens the kernel ships (config/lenses/**, a stock module's lens files,
a registry in the sources) or a lens of a module drishti-modules publishes: a typo (sa_cav_py) is red here. A site's own list only warns at run time
(LensOffer's notices)."""
from __future__ import annotations

import os
from pathlib import Path

import pytest
import yaml

ROOT = Path(__file__).resolve().parents[1]
DISTRIBUTIONS = sorted(p for p in (ROOT / "config" / "distributions").glob("drishti.*.yaml"))


def _lens_names(root: Path, files: str, registries: str) -> set[str]:
    out = {p.stem for p in root.glob(files) if "target" not in p.parts}
    for p in root.glob(registries):
        if "target" not in p.parts:
            out |= {str(x["id"]) for x in (yaml.safe_load(p.read_text(encoding="utf-8")) or {}).get("lenses") or []}
    return out


def stock_lenses() -> set[str]:
    return ({p.stem for p in (ROOT / "config" / "lenses").rglob("*.yaml")}
            | _lens_names(ROOT, "modules/*/lenses/*.yaml", "*/*/src/main/resources/META-INF/drishti/lenses.yaml")
            | _lens_names(ROOT, "modules/*/lenses/*.yaml", "modules/*/java/*/src/main/resources/META-INF/drishti/lenses.yaml"))


def published_lenses() -> set[str] | None:
    """The lens files of drishti-modules' modules (DRISHTI_MODULES_HOME, else ../drishti-modules), or None when no checkout is there."""
    for cand in (os.environ.get("DRISHTI_MODULES_HOME", ""), str(ROOT.parent / "drishti-modules")):
        if cand and (Path(cand) / "modules").is_dir():
            return {p.stem for p in Path(cand).glob("modules/*/lenses/*.yaml")}
    return None


def offered(path: Path) -> list[str]:
    return [str(x) for x in ((yaml.safe_load(path.read_text(encoding="utf-8")) or {}).get("lenses") or {}).get("offered") or []]


def unknown_lenses(named, known: set[str]) -> list[str]:
    return sorted(set(named) - known)


def _known() -> set[str]:
    return stock_lenses() | (published_lenses() or set())


@pytest.mark.parametrize("path", DISTRIBUTIONS, ids=lambda p: p.name)
def test_every_lens_a_shipped_distribution_names_is_published(path):
    bad = unknown_lenses(offered(path), _known())
    assert not bad, f"{path.name} names lenses nothing publishes: {bad} (a typo?)"


def test_a_typo_in_a_lens_list_is_red():
    pub = published_lenses()
    if pub is None:
        pytest.skip("no drishti-modules checkout (DRISHTI_MODULES_HOME, or ../drishti-modules): its lenses cannot be read")
    known = stock_lenses() | pub
    assert {"world", "markets", "market", "publicsector", "sa_cva_py"} <= known
    assert unknown_lenses(["world", "sa_cav_py"], known) == ["sa_cav_py"]


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
