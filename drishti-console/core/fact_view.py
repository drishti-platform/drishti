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

"""Did you know: Home's fact of the day as the page draws it (docs/guides/USER_GUIDE.md, "Home: the fact of the day").

The server works every fact out (its ``home_fact`` table: the facts of the packs the person has on, the day's fact first, each with its
sentence, its why and the picture's rows); this only dresses the rows for the tile: the picture as the tile draws it and the links, the
command (``/go``), its WHAT term (``/what``) and the Knowledge page section for "Why". No figure is worked out here.
"""
from __future__ import annotations

from pathlib import Path
from urllib.parse import quote


def picture(row: dict) -> dict | None:
    """The tile's picture from a ``home_fact`` row: ``PICTURE_KIND`` and the rows of ``PICTURE``."""
    kind, rows, caption = row.get("PICTURE_KIND"), row.get("PICTURE") or [], row.get("CAPTION")
    if kind == "bars":
        return {"type": "bars", "caption": caption,
                "bars": [{"label": b.get("LABEL"), "value": b.get("VALUE"), "display": b.get("DISPLAY"), "tone": b.get("TONE"),
                          "width": b.get("WIDTH")} for b in rows]}
    if kind == "share" and rows:
        return {"type": "share", "ratio": rows[0].get("RATIO"), "display": rows[0].get("DISPLAY"), "label": rows[0].get("LABEL") or "",
                "caption": caption}
    if kind == "line" and rows:
        return {"type": "line", "values": rows[0].get("VALUES"), "labels": rows[0].get("LABELS"), "mark": rows[0].get("MARK"),
                "caption": caption}
    return None


def fact(row: dict) -> dict:
    """One ``home_fact`` row as the tile's fact."""
    return {"id": row.get("ID"), "pack": row.get("PACK"), "domain": row.get("DOMAIN"), "text": row.get("TEXT"), "why": row.get("WHY"),
            "command": row.get("OPEN"), "what": row.get("WHAT") or "", "knowledge": row.get("KNOWLEDGE") or "", "picture": picture(row)}


def links(fact: dict, glossary, library) -> dict:
    """The fact's links: the command (``/go``), its WHAT term (``/what``) and the Knowledge page section for "Why" (the fact's
    ``knowledge`` as ``page.md#anchor``, else the WHAT term's glossary entry)."""
    out = {**fact, "href": "/go?q=" + quote(fact["command"] + " <GO>")}
    if fact.get("what"):
        out["whatHref"] = "/what?q=" + quote(fact["what"])
    page, _, anchor = str(fact.get("knowledge") or "").partition("#")
    if not page and fact.get("what") and glossary is not None:
        entry = glossary.find(fact["what"])
        if entry:
            page, anchor = entry.page, entry.anchor
    if page and library is not None:
        folder = None
        for f, slug in getattr(library, "by_file", {}).items():
            if Path(f).name == page and Path(f).parent.name == "knowledge":
                folder = slug
                break
        if folder:
            out["knowledgeHref"] = f"/help/{folder}" + (f"#{anchor}" if anchor else "")
    return out


def present(answer: dict, glossary, library) -> dict:
    """The server's ``{date, facts}`` (``GET /api/v1/homes/facts``) as the tile reads it."""
    return {"date": answer.get("date"), "facts": [links(fact(r), glossary, library) for r in answer.get("facts") or [] if isinstance(r, dict)]}
