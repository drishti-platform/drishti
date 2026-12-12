#!/usr/bin/env python3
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

"""The domain-free synthetic data generator of the benchmarks (docs/admin/BENCHMARK.md, section 4.2): it reads a small SCHEMA file (kinds,
columns with their types and distributions, keys and relations, the dates and the row count) and writes JSON Lines to an output folder you
name, seeded: the same schema, seed and arguments make the same bytes. The framework ships one schema, ``workplan`` (tasks, projects,
teams, vendors: tools/bench/schemas/workplan.schema.json); an application ships its own beside its own tools (for example ``trades``,
found through DRISHTI_APP_HOME). The generator names no domain.

    python tools/bench/schemagen.py describe --schema workplan
    python tools/bench/schemagen.py generate --schema workplan --out <folder> --days 5 --rows 2000 --end 2026-10-30
    python tools/bench/schemagen.py generate --schema workplan --out <folder> --kinds team,vendor,project --check
    python tools/bench/schemagen.py generate --schema <file>.schema.json --out <folder> --kinds task --days 1 --rows 10000 --parquet

The schema file (JSON; schema_format 1):

* ``params``: numbers an expression may name (``vendors: 250000``), changed with ``--param name=value``; ``consts``: lists and tables an
  expression may index.
* ``kinds.<name>``: ``table`` (the lake table), ``key`` (a column that is unique), ``daily: true`` (rows for each business date, the file name
  ``<table>.<date>.jsonl``) or ``rows`` (a count or an expression over params and consts: one file ``<table>.jsonl``), ``rows_per_day``,
  ``vars`` (hidden values, drawn first, in order) and ``columns`` (``name``, ``type``, ``gen``), written in the order listed.
* ``gen`` is one expression: the row index ``i``, the business date ``day``, params, consts, the vars and the columns before it; arithmetic,
  comparisons, ``x if c else y``, f-strings, indexing, and the functions of FUNCTIONS (``uniform``, ``gauss``, ``randrange``, ``choice``,
  ``add_days`` ...). The draws come from one seeded generator, in the order the fields are listed, so a field that draws only on a
  condition draws only then. Types: str, int, float (an int is allowed: written as it is), date (written as an ISO date), ts, bool.
* ``relations``: ``{"from": "task.VENDOR", "to": "vendor.VENDOR_ID"}``, checked on what was written (``--check``, ``check_relations``).
* ``bench``: what a benchmark needs of the data (the table, the key, the views and the rollup of tools/bench/pivot_bench.py).

JSON Lines only; Parquet, where a benchmark wants it, is made from those lines by tools/bench/schemagen_parquet.py (``--parquet``).
The output folder is always named (never a default), and never inside the repository.
"""
from __future__ import annotations

import argparse
import ast
import gzip
import json
import math
import os
import random
import sys
import zlib
from datetime import date, timedelta
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SCHEMA_DIR = Path(__file__).resolve().parent / "schemas"
SCHEMA_FORMAT = 1
TYPES = {"str": {str}, "int": {int}, "float": {int, float}, "date": {date}, "ts": {str}, "bool": {bool}}
SEED = 20261102

_NODES = (ast.Expression, ast.BinOp, ast.UnaryOp, ast.BoolOp, ast.Compare, ast.IfExp, ast.Call, ast.Name, ast.Load, ast.Constant,
          ast.Subscript, ast.Tuple, ast.List, ast.Dict, ast.JoinedStr, ast.FormattedValue, ast.Slice,
          ast.Add, ast.Sub, ast.Mult, ast.Div, ast.FloorDiv, ast.Mod, ast.Pow, ast.USub, ast.UAdd, ast.Not, ast.And, ast.Or,
          ast.Eq, ast.NotEq, ast.Lt, ast.LtE, ast.Gt, ast.GtE, ast.In, ast.NotIn)


class SchemaError(ValueError):
    """The schema file is not valid: the message names the kind, the field and what is wrong."""


def add_days(d: date, n: int) -> date:
    return d + timedelta(days=int(n))


def iso(d: date) -> str:
    return d.isoformat()


