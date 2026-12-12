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

"""`drishti.py data roots|inspect|declare|tables|refresh|drop`: declared tables over files under an approved source root (PREVIEW;
docs/guides/DATA_GUIDE.md "Declared tables"; the API: /api/v1/sources and /api/v1/tables/external), as the token's user. The server
checks the permission `sources:declare:<root>` and the path; its refusals are in words and name no server path.
Exit codes: 0, 1 (the server said no), 2 (usage)."""
from __future__ import annotations

EPILOG = ("examples:\n  drishti.py data roots                                          the source roots you may declare under\n"
          "  drishti.py data inspect files sales.csv --rows 5                the columns found and a typed preview\n"
          "  drishti.py data declare sales files sales.csv --type qty=string  declare personal:sales (--shared: an administrator)\n"
          "  drishti.py data tables                                          your declared tables and the shared ones\n"
          "  drishti.py data refresh sales                                   read the file again; drift in words (--accept takes the new columns)\n"
          "  drishti.py data drop sales                                      delete the declaration (the file is never touched)")


def register(d, add, srv_d, ctx: dict) -> None:
    """Adds the declared-table commands to the ``data`` group."""
    Api, CliError, say_json, q = (ctx[k] for k in ("Api", "CliError", "say_json", "q"))

    def scope(a) -> str:
        return "?scope=shared" if getattr(a, "shared", False) else ""

    def grid(rows: list[dict], columns: list[str]) -> None:
        widths = [max(len(c), *(len(str(r.get(c, ""))) for r in rows)) if rows else len(c) for c in columns]
        print("  ".join(c.ljust(w) for c, w in zip(columns, widths)).rstrip())
        for r in rows:
            print("  ".join(str(r.get(c, "")).ljust(w) for c, w in zip(columns, widths)).rstrip())

    def show_inspection(r: dict) -> None:
        print(f"format {r.get('format')}, {r.get('size', 0):,} bytes")
        for c in r.get("columns", []):
            print(f"  {c['name']}: {c['type']}")
        if r.get("preview"):
            print("preview:")
            names = [c["name"] for c in r.get("columns", [])]
            grid(r["preview"], names)

    def show_entry(e: dict) -> None:
        print(f"{e['id']}  ({e['scope']})  {e['root']}:{e['path']}  {e['format']}  declared {e.get('declaredAt', '')}")
        for n, t in e.get("columns", {}).items():
            print(f"  {n}: {t}")
        for w in e.get("drift", []):
            print("  drift: " + w)

    def roots(a, extra) -> int:
        r = Api.from_args(a).json("GET", "/api/v1/sources/roots")
        if a.json:
            say_json(r)
        elif not r.get("roots"):
            print("no source root is open to you (an administrator grants sources:declare:<root> to a role)")
        else:
            grid(r["roots"], ["name", "description"])
        return 0

    def inspect(a, extra) -> int:
        r = Api.from_args(a).json("POST", "/api/v1/sources/inspect", {"root": a.root, "path": a.path, "rows": a.rows})
        say_json(r) if a.json else show_inspection(r)
        return 0

    def declare(a, extra) -> int:
        types = {}
        for t in a.type or []:
            n, sep, v = t.partition("=")
            if not sep or not n or not v:
                raise CliError(f"--type {t!r}: give COLUMN=TYPE (string, integer, decimal, boolean, date, timestamp)", 2)
            types[n] = v
        body = {"name": a.name, "root": a.root, "path": a.path, "types": types, "replace": a.replace,
                "scope": "shared" if a.shared else "personal"}
        if a.says:
            body["says"] = a.says
        r = Api.from_args(a).json("POST", "/api/v1/tables/external", body)
        say_json(r) if a.json else show_entry(r)
        return 0

    def tables(a, extra) -> int:
        api = Api.from_args(a)
        if a.name:
            r = api.json("GET", f"/api/v1/tables/external/{q(a.name)}/preview?rows={a.rows}" + ("&scope=shared" if a.shared else ""))
            say_json(r) if a.json else show_inspection(r)
            return 0
        r = api.json("GET", "/api/v1/tables/external")
        if a.json:
            say_json(r)
        else:
            grid([{**t, "file": f"{t['root']}:{t['path']}", "drift": "drifted" if t.get("drifted") else ""} for t in r.get("tables", [])],
                 ["id", "scope", "file", "format", "refreshedAt", "drift"])
        return 0

    def refresh(a, extra) -> int:
        r = Api.from_args(a).json("POST", f"/api/v1/tables/external/{q(a.name)}/refresh?accept={'true' if a.accept else 'false'}"
                                  + ("&scope=shared" if a.shared else ""))
        if a.json:
            say_json(r)
            return 0
        show_entry(r)
        print("the file changed" if r.get("fileChanged") else "the file is as it was")
        return 0

    def drop(a, extra) -> int:
        r = Api.from_args(a).json("DELETE", f"/api/v1/tables/external/{q(a.name)}{scope(a)}")
        say_json(r) if a.json else print(f"deleted {a.name} (the file is untouched)")
        return 0

    def common(p, shared: bool = True) -> None:   # --json comes with the server options
        if shared:
            p.add_argument("--shared", action="store_true", help="the shared table of that name (administrators publish, refresh and delete them)")

    common(add(d, "roots", roots, "data roots: the source roots you may declare tables under (PREVIEW; GET /api/v1/sources/roots)", [srv_d], EPILOG), False)
    p = add(d, "inspect", inspect, "data inspect: a file's proposed columns and a typed preview (PREVIEW; POST /api/v1/sources/inspect)", [srv_d], EPILOG)
    p.add_argument("root", help="the source root")
    p.add_argument("path", help="the file under the root (never absolute, never ..)")
    p.add_argument("--rows", type=int, default=10, help="preview rows (default 10)")
    common(p, False)
    p = add(d, "declare", declare, "data declare: a table over a file under a source root (PREVIEW; POST /api/v1/tables/external)", [srv_d], EPILOG)
    p.add_argument("name", help="the table's name (personal tables are used as personal:<name>)")
    p.add_argument("root", help="the source root")
    p.add_argument("path", help="the file under the root")
    p.add_argument("--type", action="append", metavar="COLUMN=TYPE", help="keep a different type for a column (repeatable)")
    p.add_argument("--says", help="what one row is, in words")
    p.add_argument("--replace", action="store_true", help="replace a table of that name (an edit)")
    common(p)
    p = add(d, "tables", tables, "data tables: your declared tables and the shared ones; with a NAME, its typed preview (PREVIEW)", [srv_d], EPILOG)
    p.add_argument("name", nargs="?", help="a table: show its first rows")
    p.add_argument("--rows", type=int, default=10, help="preview rows (default 10)")
    common(p)
    p = add(d, "refresh", refresh, "data refresh: read the file again and show the drift in words (PREVIEW; POST /api/v1/tables/external/{name}/refresh)", [srv_d], EPILOG)
    p.add_argument("name")
    p.add_argument("--accept", action="store_true", help="take the file's columns as they are now (clears the drift)")
    common(p)
    p = add(d, "drop", drop, "data drop: delete a declaration; the file is never touched (PREVIEW; DELETE /api/v1/tables/external/{name})", [srv_d], EPILOG)
    p.add_argument("name")
    common(p)
