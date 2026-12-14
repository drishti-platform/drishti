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
"""Apply the path-name part of the BI names cleanup (slice S6) to the repositories together: a file or folder named `bi` (or with the word `bi`
between `-`, `_` and `.`) becomes `rupaka`, and every text that names it is rewritten (a file's old name, a module's old stem, `bi/<file>` of a moved
folder). A path in the allowlist below keeps its name: the table domain `bi` (data), the Calc module `drishti_bi` (a name users import), vendored code.

    rename_paths.py --repo <path> [--repo <path> ...] [--write] [--remaining]

All repositories are given together because a name is read across them (a console module, a template, a test helper). Default is a dry run:
counts and collisions. --write moves the files (git mv) and rewrites the texts; idempotent. --remaining changes nothing and exits 1 while a tracked
path outside the allowlist still has the word `bi`.
"""
import argparse
import os
import re
import subprocess
import sys

WORD = re.compile(r"(?<![A-Za-z0-9])bi(?![A-Za-z0-9])")
#: the path segments that keep the word: table domain `bi` (data: tables/bi/..., a test case's tables folder), the Calc module users import, vendored code, history
KEEP = (re.compile(r"(^|/)tables/bi(/|$)"), re.compile(r"(^|/)folders/[^/]+/bi(/|$)"), re.compile(r"(^|/)drishti_bi\.py$"),
        re.compile(r"(^|/)vendor/"), re.compile(r"^tools/bi_names/"), re.compile(r"^docs/archive/"), re.compile(r"^checksums/"),
        re.compile(r"(^|/)(CHANGELOG|RELEASE_NOTES)\.md$"))
#: texts that are history or the refusal itself: never rewritten
TEXT_SKIP = KEEP[3:]
TEXT_EXT = (".md", ".py", ".java", ".yaml", ".yml", ".json", ".txt", ".html", ".js", ".css", ".sh", ".ps1", ".xml", ".tsv", ".ini", ".toml", ".cfg",
            ".properties", ".sutra", ".ipynb", ".csv", ".gradle", ".svg", ".cmd", ".tpl", ".jsonl")


def tracked(repo):
    r = subprocess.run(["git", "-C", repo, "ls-files", "-z"], capture_output=True, text=True, check=True)
    return [x for x in r.stdout.split("\0") if x]


def kept(rel):
    return any(k.search(rel) for k in KEEP)


def new_path(rel):
    """The new name of a tracked path, or the same when it keeps the word."""
    if kept(rel):
        return rel
    segs = rel.split("/")
    for i, s in enumerate(segs):
        # the table-domain folder of a case keeps its name even when a later segment is renamed
        if s == "bi" and i > 0 and (segs[i - 1] == "tables" or (i > 1 and segs[i - 2] == "folders")):
            continue
        segs[i] = WORD.sub("rupaka", s)
    return "/".join(segs)


def plan(repos):
    """moves: [(repo, old, new)]; rewrites: {old string -> new string} built from the moves."""
    moves = []
    for r in repos:
        for rel in tracked(r):
            n = new_path(rel)
            if n != rel:
                moves.append((r, rel, n))
    subs = {}
    for _, old, new in moves:
        ob, nb = old.split("/")[-1], new.split("/")[-1]
        if ob != nb:
            subs[ob] = nb                                           # the file's full name
            if ob.endswith(".py") and ob != "bi.py":
                subs[ob[:-3]] = nb[:-3]                             # a Python module's stem (bi_stack): never the bare `bi`
        # every ancestor folder renamed: <folder>/<rest> (a folder named exactly bi is only ever read with what is below it)
        os_, ns_ = old.split("/"), new.split("/")
        for k in range(len(os_) - 1):
            if os_[k] != ns_[k]:
                subs[f"{os_[k]}/{'/'.join(os_[k + 1:])}"] = f"{ns_[k]}/{'/'.join(ns_[k + 1:])}"
    return moves, subs


def rx(subs):
    keys = sorted(subs, key=len, reverse=True)
    return re.compile(r"(?<![A-Za-z0-9_.-])(?:" + "|".join(re.escape(k) for k in keys) + r")(?![A-Za-z0-9_-])") if keys else None


def collisions(repos, moves):
    have = {(r, p) for r in repos for p in tracked(r)}
    return [(r, n) for r, o, n in moves if (r, n) in have]


def rewrite(repos, subs, write):
    pat = rx(subs)
    n = 0
    for r in repos:
        for rel in tracked(r):
            if kept(rel) or not rel.endswith(TEXT_EXT):
                continue
            p = os.path.join(r, rel)
            try:
                t = open(p, encoding="utf-8", newline="").read()
            except (UnicodeDecodeError, OSError):
                continue
            new = pat.sub(lambda m: subs[m.group(0)], t) if pat else t
            if new != t:
                n += 1
                if write:
                    open(p, "w", encoding="utf-8", newline="").write(new)
    return n


def remaining(repos):
    return [f"{os.path.basename(r)}: {rel}" for r in repos for rel in tracked(r) if not kept(rel) and new_path(rel) != rel]


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--repo", action="append", required=True)
    ap.add_argument("--write", action="store_true")
    ap.add_argument("--remaining", action="store_true")
    a = ap.parse_args(argv)
    repos = [os.path.abspath(x) for x in a.repo]
    if a.remaining:
        left = remaining(repos)
        print("\n".join(left) if left else "none left")
        return 1 if left else 0
    moves, subs = plan(repos)
    clash = collisions(repos, moves)
    if clash:
        print("collisions:\n" + "\n".join(f"  {os.path.basename(r)}: {n}" for r, n in clash))
        return 2
    if a.write:
        for r, old, new in moves:
            os.makedirs(os.path.dirname(os.path.join(r, new)), exist_ok=True)
            subprocess.run(["git", "-C", r, "mv", old, new], check=True)
    texts = rewrite(repos, subs, a.write)
    print(("wrote" if a.write else "dry run") + f": {len(moves)} paths moved, {len(subs)} names, {texts} text files rewritten")
    return 0


if __name__ == "__main__":
    sys.exit(main())
