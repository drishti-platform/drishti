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

"""The Module SDK folder's parts that need no Maven (``tools/launch/sdkbuild.py``): the kernel's library list read from the server jar, the
parent pom's managed rows (scope provided, one per library the pom does not manage already), and the typings and schemas copied in."""
from __future__ import annotations

import re
import sys
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "tools"))
sys.path.insert(0, str(ROOT / "tools" / "launch"))
import api_home  # noqa: E402
import sdkbuild  # noqa: E402

LIST = """# generated
com.fasterxml.jackson.core:jackson-databind:2.21.4 jackson-databind-2.21.4.jar com.fasterxml.jackson.databind
org.springframework:spring-context:6.2.19 spring-context-6.2.19.jar org.springframework.context

org.slf4j:slf4j-api:2.0.17 slf4j-api-2.0.17.jar org.slf4j
"""
POM = f"""<dependencyManagement><dependencies>
  <dependency><groupId>org.springframework</groupId><artifactId>spring-context</artifactId><version>1</version><scope>provided</scope></dependency>
  {sdkbuild.MANAGED_MARKER}
</dependencies></dependencyManagement>"""


def test_the_list_is_read_from_the_server_jar(tmp_path):
    jar = tmp_path / "drishti-server.jar"
    with zipfile.ZipFile(jar, "w") as z:
        z.writestr(sdkbuild.KERNEL_LIBRARIES, LIST)
    assert sdkbuild.kernel_libraries(jar) == LIST
    assert sdkbuild.kernel_libraries(None) is None
    assert sdkbuild.kernel_libraries(tmp_path / "absent.jar") is None
    other = tmp_path / "other.jar"
    zipfile.ZipFile(other, "w").close()
    assert sdkbuild.kernel_libraries(other) is None


def test_every_kernel_library_is_managed_as_provided_except_what_the_pom_manages_already():
    out = sdkbuild.manage(POM, LIST)
    assert "<artifactId>jackson-databind</artifactId><version>2.21.4</version><scope>provided</scope>" in out
    assert "<artifactId>slf4j-api</artifactId><version>2.0.17</version><scope>provided</scope>" in out
    assert out.count("<artifactId>spring-context</artifactId>") == 1                 # its own row stays the only one
    assert sdkbuild.manage(POM, None) == POM                                         # no list: the marker stays a comment


def test_a_line_that_is_not_coordinates_is_refused():
    import pytest
    with pytest.raises(sdkbuild.LaunchError):
        sdkbuild.manage(POM, "not-coordinates jar pkg\n")


def test_the_typings_and_schemas_of_the_repository_are_copied(tmp_path):
    written = sdkbuild.copy_typings_and_schemas(ROOT, tmp_path / "sdk")
    assert "schemas/contract.schema.json" in written
    assert any(w.startswith("typings/elements/drishti-data-core") for w in written)   # Elements 4.0.0 split drishti-core into per-area libraries
    assert any(w.startswith("typings/drishti-render") for w in written)
    assert all((tmp_path / "sdk" / w).is_file() for w in written)


def _installed(local, group, version, artifacts=("a-api", "a-core")):
    for a in artifacts:
        d = local.joinpath(*group.split("."), a, version)
        d.mkdir(parents=True)
        (d / f"{a}-{version}.jar").write_bytes(b"jar")
        (d / f"{a}-{version}.pom").write_text("<project/>")
        (d / "_remote.repositories").write_text("x")
        (d / f"{a}-{version}-sources.jar").write_bytes(b"s")
        (d.parent / "maven-metadata-local.xml").write_text("<m/>")


def _root(tmp_path):
    root = tmp_path / "root"
    root.mkdir()
    (root / "pom.xml").write_text("<properties><drishti.rachana.version>0.11.0</drishti.rachana.version>"
                                  "<drishti.lake.version>0.9.0</drishti.lake.version><drishti.tools.version>1.0.0</drishti.tools.version></properties>")
    return root


