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

"""The framework's guard on its own committed test data (data/testdata, i9e M19): small gzipped files, a manifest (testdata.yaml) whose
every dataset is a pack the framework ships (a stock module's or an example pack) and whose files are there, no folder the manifest does not
name, UPPER_SNAKE attributes, and NO real data (every counterparty a fictitious CP- id; when a real extract is on this machine, none of its
counterparty names appears anywhere; the framework holds no trades). An application keeps the same guard over its own test data. Stdlib and PyYAML only.

    python3 -m pytest -q tools/testdata/test_testdata.py
"""
from __future__ import annotations

import gzip
import io
import json
import re
import tarfile
from pathlib import Path

import pytest
import yaml

ROOT = Path(__file__).resolve().parents[2]
TD = ROOT / "data" / "testdata"
UPPER = re.compile(r"^[A-Z][A-Z0-9_]*$")
DATED = re.compile(r"^[a-z0-9][a-z0-9_-]*\.\d{4}-\d{2}-\d{2}(\.part\d+)?\.jsonl\.gz$")
#: real extracts the owner keeps outside every repository (never committed): checked against when present
REAL = [Path.home() / "Downloads" / "endur.json", Path.home() / "Downloads" / "ComSwap.json"]

pytestmark = pytest.mark.skipif(not (TD / "testdata.yaml").is_file(), reason="no data/testdata")


def manifest() -> dict:
    return yaml.safe_load((TD / "testdata.yaml").read_text(encoding="utf-8"))


def shipped_packs() -> set[str]:
    """The packs the framework ships: each stock module's and each example pack."""
    return {p.parent.name for p in ROOT.glob("modules/*/packs/*/pack.yaml")} | {p.parent.name for p in ROOT.glob("examples/packs/*/pack.yaml")}


def data_files() -> list[Path]:
    return sorted(f for f in TD.rglob("*") if f.is_file() and not (f.parent == TD and f.name in ("README.md", "testdata.yaml")))


def blobs(f: Path):
    """(label, the gzipped member's text) of a data file: itself, or each member of a plain tar."""
    if f.name.endswith(".tar"):
        with tarfile.open(f) as t:
            for m in t.getmembers():
                if m.isfile():
                    yield f"{f.name}!/{m.name}", gzip.decompress(t.extractfile(m).read()).decode("utf-8")
    else:
        yield f.name, gzip.decompress(f.read_bytes()).decode("utf-8")


def documents(f: Path, limit: int | None = None):
    n = 0
    for _label, text in blobs(f):
        for line in io.StringIO(text):
            if line.strip():
                yield json.loads(line)
                n += 1
                if limit is not None and n >= limit:
                    return


def names(v):
    """Every key of a document, nested ones too; not inside ``_meta`` (the public-data packs' record metadata)."""
    if isinstance(v, dict):
        for k, x in v.items():
            if k == "_meta":
                continue
            yield k
            yield from names(x)
    elif isinstance(v, list):
        for x in v:
            yield from names(x)


def test_only_the_manifest_and_the_readme_at_the_top_and_the_whole_within_budget():
    assert sorted(p.name for p in TD.iterdir() if p.is_file()) == ["README.md", "testdata.yaml"]
    total = sum(f.stat().st_size for f in data_files())
    assert total < 60e6, f"{total / 1e6:.1f} MB committed under data/testdata (the framework's budget is 60 MB)"


def test_every_data_file_is_gzipped_json_lines_and_small():
    plain, big = [], []
    for f in data_files():
        if f.name.endswith(".tar"):
            if f.stat().st_size > 25 * 1024 * 1024:
                big.append(f"{f.relative_to(TD)} ({f.stat().st_size / 1e6:.1f} MB)")
            with tarfile.open(f) as t:
                for m in t.getmembers():
                    if m.isfile() and not m.name.endswith(".gz"):
                        plain.append(f"{f.relative_to(TD)}!/{m.name}")
                    elif m.size > 5 * 1024 * 1024:
                        big.append(f"{f.relative_to(TD)}!/{m.name} ({m.size / 1e6:.1f} MB)")
        elif not f.name.endswith(".gz"):
            plain.append(str(f.relative_to(TD)))
        elif f.stat().st_size > 5 * 1024 * 1024:
            big.append(f"{f.relative_to(TD)} ({f.stat().st_size / 1e6:.1f} MB)")
    assert plain == [], "data files not gzipped"
    assert big == [], "data files over 5 MB (a tar over 25 MB): cut them into parts"


def test_the_manifest_names_shipped_packs_and_files_that_are_there():
    m = manifest()
    packs = shipped_packs()
    assert m["business-dates"] and m["datasets"]
    wrong, missing = [], []
    for ds in m["datasets"]:
        if ds["pack"] not in packs:
            wrong.append(f"{ds.get('folder')}: pack {ds['pack']!r} is not one the framework ships")
        if "samples" in ds:
            if not (ROOT / ds["samples"]).is_dir():
                missing.append(ds["samples"])
            continue
        folder = TD / ds["folder"]
        listed = [f for d in ds.get("days") or [] for f in d["files"]] or list(ds.get("files") or [])
        if not folder.is_dir():
            missing.append(ds["folder"])
            continue
        have = sorted(p.name for p in folder.iterdir() if p.is_file())
        if listed and sorted(listed) != have:
            missing.append(f"{ds['folder']}: the manifest lists {len(listed)} files, the folder holds {len(have)}")
        bad = [n for n in have if not (DATED.match(n) or n.endswith(".tar") or n.endswith(".jsonl.gz"))]
        if bad:
            missing.append(f"{ds['folder']}: not a data file's name {bad[:3]}")
    assert wrong == [], "\n".join(wrong)
    assert missing == [], "\n".join(missing)


def test_every_folder_of_data_is_one_the_manifest_names():
    named = {ds["folder"] for ds in manifest()["datasets"] if "folder" in ds}
    holders = {str(f.parent.relative_to(TD)) for f in data_files()}
    assert sorted(holders - named) == [], "data the manifest does not name (an application's data left behind?)"


def test_every_attribute_is_upper_snake():
    bad = []
    for ds in manifest()["datasets"]:
        if "folder" not in ds or ds.get("native"):
            continue
        files = sorted(p for p in (TD / ds["folder"]).iterdir() if p.is_file())
        for d in documents(files[0], 200) if files else []:
            wrong = sorted({k for k in names(d) if not UPPER.match(k)})
            if wrong:
                bad.append(f"{ds['folder']}: {wrong[:5]}")
                break
    assert bad == [], "\n".join(bad)


def test_no_real_data_in_the_test_data():
    folder = TD / "core" / "counterparty"
    cps = {str(d["COUNTERPARTY_ID"]) for f in sorted(folder.iterdir()) if f.is_file() for d in documents(f)}
    assert cps and all(c.startswith("CP-") for c in cps), sorted(c for c in cps if not c.startswith("CP-"))[:5]
    real = [p for p in REAL if p.is_file()]
    if not real:
        pytest.skip("no real extract on this machine: the structural check above stands alone")
    parties = set()
    for p in real:
        rows = json.loads(p.read_text(encoding="utf-8"))
        for t in rows if isinstance(rows, list) else [rows]:
            for k in ("COUNTERPARTY", "ORIGINAL_COUNTERPARTY"):
                if t.get(k):
                    parties.add(json.dumps(str(t[k])))
    needles = sorted(parties)
    hits = []
    for f in data_files():
        for label, text in blobs(f):
            hits += [f"{f.parent.relative_to(TD)}/{label}: {n}" for n in needles if n in text]
    assert hits == [], f"real data in data/testdata: {hits[:5]}"


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
