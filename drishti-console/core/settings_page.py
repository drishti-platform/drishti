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

"""Help → Configuration (``/help/configuration``; docs/admin/CONFIGURATION.md, 2.9.7 C3): the one configuration document, searchable.

The page is the document as the help centre renders it, with the generated half (``Every setting``) made searchable: each settings
row carries its area and words (``data-hay``), a query (``?q=``, words in any order: a key, an environment variable or words of a
meaning) and an area (``?area=``) hide the rows that do not match, server-side and again in the browser as the person types
(``web/static/js/drishti_configuration.js``). On a phone each row becomes a card (``drishti_help-config.css``): no sideways scroll.

The values in effect and where each came from are Admin → Configuration's (core/config_editor.py), which reads them with
:func:`server_effective` (the server's answer as it is: the server has masked its secrets) and :func:`console_effective` (this console's
own keys). Which of the console's own keys are secrets is the server's rule too (``POST /api/v1/admin/settings/secret-keys``, keys only,
THIN_CONSOLE_DESIGN.md step S6): a secret shows ``••••``; the console keeps no copy of the rule.
"""
from __future__ import annotations

import html
import os
import re
from pathlib import Path
from typing import Any

import yaml

MASK = "••••"
_USERINFO = re.compile(r"(//[^/@:\s]+:)[^/@\s]+@")
_PIECE = re.compile(r"(<h3 id=\"[^\"]*\">.*?</h3>|<div class=\"tbl-wrap\"><table class=\"tbl help-tbl\">.*?</table></div>)", re.S)
_ROW = re.compile(r"<tr>(.*?)</tr>", re.S)
_CELL = re.compile(r"<t([hd])([^>]*)>(.*?)</t\1>", re.S)
_TAG = re.compile(r"<[^>]+>")
_PLACEHOLDER = re.compile(r"\$\{([A-Za-z0-9_]+)(?::[^}]*)?\}")
BEGIN = "<!-- generated: settings begin"
END = "<!-- generated: settings end -->"


def shown(value: Any, secret: bool = False) -> str:
    """A value as the page shows it: a secret masked (empty stays empty), a password in an address masked, lists joined."""
    if isinstance(value, list):
        value = ", ".join(str(v) for v in value)
    elif isinstance(value, dict):
        value = "{…}" if value else "{}"
    text = "" if value is None else str(value)
    if secret:
        return MASK if text else ""
    return _USERINFO.sub(lambda m: m.group(1) + MASK + "@", text)


# ---- the console's own settings in effect ------------------------------------------------------------------------------------------

def _flat(node: Any, prefix: str = "") -> dict[str, Any]:
    out: dict[str, Any] = {}
    if isinstance(node, dict) and node:
        for k, v in node.items():
            out.update(_flat(v, f"{prefix}{k}."))
    else:
        out[prefix[:-1]] = node
    return out


def _read(path: Path) -> dict:
    try:
        return yaml.safe_load(path.read_text(encoding="utf-8")) or {} if path.is_file() else {}
    except (OSError, yaml.YAMLError):
        return {}


def console_keys(config_dir: Path) -> list[str]:
    """Every key of the console's application.yaml (what Admin → Configuration asks the server to classify: keys, never values)."""
    return list(_flat(_read(config_dir / "application.yaml")))


def console_effective(settings, config_dir: Path, environ: dict | None = None, secrets: frozenset[str] | set[str] = frozenset()
                      ) -> dict[str, dict]:
    """Every key of the console's application.yaml, as this process has it: ``{key: {value, origin, source, secret}}``; ``secrets`` are
    the keys the server's rule calls secret (their values are masked). The origin is the
    layer that set it: ``env`` (``DRISHTI_CONSOLE__…`` or the placeholder's variable), ``file`` (application.local.yaml), ``argument``,
    ``override`` (an Admin row, over the file), ``edition`` (the edition's presets) or ``default`` (application.yaml as shipped)."""
    environ = os.environ if environ is None else environ
    raw = _flat(_read(config_dir / "application.yaml"))
    from core.config import local_file
    local = _flat(_read(local_file(config_dir)))
    layers = getattr(settings, "_layers", {}) or {}
    out: dict[str, dict] = {}
    for key, bundled in raw.items():
        env_name = "DRISHTI_CONSOLE__" + key.upper().replace(".", "__")
        value = settings.get(key) if settings is not None else None
        if env_name in environ:
            origin, source = "env", env_name
        elif settings is not None and settings.row(key) is not None:
            origin, source = "override", "Admin override (drishti_override)"
        elif key in local:
            origin, source = "file", "application.local.yaml"
        elif settings is not None and settings.site(key, _Missing) is not _Missing:
            origin, source = "argument", f"--{key}"
        elif any(key in _flat(v) for v in layers.values()):
            origin, source = "edition", next(n for n, v in layers.items() if key in _flat(v))
        else:
            hit = next((m.group(1) for m in _PLACEHOLDER.finditer(str(bundled or "")) if m.group(1) in environ), None)
            origin, source = ("env", hit) if hit else ("default", "application.yaml")
        secret = key in secrets
        out[key] = {"value": shown(value, secret), "origin": origin, "source": source, "secret": secret}
    return out


