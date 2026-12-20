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

"""One Java (owner, 2026-12-19, i12): Drishti runs on Java 25 only. No tracked file names Java 21 as something to build with, install or run:
no ``Java 21`` / ``JDK 21`` wording, no ``java-21`` or ``jdk-21`` path, no ``eclipse-temurin:21-jre`` image, no ``<release>21`` or ``[21,``
enforcer range, no CI ``java-version: '21'``, no ``JAVA21_HOME``.

Allowed: the history (CHANGELOG.md, RELEASE_NOTES.md); a dated measurement, written with the words ``measured on Java 21``; and the paths of
ALLOWED, each with its reason (the list only shrinks).

    python3 -m pytest -q tools/test_one_java.py
"""
from __future__ import annotations

import re
from pathlib import Path

import domain_boundary
import pytest

ROOT = Path(__file__).resolve().parent.parent

#: what names Java 21 (case-insensitive); ``aerospike-client-jdk21`` (a library's artefact name) is not matched
PATTERN = re.compile(r"java ?21\b|(?<![\w-])jdk[- ]?21\b|java-21\b|jdk-21|openjdk-21|openjdk@21|temurin[- :]?21\b|:21-jre|:21-jdk"
                     r"|<(?:maven\.compiler\.)?release>21<|<java\.version>21<|\[21,|java-version: '21'|javase-21|java21_home|java_home -v 21",
                     re.IGNORECASE)
#: the one marker of a dated measurement (BENCHMARK.md, the benchmark charts' captions, the planner's sources)
MEASURED = "measured on java 21"
#: path (glob) -> why it may name Java 21
ALLOWED = {
    "CHANGELOG.md": "history",
    "RELEASE_NOTES.md": "history",
    "docs/products/**": "the vendored Rachana documents of a released version: they move with the pin, written in the Rachana repository",
    "docs/admin/images/benchmark/*.svg": "charts of dated runs measured on Java 21 (tools/bench/charts.py draws them from the results)",
    "kernel/drishti-server/src/main/resources/capacity/**": "the planner offers Java 25 only; its calibration sources name the runs measured on Java 21 "
                                                            "(the same text as the capacity engine's planner.yaml)",
    "kernel/drishti-server/src/test/resources/capacity/**": "the planner's test vectors carry those source texts",
    "docs/architecture/Drishti-Sizing-Planner.xlsx": "the planner's workbook carries those source texts",
    "tools/docs/merge_log_N_I9E.txt": "history: the merge log quotes the dropped headings word for word",
    "tools/sizing_planner.py": "the workbook's notes name the Java 21 runs the calibration was measured on",
    "tools/test_one_java.py": "this guard",
    "tools/test_launch.py": "asserts that a Java 21 is refused in words",
}


def named(line: str) -> bool:
    """Whether the line names Java 21 outside a dated measurement."""
    return bool(PATTERN.search(line)) and MEASURED not in line.lower()


def allowed(path: str) -> bool:
    return any(Path(path).match(g) or (g.endswith("/**") and path.startswith(g[:-2])) for g in ALLOWED)


def offenders() -> list[str]:
    bad = []
    for p in domain_boundary._tracked():                    # the tracked files, read: a static test starts no process
        path = p.relative_to(ROOT).as_posix()
        if allowed(path) or not p.is_file():
            continue
        raw = p.read_bytes()
        if b"21" not in raw or b"\0" in raw[:8000]:         # nothing to find, or a binary file
            continue
        bad += [f"{path}:{n}:{line[:200]}" for n, line in enumerate(raw.decode("utf-8", "replace").splitlines(), 1) if "21" in line and named(line)]
    return bad


@pytest.mark.static
def test_no_file_names_java_21():
    bad = offenders()
    assert not bad, "Drishti runs on Java 25 only; these lines name Java 21 (a dated measurement says 'measured on Java 21'):\n" + "\n".join(bad)


@pytest.mark.static
@pytest.mark.parametrize("line", [
    "    <maven.compiler.release>21</maven.compiler.release>",                         # a pom
    "<configuration><rules><requireJavaVersion><version>[21,)</version>",           # the enforcer
    "ARG BASE_IMAGE=eclipse-temurin:21-jre",                                         # a Dockerfile
    "You need a **JDK 21** and Python 3.13.",                                        # a document
    "unzip the Temurin 21 ZIP to `C:\\jdk-21`",                                     # the Windows notes
    '        java = os.environ.get("JAVA_HOME", "/usr/lib/jvm/java-21-openjdk-amd64")',   # a tool default
    "        with: { distribution: temurin, java-version: '21' }",                   # CI
])
def test_a_planted_java_21_is_found(line):
    assert named(line), line


@pytest.mark.static
@pytest.mark.parametrize("line", [
    "| Aerospike Java client (`aerospike-client-jdk21`, `lake-aerospike`) | Apache-2.0 |",
    "One run, 2026-12-11, on the reference workstation (61 GB; measured on Java 21)",
    "ARG BASE_IMAGE=eclipse-temurin:25-jre",
    "Drishti runs on Java 25 (any vendor).",
])
def test_what_is_not_java_21(line):
    assert not named(line), line


@pytest.mark.static
def test_the_allowed_paths_exist():
    for g in ALLOWED:
        assert any(ROOT.glob(g)), f"{g} names nothing: take it off ALLOWED"


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
