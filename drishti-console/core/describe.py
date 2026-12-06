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

"""The Sutra designer's Describe mode (RACHANA_REFERENCE.md › Screen designer and the Build workbench, section 3.31): a screen typed the way a command is typed, read by a DETERMINISTIC parser (no AI).

    ECON ECON-USA · refresh 30s

Clauses are separated by ``·`` (or ``|`` or ``;``). The first names what the screen is about: a command mnemonic of the enabled packs (the
command line's table: ``ECON``, ``CPTY``, ``FX``...) or a kind's plain name, then an id; the page is that record's fields, its linked entities
and its provenance. ``refresh Ns`` (or ``Nm``) sets ``refresh:``: the page fetches its panels again on that interval (RACHANA_REFERENCE.md 9).
Every clause becomes one token of "Understood as"; one the parser is unsure of carries the choices to fix it with, and anything it cannot read
says so in plain words.

A module that knows more phrasings (a click that opens details, an edit form) registers a :class:`Vocabulary` (:func:`register`, core/plugins.py
loads the module's registering files): the framework's own grammar names no domain."""
from __future__ import annotations

import re
from dataclasses import dataclass, field

import yaml

SEPARATORS = re.compile(r"\s*[·|;]\s*")
REFRESH = re.compile(r"^(?:refresh|refreshed|update|reload)(?:\s+every)?\s+(?P<n>\d+)\s*(?P<unit>s|sec|secs|seconds?|m|min|mins|minutes?)?$", re.I)

EXAMPLE = "ECON ECON-USA · refresh 30s"


@dataclass
class Token:
    """One clause as understood: its plain words, what it is, and (when unsure) the choices that fix it."""
    clause: str
    text: str
    role: str                       # subject | click | show | refresh | form | error
    value: str = ""
    unsure: bool = False
    choices: list = field(default_factory=list)
    message: str = ""

    def as_dict(self) -> dict:
        return {"clause": self.clause, "text": self.text, "role": self.role, "value": self.value, "unsure": self.unsure,
                "choices": self.choices, "message": self.message}


@dataclass
class Parsed:
    tokens: list
    kind: str = ""
    id: str = ""
    row: str = ""
    shows: list = field(default_factory=list)          # [(show, place)] a vocabulary's clicks
    refresh: int = 0
    edit: str = ""                                     # a vocabulary's edit form: beside | cells (RACHANA_REFERENCE.md 10)
    new: bool = False                                  # a vocabulary's New in a drawer

    @property
    def ok(self) -> bool:
        return bool(self.kind and self.id) and not any(t.role == "error" for t in self.tokens)

    @property
    def messages(self) -> list:
        return [t.message for t in self.tokens if t.message]


class Vocabulary:
    """What a module adds to Describe's grammar; every method has a do-nothing default, so a module overrides only what it knows."""

    words: dict = {}                                    # plain words that name a kind (``{"trades": "trade"}``)

    def subject(self, clause: str, head: str, ident: str, kind: str, aliases: dict) -> tuple[Token, str, str] | None:
        """The subject as this module reads it (``ident`` is "" for a bare id, ``kind`` "" when the head named none), or None."""
        return None

    def clause(self, out: Parsed, clause: str) -> bool:
        """Reads one clause after the subject into ``out`` (tokens appended); True when it was this module's."""
        return False

    def sutra(self, p: Parsed, line: str, doc: dict, currency: str | None) -> dict | None:
        """The page of a subject this module owns (``doc`` has the sutra's name, description and match), or None."""
        return None

    def wants_record(self, p: Parsed) -> bool:
        """Whether the page needs the subject's record read first (its currency)."""
        return False

    def currency_of(self, record) -> str | None:
        return None


_vocabularies: list[Vocabulary] = []


def register(v: Vocabulary) -> None:
    """A module's phrasings, once (a module imported twice registers once)."""
    if not any(type(x) is type(v) for x in _vocabularies):
        _vocabularies.append(v)


def aliases_of(packs: list) -> dict:
    """The command line's mnemonic table from the enabled packs (``{ECON: {kind, label}}``), whatever shape a pack lists it in."""
    out: dict = {}
    for p in packs or []:
        mn = p.get("mnemonics") if isinstance(p, dict) else None
        if isinstance(mn, dict):
            for code, v in mn.items():
                if isinstance(v, dict) and v.get("kind"):
                    out[str(code).upper()] = {"kind": v["kind"], "label": v.get("label") or v["kind"]}
        for k in (p.get("kinds") or []) if isinstance(p, dict) else []:
            if isinstance(k, dict) and k.get("mnemonic") and k.get("kind"):
                out.setdefault(str(k["mnemonic"]).upper(), {"kind": k["kind"], "label": k.get("label") or k["kind"]})
    return out


