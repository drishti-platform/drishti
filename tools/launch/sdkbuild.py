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

"""``drishti.py build sdk``: the Module SDK folder of an install, ``<home>/sdk`` (docs/architecture/KERNEL_AND_MODULES.md section 8).

A third party builds a module from this folder alone, with no kernel source::

    <home>/sdk/repo/                     a Maven file repository: the kernel API (drishti-kernel-api and what it needs), the product's
                                         parent pom, drishti-module-parent and the archetype
    <home>/sdk/repo/com/ash/drishtiplatform/{rachana,lake,tools,math,ai,api,engines,events}/   the pinned Drishti products: every jar and pom of
                                         the version the product's pom pins, copied from the local Maven repository (the owner installs a
                                         released product there from its tag) - one rule for all, never a build of them here. The folder is
                                         complete: every Drishti artifact a pom in it names is in it too (``check_complete``), so a module builds
                                         with an empty local Maven repository
    <home>/sdk/repo/com/ash/drishtiplatform/framework/     with ``--framework``: every artifact of the reactor (the lockstep tier), and the ``-tests`` jar of each
                                         module that builds one (drishti-engine, drishti-server); an application builds against that exact revision.
                                         Every jar the install's exec jar carries is copied out of it (one build: the SDK's drishti-server jar
                                         is checked to be the exec jar's, byte for byte), the rest from the reactor's target/
    <home>/sdk/settings.xml              a Maven settings file naming that repository by its absolute path (``mvn -s``)
    <home>/sdk/drishti-module-parent/    the parent pom a module project names as its parent (relativePath), beside its repository
    <home>/sdk/kernel-libraries.txt      the libraries the kernel ships (META-INF/drishti/kernel-libraries.txt of the server jar in <home>/lib); the
                                         parent pom manages every one of them at the kernel's version, scope ``provided``
    <home>/sdk/typings/                  the Drishti Elements and renderer ``.d.ts`` files (the newest vendored release)
    <home>/sdk/schemas/                  the JSON schemas the product ships (``contract.schema.json``)
    <home>/sdk/harness/sdk_harness.py    the start harness (tools/sdk_harness.py): boots an install with one module and checks what came up, so a
                                         domain application's repository tests its own start against this framework version
                                         (with every repository module it imports beside it: javacmd.py, procs.py, ...)

Maven builds the jars (``package``, never ``install``: nothing goes into ~/.m2); this file copies the jar and the flattened pom (the one
version, ``${revision}``, resolved) of each artifact into the repository's layout. The repository is rewritten whole each time."""
from __future__ import annotations

import re
import shutil
import subprocess
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path

import api_home
import procs
from procs import LaunchError, say

#: the artifacts of the SDK: (module folder under the repository root, artifactId, packaging); the pom of the product's parent comes with them
#: a folder that starts with this mark is under the drishti-api checkout (tools/api_home.py), not under the repository root
API_MARK = "@api/"
ARTIFACTS = (("", "drishti-parent", "pom"),
             (API_MARK + "java/drishti-api", "drishti-plugin-api", "jar"),
             (API_MARK + "java/drishti-plugin-kit", "drishti-plugin-kit", "jar"),
             ("kernel/drishti-common", "drishti-common", "jar"),
             (API_MARK + "java/drishti-kernel-api", "drishti-kernel-api", "jar"),
             (API_MARK + "java/drishti-analytics-api", "drishti-analytics-api", "jar"),
             ("lake/drishti-lake-host", "drishti-lake-host", "jar"),
             ("testing/drishti-testkit", "drishti-testkit", "jar"),
             (API_MARK + "java/drishti-module-parent", "drishti-module-parent", "pom"),
             (API_MARK + "java/drishti-module-archetype", "drishti-module-archetype", "jar"))
