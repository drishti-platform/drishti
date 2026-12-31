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
"""The drill's parts, as data (the i9b drill design; docs/architecture/TEST_HARNESS.md, "Parts and admission").

A part is a set of tests that needs the same servers: N no server, E-pristine the page walk and the snapshots (shipped content only),
E the clients of S1 (the auth server), P the pairs of S1 and S2 (in-tree), V S2 restarted as var-all, O own servers in the three own slots,
L lake writers (tiny lakes of their own), X the server-wide changers run one at a time on S1 at the end, T the timing tests alone, plus the
gate (G: quick file checks, the docs console tests, the Java rule tests) and C (the Testcontainers classes). A part of more than one test
kind is one part per kind (``E-console``, ``E-java``): each is one job the drill admits.

Membership is DERIVED, never listed here: from the tests' own marks (``static``, ``serial``, ``pristine``, the Java tag ``timing``), the
ratchets (drishti-console/tests/own-browser-servers.txt, tools/test_own_tool_servers.py OWN, testing/drishti-it/.../own-test-servers.txt,
tools/drillkit/lake-writers.txt) and the profile a test asks for (``lane_stack(profile=...)``, ``PackagedServer.shared(Profile...)``).
The guard (test_drill_parts.py) fails a test unit (a console or tools file, a Java class; a file whose tests split by mark counts once per
segment) that is in no part or in two.

  drill_parts.py table                       every part: kind, from-lane, servers, workers, threads, GB, windows, members, selector
  drill_parts.py members PART [--json]       the part's units (files, folders or Java classes), one a line
  drill_parts.py marks PART                  the pytest -m expression of a console part
  drill_parts.py java-runs PART              a Java part's Maven runs: one line each, "<-pl value>\t<-Dtest list or ->\t<excludes or ->"
  drill_parts.py gate-console                the console files the gate runs whole (the docs and help tests)
  drill_parts.py field PART FIELD            one field of a part with its overrides (kind, lane, workers, threads, gb, budget, priority,
                                             nice, servers, filler)
  drill_parts.py nonempty PART...            the parts given that have members (a job always runs)
  drill_parts.py modules                     the Maven reactor's modules (the Java parts copy their target/ from the gate's build)
  drill_parts.py check                       the guard: exit 1 naming each unit in no part or in two
  drill_parts.py pins write|check --file F   HEAD, the server jar's digest and the shared lake's hash, written at the gate and
                                             re-checked at every part's start (exit 1 naming what changed)

Standard library only.
"""
from __future__ import annotations

import argparse
import ast
import fnmatch
import hashlib
import json
import os
import re
import subprocess
import sys
from dataclasses import dataclass, field, replace
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
HERE = Path(__file__).resolve().parent
CONSOLE_TESTS = "drishti-console/tests"
MODULES_IT = "testing/drishti-modules-it"
RULES_IT = "testing/drishti-it"
#: the gate's console tests (no browser, no server), run whole by the gate: tools/drill.sh reads them from here (gate-console)
GATE_CONSOLE = ("test_docs_*.py", "test_help.py", "test_help_links.py", "test_help_configuration.py", "test_help_developer.py", "test_tools_guide.py")
#: the Java rule classes outside testing/drishti-it the gate's build runs (tools/drill.sh gate_java)
GATE_JAVA = ("TokenScopeGuardTest", "ArrowAnswersTest", "TestPathsGuardTest", "LakePathsGuardTest", "LaunchRootsTest")
ANYWHERE = "drishti-console/tests/test_release_from_other_folder.py"
#: outside tools/: the AWS connectors' tool scripts (their own uv environments; N-tools runs them)
TOOLS_EXTRA = ("deploy/aws/s3-tables", "deploy/aws/delta-s3")
OWN_CONSOLE = "drishti-console/tests/own-browser-servers.txt"
OWN_TOOLS = "tools/test_own_tool_servers.py"
OWN_JAVA = "testing/drishti-it/src/test/resources/own-test-servers.txt"
LAKE_WRITERS = "tools/drillkit/lake-writers.txt"

