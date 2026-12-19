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

"""The console boundary guard (CB1; docs/guides/DEVELOPER_GUIDE.md section 3.8a).

Static, in seconds, nothing runs: it reads the tree and counts how far the console and the framework reach into each other. The counts
may only shrink against ``tools/console_boundary.baseline`` (the pattern of ``domain_boundary.baseline``): a new reach fails (NEW or a
higher count); a count that fell with its baseline line left in fails too (STALE: lower the line), so the baseline is always today's
truth. The eight rules:

1. no path out        console source or settings that build a path above the console's folder
2. no code in         sys.path edits, load-by-path and tool processes started from console source
3. no reach in (code) a file outside the console that imports ``core.*`` / ``routes.*`` or loads console code by path
4. no reach in (files) a pom, Java source or tool that names a path inside ``drishti-console/`` (launchers and the like are permanent)
5. published surface  the distinct server paths the console calls that docs/guides/API_REFERENCE.md does not list (a path of the published
                      surface is no reach; an unlisted one is)
6. one client         console files that use ``httpx``
7. parts by declaration  ``core/plugins.py`` is present (W13 deletes it)
8. run-time proof     the console files the detached-console test lets read outside the console (its ``KNOWN_READERS``)

The run-time half of rules 7 and 8 stays in ``drishti-console/tests/test_console_boundary_guard.py`` (with the thin-console tests) and ``test_detached_console_browser.py`` (a browser run-time proof, not foldable);
this module holds the one baseline for rule 8 and a test compares the two lists. ``python tools/console_boundary.py`` prints today's
counts; ``--write`` rewrites the baseline from them (only ever to lower it: the test fails on a higher number)."""
from __future__ import annotations

import ast
import functools
import os
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
CONSOLE = ROOT / "drishti-console"
BASELINE = Path(__file__).with_name("console_boundary.baseline")
# the dot-venv folder: an IGNORE pattern only (a user's own environment in the tree is never scanned)
SKIP_DIRS = {".venv", "node_modules", "target", "data", ".git", ".claude", "build", "dist", "__pycache__", "vendor", "test-tmp", "lib"}
SOURCE_FOLDERS = ("core", "routes", "plugins")
RULES = ("R1", "R2", "R3", "R4", "R5", "R6", "R7", "R8")

#: Exceptions that stay for good: (glob of repository-relative paths, reason). Fable reads this list at every pre-drill review.
PERMANENT: tuple[tuple[str, str], ...] = (
    ("tools/launch/**", "launcher: starts the console where it lives"),
    ("tools/ide_launch.py", "launcher: the IDE run configurations"),
    ("tools/test_ide_launch.py", "launcher test"),
    ("tools/test_launchers*.py", "launcher test"),
    ("tools/test_matrix_*.py", "launcher test"),
    ("tools/test_run_configs.py", "launcher test: the run configurations name the console's folder"),
    ("tools/test_doctor_acceptance.py", "launcher test"),
    ("tools/test_wheel_discovery.py", "launcher test: the console's requirements file"),
    ("tools/test_upgradecheck.py", "launcher test: the console's requirements file"),
    ("tools/test_console_boundary.py", "this guard"),
    ("tools/console_boundary.py", "this guard"),
    ("tools/domain_boundary.py", "another guard that names the console's folder as a scanned root"),
    ("tools/test_writers_latest_level.py", "scans the Sutra writers' files, the console's among them, for a level literal"),
    ("tools/test_tmpguard.py", "scans every folder for temp-file use"),
    ("tools/test_no_hidden_names.py", "scans every folder for hidden names"),
    ("tools/test_system_python_untouched.py", "scans every folder"),
    ("tools/test_code_volume.py", "classifies paths by pattern"),
    ("tools/test_duplicates.py", "classifies paths by pattern"),
    ("tools/code_volume.py", "classifies paths by pattern"),
    ("tools/duplicates.py", "classifies paths by pattern"),
    ("tools/docs/**", "the documentation build classifies and reads documents by path"),
    ("tools/drillkit/**", "the drill's lane map and preflight name folders by pattern"),
)

_SEND = {"_get", "_send", "_post", "_put", "_delete", "_patch", "_stream", "_request", "_raw", "_call"}
_LOADS = ("sys.path.insert", "sys.path.append", "_sys.path.insert", "importlib.util.spec_from_file_location", "spec_from_file_location")
_PROCESS = ("subprocess.run", "subprocess.Popen", "subprocess.check_output", "subprocess.check_call", "subprocess.call",
            "asyncio.create_subprocess_exec", "asyncio.create_subprocess_shell", "os.system", "os.execv")


