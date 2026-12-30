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

"""What the application screens draw (GenUI design section 7; mock-ups shell A and review A). Pure shaping of the server's answers into words and
rows: the pages of a folder, the capability changes in plain sentences, what changed per page, what changed per code panel (declaration and script)
and who may still decide. Nothing is decided here: the server enforces every right and every rule; this module only words what it returned."""
from __future__ import annotations

import difflib

import yaml

DECLARATION = (("reads", "Reads"), ("state", "Page state"), ("emits", "Emits"), ("actions", "Actions"), ("alt", "Shown instead"))
SCENARIO_PREFIX = "tests/"


def load_yaml(text: str) -> dict:
    """A file of an application folder as a mapping; anything else (the server refused such a folder already) reads as empty."""
    try:
        got = yaml.safe_load(text or "")
    except yaml.YAMLError:
        return {}
    return got if isinstance(got, dict) else {}


def _words(ident: str) -> str:
    return str(ident).replace("-", " ").replace("_", " ").strip().capitalize()


def pages(got: dict) -> list[dict]:
    """The pages of a version or of the approved application, in the application's order: id, title, sutra and file. A page the server left out
    for this reader (its ``requires``) has no file in the answer and is not listed."""
    files = got.get("files") or {}
    cap = got.get("capability") or {}
    app_file = next((t for p, t in files.items() if p.endswith(".app.yaml")), "")
    said = load_yaml(app_file).get("pages") or {}
    out = []
    for p in cap.get("pages") or []:
        if files and p.get("file") not in files:
            continue
        meta = said.get(p.get("id")) if isinstance(said, dict) else None
        title = (meta or {}).get("title") if isinstance(meta, dict) else None
        out.append({"id": str(p.get("id")), "title": str(title or _words(p.get("id"))), "sutra": str(p.get("sutra") or ""), "file": str(p.get("file") or "")})
    return out


def _panels(doc: dict) -> dict[str, dict]:
    """Every panel of a page by id, nested groups and tabs included."""
    out: dict[str, dict] = {}

    def walk(node):
        if isinstance(node, list):
            for x in node:
                walk(x)
        elif isinstance(node, dict):
            if isinstance(node.get("id"), str) and isinstance(node.get("kind"), str):
                out[node["id"]] = node
            for key in ("panels", "overlays", "steps", "tabs"):
                walk(node.get(key))

    for key in ("panels", "overlays", "steps", "tabs"):
        walk(doc.get(key))
    return out


def _panel_name(panel: dict) -> str:
    return str(panel.get("title") or panel.get("id"))


def _sentences(kind: str, items: list, titles: dict) -> list[str]:
    words = {"actions": lambda x: f"use the action \u201c{titles.get(x, x)}\u201d", "tables": lambda x: f"read the table {x}",
             "layers": lambda x: f"use the {x} layer", "kinds": lambda x: f"use the component {x}", "code": lambda x: f"run custom code: {x}"}[kind]
    return [words(str(x)) for x in items]


def changes(diff: dict, after: dict, titles: dict) -> dict:
    """"What it may do: changes first": ``new`` and ``gone`` sentences from the server's capability diff, and ``same`` (what both ask)."""
    cap = diff.get("capability") or {}
    new, gone = [], []
    for kind in ("actions", "tables", "layers", "kinds", "code"):
        d = cap.get(kind) or {}
        new += _sentences(kind, d.get("added") or [], titles)
        gone += _sentences(kind, d.get("removed") or [], titles)
    requires = cap.get("requires") or {}
    new += [f"be opened by people without the permission {r}" for r in requires.get("removed") or []]
    gone += [f"be opened by people without the permission {r}" for r in requires.get("added") or []]
    ask = after.get("capability") or {}
    added = cap.get("tables", {}).get("added") or []
    same = [f"read the table {t}" for t in ask.get("tables") or [] if t not in added]
    added = cap.get("actions", {}).get("added") or []
    same += _sentences("actions", [a for a in ask.get("actions") or [] if a not in added], titles)
    return {"new": new, "gone": gone, "same": same}


def page_changes(before: dict | None, after: dict, diff: dict) -> list[dict]:
    """One row a page: added, removed or changed since the version this one is compared with, in words."""
    b_pages = {p["id"]: p for p in pages(before)} if before else {}
    a_pages = {p["id"]: p for p in pages(after)}
    b_files, a_files = (before or {}).get("files") or {}, after.get("files") or {}
    rows = []
    for pid, p in a_pages.items():
        if before is None:
            what = "First version: new page"
        elif pid not in b_pages:
            what = "New page"
        else:
            was, now = b_files.get(b_pages[pid]["file"], ""), a_files.get(p["file"], "")
            if was == now:
                what = "No change"
            else:
                bp, ap = _panels(load_yaml(was)), _panels(load_yaml(now))
                said = []
                said += [f"New panel: {_panel_name(ap[i])}" + (" (custom code)" if ap[i].get("kind") == "code" else "") for i in ap if i not in bp]
                said += [f"Removed panel: {_panel_name(bp[i])}" for i in bp if i not in ap]
                said += [f"Changed panel: {_panel_name(ap[i])}" for i in ap if i in bp and ap[i] != bp[i]]
                what = "; ".join(said) or "Changed (see the text differences)"
        rows.append({"page": p["title"], "what": what})
    rows += [{"page": p["title"], "what": "Page removed"} for pid, p in b_pages.items() if pid not in a_pages]
    return rows


