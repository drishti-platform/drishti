# Project Drishti · Any data. Any domain. One grammar.
#
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
# All rights reserved.
#
# PROPRIETARY AND CONFIDENTIAL.
#
# This file is the confidential and proprietary property of Ashutosh Sinha.
# Copying, use, modification, distribution or disclosure of this
# file, via any medium, is strictly prohibited except with the express prior
# written permission of the copyright holder.
#
# See the LICENSE file in the root of this repository.

"""Python in the browser for previews (Drishti Elements' ``drishti-python``, preview; design PY-0): the console's side.

A module ships a browser function as one plain ``.py`` file and a declaration under ``browser.python`` of its ``module.yaml``. The console:

* **checks** each declaration and file (:func:`problems`, also run by ``drishti.py module check`` on a module folder): the syntax tree
  imports only ``math``, ``numpy``, ``scipy.*`` and a short pure standard-library list; no ``js``, ``pyodide``, ``os``, ``sys``, ``io``,
  ``importlib``, ``ctypes``; no ``eval``, ``exec``, ``compile``, ``open``, ``__import__``; no module state besides constants; the file at most
  20 KB with one public function of the declared name whose parameters are the declaration's ``in``; vectors present; a known kind for every
  value. A refused function is left out of the table, said once in the log;
* **serves** an accepted file at ``/static/modules/<id>/<sha256>/<file>`` (immutable: the address names the content), and nothing else of
  the module's ``browser/`` folder;
* **hands the page the table** (``GET /api/elements/python``: the runtime's address, the worker's and the functions: name, url, sha256,
  packages, in, out, timeoutMs, mirrors), a host-set option: a page or a Sutra cannot name a file.

Off unless ``elements.python.enabled`` (then the worker's address, the table and the files answer 404). The runtime is Calc's
(``/pyodide/<version>/``, installed by ``python tools/drishti.py calc install``). Every figure the browser computes is a preview: no route
that stores, exports, pins, approves or checks a limit takes a figure from the page (server-computes-risk)."""
from __future__ import annotations

import ast
import hashlib
import logging
import re
from pathlib import Path

import yaml

LOG = logging.getLogger("drishti.console.browser_python")

MAX_BYTES = 20 * 1024
KINDS = frozenset({"number", "boolean", "string", "null", "float64[]", "float32[]", "int32[]", "uint8[]", "matrix"})
PACKAGES = frozenset({"numpy", "scipy"})
#: imports a browser function may name: the maths packages and a short pure standard-library list
ALLOWED_IMPORTS = frozenset({"math", "cmath", "numpy", "scipy", "statistics", "functools", "itertools", "operator", "bisect", "heapq", "fractions",
                             "decimal", "dataclasses", "typing", "collections", "enum", "numbers", "__future__"})
FORBIDDEN_NAMES = frozenset({"eval", "exec", "compile", "open", "__import__", "globals", "locals", "vars", "getattr", "setattr", "delattr",
                             "breakpoint", "input", "memoryview", "__builtins__"})
#: names and attributes that reach the interpreter or the page through an allowed module (``statistics.sys.modules[...]``,
#: ``sys.meta_path[-1].jsproxies``) or fetch an attribute by a computed name: refused as a name, an attribute and an imported name
FORBIDDEN_REACH = frozenset({"sys", "os", "modules", "meta_path", "path_hooks", "path_importer_cache", "jsproxies", "js", "pyodide",
                             "builtins", "attrgetter", "methodcaller", "importlib", "loader", "__loader__", "__spec__",
                             # review S15 R2 6.5: modules re-exported by allowed ones (dataclasses.inspect, numpy.ctypeslib) and string evaluation
                             "inspect", "types", "gc", "pickle", "marshal", "ctypes", "ctypeslib", "weakref", "copyreg", "get_type_hints",
                             "ForwardRef", "subprocess", "socket", "threading", "io", "pathlib", "shutil", "tempfile", "linecache", "tokenize"})
#: attributes of frames, tracebacks, generators and coroutines: each reaches a frame's builtins and globals ((i for i in ()).gi_frame.f_builtins)
FRAME_ATTRS = frozenset({"gi_frame", "gi_code", "gi_yieldfrom", "gi_suspended", "cr_frame", "cr_code", "cr_await", "cr_origin", "ag_frame", "ag_code",
                         "ag_await", "f_back", "f_builtins", "f_code", "f_globals", "f_locals", "f_lasti", "f_lineno", "f_trace", "f_trace_lines",
                         "f_trace_opcodes", "f_generator", "tb_frame", "tb_next", "tb_lasti", "tb_lineno", "co_consts", "co_code", "co_names"})