#: SDK artifacts that ship but are outside the frozen API promise (an implementation kit for plugin authors; what the test kit needs to resolve)
OUTSIDE_PROMISE = ("drishti-plugin-kit", "drishti-lake-host")
#: the parent pom's property the SDK build writes the framework revision into (the server jar and the test kit a module runs on)
FRAMEWORK_VERSION_PROPERTY = "drishti.framework.version"
#: the reactor folders ``--framework`` leaves out: the application modules (they are not the framework's surface), the distribution
#: and the packaging of the install (the exec jar comes from the install itself), the examples, the integration tests and the benchmarks
FRAMEWORK_SKIP = ("modules/", "packaging/", "examples/", "testing/drishti-it", "testing/drishti-modules-it", "testing/drishti-benchmarks")
GROUP = "com.ash.drishtiplatform.framework"
FLATTENED = "drishti-flattened-pom.xml"
#: where the generated list of the kernel's libraries is in the server jar, and where it goes in the SDK
KERNEL_LIBRARIES = "META-INF/drishti/kernel-libraries.txt"
#: the marker in drishti-module-parent's dependencyManagement where the kernel's libraries are written
MANAGED_MARKER = "<!-- drishti-kernel-libraries -->"
#: the typings and schemas of the repository that go into the SDK: (source folder or file, SDK folder)
TYPINGS_ELEMENTS = "vendor/drishti-elements"
TYPINGS_RENDER = "drishti-console/web/static/render"
#: the pinned products carried in repo/: (the property of the root pom that pins the version, the Maven group path; every artifact of the group)
PINNED_PRODUCTS = (("drishti.rachana.version", "com.ash.drishtiplatform.rachana"),
                   ("drishti.lake.version", "com.ash.drishtiplatform.lake"),
                   ("drishti.tools.version", "com.ash.drishtiplatform.tools"),
                   ("drishti.math.version", "com.ash.drishtiplatform.math"),
                   ("drishti.ai.version", "com.ash.drishtiplatform.ai"),
                   ("drishti.api.version", "com.ash.drishtiplatform.api"),
                   ("drishti.api.version", "com.ash.drishtiplatform.api.engine"),
                   ("drishti.engines.version", "com.ash.drishtiplatform.engines"),
                   ("drishti.events.version", "com.ash.drishtiplatform.events"))
#: the groups of Drishti's own artifacts: no public repository has them, so the SDK must
OWN_GROUPS = "com.ash.drishtiplatform."
#: the files of a version folder that are not part of the repository (Maven's bookkeeping; a stand-alone command, the
#: classifier cli of any product: today the engine kit's two, 170 MB, which no module builds against)
_SKIP = re.compile(r"(_remote\.repositories|maven-metadata.*\.xml.*|.*\.lastUpdated|resolver-status\.properties|.*-(sources|javadoc|tests|cli)\.jar.*)$")
SCHEMAS = (("tools/contracts.schema.json", "contract.schema.json"),)


def maven_projects(artifacts=None) -> str:
    """The ``-pl`` list that builds every SDK artifact of this repository's reactor (and what they need); the drishti-api ones are built in
    its own reactor (``api_projects``)."""
    return ",".join(":" + a for rel, a, _ in (artifacts or ARTIFACTS) if a != "drishti-parent" and not rel.startswith(API_MARK))


def api_projects(artifacts=None) -> str:
    """The ``-pl`` list of the SDK artifacts that are drishti-api's (built by ``mvn -f <drishti-api>/java/pom.xml``)."""
    return ",".join(":" + a for rel, a, _ in (artifacts or ARTIFACTS) if rel.startswith(API_MARK))


def coordinates(folder: Path, framework_version: str) -> tuple:
    """``(groupId, version)`` of the artifact whose project is ``folder``: read from its pom (the parent's group and version when it names none; a
    ``${revision}`` is the framework's, or the pom's own ``<revision>`` property)."""
    root = ET.parse(folder / "pom.xml").getroot()
    ns = root.tag[:root.tag.index("}") + 1] if root.tag.startswith("{") else ""
    parent = root.find(f"{ns}parent")
    group = (root.findtext(f"{ns}groupId") or (parent.findtext(f"{ns}groupId") if parent is not None else None) or GROUP).strip()
    version = (root.findtext(f"{ns}version") or (parent.findtext(f"{ns}version") if parent is not None else None) or framework_version).strip()
    if version == "${revision}":
        props = root.find(f"{ns}properties")
        own = props.findtext(f"{ns}revision") if props is not None else None
        version = own.strip() if own else framework_version
    return group, version


def artifact_folder(root: Path, rel: str) -> Path:
    """The folder of one artifact: under the repository root, or (``API_MARK``) under the drishti-api checkout named by DRISHTI_API_HOME."""
    if rel.startswith(API_MARK):
        return api_home.home() / rel[len(API_MARK):]
    return root / rel if rel else root


def framework_artifacts(root: Path) -> tuple:
    """The artifacts of ``build sdk --framework``: every module of the reactor (the root pom's ``<modules>``) bar ``FRAMEWORK_SKIP``, as
    ``(folder, artifactId, packaging)`` like ``ARTIFACTS``, the parent pom first. Read from the poms, so a module added later is carried at once."""
    text = (root / "pom.xml").read_text(encoding="utf-8")
    block = re.search(r"<modules>(.*?)</modules>", text, re.S)
    out = [("", "drishti-parent", "pom")]
    for rel in re.findall(r"<module>([^<]+)</module>", block.group(1) if block else ""):
        rel = rel.strip()
        if rel.startswith(FRAMEWORK_SKIP):
            continue
        out.extend(_module_artifacts(root, rel))
    # the drishti-api artifacts the server is built on are lockstep too (the promised ones, from ARTIFACTS), found once
    have = {a for _, a, _ in out}
    out.extend(e for e in ARTIFACTS if e[0].startswith(API_MARK) and e[1] not in have)
    return tuple(out)