def line_rows(entry: dict) -> list[dict]:
    """The server's line diff of one file as rows to draw (only changed lines and three lines around them)."""
    rows = ((entry.get("diff") or {}).get("rows")) or []
    keep = set()
    for i, r in enumerate(rows):
        if r.get("op") != "same":
            keep.update(range(max(0, i - 3), min(len(rows), i + 4)))
    out, last = [], -1
    for i in sorted(keep):
        if i != last + 1:
            out.append({"op": "gap", "left": "\u2026", "right": "\u2026"})
        out.append(rows[i])
        last = i
    return out


def _script_diff(before: str, after: str) -> list[dict]:
    out = []
    for line in difflib.unified_diff(before.splitlines(), after.splitlines(), lineterm="", n=3):
        if line.startswith(("---", "+++")):
            continue
        op = "added" if line.startswith("+") else "removed" if line.startswith("-") else "gap" if line.startswith("@@") else "same"
        out.append({"op": op, "text": line})
    return out


def _by_panel(report: dict | None) -> dict:
    return {(str(p.get("file")), str(p.get("panel"))): p for p in (report or {}).get("panels") or []}


def code_panels(before: dict | None, after: dict, report: dict | None, before_report: dict | None) -> list[dict]:
    """The code panels of the reviewed version: the written ``why``, the declaration (and what changed in it), the bundle's name before and after,
    the static check's verdict and the script with its diff. ``report`` is the server's code report; None when it could not be read."""
    was = {(c.get("file"), c.get("panel")): c for c in ((before or {}).get("capability") or {}).get("code") or []}
    b_files, a_files = (before or {}).get("files") or {}, after.get("files") or {}
    titles = {p["file"]: p["title"] for p in pages(after)}
    reports, old_reports = _by_panel(report), _by_panel(before_report)
    out = []
    for c in (after.get("capability") or {}).get("code") or []:
        key = (c.get("file"), c.get("panel"))
        old = was.get(key)
        decl = _panels(load_yaml(a_files.get(key[0], ""))).get(key[1]) or {}
        old_decl = _panels(load_yaml(b_files.get(key[0], ""))).get(key[1]) or {} if old else {}
        rows = [{"name": label, "value": _flat(decl.get(k)), "was": _flat(old_decl.get(k)) if old else "",
                 "changed": bool(old) and old_decl.get(k) != decl.get(k)} for k, label in DECLARATION]
        got, prior = reports.get(key), old_reports.get(key)
        script = None if got is None else str(got.get("script") or "")
        out.append({"page": titles.get(key[0], key[0]), "panel": str(c.get("panel")), "title": _panel_name(decl) if decl else str(c.get("panel")),
                    "why": str(c.get("why") or ""), "bundle": str(c.get("bundle") or ""), "old_bundle": str(old.get("bundle") or "") if old else "",
                    "state": "new" if old is None else "unchanged" if old.get("bundle") == c.get("bundle") else "changed",
                    "declaration": rows, "report": None if got is None else got.get("report") or {"ok": False, "problems": []}, "script": script,
                    "script_diff": _script_diff(str(prior.get("script") or ""), script) if prior and script is not None else []})
    return out


def _flat(value) -> str:
    if value is None or value == {} or value == []:
        return "none"
    if isinstance(value, dict):
        return "; ".join(f"{k}: {_flat(v)}" for k, v in value.items())
    if isinstance(value, list):
        return ", ".join(_flat(v) for v in value)
    return str(value)


def code_passed(panels: list[dict]) -> bool:
    """Every code panel was read and its static check is ok (the Approve button of a code version waits for this)."""
    return all(p["report"] is not None and bool(p["report"].get("ok")) for p in panels)


def scenarios(after: dict) -> int:
    return sum(1 for p in (after.get("files") or {}) if p.startswith(SCENARIO_PREFIX))


def same_person(a: str | None, b: str | None) -> bool:
    return (a or "").strip().casefold() == (b or "").strip().casefold()


def decision(version: dict, me: str, sign_in: bool, code: bool) -> dict:
    """The four-eyes display: who made it, whether the reader is that person, and which buttons to offer. The server judges again on every call."""
    state = version.get("state")
    mine = same_person(version.get("author"), me) or same_person(version.get("proposed_by"), me)
    two = sign_in or code
    return {"state": state, "proposer": version.get("proposed_by") or version.get("author") or "", "mine": mine, "two": two, "code": code,
            "may_approve": state == "proposed" and not (two and mine), "may_reject": state == "proposed" and not (two and mine),
            "may_withdraw": state == "proposed" and same_person(version.get("author"), me),
            "may_propose": state == "draft" and same_person(version.get("author"), me),
            "may_delete": state == "draft" and same_person(version.get("author"), me)}
