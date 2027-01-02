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

"""No path of the product is taken from the process's working folder (docs/admin/CONFIGURATION.md, "Launch roots"; the owner's explicit-paths
rule). Every folder is an absolute setting or sits under a named root: the install folder (``drishti.home``), the configuration folder
(``drishti.config.dir``), the data folder (``drishti.data.dir``), the modules folder (``drishti.modules.home``); in Java through
``com.ash.drishtiplatform.api.pluginkit.Roots``, in a YAML default through ``${drishti.config.dir}``, ``${drishti.data.dir}``, ``${drishti.home}``.

The guard reads the main code of every Maven module (``*/src/main/java``) and the shipped YAML (the server's resources, ``config/``,
``modules/``) and fails, naming file:line, on:

- ``Path.of("x")``, ``Paths.get("x")``, ``new File("x")`` with a relative literal first argument;
- ``user.dir`` (the working folder by another name);
- a relative fallback of a path setting: ``getProperty("drishti.x.dir", "modules")``, ``getenv().getOrDefault("DRISHTI_X_DIR", "x")``,
  ``getOrDefault("--out", ".")``;
- ``"."`` or ``".."`` as any argument of ``Path.of``/``Paths.get``/``resolve``/``new File`` (``Path.of(x, "..", "..")`` climbs from wherever x is);
- ``Path.of(System.getProperty(..)).toAbsolutePath()`` (a relative setting would be the working folder's: use ``Roots.anchored``);
- a ``"./..."`` literal in Java code;
- a placeholder default that is relative: ``${x:./...}``, ``${x:../...}``, ``${x:.}``, ``${x:data/...}``, ``${x:config/...}``, ``${x:modules/...}``;
- a shipped YAML, JSON or properties value that is a bare relative folder of the install (``./x``, ``config/...``, ``data/...``, ``modules/...``).

ALLOWED lists the exceptions, each with its reason; a line not listed fails the gate."""
from __future__ import annotations

import re
import sys
from pathlib import Path

import pytest

pytestmark = pytest.mark.static

ROOT = Path(__file__).resolve().parents[2]

#: file -> (pattern text that may stay there, why). A finding is allowed when its line holds the text.
ALLOWED: dict[str, list[tuple[str, str]]] = {
    # the lake files' default root is matched as this exact text by the Python lake builders (tools/lake/demo.py, lakeconfig.py),
    # which substitute their own data folder for it; the server always has drishti.data.dir (LaunchRoots), so the default is never used there
    "config/lakes/": [("${drishti.data.dir}", "the lake builders' text")],
    "config/connectors.examples/": [("${drishti.data.dir}", "a copy-me example; the server resolves drishti.data.dir")],
    "config/lakes.examples/": [("${drishti.data.dir}", "a copy-me example; the server resolves drishti.data.dir")],
    "config/store.examples/": [("${drishti.data.dir}", "a copy-me example; the server resolves drishti.data.dir")],
    # the lake files shipped in the jars: the same text the lake builders substitute (above)
    "lake/drishti-lake-host/src/main/resources/drishti/lakes/": [("${drishti.data.dir}", "the lake builders' text")],
    "modules/banking/java/banking-service/src/main/resources/drishti/lakes/": [("${drishti.data.dir}", "the lake builders' text")],
    # a pack's own files (formats:, semantics:, help:) are relative to the pack folder (PackResolver), not the working folder
    "config/packs/": [(": config/", "relative to the pack folder")],
    # not paths of the server: a check that refuses '../' in an uploaded zip, and an xlsx part's relationship target
    "capabilities/drishti-cap-entitlements/src/main/java/com/ash/drishtiplatform/framework/server/profile/ProductionProfile.java": [('"drishti.engine-lib.trust", "folder"', "a trust mode that is named folder, not a path")],
    "capabilities/drishti-cap-rachana-host/src/main/java/com/ash/drishtiplatform/framework/server/design/PackFragment.java": [('contains("../")', "a zip-slip check")],
    "testing/drishti-testkit/src/main/java/com/ash/drishtiplatform/framework/testkit/s3/MinioServer.java": [('Path.of("")', "the test kit looks for the repository from its Maven module")],
    "config/store/store.yaml": [("${drishti.data.dir}", "the store file is also read by tools/storecli; the server resolves drishti.data.dir")],
    # benchmarks and the test kit run under Maven in their own module folder: their scratch is target/ there by design
    "testing/": [("Path.of(\"target\"", "a benchmark's or the test kit's scratch under its module's target/"),
                 ("Path.of(\"examples/packs", "a benchmark's fixture, run from the repository")],
    # a module's own files named relative to the module folder (module.yaml keys, packs' config) are resolved against that folder, not the
    # working folder: they are not install folders
    "modules/": [(": mappings/", "relative to the module folder"), (": console/", "relative to the module folder"),
                 (": data/", "relative to the module folder"), (": docs/", "relative to the module folder"), (": connectors/", "relative to the module folder"),
                 (": sutras/", "relative to the module folder"), (": packs/", "relative to the module folder"), (": blotters/", "relative to the module folder"),
                 (": ../", "relative to the module's help file"), (": config/", "a pack's own files, relative to the pack folder"),
                 # a connector setting's placeholder, resolved where the connector starts (ConnectorLayers, wip/i4-dailyfix's scope)
                 ("${DRISHTI_CACHE_ROOT:${drishti.data.dir}/cache}", "a connector setting, resolved by the connector layers"),
                 ("${DRISHTI_FILES_ROOT:${drishti.data.dir}/files}", "a copy-me connector example, resolved by the connector layers")],
    # an ES module import in the conformance check of module JavaScript, not a path of the server
    "kernel/drishti-module-runtime/src/main/java/com/ash/drishtiplatform/framework/module/conformance/ModuleConformance.java": [("startsWith(\"./\")", "an ES import specifier")],
}

