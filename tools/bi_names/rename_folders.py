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
"""Apply the authored-folder part of bi-renames.yaml (slice S5) to one repository: a module's folder `bi/` becomes `rupaka/` (reports, boards,
notebooks, python, themes) and its `bi/tables/` moves up to the module's own `tables/`; the module manifest's `bi:` block becomes `rupaka:`
(`folders: [rupaka]`). A module is a folder with a module.yaml under `modules/` or `examples/` (at any depth below them).

    rename_folders.py --repo <path> [--write] [--remaining] [--text]

Default is a dry run: counts only. --write moves the files (git mv inside a git repository, so history follows) and edits the manifests;
idempotent (a second run changes nothing). --remaining changes nothing and exits 1 while an old folder or manifest key is left.
--text rewrites the old folder paths named in tracked text files (not CHANGELOG, test resources, checksums); run it after the move.
Not touched: the site's folder `config/bi` (the framework moves it by hand: its files go to modules), text that names the old paths (the docs pass).
"""
import argparse
import os
import re
import subprocess
import sys

ROOTS = ("modules", "examples")
SKIP_DIRS = {".git", "target", "node_modules", ".venv", "__pycache__"}   # IGNORE pattern: folders the rename never walks


def modules(repo):
    """Every folder holding a module.yaml below modules/ and examples/."""
    out = []
    for top in ROOTS:
        base = os.path.join(repo, top)
        for d, dirs, files in os.walk(base):
            dirs[:] = [x for x in dirs if x not in SKIP_DIRS]
            if "module.yaml" in files:
                out.append(d)
                dirs[:] = [x for x in dirs if x != "bi"]
    return sorted(out)


def _in_git(repo):
    return os.path.exists(os.path.join(repo, ".git"))


def _move(repo, src, dst, git):
    os.makedirs(os.path.dirname(dst), exist_ok=True)
    if git and subprocess.run(["git", "-C", repo, "mv", os.path.relpath(src, repo), os.path.relpath(dst, repo)],
                              capture_output=True).returncode == 0:
        return
    os.rename(src, dst)


def _files(folder):
    for d, dirs, files in os.walk(folder):
        dirs.sort()
        for f in sorted(files):
            yield os.path.join(d, f)


def _fix_manifest(path, write):
    text = open(path, encoding="utf-8").read()
    lines = text.split("\n")
    out, inside, changed = [], False, False
    for ln in lines:
        if re.match(r"^bi:\s*(#.*)?$", ln):
            out.append(ln.replace("bi:", "rupaka:", 1))
            inside, changed = True, True
            continue
        if inside:
            if ln and not ln.startswith((" ", "\t", "-")):
                inside = False
            else:
                new = re.sub(r"(^\s*-\s*)bi\s*$", r"\1rupaka", ln)
                if new != ln:
                    changed = True
                ln = new
        out.append(ln)
    if changed and write:
        open(path, "w", encoding="utf-8", newline="").write("\n".join(out))
    return changed


def run(repo, write=False):
    repo = os.path.abspath(repo)
    git = _in_git(repo)
    res = {"folders": 0, "files": 0, "manifests": 0}
    for m in modules(repo):
        bi = os.path.join(m, "bi")
        if os.path.isdir(bi):
            res["folders"] += 1
            for src in _files(bi):
                rel = os.path.relpath(src, bi)
                head = rel.split(os.sep)[0]
                dst = os.path.join(m, "tables", os.path.relpath(src, os.path.join(bi, "tables"))) if head == "tables" \
                    else os.path.join(m, "rupaka", rel)
                res["files"] += 1
                if write:
                    _move(repo, src, dst, git)
            if write:
                for d, dirs, files in os.walk(bi, topdown=False):
                    if not os.listdir(d):
                        os.rmdir(d)
        mf = os.path.join(m, "module.yaml")
        if os.path.isfile(mf) and _fix_manifest(mf, write):
            res["manifests"] += 1
    return res


SUB = r"(?:(tables)|(reports|boards|notebooks|python|themes))(?=/|\b)"
# a path that names a module's folder (modules/<id>/bi/..., examples/<id>/bi/...) or starts a path (never a URL: /api/v1/bi/python/...)
TEXT_RX = re.compile(r"(?:(?P<pre>(?:modules|examples)/[A-Za-z0-9_-]{1,60}/)|(?<![A-Za-z0-9_./-]))bi/" + SUB)
TEXT_SKIP = ("CHANGELOG.md", "RELEASE_NOTES.md", "tools/bi_names/", "checksums/", "src/test/resources/", ".git/")
TEXT_EXT = (".md", ".py", ".java", ".yaml", ".yml", ".json", ".txt", ".html", ".js", ".sh", ".ps1", ".xml", ".tsv")


def _tracked(repo):
    if _in_git(repo):
        r = subprocess.run(["git", "-C", repo, "ls-files", "-z"], capture_output=True, text=True, check=True)
        return [x for x in r.stdout.split("\0") if x]
    return [os.path.relpath(os.path.join(d, f), repo) for d, ds, fs in os.walk(repo) for f in fs]


def text(repo, write=False):
    """The paths named in text, rewritten: `bi/tables/` to `tables/`, `bi/<reports|boards|notebooks|python|themes>` to `rupaka/...`; returns the files changed."""
    repo = os.path.abspath(repo)
    n = 0
    for rel in _tracked(repo):
        if not rel.endswith(TEXT_EXT) or any(k in rel for k in TEXT_SKIP):
            continue
        p = os.path.join(repo, rel)
        try:
            t = open(p, encoding="utf-8", newline="").read()
        except (UnicodeDecodeError, OSError):
            continue
        new = TEXT_RX.sub(lambda m: (m.group("pre") or "") + ("tables" if m.group(2) else "rupaka/" + m.group(3)), t)
        if new != t:
            n += 1
            if write:
                open(p, "w", encoding="utf-8", newline="").write(new)
    return n


def remaining(repo):
    """The old folders and manifest keys still there, each as a line."""
    repo = os.path.abspath(repo)
    out = []
    for m in modules(repo):
        if os.path.isdir(os.path.join(m, "bi")):
            out.append(os.path.relpath(os.path.join(m, "bi"), repo) + ": old folder")
        mf = os.path.join(m, "module.yaml")
        if os.path.isfile(mf) and re.search(r"(?m)^bi:", open(mf, encoding="utf-8").read()):
            out.append(os.path.relpath(mf, repo) + ": old key bi:")
    return out


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--repo", required=True)
    ap.add_argument("--write", action="store_true")
    ap.add_argument("--remaining", action="store_true")
    ap.add_argument("--text", action="store_true", help="rewrite the old folder paths named in text files (docs, tools, tests)")
    a = ap.parse_args(argv)
    if a.text:
        print(("rewrote " if a.write else "would rewrite ") + f"{text(a.repo, a.write)} text files")
        return 0
    if a.remaining:
        left = remaining(a.repo)
        print("\n".join(left) if left else "none left")
        return 1 if left else 0
    r = run(a.repo, a.write)
    print(("wrote" if a.write else "dry run") + f": {r['folders']} module bi folders, {r['files']} files, {r['manifests']} manifests")
    return 0


if __name__ == "__main__":
    sys.exit(main())