def test_the_three_pinned_products_are_carried_at_their_pinned_versions(tmp_path):
    root, local, repo = _root(tmp_path), tmp_path / "m2", tmp_path / "sdk" / "repo"
    for group, version in (("com.ash.drishtiplatform.rachana", "0.11.0"), ("com.ash.drishtiplatform.lake", "0.9.0"), ("com.ash.drishtiplatform.tools", "1.0.0")):
        _installed(local, group, version)
    _installed(local, "com.ash.drishtiplatform.rachana", "0.10.0")                                   # another version: not carried
    written = sdkbuild.copy_pinned_products(root, repo, local)
    assert "com/ash/drishtiplatform/rachana/a-core/0.11.0/a-core-0.11.0.jar" in written
    assert "com/ash/drishtiplatform/lake/a-api/0.9.0/a-api-0.9.0.pom" in written
    assert "com/ash/drishtiplatform/tools/a-core/1.0.0/a-core-1.0.0.jar" in written
    assert all((repo / w).is_file() for w in written)
    assert not any("0.10.0" in w or "_remote" in w or "metadata" in w or "sources" in w for w in written)


def test_a_product_missing_from_the_local_repository_is_refused_by_name(tmp_path):
    import pytest
    root, local = _root(tmp_path), tmp_path / "m2"
    _installed(local, "com.ash.drishtiplatform.rachana", "0.11.0")
    with pytest.raises(sdkbuild.LaunchError, match="com.ash.drishtiplatform.lake 0.9.0"):
        sdkbuild.copy_pinned_products(root, tmp_path / "repo", local)


def test_the_local_repository_is_named_by_the_variable_then_maven_args_then_the_default(tmp_path):
    assert sdkbuild.local_maven_repository({"DRISHTI_LOCAL_MAVEN_REPO": str(tmp_path)}) == tmp_path
    assert sdkbuild.local_maven_repository({"MAVEN_ARGS": f"-q -Dmaven.repo.local={tmp_path}/m2"}) == tmp_path / "m2"
    assert sdkbuild.local_maven_repository({}).name == "repository"


def test_build_sdk_names_the_configured_repository_to_maven_alone_and_the_pinned_products_read_it(tmp_path, monkeypatch):
    """Item 4 (i10): DRISHTI_LOCAL_MAVEN_REPO alone sets -Dmaven.repo.local on the SDK's Maven call (and the pinned products come from it);
    unset, the command is today's (no repository argument). No Maven runs here."""
    import envsetup
    monkeypatch.setattr(envsetup, "maven_command", lambda home: ["mvn"])
    m2 = tmp_path / "m2"
    cmd = sdkbuild.sdk_maven_command(ROOT, True, False, {"DRISHTI_LOCAL_MAVEN_REPO": str(m2)})
    assert cmd == ["mvn", "-q", "-o", f"-Dmaven.repo.local={m2}", "clean", "package", "-DskipTests", "-pl", sdkbuild.maven_projects(), "-am"], cmd
    plain = sdkbuild.sdk_maven_command(ROOT, False, False, {})
    assert not [a for a in plain if a.startswith("-Dmaven.repo.local")] and plain[:2] == ["mvn", "-q"]
    assert sdkbuild.local_maven_repository({"DRISHTI_LOCAL_MAVEN_REPO": str(m2)}) == m2


def _api_reactor_artifacts() -> set:
    """The artifactIds of the drishti-api Java reactor (its root pom's modules), found through DRISHTI_API_HOME (tools/api_home.py)."""
    import re
    pom = api_home.home() / "java" / "pom.xml"
    assert pom.is_file(), f"no drishti-api reactor at {pom}; set DRISHTI_API_HOME"
    mods = re.findall(r"<module>([^<]+)</module>", pom.read_text(encoding="utf-8"))
    return {ET.parse(pom.parent / m.strip() / "pom.xml").getroot().findtext("{*}artifactId").strip() for m in mods}


