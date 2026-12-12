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

"""The reference-field mechanism every pack generator shares, domain-free: a field name must mean one kind. `graph_fields` collects
(field, kind, label) claims, refuses a field that means two kinds and, when the pack's kinds are named, a link to a kind that is not one of
them. A domain feeds it the claims it knows (a trading domain: trade links, product market-data fields and its kinds' links; a data pack: its kinds' links
by `link_claims`); the domain's own tables stay in the domain's folder."""
from __future__ import annotations

from typing import Iterable


def link_claims(kinds: Iterable) -> list[tuple[str, str, str]]:
    """The (field, target kind, label) claims the links of these kinds (kindspec.Kind.links) make."""
    return [(f, kind, label) for k in kinds for f, (kind, label) in k.links.items()]


def graph_fields(claims: Iterable[tuple[str, str, str]], known_kinds: Iterable[str] | None = None) -> dict[str, tuple[str, str]]:
    """Every reference field -> (kind, label), in the names the claims carry. `known_kinds`, when given, are the kinds a link may point at
    (anything else stops the run)."""
    out: dict[str, tuple[str, str]] = {}
    for f, kind, label in claims:
        prev = out.get(f)
        if prev and prev[0] != kind:
            raise SystemExit(f"field {f!r} means both {prev[0]} and {kind}")
        out.setdefault(f, (kind, label))
    if known_kinds is not None:
        unknown = {k for k, _ in out.values()} - set(known_kinds)
        if unknown:
            raise SystemExit(f"links to unknown kinds: {unknown}")
    return out