# -- files -----------------------------------------------------------------------------------------------------------------------------
def _walk(base: Path, suffixes: tuple[str, ...]):
    """The files of a tree with these suffixes, folders of ``SKIP_DIRS`` never entered (the tree holds a data lake)."""
    for dp, dns, fns in os.walk(base):
        dns[:] = sorted(d for d in dns if d not in SKIP_DIRS and not (d == "sdk" and Path(dp) == ROOT))   # /sdk/ at the root is generated build output (git-ignored)
        for n in sorted(fns):
            if n.endswith(suffixes):
                yield Path(dp) / n


def console_sources() -> list[Path]:
    """The console's own Python (not its tests): ``core/``, ``routes/``, ``plugins/`` and the start script."""
    out = [CONSOLE / "run_drishti_web.py"]
    for folder in SOURCE_FOLDERS:
        out += [f for f in sorted((CONSOLE / folder).rglob("*.py")) if "__pycache__" not in f.parts]
    return [f for f in out if f.is_file()]


@functools.lru_cache(maxsize=None)
def _tree(f: Path):
    try:
        return ast.parse(f.read_text(encoding="utf-8"))
    except (SyntaxError, UnicodeDecodeError):
        return None


def _docstrings(tree: ast.AST) -> set[int]:
    ids = set()
    for node in ast.walk(tree):
        body = getattr(node, "body", None)
        if isinstance(body, list) and body and isinstance(body[0], ast.Expr) and isinstance(body[0].value, ast.Constant) and isinstance(body[0].value.value, str):
            ids.add(id(body[0].value))
    return ids


def _chain(node: ast.AST) -> list:
    """A path joined with ``/`` as its parts (a constant's text, else None)."""
    if isinstance(node, ast.BinOp) and isinstance(node.op, ast.Div):
        return _chain(node.left) + _chain(node.right)
    return [node.value if isinstance(node, ast.Constant) and isinstance(node.value, str) else None]


def _mentions_file(node: ast.AST) -> bool:
    return any(isinstance(n, ast.Name) and n.id == "__file__" for n in ast.walk(node))


def _dotted(node: ast.AST) -> str:
    parts = []
    while isinstance(node, ast.Attribute):
        parts.append(node.attr)
        node = node.value
    if isinstance(node, ast.Name):
        parts.append(node.id)
    return ".".join(reversed(parts))


def _glob_match(rel: str, pattern: str) -> bool:
    rx = re.escape(pattern).replace(r"\*\*", ".*").replace(r"\*", "[^/]*")
    return re.fullmatch(rx, rel) is not None


def permanent(rel: str) -> str | None:
    for pattern, why in PERMANENT:
        if _glob_match(rel, pattern):
            return why
    return None


def _parent_steps(tree: ast.AST) -> list[tuple[int, ast.AST]]:
    """Each maximal ``.parent`` chain with its step count and the node it starts from (a ``.resolve()`` in between is skipped)."""
    inner = {id(n.value) for n in ast.walk(tree) if isinstance(n, ast.Attribute) and n.attr == "parent"}
    inner |= {id(n.func.value) for n in ast.walk(tree) if isinstance(n, ast.Call) and isinstance(n.func, ast.Attribute) and n.func.attr == "resolve"
              and isinstance(n.func.value, ast.Attribute) and n.func.value.attr == "parent"}
    out = []
    for node in ast.walk(tree):
        if isinstance(node, ast.Attribute) and node.attr == "parent" and id(node) not in inner:
            steps, cur = 0, node
            while True:
                if isinstance(cur, ast.Attribute) and cur.attr == "parent":
                    steps, cur = steps + 1, cur.value
                elif isinstance(cur, ast.Call) and isinstance(cur.func, ast.Attribute) and cur.func.attr == "resolve":
                    cur = cur.func.value
                else:
                    break
            out.append((steps, cur))
    return out


