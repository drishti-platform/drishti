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

"""FRTB-SA in the console (modules/banking/guides/FRTB_SA_GUIDE.md sections 7 to 9): ``FRSA <scope> <GO>`` opens the capital screen (the decided
mock-up B, the capital stack with the class × measure grid and the bucket drill, and A's three scenarios as its second tab); ``PLAY FRTB
<scope> <GO>`` opens the FRTB-SA Playground (the grid of weighted sensitivities with its formula bar and the explanation beside it, the
Choices panel with every method switch, a switch compared side by side with the difference explained by step, Save recipe and Export to
Excel); ``PLAY FRTB RUN <id> <GO>`` replays a saved recipe and says whether it reproduced to the cent. Every figure is the server's
(``/api/v1/risk/frtb/...``, as the person, through the module's API proxy); the pages are shells that plugins/banking/static/js/drishti_frtb-sa.js fills. The scope words are the VaR explorer's;
``EXAMPLE`` runs the design's hand-built cases."""
from __future__ import annotations

import re
from urllib.parse import urlencode

from fastapi import APIRouter, Request

from routes.common import render
from core import plugins as _plugins

router = APIRouter(include_in_schema=False)

WORD = "FRSA"
RECIPE = re.compile(r"^FR-[A-Z0-9-]{4,40}$", re.I)


def _scope(words: list[str]) -> str:
    """The scope text of a command's words: VaR's words (DESK RATES → DESK:RATES) or a scope already written with colons."""
    if not words:
        return ""
    if len(words) == 1 or any(":" in w for w in words) or words[0].upper() in ("BANK", "EXAMPLE"):
        return " ".join(words)
    return f"{words[0].upper()}:{' '.join(words[1:])}"


def frsa_command(words: list[str]) -> str | None:
    """Where ``FRSA <scope>`` goes, or None when it is not the command."""
    if words and words[-1].upper() == "<GO>":
        words = words[:-1]
    if not words or words[0].upper() != WORD:
        return None
    scope = _scope(words[1:])
    return "/frtb" + (f"?{urlencode({'scope': scope})}" if scope else "")


def play_frtb_command(words: list[str]) -> str:
    """Where ``PLAY FRTB <scope>`` (or ``PLAY FRTB RUN <id>``) goes; ``words`` are those after FRTB."""
    if len(words) >= 2 and words[0].upper() == "RUN":
        return "/play/frtb?" + urlencode({"recipe": words[1].upper()})
    scope = _scope(words)
    return "/play/frtb" + (f"?{urlencode({'scope': scope})}" if scope else "")


def redirect_for(typed: str):
    from fastapi.responses import RedirectResponse
    where = frsa_command(typed.split())
    return RedirectResponse(where, status_code=303) if where else None


@router.get("/frtb")
async def capital_page(request: Request, scope: str = ""):
    """FRSA: the capital screen's shell (mock-up B with A's scenarios as a tab)."""
    return render(request, "terminal/frtb.html", scope=scope.strip(), screen="frtb", mode="capital",
                  command_text=f"{WORD} {scope.strip()}".strip())


@router.get("/play/frtb")
async def playground_page(request: Request, scope: str = "", recipe: str = ""):
    """PLAY FRTB: the playground's shell; PLAY FRTB RUN <id>: the same, replaying a recipe."""
    recipe = recipe.strip().upper() if RECIPE.match(recipe.strip()) else ""
    return render(request, "terminal/frtb.html", scope=scope.strip(), recipe=recipe, screen="play-frtb", mode="play",
                  command_text=("PLAY FRTB RUN " + recipe) if recipe else f"PLAY FRTB {scope.strip()}".strip())


# ---- the core's hooks (core/plugins.py, KERNEL_AND_MODULES.md C2) ----------------------------------------------------------------------
_plugins.command(redirect_for, needs=("VAR", "FRSA"))                         # FRSA <scope>: FRTB-SA capital
