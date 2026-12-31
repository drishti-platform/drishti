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

"""Guard: Drishti creates no hidden (leading-dot) files or folders. The product owner's rule is "make everything visible".

Main code (Java under src/main, Python of the console and tools) may not name a file or folder with a leading dot, and the repository
may not track one, except the few names an external tool requires by name (ALLOWED). A legacy name that code only *reads* to migrate
an earlier build's data is listed in LEGACY, by file.
"""
import pathlib
import re
import subprocess
import sys
import unittest

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import testenv  # noqa: E402
import pytest

ROOT = pathlib.Path(__file__).resolve().parent.parent

# Names an external tool requires; also listed in docs/guides/BUILD_GUIDE.md ("Why these few names start with a dot").
ALLOWED = {".gitignore", ".dockerignore", ".editorconfig", ".java-version", ".mvn", ".github", ".venv", ".claude",  # IGNORE pattern: a user's own virtual environment in the tree is never scanned
           ".git", ".pytest_cache", "__pycache__", ".DS_Store", ".well-known", ".gitattributes", ".vscode", ".gitmodules"}

# Hidden names only READ so an earlier build's data is migrated once to the visible name (never written).
LEGACY = {".history", ".generated", ".migrated", ".previous", ".uploads", ".drishti-tmp", ".drishti-console-tmp", ".drishti-lake",
          ".drishti-pyodide", ".drishti-duckdb-wasm"}

# a literal that is a leading-dot file or folder NAME (not an extension such as ".yaml" or a property path such as ".fields")
HIDDEN_WORDS = re.compile(r"(?:history|generated|migrated|previous|uploads|staging|discarded|cache|lock|state|partial|done|stage|loading|"
                          r"samples-|drishti|part)\b")
LITERAL = re.compile(r"""["'](\.[A-Za-z][A-Za-z0-9_-]*)(?:["'/]|-["'])""")
CONCAT = re.compile(r"""(?:resolveSibling\(|resolve\(|Path\.of\(|with_name\(|joinpath\(|createFile\([^,()]*,|createDir\([^,()]*,)\s*["']\.["']\s*\+""")


def sources():
    out = []
    for pattern in ("*/drishti-*/src/main/**/*.java", "modules/*/java/*/src/main/**/*.java", "plugins/*/src/main/**/*.java", "drishti-console/core/**/*.py",
                    "drishti-console/routes/**/*.py", "tools/**/*.py", "tools/*.sh"):
        out += [p for p in ROOT.glob(pattern) if p.is_file() and not p.name.startswith("test_") and "/node_modules/" not in p.as_posix()
                and "/vendor/" not in p.as_posix() and p.name != "test_no_hidden_names.py"]
    return sorted(set(out))


class NoHiddenNames(unittest.TestCase):
    def test_main_code_names_no_new_hidden_file_or_folder(self):
        bad = []
        for p in sources():
            rel = p.relative_to(ROOT).as_posix()
            for n, line in enumerate(p.read_text(encoding="utf-8", errors="replace").splitlines(), 1):
                if line.lstrip().startswith(("//", "#", "*", "/*")) or "sibling(" in line or "Path.home()" in line:   # a suffix of a file name; the user's own ~/.cache (outside the repo)
                    continue
                for m in LITERAL.finditer(line):
                    name = m.group(1)
                    if name in ALLOWED or name in LEGACY or not HIDDEN_WORDS.match(name[1:]):
                        continue
                    if name.startswith((".tmp-", ".part")):                       # a suffix of a temp name, never a leading dot
                        continue
                    if line[:m.start()].rstrip().endswith("+"):                   # name + ".lock": an extension after a visible name
                        continue
                    bad.append(f"{rel}:{n}: {name}")
                if CONCAT.search(line):
                    bad.append(f"{rel}:{n}: a name built with a leading dot")
        self.assertEqual(bad, [], "hidden names are not allowed (use a visible name; see DEVELOPER_GUIDE, 'Why these few names start with a dot')")

    def test_repository_tracks_no_hidden_item_beyond_the_required_few(self):
        files = subprocess.run(["git", "ls-files"], cwd=ROOT, capture_output=True, text=True, check=True).stdout.splitlines()
        bad = sorted({part for f in files for part in f.split("/") if part.startswith(".") and part not in ALLOWED})
        self.assertEqual(bad, [])


