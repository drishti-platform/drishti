#!/usr/bin/env python3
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

"""Writes the public-sector packs' reference samples and READMEs (docs/guides/WORLD_DATA_GUIDE.md). The data is not here: it is the
committed snapshot of each pack, data/testdata/<pack>/<kind>/<kind>.<date>.jsonl.gz (the standard data pattern, tools/testdata/publicsnap.py),
written by the pack's feed (`drishti.py feed run <feed> --snapshot`: a live run, the latest data), built into the pack's lake (worldlake or
newslake) by `drishti.py lake demo` and read by the pack's Delta connector. A few documents of each kind are kept as the pack's reference
samples (samples/<kind>.jsonl and catalog.jsonl: the README's data structures and the docs; nothing is served from them) and the README is
rendered from the pack, those samples, the testdata manifest and the `intro:` of its config/about.yaml.

    python3 tools/packgen/publicsector/make.py            write the six packs' reference samples and READMEs from the snapshots
    python3 tools/packgen/publicsector/make.py --check    fail when what is committed is not what it would write
"""
from __future__ import annotations

import importlib.util
import sys
from pathlib import Path

import yaml

ROOT = Path(__file__).resolve().parents[3]
if str(ROOT / "tools") not in sys.path:
    sys.path.insert(0, str(ROOT / "tools"))
from resolved import pack_dir as _pack_dir, samples_dir as _samples_dir  # noqa: E402  (where a pack is: the Java resolver's answer, tools/resolved.py)
sys.path.insert(0, str(ROOT / "tools" / "testdata"))
import publicsnap as SNAP  # noqa: E402  (the standard data pattern: data/testdata/<pack>/<kind>/)


def _load(name: str, path: Path):
    spec = importlib.util.spec_from_file_location(name, path)
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    return mod


SAMPLES = _load("drishti_packsamples", ROOT / "tools" / "packgen" / "common" / "packsamples.py")
README = _load("drishti_pack_readme", ROOT / "tools" / "packgen" / "common" / "readme.py")
GENERATOR = "tools/packgen/publicsector/make.py"

# feed -> its pack; the documents kept as samples: {kind: (ids wanted first, at most n)}
PACKS = {
    "world-development": ("world-development", {"development-profile": ([], 12),
                                                "development-series": (["WDIS-CAN-", "WDIS-IND-NY_GDP_MKTP_KD_ZG", "WDIS-BRA-SI_POV_DDAY",
                                                                        "WDIS-USA-NY_GDP_PCAP_CD", "WDIS-NGA-SP_POP_TOTL"], 16)}),
    "central-banks": ("central-banks", {"central-bank": ([], 2), "rate-series": ([], 13)}),
    "national-statistics": ("national-statistics", {"statistics-series": ([], 7)}),
    "oecd": ("oecd", {"oecd-country": ([], 10), "oecd-series": (["OECDS-USA-", "OECDS-CAN-"], 10)}),
    "official-news": ("official-news", {"release-source": ([], 9), "press-release": (["PREL-FED-", "PREL-ECB-", "PREL-BOC-", "PREL-SEC-",
                                                                                      "PREL-FEDREG-", "PREL-BOE-"], 18)}),
    "gdelt-events": ("gdelt-events", {"event-country": ([], 13)}),
}
TITLE_FIELDS = {"development-profile": ("WDI", "INCOME_GROUP"), "development-series": ("WDIS", "INDICATOR"),
                "central-bank": ("CBANK", "COUNTRY_NAME"), "rate-series": ("CBSER", "SOURCE"), "statistics-series": ("NSTAT", "TABLE_ID"),
                "oecd-country": ("OECD", "COUNTRY_NAME"), "oecd-series": ("OECDS", "TITLE"), "release-source": ("PRESS", "PUBLISHER_TYPE"),
                "press-release": ("PREL", "PUBLISHER_NAME"), "event-country": ("GDELT", "DATE")}


def key_of(pack_dir: Path, kind: str) -> str:
    for c in (yaml.safe_load((pack_dir / "contracts" / f"{kind}.contract.yaml").read_text(encoding="utf-8")) or {}).get("key") or [] \
            if (pack_dir / "contracts" / f"{kind}.contract.yaml").is_file() else []:
        return c
    return {"development-profile": "PROFILE_ID", "development-series": "SERIES_ID", "central-bank": "BANK_ID", "rate-series": "SERIES_ID",
            "statistics-series": "SERIES_ID", "oecd-country": "COUNTRY_ID", "oecd-series": "SERIES_ID", "release-source": "SOURCE_ID",
            "press-release": "RELEASE_ID", "event-country": "EVENT_COUNTRY_ID"}[kind]


def pick(rows: list[dict], key: str, wanted: list[str], n: int) -> list[dict]:
    rows = sorted(rows, key=lambda d: str(d[key]))
    out, seen = [], set()
    for w in wanted:
        for d in rows:
            if str(d[key]).startswith(w) and d[key] not in seen and len(out) < n:
                out.append(d)
                seen.add(d[key])
    for d in rows:
        if len(out) >= n:
            break
        if d[key] not in seen:
            out.append(d)
            seen.add(d[key])
    return out


def build() -> dict[Path, str]:
    """Every file this generator owns: {path: text}."""
    out: dict[Path, str] = {}
    for feed, (pack, kinds) in PACKS.items():
        pack_dir = _pack_dir(pack)
        got = {k: list(v.values()) for k, v in SNAP.read(SNAP.TESTDATA, pack).items()}
        if not got:
            raise SystemExit(f"no snapshot of {pack} in data/testdata/{pack}: python3 tools/drishti.py feed run {feed} --snapshot")
        docs, catalog = {}, []
        for kind, (wanted, n) in kinds.items():
            key = key_of(pack_dir, kind)
            chosen = pick(got.get(kind) or [], key, wanted, n)
            docs[kind] = {str(d[key]): d for d in chosen}
            word, sub = TITLE_FIELDS[kind]
            catalog += [{"kind": kind, "id": str(d[key]), "title": f"{word} {d[key]}",
                         "subtitle": " · ".join(str(x) for x in (d.get("NAME") or d.get("TITLE"), d.get(sub)) if x)} for d in chosen]
        for name, text in SAMPLES.files(docs, catalog).items():
            out[_samples_dir(pack) / name] = text
        files = {f"samples/{name}": text for name, text in SAMPLES.files(docs, catalog).items()}
        out[pack_dir / "README.md"] = README.render_pack(pack_dir, generator=GENERATOR, files=files)
    return out


def main(argv: list[str]) -> int:
    want = build()
    if "--check" in argv:
        stale = [str(f.relative_to(ROOT)) for f, t in want.items() if not f.is_file() or f.read_text(encoding="utf-8") != t]
        if stale:
            print("the public-sector packs are out of date; run " + GENERATOR + ":\n  " + "\n  ".join(stale))
            return 1
        print(f"{len(want)} public-sector pack files up to date")
        return 0
    for f, t in want.items():
        f.parent.mkdir(parents=True, exist_ok=True)
        f.write_text(t, encoding="utf-8")
    for pack, _ in PACKS.values():                      # samples the packs no longer hold
        sd = _samples_dir(pack)
        for f in sd.glob("*.jsonl"):
            if f not in want:
                f.unlink()
    print(f"wrote {len(want)} files")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
