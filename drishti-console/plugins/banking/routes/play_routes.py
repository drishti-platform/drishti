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

"""The VaR Playground (modules/banking/guides/VAR_GUIDE.md, modules/banking/guides/VAR_GUIDE.md section 3.10): ``PLAY VAR <scope|ids> <GO>`` opens
``/play?scope=...`` (or ``/play?ids=...``), every VaR figure of the scope worked out in a spreadsheet-like grid (positions across,
scenarios down, at most 500 positions, the rest in one Rest of scope column) with a tall explanation beside it, and exported as an .xlsx of
real formulas that recalculates in Excel, LibreOffice and Google Sheets. The page is a shell: plugins/banking/static/js/drishti_var-playground.js fills it
from ``/api/play/grid``, which asks the server's VaR engine (``/api/v1/risk/var/playground``) as the person, so their nodes, roles and masks
apply. ``/api/play/export.xlsx`` streams the workbook (100, 500, 1,000, 10,000 or all positions), ``/api/play/estimate`` says what each
choice is before it is made, ``/api/play/template.xlsx`` is the empty workbook.

The word is an edition's (``commands.words.PLAY``: on in Drishti Risk and Drishti Trading): off, the command and every path here answer
``DRS-4023`` (core/edition_gate.py). The scope words are the VaR explorer's (``PLAY VAR DESK RATES``, ``PLAY VAR BANK 10D SUM``,
``PLAY VAR DESK:DESK-RATES-NY IN EUR``); words that are not a scope are ids (``PLAY VAR POS-10442 T-1001``: positions or trades, at most
``drishti.var.playground.max-ids``)."""
from __future__ import annotations

from urllib.parse import urlencode

from fastapi import APIRouter, Request
from fastapi.responses import JSONResponse, RedirectResponse

from core.backend import BackendError
from core.workbook_stream import stream
from plugins.banking.routes import var_routes
from routes.common import ident, render
from plugins.banking import risk_api
from core import plugins as _plugins

router = APIRouter(include_in_schema=False)

WORD = "PLAY"
#: the metric after PLAY: each metric's playground adds its word here (modules/banking/guides/VAR_GUIDE.md section 13); FRTB: plugins/banking/routes/frtb_routes.py; SIMM:
#: plugins/banking/routes/simm_routes.py
METRICS = ("VAR", "FRTB", "SIMM")
#: the link's lens words and the engine's names for them
LENS = {"h": "horizon", "m": "method", "q": "confidence", "esq": "esConfidence", "set": "set"}


def play_command(words: list[str], user: str) -> str | None:
    """Where ``PLAY VAR <words>`` goes, or None when it is not a playground command. A scope in the VaR explorer's words keeps its link's
    lens and currency; anything else is a list of ids."""
    if words and words[-1].upper() == "<GO>":
        words = words[:-1]
    if not words or words[0].upper() != WORD:
        return None
    if len(words) == 1 or words[1].upper() not in METRICS:
        return "/play" if len(words) == 1 else None
    rest = words[2:]
    if words[1].upper() == "FRTB":                            # PLAY FRTB <scope>, PLAY FRTB RUN <id>: the FRTB-SA Playground
        from plugins.banking.routes.frtb_routes import play_frtb_command
        return play_frtb_command(rest)
    if words[1].upper() == "SIMM":                            # PLAY SIMM <netting set>, PLAY SIMM RUN <id>: the SIMM Playground
        from plugins.banking.routes.simm_routes import play_simm_command
        return play_simm_command(rest)
    if not rest:
        return "/play"
    where = var_routes.var_command(["VAR"] + rest, user)
    if where and where.startswith("/var?scope=") and "&from=" not in where:
        return "/play?" + where.split("?", 1)[1]
    plain, ccy = var_routes.split_currency(["VAR", "BANK"] + rest)    # BANK holds the place of a scope: the lens comes off the end
    plain, lens = var_routes.split_lens(plain)
    ids = plain[2:]
    if any(":" in w for w in ids):                            # scope text: PLAY VAR DESK:RATES + POS:X
        q = {"scope": " ".join(ids)}
    else:
        q = {"ids": ",".join(ids)}
    q.update({k: v for k, v in lens.items() if v and k != "ccy"})
    if ccy or lens.get("ccy"):
        q["ccy"] = ccy or lens.get("ccy")
    return "/play?" + urlencode(q)


def redirect_for(typed: str, user: str) -> RedirectResponse | None:
    """The terminal's ``/go`` asks here (after the edition's word check): a playground command, or None."""
    where = play_command(typed.split(), user)
    return RedirectResponse(where, status_code=303) if where else None


def link(scope: str, **lens) -> str:
    """The playground's address for a VaR scope (the VaR page's Playground link)."""
    q = {"scope": scope, **{k: v for k, v in lens.items() if v}}
    return "/play?" + urlencode(q)


