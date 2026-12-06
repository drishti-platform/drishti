"""drishti_sdk.settings: the format, the options, the layered folder and the guarded writer."""
from __future__ import annotations

from pathlib import Path

import pytest

from drishti_sdk import _where, settings
from drishti_sdk.settings import SettingsError, WriteRefused


@pytest.fixture(autouse=True)
def _no_application():
    _where.register(Path.cwd(), None)
    yield
    _where.register(Path.cwd(), None)


def ini(path: Path, text: str) -> Path:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(text, encoding="utf-8")
    return path


def test_read_sections_and_comments(tmp_path):
    f = ini(tmp_path / "a.ini", "﻿# c\n;c\n[roots]\ndrishti.home=/x\n[lake.demo]\nroot = /y\nroot=/z\n")
    assert settings.read(f) == {"drishti.home": "/x", "lake.demo.root": "/z"}


def test_relative_and_missing_and_malformed_are_refused(tmp_path):
    with pytest.raises(SettingsError, match="absolute"):
        settings.check("a.ini")
    with pytest.raises(SettingsError, match="not a file"):
        settings.check(tmp_path / "none.ini")
    with pytest.raises(SettingsError, match=":1: expected key=value"):
        settings.read(ini(tmp_path / "b.ini", "oops\n"))


def test_later_file_wins_and_origins(tmp_path):
    a, b = ini(tmp_path / "a.ini", "k=1\nx=1\n"), ini(tmp_path / "b.ini", "k=2\n")
    named = f"{a},{b}"
    assert settings.read_all(named) == {"k": "2", "x": "1"}
    assert settings.origins(named) == {"k": b, "x": a}
    assert settings.resolve(named, {"k": "z"}) == {"x": "1"}
    assert settings.java_flag(named) == f"-Ddrishti.settings.file={a},{b}"


def test_pop_options(tmp_path):
    f = ini(tmp_path / "a.ini", "k=1\n")
    assert settings.pop_option(["x", "--settings", str(f), "y"]) == (["x", "y"], str(f))
    assert settings.pop_option(["x"]) == (["x"], None)
    with pytest.raises(SettingsError):
        settings.pop_option(["--settings"])
    assert settings.pop_profile(["a", "--profile=demo,qa", "--profile", "x"]) == (["a"], ["demo", "qa", "x"])


def test_with_profiles(tmp_path):
    ini(tmp_path / "config" / "profiles" / "demo.ini", "k=1\n")
    got = settings.with_profiles("/a/b.ini", tmp_path, ["demo", "demo"])
    assert got == f"/a/b.ini,{(tmp_path / 'config' / 'profiles' / 'demo.ini').resolve()}"
    with pytest.raises(SettingsError, match="no profile file"):
        settings.with_profiles(None, tmp_path, ["nope"])


def test_server_url_and_named_server(monkeypatch):
    assert settings.server_url({"console.backend.url": "http://h:1/"}) == "http://h:1"
    assert settings.server_url({"server.port": "18580"}, "h") == "http://h:18580"
    assert settings.server_url({}) is None
    monkeypatch.setenv("DRISHTI_SERVER", "http://env:2")
    assert settings.named_server("http://given", {}) == "http://given"
    assert settings.named_server(None, {"server.port": "5"}) == "http://env:2"
    monkeypatch.delenv("DRISHTI_SERVER")
    assert settings.named_server(None, {}) is None


def test_env_name_and_console_keys():
    assert settings.env_name("drishti.data.dir") == "DRISHTI_DATA_DIR"
    assert settings.console_keys({"console.port": "1", "server.port": "2", "console.": "x"}) == {"port": "1"}


def test_envs_dir_has_no_default(tmp_path):
    with pytest.raises(SettingsError, match="DRISHTI_ENVS is not set"):
        settings.envs_dir({})
    with pytest.raises(SettingsError, match="absolute"):
        settings.envs_dir({"DRISHTI_ENVS": "rel"})
    assert settings.envs_dir({"DRISHTI_ENVS": str(tmp_path)}) == tmp_path


def test_layered_order_and_named(tmp_path):
    for n in ("base", "console", "zeta", "alpha", "secrets", "dev", "Bad_Name"):
        ini(tmp_path / f"{n}.ini", "k=1\n")
    got = [f.name for f in settings.layered(tmp_path)]
    assert got == ["base.ini", "console.ini", "alpha.ini", "zeta.ini", "secrets.ini"]
    assert settings.named(None, tmp_path) == ",".join(str(tmp_path / n) for n in got)
    assert settings.named("/p/prod.ini", tmp_path) == "/p/prod.ini"


