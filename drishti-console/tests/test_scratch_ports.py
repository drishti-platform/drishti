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

"""The guard on the scratch ports of the browser tests (tests/scratch_ports.py): under ``pytest -n 4 --dist loadfile`` two files run at once on two
workers, so a port written as a bare number, or one base number written in two files, lets one file stop the stack the other is using. Every
port assignment in a test file or a stack module goes through the worker offset, no two files write the same base number, and every base
lies in the one window (scratch_ports.LOW to HIGH) that keeps the workers' blocks apart."""
from __future__ import annotations

import ast
from collections import defaultdict
from pathlib import Path

import pytest

TESTS = Path(__file__).resolve().parent
import scratch_ports

pytestmark = pytest.mark.static   # a quick file check: the drill's gate runs it (TEST_HARNESS.md, "Quick file checks")

LOW, HIGH = 17000, 19999               # what counts as a port number in the source (the window itself is scratch_ports.LOW..HIGH)


def _numbers(node) -> list:
    out = []
    for n in ast.walk(node):
        if isinstance(n, ast.Constant) and isinstance(n.value, (int, str)) and not isinstance(n.value, bool):
            text = str(n.value)
            if text.isdigit() and LOW <= int(text) <= HIGH:
                out.append(int(text))
    return out


def _offset(node) -> bool:
    """True when the expression adds the pytest-xdist worker offset (worker_port(s) or a ..._WORKER name)."""
    for n in ast.walk(node):
        if isinstance(n, ast.Call):
            f = n.func
            name = f.id if isinstance(f, ast.Name) else f.attr if isinstance(f, ast.Attribute) else ""
            if name in ("worker_port", "worker_ports"):
                return True
        if isinstance(n, ast.Name) and "WORKER" in n.id:
            return True
    return False


def _port_target(t) -> bool:
    if isinstance(t, ast.Tuple):
        return any(_port_target(e) for e in t.elts)
    name = t.id if isinstance(t, ast.Name) else t.attr if isinstance(t, ast.Attribute) else ""
    return "PORT" in name.upper()


def _scan():
    """(file, line, numbers, has offset) for every port assignment and every port= keyword."""
    for path in sorted(TESTS.glob("*.py")):
        if path.name.endswith("_shots.py") or path.name == Path(__file__).name:      # the picture scripts run alone, with the ports they are given
            continue
        for node in ast.walk(ast.parse(path.read_text(), str(path))):
            if isinstance(node, (ast.Assign, ast.AnnAssign)) and node.value is not None:
                targets = node.targets if isinstance(node, ast.Assign) else [node.target]
                if any(_port_target(t) for t in targets) and _numbers(node.value):
                    yield path.name, node.lineno, _numbers(node.value), _offset(node.value)
            elif isinstance(node, ast.keyword) and node.arg == "port" and _numbers(node.value):
                yield path.name, node.value.lineno, _numbers(node.value), _offset(node.value)


def test_every_scratch_port_adds_the_worker_offset():
    bare = [f"{name}:{line} {nums}" for name, line, nums, offset in _scan() if not offset]
    assert not bare, "ports written without the pytest-xdist worker offset (use scratch_ports.worker_port/worker_ports): " + "; ".join(bare)


def test_no_two_files_write_the_same_base_port():
    files = defaultdict(set)
    for name, _line, nums, _offset in _scan():
        for n in nums:
            files[n].add(name)
    shared = {port: sorted(names) for port, names in files.items() if len(names) > 1}
    assert not shared, f"one base port in two files (two pytest workers would share one stack): {shared}"


def test_every_base_lies_in_the_window_so_workers_never_meet():
    outside = sorted({f"{name}:{line} {n}" for name, line, nums, _o in _scan() for n in nums
                      if not scratch_ports.LOW <= n <= scratch_ports.HIGH})
    assert not outside, (f"base ports outside {scratch_ports.LOW}..{scratch_ports.HIGH} (worker blocks of {scratch_ports.STRIDE} would overlap): "
                         + "; ".join(outside))
    used: dict[int, int] = {}
    bases = sorted({n for *_x, nums, _o in _scan() for n in nums})
    for b in bases:
        for w in range(scratch_ports.MAX_WORKERS):
            p = b + scratch_ports.STRIDE * w
            assert p not in used, f"base {b} on gw{w} meets base {used[p]}: port {p}"
            assert p < 32768, f"base {b} on gw{w} is port {p}, in the ephemeral range"
            used[p] = b


def test_the_guard_sees_the_known_stacks():
    found = {name for name, *_ in _scan()}
    assert {"rupaka_report_stack.py", "test_w1_model_designer_browser.py", "net_stack.py", "embed_stack.py"} <= found, found


def test_two_parts_at_once_take_disjoint_blocks(monkeypatch):
    """The drill's parts run pytest sessions at once, each with its own gw0..: DRILL_PORT_BLOCK starts each from a block of its own."""
    import importlib

    def ports(block, worker):
        monkeypatch.setenv("DRILL_PORT_BLOCK", str(block))
        monkeypatch.setenv("PYTEST_XDIST_WORKER", f"gw{worker}")
        importlib.reload(scratch_ports)
        try:
            return scratch_ports.worker_port(17800)
        except RuntimeError:
            return None

    try:
        first = {ports(0, w) for w in range(4)}            # a part of 4 workers from block 0
        second = {ports(4, w) for w in range(3)}           # one of 3 from block 4
        assert None not in first | second and not first & second, (first, second)
        assert ports(10, 2) is None                        # past the last block: refused, never a port in the ephemeral range
    finally:
        monkeypatch.undo()
        importlib.reload(scratch_ports)


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]


def test_the_net_stack_lock_is_outside_the_repository():
    """The cluster lock of tests/net_stack.py lives in the temp folder, keyed by the console port: a lock file in a module's target/ changed
    that folder while the drill's Java parts copied it (GNU tar: 'file changed as we read it'), and each part failed before any test."""
    import net_stack
    root = Path(__file__).resolve().parents[2]
    lock = net_stack.lock_path().resolve()
    assert not lock.is_relative_to(root), f"{lock} is inside the repository {root}"
    assert str(net_stack.CONSOLE_PORT) in lock.name