def _module_artifacts(root: Path, rel: str) -> list:
    """One reactor module as ``(folder, artifactId, packaging)``; an aggregator (packaging pom with its own ``<modules>``, the capability jars'
    ``capabilities/pom.xml``) is followed by its modules, so each capability jar is an SDK artifact."""
    pom = ET.parse(root / rel / "pom.xml").getroot()
    ns = pom.tag[:pom.tag.index("}") + 1] if pom.tag.startswith("{") else ""
    packaging = (pom.findtext(f"{ns}packaging") or "jar").strip()
    out = [(rel, pom.findtext(f"{ns}artifactId").strip(), packaging)]
    children = pom.find(f"{ns}modules")
    if packaging == "pom" and children is not None:
        for m in children.findall(f"{ns}module"):
            out.extend(_module_artifacts(root, f"{rel}/{m.text.strip()}"))
    return out


def stamp_framework_version(pom: str, version: str) -> str:
    """The module parent's property ``drishti.framework.version`` set to the framework revision the SDK is built from."""
    return re.sub(rf"(<{re.escape(FRAMEWORK_VERSION_PROPERTY)}>)[^<]*(</)", lambda m: m.group(1) + version + m.group(2), pom, count=1)


def _pom_text(folder: Path, version: str, framework_version: str | None = None) -> str:
    """The pom to publish: the flattened one where the build made it, else the project's own with ``${revision}`` resolved (to the artifact's
    ``version``); the module parent also gets the framework revision it runs on (``framework_version``)."""
    flat = folder / "target" / FLATTENED
    text = (flat if flat.is_file() else folder / "pom.xml").read_text(encoding="utf-8")
    text = text.replace("${revision}", version)
    return stamp_framework_version(text, framework_version) if framework_version else text


def _version(root: Path) -> str:
    m = re.search(r"-Drevision=(\S+)", (root / ".mvn" / "maven.config").read_text(encoding="utf-8"))
    if not m:
        raise LaunchError(f"{root}/.mvn/maven.config names no -Drevision: the SDK has no version")
    return m.group(1)


def configured_maven_repository(env: dict | None = None) -> Path | None:
    """The local Maven repository the environment names, or None: ``DRISHTI_LOCAL_MAVEN_REPO``, else the ``-Dmaven.repo.local`` of ``MAVEN_ARGS`` or
    ``MAVEN_OPTS`` (the drill sets the latter). Never ``~/.m2``."""
    import os
    env = os.environ if env is None else env
    if env.get("DRISHTI_LOCAL_MAVEN_REPO"):
        return Path(env["DRISHTI_LOCAL_MAVEN_REPO"]).expanduser()
    for name in ("MAVEN_ARGS", "MAVEN_OPTS"):
        m = re.search(r"-Dmaven\.repo\.local=(\S+)", env.get(name, ""))
        if m:
            return Path(m.group(1)).expanduser()
    return None


def local_maven_repository(env: dict | None = None) -> Path:
    """The local Maven repository the pinned products are taken from: ``configured_maven_repository``, else ``~/.m2/repository`` (the owner's
    interactive default; a drill or lane always configures one)."""
    return configured_maven_repository(env) or Path.home() / ".m2" / "repository"


def pinned_versions(root: Path) -> dict[str, str]:
    """The group path to the version the root pom pins, for each group of the pinned products."""
    text = (root / "pom.xml").read_text(encoding="utf-8")
    out = {}
    for prop, group in PINNED_PRODUCTS:
        m = re.search(rf"<{re.escape(prop)}>([^<]+)</{re.escape(prop)}>", text)
        if not m:
            raise LaunchError(f"{root}/pom.xml does not pin {prop}: the SDK cannot name the version of {group}")
        out[group] = m.group(1).strip()
    return out


def copy_pinned_products(root: Path, repo: Path, local: Path) -> list[str]:
    """Copies every artifact (jar and pom) of the pinned products, at the pinned version, from the local Maven repository into the SDK's
    ``repo/`` in the same layout; the files written, repository-relative. A product not installed there is refused by name; an artifact the SDK
    build has already written (drishti-api's, from its own build) is left as it is."""
    written = []
    for group, version in pinned_versions(root).items():
        base = local.joinpath(*group.split("."))
        folders = sorted(d / version for d in base.iterdir() if (d / version).is_dir()) if base.is_dir() else []
        if not folders:
            raise LaunchError(f"{group} {version} is not in the local Maven repository {local}: install the product's release there from its tag "
                              f"(or set DRISHTI_LOCAL_MAVEN_REPO) and build the SDK again")
        for folder in folders:
            if (repo / folder.relative_to(local)).is_dir():
                continue
            for src in sorted(p for p in folder.iterdir() if p.is_file() and not _SKIP.match(p.name)):
                rel = src.relative_to(local)
                (repo / rel).parent.mkdir(parents=True, exist_ok=True)
                shutil.copy2(src, repo / rel)
                written.append(rel.as_posix())
    return written


