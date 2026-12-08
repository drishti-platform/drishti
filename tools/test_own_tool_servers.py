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

"""The ratchet on tools test files that start a Drishti server, a cluster or a lake build of their own (docs/architecture/TEST_HARNESS.md
3.35; the console's twin is drishti-console/tests/test_own_servers.py). The tools lanes are clients of the drill's shared servers
(the ONE common server, the profile ``auth`` of tools/lane_profile.py: a token client with the profile's secret) and the ONE shared lake (tools/drillkit/lake_cache.py, built at the gate); a file keeps a start
of its own only when the start, or what it writes, is the test. Found by reading the code (an AST scan, never by running it):

- a long-running JVM: ``subprocess.Popen`` of a command with ``-jar`` (a server; a one-shot ``subprocess.run`` of a tool command is no server);
- the launcher's start: the literal arguments ``"start"`` then ``"server"``, ``"all"``, ``"node"`` or ``"cluster"`` in one call;
- a demo lake build: the literal arguments ``"lake"`` then ``"demo"`` in one call.

Each such file is in :data:`OWN` with its reason. The guard fails a file that starts one and is not listed, a listed file that no longer
does (stale), an entry without a reason, more entries than :data:`CEILING` (it only goes down), and a file that runs a server JVM
(``Popen`` of ``-jar``) outside one of the drill's three own-server slots (``lane_servers.slot("own", 3)``)."""
from __future__ import annotations

import ast
from pathlib import Path

import pytest

pytestmark = pytest.mark.static

TOOLS = Path(__file__).resolve().parent

#: file (relative to tools/) -> why it starts its own (the start-time setting, or the start or the write IS the test)
OWN = {
    "test_lake_tools_e2e_server.py": "a server JVM whose data folder and lake ARE the subject: the inbox loads into them, lake delete removes "
                                     "from them and signals it; a shared server reads the ONE lake read only (own slot)",
    "test_lake_tools_e2e_demo.py": "lake demo IS the test (the parallel loader end to end): a tiny lake (--only core) under tmp_path, one "
                                   "loader JVM with one writer (DRISHTI_LAKE_BUILD_THREADS=1, tools/conftest.py)",
    "test_launch.py": "the start IS the test: start server with wrong options exits 2 at its arguments, no JVM",
    "test_matrix_start.py": "the start IS the test: start server/console/all on an unprepared machine stops in the preflight, no JVM",
    "test_doctor_acceptance.py": "the first-run end to end (lake demo, start all --demo, doctor --acceptance) runs only with "
                                 "DRISHTI_FIRSTRUN_E2E=1 on its own ports, never in a drill lane",
}
#: the number of entries: lowered with every conversion, never raised
CEILING = 5

_STARTS = {"server", "all", "node", "cluster"}
#: calls that name a start without making one: the launcher's parser (launchcli.add_options), a command's words (procs.command) and the two pure readers of the --app option (drishti.pop_app, drishti.start_cluster_with_app: argv in, an answer out, nothing started)
_NOT_A_START = {"add_options", "command", "pop_app", "start_cluster_with_app"}


def _strings(call: ast.Call) -> list[str]:
    """The literal string arguments of a call, in order (a list or tuple argument flattened: an argv)."""
    out = []
    for a in call.args:
        items = a.elts if isinstance(a, (ast.List, ast.Tuple)) else [a]
        out += [x.value for x in items if isinstance(x, ast.Constant) and isinstance(x.value, str)]
    return out


def _pairs(words: list[str], first: str, seconds: set[str]) -> bool:
    return any(a == first and b in seconds for a, b in zip(words, words[1:]))


def _name(func: ast.AST) -> str:
    return func.attr if isinstance(func, ast.Attribute) else func.id if isinstance(func, ast.Name) else ""