def test_layered_needs_base(tmp_path):
    with pytest.raises(SettingsError, match="holds no base.ini"):
        settings.layered(tmp_path)


def test_app_file_refuses_reserved_and_malformed(tmp_path):
    assert settings.app_file("banking", tmp_path) == tmp_path / "banking.ini"
    for bad in ("base", "secrets", "dev", "Bad", "../x", ""):
        with pytest.raises(WriteRefused):
            settings.app_file(bad, tmp_path)


def test_app_problems(tmp_path):
    f = ini(tmp_path / "banking.ini", "[x]\nserver.port=1\nconsole.a=1\ndrishti.module.other.k=1\ndrishti.module.banking.k=1\n"
                                      "drishti.module.banking.api-key=zz\nbanking.limit=5\ndrishti.home=/h\n")
    msgs = settings.app_problems(f, ["banking"])
    keys = [m.split(": ", 1)[1].split(" ")[0] for m in msgs]
    assert keys == ["server.port", "console.a", "drishti.module.other.k", "drishti.module.banking.api-key", "drishti.home"]
    assert "put it in secrets.ini" in msgs[3] and "base.ini" in msgs[0] and "console.ini" in msgs[1]


def _app(tmp_path: Path, module_id="banking") -> Path:
    root = tmp_path / "app"
    ini(root / "modules" / module_id / "module.yaml", f"id: {module_id}\nname: x\n")
    _where.register(tmp_path / "fw", root)
    return root


def test_write_app_writes_only_its_own_file(tmp_path):
    _app(tmp_path)
    envs = tmp_path / "envs"
    other = ini(envs / "genomics.ini", "a=1\n")
    base = ini(envs / "base.ini", "drishti.home=/h\n")
    before = (other.read_bytes(), base.read_bytes())
    out = settings.write_app("banking", {"banking.z": "1", "banking.a": "2"}, envs)
    assert out == envs / "banking.ini"
    assert settings.read(out) == {"banking.a": "2", "banking.z": "1"}
    assert out.read_text().splitlines()[2:] == ["banking.a=2", "banking.z=1"]
    assert (other.read_bytes(), base.read_bytes()) == before
    assert not list(envs.glob(".*.tmp"))
    with pytest.raises(WriteRefused, match="genomics"):
        settings.write_app("genomics", {"a": "1"}, envs)
    assert other.read_bytes() == before[0]


def test_write_app_refusals(tmp_path):
    envs = tmp_path / "envs"
    with pytest.raises(WriteRefused, match="no application is registered"):
        settings.write_app("banking", {"a": "1"}, envs)
    _app(tmp_path)
    for key in ("server.port", "console.x", "drishti.home", "drishti.module.banking.password", "drishti.module.other.k"):
        with pytest.raises(WriteRefused):
            settings.write_app("banking", {key: "1"}, envs)
    with pytest.raises(WriteRefused, match="line break"):
        settings.write_app("banking", {"a": "1\nserver.port=2"}, envs)
    for reserved in ("base", "secrets"):
        with pytest.raises(WriteRefused):
            settings.write_app(reserved, {"a": "1"}, envs)
    assert not envs.exists() or not list(envs.glob("*.ini"))


def test_problems(tmp_path):
    assert settings.problems(tmp_path / "none")[0].endswith("is not a folder: run setup for this install")
    ini(tmp_path / "base.ini", "k=1\n")
    ini(tmp_path / "banking.ini", "shared=1\nbanking.a=1\n")
    ini(tmp_path / "genomics.ini", "shared=2\nserver.port=1\n")
    ini(tmp_path / "Weird_Name.ini", "x=1\n")
    out = settings.problems(tmp_path)
    assert any("Weird_Name.ini: not read" in m for m in out)
    assert any("shared is set by both" in m and "banking.ini" in m and "genomics.ini" in m for m in out)
    assert any("server.port" in m and "genomics.ini" in m for m in out)
    (tmp_path / "base.ini").unlink()
    assert any("holds no base.ini" in m for m in settings.problems(tmp_path))


def test_profile_of_without_framework(monkeypatch):
    monkeypatch.delenv("DRISHTI_PROFILE", raising=False)
    assert settings.profile_of({"drishti.profile": " Demo "}) == "demo"
    assert settings.profile_of({}) == ""