NAME = re.compile(r"^[a-z_][a-z0-9_]*$")
MIRRORS = re.compile(r"^drishti-math(-finance)?:[A-Za-z][A-Za-z0-9]*$")


def enabled(settings) -> bool:
    return str(settings.get("elements.python.enabled", False)).lower() in ("true", "1", "yes", "on")


def _constant(node) -> bool:
    """A module-level value that is a constant: literals, and tuples and frozensets of constants (a list, set or dict can be changed: state)."""
    if isinstance(node, ast.Constant):
        return True
    if isinstance(node, ast.Tuple):                         # a list, set or dict is mutable: module state, never a constant
        return all(_constant(e) for e in node.elts)
    if isinstance(node, ast.UnaryOp) and isinstance(node.op, (ast.USub, ast.UAdd)):
        return _constant(node.operand)
    if isinstance(node, ast.BinOp) and isinstance(node.op, (ast.Add, ast.Sub, ast.Mult, ast.Div, ast.Pow)):
        return _constant(node.left) and _constant(node.right)
    if isinstance(node, ast.Call) and isinstance(node.func, ast.Name) and node.func.id == "frozenset" and len(node.args) <= 1:
        return all(_constant(a) for a in node.args)
    return False


def source_problems(text: str, function: str, params: list[str], where: str = "the file") -> list[str]:
    """What a browser function's source breaks of the review rules (empty: none)."""
    out = []
    if len(text.encode("utf-8")) > MAX_BYTES:
        out.append(f"{where} is larger than {MAX_BYTES // 1024} KB")
    try:
        tree = ast.parse(text)
    except SyntaxError as e:
        return out + [f"{where} does not parse: line {e.lineno}: {e.msg}"]
    for node in ast.walk(tree):
        if isinstance(node, ast.Import):
            for a in node.names:
                if a.name.split(".")[0] not in ALLOWED_IMPORTS:
                    out.append(f"{where} line {node.lineno}: imports {a.name} (only math, numpy, scipy and a short pure standard-library list)")
                if a.asname and (a.asname in FORBIDDEN_REACH or a.asname in FORBIDDEN_NAMES):
                    out.append(f"{where} line {node.lineno}: imports as {a.asname}")
        elif isinstance(node, ast.ImportFrom):
            if node.level or (node.module or "").split(".")[0] not in ALLOWED_IMPORTS:
                out.append(f"{where} line {node.lineno}: imports from {'.' * node.level}{node.module or ''} (only math, numpy, scipy and a short pure standard-library list)")
            for a in node.names:
                if a.name == "*":
                    out.append(f"{where} line {node.lineno}: imports * (name what is imported)")
                elif a.name in FORBIDDEN_REACH or a.name in FORBIDDEN_NAMES or a.name in FRAME_ATTRS or a.name.startswith("_"):
                    out.append(f"{where} line {node.lineno}: imports {a.name}")
                if a.asname and (a.asname in FORBIDDEN_REACH or a.asname in FORBIDDEN_NAMES):
                    out.append(f"{where} line {node.lineno}: imports as {a.asname}")
        elif isinstance(node, ast.Name) and (node.id in FORBIDDEN_NAMES or node.id in FORBIDDEN_REACH):
            out.append(f"{where} line {node.lineno}: names {node.id}")
        elif isinstance(node, ast.Attribute) and node.attr in FORBIDDEN_REACH:
            out.append(f"{where} line {node.lineno}: reaches {node.attr}")
        elif isinstance(node, ast.Attribute) and node.attr.startswith("_"):      # private and dunder alike (collections._sys, x.__class__)
            out.append(f"{where} line {node.lineno}: reaches {node.attr}")
        elif isinstance(node, ast.Attribute) and node.attr in FRAME_ATTRS:
            out.append(f"{where} line {node.lineno}: reaches {node.attr}")
        elif isinstance(node, ast.Match):                   # a class pattern reads attributes by keyword (case object(sys=m)): no match at all
            out.append(f"{where} line {node.lineno}: match (write if and elif)")
        elif isinstance(node, (ast.MatchClass, ast.MatchMapping, ast.MatchAs, ast.MatchStar)):
            out.append(f"{where} line {getattr(node, 'lineno', 0)}: match pattern")
        elif isinstance(node, (ast.Global, ast.Nonlocal)):
            out.append(f"{where} line {node.lineno}: {type(node).__name__.lower()} state")
    public = []
    for node in tree.body:
        if isinstance(node, (ast.Import, ast.ImportFrom)):
            continue
        if isinstance(node, ast.Expr) and isinstance(node.value, ast.Constant) and isinstance(node.value.value, str):
            continue                                                       # the docstring
        if isinstance(node, (ast.FunctionDef,)):
            if not node.name.startswith("_"):
                public.append(node)
            continue
        if isinstance(node, (ast.Assign, ast.AnnAssign)) and node.value is not None and _constant(node.value):
            targets = node.targets if isinstance(node, ast.Assign) else [node.target]
            if all(isinstance(t, ast.Name) and t.id.isupper() for t in targets):
                continue
        out.append(f"{where} line {node.lineno}: module state besides constants (an UPPER_CASE constant, imports and functions only)")
    fn = [f for f in public if f.name == function]
    if not fn:
        out.append(f"{where} has no public function {function}")
    else:
        a = fn[0].args
        got = [x.arg for x in a.posonlyargs + a.args + a.kwonlyargs]
        if a.vararg or a.kwarg or sorted(got) != sorted(params):
            out.append(f"{where}: {function}({', '.join(got)}) does not take exactly the declared in: {', '.join(params) or 'nothing'}")
    return out