# -- rule 1 ----------------------------------------------------------------------------------------------------------------------------
def rule1() -> dict[str, int]:
    """Sites that build a path above the console's folder: ``__file__`` followed by more ``.parent`` / ``parents[k]`` steps than the file's
    depth in the console, a ``../`` in a string of the source, a ``../`` in the console's settings files."""
    out: dict[str, int] = {}
    for f in console_sources():
        tree = _tree(f)
        if tree is None:
            continue
        depth = len(f.relative_to(CONSOLE).parts)          # steps from the file to the console's folder
        docs, n = _docstrings(tree), 0
        for node in ast.walk(tree):
            if isinstance(node, ast.Subscript) and isinstance(node.value, ast.Attribute) and node.value.attr == "parents" and _mentions_file(node.value):
                k = node.slice.value if isinstance(node.slice, ast.Constant) and isinstance(node.slice.value, int) else None
                n += k is not None and k >= depth
            elif isinstance(node, ast.Constant) and isinstance(node.value, str) and id(node) not in docs and re.search(r"(^|/)\.\./", node.value) and " " not in node.value.strip():
                n += 1
        n += sum(1 for steps, start in _parent_steps(tree) if steps > depth and _mentions_file(start))
        if n:
            out[f.relative_to(ROOT).as_posix()] = n
    for f in sorted((CONSOLE / "config").glob("*.yaml")):
        n = sum(1 for line in f.read_text(encoding="utf-8").splitlines() if not line.lstrip().startswith("#") and re.search(r"['\" ]\.\./", line))
        if n:
            out[f.relative_to(ROOT).as_posix()] = n
    return out


# -- rule 2 ----------------------------------------------------------------------------------------------------------------------------
def rule2() -> dict[str, int]:
    out: dict[str, int] = {}
    for f in console_sources():
        tree = _tree(f)
        if tree is None:
            continue
        n = sum(1 for node in ast.walk(tree) if isinstance(node, ast.Call) and _dotted(node.func) in _LOADS + _PROCESS)
        if n:
            out[f.relative_to(ROOT).as_posix()] = n
    return out


# -- rule 3 ----------------------------------------------------------------------------------------------------------------------------
def rule3() -> dict[str, int]:
    """Files outside the console that import ``core.*`` / ``routes.*`` or load the console's code by path (``sys.path`` or a spec on a path
    that goes through ``drishti-console``)."""
    out: dict[str, int] = {}
    for f in _walk(ROOT, (".py",)):
        rel = f.relative_to(ROOT).as_posix()
        if CONSOLE in f.parents or permanent(rel):
            continue
        tree = _tree(f)
        if tree is None:
            continue
        n = 0
        inner = {id(c) for p in ast.walk(tree) if isinstance(p, ast.BinOp) and isinstance(p.op, ast.Div) for c in (p.left, p.right) if isinstance(c, ast.BinOp)}
        for node in ast.walk(tree):
            if isinstance(node, ast.BinOp) and isinstance(node.op, ast.Div) and id(node) not in inner:      # drishti-console / "core" / "x.py"
                parts = _chain(node)
                if "drishti-console" in parts:
                    n += any(q in ("core", "routes") for q in parts[parts.index("drishti-console") + 1:])
            elif isinstance(node, ast.ImportFrom) and node.level == 0 and (node.module or "").split(".")[0] in ("core", "routes"):
                n += 1
            elif isinstance(node, ast.Import):
                n += sum(1 for a in node.names if a.name.split(".")[0] in ("core", "routes"))
            elif isinstance(node, ast.Call) and _dotted(node.func) in _LOADS and any("drishti-console" in (p or "") for a in node.args for p in _chain(a)):
                n += 1
        if n:
            out[rel] = n
    return out


# -- rule 4 ----------------------------------------------------------------------------------------------------------------------------
def rule4() -> dict[str, int]:
    """Poms, Java sources and Python tools that name a path inside ``drishti-console/`` (a string or a joined path in code; a line of a pom or
    Java file that is not a comment)."""
    out: dict[str, int] = {}
    for f in _walk(ROOT, (".py", ".java", ".xml")):
        rel = f.relative_to(ROOT).as_posix()
        if CONSOLE in f.parents or permanent(rel) or (f.suffix == ".xml" and f.name != "pom.xml"):
            continue
        n = 0
        if f.suffix == ".py":
            tree = _tree(f)
            if tree is None:
                continue
            docs = _docstrings(tree)
            inner = {id(c) for p in ast.walk(tree) if isinstance(p, ast.BinOp) and isinstance(p.op, ast.Div) for c in (p.left, p.right) if isinstance(c, ast.BinOp)}
            for node in ast.walk(tree):
                if isinstance(node, ast.BinOp) and isinstance(node.op, ast.Div) and id(node) not in inner:
                    n += "drishti-console" in _chain(node)
                elif isinstance(node, ast.Constant) and isinstance(node.value, str) and id(node) not in docs and "drishti-console/" in node.value and " " not in node.value.strip():
                    n += 1
        else:
            text = f.read_text(encoding="utf-8", errors="ignore")
            n = sum(1 for line in text.splitlines() if "drishti-console/" in line and not re.match(r"\s*(//|\*|/\*|<!--)", line))
        if n:
            out[rel] = int(n)
    return out


