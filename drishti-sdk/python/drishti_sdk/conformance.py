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

"""The conformance rules P1 to P8 of an application: only the SDK's surface is used.

``python -m drishti_sdk.conformance <application root> [--allowance FILE] [--count]``. Every Python file of the application is parsed
(``ast``; nothing is imported or run). The bootstrap file ``tools/drishti_sdk_path.py`` is exempt from P4 and P5. The allowance file
``sdk-allowance.txt`` at the application root holds ``file | rule | count | reason``, one line per file and rule: a finding it does not
cover fails, and a line whose count is higher than what is found fails too (the file only shrinks). P6, P7 and P8 take no allowance.
Standard library only."""
from __future__ import annotations

import argparse
import ast
import hashlib
import re
import sys
from dataclasses import dataclass
from pathlib import Path

from drishti_sdk import _where

__all__ = ["RULES", "Finding", "check", "count", "main"]

RULES: tuple[str, ...] = ("P1", "P2", "P3", "P4", "P5", "P6", "P7", "P8")
_NO_ALLOWANCE = frozenset({"P6", "P7", "P8"})
_SKIP = {"__pycache__", "node_modules", "target", "build", "dist", "venv", "site-packages"}
_BOOTSTRAP = "drishti_sdk_path.py"
_PIP_TO_IMPORT = {"pyyaml": "yaml", "playwright": "playwright", "pytest": "pytest", "pyarrow": "pyarrow", "deltalake": "deltalake",
                  "markdown": "markdown", "kafka-python": "kafka"}
_FRAMEWORK_DIRS = {"tools", "drishti-console", "kernel", "lake", "docs", "testing", "modules", "config", "examples"}
_ROOT_VARS = {"DRISHTI_FRAMEWORK", "DRISHTI_HOME", "DRISHTI_ENVS"}
_BARE = ("drishti_sdk", "drishti_sdk.settings", "drishti_sdk.version", "drishti_sdk.paths", "drishti_sdk.run", "drishti_sdk.cli",
         "drishti_sdk.conformance", "drishti_sdk.drill", "drishti_sdk.docs.guards", "drishti_sdk.lake.config", "drishti_sdk.gen.model",
         "drishti_sdk.gen.names", "drishti_sdk.gen.jsonl", "drishti_sdk.gen.seeds", "drishti_sdk.gen.dates", "drishti_sdk.gen.ids")
_SETTINGS_WRITES = {"write_text", "write_bytes", "copy", "copy2", "copyfile", "copytree", "move", "replace", "rename", "unlink"}


@dataclass(frozen=True)
class Finding:
    """One breach."""
    file: str
    line: int
    rule: str
    text: str

    def __str__(self) -> str:
        return f"{self.file}:{self.line}: {self.rule} {self.text}"


def _surface() -> tuple[dict[str, set[str]], set[str]]:
    """The public modules of ``surface-1.0.txt`` with their names, and the modules that are standard library only."""
    mods: dict[str, set[str]] = {}
    f = Path(__file__).with_name("surface-1.0.txt")
    if f.is_file():
        for line in f.read_text(encoding="utf-8").splitlines():
            if not line or line.startswith("#"):
                continue
            mod, kind, rest = (line.split(" ", 2) + ["", ""])[:3]
            if kind in ("class", "const", "func", "protocol", "fixture"):
                mods.setdefault(mod, set()).add(re.split(r"[(:\s{]", rest, maxsplit=1)[0])
            else:
                mods.setdefault(mod, set())
    return mods, set(_BARE)


def _files(root: Path) -> list[Path]:
    out = []
    for p in sorted(root.rglob("*.py")):
        rel = p.relative_to(root).parts
        if any(x.startswith(".") or x in _SKIP for x in rel[:-1]):
            continue
        out.append(p)
    return out


def _own_names(root: Path, files: list[Path]) -> set[str]:
    names = {p.stem for p in files}
    for p in files:
        names.update(x for x in p.relative_to(root).parts[:-1] if x.isidentifier())
    return names


def _declared(root: Path) -> set[str]:
    req = root / "requirements.txt"
    out: set[str] = set()
    if req.is_file():
        for line in req.read_text(encoding="utf-8", errors="replace").splitlines():
            name = re.split(r"[<>=!~;\[ #]", line.strip(), maxsplit=1)[0].lower()
            if name:
                out.add(_PIP_TO_IMPORT.get(name, name.replace("-", "_")))
    return out


def _mentions(node: ast.AST, *needles: str) -> bool:
    return any((isinstance(n, ast.Name) and n.id in needles) or (isinstance(n, ast.Attribute) and n.attr in needles)
               or (isinstance(n, ast.Constant) and n.value in needles) for n in ast.walk(node))