class _Pom:
    """What :func:`missing_artifacts` needs of one pom of the SDK's repository, its parent's and imported properties and versions included."""

    def __init__(self, repo: Path, coords: tuple, seen: dict):
        seen[coords] = self
        root = ET.parse(pom_path(repo, coords)).getroot()
        self.needs: list[tuple] = []          # (group, artifact, version) of the parent, the imported boms and the dependencies a build resolves
        self.props: dict[str, str] = {}
        self.managed: dict[tuple, str] = {}
        parent = root.find("{*}parent")
        if parent is not None:
            up = tuple((parent.findtext("{*}" + k) or "").strip() for k in ("groupId", "artifactId", "version"))
            self.needs.append(up)
            self._inherit(repo, up, seen, props=True)
            self.props["project.parent.version"] = up[2]
        own = root.find("{*}properties")
        self.props.update({e.tag.split("}")[-1]: (e.text or "").strip() for e in (own if own is not None else []) if isinstance(e.tag, str)})
        self.props.update({"project.groupId": coords[0], "project.version": coords[2]})
        for d in root.findall("{*}dependencyManagement/{*}dependencies/{*}dependency"):
            c = self._coords(d)
            if d.findtext("{*}scope") == "import":
                self.needs.append(c)
                self._inherit(repo, c, seen, props=False)
            else:
                self.managed[c[:2]] = c[2]
        for d in root.findall("{*}dependencies/{*}dependency"):
            if (d.findtext("{*}scope") or "").strip() != "test" and (d.findtext("{*}optional") or "").strip() != "true":   # never resolved by who uses it
                c = self._coords(d)
                self.needs.append((c[0], c[1], c[2] or self.managed.get(c[:2], "")))

    def _inherit(self, repo, coords, seen, props):
        if not coords[0].startswith(OWN_GROUPS) or not pom_path(repo, coords).is_file():
            return
        up = seen.get(coords) or _Pom(repo, coords, seen)
        self.managed.update(up.managed)
        if props:
            self.props.update(up.props)

    def _coords(self, d) -> tuple:
        def value(tag):
            text = (d.findtext("{*}" + tag) or "").strip()
            for _ in range(8):
                text = re.sub(r"\$\{([^}]+)\}", lambda m: self.props.get(m.group(1), m.group(0)), text)
            return text
        return value("groupId"), value("artifactId"), value("version")


def pom_path(repo: Path, coords: tuple) -> Path:
    group, artifact, version = coords
    return repo.joinpath(*group.split("."), artifact, version, f"{artifact}-{version}.pom")


def missing_artifacts(repo: Path) -> list[str]:
    """Every Drishti artifact that a pom of ``repo`` names (as parent, imported bom or dependency, test scope and optional ones left out) and ``repo`` does not hold, as
    ``group:artifact:version (named by artifact)``. Read from the poms alone: what Maven would ask another repository for."""
    out, seen = set(), {}
    for pom in sorted(repo.rglob("*.pom")):
        folder = pom.parent
        coords = (".".join(folder.parent.parent.relative_to(repo).parts), folder.parent.name, folder.name)
        for need in (seen.get(coords) or _Pom(repo, coords, seen)).needs:
            if need[0].startswith(OWN_GROUPS) and not pom_path(repo, need).is_file():
                out.add(f"{':'.join(need)} (named by {coords[1]})")
    return sorted(out)


def check_complete(repo: Path) -> None:
    """Refuses an SDK whose poms name a Drishti artifact it does not hold: such an SDK only builds a module on a machine that built the platform."""
    missing = missing_artifacts(repo)
    if missing:
        raise LaunchError(f"the SDK's repository {repo} is not complete, {len(missing)} Drishti artifact(s) are missing: " + "; ".join(missing))


def kernel_libraries(jar: Path | None) -> str | None:
    """The text of ``META-INF/drishti/kernel-libraries.txt`` of the server jar, or None when there is no jar (or it has no list)."""
    if jar is None or not jar.is_file():
        return None
    with zipfile.ZipFile(jar) as z:
        try:
            return z.read(KERNEL_LIBRARIES).decode("utf-8")
        except KeyError:
            return None


#: where a Spring Boot exec jar keeps its libraries
BOOT_LIB = "BOOT-INF/lib/"