def declaration_problems(d) -> list[str]:
    """What one ``browser.python`` entry breaks (the file aside)."""
    if not isinstance(d, dict):
        return ["an entry of browser.python is a mapping"]
    name = str(d.get("name") or "")
    out = [] if NAME.match(name) else [f"name {name!r}: a Python function name"]
    if not isinstance(d.get("file"), str) or not d["file"].endswith(".py") or d["file"].startswith(("/", "..")) or ".." in Path(d["file"]).parts:
        out.append(f"{name}: file is a .py path inside the module")
    packages = d.get("packages") or []
    if not isinstance(packages, list):
        out.append(f"{name}: packages is a list (numpy, scipy)")
        packages = []
    for p in packages:
        if not isinstance(p, str) or p not in PACKAGES:
            out.append(f"{name}: package {p} is not in the runtime (numpy, scipy)")
    spec_in = d.get("in") or {}
    if not isinstance(spec_in, dict) or any(not NAME.match(str(k)) or not isinstance(v, str) or v not in KINDS for k, v in spec_in.items()):
        out.append(f"{name}: in is a mapping of parameter names to kinds ({', '.join(sorted(KINDS))})")
    o = d.get("out")
    if not ((isinstance(o, str) and o in KINDS) or (isinstance(o, dict) and o and all(NAME.match(str(k)) and isinstance(v, str) and v in KINDS
                                                                                    for k, v in o.items()))):
        out.append(f"{name}: out is a kind or a mapping of names to kinds")
    t = d.get("timeoutMs", 2000)
    if not isinstance(t, (int, float)) or isinstance(t, bool) or not 0 < t <= 60000:
        out.append(f"{name}: timeoutMs is a number of milliseconds up to 60000")
    if d.get("mirrors") is not None and not MIRRORS.match(str(d["mirrors"])):
        out.append(f"{name}: mirrors names a drishti-math function (drishti-math:quantile)")
    if d.get("vectors") is not None and not isinstance(d.get("vectors"), str):
        out.append(f"{name}: vectors is a path inside the module")
    if not d.get("mirrors") and not d.get("vectors"):
        out.append(f"{name}: a function without mirrors carries vectors (written by the server's CPython from the same file)")
    return out


