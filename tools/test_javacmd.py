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

"""javacmd's failures (J-T1) and the one-way guard (J-T2): every "no Java / no install folder / no server jar" is ONE error base,
``javacmd.ResolveError``, in the one shape ``<what>: <why>. Fix: <fix>``, and no tool keeps a finder of its own beside javacmd."""
from __future__ import annotations

import re
import sys
from pathlib import Path

import pytest

TOOLS = Path(__file__).resolve().parent
for p in (str(TOOLS), str(TOOLS / "launch")):
    if p not in sys.path:
        sys.path.insert(0, p)

import javacmd  # noqa: E402

SHAPE = re.compile(r"^[^:]+: .+\. Fix: .+")


def test_j_t1_the_three_failures_are_one_resolve_error_in_the_fixed_shape(tmp_path):
    assert issubclass(javacmd.JavaError, javacmd.ResolveError)
    assert issubclass(javacmd.HomeError, javacmd.ResolveError)
    assert issubclass(javacmd.JarError, javacmd.ResolveError)
    assert issubclass(javacmd.ResolveError, RuntimeError)
    with pytest.raises(javacmd.ResolveError) as java:
        javacmd.find_java(None, None, {"PATH": str(tmp_path / "nothing")})
    with pytest.raises(javacmd.ResolveError) as jar:
        javacmd.server_jar(None, tmp_path)
    with pytest.raises(javacmd.ResolveError) as home:
        javacmd.find_home("relative/folder", {})
    for e in (java.value, jar.value, home.value):
        assert SHAPE.match(str(e)), str(e)


def test_j_t1_an_explicit_missing_jar_and_java_say_the_fix_too(tmp_path):
    with pytest.raises(javacmd.ResolveError) as jar:
        javacmd.server_jar(str(tmp_path / "nope.jar"))
    with pytest.raises(javacmd.ResolveError) as java:
        javacmd.find_java(str(tmp_path / "nope"), None, {})
    for e in (jar.value, java.value):
        assert SHAPE.match(str(e)), str(e)


def test_j_t2_no_finder_outside_javacmd():
    own = Path(javacmd.__file__).resolve()
    pat = re.compile(r"^\s*def (find_java|find_jar)\b", re.M)
    found = [f"{p.relative_to(TOOLS)}: {m.group(1)}" for p in sorted(TOOLS.rglob("*.py")) if p.resolve() != own
             and "node_modules" not in p.parts for m in pat.finditer(p.read_text(encoding="utf-8", errors="replace"))]
    assert not found, "a finder of its own beside javacmd (call javacmd.find_java / javacmd.server_jar): " + ", ".join(found)
