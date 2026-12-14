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
"""Apply the `packages` and `classes` parts of bi-renames.yaml to one repository (i11a A1; pattern: rename_wave0.py).

    rename.py --repo <path> [--write] [--remaining] [--table bi-renames.yaml]

Default is a dry run: counts and the non-Java string hits are printed, nothing changes.
--write   rewrites every tracked text file (.java, META-INF/services, Spring names, YAML, ini, Python, JS, docs), moves the Java
          files to their new package folder (git mv), sets each moved file's package line, and adds the imports a split of one old
          package makes necessary (a class that used a sibling without an import). Idempotent: a second run changes nothing.
--remaining   changes nothing; exits 1 if an old package or an old class name outside the allowlist (check_skip_paths) remains.

Every string hit outside .java is printed for a human look (bean names, @ConditionalOnProperty, YAML, console Python/JS).
A class row with `collides` lists the files that see both names (they need a human look).
"""
import argparse
import os
import re
import subprocess
import sys

try:
    import yaml
except ImportError:  # the console interpreter has it; no installs here
    sys.exit("PyYAML missing: run with the console interpreter (DRISHTI_PYTHON)")

HERE = os.path.dirname(os.path.abspath(__file__))
TEXT_EXT_JAVA = ".java"
NAME = r"[A-Za-z_][A-Za-z0-9_]*"


class Table:
    def __init__(self, path):
        d = yaml.safe_load(open(path, encoding="utf-8"))
        self.packages = {r["old"]: r["new"] for r in d["packages"]}
        self.classes = {r["old"]: r["new"] for r in d["classes"]}
        self.collides = {r["old"]: r["collides"] for r in d["classes"] if r.get("collides")}
        self.skip = tuple(d["allowlist"]["check_skip_paths"])
        # simple-name renames (unique identifiers); only where the simple name changes
        self.simple = {}
        for old, new in self.classes.items():
            o, n = old.rsplit(".", 1)[1], new.rsplit(".", 1)[1]
            if o != n:
                self.simple[o] = n
        self.roots = sorted(k for k in self.packages if k.endswith(".bi"))   # every old root package (…server.bi, …identity.bi, and an application's own server.bi)
        self.rx = re.compile(self._token_regex())

    def _token_regex(self):
        sep = r"(?:\\*\.|/)"
        alt = "|".join(sep.join(re.escape(seg) for seg in r.split(".")) for r in self.roots)
        return (r"(?<![A-Za-z0-9_])(?P<root>" + alt + r")(?![A-Za-z0-9_-])"
                r"(?P<rest>(?:" + sep + r"[a-z][A-Za-z0-9_]*)*)(?:" + sep + r"(?P<cls>[A-Z][A-Za-z0-9_]*))?")

    def map_pkg(self, pkg):
        """dotted old package -> dotted new package (longest old prefix wins)."""
        segs = pkg.split(".")
        for i in range(len(segs), 0, -1):
            head = ".".join(segs[:i])
            if head in self.packages:
                return ".".join([self.packages[head]] + segs[i:])
        return None

    def map_class(self, pkg, cls):
        """-> (new package, new simple name) for old pkg.cls"""
        fq = f"{pkg}.{cls}"
        if fq in self.classes:
            np_, nc = self.classes[fq].rsplit(".", 1)
            return np_, nc
        return self.map_pkg(pkg), self.simple.get(cls, cls)


def git_files(repo):
    out = subprocess.run(["git", "-C", repo, "ls-files", "-z"], capture_output=True, check=True).stdout.decode()
    return [f for f in out.split("\0") if f]


def read_text(path):
    try:
        b = open(path, "rb").read()
    except OSError:
        return None
    if b"\0" in b[:8192]:
        return None
    try:
        return b.decode("utf-8")
    except UnicodeDecodeError:
        return None


def rewrite_text(t, T, stats, fname):
    """token rewrite (no `package` lines of moved files; those are set per file)."""
    def sub(m):
        raw = m.group(0)
        slash = "/" in raw
        dotted = re.sub(r"\\*\.|/", ".", raw)
        rest, cls = m.group("rest"), m.group("cls")
        old_pkg = re.sub(r"\\*\.|/", ".", m.group("root")) + re.sub(r"\\*\.|/", ".", rest)
        if cls:
            np_, nc = T.map_class(old_pkg, cls)
            new = f"{np_}.{nc}" if np_ else None
        else:
            new = T.map_pkg(old_pkg)
        if new is None:
            stats["unmapped"].append((fname, dotted))
            return raw
        stats["tokens"] += 1
        if "\\" in raw:
            return new.replace(".", re.search(r"\\*\.", raw).group(0))        # the separator as written: \. in a regex, \\. in a Java string of one
        return new.replace(".", "/") if slash else new
    return T.rx.sub(sub, t)