STATIC_ANY = re.compile(r"^\s*(?:@pytest\.mark\.static\b|pytestmark\s*=.*\bpytest\.mark\.static\b)", re.MULTILINE)
STATIC_MODULE = re.compile(r"^pytestmark\s*=.*\bpytest\.mark\.static\b", re.MULTILINE)
SERIAL_ANY = re.compile(r"^\s*(?:@pytest\.mark\.serial\b|pytestmark\s*=.*\bpytest\.mark\.serial\b)", re.MULTILINE)
SERIAL_MODULE = re.compile(r"^pytestmark\s*=.*\bpytest\.mark\.serial\b", re.MULTILINE)
PRISTINE_MARK = re.compile(r"^\s*(?:@pytest\.mark\.pristine\b|pytestmark\s*=.*\bpytest\.mark\.pristine\b)", re.MULTILINE)
PRISTINE_IMPORT = re.compile(r"^\s*(?:from\s+(?:snapshot_pages|snapshots)\s+import|import\s+(?:snapshot_pages|snapshots)\b|"
                             r"from\s+page_walk\s+import\s[^\n]*\bsitemap_addresses\b)", re.MULTILINE)
PROFILE = re.compile(r"""lane_stack\([^)]*profile\s*=\s*["']([a-z-]+)["']""")
JAVA_TIMING = re.compile(r"""@(?:org\.junit\.jupiter\.api\.)?Tag\(\s*(?:value\s*=\s*)?"timing"\s*\)""")
JAVA_PROFILE = re.compile(r"\bProfile\.(OPEN|IN_TREE|AUTH|VAR_ALL)\b")
JAVA_CLASS = re.compile(r"^\s*(?:public\s+|final\s+|abstract\s+)*(?:class|record|interface|enum)\s+\w+", re.MULTILINE)


# ---- the parts ----------------------------------------------------------------------------------------------------------------

@dataclass(frozen=True)
class Part:
    """One part of the drill: the tests of one kind that need the same servers, admitted as one job.

    ``lane`` is the from-lane (tools/drillkit/drill_lanes.py LANES): the lane whose LANE_RULES reach the part (--fix, --affected) and whose
    log names it. ``servers``: S1 (auth, 8g), S2 (in-tree, then var-all, 4g), own (the three own slots). ``threads`` and ``gb`` are what the
    part's own processes take at its width (``workers``: pytest workers or Java forks), beside the servers, which drill_plan.py counts
    once per window. ``windows``: the windows of the plan it runs in. ``priority``: 0 first. A ``filler`` starts only in room no waiting
    E/P/O part needs; an ``exclusive`` part runs alone. ``after``: the parts that must have ended before it starts."""
    name: str
    letter: str
    kind: str                 # console | tools | java | job
    lane: str
    servers: tuple[str, ...]
    selector: str
    workers: int
    threads: float
    gb: float
    windows: tuple[str, ...]
    priority: int
    budget: int
    filler: bool = False
    exclusive: bool = False
    after: tuple[str, ...] = ()
    marks: str = ""
    admitted: bool = True      # False: run by the gate, never admitted


WINDOWS = ("G", "W1", "W2", "W3", "W4")
_S1_CLIENTS = ("E-pristine", "E-console", "E-java", "P-console", "P-java")
_ALL_BUT_T = ("N-console", "N-tools", "N-java-1", "N-java-2", "E-pristine", "E-console", "E-java", "P-console", "P-java", "V-console", "O-console", "O-tools",
              "O-java", "O-anywhere", "O-dropin", "L-tools", "X-console", "C-containers")

