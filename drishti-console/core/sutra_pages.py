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

"""Console pages that are Sutras (i9e page pilot 1). A page named in ``ui.sutra_pages`` (a comma list, or a YAML list) is
drawn from its level 1.4 Sutra under ``web/pages/`` instead of its Jinja template; the template stays as the fallback, so nothing of a page is lost: the
switch off, a Sutra the server refuses, or a server that is not reachable, and the route renders the Jinja page as before.

The path is the one of Your Home: the server binds the Sutra (here ``POST /studio/preview`` over the page's record as a pasted document, as the person), the
console passes the ViewModel to a page shell (``templates/sutra_page.html``) and the Drishti Elements painter draws it in the browser
(``static/js/drishti_sutra-page.js``). The record of a page is plain data its route gathers (:func:`build_new_record`); no figure is computed here."""
from __future__ import annotations

import logging
from pathlib import Path

from core.backend import BackendError

LOG = logging.getLogger("drishti.sutra_pages")
PAGES = Path(__file__).resolve().parent.parent / "web" / "pages"
#: the kind a page's record is previewed as (a pasted document: its kind is a label, never a permission)
KIND = "page"
SWITCH = "ui.sutra_pages"


def named(settings) -> set[str]:
    """The pages the switch names: ``ui.sutra_pages`` as a comma list or a list of page names (the Sutra's file name without ``.sutra.yaml``)."""
    raw = settings.get(SWITCH, "") if settings is not None else ""
    parts = raw if isinstance(raw, (list, tuple)) else str(raw or "").split(",")
    return {str(p).strip() for p in parts if str(p).strip()}


def enabled(settings, page: str) -> bool:
    """Whether ``page`` is drawn from its Sutra: it is named by the switch and its file is there."""
    return page in named(settings) and (PAGES / f"{page}.sutra.yaml").is_file()


def source(page: str) -> str:
    """The Sutra text of a page: the one file the shadow tests read too (tests/shadow_sutra.py), so the page and its test cannot drift."""
    return (PAGES / f"{page}.sutra.yaml").read_text(encoding="utf-8")


def g(n: float) -> str:
    """A number as Jinja's ``'%g' % n`` wrote it (a limit of 10.0 MB reads ``10``): the words a page prints."""
    return "%g" % n


def build_new_record(limits: dict, examples: list, sutras: list, studio_kind: str, designer_on: bool) -> dict:
    """The record of Build -> New screen: the limits as words, the examples (name, title, kind, summary), the registry's Sutras as the words of an option
    (``name@latest`` and, when it has one, `` · kind``), the kind a design is for, and the two conditions the page reads."""
    return {
        "limits": {"maxSamples": int(limits.get("maxSamples", 0)), "maxFileMb": g(limits.get("maxFileMb", 0)), "maxTotalMb": g(limits.get("maxTotalMb", 0))},
        "examples": [{"name": e["name"], "title": e["title"], "kind": e["kind"], "summary": e["summary"]} for e in examples],
        "no_examples": not examples,
        "sutra_options": [f"{s['name']}@{s['latest']}" + (f" · {s['kind']}" if s.get("kind") else "") for s in sutras],
        "studio_kind": studio_kind or "",
        "designer_on": bool(designer_on),
    }


async def view(request, page: str, record: dict, me) -> dict | None:
    """The ViewModel of a page's Sutra over its record, as the person; ``None`` when the server cannot give it (the caller then draws the Jinja page)."""
    try:
        vm = await request.app.state.backend.preview(source(page), KIND, page, me, document=record)
    except BackendError as e:
        LOG.warning("the Sutra of page %s was not built (%s %s): the Jinja page is drawn", page, e.code, e.detail)
        return None
    except OSError as e:
        LOG.warning("the Sutra of page %s cannot be read (%s): the Jinja page is drawn", page, e)
        return None
    if not isinstance(vm, dict) or any(isinstance(p, dict) and p.get("error") for p in vm.get("panels") or []):
        LOG.warning("the Sutra of page %s has panels the server could not bind: the Jinja page is drawn", page)
        return None
    return vm