# -- rule 5 ----------------------------------------------------------------------------------------------------------------------------
def _path_texts(node: ast.AST, entity_names: frozenset = frozenset()) -> list[str]:
    """The path texts a call's argument can be, ``{}`` for a hole: a string; an f-string whose holes are ``{}``, except a hole that is
    the entity path (a name bound by ``entity_path(kind, id)``, which is ``{kind}/{id}``: ``{}/{}``) and a hole that picks one of two
    words (``'resume' if resume else 'pause'``: one text for each word). Anything else gives no text."""
    if isinstance(node, ast.Constant) and isinstance(node.value, str):
        return [node.value]
    if not isinstance(node, ast.JoinedStr):
        return []
    texts = [""]
    for v in node.values:
        if isinstance(v, ast.Constant):
            parts = [str(v.value)]
        elif isinstance(v, ast.FormattedValue) and isinstance(v.value, ast.Name) and v.value.id in entity_names:
            parts = ["{}/{}"]
        elif (isinstance(v, ast.FormattedValue) and isinstance(v.value, ast.IfExp)
              and all(isinstance(b, ast.Constant) and isinstance(b.value, str) for b in (v.value.body, v.value.orelse))):
            parts = [v.value.body.value, v.value.orelse.value]
        else:
            parts = ["{}"]
        texts = [a + b for a in texts for b in parts]
    return texts


def _entity_names(fn: ast.AST) -> frozenset:
    """The names a function binds to an entity path: ``where, q = entity_path(kind, id_)`` (or ``where = entity_path(...)[0]``)."""
    out = set()
    for node in ast.walk(fn):
        if isinstance(node, ast.Assign) and isinstance(node.value, (ast.Call, ast.Subscript)):
            call = node.value.value if isinstance(node.value, ast.Subscript) else node.value
            if isinstance(call, ast.Call) and _dotted(call.func).split(".")[-1] == "entity_path":
                for target in node.targets:
                    first = target.elts[0] if isinstance(target, ast.Tuple) and target.elts else target
                    if isinstance(first, ast.Name):
                        out.add(first.id)
    return frozenset(out)


def reference_paths(text: str) -> set[str]:
    """The paths of a reference text's route rows (``| `GET` | `/x/{id}` |``, also a row of several methods: ``| `GET` · `PUT` |``), as
    written (variables named), the query left off. A path cell may name more paths after the first, each after a ``·``: a full path, or
    one segment that takes the place of the first path's last (``/alerts/acknowledge` · `/resolve`` is ``/alerts/resolve`` too)."""
    method = r"`(?:GET|POST|PUT|DELETE|PATCH)[^`]*`"
    out = set()
    for m in re.finditer(rf"^\| {method}(?: (?:·|/) {method})* \| (`/[^`]*`(?: · `/[^`]*`)*)", text, re.M):
        cell = re.findall(r"`(/[^`]*)`", m.group(1))
        first = cell[0].split("?")[0]
        out |= {first} | {q if q.count("/") > 1 else first.rsplit("/", 1)[0] + q for q in (c.split("?")[0] for c in cell[1:])}
    return out


def published_paths() -> set[str]:
    """The paths the published API reference lists (:func:`reference_paths`), ``{}`` for a hole."""
    text = (ROOT / "docs" / "guides" / "API_REFERENCE.md").read_text(encoding="utf-8")
    return {re.sub(r"\{[^}]*\}", "{}", q) for q in reference_paths(text)}


def unpublished_paths() -> set[str]:
    return {p for p in (q.split("?")[0] for q in server_paths()) if p not in published_paths()}


