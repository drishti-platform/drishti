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

"""samplegen/demo_rows.py: the installed modules' demo data as one tar of loader rows; no application named, no jar or server needed
(the packs and modules are handed in as the resolver's objects)."""
from __future__ import annotations

import json
import sys
import tarfile
from datetime import date
from pathlib import Path
from types import SimpleNamespace as NS

import pytest

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "lake"))
from samplegen import demo_rows as DR  # noqa: E402

END = date(2026, 9, 30)


def pack(tmp_path, name, domain, kinds):
    folder = tmp_path / "packs" / name
    (folder / "samples").mkdir(parents=True)
    (folder / "pack.yaml").write_text(f"pack: {name}\ndomain: {domain}\n", encoding="utf-8")
    for kind, docs in kinds.items():
        (folder / "samples" / f"{kind}.jsonl").write_text("".join(json.dumps(d) + "\n" for d in docs), encoding="utf-8")
    return NS(name=name, folder=folder, manifest=folder / "pack.yaml")


def members(tar: Path) -> list[str]:
    with tarfile.open(tar) as t:
        return sorted(m.name for m in t.getmembers())


def test_the_stock_samples_become_a_history_of_business_days(tmp_path):
    p = pack(tmp_path, "things", "stuff", {"widget": [{"ID": "w1", "PRICE": 1.5}, {"ID": "w2", "PRICE": 2.5}]})
    out = tmp_path / "demo.tar"
    n = DR.build(out, [p], [], days=3, end=END)
    names = members(out)
    assert n == 3 and len(names) == 3 and all(x.startswith("widget/2026-") and x.endswith("/rows.jsonl") for x in names)
    with tarfile.open(out) as t:
        row = json.loads(t.extractfile(names[-1]).read().decode().splitlines()[0])
    assert (row["domain"], row["kind"], row["table"], row["date"]) == ("stuff", "widget", "widget", "2026-09-30")
    assert json.loads(row["doc"])["businessDate"] == "2026-09-30"


def test_a_module_brings_its_own_generator_and_trades_need_one(tmp_path):
    p = pack(tmp_path, "things", "stuff", {"widget": [{"ID": "w1"}]})
    mod = tmp_path / "mod"
    (mod / "data" / "demo").mkdir(parents=True)
    (mod / "data" / "demo" / "rows.py").write_text(
        "import argparse, io, pathlib, tarfile\n"
        "ap = argparse.ArgumentParser(); ap.add_argument('--out'); ap.add_argument('--days'); ap.add_argument('--as-of'); ap.add_argument('--trades', default='0'); a = ap.parse_args()\n"
        "import os; assert os.path.isfile(os.path.join(os.environ['DRISHTI_FRAMEWORK'], 'tools', 'samplegen', 'demo_rows.py')) and a.as_of == '2026-09-30'\n"
        "row = ('{\"domain\":\"d\",\"kind\":\"deal\",\"table\":\"deal\",\"id\":\"1\",\"date\":\"2026-09-30\",\"doc\":\"{}\"}\\n').encode()\n"
        "with tarfile.open(pathlib.Path(a.out) / 'deals.tar', 'w') as t:\n"
        "    i = tarfile.TarInfo('deal/2026-09-30/rows.jsonl'); i.size = len(row); t.addfile(i, io.BytesIO(row))\n", encoding="utf-8")
    m = NS(id="deals", on=True, folder=mod)
    out = tmp_path / "demo.tar"
    DR.build(out, [p], [m], days=1, end=END, say=lambda *a: None)
    assert members(out) == ["deal/2026-09-30/rows.jsonl", "widget/2026-09-30/rows.jsonl"]
    with pytest.raises(DR.NoRows, match="--trades needs an installed module"):
        DR.build(tmp_path / "x.tar", [p], [], trades=5, end=END)


def test_nothing_installed_says_so_and_a_clashing_table_is_refused(tmp_path):
    with pytest.raises(DR.NoRows, match="no installed module brings demo data"):
        DR.build(tmp_path / "x.tar", [], [], end=END)
    a, b = pack(tmp_path, "a", "d1", {"same": [{"ID": "1"}]}), pack(tmp_path, "b", "d2", {"same": [{"ID": "2"}]})
    with pytest.raises(DR.NoRows, match="domains d1 and d2"):
        DR.build(tmp_path / "x.tar", [a, b], [], end=END)


def test_a_module_that_is_off_is_not_asked(tmp_path):
    mod = tmp_path / "mod"
    (mod / "data" / "demo").mkdir(parents=True)
    (mod / "data" / "demo" / "rows.py").write_text("raise SystemExit(7)\n", encoding="utf-8")
    assert DR.hooks([NS(id="off", on=False, folder=mod), NS(id="on", on=True, folder=mod)]) == [("on", mod / "data" / "demo" / "rows.py")]


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