def rename_simple(t, T, stats):
    for o, n in T.simple.items():
        t, k = re.subn(r"(?<![A-Za-z0-9_$])" + o + r"(?![A-Za-z0-9_])", n, t)
        stats["simple"] += k
    return t


PKG_LINE = re.compile(r"^package\s+([\w.]+)\s*;", re.M)
IMP_LINE = re.compile(r"^import\s+(?:static\s+)?([\w.]+?)(?:\.\*)?\s*;", re.M)


def java_decl(t):
    m = PKG_LINE.search(t)
    return m.group(1) if m else None


def qualify_collisions(old_text, n, pkg, T, collisions, fname):
    """A file that sees both the old class and the class its new name collides with (an import of both, or the other's own package): the moved
    class is written with its full name, its import is dropped, so neither reads as the other. Done before the simple names are renamed."""
    for old, other in T.collides.items():
        osn = old.rsplit(".", 1)[1]
        newfq = T.classes[old]
        other_pkg = other.rsplit(".", 1)[0]
        if not re.search(r"(?<![A-Za-z0-9_.$])" + osn + r"(?![A-Za-z0-9_])", old_text):
            continue
        if not (re.search(r"\b" + re.escape(other) + r"\b", old_text) or pkg == other_pkg):
            continue
        n = re.sub(r"^import\s+" + re.escape(newfq) + r"\s*;[ \t]*\n", "", n, flags=re.M)
        n = re.sub(r"(?<![A-Za-z0-9_.$])" + osn + r"(?![A-Za-z0-9_])", newfq, n)
        collisions.append((fname, newfq, other))
    return n


def main():
    return main_args(None)


