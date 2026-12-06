"""drishti_sdk.paths: launch roots in the Java order, the jar rule, the data folder, the Maven arguments."""
from __future__ import annotations

from pathlib import Path

import pytest

from drishti_sdk import SdkError, _where, paths


@pytest.fixture(autouse=True)
def _clean(monkeypatch):
    for v in ("DRISHTI_HOME", "DRISHTI_DATA_DIR", "DRISHTI_MODULES_HOME", "DRISHTI_ENVS", "DRISHTI_PROFILE"):
        monkeypatch.delenv(v, raising=False)
    _where.register(Path.cwd(), None)
    monkeypatch.setattr(paths, "_override", "")
    yield
    _where.register(Path.cwd(), None)


def install(tmp: Path, jar: str | None = "drishti-server-1.2.3-exec.jar") -> Path:
    h = tmp / "inst"
    (h / "lib").mkdir(parents=True)
    (h / ".mvn").mkdir()
    (h / ".mvn" / "maven.config").write_text("-Drevision=1.2.3\n")
    if jar:
        (h / "lib" / jar).write_text("x")
    return h


def test_framework_needs_the_bootstrap(tmp_path):
    _where.register(tmp_path, tmp_path / "app")
    assert paths.framework() == tmp_path.resolve() and paths.application() == (tmp_path / "app").resolve()
    _where._framework = None
    with pytest.raises(SdkError, match="no bootstrap"):
        paths.framework()


def test_home_order(tmp_path, monkeypatch):
    a, b, c, fw = (tmp_path / n for n in "abcf")
    _where.register(fw)
    assert paths.home() == (fw.resolve(), "the framework the bootstrap found")
    monkeypatch.setenv("DRISHTI_HOME", str(c))
    assert paths.home()[0] == c.resolve()
    assert paths.home(keys={"drishti.home": str(b)})[0] == b.resolve()
    assert paths.home(a, keys={"drishti.home": str(b)})[0] == a.resolve()
    with pytest.raises(SdkError, match="relative"):
        paths.home("rel")


def test_server_jar_rules(tmp_path):
    h = install(tmp_path)
    assert paths.server_jar(home=h).name == "drishti-server-1.2.3-exec.jar"
    (h / "lib" / "drishti-server-1.2.2-exec.jar").write_text("x")
    with pytest.raises(paths.Unbuilt, match="2 server jars"):
        paths.server_jar(home=h)
    assert paths.server_jar(home=h, required=False) is None
    h2 = install(tmp_path / "o", jar="drishti-server-9.9.9-exec.jar")
    with pytest.raises(paths.Unbuilt, match="this install is 1.2.3"):
        paths.server_jar(home=h2)
    with pytest.raises(paths.Unbuilt, match="no server jar"):
        paths.server_jar(home=install(tmp_path / "p", jar=None))
    with pytest.raises(paths.Unbuilt, match="no such file"):
        paths.server_jar(tmp_path / "none.jar")


def test_launch_roots_order(tmp_path, monkeypatch):
    h = install(tmp_path)
    r = paths.launch_roots(home=h)
    assert r["data"] == (h / "data", "<home>/data") and r["jar"][0].name.endswith("-exec.jar") and r["ext"][0] == h / "lib" / "ext"
    monkeypatch.setenv("DRISHTI_DATA_DIR", str(tmp_path / "env"))
    assert paths.launch_roots(home=h)["data"][1] == "DRISHTI_DATA_DIR"
    keys = {"drishti.data.dir": "${drishti.home}/data/qa"}
    assert paths.launch_roots(home=h, keys=keys)["data"][0] == (h / "data" / "qa").resolve()
    assert paths.launch_roots(home=h, data_dir=tmp_path / "x", keys=keys)["data"][1] == "--data-dir"


def test_data_dir_override_and_production(tmp_path, monkeypatch):
    h = install(tmp_path)
    _where.register(h)
    assert paths.data_dir() == h / "data"
    assert paths.use_data_dir(None) is None
    d = paths.use_data_dir(tmp_path / "d")
    monkeypatch.delenv("DRISHTI_DATA_DIR", raising=False)
    assert paths.data_dir() == d
    monkeypatch.setattr(paths, "_override", "")
    (tmp_path / "envs").mkdir()
    (tmp_path / "envs" / "base.ini").write_text("drishti.profile=production\n")
    monkeypatch.setenv("DRISHTI_ENVS", str(tmp_path / "envs"))
    with pytest.raises(SdkError, match="production profile"):
        paths.data_dir()


def test_stock_modules_and_maven_args(tmp_path):
    h = install(tmp_path)
    with pytest.raises(paths.Unbuilt, match="reference-data, market-data"):
        paths.stock_modules(h)
    for n in ("reference-data-1.dmod", "market-data-1.dmod"):
        (h / "modules").mkdir(exist_ok=True)
        (h / "modules" / n).write_text("x")
    assert [p.name for p in paths.stock_modules(h)] == ["reference-data-1.dmod", "market-data-1.dmod"]
    args = paths.maven_args("/r", "1.2.3", h, tail="/t", offline=True)
    assert args[:2] == ["-B", "-Drevision=1.2.3"] and args[-2:] == ["-Dmaven.repo.local.tail=/t", "-o"] and f"-Ddrishti.framework={h}" in args
    with pytest.raises(SdkError):
        paths.maven_args("", "1", h)