def test_the_framework_tier_lists_the_reactor_without_the_application_and_the_packaging():
    arts = {a for _, a, _ in sdkbuild.framework_artifacts(ROOT)}
    assert {"drishti-parent", "drishti-server", "drishti-engine", "drishti-compute", "drishti-testkit",
            "drishti-testroots", "drishti-module-runtime", "drishti-plugin-kafka"} <= arts
    api = {a for rel, a, _ in sdkbuild.ARTIFACTS if rel.startswith(sdkbuild.API_MARK)}
    assert {a for rel, a, _ in sdkbuild.ARTIFACTS if not rel.startswith(sdkbuild.API_MARK)} <= arts
    assert api and api <= _api_reactor_artifacts(), "the @api/ entries must be in the drishti-api reactor (DRISHTI_API_HOME)"
    assert not any(a in arts for a in ("drishti-it", "drishti-modules-it", "drishti-benchmarks"))
    assert not any(rel.startswith(sdkbuild.FRAMEWORK_SKIP) for rel, _, _ in sdkbuild.framework_artifacts(ROOT))


def test_the_sdk_lists_the_plugin_kit_the_analytics_api_and_every_capability_jar_and_no_bicompute():
    """i10 W7: the promised list carries the API artefacts a plugin or module author builds on (the kit is outside the promise); the
    framework tier is read from the reactor, so each capability jar of capabilities/pom.xml is in it, the API ones too, and no deleted jar."""
    promised = {a for _, a, _ in sdkbuild.ARTIFACTS}
    assert {"drishti-plugin-api", "drishti-plugin-kit", "drishti-kernel-api", "drishti-analytics-api", "drishti-module-parent",
            "drishti-module-archetype"} <= promised
    assert "drishti-plugin-kit" in sdkbuild.OUTSIDE_PROMISE
    arts = {a for _, a, _ in sdkbuild.framework_artifacts(ROOT)}
    caps = re.findall(r"<module>(drishti-cap-[^<]+)</module>", (ROOT / "capabilities" / "pom.xml").read_text(encoding="utf-8"))
    assert caps and set(caps) <= arts, sorted(set(caps) - arts)
    assert promised <= arts
    assert not any("bicompute" in a for a in arts | promised)
    assert sdkbuild.api_projects() and ":drishti-module-parent" in sdkbuild.api_projects()
    assert not any(a in sdkbuild.maven_projects(sdkbuild.framework_artifacts(ROOT)).split(",") for a in (":drishti-plugin-api", ":drishti-kernel-api"))


def _framework_root(tmp_path, server_in_reactor=True):
    """A reactor of two modules (aa, bb with a test-jar) and, unless told not to, drishti-server with its jar and test-jar in target/."""
    root = tmp_path / "root"
    (root / ".mvn").mkdir(parents=True)
    (root / ".mvn" / "maven.config").write_text("-Drevision=1.2.3")
    mods = "<module>m/a</module><module>m/b</module>" + ("<module>k/s</module>" if server_in_reactor else "")
    (root / "pom.xml").write_text(f"<project><modules>{mods}<module>modules/x</module></modules>"
                                  "<properties><drishti.rachana.version>1</drishti.rachana.version><drishti.lake.version>1</drishti.lake.version>"
                                  "<drishti.tools.version>1</drishti.tools.version></properties></project>")
    for rel, a in (("m/a", "aa"), ("m/b", "bb"), *((("k/s", "drishti-server"),) if server_in_reactor else ())):
        (root / rel / "target").mkdir(parents=True)
        (root / rel / "pom.xml").write_text(f"<project><artifactId>{a}</artifactId></project>")
        (root / rel / "target" / f"{a}-1.2.3.jar").write_bytes(b"j")
    (root / "m/b/target/bb-1.2.3-tests.jar").write_bytes(b"t")
    if server_in_reactor:
        (root / "k/s/target/drishti-server-1.2.3-tests.jar").write_bytes(b"t")
    (root / "tools").mkdir()
    (root / "tools" / "sdk_harness.py").write_text("")
    (root / "tools" / "domain_foreign_words.yaml").write_text((ROOT / "tools" / "domain_foreign_words.yaml").read_text(encoding="utf-8"))
    local = tmp_path / "m2"
    for group, version in (("com.ash.drishtiplatform.rachana", "1"), ("com.ash.drishtiplatform.lake", "1"), ("com.ash.drishtiplatform.tools", "1")):
        _installed(local, group, version)
    return root, local


