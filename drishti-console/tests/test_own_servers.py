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

"""The ratchet on browser test files that start a Drishti server of their own (docs/architecture/TEST_HARNESS.md section 3.32).

Every query and view test runs on the lane's common server (wb_live.lane_stack, tools/lane_profile.py). A test file that starts a server of
its own is found by reading its code (an AST scan, never by running it): a ``_stack`` call with settings, a folder, a heap or sign-in of its
own; ``var_server`` without ``shared=True``; ``engine_stack``; a stack class of its own made (``SomethingStack(...)``, ``Stack(...)`` of a
private stack module) other than the common ``ReportStack``; or a JVM launched inline (``java_cmd``). Each such file is listed in
``own-browser-servers.txt`` with the reason (a start-time setting that forces it, or "not yet converted: <group>"). The guard fails:

- a file that starts its own server and is not listed (a new test uses the profile fixture and ``browser_harness.unique``);
- a listed file that no longer starts one (a stale entry: remove it);
- more entries than the ceiling at the top of the list (the ceiling only goes down)."""
from __future__ import annotations

import ast
from pathlib import Path

HERE = Path(__file__).resolve().parent
LIST = HERE / "own-browser-servers.txt"
#: the stack classes that ARE the lane's common server
COMMON = {"ReportStack"}
#: the private stack modules: anything called ``Stack`` or ``*Stack`` from them is a server of the file's own
PRIVATE_MODULES = {"rupaka_stack", "rupaka_live_stack", "bi_data_stack", "rupaka_gov_stack", "dist_stack", "alerts_stack", "embed_stack", "artifact_stack",
                   "news_stack", "net_stack", "S", "w1", "rs"}
#: the call names that start a JVM inline
INLINE = {"java_cmd"}
#: an own server several files share, one start for the group on one worker (wb_live.own_group_stack): still own, listed
OWN_GROUP = {"own_group_stack", "trade_grain_server", "mail_stack"}
#: files that start a JVM that is no Drishti server (never listed: they cost no server)
NOT_A_SERVER = {"test_java_launch_guard.py": "checks the command line every JVM is started with",
                "test_client_examples.py": "runs a Java client example, no server"}


def _name(func: ast.AST) -> str:
    if isinstance(func, ast.Name):
        return func.id
    if isinstance(func, ast.Attribute):
        return func.attr
    return ""


def _owner(func: ast.AST) -> str:
    return func.value.id if isinstance(func, ast.Attribute) and isinstance(func.value, ast.Name) else ""


def _common_classes(tree: ast.Module) -> set[str]:
    """Classes of the file that subclass the common ReportStack (directly or through another such class of the file)."""
    out = set(COMMON)
    changed = True
    while changed:
        changed = False
        for node in tree.body:
            if isinstance(node, ast.ClassDef) and node.name not in out and any(_name(b) in out for b in node.bases):
                out.add(node.name)
                changed = True
    return out


def _empty_dict(node: ast.AST) -> bool:
    return isinstance(node, ast.Dict) and not node.keys


def own_server_calls(path: Path) -> list[str]:
    """What in ``path`` starts a server of its own (one line per finding; empty when the file uses only the lane's common server)."""
    tree = ast.parse(path.read_text(encoding="utf-8"), filename=str(path))
    common = _common_classes(tree)
    found = []
    for node in ast.walk(tree):
        if not isinstance(node, ast.Call):
            continue
        name, kw = _name(node.func), {k.arg for k in node.keywords if k.arg}
        line = f"line {node.lineno}"
        if name == "_stack":
            settings = node.args[1] if len(node.args) > 1 else None
            if (settings is not None and not _empty_dict(settings)) or len(node.args) > 2 or kw & {"work", "heap", "auth"}:
                found.append(f"{line}: _stack with settings of its own")
        elif name == "var_server":
            shared = [k for k in node.keywords if k.arg == "shared"]
            if not (shared and isinstance(shared[0].value, ast.Constant) and shared[0].value.value is True):
                found.append(f"{line}: var_server without shared=True")
        elif name == "engine_stack":
            found.append(f"{line}: engine_stack")
        elif name in INLINE:
            found.append(f"{line}: a JVM launched inline")
        elif name in OWN_GROUP:
            found.append(f"{line}: an own server its group of files shares ({name})")
        elif name in common:
            continue
        elif name.endswith("Stack") and name != "Stack":
            found.append(f"{line}: {name}(...)")
        elif name == "Stack" and (_owner(node.func) in PRIVATE_MODULES or (not _owner(node.func) and _local_private_stack(tree))):
            found.append(f"{line}: {(_owner(node.func) + '.') if _owner(node.func) else ''}Stack(...) of its own")
    return found