PARTS: tuple[Part, ...] = (
    Part("G", "G", "gate", "gate", (), "marked static; the docs and help console files; testing/drishti-it and the rule classes the gate's build runs",
         0, 0, 0, ("G",), 0, 420, admitted=False),
    Part("E-pristine", "E-pristine", "console", "browser", ("S1",),
         "mark pristine, or imports snapshot_pages / snapshots or the walk (page_walk.sitemap_addresses): shipped content only, first",
         4, 4, 4, ("W1",), 0, 600, marks="not serial and not static"),
    Part("P-console", "P", "console", "browser", ("S1", "S2"), "lane_stack(profile=\"in-tree\"): asks S1 and S2 in one test",
         2, 2, 2, ("W1", "W2"), 1, 1500, after=("E-pristine",), marks="not serial and not static"),
    Part("P-java", "P", "java", "java-it", ("S1", "S2"), "testing/drishti-modules-it classes on PackagedServer.shared(Profile.IN_TREE) (with or without OPEN)",
         2, 2, 2, ("W1", "W2"), 1, 1800, after=("E-pristine",)),
    Part("O-console", "O", "console", "browser", ("own",), "drishti-console/tests/own-browser-servers.txt (own, and not yet converted)",
         3, 1.5, 1.5, ("W1", "W2", "W3"), 1, 2400, marks="not static"),
    Part("O-java", "O", "java", "java-it", ("own",), "testing/drishti-it/.../own-test-servers.txt (every reason but timing)",
         1, 1, 1, ("W1", "W2"), 1, 1800),
    # N-java in two shards (release process R7: one part took 2245 s against its 1500): a class's shard follows its simple name alone (n_java_shard),
    # so it never moves when others come or go and namesakes in two modules share one; the second shard's window is W3, where the plan has room
    Part("N-java-1", "N", "java", "java-core", (), "N-java, shard 1 (n_java_shard): every Java class outside the gate's, the timing tag and Testcontainers; modules-it classes with no server",
         2, 2, 2, ("W1",), 2, 1200),
    Part("N-java-2", "N", "java", "java-core", (), "N-java, shard 2 (n_java_shard): the same selector, the other half of the class names",
         2, 2, 2, ("W3",), 2, 1200),
    Part("E-console", "E", "console", "browser", ("S1",), "every other browser file (drill_plan.classify): lane_stack(profile=\"auth\"), var_server(shared), the default server",
         5, 5, 5, ("W2",), 0, 1800, after=("E-pristine",), marks="not serial and not static"),
    Part("E-java", "E", "java", "java-it", ("S1",), "testing/drishti-modules-it classes on PackagedServer.shared(Profile.OPEN) only",
         1, 1, 1, ("W2",), 1, 1200, after=("E-pristine",)),
    Part("N-console", "N", "console", "other", (), "every console file that drives no browser and starts nothing on the scratch ports",
         4, 4, 3, ("W2",), 5, 900, filler=True, marks="not static"),
    Part("N-tools", "N", "tools", "tools-a", (), "every tools test not own, not a lake writer, not static; the compute SDK and deploy/aws scripts",
         3, 3, 3, ("W2",), 5, 1200, filler=True),
    Part("L-tools", "L", "tools", "tools-b", (), "tools/drillkit/lake-writers.txt: a tiny lake of its own at one CPU (TEST_HARNESS 3.35)",
         2, 2, 3, ("W2",), 5, 1200, filler=True),
    Part("O-tools", "O", "tools", "tools-b", ("own",), "tools/test_own_tool_servers.py OWN",
         1, 0.5, 1, ("W2",), 5, 900, filler=True),
    Part("C-containers", "C", "job", "containers", (), "the images' smoke test; the Testcontainers classes (org.testcontainers) when the diff needs them",
         2, 2, 3, ("W2", "W3"), 6, 2400, filler=True),
    Part("O-anywhere", "O", "job", "anywhere", ("own",), "drishti-console/tests/test_release_from_other_folder.py (the release from another folder)",
         1, 2, 2.5, ("W3",), 2, 1200, after=("E-pristine",)),
    Part("O-dropin", "O", "job", "dropin", ("own",), "tools/drillkit/dropin.py (no pytest members)",
         1, 1.5, 2, ("W3",), 2, 900, after=("E-pristine",)),
    Part("X-console", "X", "console", "browser", ("S1",), "tests marked serial in the S1 parts' files: one at a time on S1 after every S1 client",
         1, 1, 1, ("W3",), 0, 600, after=_S1_CLIENTS, marks="serial and not static"),
    Part("V-console", "V", "console", "browser", ("S2",), "lane_stack(profile=\"var-all\"): S2 restarted as var-all after every in-tree pair",
         2, 2, 2, ("W3",), 0, 900, after=("P-console", "P-java"), marks="not static"),
    Part("T-java", "T", "java", "java-core", (), "the Java tag timing (class or method): alone, the servers stopped",
         1, 4, 4, ("W4",), 0, 900, exclusive=True, after=_ALL_BUT_T),
)
BY_NAME = {p.name: p for p in PARTS}
#: a name that selects every shard of a part (tools/drill.sh --parts N-java, drill_lanes.select_parts)
SHARDS = {"N-java": ("N-java-1", "N-java-2")}