def exec_jar_libs(exec_jar: Path | None) -> dict[str, str]:
    """``{jar file name: entry}`` of the framework jars (``drishti-*``) the exec jar carries. A ``--framework`` SDK needs the exec jar: without
    one it would ship jars of a build no install runs."""
    if exec_jar is None or not exec_jar.is_file():
        raise LaunchError("build sdk --framework ships the jars of the install's exec jar (one build), and there is no exec jar in <home>/lib: "
                          "python tools/drishti.py build jar, then build sdk --framework")
    with zipfile.ZipFile(exec_jar) as z:
        return {n[len(BOOT_LIB):]: n for n in z.namelist()
                if n.startswith(BOOT_LIB + "drishti-") and n.endswith(".jar") and "/" not in n[len(BOOT_LIB):]}


def check_one_build(exec_jar: Path, repo: Path, version: str) -> None:
    """The SDK's drishti-server jar is byte for byte the one inside the exec jar: an application's in-process tests then run the kernel its
    packaged tests run, and both take the modules stamped for that exec jar."""
    name = f"drishti-server-{version}.jar"
    sdk_jar = repo.joinpath(*GROUP.split("."), "drishti-server", version, name)
    with zipfile.ZipFile(exec_jar) as z:
        try:
            inside = z.read(BOOT_LIB + name)
        except KeyError:
            raise LaunchError(f"{exec_jar} carries no {name}: it is not the exec jar of revision {version}") from None
    if not sdk_jar.is_file() or sdk_jar.read_bytes() != inside:
        raise LaunchError(f"the SDK's {name} is not the one inside {exec_jar.name}: the SDK and the install would be two builds")


def managed_rows(text: str, already: str) -> str:
    """``dependencyManagement`` rows (scope ``provided``) for every ``group:artifact:version`` line of the kernel's list; a library the pom
    already manages is left to its own row."""
    rows = []
    for raw in text.splitlines():
        line = raw.strip()
        if not line or line.startswith("#"):
            continue
        coords = line.split()[0].split(":")
        if len(coords) != 3:
            raise LaunchError(f"{KERNEL_LIBRARIES}: not group:artifact:version: {line}")
        group, artifact, version = coords
        if f"<artifactId>{artifact}</artifactId>" in already and f"<groupId>{group}</groupId>" in already:
            continue
        rows.append(f"      <dependency><groupId>{group}</groupId><artifactId>{artifact}</artifactId><version>{version}</version>"
                    f"<scope>provided</scope></dependency>")
    return "\n".join(sorted(set(rows)))


def manage(pom: str, text: str | None) -> str:
    """The parent pom with the kernel's libraries managed at the kernel's versions (provided): the module compiles against the very copy
    the kernel runs with. Without the list the marker stays a comment."""
    if text is None or MANAGED_MARKER not in pom:
        return pom
    rows = managed_rows(text, pom)
    return pom.replace(MANAGED_MARKER, MANAGED_MARKER + "\n      <!-- generated by `drishti.py build sdk` from kernel-libraries.txt: do not edit -->\n" + rows, 1)


def _newest(folder: Path) -> Path | None:
    versions = [d for d in folder.iterdir() if d.is_dir()] if folder.is_dir() else []
    return max(versions, key=lambda d: tuple(int(x) if x.isdigit() else 0 for x in re.split(r"[.-]", d.name)), default=None)


def copy_typings_and_schemas(root: Path, sdk: Path) -> list[str]:
    """The Elements ``.d.ts`` files (every library of the newest vendored release) and the renderer's into ``typings/``, the product's JSON
    schemas into ``schemas/``; the files written, SDK-relative."""
    written = []
    elements = _newest(root / TYPINGS_ELEMENTS)
    for src in sorted(elements.rglob("*.d.ts")) if elements else []:
        rel = Path("typings") / "elements" / src.name
        (sdk / rel).parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(src, sdk / rel)
        written.append(rel.as_posix())
    render = _newest(root / TYPINGS_RENDER)
    for src in sorted(render.glob("*.d.ts")) if render else []:
        rel = Path("typings") / src.name
        (sdk / rel).parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(src, sdk / rel)
        written.append(rel.as_posix())
    for source, name in SCHEMAS:
        if (root / source).is_file():
            (sdk / "schemas").mkdir(parents=True, exist_ok=True)
            shutil.copy2(root / source, sdk / "schemas" / name)
            written.append(f"schemas/{name}")
    return written