JAVA_LITERAL_PATH = re.compile(r"""\b(?:Path\.of|Paths\.get|new\s+File)\(\s*"(?!/)(?![A-Za-z]:)([^"$]*)\"""")
DOT_LITERAL = re.compile(r'"\.\.?/[^"]*"')
USER_DIR = re.compile(r"""["']user\.dir["']""")
RELATIVE_DEFAULT = re.compile(r"\$\{[A-Za-z0-9_.\-]+:(?:\.{1,2}/|\.\}|(?:data|config|modules|plugins|sutras)/)")
RELATIVE_FALLBACK = re.compile(r"""(?:getProperty|getenv|getOrDefault|requireNonNullElse)\(\s*"(?:--[^"]*|(?:drishti\.|DRISHTI_)[^"]*"""
                               r"""(?:dir|root|path|home|file|folder|lib|DIR|ROOT|PATH|HOME|FILE|FOLDER|LIB)[^"]*)"\s*,\s*"(?!/)(?![A-Za-z]:)"""
                               r"""(?!(?:none|auto|off|on|true|false|\d+)")([^"$]+)"\s*\)""")
CLIMB = re.compile(r"""(?:Path\.of|Paths\.get|\.resolve|new\s+File)\([^;()]*"\.\.?"\s*[,)]""")
ABS_SETTING = re.compile(r"""(?:Path\.of|Paths\.get)\(\s*System\.(?:getProperty|getenv)\([^;]*?\)\s*\)\s*\.toAbsolutePath""")
JAVA_RULES = (JAVA_LITERAL_PATH, DOT_LITERAL, USER_DIR, RELATIVE_DEFAULT, RELATIVE_FALLBACK, CLIMB, ABS_SETTING)
YAML_RELATIVE_VALUE = re.compile(r"^\s*[A-Za-z0-9_.\-]+:\s*(?:\./|\.\./|config/|data/|modules/)[^\s#]*", re.M)


#: folders never read: build output, environments, the drill's and the tests' scratch
SKIP = {".git", "target", "node_modules", ".venv", "data", "__pycache__", ".claude"}  # IGNORE pattern: a user's own virtual environment in the tree is never scanned


def _ignored_dirs() -> set[Path]:
    """What git ignores (wholly ignored folders named once: the generated sdk/, a drill's data/): not source, not scanned. A checkout without .git (the drill's
    home copies) has no answer, so the folders git would ignore at the top (sdk/, the one place a build puts generated Java) are named here."""
    import subprocess
    try:
        out = subprocess.run(["git", "ls-files", "--others", "--ignored", "--exclude-standard", "--directory"], cwd=ROOT, capture_output=True, text=True,
                             timeout=60, check=True).stdout
        return {ROOT / line.rstrip("/") for line in out.splitlines() if line}
    except (OSError, subprocess.SubprocessError):
        return {ROOT / "sdk"}


