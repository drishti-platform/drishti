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

"""The key contract of the risk answers (docs/plans/I9A_ANALYSIS.md, section 6, T6; i9a lane T): ``contracts/risk_keys.yaml`` lists, per answer, the keys
the pages, the command-line tools and the server-side readers read (section 2 of the analysis, by file), and, per reader file, the answer keys it reads.

* (a) every key an answer lists is in the recorded shapes of that answer (testing/drishti-modules-it/src/test/resources/shapes/i7n/<family>/*.json,
  the i8 packaged server's ``path=in-tree`` answers): a key a reader needs and no recorded answer carries is a mistake of the list;
* (b) each reader file is scanned for answer-key reads: one that is not in its ``reads`` list is a *new read* and must be declared (add it to the
  file's list and to the answer's keys: the review sees it); a reader file of the risk pages that the list does not name fails too;
* (c) no key is listed for an answer that has no recorded shape: the recorder (VarRouteShapeTest, ExposureRouteShapeTest, SimmRouteShapeTest) is the
  source.

Green on in-tree; the guard of the lanes that put the engine behind the pages (the one headline shaper, B, keeps every key listed here).
``python test_risk_key_contracts.py --write`` rewrites the ``reads`` lists from the scan (a deliberate act: the diff is the review)."""
from __future__ import annotations

import re
import sys
from pathlib import Path

import pytest
import yaml

ROOT = Path(__file__).resolve().parents[2]
CONTRACT = Path(__file__).resolve().parent / "contracts" / "risk_keys.yaml"
SHAPES = ROOT / "testing" / "drishti-modules-it" / "src" / "test" / "resources" / "shapes" / "i7n"
JS = ROOT / "drishti-console" / "plugins" / "banking" / "static" / "js"
#: the page scripts and the command-line tools that read the risk answers: every one is named in the contract
RISK_PAGES = ("drishti_var-", "drishti_exposure-", "drishti_simm", "drishti_scenario-matrix")


def load() -> dict:
    return yaml.safe_load(CONTRACT.read_text())


def shape_keys(family: str) -> set[str]:
    """Every key path of every recorded shape of ``family`` (dotted; arrays as ``[]``)."""
    import json
    out: set[str] = set()

    def walk(prefix: str, node) -> None:
        if isinstance(node, dict):
            for k, v in node.items():
                p = k if k == "[]" and not prefix else f"{prefix}.{k}" if prefix else k
                out.add(p)
                walk(p, v)
    for f in sorted((SHAPES / family).glob("*.json")) if (SHAPES / family).is_dir() else []:
        rec = json.loads(f.read_text())
        if "shape" in rec:
            walk("", rec["shape"])
    return out


def scan(path: Path, variables: list[str]) -> set[str]:
    """The keys a reader file reads of its answers: ``d.key`` for the page scripts' variables, ``.get("key")`` and ``["key"]`` for the tools."""
    text = path.read_text()
    if path.suffix == ".js":
        return set(re.findall(r"\b(?:%s)\.([A-Za-z_]\w*)" % "|".join(map(re.escape, variables)), text))
    return set(re.findall(r"""\.get\(\s*["'](\w+)["']""", text)) | set(re.findall(r"""\[\s*["'](\w+)["']\s*\]""", text))


def test_the_contract_names_every_risk_reader():
    c = load()
    named = set(c["readers"])
    pages = {p.name for p in JS.glob("drishti_*.js") if p.name.startswith(RISK_PAGES)}
    assert pages - named == set(), f"a risk page script the key contract does not name (add it to contracts/risk_keys.yaml): {sorted(pages - named)}"
    for r in named:
        assert (JS / r).is_file() or (ROOT / r).is_file(), f"{r}: no such reader file"
    for tool in ("modules/banking/tools/varcli.py", "modules/banking/tools/expcli.py", "modules/banking/tools/simmcli.py"):
        assert tool in named, tool


@pytest.mark.parametrize("answer", sorted(load()["answers"]))
def test_every_listed_key_is_in_the_recorded_shapes(answer):
    a = load()["answers"][answer]
    have = shape_keys(a["family"])
    assert have, f"no recorded shape of {a['family']}: record them (VarRouteShapeTest etc., -Dshapes.record=true on the i8 packaged server)"
    missing = [k for k in a["keys"] if k not in have and k not in a.get("conditional", [])]
    assert missing == [], f"keys a reader reads that no recorded {answer} answer has: {missing}"


@pytest.mark.parametrize("reader", sorted(load()["readers"]))
def test_a_reader_reads_no_undeclared_answer_key(reader):
    r = load()["readers"][reader]
    path = JS / reader if (JS / reader).is_file() else ROOT / reader
    got = scan(path, r.get("vars", []))
    new = sorted(got - set(r["reads"]) - set(r.get("ignore", [])))
    assert new == [], (f"{reader} reads answer keys the contract does not list: {new}. Declare them (the file's reads list in contracts/risk_keys.yaml and "
                       f"the answer's keys), or run `python tests/test_risk_key_contracts.py --write` and review the diff")


def test_every_answer_key_is_read_by_a_declared_reader():
    c = load()
    for name, a in c["answers"].items():
        assert a["keys"], f"{name}: no key listed"
        assert a["readers"] and set(a["readers"]) <= set(c["readers"]), f"{name}: readers {a['readers']} are not all declared"


def write() -> None:
    """Rewrites each reader's ``reads`` from the scan (keeping ``vars``, ``ignore`` and the answers' keys)."""
    c = load()
    for reader, r in c["readers"].items():
        path = JS / reader if (JS / reader).is_file() else ROOT / reader
        r["reads"] = sorted(scan(path, r.get("vars", [])) - set(r.get("ignore", [])))
    CONTRACT.write_text(HEADER + yaml.safe_dump(c, sort_keys=False, width=160))


HEADER = (re.split(r"^answers:", CONTRACT.read_text(), maxsplit=1, flags=re.M)[0] if CONTRACT.exists() else "")   # the comment above the top-level key, whole

if __name__ == "__main__" and "--write" in sys.argv:
    write()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
