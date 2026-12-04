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
the footer and the notices read), into a folder. Nothing in a template or a route changes: the hook wraps ``TemplateResponse`` of the class every
template environment is made from (the console's and the module parts' own), in the console processes the tests start.

Two sets (i9d lane D3). The FULL recording is every page the page walk opens (about 90 pages, 40 MB with the page HTML of each: never committed), written to any folder:

    DRISHTI_TEST_PAGE_CAPTURE_DIR=<folder> pytest drishti-console/tests/test_page_walk_browser.py
    DRISHTI_TEST_PAGE_CAPTURE_DIR=<folder> pytest drishti-console/tests/test_page_capture_extra_browser.py     # the pages the walk never opens
    python drishti-console/tests/page_capture_synth.py <folder>                                                # GenUI and the embed sign-in, rendered offline

The COMMITTED set is one to three representative pages per family, gzipped, under 3 MB in all (``fixtures/pages/*.json.gz``); ``page_capture_pack.py <folder>`` builds it
from the full recording (settings and the shell model slimmed, this machine's paths scrubbed). The shadow tests read only the committed set.

``lane_console.py`` installs the hook when that variable is set (``DRISHTI_TEST_`` is a harness prefix, so it reaches the console).
One file per template, ``<template with / as __>.json``: ``{"template", "status", "context", "shell", "html"}`` (``html``: the page as the Jinja template drew it, the Jinja side of the shadow comparison) (``shell``: the shell model, see core/shell_model.py, and its ``inputs``). The first answer of a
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
SKIP_KEYS = ("request", "LIVE_WHO", "STORE_WHO", "SIGN_IN_URL", "csrf", "csrf_token", "pack_switcher")   # pack_switcher: 200 KB on every page, held by shell.packs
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

    def record(self, template: str, context: dict, status: int = 200, html: str = "") -> None:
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
            json.dumps({"template": template, "status": status, "context": body, "shell": shell, "html": html}, indent=1, sort_keys=True, ensure_ascii=False) + "\n", encoding="utf-8")

    def install(self, templates=None) -> None:
        """Wraps ``TemplateResponse`` of the class every environment is made from (the console's one, and the ones a module's pages build
        for themselves: edition_routes' landing, module_admin_routes), so every page is seen whichever environment draws it. Idempotent."""
        from starlette.templating import Jinja2Templates
        if getattr(Jinja2Templates.TemplateResponse, "_page_capture", None) is not None:
            Jinja2Templates.TemplateResponse._page_capture = self
            return
        inner = Jinja2Templates.TemplateResponse
        recorder = self

        def wrapped(this, *args, **kw):
            names = [a for a in args if isinstance(a, str)]
            ctx = next((a for a in args if isinstance(a, dict)), kw.get("context") or {})
            template = names[0] if names else kw.get("name", "")
            ctx = dict(ctx)          # the context as the route gave it (Starlette adds the request to the dict it is given)
            response = inner(this, *args, **kw)
            rec = wrapped._page_capture
            if template and rec is not None:
                try:
                    body = getattr(response, "body", b"") or b""
                    rec.record(template, ctx, kw.get("status_code", 200), body.decode("utf-8", "replace") if isinstance(body, (bytes, bytearray)) else str(body))
                except Exception:   # noqa: BLE001 - a capture never breaks the page it records
                    pass
            return response
        wrapped._page_capture = self
        Jinja2Templates.TemplateResponse = wrapped


def install_from_env(app) -> Recorder | None:
    """The hook, when ``DRISHTI_TEST_PAGE_CAPTURE_DIR`` names a folder: the console's one template environment is wrapped."""
    folder = os.environ.get(ENV)
    if not folder:
        return None
    rec = Recorder(Path(folder))
    rec.install(app.state.templates)
    return rec


def read(path: Path) -> dict:
    """One capture file (``.json`` or the committed ``.json.gz``)."""
    if path.suffix == ".gz":
        import gzip
        return json.loads(gzip.decompress(path.read_bytes()).decode("utf-8"))
    return json.loads(path.read_text(encoding="utf-8"))


def captured(folder: Path | None = None) -> dict[str, dict]:
    """{template name: capture} of the committed captures (empty when none are committed yet); ``folder``: another recording (the full local one)."""
    base = Path(folder) if folder else FIXTURES
    return {d["template"]: d for d in (read(p) for p in sorted([*base.glob("*.json"), *base.glob("*.json.gz")]))}
