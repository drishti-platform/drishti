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


"""Step 1 of the shadow-render harness (i9d lane D1; design section 4): CAPTURE. A test-only hook records, for every page a console
draws, the template's name and the context it was drawn from (the page's view model, as JSON) and the shell model (what the top bar,
the footer and the notices read), into a folder. Nothing in a template or a route changes: the hook wraps the one
``TemplateResponse`` of the console's template environment, in the console processes the tests start.

Refreshing the committed captures is one command: run the page walk with the folder named,

    DRISHTI_TEST_PAGE_CAPTURE_DIR=drishti-console/tests/fixtures/pages pytest drishti-console/tests/test_page_walk_browser.py

``lane_console.py`` installs the hook when that variable is set (``DRISHTI_TEST_`` is a harness prefix, so it reaches the console).
One file per template, ``<template with / as __>.json``: ``{"template", "status", "context", "shell"}`` (``shell``: the shell model, see core/shell_model.py, and its ``inputs``). The first answer of a
template is kept (a refresh deletes the folder's old files first: ``clear``)."""
from __future__ import annotations

import json
import os
import re
from pathlib import Path

ENV = "DRISHTI_TEST_PAGE_CAPTURE_DIR"
#: the context keys the chrome's model is built from (kept under ``shell.inputs``); the model itself is ``shell`` (core/shell_model.py, built
#: by routes.common.render; built here for a page drawn without it); every other key is the page's own
SHELL_KEYS = ("me", "pack_switcher", "AUTH_ENABLED", "SERVER", "SERVERS", "asof", "known_at", "business_date", "edition", "PRODUCT", "TAGLINE",
              "COPYRIGHT", "bi_me")
#: never recorded: the request, the per-session fingerprints, URLs that carry the session
SKIP_KEYS = ("request", "LIVE_WHO", "STORE_WHO", "SIGN_IN_URL", "csrf", "csrf_token")
MAX_DEPTH, MAX_TEXT = 8, 4000
FIXTURES = Path(__file__).resolve().parent / "fixtures" / "pages"


def file_name(template: str) -> str:
    return re.sub(r"[^A-Za-z0-9_.-]", "_", template.replace("/", "__")) + ".json"


def safe(value, depth: int = 0):
    """``value`` as JSON: plain values kept, objects as their public attributes, callables and anything deeper than MAX_DEPTH dropped."""
    if value is None or isinstance(value, (bool, int, float)):
        return value
    if isinstance(value, str):
        return value[:MAX_TEXT]
    if depth >= MAX_DEPTH or callable(value):
        return None
    if isinstance(value, dict):
        return {str(k): safe(v, depth + 1) for k, v in value.items() if str(k) not in SKIP_KEYS and not callable(v)}
    if isinstance(value, (list, tuple, set, frozenset)):
        return [safe(v, depth + 1) for v in (sorted(value, key=str) if isinstance(value, (set, frozenset)) else value)]
    attrs = getattr(value, "__dict__", None)
    if attrs is not None:
        return {k: safe(v, depth + 1) for k, v in attrs.items() if not k.startswith("_") and not callable(v)}
    return str(value)[:MAX_TEXT]


class Recorder:
    """Wraps ``templates.TemplateResponse`` so each template's first answer is written to ``folder``."""

    def __init__(self, folder: Path):
        self.folder = Path(folder)
        self.folder.mkdir(parents=True, exist_ok=True)
        self.seen: set[str] = set()

    def clear(self) -> None:
        for p in self.folder.glob("*.json"):
            p.unlink()

    def record(self, template: str, context: dict, status: int = 200) -> None:
        if template in self.seen:
            return
        self.seen.add(template)
        context = dict(context or {})
        if not isinstance(context.get("shell"), dict) and context.get("request") is not None:   # drawn without render(): the model is built now
            from core import shell_model
            context["shell"] = shell_model.build(context["request"], context)
        body = safe(context)
        shell = dict(body.pop("shell", None) or {})
        shell["inputs"] = {k: body.pop(k) for k in SHELL_KEYS if k in body}
        (self.folder / file_name(template)).write_text(
            json.dumps({"template": template, "status": status, "context": body, "shell": shell}, indent=1, sort_keys=True, ensure_ascii=False) + "\n", encoding="utf-8")

    def install(self, templates) -> None:
        inner = templates.TemplateResponse

        def wrapped(*args, **kw):
            names = [a for a in args if isinstance(a, str)]
            ctx = next((a for a in args if isinstance(a, dict)), kw.get("context") or {})
            template = names[0] if names else kw.get("name", "")
            if template:
                try:
                    self.record(template, ctx, kw.get("status_code", 200))
                except Exception:   # noqa: BLE001 - a capture never breaks the page it records
                    pass
            return inner(*args, **kw)
        templates.TemplateResponse = wrapped


def install_from_env(app) -> Recorder | None:
    """The hook, when ``DRISHTI_TEST_PAGE_CAPTURE_DIR`` names a folder: the console's one template environment is wrapped."""
    folder = os.environ.get(ENV)
    if not folder:
        return None
    rec = Recorder(Path(folder))
    rec.install(app.state.templates)
    return rec


def captured() -> dict[str, dict]:
    """{template name: capture} of the committed captures (empty when none are committed yet)."""
    return {d["template"]: d for d in (json.loads(p.read_text(encoding="utf-8")) for p in sorted(FIXTURES.glob("*.json")))}
