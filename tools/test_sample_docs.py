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

"""The data of the contracts (tools/testdata/sample_docs.py) against ALL the committed test data, and the examples on the contract pages.

Every contract matches every row of its test data (contracts.py check reads a sample of the rows): no field in the data missing from
the contract, no contract field in no row, no required field null, no type or enum that differs. One scan of the 150 MB of test data
serves the check (about 25 s, four worker processes). Every test-data folder has its example on its pack's contract page
(docs/contracts/packs/<pack>.md, written by tools/contracts.py docs; a stale page is the contract check's, test_contracts.py).

    python3 -m pytest -q tools/test_sample_docs.py
"""
from __future__ import annotations

import functools
import gzip
import importlib.util
import re
import sys
from pathlib import Path
import pytest

pytestmark = pytest.mark.needs_jar

ROOT = Path(__file__).resolve().parents[1]
_spec = importlib.util.spec_from_file_location("drishti_sample_docs", ROOT / "tools" / "testdata" / "sample_docs.py")
S = importlib.util.module_from_spec(_spec)
sys.modules[_spec.name] = S
_spec.loader.exec_module(S)


@functools.lru_cache(maxsize=1)
def _scans():
    return S.scan_all(S.pages())


def test_every_test_data_folder_has_its_example():
    native = {d["folder"] for d in S.manifest().get("datasets") or [] if d.get("native")}   # a mocked source system's own style: no example
    # a contract page documents the COMMANDS of a pack: a module's own pack (kinds that feed the module's screens, no mnemonic)
    # has none, and its data is documented by its README and its data-sample pages
    commanded = {c["pack"] for c in S.C.mnemonics()}
    native |= {d["folder"] for d in S.manifest().get("datasets") or [] if d.get("folder") and d.get("pack") not in commanded}
    folders = sorted(str(d.relative_to(S.TESTDATA)) for d in S.TESTDATA.glob("*/*/")          # its feed files: dated .jsonl.gz, or tars
                     if (any(d.glob("*.jsonl.gz")) or any(d.glob("*.tar"))) and str(d.relative_to(S.TESTDATA)) not in native)
    assert len(folders) >= 67
    text = "\n".join(p.read_text(encoding="utf-8") for p in (ROOT / "docs" / "contracts" / "packs").glob("*.md"))
    missing = [f for f in folders if f'<a id="example-{f.replace("/", "-")}"></a>' not in text]
    assert not missing, f"no example on a contract page for {missing}: run python3 tools/contracts.py docs"


def test_every_contract_matches_all_its_test_data():
    probs = S.audit(_scans())
    assert not probs, "\n".join(probs)


def test_an_example_names_no_release_and_folds_long_arrays():
    ex = S.examples()
    assert len(ex) >= 67
    fx = ex["market_data/fx-spot"]["record"]
    assert any(isinstance(v, list) and v and isinstance(v[-1], str) and v[-1].startswith("… ") for v in fx.values()), "a long series is folded"


def test_a_modules_examples_come_from_its_own_test_data_and_packs(tmp_path):
    repo = tmp_path / "module-repo"
    pack = repo / "modules" / "shop" / "packs" / "shop-floor"
    (pack / "contracts").mkdir(parents=True)
    (pack / "samples").mkdir()
    (pack / "pack.yaml").write_text("pack: shop-floor\nversion: 1.0.0\ntitle: Shop floor\nkinds: [widget, gadget]\n"
                                    "mnemonics:\n  WDG: {kind: widget}\n  GDG: {kind: gadget}\n", encoding="utf-8")
    (pack / "contracts" / "gadget.contract.yaml").write_text("kind: gadget\nclass: input\n", encoding="utf-8")
    (pack / "samples" / "gadget.jsonl").write_text('{"ID": "G-1"}\n', encoding="utf-8")
    folder = repo / "testdata" / "shop-floor" / "widget"
    folder.mkdir(parents=True)
    with gzip.open(folder / "widget.2026-01-02.jsonl.gz", "wt", encoding="utf-8") as f:
        f.write('{"ID": "W-1"}\n')
    (repo / "testdata" / "testdata.yaml").write_text("datasets:\n- {folder: shop-floor/widget, pack: shop-floor, kind: widget}\n",
                                                     encoding="utf-8")

    ex = S.examples(repo / "testdata", pack.parent, repo)

    assert {n: (e["record"], e["source"]) for n, e in ex.items()} == {
        "shop-floor/widget": ({"ID": "W-1"}, "data/testdata/shop-floor/widget"),
        "shop-floor/gadget": ({"ID": "G-1"}, "modules/shop/packs/shop-floor/samples/gadget.jsonl")}


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