def _exec_jar(path, libs):
    with zipfile.ZipFile(path, "w") as z:
        for name, data in libs.items():
            z.writestr(f"BOOT-INF/lib/{name}", data)
    return path


def test_the_framework_tier_copies_the_test_jars_that_the_modules_build(tmp_path):
    root, local = _framework_root(tmp_path)
    jar = _exec_jar(tmp_path / "exec.jar", {"drishti-server-1.2.3.jar": b"s"})
    written = sdkbuild.assemble(root, tmp_path / "sdk", jar, lenient=True, local_repo=local, framework=True)
    base = tmp_path / "sdk" / "repo" / "com" / "ash" / "drishtiplatform" / "framework"
    assert (base / "bb" / "1.2.3" / "bb-1.2.3-tests.jar").is_file()
    assert (base / "aa" / "1.2.3" / "aa-1.2.3.jar").is_file()
    assert not (base / "aa" / "1.2.3" / "aa-1.2.3-tests.jar").exists()
    assert "README.md" in written and "lockstep" in (tmp_path / "sdk" / "README.md").read_text().lower()


def test_the_framework_tier_installs_the_stamped_module_parent_into_the_local_repository_it_was_given(tmp_path):
    """drishti-api's own build installs drishti-module-parent with drishti.framework.version unset; the SDK build puts the stamped one over it."""
    root, local = _framework_root(tmp_path)
    jar = _exec_jar(tmp_path / "exec.jar", {"drishti-server-1.2.3.jar": b"s"})
    sdkbuild.assemble(root, tmp_path / "sdk", jar, lenient=True, local_repo=local, framework=True)
    poms = list(local.rglob("drishti-module-parent-*.pom"))
    assert poms, "no drishti-module-parent pom in the local repository"
    for pom in poms:
        text = pom.read_text(encoding="utf-8")
        assert "unset-run-the-sdk-build" not in text and "<drishti.framework.version>1.2.3<" in text


def test_the_framework_tier_takes_every_jar_the_exec_jar_carries_from_it_not_from_a_later_build(tmp_path):
    root, local = _framework_root(tmp_path)
    jar = _exec_jar(tmp_path / "exec.jar", {"drishti-server-1.2.3.jar": b"the exec jar's build", "aa-1.2.3.jar": b"x"})
    sdkbuild.assemble(root, tmp_path / "sdk", jar, lenient=True, local_repo=local, framework=True)
    base = tmp_path / "sdk" / "repo" / "com" / "ash" / "drishtiplatform" / "framework"
    assert (base / "drishti-server" / "1.2.3" / "drishti-server-1.2.3.jar").read_bytes() == b"the exec jar's build"
    assert (base / "drishti-server" / "1.2.3" / "drishti-server-1.2.3-tests.jar").read_bytes() == b"t"
    assert (base / "aa" / "1.2.3" / "aa-1.2.3.jar").read_bytes() == b"j"      # only the framework's drishti-* jars come out of the exec jar