def main_args(argv):
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--repo", required=True)
    ap.add_argument("--write", action="store_true")
    ap.add_argument("--remaining", action="store_true")
    ap.add_argument("--table", default=os.path.join(HERE, "bi-renames.yaml"))
    a = ap.parse_args(argv)
    repo = os.path.abspath(a.repo)
    T = Table(a.table)
    files = git_files(repo)
    skip = lambda f: f.startswith(T.skip) or f.endswith(("CHANGELOG.md", "RELEASE_NOTES.md"))

    if a.remaining:
        return check(repo, files, T, skip)

    stats = {"tokens": 0, "simple": 0, "unmapped": []}
    # 1. index of java classes by old package (before anything changes)
    java = {}
    for f in files:
        if f.endswith(".java") and not skip(f):
            t = read_text(os.path.join(repo, f))
            if t is not None:
                java[f] = t
    old_pkg_of, by_pkg = {}, {}
    for f, t in java.items():
        p = java_decl(t)
        if p and any(p == b or p.startswith(b + ".") for b in T.roots):
            old_pkg_of[f] = p
            by_pkg.setdefault(p, []).append(os.path.basename(f)[:-5])
    # 2. rewrite
    new_text, hits, collisions, imports_added = {}, [], [], 0
    for f in files:
        if skip(f):
            continue
        t = read_text(os.path.join(repo, f))
        if t is None:
            continue
        n = rewrite_text(t, T, stats, f)
        n = qualify_collisions(t, n, f in old_pkg_of and old_pkg_of[f] or java_decl(t), T, collisions, f)
        n = rename_simple(n, T, stats)
        if f in old_pkg_of:
            op = old_pkg_of[f]
            cls = os.path.basename(f)[:-5]
            np_, nc = T.map_class(op, cls)
            n = PKG_LINE.sub(lambda m: f"package {np_};", n, count=1)
            # same-package siblings that went elsewhere need an import
            have = set(IMP_LINE.findall(n))
            add = []
            for sib in by_pkg.get(op, []):
                if sib == cls:
                    continue
                sp, sn = T.map_class(op, sib)
                if sp == np_:
                    continue
                if re.search(r"(?<![A-Za-z0-9_.])" + re.escape(sn) + r"(?![A-Za-z0-9_])", n) and f"{sp}.{sn}" not in have:
                    add.append(f"{sp}.{sn}")
            if add:
                n = insert_imports(n, sorted(add))
                imports_added += len(add)
        if n != t:
            new_text[f] = n
            if not f.endswith(".java"):
                for i, (x, y) in enumerate(zip(t.splitlines(), n.splitlines()), 1):
                    if x != y:
                        hits.append((f, i, x.strip()[:150]))
    # 3. moves
    moves = []
    for f, op in old_pkg_of.items():
        cls = os.path.basename(f)[:-5]
        np_, nc = T.map_class(op, cls)
        m = re.match(r"^(.*/src/(?:main|test)/java/)(.+)/" + re.escape(cls) + r"\.java$", f)
        if not m:
            continue
        nf = f"{m.group(1)}{np_.replace('.', '/')}/{nc}.java"
        if nf != f:
            moves.append((f, nf))
    # non-java files whose path holds an old name (META-INF/services/<fqcn> file names, resources under a package folder)
    for f in files:
        if skip(f) or f.endswith(".java"):
            continue
        nf = rewrite_text(f, T, {"tokens": 0, "simple": 0, "unmapped": []}, f)   # the path itself: a folder or a file named by the old name
        if nf != f:
            moves.append((f, nf))
    # report
    ext = {}
    for f in new_text:
        e = os.path.splitext(f)[1] or os.path.basename(f)
        ext[e] = ext.get(e, 0) + 1
    print(f"repo {repo}")
    print(f"  files rewritten {len(new_text)}  (by kind: {dict(sorted(ext.items(), key=lambda x: -x[1])[:8])})")
    print(f"  package/class tokens rewritten {stats['tokens']}, simple class renames {stats['simple']}, imports added {imports_added}")
    print(f"  java files moved {len(moves)}")
    print(f"  string hits outside .java: {len(hits)}")
    for f, i, s in hits[:200]:
        print(f"    {f}:{i}: {s}")
    if len(hits) > 200:
        print(f"    ... {len(hits) - 200} more")
    if stats["unmapped"]:
        print(f"  UNMAPPED old names: {len(stats['unmapped'])}")
        for f, d in stats["unmapped"][:20]:
            print(f"    {f}: {d}")
    if collisions:
        print(f"  COLLISIONS (a file sees both names; the moved class is written with its full name): {len(collisions)}")
        for f, newfq, other in collisions:
            print(f"    {f}: {newfq} beside {other}")
    if not a.write:
        print("  dry run (use --write to apply)")
        return 1 if stats["unmapped"] else 0
    for f, n in new_text.items():
        with open(os.path.join(repo, f), "w", encoding="utf-8", newline="") as fh:
            fh.write(n)
    for f, nf in moves:
        src, dst = os.path.join(repo, f), os.path.join(repo, nf)
        os.makedirs(os.path.dirname(dst), exist_ok=True)
        r = subprocess.run(["git", "-C", repo, "mv", f, nf], capture_output=True)
        if r.returncode != 0:
            os.rename(src, dst)
    subprocess.run(["git", "-C", repo, "add", "-A"], check=True)
    for root, ds, fs in os.walk(repo, topdown=False):
        if ".git" in root.split(os.sep):
            continue
        if not os.listdir(root) and root != repo:
            try:
                os.rmdir(root)
            except OSError:
                pass
    print("  written")
    return 1 if stats["unmapped"] else 0


def insert_imports(t, names):
    lines = t.split("\n")
    last = max((i for i, l in enumerate(lines) if l.startswith("import ")), default=None)
    if last is None:
        pk = next((i for i, l in enumerate(lines) if l.startswith("package ")), 0)
        new = [""] + [f"import {n};" for n in names]
        return "\n".join(lines[: pk + 1] + new + lines[pk + 1:])
    return "\n".join(lines[: last + 1] + [f"import {n};" for n in names] + lines[last + 1:])


def check(repo, files, T, skip):
    bad = []
    old_rx = T.rx
    simple_rx = re.compile(r"(?<![A-Za-z0-9_$])(" + "|".join(map(re.escape, T.simple)) + r")(?![A-Za-z0-9_])") if T.simple else None
    for f in files:
        if skip(f):
            continue
        if old_rx.search(f):
            bad.append((f, 0, "path under an old package"))
        t = read_text(os.path.join(repo, f))
        if t is None:
            continue
        for i, line in enumerate(t.splitlines(), 1):
            if old_rx.search(line):
                bad.append((f, i, line.strip()[:140]))
            elif simple_rx and simple_rx.search(line):
                bad.append((f, i, line.strip()[:140]))
    for f, i, s in bad[:100]:
        print(f"{f}:{i}: {s}")
    print(f"check: {len(bad)} old-name hit(s) outside the allowlist in {repo}")
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main())