def assemble(root: Path, sdk: Path, server_jar: Path | None = None, lenient: bool = False, local_repo: Path | None = None,
             framework: bool = False) -> list[str]:
    """Writes ``sdk`` (repo and parent folder) from the artifacts Maven built under ``root``; the files written, repository-relative.
    ``framework``: every reactor artifact (``framework_artifacts``), with the ``-tests`` jar of each module that builds one (the lockstep tier)."""
    version = _version(root)
    artifacts = framework_artifacts(root) if framework else ARTIFACTS
    # the lockstep tier is the exec jar's own build: a jar the exec jar carries is copied from it, never from a later build in target/
    # (a kernel jar of another build has another build.time and refuses every module packed for the exec jar)
    shipped = exec_jar_libs(server_jar) if framework else {}
    repo = sdk / "repo"
    if sdk.exists():
        shutil.rmtree(sdk)
    written = []
    for rel, artifact, packaging in artifacts:
        folder = artifact_folder(root, rel)
        group, ver = coordinates(folder, version) if rel.startswith(API_MARK) or artifact == "drishti-module-parent" else (GROUP, version)
        out = repo.joinpath(*group.split("."), artifact, ver)
        out.mkdir(parents=True, exist_ok=True)
        (out / f"{artifact}-{ver}.pom").write_text(_pom_text(folder, ver, version if artifact == "drishti-module-parent" else None), encoding="utf-8")
        written.append(f"{artifact}-{ver}.pom")
        if packaging == "jar":
            jar = folder / "target" / f"{artifact}-{ver}.jar"
            if jar.name in shipped:
                with zipfile.ZipFile(server_jar) as z:
                    (out / jar.name).write_bytes(z.read(shipped[jar.name]))
            elif not jar.is_file() and lenient:
                continue                       # no Maven run here: the jars the gate's build left are all there is (the archetype's is not among them)
            elif not jar.is_file():
                raise LaunchError(f"Maven finished but {jar} is not there")
            else:
                shutil.copy2(jar, out / jar.name)
            written.append(jar.name)
            tests = folder / "target" / f"{artifact}-{ver}-tests.jar"
            if framework and tests.is_file():      # the module's own pom builds it (maven-jar-plugin test-jar): drishti-engine and drishti-server
                shutil.copy2(tests, out / tests.name)
                written.append(tests.name)
    written.extend(copy_pinned_products(root, repo, local_repo if local_repo is not None else local_maven_repository()))
    parent = sdk / "drishti-module-parent"
    parent.mkdir(parents=True)
    # the folder's copy keeps ${revision} (a project that names it by relativePath says ${revision} too, the pom's own property: the API's
    # version); the framework revision a module runs on is written into the property drishti.framework.version
    raw = (artifact_folder(root, API_MARK + "java/drishti-module-parent") / "pom.xml").read_text(encoding="utf-8")
    libs = kernel_libraries(server_jar)
    pom = manage(stamp_framework_version(raw, version), libs)
    (parent / "pom.xml").write_text(pom, encoding="utf-8")
    if libs is not None:
        (sdk / "kernel-libraries.txt").write_text(libs, encoding="utf-8")
        written.append("kernel-libraries.txt")
        # the repository's own copy of the parent (a project that names it by version only finds this one) is managed the same way
        pgroup, pver = coordinates(artifact_folder(root, API_MARK + "java/drishti-module-parent"), version)
        rp = repo.joinpath(*pgroup.split("."), "drishti-module-parent", pver, f"drishti-module-parent-{pver}.pom")
        rp.write_text(manage(stamp_framework_version(rp.read_text(encoding="utf-8"), version), libs), encoding="utf-8")
    else:
        # no kernel library list: the repository's copy still carries the framework revision, never 'unset-run-the-sdk-build'
        pgroup, pver = coordinates(artifact_folder(root, API_MARK + "java/drishti-module-parent"), version)
        rp = repo.joinpath(*pgroup.split("."), "drishti-module-parent", pver, f"drishti-module-parent-{pver}.pom")
        if rp.is_file():
            rp.write_text(stamp_framework_version(rp.read_text(encoding="utf-8"), version), encoding="utf-8")
    if framework and local_repo is not None:
        # the stamped parent also goes into the local Maven repository the build was given: drishti-api's own build installs the same coordinates
        # with drishti.framework.version unset, and a module project that resolves its parent there would fail on it
        pgroup, pver = coordinates(artifact_folder(root, API_MARK + "java/drishti-module-parent"), version)
        rp = repo.joinpath(*pgroup.split("."), "drishti-module-parent", pver, f"drishti-module-parent-{pver}.pom")
        dest = local_repo.joinpath(*pgroup.split("."), "drishti-module-parent", pver, rp.name)
        dest.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(rp, dest)
        written.append(f"(local repository) {rp.name}")
    written.extend(copy_typings_and_schemas(root, sdk))
    (sdk / "harness").mkdir(parents=True, exist_ok=True)
    for src in harness_files(root):
        shutil.copy2(src, sdk / "harness" / src.name)
        written.append(f"harness/{src.name}")
    (sdk / "harness" / "leak-words.json").write_text(leak_words_json(root), encoding="utf-8")
    written.append("harness/leak-words.json")
    (sdk / "settings.xml").write_text(_settings(repo), encoding="utf-8")
    written.append("settings.xml")
    if framework:
        check_one_build(server_jar, repo, version)
    names = [a for _, a, _ in artifacts]
    (sdk / "README.md").write_text(_framework_readme(version, names) if framework else _module_readme(version, names), encoding="utf-8")
    written.append("README.md")
    return written