_IGNORED: set[Path] = set()


def _walk(base: Path, suffixes: tuple) -> list[str]:
    out = []
    if not base.is_dir():
        return out
    for p in base.iterdir():
        if p.name in SKIP or p.is_symlink() or p in _IGNORED:
            continue
        if p.is_dir():
            out += _walk(p, suffixes)
        elif p.suffix in suffixes:
            out.append(p.relative_to(ROOT).as_posix())
    return out


def _files(kind: str) -> list[str]:
    """The files the guard reads, by walking the repository (a static test starts no process): main Java, or the shipped YAML."""
    global _IGNORED
    _IGNORED = _ignored_dirs()
    if kind == "java":
        return sorted(f for f in _walk(ROOT, (".java",)) if "/src/main/java/" in f)
    return sorted(f for f in _walk(ROOT, (".yaml", ".yml", ".json", ".properties"))
                  if "/src/main/resources/" in f or f.startswith(("config/", "modules/")))


def _allowed(path: str, line: str) -> bool:
    for prefix, items in ALLOWED.items():
        if path == prefix or (prefix.endswith("/") and path.startswith(prefix)):
            if any(text in line for text, _ in items):
                return True
    return False


def _code(line: str) -> str:
    """The line without a Java comment (a doc comment's line, or what follows //)."""
    s = line.strip()
    if s.startswith(("*", "/*", "//")):
        return ""
    return re.sub(r"\s//\s.*$", "", line)


def java_findings() -> list[str]:
    out = []
    for f in _files("java"):
        for n, line in enumerate((ROOT / f).read_text(encoding="utf-8").splitlines(), 1):
            code = _code(line)
            if not code:
                continue
            hits = [m.group(0) for r in JAVA_RULES for m in r.finditer(code)]
            if hits and not _allowed(f, line):
                out.append(f"{f}:{n}: {line.strip()[:160]}")
    return out


def yaml_findings() -> list[str]:
    out = []
    for f in _files("yaml"):
        if "/src/test/" in f:
            continue
        for n, line in enumerate((ROOT / f).read_text(encoding="utf-8").splitlines(), 1):
            code = line.split(" #", 1)[0]
            if code.lstrip().startswith("#"):
                continue
            if (RELATIVE_DEFAULT.search(code) or YAML_RELATIVE_VALUE.search(code)) and not _allowed(f, line):
                out.append(f"{f}:{n}: {line.strip()[:160]}")
    return out


def test_no_main_code_takes_a_path_from_the_working_folder():
    found = java_findings()
    assert not found, ("paths relative to the working folder in main code (use com.ash.drishtiplatform.api.pluginkit.Roots, or an absolute setting):\n"
                       + "\n".join(found))


def test_no_shipped_yaml_defaults_a_path_to_the_working_folder():
    found = yaml_findings()
    assert not found, ("relative path defaults in shipped YAML (use ${drishti.config.dir}, ${drishti.data.dir}, ${drishti.home}):\n"
                       + "\n".join(found))


@pytest.mark.parametrize("text, hit", [
    ('Path p = Path.of("config", "x");', True),
    ('Path p = Path.of("/abs/x");', False),
    ('String d = "./data";', True),
    ('@Value("${drishti.x:./config/y}") String y', True),
    ('@Value("${drishti.x:${drishti.config.dir}/y}") String y', False),
    ('String w = System.getProperty("user.dir");', True),
    ('Path p = Path.of(Roots.config("bi"));', False),
    ('Path.of(System.getProperty("drishti.modules.home", "modules"), "banking")', True),
    ('env.getProperty("drishti.feeds.root", ".")', True),
    ('System.getenv().getOrDefault("DRISHTI_EXTERNAL_LIB", "external_lib")', True),
    ('env.getProperty("drishti.packs.watch", "auto")', False),
    ('f.getOrDefault("dir", "desc")', False),
    ('Path up = base.resolve("..");', True),
    ('Path up = Path.of(x, "..", "..");', True),
    ('Path p = Path.of(System.getProperty("drishti.x.dir")).toAbsolutePath();', True),
    ('name.startsWith(".") || p.resolve("module.yaml")', False),
])
def test_the_guard_sees_what_it_should(text, hit):
    code = _code(text)
    found = any(r.search(code) for r in JAVA_RULES)
    assert found is hit, text