class _MissingType:
    pass


_Missing = _MissingType()


def server_effective(answer: dict | None) -> dict[str, dict]:
    """``GET /api/v1/admin/settings`` by key, as the server says it (its secrets are masked by the server)."""
    out = {}
    for row in (answer or {}).get("settings") or []:
        key = str(row.get("key", ""))
        secret = bool(row.get("secret"))
        out[key] = {"value": shown(row.get("value"), secret), "origin": row.get("origin", ""), "source": row.get("source", ""),
                    "secret": secret}
    return out


# ---- the page --------------------------------------------------------------------------------------------------------------------

def _text(cell: str) -> str:
    return html.unescape(_TAG.sub(" ", cell))


def _words(q: str) -> list[str]:
    return [w for w in re.split(r"\s+", (q or "").lower().strip()) if w]


def areas(page_html: str) -> list[dict]:
    """The areas of the generated half, in order: ``{id, title}`` (the area filter's options)."""
    start = page_html.find(BEGIN)
    if start < 0:
        return []
    out = []
    for m in re.finditer(r"<h3 id=\"([^\"]*)\">(.*?)</h3>", page_html[start:], re.S):
        out.append({"id": m.group(1), "title": _text(m.group(2)).strip()})
    return out


def searchable(page_html: str, q: str = "", area: str = "") -> tuple[str, int, int]:
    """The rendered document with its settings tables made searchable (and filtered by ``q`` and ``area``): returns the HTML, the
    rows that match and the rows in all. The values in effect are Admin → Configuration's (core/config_editor.py)."""
    start = page_html.find(BEGIN)
    if start < 0:
        return page_html, 0, 0
    head, gen = page_html[:start], page_html[start:]
    words = _words(q)
    state = {"area": "", "shown": 0, "total": 0}

    def table(m: re.Match) -> str:
        block = m.group(0)
        if block.startswith("<h3"):
            state["area"] = re.search(r'id="([^"]*)"', block).group(1)
            return block
        rows = _ROW.findall(block)
        heads = [_text(c[2]).strip() for c in _CELL.findall(rows[0])] if rows else []
        if not heads or heads[0] not in ("Key", "Variable"):
            return block                                                   # the areas table, not settings
        a = state["area"]
        out_rows, any_shown = [], False
        for i, row in enumerate(rows):
            cells = _CELL.findall(row)
            if i == 0:
                out_rows.append("<tr>" + row + "</tr>")
                continue
            hay = re.sub(r"\s+", " ", " ".join(_text(c[2]) for c in cells).lower() + " " + a.replace("-", " ")).strip()
            match = all(w in hay for w in words) and (not area or area == a)
            state["total"] += 1
            state["shown"] += match
            any_shown |= match
            tds = "".join(f'<td data-label="{html.escape(heads[j] if j < len(heads) else "")}"{c[1]}>{c[2]}</td>' for j, c in enumerate(cells))
            out_rows.append(f'<tr class="cfg-row" data-area="{html.escape(a)}" data-hay="{html.escape(hay)}"'
                            f'{"" if match else " hidden"}>{tds}</tr>')
        cls = "tbl help-tbl cfg-tbl"
        body = "<thead>" + out_rows[0] + "</thead><tbody>" + "".join(out_rows[1:]) + "</tbody>"
        hidden = "" if any_shown else " data-cfg-empty"
        return f'<div class="tbl-wrap cfg-wrap"{hidden}><table class="{cls}" data-plain>{body}</table></div>'

    state["per"] = {}
    gen = _PIECE.sub(lambda m: _count(m, table, state), gen)
    filtered = bool(words or area)
    cuts = [m.start() for m in re.finditer(r'<h3 id="', gen)]
    end = gen.find(END)
    end = end if end >= 0 else len(gen)
    parts = [f'<div class="cfg-intro"{" hidden" if filtered else ""}>{gen[:cuts[0] if cuts else end]}</div>']
    for i, at in enumerate(cuts):
        stop = cuts[i + 1] if i + 1 < len(cuts) else end
        a = re.match(r'<h3 id="([^"]*)"', gen[at:]).group(1)
        hide = filtered and not state["per"].get(a)
        parts.append(f'<section class="cfg-area" data-area="{html.escape(a)}"{" hidden" if hide else ""}>{gen[at:stop]}</section>')
    parts.append(gen[end:])
    head = f'<div class="cfg-explain"{" hidden" if filtered else ""}>{head}</div>'
    return head + f'<div class="cfg-ref{" cfg-filtered" if filtered else ""}">{"".join(parts)}</div>', state["shown"], state["total"]


def _count(m: re.Match, table, state: dict) -> str:
    before = state["shown"]
    out = table(m)
    if state["shown"] > before:
        state["per"][state["area"]] = state["per"].get(state["area"], 0) + state["shown"] - before
    return out