def split(s: str, sep: str) -> list:
    return s.split(sep)


#: the functions an expression may call (the draws are bound to the run's generator: see _functions)
FUNCTIONS = ("uniform", "gauss", "randrange", "randint", "choice", "add_days", "iso", "split", "round", "int", "float", "str", "min",
             "max", "abs", "len", "log", "exp", "sqrt", "floor", "ceil")


def _functions(rng: random.Random) -> dict:
    return {"uniform": rng.uniform, "gauss": rng.gauss, "randrange": rng.randrange, "randint": rng.randint, "choice": rng.choice,
            "add_days": add_days, "iso": iso, "split": split, "round": round, "int": int, "float": float, "str": str, "min": min,
            "max": max, "abs": abs, "len": len, "log": math.log, "exp": math.exp, "sqrt": math.sqrt, "floor": math.floor,
            "ceil": math.ceil}


def compile_expr(text: str, known: set[str], where: str):
    """The expression as a code object, after checking it uses only the allowed syntax, the allowed functions and names already known."""
    if not isinstance(text, str) or not text.strip():
        raise SchemaError(f"{where}: an expression is required")
    try:
        tree = ast.parse(text.strip(), mode="eval")
    except SyntaxError as e:
        raise SchemaError(f"{where}: not an expression ({e.msg}): {text}") from None
    for node in ast.walk(tree):
        if not isinstance(node, _NODES):
            raise SchemaError(f"{where}: '{type(node).__name__}' is not allowed in an expression: {text}")
        if isinstance(node, ast.Call) and not (isinstance(node.func, ast.Name) and node.func.id in FUNCTIONS):
            raise SchemaError(f"{where}: only these functions may be called: {', '.join(FUNCTIONS)}")
        if isinstance(node, ast.Call) and node.keywords:
            raise SchemaError(f"{where}: functions take positional arguments only")
        if isinstance(node, ast.Name) and node.id not in known:
            raise SchemaError(f"{where}: '{node.id}' is not known here (earlier fields, params, consts, i, day): {text}")
    return compile(tree, f"<{where}>", "eval")


class Field:
    def __init__(self, name: str, type_: str, gen: str, known: set[str], where: str):
        if type_ not in TYPES:
            raise SchemaError(f"{where}: type '{type_}' is not one of {', '.join(TYPES)}")
        self.name, self.type, self.text = name, type_, gen
        self.code = compile_expr(gen, known, f"{where}.gen")
        self.ok = TYPES[type_]


class Kind:
    def __init__(self, schema: "Schema", name: str, spec: dict, base: set[str]):
        where = f"kinds.{name}"
        self.name, self.table, self.key = name, spec.get("table", name), spec.get("key")
        self.daily = bool(spec.get("daily"))
        self.rows_per_day = int(spec.get("rows_per_day", 1000))
        self.rows_text = spec.get("rows")
        if not self.daily and self.rows_text is None:
            raise SchemaError(f"{where}: a kind has either daily: true or rows")
        known = set(base)
        self.rows_code = None if self.rows_text is None else compile_expr(str(self.rows_text), known, f"{where}.rows")
        known |= {"i", "day"}
        self.vars, self.columns = [], []
        for v in spec.get("vars", []):
            self.vars.append(Field(v["name"], v.get("type", "str"), v["gen"], known, f"{where}.vars.{v['name']}"))
            known.add(v["name"])
        names = set()
        for c in spec.get("columns", []):
            if c["name"] in names:
                raise SchemaError(f"{where}: column {c['name']} is listed twice")
            if c["name"] in known and c["name"] not in ("i", "day"):
                raise SchemaError(f"{where}: column {c['name']} shadows an earlier name")
            self.columns.append(Field(c["name"], c.get("type", "str"), c["gen"], known, f"{where}.columns.{c['name']}"))
            known.add(c["name"])
            names.add(c["name"])
        if not self.columns:
            raise SchemaError(f"{where}: no columns")
        if self.key is not None and self.key not in names:
            raise SchemaError(f"{where}: the key {self.key} is not one of the columns")
        schema_names = set(self.vars_names()) & names
        if schema_names:
            raise SchemaError(f"{where}: {sorted(schema_names)} is both a var and a column")

    def vars_names(self) -> list[str]:
        return [v.name for v in self.vars]

    def column_names(self) -> list[str]:
        return [c.name for c in self.columns]


