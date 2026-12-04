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


"""Shadow Sutras of the terminal lists and tools (i9d lane D3; family ``terminal-lists``): server-built tables and lists, GET search forms,
kind chips as navigation. The search page and the form index are the representatives; their shadows read the captured context only."""
from __future__ import annotations

import shadow_lib as L

FAMILY = "terminal-lists"
SYNTAX = ("<mnemonic> <start of an id or a name> lists what it names (MX-2*0: * is any text) · <mnemonic> <field>=<value> lists by value · case never "
          "matters · one match opens at once. <mnemonic> [where] <condition> [order by <field> [desc]] [limit N] · fields by name or path (COUNTERPARTY, "
          "LEGS[0].NOTIONAL) · = != < <= > >= · and or not · contains · startswith · amounts 250k 1.5m 2bn. It follows the date in the top bar.")


def _plural(kind: str, n: int) -> str:
    k = kind.replace("-", " ")
    if n == 1:
        return k
    return k[:-1] + "ies" if k.endswith("y") and k[-2:-1] not in "aeiou" else k + "s"


def search(cap: dict) -> dict:
    """Search by value: the query and compare-with controls, the words form, what the search read, the results, the exports and the watch form."""
    c = cap["context"]
    q, data = c.get("q") or "", c.get("data") or {}
    picking = bool(q) and " where " not in f" {q.lower()} "
    kind = (data.get("kind") or "x")
    title = f"Pick {'an' if kind[0] in 'aeiou' else 'a'} {kind.replace('-', ' ')}" if picking and data else "Search by value"
    controls = [L.control("q", "Search", "text", q), L.control("vs", "Compare with", "date", c.get("vs") or ""), L.control("words", "In words", "text", c.get("words") or "")]
    panels = []
    if q:
        panels.append(L.links("schedule", "", [("Schedule…", "Schedule…", L.route("/reports", q=q))]))
    panels.append(L.markdown("syntax", "", SYNTAX))
    if c.get("error"):
        e = c["error"]
        panels.append(L.alert("error", "error", f"{e.get('code', '')} {e.get('detail', '')}".strip(), tone="bad"))
    elif data:
        rows = c.get("rows") or []
        cols = [data.get("labels", {}).get(k, k) for k in data.get("columns", [])]
        cols = ["Id"] + cols[1:] if cols else cols
        body = [[L.cell(cols[i], cell[0], {"kind": r["ref"]["kind"], "id": r["ref"]["id"], "mnemonic": data.get("mnemonic") or ""} if i == 0 else None) for i, cell in enumerate(r["cells"])] for r in rows]
        if data.get("matched") != data.get("scanned") or vs_or_cut(c):
            panels.append(L.markdown("count", "", f"{data.get('matched')} of {data.get('scanned')} {_plural(kind, data.get('scanned') or 0)}"))
        status = f"{data.get('elapsedMs', 0)} ms" + (" Live" if (data.get("live") or {}).get("live") else "")
        exports = [("CSV", "CSV", L.route("/export/search.csv", q=q)), ("JSONL", "JSONL", L.route("/export/search.jsonl", q=q))] if rows else []
        panels.append(L.links("exports", status, exports))
        if rows:
            panels.append(L.form_panel("watch", "", [L.field("name", "Monitor name", "text", default=f"{data.get('mnemonic') or kind} search"),
                                                     L.field("q", "q", "hidden", default=q)], submit="Watch as a monitor", action_route=L.route("/s/watch")))
            panels.append(L.table("results", "", cols, body))
    return L.vm(title, panels, L.page(title, section="search"), controls=controls)


def vs_or_cut(c: dict) -> bool:
    return bool(c.get("vs")) or not c.get("grid_spec")


def form_index(cap: dict) -> dict:
    """Forms: the filter box, one group per pack (its title, the FORM command, the description) holding the kinds as chips with their field counts."""
    c = cap["context"]
    groups = []
    for p in c.get("packs") or []:
        kinds = [(k["label"], f"{k['label']} {k['fields']} field{'' if k['fields'] == 1 else 's'}", L.route(f"/form/{p['name']}", kind=k["kind"])) for k in p.get("kinds", [])]
        head = L.links(f"head-{p['name']}", "", [(p["title"], p["title"], L.route(f"/form/{p['name']}"))])
        words = L.markdown(f"cmd-{p['name']}", "", f"FORM {p['name']}" + (f" {p['description']}" if p.get("description") else ""))
        groups.append((p["title"], [head, words, L.links(f"kinds-{p['name']}", "", kinds)]))
    panels = [L.markdown("intro", "", "Query by form: pick a kind, fill in the fields you care about, and the form writes the search for you. On the command line: FORM <pack> <GO>."),
              L.links("help", "", [("Help: search with a form", "Help", L.route("/help/context/form"))]),
              L.group("packs", "", groups)]
    if c.get("saved"):
        panels.append(L.links("saved", "Your saved searches", [(s["name"], s["name"], L.route(s.get("path", ""))) for s in c["saved"]]))
    return L.vm("Forms", panels, L.page("Forms", section="search"), controls=[L.control("filter", "Filter packs and kinds", "text", "")])


SHADOWS = {FAMILY: {"terminal/search.html": search, "terminal/form_index.html": form_index}}
