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
"""Personal data on a board (docs/guides/DATA_GUIDE.md, "Declared tables"; i10b u1).

A board or report that reads ``personal:<name>`` reads a table only its owner may see (the server resolves a personal id in the reader's own
catalogue alone: to anyone else it is simply unknown). This module says so in words: the owner sees a mark (``personal data``), anyone else a
refusal that names the table, says why the numbers are not shown and what to do. Pure functions plus one read of the caller's own tables; nothing
is kept here per person.
"""
from __future__ import annotations

import json
import re

from core.backend import BackendError

#: a personal table's id inside a report's text (the table names Drishti accepts: letters, digits, underscore, dot, dash)
PERSONAL = re.compile(r"personal:([A-Za-z0-9_][A-Za-z0-9_.-]*)")


def names_in(text) -> list[str]:
    """The personal tables a report names, in the order first met, once each. ``text`` is the report as text or as the parsed JSON."""
    if not isinstance(text, str):
        text = json.dumps(text, default=str)
    seen: list[str] = []
    for n in PERSONAL.findall(text or ""):
        if n not in seen:
            seen.append(n)
    return seen


def judge(used: list[str], mine: set[str]) -> dict:
    """What to say: ``mark`` (the viewer's own tables are used), ``refused`` (a table the viewer does not hold is used) and the words of each.
    Empty when the report reads no personal table."""
    if not used:
        return {}
    own = [n for n in used if n in mine]
    other = [n for n in used if n not in mine]
    out: dict = {"tables": used, "own": own, "other": other, "refused": bool(other)}
    if other:
        names = ", ".join(f"personal:{n}" for n in other)
        out["words"] = (f"This report reads personal data ({names}) that is not in your tables. A personal table is private to the person who declared it, "
                        "so its numbers are not shown to anyone else. If it is yours, declare it again in My data. Otherwise ask its owner to have a steward "
                        "publish it as a shared table.")
    else:
        names = ", ".join(f"personal:{n}" for n in own)
        out["words"] = f"Personal data: this report reads your own table{'s' if len(own) > 1 else ''} ({names}). Only you can see its numbers."
    return out


async def notice(backend, me, report) -> dict:
    """The mark or the refusal for ``report`` as ``me`` reads it: {} when it names no personal table (and no call is made)."""
    used = names_in(report)
    if not used:
        return {}
    try:
        got = await backend._send("GET", "/tables/external", me, params={"scope": "personal"})
        mine = {t.get("name") for t in (got or {}).get("tables", [])}
    except BackendError:
        mine = set()                      # tables that cannot be listed are not the viewer's to read: the refusal says what to do
    return judge(used, mine)
