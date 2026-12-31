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

"""The Home and lens name rule has ONE definition (kernel/drishti-module-runtime HomeIds.java), beside the module id rule (ModuleIds.java). No other
id pattern may judge a Home, lens or module name in the server's sources: a name refused in one place and accepted in another is a door that loads
and then does nothing when pressed (a module's Home is named like its module, market_data, so a rule without "_" breaks every such Home). The
console's mirror and the console's own sources are checked from the console's side: drishti-console/tests/test_home_id_rule_console.py.
An exception goes in tools/id_rule_allow.txt (path:line text, with the reason); the file is empty."""
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
RULE = ROOT / "kernel/drishti-module-runtime/src/main/java/com/ash/drishtiplatform/framework/module/runtime/HomeIds.java"
MODULE_RULE = ROOT / "kernel/drishti-module-runtime/src/main/java/com/ash/drishtiplatform/framework/module/runtime/ModuleIds.java"
ALLOW = Path(__file__).resolve().parent / "id_rule_allow.txt"
SAMPLES_OK = ["trader", "risk-manager", "market_data", "sa_cva_py", "large_exposures_py", "a_b-c9", "ab", "x" * 64]
SAMPLES_BAD = ["", "a", "_x", "-x", "1ab", "Trader", "a b", "a.b", "a/b", "x" * 65]
#: a regex literal shaped like an id: a lower-case first class and a letters-and-digits class after it
ID_SHAPE = re.compile(r"\[a-z(?:0-9)?\]\[a-z0-9[_\\-]*\]")
#: the line says the pattern judges a Home, a lens or a module name (its name, or for a pattern used in place, the code of the line before)
ID_CONTEXT = re.compile(r"\b(?:home|homes|lens|lenses|module|modules)(?:_?id|Id|_?name|Name|s)?\b|\bHOME\b|\bLENS\b|MODULE_?ID", re.I)


#: a pattern given a name of its own (a constant or a variable): its name says what it judges
DECLARED = re.compile(r"^\s*(?:(?:private|public|protected|static|final)\s+)*(?:[\w.<>]+\s+)?\w+\s*=\s*(?:re\.compile|Pattern\.compile|/)")


def code(line: str) -> str:
    """A line without its comment (Java, JavaScript or Python)."""
    return re.split(r"\s//|\s#\s", line, maxsplit=1)[0]


def java_pattern() -> str:
    m = re.search(r'PATTERN\s*=\s*Pattern\.compile\("([^"]+)"\)', RULE.read_text(encoding="utf-8"))
    assert m, "HomeIds.PATTERN not found"
    return m.group(1)


def allowed() -> set[str]:
    if not ALLOW.is_file():
        return set()
    return {l.split("#", 1)[0].strip() for l in ALLOW.read_text(encoding="utf-8").splitlines() if l.split("#", 1)[0].strip()}


def id_patterns(root: Path, dirs, canonical) -> list[str]:
    """Every id-shaped pattern in the sources under dirs whose line (or the line before) names a Home, lens or module, outside the
    canonical files (the rules themselves); test sources are left out. One path:line: text each."""
    out, allow = [], allowed()
    canon = {str(Path(c).resolve()) for c in canonical}
    for d in dirs:
        for p in sorted((root / d).rglob("*")):
            if p.suffix not in (".java", ".py", ".js") or not p.is_file() or str(p.resolve()) in canon:
                continue
            # the dot-venv folder: an IGNORE pattern only (a user's own environment in the tree is never scanned)
            if any(x in p.parts for x in ("test", "tests", "target", "node_modules", "vendor", "build", ".venv")):
                continue
            lines = p.read_text(encoding="utf-8", errors="replace").splitlines()
            for i, line in enumerate(lines):
                if ID_SHAPE.search(line) and ID_CONTEXT.search(line if DECLARED.search(line) else line + " " + code(lines[i - 1] if i else "")):
                    where = f"{p.relative_to(root)}:{i + 1}"
                    if where not in allow:
                        out.append(f"{where}: {line.strip()[:160]}")
    return out


def test_the_rule_takes_both_role_and_module_names():
    rx = re.compile(java_pattern())
    for s in SAMPLES_OK:
        assert rx.fullmatch(s), s
    for s in SAMPLES_BAD:
        assert not rx.fullmatch(s), s


def test_every_module_id_that_starts_with_a_letter_is_a_home_name():
    m = re.search(r'PATTERN\s*=\s*Pattern\.compile\("([^"]+)"\)', MODULE_RULE.read_text(encoding="utf-8"))
    module, home = re.compile(m.group(1)), re.compile(java_pattern())
    for s in ["market_data", "sa_cva_py", "energy_markets", "a1", "x" * 64]:
        assert module.fullmatch(s) and home.fullmatch(s), s


def test_no_other_id_pattern_judges_a_home_lens_or_module_name_in_the_server():
    found = id_patterns(ROOT, ["kernel", "capabilities"], [RULE, MODULE_RULE])
    assert not found, ("use HomeIds (a Home or lens name) or ModuleIds (a module id), not a pattern of your own:\n  " + "\n  ".join(found))


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
