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

"""The lake files have two copies: ``config/lakes/`` (what a site reads and edits) and the server's own resources
(``lake/drishti-lake-host/src/main/resources/drishti/lakes/``, what the jar carries). They are kept byte for byte equal: every file
the jar lists in ``shipped.txt`` is in both folders, each ``.yaml`` in either folder is in the other, and each pair is equal. One copy of
the two is to go in a later release (one home per fact); until then this test stops them drifting apart."""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SITE = ROOT / "config" / "lakes"
JAR = ROOT / "lake" / "drishti-lake-host" / "src" / "main" / "resources" / "drishti" / "lakes"


def _shipped() -> list[str]:
    """The lakes the jar ships, by name (shipped.txt: one lake name a line)."""
    return [line.strip() + ".yaml" for line in (JAR / "shipped.txt").read_text(encoding="utf-8").splitlines() if line.strip() and not line.startswith("#")]


def test_each_lake_file_is_in_both_folders():
    site = {p.name for p in SITE.glob("*.yaml")}
    jar = {p.name for p in JAR.glob("*.yaml")}
    assert site == jar, f"only in config/lakes: {sorted(site - jar)}; only in the jar's copy: {sorted(jar - site)}"
    assert set(_shipped()) <= jar, f"shipped.txt names files the jar's copy lacks: {sorted(set(_shipped()) - jar)}"


def test_each_pair_is_byte_for_byte_equal():
    differ = [p.name for p in sorted(SITE.glob("*.yaml")) if (JAR / p.name).is_file() and (JAR / p.name).read_bytes() != p.read_bytes()]
    assert not differ, f"config/lakes and the jar's copy differ for {differ}: copy the edited one over the other"


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
