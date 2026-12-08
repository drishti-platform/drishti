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

"""The "data" section of each measure or feature guide, from tools/docs/guide_data.yaml and the shipped sample data.

    python3 tools/docs/guide_data.py            write every guide's data section
    python3 tools/docs/guide_data.py --check    fail on a stale section, a kind without its contract, or a sample without its page

The framework's own spec is tools/docs/guide_data.yaml. A module contributes its own: ``docs/guide_data.yaml`` in its folder (the ``docs/``
part of the module layout, read through the resolver's module list like the other module seams), the same format, each ``file`` and each
``sample`` relative to the module's folder (its guides, its ``data/testdata``), its contract pages in its own ``docs/contracts/packs``. The
framework names no module; a module's markers are generated and checked with the framework's.

Per guide the spec names its file, its section number and, per dataset: the kind, the sample file glob under data/testdata (a
.jsonl.gz, or a tar of <table>/<date>/*.jsonl.gz as DATA_LAKE_GUIDE.md describes), whether the feature needs it, what it is for (written
by hand) and a link to the guide's own section. The tool writes, between ``<!-- guide-data:begin <id> -->`` and
``<!-- guide-data:end -->`` in the guide, an at-a-glance table and one subsection per dataset that LINKS the input's two homes and copies
neither: its data contract (the pack's contract page and its file, modules/<module>/packs/<pack>/contracts/<kind>.contract.yaml, with the
key and the field counts) and its example (the example on its pack's page docs/contracts/packs/<pack>.md#example-<domain>-<table>, the most complete real record
written by tools/contracts.py docs). Text outside the markers is never touched.

``--check`` fails on a stale section, a kind with no contract (unless ``contract: null``), a sample glob that matches no file, a sample
folder with no example on a contract page, or a link to a heading the guide does not have.
"""
from __future__ import annotations

import argparse
import os
import re
import sys
from pathlib import Path

import yaml

ROOT = Path(__file__).resolve().parents[2]
if str(ROOT / "tools") not in sys.path:
    sys.path.insert(0, str(ROOT / "tools"))
import resolved  # noqa: E402
from resolved import pack_dirs  # noqa: E402  (where a pack is: the Java resolver's answer, tools/resolved.py)
SPEC = Path(__file__).resolve().with_name("guide_data.yaml")
TESTDATA = ROOT / "data" / "testdata"
CONTRACTS = ROOT / "config" / "packs"
PACK_PAGES = ROOT / "docs" / "contracts" / "packs"
MODULE_SPEC = Path("docs") / "guide_data.yaml"      # a module's spec, in its folder (the module layout's docs/)

BEGIN = "<!-- guide-data:begin {id} -->"
END = "<!-- guide-data:end -->"



# ---------------------------------------------------------------- contracts

def contracts() -> dict[str, dict]:
    """kind -> its contract (with ``_pack``)."""
    out = {}
    packs = pack_dirs(None if CONTRACTS == ROOT / "config" / "packs" else CONTRACTS)     # this checkout's own packs (its modules too): the resolver's repository; another folder is read as a site of packs
    for f in (f for d in packs.values() for f in sorted(d.glob("contracts/*.contract.yaml"))):
        doc = yaml.safe_load(f.read_text(encoding="utf-8")) or {}
        if doc.get("kind"):
            doc["_pack"] = f.parts[-3]
            doc["_file"] = f
            out[doc["kind"]] = doc
    return out


def slug(heading: str) -> str:
    """GitHub's anchor of a heading."""
    s = heading.strip().lower()
    s = re.sub(r"[^\w\- ]", "", s)
    return s.replace(" ", "-")


def pack_pages(base: Path | None = None) -> list[Path]:
    """The folders of generated pack contract pages a guide of ``base`` links: its own ``docs/contracts/packs``, then the framework's."""
    base = ROOT if base is None else base          # read at call time: a caller that rebinds ROOT is followed
    return [d for d in dict.fromkeys([base / "docs" / "contracts" / "packs", PACK_PAGES]) if d.is_dir()]


def contract_link(contract: dict, gdir: Path, base: Path | None = None) -> str | None:
    """The kind's section on its pack page (docs/contracts/packs/<pack>.md), as a path from the guide's folder ``gdir``."""
    base = ROOT if base is None else base          # read at call time: a caller that rebinds ROOT is followed
    for folder in pack_pages(base):
        page = folder / f"{contract['_pack']}.md"
        if not page.exists():
            continue
        to = os.path.relpath(page, gdir).replace(os.sep, "/")
        for line in page.read_text(encoding="utf-8").splitlines():
            if line.startswith("## ") and line.rstrip().endswith(f"(`{contract['kind']}`)"):
                return f"{to}#{slug(line[3:])}"
        return to
    return None