def n_java_shard(stem: str) -> str:
    """The N-java shard of a Java test class, by its simple name alone: stable while other classes come and go, and one shard for namesakes (the
    shards keep each other out by simple name, surefire's excludes file)."""
    return SHARDS["N-java"][int(hashlib.sha256(stem.encode("utf-8")).hexdigest(), 16) % len(SHARDS["N-java"])]
LETTERS = ("N", "E-pristine", "E", "P", "V", "O", "L", "X", "T")


def part(name: str) -> Part:
    """The part ``name`` with its overrides: DRILL_PART_<NAME>_WORKERS, _THREADS, _GB (upper case, - as _). Workers scale threads and GB.
    DRILL_BROWSER_WORKERS caps the workers of every browser-lane part (the parts' own widths are kept below it)."""
    p = BY_NAME[name]
    env = "DRILL_PART_" + name.upper().replace("-", "_")
    w = os.environ.get(env + "_WORKERS", "")
    cap = os.environ.get("DRILL_BROWSER_WORKERS", "")      # the owner's ceiling on every browser part's workers (an explicit DRILL_PART_<NAME>_WORKERS wins)
    if not (w.isdigit() and int(w) > 0) and p.lane == "browser" and cap.isdigit() and 0 < int(cap) < p.workers:
        w = cap
    if w.isdigit() and int(w) > 0 and p.workers:
        k = int(w) / p.workers
        p = replace(p, workers=int(w), threads=round(p.threads * k, 2), gb=round(p.gb * k, 2))
    for f in ("threads", "gb"):
        v = os.environ.get(f"{env}_{f.upper()}", "")
        try:
            p = replace(p, **{f: float(v)}) if v else p
        except ValueError:
            pass
    return p


def parts() -> list[Part]:
    return [part(p.name) for p in PARTS]


# ---- the units and their segments ---------------------------------------------------------------------------------------------

@dataclass
class Unit:
    """A test file, folder or Java class, split by mark into segments (``main``, ``static``, ``serial``, ``timing``): each segment is in one part."""
    path: str
    kind: str
    segments: dict[str, str] = field(default_factory=dict)    # segment -> part


def _read(p: Path) -> str:
    try:
        return p.read_text(encoding="utf-8", errors="replace")
    except OSError:
        return ""


def ratchet_lines(path: Path) -> dict[str, str]:
    """{entry: reason} of a ratchet text file: one entry a line (the first word, the rest its reason); '#' comments, 'ceiling:' skipped."""
    out = {}
    for raw in _read(path).splitlines():
        t = raw.strip()
        if not t or t.startswith("#") or t.startswith("ceiling:"):
            continue
        head, _, rest = t.partition(" ")
        out[head] = rest.strip()
    return out


def own_tools(root: Path = ROOT) -> dict[str, str]:
    """tools/test_own_tool_servers.py OWN, read from its source (an AST literal: the guard's table, without importing pytest)."""
    try:
        tree = ast.parse(_read(root / OWN_TOOLS))
    except SyntaxError:
        return {}
    for node in tree.body:
        if isinstance(node, ast.Assign) and any(isinstance(t, ast.Name) and t.id == "OWN" for t in node.targets):
            try:
                return {str(k): str(v) for k, v in ast.literal_eval(node.value).items()}
            except ValueError:
                return {}
    return {}