def _consts(node: ast.AST) -> set[str]:
    return {n.value for n in ast.walk(node) if isinstance(n, ast.Constant) and isinstance(n.value, str)}


def _own_path(node: ast.AST) -> bool:
    """An expression built from ``__file__`` or ``paths.application()``: the application's own folder."""
    return _mentions(node, "__file__", "application")


def _simple_stmts(tree: ast.AST):
    compound = (ast.If, ast.For, ast.While, ast.With, ast.Try, ast.FunctionDef, ast.AsyncFunctionDef, ast.ClassDef, ast.AsyncFor, ast.AsyncWith)
    for n in ast.walk(tree):
        if isinstance(n, ast.stmt) and not isinstance(n, compound):
            yield n


def _imports(tree: ast.AST):
    for n in ast.walk(tree):
        if isinstance(n, ast.Import):
            for a in n.names:
                yield n, a.name, [], a.asname
        elif isinstance(n, ast.ImportFrom) and n.level == 0 and n.module:
            yield n, n.module, [a.name for a in n.names], None


def _scan(root: Path, p: Path, own: set[str], declared: set[str], surface: dict[str, set[str]]) -> list[Finding]:
    rel = p.relative_to(root).as_posix()
    try:
        tree = ast.parse(p.read_text(encoding="utf-8", errors="replace"), filename=rel)
    except SyntaxError as e:
        return [Finding(rel, e.lineno or 1, "P1", f"the file does not parse: {e.msg}")]
    out: list[Finding] = []
    boot = p.name == _BOOTSTRAP
    sdk_alias: dict[str, str] = {}
    stdlib = sys.stdlib_module_names

    def add(n: ast.AST, rule: str, text: str) -> None:
        out.append(Finding(rel, getattr(n, "lineno", 1), rule, text))

    for node, mod, names, asname in _imports(tree):
        top = mod.split(".")[0]
        if top == "drishti_sdk":
            parts = mod.split(".")
            if any(x.startswith("_") for x in parts[1:]):
                add(node, "P2", f"imports the internal {mod}")
            elif surface and mod != "drishti_sdk" and mod not in surface:
                add(node, "P2", f"{mod} is not a public module of the SDK surface")
            elif surface:
                for nm in names:
                    if nm.startswith("_"):
                        add(node, "P2", f"imports the internal name {mod}.{nm}")
                    elif nm not in surface.get(mod, set()) and f"{mod}.{nm}" not in surface:
                        add(node, "P2", f"{mod}.{nm} is not on the SDK surface")
                    elif f"{mod}.{nm}" in surface:
                        sdk_alias[nm] = f"{mod}.{nm}"
            if asname:
                sdk_alias[asname] = mod
            continue
        if top in stdlib or top in own or top in declared or top in ("drishti_lake", "__future__"):
            continue
        add(node, "P1", f"imports {top}, which is not the standard library, the application's own code, a declared library or the SDK")
    for n in ast.walk(tree):
        if isinstance(n, ast.Attribute) and n.attr.startswith("_") and not n.attr.startswith("__") and isinstance(n.value, ast.Name) \
                and n.value.id in sdk_alias:
            add(n, "P2", f"uses the internal {n.value.id}.{n.attr} of {sdk_alias[n.value.id]}")
    for n in ast.walk(tree):                                                  # P3
        if isinstance(n, ast.Call):
            name = n.func.attr if isinstance(n.func, ast.Attribute) else getattr(n.func, "id", "")
            if name in ("spec_from_file_location", "run_path") and not any(_own_path(a) for a in n.args):
                add(n, "P3", f"{name} of a file outside the application")
            if name in ("exec", "compile") and isinstance(n.func, ast.Name) and n.args and _mentions(n.args[0], "read_text", "read"):
                add(n, "P3", f"{name} of a file's text")
    for s in _simple_stmts(tree):
        calls = {x.func.attr for x in ast.walk(s) if isinstance(x, ast.Call) and isinstance(x.func, ast.Attribute)}
        if ({"framework", "home"} & calls or any(c.startswith("DRISHTI_") for c in _consts(s))) and _consts(s) & _FRAMEWORK_DIRS:
            add(s, "P3", "a framework file reached by path: " + sorted(_consts(s) & _FRAMEWORK_DIRS)[0])
    if not boot:
        for n in ast.walk(tree):                                              # P4
            if isinstance(n, ast.Call) and isinstance(n.func, ast.Attribute):
                tgt = ast.unparse(n.func.value)
                if (tgt == "sys.path" and n.func.attr in ("insert", "append", "extend")) or (tgt == "site" and n.func.attr == "addsitedir"):
                    if not any(_own_path(a) for a in n.args):
                        add(n, "P4", f"{tgt}.{n.func.attr} of a folder that is not the application's own")
            if isinstance(n, (ast.Assign, ast.AugAssign)):
                for t in n.targets if isinstance(n, ast.Assign) else [n.target]:
                    u = ast.unparse(t)
                    if u == "sys.path" or u.startswith("sys.path[") or (u.startswith("os.environ") and "PYTHONPATH" in u):
                        add(n, "P4", f"assigns {u}")
        for n in ast.walk(tree):                                              # P5
            if isinstance(n, ast.Subscript) and isinstance(n.ctx, ast.Load) and "environ" in ast.unparse(n.value) \
                    and isinstance(n.slice, ast.Constant) and n.slice.value in _ROOT_VARS:
                add(n, "P5", f"reads {n.slice.value} from the environment")
            if isinstance(n, ast.Call) and isinstance(n.func, ast.Attribute) and n.func.attr in ("get", "getenv", "pop", "setdefault") \
                    and ("environ" in ast.unparse(n.func.value) or n.func.attr == "getenv") and n.args \
                    and isinstance(n.args[0], ast.Constant) and n.args[0].value in _ROOT_VARS:
                add(n, "P5", f"reads {n.args[0].value} from the environment")
    for n in ast.walk(tree):                                                  # P8
        if isinstance(n, ast.Call):
            name = n.func.attr if isinstance(n.func, ast.Attribute) else getattr(n.func, "id", "")
            text = ast.unparse(n)
            mode_write = name == "open" and any(isinstance(a, ast.Constant) and isinstance(a.value, str) and a.value[:1] in "wax"
                                                for a in list(n.args[1:2]) + [k.value for k in n.keywords if k.arg == "mode"])
            if (mode_write or name in _SETTINGS_WRITES) and not name == "write_app" and "tmp_path" not in text \
                    and re.search(r"\.ini|envs_dir|layered\(|app_file\(", text):
                add(n, "P8", f"writes a settings file other than through drishti_sdk.settings.write_app ({name})")
    return out


