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

"""`lake demo --add-testdata`: several modules' test data built together (merged, never replacing the framework's), each dataset read from
its own folder; an added module's packs and lake files found beside its test data (<module>/packs, <module>/lakes)."""
from __future__ import annotations

import sys
from pathlib import Path

import pytest
import yaml

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import demo  # noqa: E402


def _testdata(folder: Path, dates: list[str], datasets: list[dict]) -> Path:
    folder.mkdir(parents=True, exist_ok=True)
    (folder / "testdata.yaml").write_text(yaml.safe_dump({"business-dates": dates, "datasets": datasets}), encoding="utf-8")
    return folder


BASE = [{"folder": "core/counterparty", "pack": "core", "kind": "counterparty", "connector": "core-store", "key": "ID"}]
SNAP = {"folder": "orbit/variant", "pack": "orbit", "kind": "variant", "connector": "orbit-store", "key": "VARIANT_ID",
        "snapshot": True, "lake": "orbitlake"}


def test_added_test_data_joins_the_base_and_each_dataset_is_read_from_its_own_folder(tmp_path):
    base = _testdata(tmp_path / "fw", ["2026-09-29", "2026-09-30"], BASE)
    mod = _testdata(tmp_path / "orbit" / "testdata", ["2026-11-16"], [SNAP])
    m = demo.Manifest(base)
    m.add(mod)
    assert [d["folder"] for d in m.datasets] == ["core/counterparty", "orbit/variant"]
    assert m.dates == ["2026-09-29", "2026-09-30"]                        # the base's dates: a snapshot is written on each
    assert m.root(m.datasets[0]) == base and m.root(m.datasets[1]) == mod
    assert m.added == [mod]


def test_a_dated_dataset_with_other_dates_and_a_dataset_given_twice_are_refused(tmp_path):
    base = _testdata(tmp_path / "fw", ["2026-09-29", "2026-09-30"], BASE)
    dated = _testdata(tmp_path / "a", ["2026-11-16"], [{k: v for k, v in SNAP.items() if k != "snapshot"}])
    with pytest.raises(SystemExit, match="merged only with the same dates"):
        demo.Manifest(base).add(dated)
    same = _testdata(tmp_path / "b", ["2026-09-29", "2026-09-30"], [{**BASE[0], "folder": "other/counterparty"}])
    with pytest.raises(SystemExit, match="already given fills"):
        demo.Manifest(base).add(same)


def test_an_added_value_is_a_folder_or_an_installed_modules_id(tmp_path, monkeypatch):
    mod = _testdata(tmp_path / "orbit" / "testdata", ["2026-11-16"], [SNAP])
    assert demo.added_testdata(str(mod)) == mod.resolve()
    assert demo.added_testdata(str(mod.parent)) == mod.resolve()               # the module's folder: its testdata/

    class Res:
        modules = {"orbit": type("M", (), {"folder": mod.parent, "home": tmp_path})(),
                   "bare": type("M", (), {"folder": tmp_path / "bare", "home": tmp_path / "bare"})()}
    monkeypatch.setattr(demo.R, "current", lambda *a, **k: Res())
    assert demo.added_testdata("orbit") == mod.resolve()
    with pytest.raises(SystemExit, match="ships no testdata"):
        demo.added_testdata("bare")
    with pytest.raises(SystemExit, match="no installed module nothing"):
        demo.added_testdata("nothing")


def test_the_option_repeats_and_defaults_to_none():
    p = demo.build_parser()
    assert p.parse_args([]).add_testdata is None
    assert p.parse_args(["--add-testdata", "orbit", "--add-testdata", "/x/testdata"]).add_testdata == ["orbit", "/x/testdata"]


def test_an_added_modules_packs_are_found_beside_its_test_data(tmp_path, monkeypatch):
    pack = tmp_path / "orbit" / "packs" / "orbit"
    pack.mkdir(parents=True)
    (pack / "pack.yaml").write_text("pack: orbit\nconnectors: {}\n", encoding="utf-8")
    import types
    site = tmp_path / "site-packs"
    monkeypatch.setattr(demo, "pack_dirs", lambda d: {} if Path(d) == site else {"orbit": Path(d) / "orbit"})   # the resolver's answer for each folder
    monkeypatch.setitem(sys.modules, "packlake", types.SimpleNamespace(view=lambda m: {"connectors": dict(m.get("connectors") or {})}))
    monkeypatch.delenv("DRISHTI_MODULES_HOME", raising=False)
    p = demo.Packs(site, [tmp_path / "orbit"])
    assert p.folders["orbit"] == pack and p.folder("orbit") == pack


import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
