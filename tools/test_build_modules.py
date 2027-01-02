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

"""``drishti.py build jar|modules|all`` (tools/launch/modulesbuild.py): each is ONE Maven command (never install; Maven itself installs the jar
and the packages, switched off by --no-copy), and the freshness rule (R2) asked of the server jar's packer (``module fresh``): a stale package
named with the command that mends it, the start refusing it, and a test session over a built checkout refusing it. No Maven runs here; the
freshness tests pack tiny content modules in a scratch folder with the Java packer and need the server jar in lib/ (else skipped). The
packer's own rules are JUnit's (ModulePackTest)."""
from __future__ import annotations

import subprocess
import sys
from pathlib import Path

import pytest

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "tools"))
sys.path.insert(0, str(ROOT / "tools" / "launch"))
import testenv  # noqa: E402 - a missing artefact fails in a drill, skips elsewhere
import javacmd  # noqa: E402
import modulesbuild  # noqa: E402
import procs  # noqa: E402
import serverstart  # noqa: E402

DRISHTI = [sys.executable, str(ROOT / "tools" / "drishti.py")]


def run(*args) -> subprocess.CompletedProcess:
    return subprocess.run([*DRISHTI, *args], capture_output=True, text=True, timeout=120, cwd=str(ROOT))


@pytest.fixture
def jar() -> Path:
    try:
        javacmd.find_java(None)
        return javacmd.server_jar()
    except Exception:  # no jar or no java in this checkout
        testenv.missing("NEED server jar: lib/ holds none (python tools/drishti.py build jar) and a JDK: the packer is the jar's")


def _module(modules: Path, mid: str = "greet", version: str = "0.1.0", text: str = "a: 1\n") -> Path:
    m = modules / mid
    (m / "packs").mkdir(parents=True, exist_ok=True)
    (m / "module.yaml").write_text(f"format: 1\nid: {mid}\nversion: {version}\ntitle: {mid}\n", encoding="utf-8")
    (m / "packs" / "a.yaml").write_text(text, encoding="utf-8")
    return m


def _built(modules: Path, m: Path) -> Path:
    built = modules.parent / "_built"
    dmod = modulesbuild.pack(m, built)
    r = modulesbuild.module_cli(["install", built, "--into", modules])
    assert r.returncode == 0, r.stderr
    return modules / dmod.name


def test_build_jar_is_one_maven_run_that_installs_the_jar():
    r = run("build", "jar", "--dry-run")
    assert r.returncode == 0, r.stderr
    assert "clean package -DskipTests -pl :drishti-app -am" in r.stdout and " install" not in r.stdout.replace("drishti.install", "")
    assert "-Ddrishti.home.lib=" in r.stdout and "drishti.install.skip" not in r.stdout


def test_build_all_is_one_maven_run_of_the_jar_and_the_modules_and_no_copy_installs_nothing():
    r = run("build", "all", "--dry-run")
    assert r.returncode == 0, r.stderr
    assert "-pl :drishti-app,:drishti-modules -am" in r.stdout
    assert "-Ddrishti.kernel.jar" not in r.stdout, "the packages are stamped for the exec jar this very run builds"
    assert "-Ddrishti.home.lib=" in r.stdout and "-Ddrishti.home.modules=" in r.stdout
    r = run("build", "all", "--dry-run", "--no-copy", "--offline")
    assert "-Ddrishti.install.skip=true" in r.stdout and "drishti.home" not in r.stdout and " -o " in r.stdout


def test_build_modules_stamps_for_the_jar_in_lib_and_takes_ids():
    r = run("build", "modules", "--dry-run", "market_data", "external_data")
    assert r.returncode == 0, r.stderr
    assert "clean package -DskipTests -pl :drishti-modules -am" in r.stdout
    assert "-Pmodules-only" in r.stdout
    assert "-Ddrishti.modules.ids=market_data,external_data" in r.stdout
    r = run("build", "modules", "--dry-run", "no-such-module")
    assert r.returncode == 2 and "no module no-such-module" in r.stderr


def test_no_python_packer_is_left():
    """One way per job: the packer is Java (ModuleCli module pack); no Python copy of it, and Maven runs no Python to build."""
    assert not (ROOT / "tools" / "modulepack.py").exists()
    for pom in ("packaging/dist/pom.xml", "packaging/drishti-app/pom.xml", "testing/drishti-modules-it/pom.xml"):
        text = (ROOT / pom).read_text(encoding="utf-8")
        # the modules-it pom hands the interpreter path to its tests as a property (ExposureSideBySideTest builds a lake with it); Maven itself runs no Python
        python_ok = pom == "testing/drishti-modules-it/pom.xml"
        assert (python_ok or "drishti.python" not in text) and ".py</argument>" not in text and "modulepack" not in text, pom