def _plain(kind: str) -> str:
    return kind.replace("-", " ")


def _kind_word(head: str, aliases: dict) -> str:
    """A kind named in plain words: ``economy``, ``economies``, an ``fx spot rate`` label."""
    low = head.lower()
    for v in aliases.values():
        names = {str(v["kind"]).lower(), str(v.get("label") or "").lower()}
        if low in names or low + "s" in names or (low.endswith("ies") and low[:-3] + "y" in names):
            return v["kind"]
    for voc in _vocabularies:
        if low in voc.words:
            return voc.words[low]
    return ""


def _subject(clause: str, aliases: dict) -> tuple[Token, str, str]:
    words = clause.split()
    if not words:
        return Token(clause, "nothing", "error", message=f"Say what the screen is about first, e.g. {EXAMPLE.split(' · ')[0]}"), "", ""
    head, rest = words[0], words[1:]
    code = head.upper()
    kind = (aliases.get(code) or {}).get("kind") or _kind_word(head, aliases)
    ident = rest[0] if rest else ""
    for voc in _vocabularies:
        got = voc.subject(clause, head, ident, kind, aliases) if (kind or len(words) == 1) else None
        if got:
            return got
    if not kind:
        known = ", ".join(sorted(aliases)[:12]) or "ECON, CPTY"
        return Token(clause, clause, "error", message=f"I do not know '{head}'. Start with a command word such as {known}."), "", ""
    if not rest:
        return Token(clause, f"{_plain(kind).capitalize()}: which one?", "error", message=f"Say which {_plain(kind)}: {head} followed by its id"), "", ""
    label = (aliases.get(code) or {}).get("label") or _plain(kind).capitalize()
    return Token(clause, f"{label} {ident}", "subject", kind), kind, ident


def parse(line: str, aliases: dict) -> Parsed:
    """The line as tokens, the subject and the refresh (and what a registered vocabulary reads)."""
    clauses = [c for c in SEPARATORS.split((line or "").strip()) if c.strip()]
    if not clauses:
        return Parsed([Token("", "nothing yet", "error", message=f"Describe the screen, e.g. {EXAMPLE}")])
    out = Parsed([])
    tok, out.kind, out.id = _subject(clauses[0], aliases)
    out.tokens.append(tok)
    for clause in clauses[1:]:
        m = REFRESH.match(clause.strip())
        if m:
            n = int(m.group("n")) * (60 if (m.group("unit") or "s").lower().startswith("m") else 1)
            if not 1 <= n <= 86400:
                out.tokens.append(Token(clause, clause, "error", message="Refresh between 1 second and a day"))
                continue
            out.refresh = n
            out.tokens.append(Token(clause, f"refresh every {n} s", "refresh", str(n),
                                    message="" if n >= 5 else "Refreshing more often than every 5 seconds is heavy for everyone"))
            continue
        if any(voc.clause(out, clause) for voc in _vocabularies):
            continue
        out.tokens.append(Token(clause, clause, "error", message=f"I did not understand '{clause}'. Try: refresh 30s"))
    return out


def slug(text: str) -> str:
    s = re.sub(r"[^a-z0-9]+", "-", (text or "").lower()).strip("-")[:40].strip("-")
    return s if len(s) >= 2 else "my-screen"


def wants_record(p: Parsed) -> bool:
    return any(v.wants_record(p) for v in _vocabularies)


def currency_of(record) -> str | None:
    """The currency a vocabulary's form writes money in (None when no vocabulary knows one)."""
    for v in _vocabularies:
        got = v.currency_of(record)
        if got:
            return got
    return None


def sutra(p: Parsed, line: str, name: str = "", currency: str | None = None) -> dict:
    """The Sutra the parse describes, as a document (a fragment for each part; the YAML is :func:`dump`'s)."""
    doc: dict = {"rachana": 1.3, "sutra": slug(name or f"my-{p.kind}-{p.id}"), "version": 1, "description": line.strip()[:300],
                 "match": {"kind": p.kind}}
    if p.refresh:
        doc["refresh"] = p.refresh
    for v in _vocabularies:
        got = v.sutra(p, line, doc, currency)
        if got is not None:
            return got
    doc["title"] = {"pill": _plain(p.kind).capitalize(), "id": "$.id"}
    doc["panels"] = [{"use": "field-list@1", "with": {"id": "fields", "title": "Details"}}, {"use": "linked-entities@1"},
                     {"use": "data-provenance@1"}]
    return doc


HEADER = "# My screen, written by the Sutra designer (Describe). Edit it in Build, or describe it again.\n"


def dump(doc: dict) -> str:
    return HEADER + yaml.safe_dump(doc, sort_keys=False, allow_unicode=True, width=140)