def _local_private_stack(tree: ast.Module) -> bool:
    """The file defines a class ``Stack`` of its own that is not a common ReportStack (it starts its own processes)."""
    return any(isinstance(n, ast.ClassDef) and n.name == "Stack" and not any(_name(b) in COMMON for b in n.bases) for n in tree.body)


def scan() -> dict[str, list[str]]:
    """{test file: findings} of every browser test file and console test that starts a server of its own."""
    out = {}
    for p in sorted(HERE.glob("test_*.py")):
        if p.name == Path(__file__).name or p.name in NOT_A_SERVER:
            continue
        hits = own_server_calls(p)
        if hits:
            out[p.name] = hits
    return out


def listed() -> tuple[int, dict[str, str]]:
    """(ceiling, {file: reason}) from own-browser-servers.txt."""
    ceiling, entries = 0, {}
    for raw in LIST.read_text(encoding="utf-8").splitlines():
        line = raw.strip()
        if not line or line.startswith("#"):
            continue
        if line.startswith("ceiling:"):
            ceiling = int(line.split(":", 1)[1])
            continue
        name, _, reason = line.partition(" ")
        entries[name] = reason.strip()
    return ceiling, entries


def test_every_file_with_a_server_of_its_own_is_listed_with_its_reason():
    found = scan()
    ceiling, entries = listed()
    unlisted = sorted(set(found) - set(entries))
    assert not unlisted, ("these files start a server of their own; use the lane's common server (wb_live.lane_stack / live_console / "
                          "rupaka_report_stack.ReportStack) and browser_harness.unique, or list the file in own-browser-servers.txt with the "
                          "start-time setting that forces it:\n  " + "\n  ".join(f"{f}: {found[f][0]}" for f in unlisted))
    stale = sorted(set(entries) - set(found))
    assert not stale, "these listed files no longer start a server of their own: remove them from own-browser-servers.txt:\n  " + "\n  ".join(stale)
    assert all(entries.values()), "every entry names its reason: " + ", ".join(f for f, r in entries.items() if not r)
    assert len(entries) <= ceiling, f"{len(entries)} files with servers of their own, over the ceiling {ceiling}: the list only shrinks"


def test_the_ceiling_is_the_count():
    """The ceiling is lowered with every conversion, so a freed place is never taken by a new file."""
    ceiling, entries = listed()
    assert ceiling == len(entries), f"lower the ceiling in own-browser-servers.txt to {len(entries)}"


def test_the_scan_finds_each_way_to_start_a_server(tmp_path):
    cases = {
        "a.py": "def f(t):\n    yield from _stack(t, {'X': '1'})\n",
        "b.py": "def f(t):\n    yield from var_server(t, lake)\n",
        "c.py": "import rupaka_live_stack as S\ndef f(t):\n    S.LiveStack(t).start()\n",
        "d.py": "def f(t):\n    java_cmd('java', [])\n",
        "e.py": "import rupaka_stack\ndef f(t):\n    rupaka_stack.Stack(t).start()\n",
        "k.py": "def f(r, t):\n    yield from trade_grain_server(r, t)\n",
    }
    fine = {
        "f.py": "def f(t):\n    yield from _stack(t, {})\n",
        "g.py": "def f(t):\n    yield from var_server(t, lake, shared=True)\n",
        "h.py": "import rupaka_report_stack\nclass Stack(rupaka_report_stack.ReportStack):\n    pass\ndef f(t):\n    Stack(t).start()\n    rupaka_report_stack.ReportStack(t).start()\n",
        "i.py": "def f(t):\n    return lane_stack(t)\n",
    }
    for name, text in {**cases, **fine}.items():
        (tmp_path / name).write_text(text)
    assert all(own_server_calls(tmp_path / n) for n in cases), {n: own_server_calls(tmp_path / n) for n in cases}
    assert not any(own_server_calls(tmp_path / n) for n in fine), {n: own_server_calls(tmp_path / n) for n in fine}


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