@pytest.mark.needs_jar
def test_a_newer_version_replaces_the_older_file_of_the_same_module_and_no_other(tmp_path, jar):
    modules = tmp_path / "modules"
    other_dmod = _built(modules, _module(tmp_path / "a", "greet-more", "1.0.0"))
    _built(modules, _module(tmp_path / "b", "greet", "0.1.0"))
    _built(modules, _module(tmp_path / "c", "greet", "0.2.0"))
    names = sorted(p.name for p in modules.glob("*.dmod"))
    assert names == ["greet-0.2.0.dmod", "greet-more-1.0.0.dmod"] and other_dmod.is_file()
    assert not list(modules.glob("*.part")) and (modules / "first-party.yaml").is_file()


@pytest.mark.needs_jar
def test_a_changed_module_folder_is_stale_and_the_words_name_the_module_and_the_fix(tmp_path, jar):
    modules = tmp_path / "modules"
    folder = _module(modules)
    _built(modules, folder)
    assert modulesbuild.fresh_report(modules) == []
    (folder / "packs" / "a.yaml").write_text("a: 2\n", encoding="utf-8")
    (said,) = modulesbuild.fresh_report(modules)
    assert "modules/greet changed since greet-0.1.0.dmod was built" in said and "packs/a.yaml" in said
    assert said.endswith("python tools/drishti.py build modules greet")


@pytest.mark.needs_jar
def test_a_module_folder_with_no_package_is_named_too(tmp_path, jar):
    modules = tmp_path / "modules"
    _module(modules)
    (said,) = modulesbuild.fresh_report(modules)
    assert "modules/greet has no package (greet-0.1.0.dmod)" in said
    assert "holds module sources and no .dmod" in modulesbuild.missing_report(modules)[0]


@pytest.mark.needs_jar
def test_an_install_holds_packages_and_no_sources_and_needs_no_java_to_be_current(tmp_path, jar):
    modules = tmp_path / "install" / "modules"
    _built(modules, _module(tmp_path / "src"))
    assert modulesbuild.fresh_report(modules, runner=tmp_path / "no.jar") == [] and modulesbuild.missing_report(modules) == []


def args(**kw):
    return type("A", (), kw)()


def launchcli_help():
    """start server's options: the development switch (--modules-dev) is gone (LAUNCHER_REVIEW.md D5); build modules and restart."""
    import argparse
    import launchcli
    ap = argparse.ArgumentParser()
    launchcli.add_options(ap, "start", "server")
    return ap.format_help()


@pytest.mark.needs_jar
def test_start_server_refuses_sources_without_a_package_and_a_stale_package_in_words(tmp_path, jar):
    modules = tmp_path / "modules"
    folder = _module(modules)
    with pytest.raises(procs.LaunchError, match=r"holds module sources and no \.dmod.*build modules"):
        serverstart.check_modules(args(), modules, jar)
    _built(modules, folder)
    assert "1 package(s)" in serverstart.check_modules(args(), modules, jar)
    (folder / "packs" / "a.yaml").write_text("a: 2\n", encoding="utf-8")
    with pytest.raises(procs.LaunchError, match=r"modules/greet changed since greet-0\.1\.0\.dmod was built.*build modules greet"):
        serverstart.check_modules(args(), modules, jar)
    assert "--modules-dev" not in str(launchcli_help())


def test_an_empty_modules_folder_starts_a_server_with_no_module(tmp_path):
    modules = tmp_path / "modules"
    modules.mkdir()
    assert "modules: none" in serverstart.check_modules(args(), modules, tmp_path / "x.jar")


@pytest.mark.needs_jar
def test_a_test_session_over_a_built_checkout_refuses_a_stale_package_and_over_a_fresh_checkout_does_not(tmp_path, jar):
    assert modulesbuild.session_refusal(tmp_path) is None, "no package ever built: nothing to refuse"
    (tmp_path / "lib").mkdir()
    try:
        (tmp_path / "lib" / jar.name).symlink_to(jar)
    except OSError:                                                  # Windows without the right to make links
        pytest.skip("cannot link the server jar into a scratch lib/")
    modules = tmp_path / "modules"
    folder = _module(modules)
    _built(modules, folder)
    assert modulesbuild.session_refusal(tmp_path) is None
    (folder / "packs" / "b.yaml").write_text("b: 1\n", encoding="utf-8")
    assert "modules/greet changed since" in modulesbuild.session_refusal(tmp_path)


def test_this_checkouts_packages_are_current():
    """The test conftest refuses a session otherwise; here the words, so a failing run names the module."""
    assert modulesbuild.session_refusal(ROOT) is None