def _p6(root: Path, files: list[Path]) -> list[Finding]:
    boot = root / "tools" / _BOOTSTRAP
    out = []
    if not boot.is_file():
        return [Finding(f"tools/{_BOOTSTRAP}", 1, "P6", "the bootstrap file is missing")]
    fw = _where.framework()
    pin = fw / "sdk" / "python" / "drishti_sdk_path.sha256" if fw else None
    if pin is not None and pin.is_file():
        want = pin.read_text(encoding="utf-8").split()[0].lower()
        if hashlib.sha256(boot.read_bytes()).hexdigest() != want:
            out.append(Finding(f"tools/{_BOOTSTRAP}", 1, "P6", "its SHA-256 is not the one the framework pins"))
    for p in files:
        if p.name == _BOOTSTRAP and p != boot:
            out.append(Finding(p.relative_to(root).as_posix(), 1, "P6", "a second copy of the bootstrap"))
    return out


def _p7_and_p8_examples(root: Path) -> list[Finding]:
    from drishti_sdk.settings import RESERVED, app_problems
    from drishti_sdk.settings._layers import _ID, _module_ids
    out: list[Finding] = []
    ids = _module_ids(root)
    for y in sorted(root.rglob("module.yaml")):
        if any(x.startswith(".") or x in _SKIP for x in y.relative_to(root).parts[:-1]):
            continue
        lines = y.read_text(encoding="utf-8", errors="replace").splitlines()
        listed: list[str] = []
        for i, line in enumerate(lines):
            if re.match(r"^\s*cli:\s*$", line):
                for nxt in lines[i + 1:]:
                    m = re.match(r"^\s*-\s*(\S+)\s*$", nxt)
                    if not m:
                        break
                    listed.append(m.group(1).strip("\"'"))
        for rel in listed:
            f = y.parent / rel
            where = f.relative_to(root).as_posix() if f.exists() else rel
            if not f.is_file():
                out.append(Finding(where, 1, "P7", "the command file a module.yaml lists under cli: does not exist"))
                continue
            tree = ast.parse(f.read_text(encoding="utf-8", errors="replace"))
            reg = next((n for n in tree.body if isinstance(n, ast.FunctionDef) and n.name == "register"), None)
            if reg is None or [a.arg for a in reg.args.args] != ["groups", "srv", "ctx"] or reg.args.vararg or reg.args.kwonlyargs:
                out.append(Finding(where, getattr(reg, "lineno", 1), "P7", "no register(groups, srv, ctx) with exactly those three parameters"))
            for n in ast.walk(tree):
                if isinstance(n, ast.Subscript) and isinstance(n.value, ast.Name) and n.value.id == "ctx":
                    out.append(Finding(where, n.lineno, "P7", "subscripts ctx: use its attributes"))
                if isinstance(n, ast.Call) and isinstance(n.func, ast.Attribute) and isinstance(n.func.value, ast.Name) \
                        and n.func.value.id == "ctx" and n.func.attr == "get":
                    out.append(Finding(where, n.lineno, "P7", "calls ctx.get: use its attributes"))
            for node, mod, names, _ in _imports(tree):
                if mod.split(".")[0] in sys.stdlib_module_names or mod.split(".")[0] == "__future__":
                    continue
                if mod.split(".")[0] != "drishti_sdk" or not any(mod == b or mod.startswith(b + ".") and b == "drishti_sdk.run" for b in _BARE):
                    out.append(Finding(where, node.lineno, "P7", f"imports {mod}: a command file may import only the standard library and "
                                                                 "the SDK's standard-library modules"))
    for ex in sorted(root.glob("settings/*.ini.example")):
        stem = ex.name[: -len(".ini.example")]
        if stem in RESERVED or not _ID.match(stem) or (ids and stem not in ids):
            out.append(Finding(ex.relative_to(root).as_posix(), 1, "P8", "the example's name is reserved or is not a module id of the application"))
        else:
            out += [Finding(ex.relative_to(root).as_posix(), 1, "P8", t) for t in app_problems(ex, ids)]
    return out