# ---------------------------------------------------------------- samples

def sample_files(ds: dict, base: Path | None = None) -> list[Path]:
    """The dataset's committed sample files (empty when it has no ``sample``); a glob that matches nothing is an error. No ``base`` (or this module's ROOT): this
    module's TESTDATA, read at call time."""
    glob = ds.get("sample")
    if not glob:
        return []
    files = sorted(p for p in (TESTDATA if base is None or base == ROOT else base / "data" / "testdata").glob(glob) if p.is_file())      # no base: the module's TESTDATA, read now
    if not files:
        raise ValueError(f"{ds['kind']}: no file matches data/testdata/{glob}")
    return files


def sample_link(ds: dict, gdir: Path, base: Path | None = None) -> str | None:
    """The dataset's example on its pack's contract page (docs/contracts/packs/<pack>.md#example-<domain>-<table>, for the test data's
    folder <domain>/<table>), as a path from the guide's folder ``gdir``; None when no page has it."""
    base = ROOT if base is None else base          # read at call time: a caller that rebinds ROOT is followed
    parts = Path(ds.get("sample") or "").parts
    if len(parts) < 2:
        return None
    anchor = f'<a id="example-{parts[0]}-{parts[1]}"></a>'
    for folder in pack_pages(base):
        for page in sorted(folder.glob("*.md")):
            if anchor in page.read_text(encoding="utf-8"):
                return f"{os.path.relpath(page, gdir).replace(os.sep, '/')}#example-{parts[0]}-{parts[1]}"
    return None


# ---------------------------------------------------------------- the section

def build(guide: dict, cons: dict, base: Path | None = None) -> tuple[str, list[str]]:
    """The generated block of one guide (without the markers), and the problems found. ``base`` is the folder the spec's paths are
    relative to: the checkout for the framework's spec, the module's folder for a module's."""
    given = base                                    # None: the helpers read this module's own TESTDATA and ROOT at call time
    base = ROOT if base is None else base          # read at call time: a caller that rebinds ROOT is followed
    problems: list[str] = []
    num = str(guide["number"])
    gdir = (base / guide["file"]).parent
    rel = os.path.relpath(base / "docs", gdir).replace(os.sep, "/") + "/"     # a note's ``](../`` is written from docs/guides
    to = lambda target: os.path.relpath(base / target, gdir).replace(os.sep, "/")
    framework = base == ROOT
    how = f"[how to read these tables]({to('docs/contracts/README.md')}#17-the-data-tables-of-the-guides)" if framework else "how to read these tables: the framework's data contracts guide"
    lake = f"[DATA_LAKE_GUIDE.md]({to('docs/guides/DATA_LAKE_GUIDE.md')}#5-routing-business-dates-modes-repeats-and-undo)" if framework else "the framework's DATA_LAKE_GUIDE.md"
    out = ["Each dataset: what it is for, whether it is required and where its sample lives, linked to its data contract and its example "
           f"({how}). How files are named, dated and loaded: {lake}.", "",
           f"### {num}.1 At a glance", "",
           "| Dataset (kind) | What it is for | Required? | Sample files (`data/testdata/…`) | Guide |", "|---|---|---|---|---|"]
    subs: list[str] = []
    for i, ds in enumerate(guide["datasets"], start=2):
        kind, ckind = ds["kind"], ds.get("contract", ds["kind"])
        contract = cons.get(ckind) if ckind else None
        where = f"{guide['id']}/{kind}"
        if ckind and contract is None:
            problems.append(f"{where}: no data contract for kind {ckind!r} (set contract: null if it has none)")
        link = contract_link(contract, gdir, given) if contract else None
        label = ds.get("label") or f"`{kind}`"
        head = f"### {num}.{i} {label}: {ds['title']}"
        anchor = f"#{slug(head[4:])}"
        name = f"[{label}]({anchor})"
        files = f"`{ds['sample']}`" if ds.get("sample") else "no sample in the demo data"
        out.append(f"| {name} | {ds['for'].strip()} | {ds['required']} | {files} | {ds.get('guide') or '—'} |")

        subs += ["", head, "", ds["about"].strip(), ""]
        if contract:
            req = [f["name"] for f in contract.get("fields") or [] if f.get("presence") == "required"]
            key = ", ".join(f"`{k}`" for k in contract.get("key") or []) or "none"
            subs.append(f"- **Data contract:** [`{ckind}`]({link}) ({contract.get('mnemonic', '—')}), key {key}; "
                        f"{len(contract.get('fields') or [])} fields, {len(req)} required; the file "
                        f"[`{contract['_file'].name}`]({os.path.relpath(contract['_file'], gdir).replace(os.sep, '/')}).")
        elif ds.get("contract_note"):
            subs.append(f"- **Data contract:** {ds['contract_note'].strip().replace('](../', '](' + rel)}")   # a note's link is written from docs/guides
        try:
            sample_files(ds, given)
        except ValueError as e:
            problems.append(f"{where}: {e}")
            continue
        if not ds.get("sample"):
            subs.append(f"- **Example:** {(ds.get('sample_note') or 'no sample in the demo data.').strip()}")
            continue
        example = sample_link(ds, gdir, given)
        if example is None:
            problems.append(f"{where}: no contract page has an example for data/testdata/{ds['sample']}"
                            " (run python3 tools/contracts.py docs)")
            continue
        subs.append(f"- **Example:** [a real record of the test data]({example}) (files "
                    f"`data/testdata/{ds['sample']}`).")
    if guide.get("note"):
        out += ["", guide["note"].strip()]
    return "\n".join(out + subs) + "\n", problems


