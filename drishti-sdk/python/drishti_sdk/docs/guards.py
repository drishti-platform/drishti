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

"""An application's documentation guards: ``python -m drishti_sdk.docs.guards <root> [--rule R]... [--allow FILE]``. Standard library only.

  links          every relative link and image of every Markdown file resolves to a file of the repository
  anchors        a ``#fragment`` of such a link names a heading of the target
  headers        every source and document file carries the copyright header (Markdown in an HTML comment, YAML and Python as comments)
  rot            no unfinished marker (TODO, FIXME, TBD, "coming soon"), no link into a checkout on a disk, no Markdown file of docs/ that
                 no other document links to
  machine-paths  no fixed folder of one person's machine (``/home/<name>/``, ``/Users/<name>/``, ``C:\\Users\\``, ``~/drishti-envs``) in a
                 tracked text file
  pdf            a PDF beside a Markdown file is current (needs ``drishti_sdk.docs.pdf``)

The files are the repository's tracked files (``git ls-files``), else every file under the root. The allowance file lists
``file | rule | count | reason`` per line; like the conformance allowance it only shrinks."""
from __future__ import annotations

import argparse
import re
import subprocess
import sys
from collections.abc import Sequence
from pathlib import Path

__all__ = ["RULES", "check", "main"]

RULES: tuple[str, ...] = ("links", "anchors", "headers", "rot", "machine-paths", "pdf")
MARK = "Copyright (c) 2026 Ashutosh Sinha"
_HEADER_SUFFIXES = {".md", ".py", ".yaml", ".yml", ".java", ".js", ".html", ".xml", ".sh", ".ps1"}
_TEXT_SUFFIXES = _HEADER_SUFFIXES | {".txt", ".ini", ".json", ".toml", ".cfg", ".properties", ".example"}
_SKIP = {"connector-upgrade", "target", "__pycache__", "node_modules", "testdata", "fixtures", "samples", "recorded", "answers", "snapshots",
         "vendor", ".git"}
_LINK = re.compile(r"(?<!\!)\[[^\]\n]*\]\(([^)\s]+)(?:\s+\"[^\"]*\")?\)|!\[[^\]\n]*\]\(([^)\s]+)\)")
_ROT = re.compile(r"\b(TODO|FIXME|TBD|XXX)\b|coming soon", re.IGNORECASE)
_CHECKOUT = re.compile(r"\]\((?:\.\./)+drishti[a-z-]*/|/home/[a-z]+/")
_MACHINE = re.compile(r"/home/[A-Za-z][\w.-]*/|/Users/[A-Za-z][\w.-]*/|[A-Za-z]:\\Users\\|~/drishti-envs")
_SCHEME = re.compile(r"[a-z][a-z0-9+.-]*:")


def _files(root: Path) -> list[Path]:
    try:
        out = subprocess.run(["git", "-C", str(root), "ls-files", "-z"], capture_output=True, check=True).stdout.decode("utf-8", "ignore")
        found = [root / f for f in out.split("\0") if f]
    except (OSError, subprocess.CalledProcessError):
        found = [p for p in root.rglob("*") if p.is_file()]
    return sorted(p for p in found if p.is_file() and not (set(p.relative_to(root).parts) & _SKIP))


def _text(p: Path) -> str:
    return p.read_text(encoding="utf-8", errors="ignore")


def _slug(heading: str) -> str:
    s = re.sub(r"[`*_]", "", heading.strip().lower())
    return re.sub(r"[^\w\- ]", "", s, flags=re.UNICODE).replace(" ", "-")


def _anchors(p: Path) -> set[str]:
    return {_slug(m.group(1)) for m in re.finditer(r"(?m)^#{1,6}\s+(.+?)\s*#*\s*$", _text(p))}


def _markdown(files: list[Path]) -> list[Path]:
    return [p for p in files if p.suffix == ".md"]


def _targets(root: Path, files: list[Path]):
    for p in _markdown(files):
        for m in _LINK.finditer(re.sub(r"(?s)```.*?```", "", _text(p))):
            target = m.group(1) or m.group(2)
            if _SCHEME.match(target):
                continue
            path, _, frag = target.partition("#")
            yield p, target, path, frag, (p if not path else (p.parent / path).resolve())


def _links(root: Path, files: list[Path]) -> list[str]:
    return [f"links {p.relative_to(root).as_posix()}: {t} does not exist" for p, t, path, _, dest in _targets(root, files) if path and not dest.exists()]


def _anchor_problems(root: Path, files: list[Path]) -> list[str]:
    return [f"anchors {p.relative_to(root).as_posix()}: {t} names no heading" for p, t, path, frag, dest in _targets(root, files)
            if frag and (not path or dest.exists()) and dest.suffix == ".md" and dest.is_file() and _slug(frag) not in _anchors(dest)]