# --- machine paths in shipped launchers, scripts and docs (the owner's rule, 2026-12-06: no fixed folders; everything is config or environment) ---
import os as _os
import re as _re

#: what a shipped launcher, script, config default or document may not contain: a user-home or machine path of a developer's computer
#: (``~/x``, ``$HOME/x``, ``%USERPROFILE%\x``, ``/home/<name>``, ``/Users/<name>``, ``C:\Users``), the developer folders (``IdeaProjects``,
#: ``bench-scratch``), a sibling checkout reached as ``../drishti...`` (not this repository's own ``../drishti-plugin-*``, ``drishti-sdk`` and ``drishti-console`` folders), and ``Path.home()`` in code. A folder is named by its setting or
#: environment variable (``DRISHTI_HOME``, ``DRISHTI_FRAMEWORK``, ``DRISHTI_LOCAL_MAVEN_REPO``, ...) or written as a ``<placeholder>``.
MACHINE_PATH = _re.compile(
    r"""(?<![A-Za-z0-9_.\-/~])(~|\$HOME|\$\{HOME\}|%USERPROFILE%|\$USER_HOME\$)(?=/|\\(?!\|))"""
    r"""|(?<![A-Za-z0-9_])/home/(?!role|fact|market|trading|cards|search|disclaimer|landing|api)[a-z<{]|/Users/[a-z<]|C:[\\/]+Users"""
    r"""|IdeaProjects|bench-scratch"""
    r"""|(?<![A-Za-z0-9_-])\.\./drishti(?:-(?!plugin-|sdk\b|console\b)[a-z]+\b|(?=[/ `'")]|$))"""
    r"""|Path\.home\(\)""")
#: a location an operating-system tool or a shell chose, not a Drishti folder (shown as the tool's own convention)
OS_LOCATION = _re.compile(
    r"~/\.(bashrc|zshrc|profile|aws|ssh|gitconfig|local/share/bash-completion|local/lib|config/(systemd|pip))|~/Library/LaunchAgents"
    r"|%USERPROFILE%\\\.m2\\settings|%APPDATA%")
MACHINE_SUFFIXES = (".md", ".py", ".sh", ".ps1", ".cmd", ".bat", ".xml", ".code-workspace", ".yaml", ".yml", ".ini", ".env", ".args", ".properties",
                    ".toml", ".cfg", ".txt")
#: history and vendored or generated content: not scanned
MACHINE_SKIP = _re.compile(r"(^|/)(CHANGELOG|RELEASE_NOTES)\.md$|(^|/)vendor/|^data/|^lib/|/testdata/|^docs/products/|/web/static/|/src/test/|(^|/)tests?/|"
                           r"(^|/)(test_[^/]*|conftest)\.py$|\.d\.ts$")
