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

"""The Knowledge glossary for ``WHAT``: docs/knowledge/glossary.yaml, the same file tools/knowledge.py renders into the Knowledge pages'
Glossary sections, so a term ``WHAT`` opens is always the entry on the page (docs/knowledge/README.md).

``WHAT`` alone opens the Knowledge home; ``WHAT <term>`` opens the term's entry when the words are a term, its long name or a synonym
(any case, any spacing); anything else is a search of the Knowledge pages.
"""
from __future__ import annotations

import re
import threading
from dataclasses import dataclass
from pathlib import Path

import yaml
from collections.abc import MutableMapping

WORD = "WHAT"                 # a reserved command word (routes/terminal_routes.py, the server's PackLoader.RESERVED_WORDS)
HOME = "README.md"            # the Knowledge home, in docs/knowledge/
CATEGORY = "knowledge"        # its help-centre section (config/help.yaml)


def anchor(term: str) -> str:
    """An entry's anchor on its page, as tools/knowledge.py writes it: ``term-`` and the term in lower case, each run of other
    characters one hyphen."""
    return "term-" + re.sub(r"[^a-z0-9]+", "-", term.lower()).strip("-")


def normal(text: str) -> str:
    return " ".join(str(text or "").lower().split())


class KnowledgeMap(MutableMapping):
    """The "What does this mean?" targets of the templates (``KNOWLEDGE.var``): the console's ``knowledge:`` of config/help.yaml, then every module's own
    (``knowledge:`` of its Help file), read at each use so a module that comes or goes brings or takes its words."""

    def __init__(self, base: dict | None = None):
        self._base = dict(base or {})

    def _all(self) -> dict:
        from core import modules
        return {**modules.help_map("knowledge"), **self._base}

    def for_request(self, request) -> dict:
        """The targets for one request: the modules that request draws only (``menus.shown_parts``), built per call, nothing kept per person."""
        from core import menus, modules
        return {**modules.help_map("knowledge", menus.shown_parts(request)), **self._base}

    def __getitem__(self, key):
        return self._all()[key]

    def __setitem__(self, key, value):
        self._base[key] = value

    def __delitem__(self, key):
        del self._base[key]

    def __iter__(self):
        return iter(self._all())

    def __len__(self):
        return len(self._all())


@dataclass(frozen=True)
class Entry:
    term: str
    name: str
    domain: str
    page: str            # the page's file name in docs/knowledge/
    title: str           # the page's title (the domain's)
    meaning: str
    command: str
    words: tuple[str, ...]
    folder: Path | None = None     # the folder of the page (docs/knowledge/ of the kernel, or of the module that owns the term)

    @property
    def anchor(self) -> str:
        return anchor(self.term)


def _read(path: Path, folder: Path) -> list[Entry]:
    data = yaml.safe_load(path.read_text(encoding="utf-8")) or {}
    domains = data.get("domains") or {}
    out = []
    for e in data.get("terms") or []:
        d = domains.get(e.get("domain")) or {}
        words = [normal(w) for w in [e.get("term"), e.get("name"), *(e.get("synonyms") or [])] if normal(w)]
        out.append(Entry(e["term"], e.get("name") or "", e.get("domain", ""), d.get("page", HOME), d.get("title", ""),
                         " ".join(str(e.get("meaning", "")).split()), e.get("command") or "", tuple(dict.fromkeys(words)), folder))
    return out


class Glossary:
    """The glossary file, read again when it changes; thread-safe for reads. With ``parts`` (the console's hosted module parts, or a function that gives them;
    core/module_parts.py) the glossaries of the modules that are on (``docs/knowledge/glossary.yaml`` of each) join the kernel's: a term the kernel
    or an earlier module (by module id) already has keeps its first owner. ``shown(module id)`` says whether a module is on for this request."""

    def __init__(self, docs_dir: Path, parts=None, shown=None):
        self.dir = Path(docs_dir) / "knowledge"
        self.path = self.dir / "glossary.yaml"
        self.parts, self.shown = parts, shown
        self._lock = threading.Lock()
        self._stamp: float | None = None
        self._entries: list[Entry] = []
        self._modules: dict[tuple, tuple[float, list[Entry]]] = {}

    def kernel_entries(self) -> list[Entry]:
        try:
            stamp = self.path.stat().st_mtime
        except OSError:
            return []
        with self._lock:
            if stamp != self._stamp:
                self._entries, self._stamp = _read(self.path, self.dir), stamp
            return self._entries

    def _module_entries(self, part) -> list[Entry]:
        f = part.knowledge / "glossary.yaml"
        try:
            stamp = f.stat().st_mtime
        except OSError:
            return []
        key = (part.id, str(part.knowledge))
        with self._lock:
            hit = self._modules.get(key)
            if hit is None or hit[0] != stamp:
                try:
                    hit = (stamp, _read(f, part.knowledge))
                except (OSError, yaml.YAMLError, KeyError, TypeError, AttributeError):
                    hit = (stamp, [])
                self._modules[key] = hit
            return hit[1]

    def entries(self) -> list[Entry]:
        out = list(self.kernel_entries())
        parts = self.parts() if callable(self.parts) else self.parts       # an app may swap its parts registry: ask each time
        if parts is None:
            return out
        have = {e.term.lower() for e in out}
        for part in parts.ordered(self.shown):
            for e in self._module_entries(part):
                if e.term.lower() not in have:
                    have.add(e.term.lower())
                    out.append(e)
        return out

    def find(self, words: str) -> Entry | None:
        """The entry the words name exactly (term, long name or synonym, any case and spacing); a trailing ``?`` or a plural ``s`` is
        forgiven (``WHAT netting sets?``)."""
        want = normal(words).rstrip("?").strip()
        if not want:
            return None
        for candidate in (want, want[:-1] if want.endswith("s") else None):
            if candidate:
                for e in self.entries():
                    if candidate in e.words:
                        return e
        return None

    def starting(self, words: str, limit: int = 8) -> list[Entry]:
        """Entries whose term, name or a synonym starts with the words (the type-ahead), exact matches first."""
        want = normal(words)
        exact = self.find(want) if want else None
        out = [exact] if exact else []
        for e in self.entries():
            if e is not exact and (not want or any(w.startswith(want) for w in e.words)):
                out.append(e)
            if len(out) >= limit:
                break
        return out