def findings(path: Path) -> list[str]:
    """What in ``path`` starts a server, a cluster or a demo lake of its own (one line each; empty: none)."""
    tree = ast.parse(path.read_text(encoding="utf-8"), filename=str(path))
    out = []
    for node in ast.walk(tree):
        if not isinstance(node, ast.Call) or _name(node.func) in _NOT_A_START:
            continue
        words = _strings(node)
        inner = [w for sub in ast.walk(node) if isinstance(sub, ast.Call) and sub is not node for w in _strings(sub)]
        if _name(node.func) == "Popen" and "-jar" in words + inner:
            out.append(f"line {node.lineno}: a server JVM (Popen of -jar)")
        elif _pairs(words, "start", _STARTS):
            out.append(f"line {node.lineno}: the launcher's start ({' '.join(words[:3])})")
        elif _pairs(words, "lake", {"demo"}):
            out.append(f"line {node.lineno}: a demo lake build")
    return out


def scan() -> dict[str, list[str]]:
    """{file relative to tools/: findings} of every tools test file that starts something of its own."""
    found = {}
    for p in sorted(TOOLS.rglob("test_*.py")):
        rel = p.relative_to(TOOLS).as_posix()
        if p.name == Path(__file__).name or any(part in (".venv", "cache", "node_modules") for part in p.parts):   # IGNORE pattern: a user's own environment is skipped
            continue
        hits = findings(p)
        if hits:
            found[rel] = hits
    return found


def test_every_tools_file_with_a_start_of_its_own_is_listed_with_its_reason():
    found = scan()
    unlisted = sorted(set(found) - set(OWN))
    assert not unlisted, ("these tools test files start a server, a cluster or a demo lake of their own: read the ONE shared lake "
                          "(lake_cache) and attach to the ONE common server (profile auth, with a token of the profile's secret), or list the file in OWN with "
                          "the reason the start is the test:\n  " + "\n  ".join(f"{f}: {found[f][0]}" for f in unlisted))
    stale = sorted(set(OWN) - set(found))
    assert not stale, "these listed files no longer start anything of their own: remove them from OWN:\n  " + "\n  ".join(stale)
    assert all(OWN.values()), "every entry names its reason: " + ", ".join(f for f, r in OWN.items() if not r)
    assert len(OWN) <= CEILING, f"{len(OWN)} files, over the ceiling {CEILING}: the list only shrinks"


def test_the_ceiling_is_the_count():
    assert CEILING == len(OWN), f"lower CEILING to {len(OWN)}"


def test_a_server_jvm_of_its_own_runs_in_an_own_slot():
    """A file that runs a server JVM takes one of the drill's three own-server slots first: never more than the common server plus three."""
    for rel, hits in scan().items():
        if any("server JVM" in h for h in hits):
            text = (TOOLS / rel).read_text(encoding="utf-8")
            assert 'slot("own", 3)' in text, f"{rel} runs a server JVM outside lane_servers.slot(\"own\", 3): {hits[0]}"


def test_the_scan_finds_each_way_to_start(tmp_path):
    cases = {"a.py": "subprocess.Popen(java_cmd('java', ['-Xmx1g', '-jar', jar]))\n",
             "b.py": "run('start', 'server', '--port', '1')\n",
             "c.py": "cli(w, 'lake', 'demo', '--only', 'core')\n",
             "d.py": "person('start', 'all', '--demo')\n"}
    fine = {"e.py": "subprocess.run(['java', '-jar', jar, 'tables', 'check'])\n",
            "f.py": "launchcli.add_options(ap, 'start', 'server')\nprocs.command('start', 'all', '--demo')\n",
            "g.py": "lane_servers.attach(base, key, start)\n"}
    for name, text in {**cases, **fine}.items():
        (tmp_path / name).write_text(text)
    assert all(findings(tmp_path / n) for n in cases), {n: findings(tmp_path / n) for n in cases}
    assert not any(findings(tmp_path / n) for n in fine), {n: findings(tmp_path / n) for n in fine}


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
