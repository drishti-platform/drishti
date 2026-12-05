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


"""Where a pack's test data is written (R6, "data out of packs"): the generators' side of the one rule the Java ``PackData`` and the resolver
(``tools/resolved.py``: ``samples_dir``, ``cases_dir``) read. A pack holds declarations only; the module keeps its sample documents and
Sutra test cases in ``testdata/<pack>/samples`` and ``testdata/<pack>/cases``, which ``pack.yaml`` names with the two anchored lines, and which
a ``.dmod`` never carries. A pack outside a module (a retired example pack, a widened build under ``DRISHTI_PACKS_OUT``) keeps ``<pack>/samples``
and ``<pack>/tests`` and names nothing.

    home(pack_dir)                   ``<module>/testdata/<pack>`` of a pack in a module, else None
    samples(pack_dir)                where the pack's samples are written
    cases(pack_dir)                  where its Sutra test cases are written
    manifest_lines(pack_dir, ...)    ``{"samples": "${module.dir}/testdata/<pack>/samples", ...}`` for the pack.yaml a generator writes; {} outside a module
    place(pack_dir, files)           the files of ``{path: text}`` that a generator keyed under ``<pack>/samples`` or ``<pack>/tests``, moved to where they belong
"""
from __future__ import annotations

from pathlib import Path

MODULE_DIR = "${module.dir}"


def home(pack_dir: Path | str) -> Path | None:
    pack = Path(pack_dir)
    packs = pack.parent
    if packs.name == "packs" and (packs.parent / "module.yaml").is_file():
        return packs.parent / "testdata" / pack.name
    return None


def samples(pack_dir: Path | str) -> Path:
    h = home(pack_dir)
    return h / "samples" if h else Path(pack_dir) / "samples"


def cases(pack_dir: Path | str) -> Path:
    h = home(pack_dir)
    return h / "cases" if h else Path(pack_dir) / "tests"


def manifest_lines(pack_dir: Path | str, samples_too: bool = True, cases_too: bool = False) -> dict[str, str]:
    """The two ``pack.yaml`` keys of a pack in a module (exactly these lines: module conformance C16); none outside a module."""
    h = home(pack_dir)
    if h is None:
        return {}
    name = Path(pack_dir).name
    out = {}
    if samples_too:
        out["samples"] = f"{MODULE_DIR}/testdata/{name}/samples"
    if cases_too:
        out["cases"] = f"{MODULE_DIR}/testdata/{name}/cases"
    return out


def place(pack_dir: Path | str, files: dict) -> dict:
    """``files`` with every path under ``<pack>/samples`` or ``<pack>/tests`` moved to the pack's data folders (no change outside a module)."""
    pack = Path(pack_dir)
    if home(pack) is None:
        return dict(files)
    out = {}
    for p, text in files.items():
        p = Path(p)
        try:
            rel = p.relative_to(pack)
        except ValueError:
            out[p] = text
            continue
        if rel.parts and rel.parts[0] == "samples":
            out[samples(pack).joinpath(*rel.parts[1:])] = text
        elif rel.parts and rel.parts[0] == "tests":
            out[cases(pack).joinpath(*rel.parts[1:])] = text
        else:
            out[p] = text
    return out
