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

"""Help → Keys and commands, generated from the one keys registry: every ``Drishti.keys.register({...})`` and ``keys.describe({...})``
in the console's scripts (its id, keys, scope, group, label and description), and the reserved command words. Never written by hand.

    python3 tools/docs/help_keys.py            write drishti-console/config/help-keys.json
    python3 tools/docs/help_keys.py --check    fail when the committed file is not what the scripts say
"""
from __future__ import annotations

import argparse
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
CONSOLE = ROOT / "drishti-console"
OUT = CONSOLE / "config" / "help-keys.json"
SOURCES = [CONSOLE / "web" / "static" / "js", CONSOLE / "web" / "static" / "elements"]
_CALL = re.compile(r"\bkeys\.(?:register|describe)\(\s*\{")
_STR = r"""(?:'((?:[^'\\]|\\.)*)'|"((?:[^"\\]|\\.)*)")"""
_FIELD = re.compile(r"\b(id|scope|area|group|label|description)\s*:\s*" + _STR)
_KEYS = re.compile(r"\bkeys\s*:\s*\[([^\]]*)\]")


def _object(text: str, start: int) -> str:
    """The object literal that opens at ``start`` (``{``), braces balanced outside strings and comments."""
    depth, i, quote = 0, start, ""
    while i < len(text):
        c = text[i]
        if quote:
            if c == "\\":
                i += 1
            elif c == quote:
                quote = ""
        elif text.startswith("//", i):
            end = text.find("\n", i)
            i = len(text) if end < 0 else end
        elif text.startswith("/*", i):
            end = text.find("*/", i + 2)
            i = len(text) if end < 0 else end + 1
        elif c in "'\"`":
            quote = c
        elif c == "{":
            depth += 1
        elif c == "}":
            depth -= 1
            if depth == 0:
                return text[start: i + 1]
        i += 1
    return text[start:]


def scan() -> list[dict]:
    """Every registered or described key with an id, sorted by group then id; a key both registered and described is listed once."""
    found: dict[str, dict] = {}
    for folder in SOURCES:
        for f in sorted(folder.rglob("*.js")) if folder.is_dir() else []:
            if "vendor" in f.parts or f.name.endswith(".min.js"):
                continue
            text = f.read_text(encoding="utf-8", errors="replace")
            for m in _CALL.finditer(text):
                body = _object(text, m.end() - 1)
                row = {k: (a or b).replace("\\'", "'").replace('\\"', '"') for k, a, b in _FIELD.findall(body)}
                km = _KEYS.search(body)
                if not row.get("id") or not km:
                    continue
                keys = [a or b for a, b in re.findall(_STR, km.group(1))]
                if not keys:
                    continue
                entry = found.setdefault(row["id"], {"id": row["id"]})
                entry.update({k: v for k, v in row.items() if v and not entry.get(k)})
                entry.setdefault("keys", keys)
                entry.setdefault("source", f.relative_to(CONSOLE).as_posix())
    return sorted(found.values(), key=lambda r: (r.get("group") or r.get("area") or "~", r["id"]))


def words() -> list[str]:
    """The reserved command words (core/edition.py WORDS, plus ADMIN), in order."""
    text = (CONSOLE / "core" / "edition.py").read_text(encoding="utf-8")
    m = re.search(r"^WORDS = \(([^)]*)\)", text, re.M)
    out = re.findall(r'"([A-Z]+)"', m.group(1)) if m else []
    return [*out, "ADMIN"] if "ADMIN" not in out else out


def build() -> str:
    return json.dumps({"generated-by": "tools/docs/help_keys.py", "keys": scan(), "words": words()}, indent=1, ensure_ascii=False) + "\n"


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    ap.add_argument("--check", action="store_true")
    a = ap.parse_args(argv)
    made = build()
    if a.check:
        if not OUT.is_file() or OUT.read_text(encoding="utf-8") != made:
            print(f"  {OUT.relative_to(ROOT)} is not what the scripts register: run python3 tools/docs/help_keys.py")
            return 1
        print(f"  {len(json.loads(made)['keys'])} keys are current")
        return 0
    OUT.write_text(made, encoding="utf-8")
    print(f"  {len(json.loads(made)['keys'])} keys written to {OUT.relative_to(ROOT)}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
