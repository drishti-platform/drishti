"""drishti_sdk.run.java with fake JDK folders (shell scripts answering -XshowSettings); nothing starts a real JVM."""
from __future__ import annotations

import os
import stat
from pathlib import Path

import pytest

from drishti_sdk import _where
from drishti_sdk.run import java


@pytest.fixture(autouse=True)
def _clean(monkeypatch, tmp_path):
    for v in ("DRISHTI_JAVA_HOME", "JAVA_HOME", "DRISHTI_ENVS", "DRISHTI_TMP_DIR", "DRISHTI_DATA_DIR", "DRISHTI_JVM_DEFAULT_HEAP"):
        monkeypatch.delenv(v, raising=False)
    monkeypatch.setenv("PATH", str(tmp_path / "emptybin"))
    java._VERSIONS.clear()
    _where.register(tmp_path / "fw")
    (tmp_path / "fw").mkdir()
    yield
    _where.register(Path.cwd())


def jdk(root: Path, feature: int) -> Path:
    b = root / "bin"
    b.mkdir(parents=True)
    f = b / "java"
    f.write_text(f"#!/bin/sh\necho '    java.specification.version = {feature}' >&2\n")
    f.chmod(f.stat().st_mode | stat.S_IXUSR)
    return root


pytestmark = pytest.mark.skipif(os.name == "nt", reason="fake JDKs are shell scripts")


def test_locate_order(tmp_path, monkeypatch):
    a, b, c = (jdk(tmp_path / n, 21) for n in "abc")
    assert java.locate()[0] is None
    monkeypatch.setenv("JAVA_HOME", str(a))
    assert java.locate()[0] == str(a / "bin" / "java")
    monkeypatch.setenv("DRISHTI_JAVA_HOME", str(b))
    assert java.locate()[0] == str(b / "bin" / "java")
    assert java.locate(java_home=str(c))[0] == str(c / "bin" / "java")
    assert java.locate(str(a))[1] == f"--java {a}"


def test_named_place_without_java_is_refused(tmp_path):
    (tmp_path / "empty").mkdir()
    with pytest.raises(java.JavaError, match="has no bin"):
        java.locate(java_home=str(tmp_path / "empty"))
    with pytest.raises(java.JavaError, match="no such file"):
        java.locate(str(tmp_path / "nope.sh"))


def test_find_and_describe_versions(tmp_path):
    old, new = jdk(tmp_path / "old", 17), jdk(tmp_path / "new", 25)
    with pytest.raises(java.JavaError, match="Java 17"):
        java.find(java_home=str(old))
    assert java.find(java_home=str(new)).endswith("java")
    assert java.describe(java_home=str(old))["ok"] is False and java.describe(java_home=str(new))["version"] == 25
    assert java.find(required=False) is None
    with pytest.raises(java.JavaError, match="no Java found"):
        java.find()
    assert java.home_of(new / "bin" / "java") == str(new.resolve())


def test_tmp_and_use_tmp(tmp_path, monkeypatch):
    assert java.tmp(tmp_path / "w") == (tmp_path / "w" / "data" / "tmp").resolve()
    monkeypatch.setenv("DRISHTI_DATA_DIR", str(tmp_path / "d"))
    assert java.tmp() == (tmp_path / "d" / "tmp").resolve()
    monkeypatch.setenv("DRISHTI_TMP_DIR", str(tmp_path / "t"))
    assert java.tmp() == (tmp_path / "t").resolve() and (tmp_path / "t").is_dir()
    import tempfile
    monkeypatch.setattr(tempfile, "tempdir", None)
    monkeypatch.delenv("TMPDIR", raising=False)
    assert java.use_tmp() == (tmp_path / "t").resolve() and tempfile.tempdir == str((tmp_path / "t").resolve())


def test_command_shape(tmp_path):
    j = jdk(tmp_path / "j", 21) / "bin" / "java"
    t = tmp_path / "scratch"
    cmd = java.command(j, ["-jar", "/x/drishti-server-1-exec.jar", "sutra"], tmp=t, cwd=tmp_path / "home")
    assert cmd[0] == str(j) and cmd[1] == f"-Djava.io.tmpdir={t}" and t.is_dir()
    assert "-Xmx1536m" in cmd and "-Djdk.nio.maxCachedBufferSize=262144" in cmd and f"-Ddrishti.home={tmp_path / 'home'}" in cmd
    assert cmd[-3:] == ["-jar", "/x/drishti-server-1-exec.jar", "sutra"] and not any("UseCompact" in c for c in cmd)


def test_command_wins_and_versions(tmp_path, monkeypatch):
    j21, j25 = (jdk(tmp_path / n, v) / "bin" / "java" for n, v in (("a", 21), ("b", 25)))
    cmd = java.command(j25, ["-Xmx2g", "-Djava.io.tmpdir=/mine", "-version"], cwd=tmp_path)
    assert cmd.count("-Xmx2g") == 1 and not any(c.startswith("-Xmx1536") for c in cmd) and "-XX:+UseCompactObjectHeaders" in cmd
    assert not any(c.startswith("-Djava.io.tmpdir=") and c != "-Djava.io.tmpdir=/mine" for c in cmd)
    assert not any(c.startswith("-Xmx") and c != "-Xmx2g" for c in java.command(j21, ["-version"], cwd=tmp_path))
    monkeypatch.setenv("DRISHTI_JVM_DEFAULT_HEAP", "512m")
    assert "-Xmx512m" in java.command(j21, ["Main"], tmp=tmp_path / "t", cwd=tmp_path)


def test_command_passes_settings_and_respects_keys(tmp_path, monkeypatch):
    envs = tmp_path / "envs"
    envs.mkdir()
    (envs / "base.ini").write_text("drishti.data.dir=/srv/data\n")
    monkeypatch.setenv("DRISHTI_ENVS", str(envs))
    j = jdk(tmp_path / "j", 21) / "bin" / "java"
    cmd = java.command(j, ["-jar", "/x/drishti-server-1-exec.jar"], tmp=tmp_path / "t", cwd=tmp_path / "h")
    assert f"-Ddrishti.settings.file={envs / 'base.ini'}" in cmd
    assert not any(c.startswith("-Ddrishti.data.dir=") for c in cmd) and "-Dlake.data.dir=/srv/data" in cmd
