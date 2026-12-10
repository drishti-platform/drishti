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

"""The module folder tree of docs/architecture/KERNEL_AND_MODULES.md section 3.2, generated from the one layout list
(``module-layout.yaml`` under ``resolution`` in the drishti-api repository: its ``content`` names in order, each with its ``describe`` line).

    python3 tools/docs/module_layout_tree.py            write the tree between the ``<!-- module-layout:begin -->`` markers
    python3 tools/docs/module_layout_tree.py --check    fail on a stale tree, a name with no description or a description with no name

Text outside the markers is never touched. The Python side's list is tools/module_layout.py; the Java side's is ModuleLayout."""
from __future__ import annotations

import argparse
import sys
from pathlib import Path

import yaml

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "tools"))
import module_layout  # noqa: E402

DOC = ROOT / "docs" / "architecture" / "KERNEL_AND_MODULES.md"
BEGIN, END = "<!-- module-layout:begin -->", "<!-- module-layout:end -->"
TITLE = "<id>-<version>.dmod"
WIDTH = 34


def tree(path: Path = module_layout.LAYOUT) -> tuple[str, list[str]]:
    """The fenced tree (a ``.dmod``'s content, in the layout's order, ``META-INF`` first after the manifest) and the problems found."""
    doc = yaml.safe_load(path.read_text(encoding="utf-8"))
    describe = dict(doc.get("describe") or {})
    names = list(doc["content"])
    problems = [f"{n}: no line in describe:" for n in names + list(doc["build"]) if n not in describe]
    problems += [f"describe: {n}: not a name of the layout" for n in describe if n not in names + list(doc["build"])]
    rows = [(names[0], describe.get(names[0], "")), ("META-INF/", "DMOD.MF (hashes) · DMOD.SIG (Ed25519) · publisher.pem")]
    rows += [(n if "." in n else n + "/", describe.get(n, "")) for n in names[1:]]
    out = ["```", TITLE]
    for i, (name, text) in enumerate(rows):
        out.append(("└── " if i == len(rows) - 1 else "├── ") + name.ljust(WIDTH) + text)
    out.append("```")
    return "\n".join(out), problems


def run(check: bool) -> int:
    block, problems = tree()
    text = DOC.read_text(encoding="utf-8")
    i, j = text.find(BEGIN), text.find(END)
    if i < 0 or j < i:
        problems.append(f"{DOC.name}: no {BEGIN} … {END} markers")
    else:
        new = text[:i] + BEGIN + "\n" + block + "\n" + text[j:]
        if new != text:
            if check:
                problems.append(f"stale: {DOC.name} section 3.2 (run python3 tools/docs/module_layout_tree.py)")
            else:
                DOC.write_text(new, encoding="utf-8")
                print(f"wrote {DOC.relative_to(ROOT)}")
    for p in problems:
        print(f"module-layout: {p}", file=sys.stderr)
    return 1 if problems else 0


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("--check", action="store_true")
    return run(ap.parse_args(argv).check)


if __name__ == "__main__":
    sys.exit(main())
