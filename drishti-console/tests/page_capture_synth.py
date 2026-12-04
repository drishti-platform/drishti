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


"""Synthetic captures for the pages no walk can open (i9d lane D3): GenUI's pages (the module is off in the walk's product) and the embed sign-in page (it needs
a partner's request). The template is rendered offline with the console's own Jinja environment (the globals of core/app.py as plain stand-ins, the shell
model of a captured page) from a context written here, and recorded in the shape of every capture, marked ``"synthetic": true``. The shadow comparison is
then as for any page: the same template output against the shadow of its context.

    python drishti-console/tests/page_capture_synth.py <full recording folder>     # adds the synthetic captures to the recording"""
from __future__ import annotations

import json
import sys
from pathlib import Path

from jinja2 import Environment, FileSystemLoader, pass_context

import page_capture as CAP
import page_families as F
import render_harness as H

BOARDS = [{"id": "b1", "name": "Rates overview", "version": 3, "when": "2026-11-05 09:14", "kept": True, "expires": "", "tables": ["trade", "var"]},
          {"id": "b2", "name": "FX scratch", "version": 1, "when": "2026-11-06 08:02", "kept": False, "expires": "in 6 h", "tables": ["fx-spot"]}]
#: template -> its context (what the route passes), beside the shell model the page of the walk captured
CONTEXTS = {
    "genui/ask.html": {"question": "live trades over 5m in BOOK-RATES-3, biggest first", "auto": False},
    "genui/boards.html": {"boards": BOARDS, "failure": None},
    "embed/sign_in.html": {"error": "", "code": "", "user": "t-browser-0", "payload": {"type": "drishti.sign-in", "ok": True}},
}


def environment(shell: dict, me: dict) -> Environment:
    env = Environment(loader=FileSystemLoader(str(F.TEMPLATES)), extensions=["jinja2.ext.do"], autoescape=True)
    H.env(True)   # the console's installs on an environment: reuse them below
    from core import base_path, half_up, list_value
    half_up.install(env)
    list_value.install(env)
    base_path.install(env, "")
    env.filters["product"] = lambda s: str(s or "").replace("{product}", (shell.get("brand") or {}).get("product", ""))
    brand = shell.get("brand") or {}
    env.globals.update(ASSET_V="synthetic", ELEMENTS_DIR="/static/vendor/drishti-elements/3.5.1", PRODUCT=brand.get("product", ""), TAGLINE=brand.get("tagline", ""),
                       COPYRIGHT=brand.get("copyright", ""), NOTICE=brand.get("notice", ""), LIVE_WHO="", STORE_WHO="", design_on=lambda: True,
                       page_modules=lambda request=None: [], figure_explainers=lambda: [], shell_model=pass_context(lambda ctx: shell),
                       top_bar_menus=lambda *a, **k: shell.get("menus") or [], footer_links=lambda *a, **k: (shell.get("footer") or {}).get("links") or [],
                       admin_tabs=lambda *a, **k: shell.get("section_tabs") or [], bi_rail=lambda *a, **k: shell.get("rail") or [],
                       command_placeholder=lambda *a, **k: "", lens_links=lambda *a, **k: shell.get("lens_links") or [], module_on=lambda *a, **k: True,
                       when_local=lambda v, *a, **k: v, known_local=lambda v, *a, **k: v, drs_message=lambda code, detail="": f"{code} {detail}".strip(),
                       drs_advice=lambda *a, **k: "", pivot_on=lambda *a, **k: True, word_on=lambda *a, **k: True, edition_of=lambda *a, **k: None)
    return env


def render(source: dict, template: str) -> dict:
    shell = source["shell"]
    me = (shell.get("inputs") or {}).get("me") or {}
    from types import SimpleNamespace as NS
    env = environment(shell, me)
    path = "/" + template.split("/")[0] + "/" + template.split("/")[1].removesuffix(".html").replace("_", "-")
    request = NS(url=NS(path=path, query=""), query_params={}, state=NS(), cookies={}, headers={}, app=NS(state=NS(templates=NS(env=env))))
    ctx = {"me": me, "settings": {"theme": "terminal"}, "request": request, **CONTEXTS[template]}
    html = env.get_template(template).render(**ctx)
    body = CAP.safe({k: v for k, v in ctx.items() if k not in ("me", "request")})
    return {"template": template, "status": 200, "context": body, "shell": {k: v for k, v in shell.items() if k != "inputs"} | {"inputs": {"me": me}}, "html": html, "synthetic": True}


def add(folder: Path) -> list[str]:
    have = CAP.captured(folder)
    base = have["terminal/home.html"]          # a walk capture: the shell model of a signed-in page
    done = []
    for t in CONTEXTS:
        cap = render(base, t)
        (folder / CAP.file_name(t)).write_text(json.dumps(cap, indent=1, sort_keys=True, ensure_ascii=False) + "\n", encoding="utf-8")
        done.append(t)
    return done


if __name__ == "__main__":
    print("\n".join(add(Path(sys.argv[1]))))