def anchors(text: str) -> set[str]:
    """The anchors of a Markdown document's headings (outside code fences)."""
    out, fence = set(), False
    for line in text.splitlines():
        if line.startswith("```"):
            fence = not fence
        elif not fence and re.match(r"#{1,6} ", line):
            out.add(slug(line.lstrip("#")))
    return out


def splice(text: str, gid: str, block: str) -> str | None:
    """The guide's text with the block between its markers replaced; None when the markers are missing."""
    begin = BEGIN.format(id=gid)
    i = text.find(begin)
    j = text.find(END, i + len(begin)) if i >= 0 else -1
    if i < 0 or j < 0:
        return None
    return text[:i] + begin + "\n" + block + text[j:]


def load() -> list[dict]:
    return yaml.safe_load(SPEC.read_text(encoding="utf-8"))["guides"]


def module_folders() -> list[Path]:
    """The folders of the modules of this checkout that carry a guide-data spec (``docs/guide_data.yaml``), in module-id order, as the
    resolver lists them (tools/resolved.py). A checkout whose resolver cannot answer (no kernel jar built) has the framework's spec only."""
    try:
        mods = sorted(resolved.module_list().values(), key=lambda m: m.id)
    except resolved.Unbuilt as e:
        print(f"guide-data: module specs not read: {e}", file=sys.stderr)
        return []
    return [m.folder for m in mods if m.folder is not None and (m.folder / MODULE_SPEC).is_file()]


def specs(modules: list[Path] | None = None) -> list[tuple[Path, list[dict]]]:
    """Every spec: ``(base, guides)``. The framework's (paths relative to the checkout), then each module's (relative to its folder)."""
    out = [(ROOT, load())]
    for folder in module_folders() if modules is None else modules:
        doc = yaml.safe_load((Path(folder) / MODULE_SPEC).read_text(encoding="utf-8")) or {}
        out.append((Path(folder), list(doc.get("guides") or [])))
    return out


def run(check: bool, modules: list[Path] | None = None) -> int:
    cons, problems, stale = contracts(), [], []
    for base, guides in specs(modules):
        for guide in guides:
            path = base / guide["file"]
            shown = path.relative_to(ROOT).as_posix() if path.is_relative_to(ROOT) else str(path)
            block, found = build(guide, cons, base)
            problems += found
            if not path.is_file():
                problems.append(f"{shown}: the guide is not there")
                continue
            text = path.read_text(encoding="utf-8")
            new = splice(text, guide["id"], block)
            if new is None:
                problems.append(f"{shown}: no {BEGIN.format(id=guide['id'])} … {END} markers")
                continue
            have = anchors(new)
            for a in sorted(set(re.findall(r"\]\(#([^)]+)\)", block)) - have):
                problems.append(f"{shown}: the data section links to #{a}, a heading the guide does not have")
            if new != text:
                if check:
                    stale.append(shown)
                else:
                    path.write_text(new, encoding="utf-8")
                    print(f"wrote {shown}")
    for p in problems:
        print(f"guide-data: {p}", file=sys.stderr)
    for f in stale:
        print(f"guide-data: stale: {f} (run python3 tools/docs/guide_data.py)", file=sys.stderr)
    return 1 if problems or stale else 0


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("--check", action="store_true", help="fail on a stale section or a field the contract does not have")
    return run(ap.parse_args(argv).check)


if __name__ == "__main__":
    sys.exit(main())