def server_paths() -> set[str]:
    """The distinct server paths the console's call sites name (``self._get("/x")``, ``_send("POST", f"/x/{...}")``), ``{}`` for a hole
    (an entity path ``{}/{}``; a two-word choice gives both paths)."""
    found: set[str] = set()
    for f in console_sources():
        tree = _tree(f)
        if tree is None:
            continue
        functions = [n for n in ast.walk(tree) if isinstance(n, (ast.FunctionDef, ast.AsyncFunctionDef))]
        names = {id(call): _entity_names(fn) for fn in functions for call in ast.walk(fn) if isinstance(call, ast.Call)}
        for node in ast.walk(tree):
            if isinstance(node, ast.Call) and isinstance(node.func, ast.Attribute) and node.func.attr in _SEND:
                for a in node.args[:2]:
                    for text in _path_texts(a, names.get(id(node), frozenset())):
                        if re.match(r"/[A-Za-z]", text):
                            found.add(text)
    return found


# -- rules 6 to 8 ----------------------------------------------------------------------------------------------------------------------
def rule6() -> dict[str, int]:
    out = {}
    for f in console_sources():
        tree = _tree(f)
        if tree is None:
            continue
        n = sum(1 for node in ast.walk(tree) if (isinstance(node, ast.Import) and any(a.name.split(".")[0] == "httpx" for a in node.names))
                or (isinstance(node, ast.ImportFrom) and (node.module or "").split(".")[0] == "httpx"))
        if n:
            out[f.relative_to(ROOT).as_posix()] = n
    return out


def rule7() -> dict[str, int]:
    return {"drishti-console/core/plugins.py": 1} if (CONSOLE / "core" / "plugins.py").is_file() else {}


def known_readers() -> dict[str, int]:
    """Rule 8: the console files the detached console may read outside its folder (the test's own ``KNOWN_READERS``)."""
    text = (CONSOLE / "tests" / "test_detached_console_browser.py").read_text(encoding="utf-8")
    block = re.search(r"KNOWN_READERS = \{(.*?)\n\}", text, re.S).group(1)
    return {f"drishti-console/{m.group(1)}": 1 for m in re.finditer(r'^\s*"([^"]+\.py)":', block, re.M)}


def found() -> dict[str, dict[str, int]]:
    return {"R1": rule1(), "R2": rule2(), "R3": rule3(), "R4": rule4(), "R5": {"unpublished-server-paths": len(unpublished_paths())},
            "R6": rule6(), "R7": rule7(), "R8": known_readers()}


# -- the baseline ----------------------------------------------------------------------------------------------------------------------
def baseline() -> dict[str, dict[str, int]]:
    out: dict[str, dict[str, int]] = {r: {} for r in RULES}
    for line in BASELINE.read_text(encoding="utf-8").splitlines() if BASELINE.exists() else []:
        if line.strip() and not line.startswith("#"):
            rule, key, n = line.split()
            out[rule][key] = int(n)
    return out


def problems(now: dict[str, dict[str, int]], base: dict[str, dict[str, int]]) -> list[str]:
    bad = []
    for r in RULES:
        for key, n in sorted(now[r].items()):
            have = base[r].get(key)
            if have is None:
                bad.append(f"NEW {r} {key} {n}: a new reach (fix it; the baseline only shrinks)")
            elif n > have:
                bad.append(f"MORE {r} {key}: {n} now, baseline {have}")
        for key, have in sorted(base[r].items()):
            if now[r].get(key, 0) < have:
                bad.append(f"STALE {r} {key}: baseline {have}, now {now[r].get(key, 0)} (lower or delete the baseline line)")
    return bad


def render(now: dict[str, dict[str, int]]) -> str:
    head = "\n".join(Path(__file__).read_text(encoding="utf-8").splitlines()[:13]) + "\n"
    body = ["", "# Today's reach across the console boundary (guard CB1, tools/console_boundary.py). `<rule> <key> <count>`; the list only shrinks:",
            "# a NEW or higher line is fixed, never added here. R5 is one number (the server paths the console calls that API_REFERENCE.md does not list).",
            "# Permanent exceptions (launchers, image files, the artefact build, the test kit) are PERMANENT in tools/console_boundary.py, each with a reason."]
    for r in RULES:
        body.append("")
        body += [f"{r} {k} {v}" for k, v in sorted(now[r].items())]
    return head + "\n".join(body) + "\n"


if __name__ == "__main__":
    now = found()
    if "--write" in sys.argv:
        BASELINE.write_text(render(now), encoding="utf-8")
    for r in RULES:
        print(r, "keys", len(now[r]), "sum", sum(now[r].values()))