def console_units(root: Path = ROOT) -> list[Unit]:
    """Every console test file with its segments' parts (see the module's text)."""
    sys.path.insert(0, str(HERE))
    import drill_plan
    tests = root / CONSOLE_TESTS
    browser = drill_plan.classify(tests)
    own = ratchet_lines(root / OWN_CONSOLE)
    out = []
    for p in sorted(tests.glob("test_*.py")):
        rel = f"{CONSOLE_TESTS}/{p.name}"
        text = _read(p)
        u = Unit(rel, "console")
        if any(fnmatch.fnmatch(p.name, g) for g in GATE_CONSOLE):
            u.segments["main"] = "G"
            out.append(u)
            continue
        if STATIC_MODULE.search(text):
            u.segments["static"] = "G"
            out.append(u)
            continue
        if STATIC_ANY.search(text):
            u.segments["static"] = "G"
        profiles = set(PROFILE.findall(text))
        if rel == ANYWHERE:
            main = "O-anywhere"
        elif p.name in own:
            main = "O-console"
        elif PRISTINE_MARK.search(text) or PRISTINE_IMPORT.search(text):
            main = "E-pristine"
        elif "var-all" in profiles:
            main = "V-console"
        elif "in-tree" in profiles:
            main = "P-console"
        elif browser.get(p.name):
            main = "E-console"
        else:
            main = "N-console"
        if not SERIAL_MODULE.search(text):
            u.segments["main"] = main
        if SERIAL_ANY.search(text):
            u.segments["serial"] = "X-console" if main in ("E-pristine", "E-console", "P-console") else main
        out.append(u)
    return out


def tools_units(root: Path = ROOT) -> list[Unit]:
    """Every tools test file and tests folder (the units tools/drill.sh's tools parts run), and the TOOLS_EXTRA folders."""
    skip = {".venv", "cache", "node_modules"}   # IGNORE pattern: a user's own environment in the tree is never scanned
    tools = root / "tools"
    files = sorted(p for p in tools.rglob("test_*.py")
                   if not skip & set(p.relative_to(tools).parts[:-1]) and "tests" not in p.relative_to(tools).parts[:-1])
    files += sorted(root.glob("modules/*/tools/test_*.py"))   # a module's own command-line tools (modules/<module>/tools): N-tools, like any tools test
    folders = sorted(p for p in tools.rglob("tests") if p.is_dir() and not skip & set(p.relative_to(tools).parts))
    own = own_tools(root)
    lake = ratchet_lines(root / LAKE_WRITERS)
    out = []
    for p in files:
        rel = p.relative_to(root).as_posix()
        u = Unit(rel, "tools")
        if STATIC_MODULE.search(_read(p)):
            u.segments["static"] = "G"
        elif tools in p.parents and p.relative_to(tools).as_posix() in own:
            u.segments["main"] = "O-tools"
        elif rel in lake:
            u.segments["main"] = "L-tools"
        else:
            u.segments["main"] = "N-tools"
        out.append(u)
    for p in folders:
        rel = p.relative_to(root).as_posix()
        out.append(Unit(rel, "tools", {"main": "L-tools" if rel in lake else "N-tools"}))
    for rel in TOOLS_EXTRA:
        if (root / rel).is_dir():
            out.append(Unit(rel, "tools", {"main": "N-tools"}))
    return out


def reactor_modules(root: Path = ROOT, pom: str = "pom.xml") -> list[str]:
    """The Maven reactor's modules (folders, repository-relative), read from the poms' <module> entries, depth first."""
    out = []
    base = (root / pom).parent
    for m in re.findall(r"<module>\s*([^<\s]+)\s*</module>", _read(root / pom)):
        rel = (base / m).relative_to(root).as_posix() if (base / m).exists() else None
        if rel and rel not in out:
            out.append(rel)
            out += [x for x in reactor_modules(root, f"{rel}/pom.xml") if x not in out]
    return out


def _java_profiles(root: Path) -> dict[str, set[str]]:
    """{simple name: the lane-server profiles it asks for}, through the helpers of testing/drishti-modules-it it names (to a fixed point)."""
    src = root / MODULES_IT / "src/test/java"
    text = {p.stem: _read(p) for p in src.rglob("*.java")}
    own = {n: set(JAVA_PROFILE.findall(t)) for n, t in text.items()}
    own["PackagedServer"] = set()              # the fixture defines every profile; a class that names it asks for none by that
    helpers = {n for n in text if not n.endswith(("Test", "Tests"))}
    names = {n: {h for h in helpers if h != n and re.search(rf"\b{h}\b", t)} for n, t in text.items()}
    got = {n: set(s) for n, s in own.items()}
    changed = True
    while changed:
        changed = False
        for n, deps in names.items():
            add = set().union(*(got[d] for d in deps)) - got[n] if deps else set()
            if add:
                got[n] |= add
                changed = True
    return got


