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
"""Every test is tagged ``kernel`` or ``module`` (i9e phase 0, G16): the kernel's test lane runs the tagged ``kernel`` tests with no module at all, a
module's lane runs its own. The tag is data of the test file, written by this script and checked by it, so it is never forgotten and never typed by hand.

    JUnit   ``@Tag("kernel")``, or ``@Tag("module")`` and ``@Tag("module-<id>")``, on the file's top-level class
            (run a lane: ``-Dgroups=kernel``, ``-Dgroups=module-banking``, ``-DexcludedGroups=module``)
    pytest  ``pytestmark`` marks ``kernel``, or ``module`` and ``module_<id>`` (ids with ``_``), registered in pytest.ini
            (run a lane: ``pytest -m kernel``, ``-m module_banking``, ``-m "not module"``)

Which tag a test file gets, in order (the first that applies):
  1. ``tools/test_tags.yaml`` ``force``: a glob of the repository root, to ``kernel`` or a module id (the exceptions, each with its reason);
  2. the file sits in a module's folder (``modules/<id>/...``): that module;
  3. the file is owned by a domain module (the globs of ``tools/domain_boundary_owners.yaml``): that module;
  4. the file names the vocabulary of a domain module (tools/domain_boundary.py ``vocabulary``: its engine ids, connectors, packs and kinds): the
     module it names most;
  5. otherwise ``kernel``.

    python3 tools/test_tags.py --write    # tag every untagged test file, correct a wrong tag
    python3 tools/test_tags.py --check    # fail naming every file that has no tag or the wrong one
    python3 tools/test_tags.py --count    # how many of each
"""
from __future__ import annotations

import re
import subprocess
import sys
from collections import Counter
from pathlib import Path

import yaml

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent
sys.path.insert(0, str(HERE))
import domain_boundary as db  # noqa: E402

FORCE = HERE / "test_tags.yaml"
JAVA_TEST = re.compile(r"(^|/)src/test/java/.*\.java$")
PY_TEST = re.compile(r"(^|/)test_[^/]*\.py$")
MARK = "# --- test tags (tools/test_tags.py) ---"


def _tracked() -> list[str]:
    return subprocess.run(["git", "-C", str(ROOT), "ls-files"], check=True, capture_output=True, text=True).stdout.splitlines()


def _module_of_path(rel: str) -> str | None:
    m = re.match(r"modules/([^/]+)/", rel)
    return m.group(1) if m else None


class Classifier:
    def __init__(self) -> None:
        self.force = (yaml.safe_load(FORCE.read_text(encoding="utf-8")) or {}).get("force", []) if FORCE.is_file() else []
        self.owners = db.owners()
        self.words = {mid: db._word_regex(ws) for mid, ws in db.vocabulary().items()}

    def tag(self, rel: str, text: str) -> str:
        """``kernel`` or a module id."""
        for rule in self.force:
            if db._glob_match(rel, rule["glob"]):
                return rule["tag"]
        mid = _module_of_path(rel)
        if mid:
            return mid
        for dom, pats in self.owners.items():
            if any(db._glob_match(rel, p) for p in pats):
                return dom
        hits = {m: len(rx.findall(text)) for m, rx in self.words.items() if rx}
        best = max(hits.items(), key=lambda kv: kv[1], default=(None, 0))
        return best[0] if best[1] > 0 else "kernel"


# ---------------------------------------------------------------- Java

TOP_CLASS = re.compile(r"^(?:@[\w.]+(?:\([^)]*\))?[ \t]*\n)*(?:(?:public|final|abstract|sealed|non-sealed|strictfp)\s+)*(?:class|enum|interface|record)\s+\w+", re.M)
TAG_LINE = re.compile(r'^@Tag\("[^"]*"\)[ \t]*\n', re.M)


def java_tags(tag: str) -> list[str]:
    return ["kernel"] if tag == "kernel" else ["module", "module-" + tag]


def java_current(text: str) -> list[str] | None:
    """The tags on the first top-level class, or None when there is none."""
    m = TOP_CLASS.search(text)
    if not m:
        return None
    return re.findall(r'@Tag\("([^"]*)"\)', m.group(0))


CONTAINERS_ONLY = ["containers"]