def _all(root: Path) -> list[Finding]:
    files = _files(root)
    surface, _ = _surface()
    own, declared = _own_names(root, files), _declared(root)
    out: list[Finding] = []
    for p in files:
        out += _scan(root, p, own, declared, surface)
    out += _p6(root, files) + _p7_and_p8_examples(root)
    return sorted(out, key=lambda f: (f.file, f.line, f.rule))


def _allowance(path: Path) -> dict[tuple[str, str], int]:
    out: dict[tuple[str, str], int] = {}
    if path.is_file():
        for line in path.read_text(encoding="utf-8").splitlines():
            if not line.strip() or line.lstrip().startswith("#"):
                continue
            parts = [x.strip() for x in line.split("|")]
            if len(parts) >= 3 and parts[2].isdigit():
                out[(parts[0], parts[1])] = int(parts[2])
    return out


def check(root: Path, allowance: Path | None = None) -> list[Finding]:
    """Every breach of an application tree not on its allowance file; an allowance line that no longer matches is a finding too."""
    root = Path(root).resolve()
    allow = _allowance(allowance if allowance is not None else root / "sdk-allowance.txt")
    found = _all(root)
    out: list[Finding] = []
    seen: dict[tuple[str, str], int] = {}
    for f in found:
        key = (f.file, f.rule)
        seen[key] = seen.get(key, 0) + 1
        if f.rule in _NO_ALLOWANCE or seen[key] > allow.get(key, 0):
            out.append(f)
    for (file, rule), n in sorted(allow.items()):
        if rule in _NO_ALLOWANCE:
            out.append(Finding(file, 1, rule, f"{rule} takes no allowance"))
        elif seen.get((file, rule), 0) < n:
            out.append(Finding(file, 1, rule, f"the allowance says {n} but {seen.get((file, rule), 0)} are found: lower the line"))
    return out


def count(root: Path) -> dict[str, int]:
    """Breaches per rule with no allowance applied: the baseline."""
    out = dict.fromkeys(RULES, 0)
    for f in _all(Path(root).resolve()):
        out[f.rule] += 1
    return out


def main(argv: list[str] | None = None) -> int:
    """The command line; exit 0 clean, 1 findings, 2 usage."""
    ap = argparse.ArgumentParser(prog="python -m drishti_sdk.conformance", description=__doc__.split("\n\n")[0])
    ap.add_argument("root", help="the application's root folder")
    ap.add_argument("--allowance", help="the allowance file (default: sdk-allowance.txt at the root)")
    ap.add_argument("--count", action="store_true", help="print the breaches per rule with no allowance applied (the baseline)")
    try:
        a = ap.parse_args(argv)
    except SystemExit as e:
        return 2 if e.code else 0
    root = Path(a.root)
    if not root.is_dir():
        print(f"{root} is not a folder", file=sys.stderr)
        return 2
    if a.count:
        for rule, n in count(root).items():
            print(f"{rule} {n}")
        return 0
    found = check(root, Path(a.allowance) if a.allowance else None)
    for f in found:
        print(f)
    print(f"{len(found)} finding(s)")
    return 1 if found else 0


if __name__ == "__main__":
    sys.exit(main())
