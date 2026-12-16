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
import types
from pathlib import Path

import pytest

TOOLS = Path(__file__).resolve().parent
for p in (str(TOOLS), str(TOOLS / "launch")):
    if p not in sys.path:
        sys.path.insert(0, p)

import javacmd  # noqa: E402

SHAPE = re.compile(r"^[^:]+: .+\. Fix: .+")


def test_j_t1_the_three_failures_are_one_resolve_error_in_the_fixed_shape(tmp_path, monkeypatch):
    monkeypatch.setattr(javacmd, "_SETTINGS_KEYS", {})   # G1: an earlier in-process settings file (drishti.java.home) must not decide this test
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


def test_j_t1_a_resolve_error_carries_what_why_and_fix_and_the_text_is_built_from_them(tmp_path):
    with pytest.raises(javacmd.ResolveError) as jar:
        javacmd.server_jar(None, tmp_path)
    e = jar.value
    assert (e.what, e.why, e.fix) != ("", "", "") and e.what and e.why and e.fix
    assert str(e) == f"{e.what}: {e.why.rstrip('.')}. Fix: {e.fix}"


def test_j_t1_required_false_returns_none_for_a_missing_jar_but_a_bad_home_still_raises(tmp_path, monkeypatch):
    assert javacmd.server_jar(None, tmp_path, required=False) is None
    monkeypatch.setattr(javacmd, "_SETTINGS_KEYS", {})
    monkeypatch.setenv("DRISHTI_HOME", "relative/folder")
    with pytest.raises(javacmd.HomeError):
        javacmd.server_jar(None, None, required=False)


def test_j_t3_doctor_prints_one_fix_not_two(tmp_path):
    import doctor
    def finder(_):
        return javacmd.server_jar(None, tmp_path)
    r = doctor.jar_check(finder)
    assert r["level"] == "fail"
    assert "Fix:" not in r["detail"], r["detail"]
    assert not r["detail"].startswith("the server jar:"), r["detail"]
    assert r["fix"]


def test_j_t3_the_loader_fallback_message_says_the_jar_error_in_words(tmp_path, monkeypatch):
    sys.path.insert(0, str(TOOLS / "lake"))
    import javaload
    monkeypatch.setattr(javacmd, "lib_dir", lambda home=None: tmp_path / "lib")
    text = javaload.looked_for(None)
    assert "no server jar in" in text and "Fix:" in text, text


def test_j_t3_the_designer_job_says_a_missing_jar_in_words_not_a_traceback(tmp_path, monkeypatch):
    sys.path.insert(0, str(TOOLS / "packgen"))
    import designer_job
    def no_jar(wd, st):
        javacmd.server_jar(None, tmp_path)
    monkeypatch.setattr(designer_job, "analyse", no_jar)
    wd = tmp_path / "job"
    wd.mkdir()
    assert designer_job.main(["analyse", str(wd)]) == 1
    import json
    d = json.loads((wd / "status.json").read_text(encoding="utf-8"))
    assert d["state"] == "failed" and "no server jar" in d["error"]
    assert not any("Traceback" in line for line in d["lines"])


def test_j_t4_the_java_binary_name_follows_the_platform_without_running_anything(monkeypatch):
    monkeypatch.setattr(javacmd, "os", types.SimpleNamespace(name="nt"))
    assert javacmd.java_binary("jdk").name == "java.exe"
    monkeypatch.setattr(javacmd, "os", types.SimpleNamespace(name="posix"))
    assert javacmd.java_binary("jdk").name == "java"


@pytest.mark.skipif(__import__("os").name != "nt", reason="NEED Windows: the real Windows path case, the owner's Windows run executes it")
def test_j_t4_windows_paths_a_relative_home_is_refused_and_java_exe_is_the_binary(tmp_path):
    jdk = tmp_path / "jdk"
    (jdk / "bin").mkdir(parents=True)
    (jdk / "bin" / "java.exe").write_bytes(b"")   # a name only: no binary is ever run
    assert javacmd.java_binary(jdk) == jdk / "bin" / "java.exe"
    with pytest.raises(javacmd.ResolveError) as home:
        javacmd.find_home("relative\\folder", {})
    assert SHAPE.match(str(home.value))


def test_j_t5_the_command_line_temp_folder_is_under_the_configured_base_never_the_system_tmp(tmp_path):
    import tempfile
    # resolution order: explicit DRISHTI_TMP_DIR, else <data dir>/tmp/cli
    assert javacmd.cli_base(tmp_path, {"DRISHTI_TMP_DIR": str(tmp_path / "t")}) == (tmp_path / "t").resolve()
    assert javacmd.cli_base(tmp_path, {"DRISHTI_DATA_DIR": str(tmp_path / "d")}) == (tmp_path / "d" / "tmp" / "cli").resolve()
    env = {"DRISHTI_DATA_DIR": str(tmp_path / "d")}
    with javacmd.cli_tmp(env) as folder:
        assert (tmp_path / "d" / "tmp" / "cli").resolve() in folder.resolve().parents and folder.is_dir()
        cmd = javacmd.java_cmd("java", ["-jar", "s.jar"], tmp=folder, env=env)
        assert cmd[1] == javacmd.FLAG + str(folder)
    assert not folder.exists()
    with javacmd.cli_tmp({"DRISHTI_TMP_DIR": str(tmp_path / "given")}) as folder:
        assert folder == (tmp_path / "given").resolve() and folder.is_dir()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