#: where a module the start harness imports may live in the repository (the harness folder of the SDK is flat: each one beside it)
HARNESS_SOURCES = ("tools", "tools/launch")


def harness_files(root: Path, entry: str = "sdk_harness.py") -> list[Path]:
    """The start harness and every repository module it imports, directly or through another, at any level of the file (a function's own
    ``import`` too): what ``<home>/sdk/harness`` must hold for ``python sdk_harness.py`` to run alone, outside the checkout. A name that is
    not a file under :data:`HARNESS_SOURCES` is the standard library's (or not ours) and is not copied."""
    import ast

    def find(name: str) -> Path | None:
        for folder in HARNESS_SOURCES:
            p = root / folder / f"{name}.py"
            if p.is_file():
                return p
        return None

    first = root / "tools" / entry
    out, todo, seen = [], [first], {first.stem}
    while todo:
        src = todo.pop(0)
        out.append(src)
        text = src.read_text(encoding="utf-8")
        tree = ast.parse(text) if text.strip() else ast.Module(body=[], type_ignores=[])
        for node in ast.walk(tree):
            names = ([a.name for a in node.names] if isinstance(node, ast.Import)
                     else [node.module] if isinstance(node, ast.ImportFrom) and node.module and not node.level else [])
            for name in names:
                top = name.split(".")[0]
                p = find(top)
                if p is not None and top not in seen:
                    seen.add(top)
                    todo.append(p)
    return out


def leak_words_json(root: Path) -> str:
    """The words a catalogue leak test looks for (tools/domain_foreign_words.yaml, the one reviewed list): ``identity`` = G20 tier 1 (what the
    framework and a finance-free application never show of Drishti Banking), ``foreign`` = G19 (what the finance application never shows of another
    application); each as [word, mode] with mode word | word_any | sub_any. Read by tools/sdk_harness.py ``--leak-class``."""
    import json
    import yaml
    w = yaml.safe_load((root / "tools" / "domain_foreign_words.yaml").read_text(encoding="utf-8"))
    t1, fr = w["tier1_identity"], w["foreign"]
    identity = [[x, "word"] for x in t1.get("as_written") or []] + [[x, "word_any"] for x in (t1.get("any_case") or []) + (t1.get("any_case_outside_data") or [])]
    foreign = [[x, "sub_any"] for x in fr.get("any_case") or []]
    return json.dumps({"identity": identity, "foreign": foreign}, indent=1) + "\n"


def _module_readme(version: str, artifacts: list[str]) -> str:
    """The README of the Module SDK (every ``build sdk`` without ``--framework``): what the folder holds and how to use it."""
    return (f"# Drishti Module SDK, revision {version}\n\n"
            f"Written by `python tools/drishti.py build sdk`.\n\n"
            f"- `repo/`: a Maven file repository with the artifacts a module builds against: {', '.join(f'`{a}`' for a in artifacts)}, "
            f"and the Drishti products at the versions the product pins.\n"
            f"- `settings.xml`: that repository by absolute path, for `mvn -s <this folder>/settings.xml verify`.\n"
            f"- `drishti-module-parent/`: the parent pom of a module project, for a `relativePath`.\n"
            f"- `typings/`, `schemas/` and `harness/`: the Elements and renderer typings, the JSON schemas and the module start harness.\n")


def _framework_readme(version: str, artifacts: list[str]) -> str:
    """The README of a ``--framework`` SDK: the promised surface, and the lockstep tier that is not promised."""
    promised = [a for _, a, _ in ARTIFACTS if a not in OUTSIDE_PROMISE]
    return (f"# Drishti SDK, framework tier, revision {version}\n\n"
            f"Written by `python tools/drishti.py build sdk --framework`.\n\n"
            f"## The promised surface\n\nThese artifacts keep their API across versions: {', '.join(f'`{a}`' for a in promised)}.\n\n"
            f"## Lockstep: exact version only\n\nEvery other artifact of the reactor is here too, with the `-tests` jar of each module that builds one "
            f"(`drishti-engine`, `drishti-server`). They are not an API. An application takes the framework's parent at exactly `-Drevision={version}` "
            f"and builds and tests against these jars; a different revision needs a new `build sdk --framework`.\n\n"
            f"Lockstep artifacts: {', '.join(f'`{a}`' for a in artifacts if a not in promised)}.\n")