def test_the_jar_says_the_commit_it_was_built_from_and_whether_the_tree_was_that_commit(tmp_path):
    import hashlib
    import json
    import subprocess
    import modulesbuild as mb
    git = lambda *a: subprocess.run(["git", "-C", str(tmp_path), "-c", "user.name=t", "-c", "user.email=t@example.com", *a], check=True, capture_output=True, text=True).stdout.strip()      # noqa: E731
    assert mb.tree_state(tmp_path) == ("", [])                              # no checkout: no commit to name
    git("init", "-q")
    (tmp_path / "a.txt").write_text("1")
    git("add", "-A")
    git("commit", "-q", "-m", "one")
    clean = mb.tree_state(tmp_path)
    assert clean == (git("rev-parse", "HEAD"), [])
    (tmp_path / "lib").mkdir()
    jar = tmp_path / "lib" / "drishti-server-1-exec.jar"
    jar.write_bytes(b"jar")
    said = json.loads(mb.stamp_jar(jar, clean, clean).read_text(encoding="utf-8"))
    assert (said["jar"], said["sha256"], said["commit"], said["clean"]) == (jar.name, hashlib.sha256(b"jar").hexdigest(), clean[0], True)
    (tmp_path / "a.txt").write_text("2")                                    # changed while it was built
    said = json.loads(mb.stamp_jar(jar, clean, mb.tree_state(tmp_path)).read_text(encoding="utf-8"))
    assert said["clean"] is False and "a.txt" in said["changed"] and said["commit"] == clean[0]
    assert json.loads(mb.stamp_jar(jar, ("", []), ("", [])).read_text(encoding="utf-8"))["clean"] is False


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]


def test_build_names_the_maven_repository_and_the_engines_folder(tmp_path):
    """--maven-repo / DRISHTI_LOCAL_MAVEN_REPO become -Dmaven.repo.local (never a silent ~/.m2); the engines folder is the sibling drishti-platform-engines."""
    import os
    m2 = tmp_path / "m2"
    r = run("build", "modules", "--dry-run", "--maven-repo", str(m2))
    assert r.returncode == 0, r.stderr
    assert f"-Dmaven.repo.local={m2}" in r.stdout
    env = {**os.environ, "DRISHTI_LOCAL_MAVEN_REPO": str(m2)}
    r = subprocess.run([*DRISHTI, "build", "jar", "--dry-run"], capture_output=True, text=True, timeout=120, cwd=str(ROOT), env=env)
    assert f"-Dmaven.repo.local={m2}" in r.stdout
    flag_wins = subprocess.run([*DRISHTI, "build", "all", "--dry-run", "--maven-repo", str(tmp_path / "other")], capture_output=True, text=True,
                               timeout=120, cwd=str(ROOT), env=env)
    assert f"-Dmaven.repo.local={tmp_path / 'other'}" in flag_wins.stdout and str(m2) not in flag_wins.stdout
    # the engines folder: either sibling name, an explicit one, and a missing one in words
    home = tmp_path / "home" / "drishti"
    home.mkdir(parents=True)
    assert modulesbuild.engines_properties(home, None, {}) == []
    (tmp_path / "home" / "drishti-platform-engines").mkdir()
    assert modulesbuild.engines_properties(home, None, {}) == []      # the pom default is this folder: nothing to pass
    explicit = tmp_path / "elsewhere"
    explicit.mkdir()
    assert modulesbuild.engines_properties(home, None, {"DRISHTI_ENGINES_HOME": str(explicit)}) == [f"-Ddrishti.engines.home={explicit}"]
    with pytest.raises(procs.LaunchError, match="is not a folder"):
        modulesbuild.engines_properties(home, None, {"DRISHTI_ENGINES_HOME": str(tmp_path / "nope")})


def test_build_modules_installs_no_platform_engines_so_it_needs_no_engines_checkout():
    """``build modules`` runs the modules-only profile: the step that copies the platform engines' JARs (and stops without that checkout) is
    off there, and stays on for ``build all`` unless nothing at all is installed."""
    import xml.etree.ElementTree as et
    ns = {"m": "http://maven.apache.org/POM/4.0.0"}
    parent = et.parse(ROOT / "pom.xml").getroot()
    prop = "m:properties/m:drishti.install.engines.skip"
    assert parent.findtext(prop, namespaces=ns) == "${drishti.install.skip}"
    (profile,) = [p for p in parent.findall("m:profiles/m:profile", ns) if p.findtext("m:id", namespaces=ns) == "modules-only"]
    assert profile.findtext(prop, namespaces=ns) == "true"
    dist = et.parse(ROOT / "packaging" / "dist" / "pom.xml").getroot()
    (step,) = [e for e in dist.iter(f"{{{ns['m']}}}execution") if e.findtext("m:id", namespaces=ns) == "install-platform-engines"]
    assert step.findtext("m:configuration/m:skip", namespaces=ns) == "${drishti.install.engines.skip}"
