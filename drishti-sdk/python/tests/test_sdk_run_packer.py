"""drishti_sdk.run.packer with a fake JDK and a fake server jar: the command line is what is checked, no JVM runs."""
from __future__ import annotations

import os
import stat
from pathlib import Path

import pytest

from drishti_sdk import _where
from drishti_sdk.run import java, packer
from drishti_sdk.run.procs import LaunchError

pytestmark = pytest.mark.skipif(os.name == "nt", reason="fake JDK is a shell script")


@pytest.fixture()
def fake(tmp_path, monkeypatch):
    for v in ("DRISHTI_JAVA_HOME", "DRISHTI_ENVS", "DRISHTI_TMP_DIR", "DRISHTI_DATA_DIR"):
        monkeypatch.delenv(v, raising=False)
    java._VERSIONS.clear()
    home = tmp_path / "home"
    (home / "lib").mkdir(parents=True)
    (home / "lib" / "drishti-server-1-exec.jar").write_text("x")
    _where.register(home)
    jdk = tmp_path / "jdk" / "bin"
    jdk.mkdir(parents=True)
    log = tmp_path / "args.txt"
    script = jdk / "java"
    script.write_text('#!/bin/sh\nfor a in "$@"; do echo "$a"; done > "%s"\n'
                      'case "$*" in *-version*) echo "    java.specification.version = 21" >&2;; esac\n'
                      'echo "packed /out/m-1.dmod (3 files)"\n' % log)
    script.chmod(script.stat().st_mode | stat.S_IXUSR)
    monkeypatch.setenv("DRISHTI_JAVA_HOME", str(tmp_path / "jdk"))
    return log


def test_cli_runs_the_jar_with_module_and_cleans_its_scratch(fake, tmp_path):
    r = packer.cli(["verify", "a.dmod"])
    assert r.returncode == 0
    argv = fake.read_text().splitlines()
    assert argv[argv.index("-jar") + 1].endswith("drishti-server-1-exec.jar") and argv[-2:] == ["verify", "a.dmod"] and "module" in argv
    tmpdir = next(a for a in argv if a.startswith("-Djava.io.tmpdir=")).split("=", 1)[1]
    assert not Path(tmpdir).exists()


def test_pack_builds_arguments_and_reads_the_packed_line(fake, tmp_path):
    out = packer.pack(tmp_path / "m", tmp_path / "o.dmod", jars=[tmp_path / "x.jar"], kernel_build="42")
    assert out == Path("/out/m-1.dmod")
    argv = fake.read_text().splitlines()
    tail = argv[argv.index("pack"):]
    assert tail == ["pack", str((tmp_path / "m").resolve()), "--out", str((tmp_path / "o.dmod").resolve()), "--jar", str((tmp_path / "x.jar").resolve()),
                    "--kernel-build", "42"]


def test_no_jar_or_no_java_is_a_launch_error(fake, tmp_path):
    with pytest.raises(LaunchError, match="no server jar"):
        _where.register(tmp_path / "bare")
        packer.cli(["x"])