#: file -> why the machine path there is genuine (a documented default anchored to a named root, or another tool's own text); a file not listed fails
MACHINE_ALLOWED: dict[str, str] = {
    'tools/drillkit/drill_preflight.py': "the drill tooling's documented lock folder of heavy.sh (the lane scheduler's own folder, read-only here), named in the docstring and the constant",
    'docs/architecture/TEST_HARNESS.md': "names heavy.sh's lock folder, the lane scheduler's own (the drill tooling reads it)",
    'tools/launch/serverstart.py': "setup's documented default in the user's home folder (settings folder, wheels folder), each overridden by --envs-dir, --settings, --wheels or DRISHTI_WHEELS",
    'tools/launch/launchrun.py': "setup's documented default in the user's home folder (settings folder, wheels folder), each overridden by --envs-dir, --settings, --wheels or DRISHTI_WHEELS",
    'drishti-console/run_drishti_web.py': "setup's documented default in the user's home folder (settings folder, wheels folder), each overridden by --envs-dir, --settings, --wheels or DRISHTI_WHEELS",
    'tools/docs/dup_check.py': 'a regular expression that matches paths in text, not a path',
    'mvnw.cmd': "the upstream Maven wrapper script (Maven's own default home)",
    'pom.xml': "drishti.engines.home: a pom property whose default is the platform folder's sibling checkout; -Ddrishti.engines.home overrides it",
    '.github/workflows/fast.yml': "the CI runner's own caches and clones (the runner's workspace, not a developer machine)",
    '.github/workflows/windows.yml': "the CI runner's own clones (the runner's workspace, not a developer machine)",
    'tools/launch/envsetup.py': "setup's documented default in the user's home folder (settings folder, wheels folder), each overridden by --envs-dir, --settings, --wheels or DRISHTI_WHEELS",
    'tools/launch/launchcli.py': "setup's documented default in the user's home folder (settings folder, wheels folder), each overridden by --envs-dir, --settings, --wheels or DRISHTI_WHEELS",
    'tools/launch/pylibs.py': "setup's documented default in the user's home folder (settings folder, wheels folder), each overridden by --envs-dir, --settings, --wheels or DRISHTI_WHEELS",
    'tools/launch/launchers.py': "setup's documented default in the user's home folder (settings folder, wheels folder), each overridden by --envs-dir, --settings, --wheels or DRISHTI_WHEELS",
    'tools/drishti.py': "setup's documented default in the user's home folder (settings folder, wheels folder), each overridden by --envs-dir, --settings, --wheels or DRISHTI_WHEELS",
    'tools/javacmd.py': "setup's documented default in the user's home folder (settings folder, wheels folder), each overridden by --envs-dir, --settings, --wheels or DRISHTI_WHEELS",
    'tools/launch/sdkbuild.py': "reads Maven's default local repository only when DRISHTI_LOCAL_MAVEN_REPO and -Dmaven.repo.local are both unset; never writes it",
    'tools/testneeds.py': "refuses a test run whose Maven repository is under the user's own ~/.m2 (never read or written)",
    'tools/calcruntime.py': 'a per-user cache default (XDG-style), overridden by its option or environment variable',
    'tools/realdata/realdata.py': 'a per-user cache default (XDG-style), overridden by its option or environment variable',
    'tools/browser/webkit_env.py': 'a per-user cache default (XDG-style), overridden by its option or environment variable',
}


def _git_ignored(root: Path, rels: list[str]) -> set[str]:
    """The paths among ``rels`` that git ignores (generated folders such as ``sdk/``); empty when ``root`` is not a git work tree."""
    import subprocess
    if not rels:
        return set()
    try:
        r = subprocess.run(["git", "-C", str(root), "check-ignore", "--stdin", "-z"], input="\0".join(rels) + "\0", capture_output=True, text=True)
    except OSError:
        return set()
    return set(x for x in r.stdout.split("\0") if x) if r.returncode in (0, 1) else set()


def machine_path_findings(root: Path = ROOT) -> list[str]:
    cands = []
    for dirpath, dirs, names in _os.walk(root):
        dirs[:] = [d for d in dirs if d not in SKIP and not _os.path.islink(_os.path.join(dirpath, d))]
        for n in names:
            if not n.endswith(MACHINE_SUFFIXES):
                continue
            rel = (Path(dirpath) / n).relative_to(root).as_posix()
            if MACHINE_SKIP.search(rel) or any(rel == k or (k.endswith('/') and rel.startswith(k)) for k in MACHINE_ALLOWED):
                continue
            cands.append(rel)
    ignored = _git_ignored(root, cands)   # generated, git-ignored content (sdk/) is not shipped: not scanned
    out = []
    for rel in cands:
        if rel in ignored:
            continue
        for i, line in enumerate((root / rel).read_text(encoding="utf-8", errors="ignore").splitlines(), 1):
            m = MACHINE_PATH.search(OS_LOCATION.sub("", line))
            if m:
                out.append(f"{rel}:{i}: {m.group(0)}: {line.strip()[:100]}")
    return out


def test_a_git_ignored_file_with_a_machine_path_is_not_flagged_and_a_tracked_one_is(tmp_path):
    import subprocess
    subprocess.run(["git", "init", "-q", str(tmp_path)], check=True)
    (tmp_path / ".gitignore").write_text("/sdk/\n")
    (tmp_path / "sdk").mkdir()
    (tmp_path / "sdk" / "gen.md").write_text("cd /home/someone/work\n")
    (tmp_path / "guide.md").write_text("cd /home/someone/work\n")
    found = machine_path_findings(tmp_path)
    assert [f.split(":")[0] for f in found] == ["guide.md"], found


def test_no_shipped_launcher_script_or_doc_names_a_machine_path():
    """A launcher, script, config default or document names a folder by its setting or environment variable (or a <placeholder>), never by a
    developer's home or machine path. A genuine exception goes in MACHINE_ALLOWED with its reason."""
    found = machine_path_findings()
    assert not found, "machine paths (name the setting or variable instead, docs: a <placeholder>):\n" + "\n".join(found[:400])