def part_owned(have) -> bool:
    """A Java test tagged only ``containers`` belongs to the containers part (Docker), not to a lane: it is selected by that part
    alone (i11 Lake PG/Aerospike plan Q6), so the kernel/module rule leaves it as it is."""
    return have == CONTAINERS_ONLY


def java_apply(text: str, tag: str) -> str:
    m = TOP_CLASS.search(text)
    if not m:
        return text
    block = m.group(0)
    block = TAG_LINE.sub("", block)
    block = "".join(f'@Tag("{t}")\n' for t in java_tags(tag)) + block
    text = text[:m.start()] + block + text[m.end():]
    if not re.search(r"^import org\.junit\.jupiter\.api\.Tag;", text, re.M):
        imports = list(re.finditer(r"^import (?!static )([\w.*]+);\n", text, re.M))
        new = "import org.junit.jupiter.api.Tag;\n"
        at = None
        for im in imports:
            if im.group(1) > "org.junit.jupiter.api.Tag":
                at = im.start()
                break
        if at is None:
            at = imports[-1].end() if imports else None
        if at is None:
            pkg = re.search(r"^package [^;]+;\n", text, re.M)
            text = text[:pkg.end()] + "\n" + new + text[pkg.end():]
        else:
            text = text[:at] + new + text[at:]
    return text


def is_junit5_test(text: str) -> bool:
    return "org.junit.jupiter" in text and "@Test" in text or "@ParameterizedTest" in text or "@TestFactory" in text


# ---------------------------------------------------------------- Python

def py_marks(tag: str) -> list[str]:
    return ["kernel"] if tag == "kernel" else ["module", "module_" + tag.replace("-", "_")]


def py_current(text: str) -> list[str] | None:
    m = re.search(r"^" + re.escape(MARK) + r"$\n(?:.*\n)*?_TAGGED = \[([^\]]*)\]", text, re.M)
    return re.findall(r"'([^']*)'", m.group(1)) if m else None


def py_apply(text: str, tag: str) -> str:
    m = re.search(r"^" + re.escape(MARK) + r"$", text, re.M)          # a line of its own (this script names the mark in a string)
    if m:
        text = text[:m.start()].rstrip("\n") + "\n"
    marks = py_marks(tag)
    block = (f"\n\n{MARK}\nimport pytest as _tag_pytest  # noqa: E402\n_TAGGED = {marks!r}\n"
             "_mine = globals().get('pytestmark', [])\n"
             "pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]\n")
    return text.rstrip("\n") + "\n" + block


# ---------------------------------------------------------------- run

def files() -> list[tuple[str, str]]:
    out = []
    for rel in _tracked():
        if JAVA_TEST.search(rel) and rel.endswith(".java") and (ROOT / rel).is_file():
            out.append(("java", rel))
        elif PY_TEST.search(rel) and (ROOT / rel).is_file():
            out.append(("py", rel))
    return out


def run(write: bool) -> tuple[list[str], Counter]:
    c = Classifier()
    bad, count = [], Counter()
    for kind, rel in files():
        p = ROOT / rel
        text = p.read_text(encoding="utf-8", errors="ignore")
        if kind == "java" and not is_junit5_test(text):
            continue
        tag = c.tag(rel, text)
        want = java_tags(tag) if kind == "java" else py_marks(tag)
        have = java_current(text) if kind == "java" else py_current(text)
        if kind == "java" and part_owned(have):
            count["containers"] += 1
            continue
        count[tag] += 1
        if have is None or sorted(have) != sorted(want):
            bad.append(f"{rel}: {'untagged' if not have else 'tagged ' + ','.join(have)}, wants {','.join(want)}")
            if write:
                p.write_text(java_apply(text, tag) if kind == "java" else py_apply(text, tag), encoding="utf-8")
    return bad, count


def main(argv: list[str]) -> int:
    if "--count" in argv:
        _, n = run(False)
        print(dict(sorted(n.items())))
        return 0
    write = "--write" in argv
    bad, n = run(write)
    if write:
        print(f"tagged {len(bad)} files; {dict(sorted(n.items()))}")
        return 0
    if bad:
        print("[FAIL] tests without the tag the rules give (python3 tools/test_tags.py --write):", *bad[:40], sep="\n  ")
        if len(bad) > 40:
            print(f"  ... and {len(bad) - 40} more")
        return 1
    print(f"every test is tagged: {dict(sorted(n.items()))}")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