class Schema:
    def __init__(self, doc: dict, source: str = "<dict>"):
        if doc.get("schema_format") != SCHEMA_FORMAT:
            raise SchemaError(f"{source}: schema_format must be {SCHEMA_FORMAT}")
        self.source, self.name, self.description = source, doc.get("schema", Path(source).name), doc.get("description", "")
        self.params, self.consts, self.bench = dict(doc.get("params", {})), dict(doc.get("consts", {})), dict(doc.get("bench", {}))
        self.dates = dict(doc.get("dates", {}))
        self.relations = list(doc.get("relations", []))
        base = set(self.params) | set(self.consts) | set(FUNCTIONS)
        self.kinds = {n: Kind(self, n, s, base) for n, s in doc.get("kinds", {}).items()}
        if not self.kinds:
            raise SchemaError(f"{source}: no kinds")
        for r in self.relations:
            for side in ("from", "to"):
                k, _, c = str(r.get(side, "")).partition(".")
                if k not in self.kinds or c not in self.kinds[k].column_names():
                    raise SchemaError(f"relations: {side} '{r.get(side)}' is not kind.column of this schema")

    # ---- rows ---------------------------------------------------------------------------------------------------------------------

    def row_count(self, kind: str, params: dict | None = None) -> int:
        """The rows of a static kind (its ``rows``, an integer or an expression over the params and consts)."""
        k = self.kinds[kind]
        if k.rows_code is None:
            raise ValueError(f"kind {kind} is daily: its rows are asked per day")
        return int(eval(k.rows_code, self._env(random.Random(0), params), {}))

    def _env(self, rng: random.Random, params: dict | None) -> dict:
        env = {"__builtins__": {}, **self.consts, **self.params, **(params or {}), **_functions(rng)}
        return env

    def rows(self, kind: str, *, seed: int = SEED, day: date | None = None, start: int = 0, count: int | None = None,
             params: dict | None = None):
        """The rows of a kind, each a dict in column order, JSON-ready. A daily kind needs its ``day``: its generator is seeded with
        seed * 1,000,003 + the day's ordinal (so days can be made in any order); a static kind with the seed and its name. ``start`` is the
        index of the first row, ``count`` the rows (a static kind: its ``rows``; a daily kind: its ``rows_per_day``)."""
        k = self.kinds[kind]
        if k.daily:
            if day is None:
                raise ValueError(f"kind {kind} is daily: pass its day")
            rng = random.Random(seed * 1_000_003 + day.toordinal())
            n = k.rows_per_day if count is None else count
        else:
            rng = random.Random(seed * 1_000_003 + zlib.crc32(kind.encode()))
            n = self.row_count(kind, params) if count is None else count
        env = self._env(rng, params)
        steps = [(f, False) for f in k.vars] + [(f, True) for f in k.columns]
        for i in range(start, start + n):
            loc = {"i": i, "day": day}
            row = {}
            for f, out in steps:
                v = eval(f.code, env, loc)
                if type(v) not in f.ok:
                    raise SchemaError(f"kinds.{kind}.{f.name}: '{f.text}' gave {type(v).__name__} {v!r} on row {i}, the type is {f.type}")
                loc[f.name] = v
                if out:
                    row[f.name] = v.isoformat() if type(v) is date else v
            yield row


def resolve(ref: str | os.PathLike) -> Path:
    """A schema's file: a path, or a name found in this folder's schemas/, then in $DRISHTI_APP_HOME/tools/bench/schemas/."""
    p = Path(ref).expanduser()
    if p.suffix == ".json" or os.sep in str(ref):
        if not p.is_file():
            raise SchemaError(f"no schema file {p}")
        return p
    tried = [SCHEMA_DIR / f"{ref}.schema.json"]
    app = os.environ.get("DRISHTI_APP_HOME")
    if app:
        tried.append(Path(app) / "tools" / "bench" / "schemas" / f"{ref}.schema.json")
    for t in tried:
        if t.is_file():
            return t
    raise SchemaError(f"no schema named '{ref}' (looked in {', '.join(str(t.parent) for t in tried)}; DRISHTI_APP_HOME names an application's folder)")