@pytest.mark.needs_dmod
@pytest.mark.needs_jar
class NoLitterInTheRepoRoot(unittest.TestCase):
    @pytest.mark.slow_test(seconds=600, reason="pack make through the server jar's JVM, with git status --ignored over the whole repository before and after (measured 220 s side by side on a loaded machine)")
    def test_pack_make_with_a_data_dir_writes_only_under_it(self):
        import json
        import os
        import tempfile

        def status():
            return subprocess.run(["git", "status", "--porcelain", "--ignored"], cwd=ROOT, capture_output=True, text=True, check=True).stdout

        import javacmd
        try:
            javacmd.server_jar()
        except javacmd.JarError as e:
            self.skipTest(f"pack make needs the server jar: {e}")
        before = status()
        with tempfile.TemporaryDirectory(prefix="drishti-nohidden-") as t:
            data = pathlib.Path(t) / "data"
            src = pathlib.Path(t) / "trades.jsonl"
            src.write_text("".join(json.dumps({"tradeId": f"T{i}", "type": ["IRS", "FRA"][i % 2], "notional": i}) + "\n" for i in range(6)))
            ini = pathlib.Path(t) / "named.ini"        # the data folder by a settings file named on purpose (the trust rule, R5)
            ini.write_text(f"drishti.home={ROOT.as_posix()}\ndrishti.data.dir={data.as_posix()}\n", encoding="utf-8")
            # the data folder is the settings file's: command line > environment > settings file, so the roots the test process exports
            # (tools/conftest.py gives every test its own DRISHTI_DATA_DIR) are left out, else they would beat the file this test names
            env = testenv.settings_env()
            r = subprocess.run([sys.executable, str(ROOT / "tools" / "drishti.py"), "--settings", str(ini), "pack", "make", str(src), "--kind",
                                "trade", "--match", "type", "--name", "tidy"], cwd=ROOT, capture_output=True, text=True, env=env)
            self.assertEqual(r.returncode, 0, r.stderr + r.stdout)
            self.assertTrue((data / "build" / "tidy-1.0.0" / "pack" / "tidy" / "pack.yaml").is_file())
            self.assertTrue((data / "build" / "tidy-1.0.0" / "pack" / "tidy" / "generated").is_dir())       # the baseline is visible
            self.assertFalse((data / "build" / "tidy-1.0.0" / "pack" / "tidy" / ".generated").exists())
        # nothing new in the repository from pack make. Parallel-safe (the tools lanes run under pytest-xdist): another test may write the
        # repository's own data folder (data/) or byte-code caches meanwhile, so the check is what pack make could write: nothing named after
        # its pack anywhere, and nothing new outside data/ and __pycache__
        new = sorted(set(status().splitlines()) - set(before.splitlines()))
        self.assertEqual([line for line in new if "tidy" in line], [], "pack make wrote into the repository")
        self.assertEqual([line for line in new if not line[3:].startswith("data/") and "__pycache__" not in line], [],
                         "new files outside the repository's data folder")


class NoSecretTracked(unittest.TestCase):
    """The repository is public: the local cluster's secrets (deploy/stack/secrets.env, a cluster key file net-key) and server jars are never
    tracked; .gitignore keeps them out and this fails if one is added anyway (git add -f)."""

    def test_no_secret_file_or_jar_is_tracked(self):
        files = subprocess.run(["git", "ls-files"], cwd=ROOT, capture_output=True, text=True, check=True).stdout.splitlines()
        bad = [f for f in files if f == "deploy/stack/secrets.env" or f.split("/")[-1] == "net-key" or f.startswith("deploy/stack/run/")
               or f.endswith(".jar")]
        self.assertEqual(bad, [], "a secret or a jar is tracked: git rm --cached it (the repository is public)")

    def test_gitignore_keeps_the_stack_secrets_and_run_folder_out(self):
        for path in ("deploy/stack/secrets.env", "deploy/stack/run/server.jar", "deploy/stack/run/pids.txt", "deploy/stack/nodes/x/net/net-key",
                     "data/stack/lakes/shared/x"):
            r = subprocess.run(["git", "check-ignore", "-q", "--no-index", path], cwd=ROOT)
            self.assertEqual(r.returncode, 0, path + " is not git-ignored")


if __name__ == "__main__":
    unittest.main()


class NoIdeaInTheSource(unittest.TestCase):
    """No .idea folder is committed anywhere (the owner's rule, i7i): the launchers are visible run-configs/*.run.xml files."""

    def test_no_idea_file_is_tracked(self):
        files = subprocess.run(["git", "ls-files"], cwd=ROOT, capture_output=True, text=True, check=True).stdout.splitlines()
        self.assertEqual([f for f in files if "/.idea/" in "/" + f], [])
        self.assertTrue(any(f.startswith("run-configs/") and f.endswith(".run.xml") for f in files))
        self.assertTrue(any(f.startswith("drishti-console/run-configs/") and f.endswith(".run.xml") for f in files))


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