def _headers(root: Path, files: list[Path]) -> list[str]:
    return [f"headers {p.relative_to(root).as_posix()}: no copyright header" for p in files
            if p.suffix in _HEADER_SUFFIXES and MARK not in _text(p)[:2000]]


def _rot(root: Path, files: list[Path]) -> list[str]:
    bad, md = [], _markdown(files)
    for p in md:
        rel = p.relative_to(root).as_posix()
        for n, line in enumerate(_text(p).splitlines(), 1):
            if _ROT.search(line):
                bad.append(f"rot {rel}:{n}: unfinished marker")
            if _CHECKOUT.search(line):
                bad.append(f"rot {rel}:{n}: a link into a checkout on a disk")
    linked = set()
    for p in md:
        for m in _LINK.finditer(_text(p)):
            t = (m.group(1) or m.group(2)).partition("#")[0]
            if t and not _SCHEME.match(t):
                linked.add((p.parent / t).resolve())
    for p in md:
        parts = p.relative_to(root).parts
        if parts[0] == "docs" and p.name != "README.md" and p.resolve() not in linked:
            bad.append(f"rot {p.relative_to(root).as_posix()}: no document links to it")
    return bad


def _machine_paths(root: Path, files: list[Path]) -> list[str]:
    bad = []
    for p in files:
        if p.suffix not in _TEXT_SUFFIXES:
            continue
        for n, line in enumerate(_text(p).splitlines(), 1):
            m = _MACHINE.search(line)
            if m:
                bad.append(f"machine-paths {p.relative_to(root).as_posix()}:{n}: names a folder of one machine ({m.group(0)})")
    return bad


def _pdf(root: Path, files: list[Path]) -> list[str]:
    mine = [p for p in _markdown(files) if p.with_suffix(".pdf").is_file()]
    if not mine:
        return []
    try:
        from drishti_sdk.docs import pdf                       # type: ignore[attr-defined]
    except ImportError:
        return [f"pdf {p.with_suffix('.pdf').relative_to(root).as_posix()}: cannot be checked: drishti_sdk.docs.pdf is not available" for p in mine]
    return [f"pdf {p.relative_to(root).as_posix()}: {why}" for p in mine if (why := pdf.stale(p))]


_RULE_FUNCS = {"links": _links, "anchors": _anchor_problems, "headers": _headers, "rot": _rot, "machine-paths": _machine_paths, "pdf": _pdf}


def _allowance(path: Path) -> dict[tuple[str, str], int]:
    out: dict[tuple[str, str], int] = {}
    if path.is_file():
        for line in path.read_text(encoding="utf-8").splitlines():
            parts = [x.strip() for x in line.split("|")]
            if len(parts) >= 3 and parts[2].isdigit() and not line.lstrip().startswith("#"):
                out[(parts[0], parts[1])] = int(parts[2])
    return out


def check(root: Path, rules: Sequence[str] = RULES, allow: Path | None = None) -> list[str]:
    """One line per problem; empty when clean. An allowance line covers up to its count of one rule in one file; one that no longer
    matches is a problem too."""
    root = Path(root).resolve()
    unknown = [r for r in rules if r not in _RULE_FUNCS]
    if unknown:
        raise ValueError(f"no such rule: {', '.join(unknown)} (the rules: {', '.join(RULES)})")
    files = _files(root)
    allowed = _allowance(allow if allow is not None else root / "docs-allowance.txt")
    seen: dict[tuple[str, str], int] = {}
    out: list[str] = []
    for rule in rules:
        for line in _RULE_FUNCS[rule](root, files):
            file = line.split(" ", 2)[1].split(":")[0]
            key = (file, rule)
            seen[key] = seen.get(key, 0) + 1
            if seen[key] > allowed.get(key, 0):
                out.append(line)
    for (file, rule), n in sorted(allowed.items()):
        if rule in rules and seen.get((file, rule), 0) < n:
            out.append(f"{rule} {file}: the allowance says {n} but {seen.get((file, rule), 0)} are found: lower the line")
    return out


def main(argv: list[str] | None = None) -> int:
    """The command line; exit 0 clean, 1 problems, 2 usage."""
    ap = argparse.ArgumentParser(prog="python -m drishti_sdk.docs.guards", description=__doc__.split("\n\n")[0])
    ap.add_argument("root", help="the repository's root folder")
    ap.add_argument("--rule", action="append", choices=RULES, help="a rule to run (repeatable; default all)")
    ap.add_argument("--allow", help="the allowance file (default docs-allowance.txt at the root)")
    try:
        a = ap.parse_args(argv)
    except SystemExit as e:
        return 2 if e.code else 0
    if not Path(a.root).is_dir():
        print(f"{a.root} is not a folder", file=sys.stderr)
        return 2
    found = check(Path(a.root), a.rule or RULES, Path(a.allow) if a.allow else None)
    print("\n".join(found) if found else "docs guards: clean")
    return 1 if found else 0


if __name__ == "__main__":
    sys.exit(main())