def java_units(root: Path = ROOT) -> list[Unit]:
    """Every Java test class of the reactor (``*Test.java``, ``*Tests.java`` under ``src/test/java``) with its segments' parts."""
    own = {Path(k).stem: v for k, v in ratchet_lines(root / OWN_JAVA).items()}
    profiles = _java_profiles(root) if (root / MODULES_IT).is_dir() else {}
    out = []
    for mod in reactor_modules(root):
        src = root / mod / "src/test/java"
        for p in sorted(src.rglob("*.java")) if src.is_dir() else []:
            if not p.stem.endswith(("Test", "Tests")):
                continue
            text = _read(p)
            u = Unit(p.relative_to(root).as_posix(), "java")
            first = JAVA_CLASS.search(text)
            timing = [m.start() for m in JAVA_TIMING.finditer(text)]
            class_level = bool(timing and first and min(timing) < first.start())
            if timing:
                u.segments["timing"] = "T-java"
            if not class_level:
                if mod == RULES_IT or p.stem in GATE_JAVA:
                    main = "G"
                elif "org.testcontainers" in text:
                    main = "C-containers"
                elif mod == MODULES_IT:
                    asks = profiles.get(p.stem, set())
                    if p.stem in own and not own[p.stem].startswith("timing"):
                        main = "O-java"
                    elif "IN_TREE" in asks:
                        main = "P-java"
                    elif asks:
                        main = "E-java"
                    else:
                        main = n_java_shard(p.stem)
                else:
                    main = n_java_shard(p.stem)
                u.segments["main"] = main
            out.append(u)
    return out


def all_units(root: Path = ROOT) -> list[Unit]:
    return console_units(root) + tools_units(root) + java_units(root)


def members(name: str, units: list[Unit] | None = None, root: Path = ROOT) -> list[str]:
    """The units with a segment in part ``name``, in order."""
    units = all_units(root) if units is None else units
    return [u.path for u in units if name in u.segments.values()]


def universe(root: Path = ROOT) -> list[str]:
    """Every test source the repository tracks, found independently of the units: ``test_*.py`` anywhere, and ``*Test.java`` /
    ``*Tests.java`` under a ``src/test/java`` (an archetype's template under ``src/main/resources`` is no test)."""
    files = subprocess.run(["git", "ls-files"], cwd=root, capture_output=True, text=True, check=False).stdout.split("\n")
    return [f for f in files if "/src/main/resources/" not in f and (
        (f.endswith(".py") and f.rsplit("/", 1)[-1].startswith("test_")) or (f.endswith(("Test.java", "Tests.java")) and "/src/test/java/" in f))]


def coverage(units: list[Unit], tracked: list[str]) -> list[str]:
    """Each tracked test source in exactly one unit (the unit itself, or a folder unit holding it): one line per source in none or in two."""
    folders = sorted((u.path for u in units if not u.path.endswith((".py", ".java"))), key=len)
    files = {u.path for u in units}
    out = []
    for f in tracked:
        hits = ([f] if f in files else []) + [d for d in folders if f.startswith(d + "/")]
        if len(hits) != 1:
            out.append(f"{f}: in {'no part' if not hits else 'two units: ' + ', '.join(hits)}")
    return out


def problems(units: list[Unit], root: Path = ROOT, tracked: list[str] | None = None) -> list[str]:
    """The guard: a tracked test source in no unit or in two (:func:`coverage`); a unit with no segment, a segment in no part or in an
    unknown one; ratchet entries that name no test. A unit is in two parts only by two segments (one test is never in two)."""
    out = coverage(units, universe(root) if tracked is None else tracked)
    for u in units:
        if not u.segments:
            out.append(f"{u.path}: in no part (no segment)")
        for seg, name in u.segments.items():
            if name not in BY_NAME:
                out.append(f"{u.path} [{seg}]: in no part ({name!r} is not a part)")
    paths = {u.path for u in units}
    for rel in ratchet_lines(root / LAKE_WRITERS):
        if rel not in paths:
            out.append(f"{LAKE_WRITERS}: {rel} names no tools test (stale)")
    return out


