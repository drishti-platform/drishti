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

"""The MR cube in the console (docs/guides/bi/PIVOT_SCALE_AND_CUBES.md#7-the-mr-cube-preset): a Pivot preset (config/pivot-presets.yaml ``mr``; the screen is
``/pivot?preset=mr``, terminal/pivot.html on source ``var`` with the MR lens: the headline strip, the lens controls, the time-travel slider and tabs
A, B and C drawn by plugins/banking/static/js/drishti_mr-lens.js). This module is its word and its lens's API, not a page: ``MCUBE <GO>`` opens the preset's
landing (the source's defaultView: desks by risk class, VaR); ``MCUBE <scope> [BY rows[,columns]] [MEASURE m,...] [DATE d] [SORT desc] <GO>``
lays what was typed over it (the preset form of the PIVOT grammar); ``MCUBE @owner/name <GO>`` opens a saved pivot view; ``/mcube`` is the older
address of the preset. The lens's own answers are the server's ``/api/v1/risk/mr/...``,
asked as the person through the same-origin proxy ``/api/pivot/mr/...``; the grid is the pivot engine's (pivot_routes.py)."""
from __future__ import annotations

from urllib.parse import urlencode

from fastapi import APIRouter, Request
from fastapi.responses import RedirectResponse

from core import plugins as _plugins

router = APIRouter(include_in_schema=False)

WORD = "MCUBE"
KEYWORDS = ("BY", "MEASURE", "MEASURES", "DATE", "SORT")
#: the measure words of the MR cube's grammar and the column headers they get (the VaR source's native measures)
LABELS = {"var": "VaR", "es": "ES", "pvar": "Parametric VaR", "comp_var": "Comp VaR", "comp_es": "Comp ES", "incr_var": "Incr VaR", "pv": "PV", "trades": "Trades",
          "limit": "Limit", "limit_use": "Limit use", "svar": "Stressed VaR", "dv01": "DV01", "cs01": "CS01", "sbm": "SBM capital"}


def parse(words: list[str]) -> dict:
    """``MCUBE`` words after the command as a partial pivot view: the scope (an option of the VaR source), rows and columns, values, the date
    and a descending sort of the first row dimension by the first value. Nothing is computed here."""
    out: dict = {}
    scope: list[str] = []
    i = 0
    while i < len(words):
        w = words[i].upper()
        if w in KEYWORDS:
            arg = words[i + 1] if i + 1 < len(words) else ""
            if w == "BY":
                dims = [d for d in arg.split(",") if d]
                out["rows"] = dims[:1]
                out["columns"] = dims[1:2]
                i += 2
            elif w.startswith("MEASURE"):
                vals = []
                for m in (x.strip().lower() for x in arg.split(",") if x.strip()):
                    m = m[:-2] if m.endswith("()") else m
                    vals.append({"measure": m + "()", "as": LABELS.get(m, m)})
                if vals:
                    out["values"] = vals
                i += 2
            elif w == "DATE":
                out["date"] = arg
                i += 2
            else:                                                      # SORT desc
                out["sort"] = "desc" if arg.lower() == "desc" else "asc"
                i += 2 if arg.lower() in ("desc", "asc") else 1
            continue
        scope.append(words[i])
        i += 1
    if scope:
        out["options"] = {"scope": " ".join(scope)}
    if "sort" in out:
        s = out.pop("sort")
        rows = out.get("rows") or []
        first = (out.get("values") or [{"as": "VaR"}])[0]["as"]
        if rows:
            out["sort"] = {rows[0]: {"by": first, "desc": s == "desc"}}
    return out


PRESET = "/pivot?preset=mr"     # the MR cube is the Pivot's preset mr (config/pivot-presets.yaml)


def mcube_command(words: list[str]) -> str | None:
    """Where ``MCUBE ...`` goes (the Pivot's preset ``mr``, core/pivot_presets.py), or None when it is not the command."""
    from core import pivot_presets
    lead = [w for w in words if w.upper() != "<GO>"][:1]
    return pivot_presets.command(words) if lead and lead[0].upper() == WORD else None


def redirect_for(typed: str):
    where = mcube_command(typed.split())
    return RedirectResponse(where, status_code=303) if where else None


@router.get("/mcube")
async def page(request: Request, text: str = "", view: str = "", date: str = ""):
    """The older address of the MR cube: the Pivot's preset ``mr``, with what was asked."""
    q = {k: v for k, v in (("text", text), ("view", view), ("date", date)) if v}
    return RedirectResponse(PRESET + ("&" + urlencode(q) if q else ""), status_code=308)


# ---- the core's hooks (core/plugins.py, KERNEL_AND_MODULES.md C2 and C5) ---------------------------------------------------------------
def _ccube(typed: str):
    """CCUBE: the Pivot's preset ccr (core/pivot_presets.py), under construction."""
    if [w.upper() for w in typed.split()[:1]] != ["CCUBE"]:
        return None
    from core import pivot_presets
    return RedirectResponse(pivot_presets.command(typed.split()) or "/pivot?preset=ccr", status_code=303)


_plugins.command(redirect_for, needs=("VAR", "PIVOT", "MCUBE"))               # MCUBE [scope BY ...]: the pivot screen with the MR lens
_plugins.command(_ccube, needs=("EXP", "PIVOT"))                              # CCUBE: the counterparty-risk cube
_plugins.preset("mr", parse)                                                  # the MR preset's words lay a view over its landing
