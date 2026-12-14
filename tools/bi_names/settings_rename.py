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
"""`drishti.py settings rename <file>`: a settings file (ini, properties, env file, command line list) with the old BI names of the analytics,
item and model settings and of the console, and their environment variables, written with the new ones from bi-renames.yaml.

The text is printed renamed; --write replaces the file (the old one is kept as <file>.before-rename). A line this cannot move (a nested YAML
`bi:` block, a retired switch) is listed with what to do. The table, and this command, go in i13.
"""
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import rename_keys as rk  # noqa: E402

NESTED_BI = re.compile(r"^\s*bi\s*:")


def rename_text(text, T):
    """-> (new text, notes)"""
    stats = {}
    new = rk.rewrite(text, T, stats)
    notes = []
    for i, line in enumerate(text.splitlines(), 1):
        if NESTED_BI.match(line):
            notes.append(f"line {i}: a nested `bi:` block: move its keys by hand (items, analytics and model keys under drishti.items / drishti.analytics / drishti.model; Rupaka's stay under drishti.bi until its module declares them)")
        for old in re.findall(r"(?<![A-Za-z0-9_.])(?:drishti\.bi\.enabled|bi\.enabled|DRISHTI_BI_ENABLED)(?![A-Za-z0-9_-])", line):
            notes.append(f"line {i}: {old} is retired and has no successor: remove it; Rupaka is on or off with its module (Admin, Modules)")
    return new, notes


def run(path, write=False, table=None, out=sys.stdout):
    T = rk.Keys(table or os.path.join(HERE, "bi-renames.yaml"))
    text = open(path, encoding="utf-8").read()
    new, notes = rename_text(text, T)
    for n in notes:
        print(f"note: {n}", file=sys.stderr)
    if write:
        if new != text:
            os.replace(path, path + ".before-rename")
            open(path, "w", encoding="utf-8", newline="").write(new)
        print(f"{path}: {'renamed' if new != text else 'nothing to rename'}", file=sys.stderr)
    else:
        out.write(new)
    return 1 if notes else 0