@pytest.mark.parametrize("text, hit", [
    ("python tools/drishti.py --settings ~/drishti-envs/dev.ini start", True),
    ("export DRISHTI_HOME=/home/you/drishti", True),
    ('<option name="X" value="$USER_HOME$/drishti-framework"/>', True),
    ("cd C:\\Users\\me\\drishti", True),
    ("--framework ../drishti-rachana", True),
    ("path = Path.home() / 'x'", True),
    ("cd $DRISHTI_HOME && python tools/drishti.py start", False),
    ("--settings <settings folder>/dev.ini", False),
    ("fetch('/api/home/market/desk')", False),
    ("add it to ~/.bashrc", False),
    ("[the connector](../drishti-plugin-lake/README.md)", False),
    ("${drishti.api.home}/java/drishti-module-archetype", False),
])
def test_the_machine_path_guard_sees_what_it_should(text, hit):
    assert bool(MACHINE_PATH.search(OS_LOCATION.sub("", text))) is hit, text


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]


def test_a_git_ignored_generated_folder_is_not_scanned(tmp_path, monkeypatch):
    """The SDK (sdk/, git-ignored, built by `drishti.py build sdk`) holds generated Java: the guard reads the repository's own sources only (a drill's homes leg built it
    into the checkout and the guard then judged generated code). Runs on a copy: a test never writes or deletes the checkout's own folders (its first form removed the
    checkout's real sdk/)."""
    import subprocess
    monkeypatch.setattr(sys.modules[__name__], "ROOT", tmp_path)
    subprocess.run(["git", "init", "-q", str(tmp_path)], check=False, capture_output=True)
    (tmp_path / ".gitignore").write_text("/sdk/\n", encoding="utf-8")
    made = tmp_path / "sdk" / "scan-probe" / "src" / "main" / "java"
    made.mkdir(parents=True)
    (made / "Probe.java").write_text('class Probe { Object p = Path.of("."); }\n', encoding="utf-8")
    own = tmp_path / "kernel" / "x" / "src" / "main" / "java"
    own.mkdir(parents=True)
    (own / "Own.java").write_text("class Own { }\n", encoding="utf-8")
    found = _files("java")
    assert "kernel/x/src/main/java/Own.java" in found
    assert not any(f.startswith("sdk/") for f in found)


# --- a developer's own home folder, in ANY tracked file: tests, fixtures and changelogs included (the repository is public) ---
#: the maintainer's account names under a home root; other names (/home/ops, /home/u) are made-up examples and stay allowed in tests
OWN_HOME = _re.compile(r"(?:/home/|/Users/|Users\\{1,2})(?:ashutosh|ajsinha)(?![A-Za-z0-9_])", _re.IGNORECASE)


def own_home_findings(root: Path = ROOT) -> list[str]:
    import subprocess
    r = subprocess.run(["git", "-C", str(root), "grep", "-I", "-n", "-z", "-i", "-E", "ashutosh|ajsinha"], capture_output=True, text=True, errors="replace")
    assert r.returncode in (0, 1), r.stderr
    rows = (x.split("\0", 2) for x in r.stdout.split("\n") if x)
    return [f"{path}:{line}" for path, line, text in rows if OWN_HOME.search(text)]


def test_a_home_path_is_found_in_a_test_folder_and_a_changelog(tmp_path):
    import subprocess
    subprocess.run(["git", "init", "-q", str(tmp_path)], check=True)
    (tmp_path / "tests").mkdir()
    (tmp_path / "tests" / "fixture.txt").write_text("cd /home/" + "ashutosh/work\n")
    (tmp_path / "CHANGELOG.md").write_text("ran in C:\\Users\\" + "Ashutosh\\work\n")
    (tmp_path / "fine.md").write_text("Copyright Ashutosh Sinha <ajsinha@gmail.com>; /home/ops/data\n")
    subprocess.run(["git", "-C", str(tmp_path), "add", "-A"], check=True)
    assert sorted(own_home_findings(tmp_path)) == ["CHANGELOG.md:1", "tests/fixture.txt:1"]


def test_no_tracked_file_names_a_developers_own_home():
    found = own_home_findings()
    assert not found, "a developer's home path in a tracked file (name the folder by a setting or a <placeholder>):\n" + "\n".join(found)
