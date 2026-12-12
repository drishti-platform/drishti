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

"""The pack generators' kind model: a Kind (one mnemonic's Sutra: strip, panels, links), its Panel, and the tiny field language a
generator writes its fields in. Domain-free: every generator (world, funds, a trading domain, ...) builds its kinds from these, and
make_sutras.py writes them. A domain keeps its own specifications (products, currencies) in its own folder.

Field language: "name:Label:fmt:generator", separated by ";". Generators:
  rate(lo,hi)  num(lo,hi,dp)  int(lo,hi)  choice(a|b|c)  date(y0,y1)  tenor(1Y|5Y)  bool(p)  const(v)  pick(key)
"""
from __future__ import annotations

import re
from dataclasses import dataclass, field


@dataclass(frozen=True)
class F:
    name: str
    label: str
    fmt: str | None
    gen: str


def fields(spec: str) -> list[F]:
    out = []
    for part in [p.strip() for p in spec.split(";") if p.strip()]:
        name, label, fmt, gen = (part.split(":", 3) + ["", "", ""])[:4]
        out.append(F(name.strip(), label.strip(), fmt.strip() or None, gen.strip() or "const()"))
    return out


GEN = re.compile(r"(\w+)\((.*)\)$")


def parse_gen(g: str) -> tuple[str, list[str]]:
    m = GEN.match(g)
    if not m:
        return "const", [g]
    args = m.group(2)
    return m.group(1), [a.strip() for a in (args.split("|") if "|" in args else args.split(","))] if args else []



# ---- panels and kinds -------------------------------------------------------------------------------------------
@dataclass
class Panel:
    kind: str                         # kv | table | line | area | hbar | ladder | surface | waterfall | histogram | scatter | candlestick | graph | timeline | pivot
    id: str
    title: str
    rows: str | None = None           # Rachana-EL path to the rows (or object for kv)
    columns: list[tuple] = field(default_factory=list)   # (label, bind, fmt, tone, total)
    x: str | None = None
    y: str | None = None
    series: list[tuple] = field(default_factory=list)    # (label, field, tone)
    label: str | None = None
    value: str | None = None
    fmt: str | None = None
    tone: str | None = None
    limit: str | None = None
    area: str = "main"
    key: str | None = None
    code: str | None = None
    opts: dict = field(default_factory=dict)             # further options, in order: scalars, or lists of mappings (markers)
    pivot: dict | None = None                            # a table's Pivot tab: { fields, rows, columns, values, filters, heat }

    def paths(self) -> list[str]:
        """Every option that holds a document path or expression (rows, nodes, edges, marker values), for the checks."""
        out = [self.rows] if self.rows else []
        for v in self.opts.values():
            if isinstance(v, str):
                out.append(v)
            elif isinstance(v, list):
                out += [str(m.get("value")) for m in v if isinstance(m, dict) and m.get("value")]
        return out


@dataclass
class Kind:
    kind: str
    mnemonic: str
    prefix: str                       # identifier prefix, e.g. "CRV-" (also the id pattern)
    label: str
    group: str
    desc: str
    id_field: str
    strip: list[tuple]                # (label, bind, fmt, tone, emphasis)
    panels: list[Panel]
    links: dict[str, tuple[str, str]] = field(default_factory=dict)   # field -> (kind, label)
    badge: str | None = None
    live: dict[str, float] = field(default_factory=dict)              # _meta.walk for sample ticking
    pill: str | None = None
    with_: str | None = None          # title "with" expression