def part_of(units: list[Unit]) -> dict[tuple[str, str], list[str]]:
    """{(unit, segment): [parts]}: the guard's count (exactly one each)."""
    return {(u.path, s): [n] for u in units for s, n in u.segments.items()}


# ---- the Java runs -------------------------------------------------------------------------------------------------------------

def java_runs(name: str, units: list[Unit] | None = None, root: Path = ROOT) -> list[tuple[str, str, str]]:
    """A Java part's Maven runs: (-pl, -Dtest list or "-", excluded classes or "-"). An N-java shard: the reactor less the two IT modules, less the
    gate's rule classes, the Testcontainers classes and the other shard's classes; then its own modules-it classes. T-java: the timing execution, the reactor less modules-it,
    then modules-it's own. The modules-it parts: their classes in modules-it (-am, -Ddrishti.only-modules-it)."""
    units = all_units(root) if units is None else units
    java = [u for u in units if u.kind == "java"]
    stem = lambda u: Path(u.path).stem   # noqa: E731
    in_it = lambda u: u.path.startswith(MODULES_IT + "/")   # noqa: E731
    if name in SHARDS["N-java"]:
        outside = [u for u in java if not in_it(u) and not u.path.startswith(RULES_IT + "/")]
        excl = sorted({stem(u) for u in outside if u.segments.get("main") in ("G", "C-containers") or u.segments.get("main") in SHARDS["N-java"] and u.segments["main"] != name})
        runs = [(f"!{MODULES_IT},!{RULES_IT}", "-", ",".join(excl) or "-")]
        it = sorted(stem(u) for u in java if in_it(u) and u.segments.get("main") == name)
        if it:
            runs.append((MODULES_IT, ",".join(it), "-"))
        return runs
    if name == "T-java":
        runs = []
        if any(not in_it(u) and "timing" in u.segments for u in java):
            runs.append((f"!{MODULES_IT}", "-", "-"))
        it = sorted(stem(u) for u in java if in_it(u) and "timing" in u.segments)
        if it:
            runs.append((MODULES_IT, ",".join(it), "-"))
        return runs
    classes = sorted(stem(u) for u in java if u.segments.get("main") == name)
    return [(MODULES_IT, ",".join(classes), "-")] if classes else []


# ---- pins: what a part runs against ------------------------------------------------------------------------------------------

def pins(root: Path = ROOT) -> dict[str, str]:
    """HEAD, the exec jar's SHA-256 (lib/drishti-server-*-exec.jar) and the shared lake's hash (tools/drillkit/lake_cache.py)."""
    head = subprocess.run(["git", "rev-parse", "HEAD"], cwd=root, capture_output=True, text=True, check=False).stdout.strip()
    jars = sorted((root / "lib").glob("drishti-server-*-exec.jar"))
    digest = ""
    if jars:
        h = hashlib.sha256()
        with open(jars[0], "rb") as fh:
            for block in iter(lambda: fh.read(1 << 20), b""):
                h.update(block)
        digest = h.hexdigest()
    sys.path.insert(0, str(HERE))
    import lake_cache
    try:
        lake = lake_cache.source_hash(root)
    except (subprocess.CalledProcessError, OSError):
        lake = ""
    return {"head": head, "jar": digest, "lake": lake}


def pin_changes(before: dict, now: dict) -> list[str]:
    return [f"{k} {before.get(k, '')[:12]} -> {now.get(k, '')[:12]}" for k in ("head", "jar", "lake") if before.get(k) != now.get(k)]


# ---- the command line ----------------------------------------------------------------------------------------------------------