def load(ref: str | os.PathLike | dict) -> Schema:
    if isinstance(ref, dict):
        return Schema(ref)
    p = resolve(ref)
    return Schema(json.loads(p.read_text(encoding="utf-8")), str(p))


# ---- writing -----------------------------------------------------------------------------------------------------------------------

def business_days(end: date, n: int) -> list[date]:
    """n weekdays ending at end, oldest first."""
    out, d = [], end
    while len(out) < n:
        if d.weekday() < 5:
            out.append(d)
        d -= timedelta(days=1)
    return sorted(out)


def check_out_dir(out: str | os.PathLike | None) -> Path:
    """The output folder the caller named: required, and never inside the repository."""
    if not out:
        raise SystemExit("schemagen: name the output folder (--out): there is no default")
    p = Path(out).expanduser().absolute()
    try:
        p.relative_to(ROOT)
    except ValueError:
        return p
    raise SystemExit(f"schemagen: {p} is inside the repository: name a folder outside it")


def write_jsonl(path: Path, rows, gz: bool = False) -> int:
    """The rows as JSON Lines (compact separators), gzipped when asked; returns the count."""
    n = 0
    opener = (lambda: gzip.open(path, "wt", encoding="utf-8", compresslevel=1)) if gz else (lambda: open(path, "w", encoding="utf-8"))
    with opener() as f:
        for r in rows:
            f.write(json.dumps(r, separators=(",", ":")))
            f.write("\n")
            n += 1
    return n


def file_name(kind: Kind, day: date | None, gz: bool) -> str:
    return f"{kind.table}.{day.isoformat()}.jsonl" + (".gz" if gz else "") if day else f"{kind.table}.jsonl" + (".gz" if gz else "")


def generate(schema: Schema, out: Path, *, kinds: list[str] | None = None, seed: int = SEED, days: int = 1, end: date | None = None,
             rows_per_day: int | None = None, params: dict | None = None, gz: bool = False, log=print) -> dict:
    """Writes the kinds under out (one file for a static kind, one a business date for a daily kind) and returns
    ``{kind: {"files": [...], "rows": n}}``. A daily kind's day d holds rows from d's position times rows_per_day on, so ids never repeat."""
    out.mkdir(parents=True, exist_ok=True)
    end = end or date.fromisoformat(schema.dates.get("end", "2026-10-30"))
    made = {}
    for name in kinds or list(schema.kinds):
        k = schema.kinds[name]
        files, total = [], 0
        if k.daily:
            per = rows_per_day or k.rows_per_day
            for pos, d in enumerate(business_days(end, days)):
                path = out / file_name(k, d, gz)
                total += write_jsonl(path, schema.rows(name, seed=seed, day=d, start=pos * per, count=per, params=params), gz)
                files.append(str(path))
        else:
            path = out / file_name(k, None, gz)
            total = write_jsonl(path, schema.rows(name, seed=seed, params=params), gz)
            files.append(str(path))
        made[name] = {"files": files, "rows": total}
        log(f"schemagen: {name}: {total:,} rows in {len(files)} file(s)")
    return made


def read_jsonl(path: str | os.PathLike):
    opener = gzip.open if str(path).endswith(".gz") else open
    with opener(path, "rt", encoding="utf-8") as f:
        for line in f:
            yield json.loads(line)