def problems(folder: Path, manifest: dict | None = None) -> dict[str, list[str]]:
    """Every ``browser.python`` entry of the module at ``folder`` and what it breaks: {name: [problem, ...]} (an empty list: accepted)."""
    folder = Path(folder)
    if manifest is None:
        try:
            manifest = yaml.safe_load((folder / "module.yaml").read_text(encoding="utf-8")) or {}
        except (OSError, ValueError, yaml.YAMLError) as e:
            return {"module.yaml": [f"cannot read it: {e}"]}
    if not isinstance(manifest, dict):
        return {"module.yaml": ["it is not a mapping"]}
    browser = manifest.get("browser")
    entries = browser.get("python") if isinstance(browser, dict) else None
    if entries is not None and not isinstance(entries, list):
        return {"browser.python": ["browser.python is a list of function declarations"]}
    out: dict[str, list[str]] = {}
    for i, d in enumerate(entries or []):
        name = str(d.get("name")) if isinstance(d, dict) and d.get("name") is not None else f"entry {i + 1}"
        try:                                                   # one malformed declaration never takes the module's other functions down
            why = declaration_problems(d)
            if not why:
                f = folder / d["file"]
                if not f.is_file():
                    why.append(f"{name}: {d['file']} is not in the module")
                else:
                    why += source_problems(f.read_text(encoding="utf-8"), name, list((d.get("in") or {}).keys()), d["file"])
                if d.get("vectors") and not (folder / d["vectors"]).is_file():
                    why.append(f"{name}: vectors {d['vectors']} is not in the module")
        except (OSError, ValueError, TypeError, AttributeError) as e:
            why = [f"{name}: cannot be read: {type(e).__name__}"]
        if name in out:
            why.append(f"{name} is declared twice")
        out[name] = why
    return out


def table_id(module_id: str) -> str:
    """A module id as the runner's function names write it (Elements: ``<module>.<function>``, the module part ``[a-z][a-z0-9-]*``): ``_`` as ``-``."""
    return str(module_id).replace("_", "-")


class Functions:
    """The accepted browser functions of the active modules: the table a page gets and the files served. Rebuilt when the module parts change."""

    def __init__(self):
        self._key = None
        self._table: list[dict] = []
        self._files: dict[tuple[str, str, str], Path] = {}

    def refresh(self, parts) -> None:
        """Rebuilds the table when the module parts changed; a module whose declarations cannot be read is left out alone, said in the log."""
        key = getattr(getattr(parts, "snapshot", None), "fingerprint", None)
        if key is not None and key == self._key:
            return
        table, files = [], {}
        named: set[str] = set()
        for p in sorted((getattr(getattr(parts, "snapshot", None), "parts", None) or {}).values(), key=lambda p: p.id):
            try:
                rows, held = self._module(p)
            except Exception as e:  # noqa: BLE001 - one module's broken declarations never take the other modules' functions down
                LOG.warning("browser python: module %s left out: %s", getattr(p, "id", "?"), type(e).__name__)
                continue
            for row in rows:
                if row["name"] in named:                      # two module ids that read alike once _ is -: the second is left out
                    LOG.warning("browser python: %s left out: another module's function has that name", row["name"])
                    continue
                named.add(row["name"])
                table.append(row)
            files.update(held)
        self._table, self._files, self._key = table, files, key

    @staticmethod
    def _module(p) -> tuple[list[dict], dict]:
        """One module's accepted functions (its table rows) and their files."""
        folder = Path(p.folder)
        try:
            manifest = yaml.safe_load((folder / "module.yaml").read_text(encoding="utf-8")) or {}
        except (OSError, ValueError, yaml.YAMLError):
            return [], {}
        rows, files = [], {}
        browser = manifest.get("browser") if isinstance(manifest, dict) else None
        entries = {str(d.get("name")): d for d in (browser.get("python") or []) if isinstance(d, dict)} \
            if isinstance(browser, dict) and isinstance(browser.get("python") or [], list) else {}
        for name, why in problems(folder, manifest).items():
            if why or name not in entries:
                LOG.warning("browser python: %s.%s left out: %s", p.id, name, "; ".join(why) or "unreadable")
                continue
            d = entries[name]
            data = (folder / d["file"]).read_bytes()
            sha = hashlib.sha256(data).hexdigest()
            files[(p.id, sha, d["file"])] = folder / d["file"]
            rows.append({"name": f"{table_id(p.id)}.{name}", "module": p.id, "url": f"/static/modules/{p.id}/{sha}/{d['file']}", "sha256": sha,
                         "file": d["file"], "packages": list(d.get("packages") or []), "in": dict(d.get("in") or {}), "out": d["out"],
                         "timeoutMs": d.get("timeoutMs", 2000), "mirrors": d.get("mirrors")})
        return rows, files

    def table(self) -> list[dict]:
        return list(self._table)

    def file(self, module: str, sha: str, path: str) -> Path | None:
        """The file of an accepted function at that address, or None."""
        return self._files.get((module, sha, path))