def table(units: list[Unit]) -> list[str]:
    rows = [f"{'part':<13}{'kind':<8}{'lane':<11}{'servers':<9}{'w':>3}{'thr':>6}{'GB':>6}  {'windows':<10}{'pri':>3} {'flags':<10}{'members':>8}  selector"]
    for p in parts():
        n = len(members(p.name, units)) if p.kind != "job" or p.name in ("O-anywhere", "C-containers") else 0
        flags = ",".join(f for f, on in (("filler", p.filler), ("alone", p.exclusive), ("gate", not p.admitted)) if on) or "-"
        rows.append(f"{p.name:<13}{p.kind:<8}{p.lane:<11}{'+'.join(p.servers) or '-':<9}{p.workers:>3}{p.threads:>6g}{p.gb:>6g}  "
                    f"{','.join(p.windows):<10}{p.priority:>3} {flags:<10}{n:>8}  {p.selector}")
    return rows


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(prog="drill_parts.py", description=__doc__.split("\n", 1)[0])
    sub = ap.add_subparsers(dest="cmd", required=True)
    sub.add_parser("table")
    s = sub.add_parser("members")
    s.add_argument("part")
    s.add_argument("--json", action="store_true")
    s = sub.add_parser("marks")
    s.add_argument("part")
    s = sub.add_parser("java-runs")
    s.add_argument("part")
    sub.add_parser("gate-console")
    s = sub.add_parser("field")
    s.add_argument("part")
    s.add_argument("field", choices=("kind", "lane", "workers", "threads", "gb", "budget", "priority", "nice", "servers", "filler"))
    s = sub.add_parser("nonempty")
    s.add_argument("parts", nargs="*")
    sub.add_parser("modules")
    sub.add_parser("check")
    s = sub.add_parser("pins")
    s.add_argument("action", choices=("write", "check"))
    s.add_argument("--file", required=True)
    a = ap.parse_args(argv)
    if a.cmd in ("members", "marks", "java-runs", "field") and a.part not in BY_NAME:
        print(f"drill_parts: no part {a.part} (parts: {', '.join(BY_NAME)})", file=sys.stderr)
        return 2
    if a.cmd == "table":
        print("\n".join(table(all_units())))
    elif a.cmd == "members":
        got = members(a.part)
        print(json.dumps(got) if a.json else "\n".join(got))
    elif a.cmd == "marks":
        print(BY_NAME[a.part].marks)
    elif a.cmd == "java-runs":
        for pl, tests, excl in java_runs(a.part):
            print(f"{pl}\t{tests}\t{excl}")
    elif a.cmd == "field":
        p = part(a.part)
        if a.field == "nice":   # the part's priority on the machine: the Java parts 10 (their forks inherit it), fillers 5, the rest 0
            print(10 if p.kind == "java" else 5 if p.filler else 0)
        elif a.field == "servers":
            print(" ".join(p.servers))
        else:
            print(getattr(p, a.field))
    elif a.cmd == "nonempty":   # the parts given that have members (a job always runs), in their order
        units = all_units()
        print("\n".join(n for n in a.parts if n in BY_NAME and (BY_NAME[n].kind == "job" or members(n, units))))
    elif a.cmd == "modules":
        print("\n".join(reactor_modules()))
    elif a.cmd == "gate-console":
        for g in GATE_CONSOLE:
            for p in sorted((ROOT / CONSOLE_TESTS).glob(g)):
                print(f"{CONSOLE_TESTS}/{p.name}")
    elif a.cmd == "check":
        bad = problems(all_units())
        for b in bad:
            print(f"drill_parts: {b}", file=sys.stderr)
        return 1 if bad else 0
    elif a.cmd == "pins":
        f = Path(a.file)
        if a.action == "write":
            f.parent.mkdir(parents=True, exist_ok=True)
            f.write_text(json.dumps(pins()) + "\n", encoding="utf-8")
            return 0
        try:
            before = json.loads(f.read_text(encoding="utf-8"))
        except (OSError, ValueError):
            print(f"drill_parts: no pins at {f} (the gate writes them)", file=sys.stderr)
            return 1
        changed = pin_changes(before, pins())
        if changed:
            print("drill_parts: changed since the gate: " + "; ".join(changed), file=sys.stderr)
            return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