@router.get("/play")
async def page(request: Request, scope: str = "", ids: str = "", ccy: str = "", h: str = "", m: str = "", q: str = "", esq: str = "",
               set: str = "", measure: str = ""):  # noqa: A002 (the link's word)
    """The playground's shell; the grid, the explanation and the export load in place (plugins/banking/static/js/drishti_var-playground.js)."""
    lens = var_routes.lens_of(request, h, m, q, esq, set)
    target = scope.strip() or ids.strip()
    # the page's tabs (modules/banking/guides/VAR_GUIDE.md section 10): the grid (VaR), and Parametric (measure=parametric): the same link otherwise
    plain = request.url.remove_query_params("measure")
    tabs = {"var": plain.path + ("?" + plain.query if plain.query else ""),
            "parametric": plain.path + "?" + plain.include_query_params(measure="parametric").query}
    return render(request, "terminal/play.html", scope=scope.strip(), ids=ids.strip(), target=target, screen="play",
                  ccy=ccy.upper() if var_routes.CCY.match(ccy or "") else "", lens=lens,
                  measure="parametric" if measure == "parametric" else "", tabs=tabs,
                  command_text=f"{WORD} VAR {target}".strip() if target else f"{WORD} VAR")


def _params(request: Request) -> dict:
    """The engine's parameters from the page's: the scope or ids, the currency, the lens, the view, the count and the date."""
    qp = request.query_params
    p = {}
    for k in ("scope", "ids", "ccy", "view", "count", "asOf", "measure"):
        if qp.get(k):
            p[k] = qp.get(k)
    for short, name in LENS.items():
        if qp.get(short) or qp.get(name):
            p[name] = qp.get(short) or qp.get(name)
    return p


def _problem(e: BackendError) -> JSONResponse:
    from core.busy import problem as busy_problem
    return busy_problem(e, e.status if 400 <= (e.status or 0) < 600 else 502)   # a busy or preparing refusal keeps its Retry-After and words


@router.get("/api/play/grid")
async def grid(request: Request):
    """The grid, the figures, the checks and the export's choices, as the person sees them."""
    p = _params(request)
    p.pop("count", None)
    if not p.get("scope") and not p.get("ids"):
        return JSONResponse({"code": "DRS-5001", "detail": "give a VaR scope (scope=DESK:RATES) or ids (ids=POS-1,T-1001)"}, status_code=400)
    try:
        return JSONResponse(await risk_api.var(request.app.state.backend, "GET", "/playground", ident(request), **p), headers={"Cache-Control": "no-store"})
    except BackendError as e:
        return _problem(e)


@router.get("/api/play/estimate")
async def estimate(request: Request):
    """Each export choice's size, recalculation time and the applications that open it, before it is made."""
    p = {k: v for k, v in _params(request).items() if k in ("scope", "ids", "ccy", "set", "asOf")}
    try:
        return JSONResponse(await risk_api.var(request.app.state.backend, "GET", "/playground/estimate", ident(request), **p))
    except BackendError as e:
        return _problem(e)


@router.get("/api/play/export.xlsx")
async def export(request: Request):
    """The workbook for exactly what is on screen, with the count chosen (100, 500, 1,000, 10,000 or all), streamed from the server."""
    p = _params(request)
    p.pop("view", None)
    if not p.get("scope") and not p.get("ids"):
        return JSONResponse({"code": "DRS-5001", "detail": "give a VaR scope or ids"}, status_code=400)
    return await stream(request, risk_api.path("/var/playground.xlsx"), p, "var-playground.xlsx")


@router.get("/api/play/template.xlsx")
async def template(request: Request, positions: int = 10, scenarios: int = 509):
    """The empty workbook: paste scenario PVs into Data, fill Config and FX, and every figure recalculates offline."""
    return await stream(request, risk_api.path("/var/playground/template"), {"positions": positions, "scenarios": scenarios}, "var-playground-template.xlsx")


# ---- the core's hooks (core/plugins.py, KERNEL_AND_MODULES.md C2 and C3) ---------------------------------------------------------------
def _type_ahead(request, m) -> list[dict]:
    """PLAY VAR <scope|ids>: the VaR Playground's own line in the type-ahead."""
    w = (m.group(1) or "").strip()
    if not w.upper().startswith("VAR"):
        w = ("VAR " + w).strip()
    me = getattr(request.state, "identity", None)
    return [{"mnemonic": "PLAY", "title": "VaR Playground: every VaR figure worked in a grid and an Excel workbook of real formulas"
             + (f", of {w[4:]}" if w[4:] else ""),
             "subtitle": "PLAY VAR <scope or ids> <GO> (PLAY VAR DESK RATES, PLAY VAR BANK 10D SUM, PLAY VAR POS-10442 T-1001)",
             "complete": f"PLAY {w}".strip(), "href": play_command(["PLAY"] + w.split(), (me.user if me else "") or "") or "/play",
             "type": "play"}]


_plugins.command(redirect_for, needs=("PLAY", "VAR"), user=True)              # PLAY VAR <scope|ids>: the VaR Playground
_plugins.type_ahead(r"^\s*play(?:\s+(.*))?$", _type_ahead, needs=("PLAY", "VAR"))