def check_relations(schema: Schema, made: dict) -> list[str]:
    """What the files written break: a key that repeats, and a relation whose child value is not a key of the parent. Only the kinds
    written are checked; a relation to a kind not written is skipped (reported as such)."""
    problems = []
    keys: dict[str, set] = {}
    for name, info in made.items():
        key = schema.kinds[name].key
        if not key:
            continue
        seen = set()
        for f in info["files"]:
            for r in read_jsonl(f):
                if r[key] in seen:
                    problems.append(f"{name}.{key}: {r[key]} repeats")
                seen.add(r[key])
        keys[name] = seen
    for r in schema.relations:
        ck, _, cc = r["from"].partition(".")
        pk, _, pc = r["to"].partition(".")
        if ck not in made or pk not in keys or pc != schema.kinds[pk].key:
            problems.append(f"skipped {r['from']} -> {r['to']} (both kinds must be written, the target is the parent's key)")
            continue
        bad = {v[cc] for f in made[ck]["files"] for v in read_jsonl(f) if v[cc] not in keys[pk]}
        if bad:
            problems.append(f"{r['from']} -> {r['to']}: {len(bad)} value(s) not found, e.g. {sorted(bad)[:3]}")
    return problems


def describe(schema: Schema) -> str:
    lines = [f"{schema.name} ({schema.source}): {schema.description}"]
    for n, k in schema.kinds.items():
        size = f"daily, {k.rows_per_day:,} rows a day" if k.daily else f"{k.rows_text} rows"
        lines.append(f"  {n}: table {k.table}, key {k.key}, {size}, {len(k.columns)} columns")
    for r in schema.relations:
        lines.append(f"  relation {r['from']} -> {r['to']}")
    return "\n".join(lines)


def parse_params(items: list[str]) -> dict:
    out = {}
    for item in items or []:
        k, _, v = item.partition("=")
        out[k.strip()] = json.loads(v)
    return out


def main(argv=None) -> int:
    ap = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    sub = ap.add_subparsers(dest="cmd", required=True)
    d = sub.add_parser("describe", help="the kinds, columns and relations of a schema")
    g = sub.add_parser("generate", help="JSON Lines of the kinds into --out")
    for p in (d, g):
        p.add_argument("--schema", required=True, help="a schema file, or a name (tools/bench/schemas/<name>.schema.json, then DRISHTI_APP_HOME)")
    g.add_argument("--out", required=True, help="the output folder (required; outside the repository)")
    g.add_argument("--kinds", help="the kinds to write, comma separated (default: all)")
    g.add_argument("--seed", type=int, default=SEED)
    g.add_argument("--days", type=int, default=1, help="business dates of a daily kind")
    g.add_argument("--end", help="the last business date (default: the schema's)")
    g.add_argument("--rows", type=int, help="rows a day of a daily kind (default: the schema's)")
    g.add_argument("--param", action="append", default=[], metavar="NAME=VALUE", help="a param of the schema, as JSON")
    g.add_argument("--gz", action="store_true", help="gzip each file")
    g.add_argument("--parquet", action="store_true", help="also a Parquet file of each (tools/bench/schemagen_parquet.py)")
    g.add_argument("--check", action="store_true", help="check keys and relations on what was written")
    a = ap.parse_args(argv)
    schema = load(a.schema)
    if a.cmd == "describe":
        print(describe(schema))
        return 0
    out = check_out_dir(a.out)
    wanted = [x.strip() for x in a.kinds.split(",")] if a.kinds else None
    for x in wanted or []:
        if x not in schema.kinds:
            raise SystemExit(f"schemagen: no kind '{x}' in {schema.name} (kinds: {', '.join(schema.kinds)})")
    made = generate(schema, out, kinds=wanted, seed=a.seed, days=a.days, end=date.fromisoformat(a.end) if a.end else None,
                    rows_per_day=a.rows, params=parse_params(a.param), gz=a.gz)
    if a.parquet:
        import schemagen_parquet
        for name, info in made.items():
            for f in info["files"]:
                schemagen_parquet.convert(schema, name, Path(f), Path(f.removesuffix(".gz").removesuffix(".jsonl") + ".parquet"))
    if a.check:
        problems = check_relations(schema, made)
        for p in problems:
            print("schemagen: " + p)
        return 1 if any(not p.startswith("skipped") for p in problems) else 0
    return 0


if __name__ == "__main__":
    sys.exit(main())
