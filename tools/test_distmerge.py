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

"""tools/distmerge.py: an installed module is merged into the site's distribution, the base set is never dropped."""
import sys
from pathlib import Path

import yaml

sys.path.insert(0, str(Path(__file__).resolve().parent))
import distmerge  # noqa: E402

FW = Path(__file__).resolve().parents[1]


def _write(p: Path, doc: dict) -> Path:
    p.parent.mkdir(parents=True, exist_ok=True)
    p.write_text(yaml.safe_dump(doc, sort_keys=False), encoding="utf-8")
    return p


def _fw(tmp_path):
    fw = tmp_path / "fw"
    _write(fw / "config" / "distributions" / "drishti.base.yaml",
           {"distribution": "drishti.base", "brand": {"product": "Base"}, "modules": [{"id": "core_a", "required": True}, {"id": "core_b"}],
            "lenses": {"offered": ["one", "two"], "default": "one"}, "menus": {"top": ["views"]}})
    _write(fw / "config" / "distributions" / "drishti.all.yaml", {"distribution": "drishti.all", "modules": "all", "lenses": {"offered": ["one"], "default": ""}})
    return fw


def test_a_first_install_adds_the_module_to_the_named_base(tmp_path):
    fw = _fw(tmp_path)
    src = tmp_path / "app" / "distribution"
    _write(src / "drishti.app.yaml", {"base": "drishti.base", "distribution": "drishti.app", "brand": {"product": "App"},
                                      "modules": [{"id": "mine", "required": True}, {"id": "core_b", "required": True}], "lenses": {"offered": ["three"], "default": "three"}})
    dest = tmp_path / "site" / "distribution"
    assert distmerge.install(src, dest, fw) == [dest / "drishti.app.yaml"]
    doc = yaml.safe_load((dest / "drishti.app.yaml").read_text(encoding="utf-8"))
    assert [m["id"] for m in doc["modules"]] == ["core_a", "core_b", "mine"], "the base set is kept, first"
    assert doc["modules"][1]["required"] is True and doc["brand"]["product"] == "App" and doc["distribution"] == "drishti.app"
    assert doc["lenses"] == {"offered": ["one", "two", "three"], "default": "three"} and doc["menus"] == {"top": ["views"]} and "base" not in doc


def test_a_base_of_all_stays_all_and_a_file_without_a_base_is_complete(tmp_path):
    fw = _fw(tmp_path)
    src = tmp_path / "app"
    _write(src / "drishti.a.yaml", {"base": "drishti.all", "distribution": "drishti.a", "modules": [{"id": "mine"}]})
    _write(src / "drishti.b.yaml", {"distribution": "drishti.b", "modules": [{"id": "x"}, {"id": "y"}]})
    distmerge.install(src, tmp_path / "site", fw)
    assert yaml.safe_load((tmp_path / "site" / "drishti.a.yaml").read_text(encoding="utf-8"))["modules"] == "all"
    assert [m["id"] for m in yaml.safe_load((tmp_path / "site" / "drishti.b.yaml").read_text(encoding="utf-8"))["modules"]] == ["x", "y"]


def test_a_later_install_adds_to_the_sites_file_and_keeps_its_edits(tmp_path):
    fw = _fw(tmp_path)
    site = tmp_path / "site"
    _write(site / "drishti.app.yaml", {"distribution": "drishti.app", "brand": {"product": "Edited"}, "modules": [{"id": "core_a"}, {"id": "mine"}],
                                       "lenses": {"offered": ["one"], "default": "one"}})
    src = tmp_path / "other"
    _write(src / "drishti.app.yaml", {"base": "drishti.base", "distribution": "drishti.other", "brand": {"product": "Other"}, "modules": [{"id": "second"}],
                                      "lenses": {"offered": ["four"], "default": "four"}})
    distmerge.install(src, site, fw)
    doc = yaml.safe_load((site / "drishti.app.yaml").read_text(encoding="utf-8"))
    assert [m["id"] for m in doc["modules"]] == ["core_a", "mine", "second"]
    assert doc["brand"]["product"] == "Edited" and doc["distribution"] == "drishti.app", "the site's own edits stay"
    assert doc["lenses"] == {"offered": ["one", "four"], "default": "one"}
    distmerge.install(src, site, fw)                                            # again: nothing doubles
    assert yaml.safe_load((site / "drishti.app.yaml").read_text(encoding="utf-8")) == doc


def test_a_base_the_framework_does_not_hold_refuses_in_words(tmp_path):
    src = tmp_path / "app"
    _write(src / "drishti.a.yaml", {"base": "nowhere", "modules": []})
    try:
        distmerge.install(src, tmp_path / "site", _fw(tmp_path))
    except SystemExit as e:
        assert "no distribution nowhere" in str(e)
    else:
        raise AssertionError("refused")


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