def test_the_framework_tier_needs_the_exec_jar_and_refuses_one_without_the_server_jar(tmp_path):
    import pytest
    root, local = _framework_root(tmp_path)
    with pytest.raises(sdkbuild.LaunchError, match="exec jar"):
        sdkbuild.assemble(root, tmp_path / "sdk", None, lenient=True, local_repo=local, framework=True)
    other = _exec_jar(tmp_path / "other.jar", {"drishti-server-9.9.9.jar": b"s"})
    with pytest.raises(sdkbuild.LaunchError, match="carries no drishti-server-1.2.3.jar"):
        sdkbuild.assemble(root, tmp_path / "sdk", other, lenient=True, local_repo=local, framework=True)


def test_two_builds_are_refused():
    import pytest
    import tempfile
    with tempfile.TemporaryDirectory() as d:
        tmp = Path(d)
        repo = tmp / "repo"
        sdk_jar = repo / "com" / "ash" / "drishtiplatform" / "framework" / "drishti-server" / "1.2.3" / "drishti-server-1.2.3.jar"
        sdk_jar.parent.mkdir(parents=True)
        sdk_jar.write_bytes(b"a later build")
        jar = _exec_jar(tmp / "exec.jar", {"drishti-server-1.2.3.jar": b"the exec jar's build"})
        with pytest.raises(sdkbuild.LaunchError, match="two builds"):
            sdkbuild.check_one_build(jar, repo, "1.2.3")


def test_the_module_parent_is_published_by_both_sdk_builds():
    """The parent pom of a module project goes into the SDK's own repository, in the product SDK and in the framework one (MM02)."""
    assert (sdkbuild.API_MARK + "java/drishti-module-parent", "drishti-module-parent", "pom") in sdkbuild.ARTIFACTS
    assert any(a == "drishti-module-parent" for _, a, _ in sdkbuild.framework_artifacts(ROOT))


def test_the_module_parent_names_the_api_it_compiles_against_with_its_own_version():
    """The parent's version (the property revision) and the API's (drishti.api.version) are written out and equal: one change flips both at the
    freeze; a module project's own -Drevision does not move the API it compiles against."""
    pom = (api_home.home() / "java" / "drishti-module-parent" / "pom.xml").read_text(encoding="utf-8")
    rev = re.search(r"<revision>([^<]+)</revision>", pom).group(1)
    assert re.search(r"<drishti\.api\.version>([^<]+)</drishti\.api\.version>", pom).group(1) == rev
    assert "<version>${revision}</version>" in pom and "<drishti.framework.version>" in pom


def test_the_module_parent_passes_the_modules_path_to_conformance():
    pom = (api_home.home() / "java" / "drishti-module-parent" / "pom.xml").read_text(encoding="utf-8")
    assert "<argument>--modules-path</argument><argument>${drishti.modules.path}</argument>" in pom
    assert "<drishti.modules.path>${drishti.modules.repo.dmod},${drishti.home}/modules</drishti.modules.path>" in pom


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]


def test_the_harness_folder_carries_every_module_the_harness_imports(tmp_path):
    """<home>/sdk/harness runs alone: the start harness and each repository module it imports (at any depth, a function's own import too)."""
    root = tmp_path / "r"
    (root / "tools" / "launch").mkdir(parents=True)
    (root / "tools" / "sdk_harness.py").write_text("import json\nif True:\n    import javacmd\n")
    (root / "tools" / "javacmd.py").write_text("import os\ndef f():\n    import procs\n")
    (root / "tools" / "launch" / "procs.py").write_text("import hostaddr\n")
    (root / "tools" / "hostaddr.py").write_text("from pathlib import Path\n")
    (root / "tools" / "unused.py").write_text("")
    names = sorted(p.name for p in sdkbuild.harness_files(root))
    assert names == ["hostaddr.py", "javacmd.py", "procs.py", "sdk_harness.py"]


def test_the_real_harness_closure_holds_javacmd():
    names = {p.name for p in sdkbuild.harness_files(ROOT)}
    assert {"sdk_harness.py", "javacmd.py"} <= names, names