def _settings(repo: Path) -> str:
    """A Maven settings file naming the repository by its absolute path: ``mvn -s <home>/sdk/settings.xml ...`` finds drishti-module-parent
    (a project's parent is looked up before its own repositories are read) and the kernel API, in a project that names no path."""
    return f"""<?xml version="1.0" encoding="UTF-8"?>
<!-- Written by `python tools/drishti.py build sdk`: the Module SDK's file repository, by absolute path. Use it as  mvn -s <this file> verify -->
<settings xmlns="http://maven.apache.org/SETTINGS/1.2.0">
  <profiles>
    <profile>
      <id>drishti-sdk</id>
      <activation><activeByDefault>true</activeByDefault></activation>
      <repositories>
        <repository><id>drishti-sdk</id><url>{repo.resolve().as_uri()}</url><snapshots><enabled>false</enabled></snapshots></repository>
      </repositories>
    </profile>
  </profiles>
</settings>
"""


def sdk_maven_command(home: Path, offline: bool, framework: bool, env: dict) -> list:
    """The Maven command that builds the SDK's jars of this repository's reactor. Every Maven call of the build names the repository the
    environment configures (``configured_maven_repository``: DRISHTI_LOCAL_MAVEN_REPO, else the MAVEN_ARGS/MAVEN_OPTS one) with
    ``-Dmaven.repo.local``; unset, Maven keeps its own default."""
    import envsetup
    artifacts = framework_artifacts(home) if framework else ARTIFACTS
    repo = configured_maven_repository(env)
    return [*envsetup.maven_command(home), "-q", *(["-o"] if offline else []), *([f"-Dmaven.repo.local={repo}"] if repo else []),
            "clean", "package", "-DskipTests", "-pl", maven_projects(artifacts), "-am"]


def sdk_api_maven_command(home: Path, offline: bool, env: dict) -> list:
    """The Maven command that builds the SDK's drishti-api artifacts, in the drishti-api reactor (found through DRISHTI_API_HOME)."""
    import envsetup
    repo = configured_maven_repository(env)
    return [*envsetup.maven_command(home), "-q", *(["-o"] if offline else []), *([f"-Dmaven.repo.local={repo}"] if repo else []),
            "-f", str(api_home.home() / "java" / "pom.xml"), "clean", "package", "-DskipTests", "-pl", api_projects(), "-am"]


def build_sdk(a, env: dict | None = None) -> int:
    """``drishti.py build sdk``: Maven builds the SDK's jars, then ``<home>/sdk`` is written (see the module's docstring)."""
    import os
    import javacmd
    env = dict(os.environ if env is None else env)
    if getattr(a, "maven_repo", None):
        env["DRISHTI_LOCAL_MAVEN_REPO"] = str(Path(a.maven_repo).expanduser().resolve())      # --maven-repo wins over the environment
    roots = javacmd.launch_roots(None, None, env, javacmd.settings()[1])
    home = roots["home"][0]
    sdk = Path(a.out).expanduser().resolve() if getattr(a, "out", None) else home / "sdk"
    framework = getattr(a, "framework", False)
    cmd = sdk_maven_command(home, a.offline, framework, env)
    say(f"building the SDK: {' '.join(cmd[-6:])}")
    no_maven = getattr(a, "no_maven", False)
    if framework and not a.dry_run:
        try:
            exec_jar_libs(javacmd.server_jar(None, home))
        except (javacmd.ResolveError, LaunchError) as e:
            say(f"build sdk --framework: {e}")
            return 1
    if a.dry_run:
        say(f"(dry run: nothing built) then {sdk} is written")
        return 0
    if not no_maven:
        java = javacmd.find_java(None, a.java_home, env)
        env["JAVA_HOME"] = javacmd.java_home_of(java)
        for step in (sdk_api_maven_command(home, a.offline, env), cmd):       # the API's artifacts first: the reactor's poms resolve them
            if subprocess.run(step, cwd=str(home), env=env).returncode:
                say("the build failed: see Maven's messages above")
                return 1
    try:
        jar = javacmd.server_jar(None, home)
    except javacmd.ResolveError:
        jar = None
        say(f"no server jar in {home / 'lib'}: the SDK has no kernel-libraries.txt (python tools/drishti.py build jar, then build sdk again)")
    files = assemble(home, sdk, jar, lenient=no_maven, local_repo=local_maven_repository(env), framework=framework)
    check_complete(sdk / "repo")
    say(f"{len(files)} file(s) in {sdk / 'repo'}; the parent pom in {sdk / 'drishti-module-parent'}")
    return 0
