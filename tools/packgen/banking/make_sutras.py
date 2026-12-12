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

"""Writes the banking packs' Sutras from the taxonomy: one Markdown Sutra per product (trade layouts matched on
productType, into the trading pack) and one per market_data, risk and reference kind (into the pack that owns
the kind, see layout.py). Each file explains itself: what the product or
kind is, the fields it reads, the market data it depends on and the risk it carries, so the Sutras double as
the pack's data dictionary.

    python3 tools/packgen/banking/make_sutras.py            write modules/<module>/packs/<pack>/sutras (replacing generated files)
    python3 tools/packgen/banking/make_sutras.py --check    fail if the files on disk differ from what would be written
"""
from __future__ import annotations

import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "trades"))
sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "common"))
import kit_sutras as KS  # noqa: E402  (Sutra Next: panels as Drishti UI kit fragment uses, the generated doc: docstring)
import layout
import phone_display
import sutradoc  # noqa: E402  (the structured doc fields of every non-risk Sutra, written in one place)
import sutrawriter as W  # noqa: E402  (tools/packgen/common: the domain-free Sutra writer)
from sutrawriter import GENERATED, col, flow, group_dir, md_table, pivot_lines, q, slug, sutra_file, yflow  # noqa: E402
import sutras as TS  # noqa: E402  (tools/packgen/trades: the production-shaped deal screens and the derived trade pages)
import booking as BK  # noqa: E402

from data_deep import DEEP
import taxonomy as T
import trade_shape as S
from kindspec import Panel
from risk_model import Product

ROOT = Path(__file__).resolve().parents[3]
if str(ROOT / "tools") not in sys.path:
    sys.path.insert(0, str(ROOT / "tools"))
from resolved import pack_dir  # noqa: E402  (where a pack is: the Java resolver's answer, tools/resolved.py)
# Sutras written by hand: never written or removed here.
HAND_WRITTEN: set[str] = {"equity"}   # the equity page keeps its hand-set panels (price, identifiers, daily bars)
# The packs whose kind Sutras are written in the Sutra Next form (docs/guides/RACHANA_REFERENCE.md, open question 4): each panel a
# use of a Drishti UI kit fragment (config/ui-kit/fragments) where one draws it exactly, and a generated doc: docstring. Each pack
# moved once its equivalence test proved every screen unchanged (drishti-server PackSutraNextEquivalenceTest and its subclasses).
FRAGMENT_PACKS = {"market_data", "counterparty-risk", "market-risk", "core"}
# Docstrings written by hand for a generated Sutra: their keys replace the generated ones.
DOCS = {
    "ir-curve": {
        "summary": "An interest rate curve: its zero rates, its pillars and its 1Y forwards, with the 10Y level and the 2s10s slope.",
        "description": "One page per curve (discounting OIS, projection IBOR or term RFR, government or basis) for a currency: the "
                       "zero-rate curve, the pillars it was built from (instrument, market quote, zero rate, discount factor), the 1Y "
                       "forward curve beside it, how the view was built and the entities it links to (its calendar). The strip gives the "
                       "currency, curve type, index, the 10Y zero rate, the 2s10s slope in basis points, the number of pillars and the "
                       "as-of date.",
        "examples": ["/v/ir-curve/CRV-USD-OIS", "CRV CRV-AUD-OIS"]},
}
DEEP_PRODUCTS = DEEP


# Sutras that give the reader controls (Rachana `controls:`; docs/guides/RACHANA_REFERENCE.md#controls): the controls, and per
# panel the title and the extra lines (where, on-select) that read them. Keyed by the Sutra's name.
CONTROLLED = {
    "irs-fixfloat": {
        "controls": [
            "  - { id: legs, kind: multi-select, label: Legs, options: \"$.LEGS[*].LEG\", default: all, placement: header, panel: schedule, remember: user }",
            "  - { id: when, kind: date-range, label: Paid between, placement: header, panel: schedule }",
        ],
        "panels": {"schedule": {
            "title": "Cashflows${ctl.when ? ' · paid ' + ctl.when : ''}",
            "extra": ["    where: \"oneOf(@.LEG, ctl.legs) && within(@.PAY_DATE, ctl.when)\""]}},
    },
    "netting-set": {
        "controls": [
            "  - { id: asset, kind: dropdown, label: Asset class, options: \"$.BY_ASSET[*].ASSET\", placement: header, panel: trades }",
            "  - { id: product, kind: multi-select, label: Product, options: \"$.TRADES[*].PRODUCT\", placement: header, panel: trades }",
            "  - { id: minNotional, kind: slider, label: Notional at least, min: 0, max: \"max($.TRADES[*].NOTIONAL)\", step: 1000000, placement: header, panel: trades }",
            "  - { id: status, kind: multi-select, label: Status, options: \"$.TRADES[*].STATUS\", default: all, placement: header, panel: trades }",
        ],
        "panels": {
            # every member, paged (the table's own pager): the live trades the set nets (a MATURED or CANCELLED trade is not a member)
            "trades": {"title": "Member trades (${size($.TRADES)} of ${$.TRADE_COUNT})${ctl.asset ? ' · ' + ctl.asset : ''}",
                       "extra": ["    where: \"(ctl.asset == '' || @.ASSET_CLASS == ctl.asset) && oneOf(@.PRODUCT, ctl.product) && oneOf(@.STATUS, ctl.status) && (ctl.minNotional == '' || @.NOTIONAL >= ctl.minNotional)\""]},
            "byAsset": {"extra": ["    on-select: { by: asset, field: ASSET, filter: [trades] }"]}},
    },
    "credit-limit": {
        # RACHANA_REFERENCE.md 10: the bucket limits are changed straight in the table (drafts until 2.8.0 write-back)
        "panels": {"buckets": {"extra": [
            "    form:",
            "      title: Bucket limits",
            "      key: bucket",
            "      edit: cells",
            "      fields:",
            "        - { id: bucket, label: Bucket, bind: BUCKET, readonly: true, reason: \"the tenor buckets are set by the limits policy\" }",
            "        - { id: limit, label: Limit, bind: LIMIT, type: number, min: 0, required: true, fmt: amount0 }",
            "        - { id: used, label: Used, bind: USED, type: number, readonly: true, reason: \"measured by the exposure engine\" }",
            "      rules:",
            "        - { rule: \"limit >= used\", fields: [limit], message: \"The new limit is below what's already used: raise it, or ask the owner first.\" }",
            "        - { rule: \"limit <= used * 3\", severity: warn, fields: [limit], message: \"More than three times what's used: the credit committee reviews it.\" }",
        ]}},
    },
}


def Writer(name: str = "") -> W.Writer:
    """The common Sutra writer with this domain's controls (CONTROLLED)."""
    return W.Writer(name, CONTROLLED)


def kind_doc(k, kit: bool = False, sample: str | None = None) -> str:
    return W.kind_doc(k, kit, sample, CONTROLLED, DOCS)


def present(pack: str) -> bool:
    """A pack this repository holds: the stock modules' packs. The Banking application's packs (trading, market-risk, counterparty-risk) and the
    trading systems' source packs live in the Banking repository, whose own copy of this generator writes them."""
    return pack_dir(pack).is_dir()


# ---- products ------------------------------------------------------------------------------------------------
# The Pivot tab on a trade's schedule, over its own columns: what a trader asks of a cash-flow ladder (PV by flow type and
# leg), of fixings (payoff by period and status) and of amortisation (principal and interest by date).
SCHEDULE_PIVOTS = {
    "cashflows": {"rows": ["type"], "columns": ["leg"], "values": [{"field": "pv", "agg": "sum"}, {"field": "amount", "agg": "sum"}],
                  "filters": ["payDate"]},
    "fixings": {"rows": ["status"], "values": [{"field": "payoff", "agg": "sum"}, {"field": "payoff", "agg": "count"}], "filters": ["index"]},
    "amortization": {"rows": ["date"], "values": [{"field": "principal", "agg": "sum"}, {"field": "interest", "agg": "sum"}]},
}


def product_name(p: Product) -> str:
    n = slug(p.code)
    return n + "-trade" if n in T.KIND else n


def chart_from_market_data(p: Product) -> Panel | None:
    """A line chart read from the first linked market_data entity that has one (curve, surface term structure)."""
    for fld, kind, _ in p.md:
        k = T.KIND.get(kind)
        line = next((x for x in k.panels if x.kind == "line"), None) if k else None
        if line:
            return Panel("line", "marketData", f"{k.label}: {line.title}", None, x=line.x, y=line.y, fmt=line.fmt, area="right",
                         code=k.mnemonic, key="F4")
    return None


def deep_legs(p: Product) -> bool:
    """Whether the product's trades hold legs that hold cashflows (and those, fixings): see data_deep.py and data_trades.rates_legs."""
    return p.code in DEEP_PRODUCTS or (p.asset in ("Rates", "Inflation") and p.schedule in ("cashflows", "amortization"))


def product_yaml(p: Product) -> str:
    w, a = Writer(product_name(p)), None
    a = w.add
    risks = p.risk[:2]
    a(f"sutra: {product_name(p)}")
    a("version: 1")
    a(f"description: {q(p.desc)}")
    a(f"match: {{ kind: trade, where: {q(chr(36) + '.productType == ' + repr(p.code))}, priority: 10 }}")
    a(f"title: {{ pill: {q(p.asset + ' · ' + p.name)}, id: $.tradeId, with: \"link($.counterparty.id, 'counterparty', $.counterparty.name)\" }}")
    a("strip:")
    strip = [("Notional", "$.currency + ' ' + fmt($.notional, 'amount0')", None, None, False),
             ("Direction", "$.direction", None, None, False),
             ("Trade date", "$.tradeDate", "date", None, False),
             ("Maturity", "$.maturityDate", "date", None, False),
             ("MTM (USD)", "$.mtm", "signed0", "sign", True)]
    strip += [(S.RISK_LABELS[r] + " (USD)", f"$.risk.{r}", "signed0", "sign", False) for r in risks]
    strip += [("Status", "$.status", None, "status", False), ("Book", "link($.book, 'book')", None, None, False)]
    for label, bind, fmt, tone, emph in strip[:8]:
        a(f"  - {flow({'label': label, 'bind': bind, 'fmt': fmt, 'tone': tone, 'emphasis': emph or None})}")
    w.add_controls()
    a("panels:")
    a("  - id: terms")
    a("    kind: kv")
    a("    title: Terms")
    a("    code: TRM")
    a("    key: F2")
    a("    columns:")
    for f in p.terms:
        a(f"      - {col(f.label, '$.terms.' + f.name, f.fmt)}")
    a(f"      - {col('Effective', '$.effectiveDate', 'date')}")
    a(f"      - {col('Counterparty', '$.counterparty.name')}")
    if deep_legs(p):
        terms_kind = "option" if p.family == "option" else "commodity" if p.asset == "Commodity" else "rates"
        a("  - id: legs")
        a("    kind: tabs")
        a("    title: Legs")
        a("    each: $.legs")
        a("    tabTitle: \"'Leg ' + @.leg + ' · ' + @.label\"")
        a("    panels:")
        a("      - id: leg-terms")
        a("        kind: kv")
        a("        title: Leg terms")
        a("        columns:")
        for label, bind, fmt, tone in S.LEG_TERMS[terms_kind]:
            a(f"          - {col(label, bind, fmt, tone)}")
        a("      - id: leg-cashflows")
        a("        kind: table")
        a("        title: Cashflows and fixings")
        a("        rows: \"@.cashflows\"")
        a("        children: \"@.fixings\"")
        a("        expand: 1")
        a("        columns:")
        for label, bind, fmt, tone in S.CASHFLOW_COLUMNS:
            c = list(S.CASHFLOW_COLUMNS_FMT.get((terms_kind, label), (fmt, tone)))
            a(f"          - {col(label, bind, c[0], c[1])}")
    elif p.legs:
        a("  - id: legs")
        a("    kind: tabs")
        a("    title: Legs")
        a("    each: $.legs")
        a("    layout: columns")
        a("    tabTitle: \"'Leg ' + @.leg + ' · ' + @.label\"")
        a("    body:")
        a("      kind: kv")
        a("      columns:")
        for label, bind, fmt, tone in S.LEG_COLUMNS:
            a(f"        - {col(label, bind, fmt, tone)}")
    if p.schedule:
        kind, title, code, cols = S.SCHEDULES[p.schedule]
        a("  - id: schedule")
        a(f"    kind: {kind}")
        a(f"    title: {q(w.tune.get('schedule', {}).get('title', title))}")
        a(f"    code: {code}")
        a("    key: F3")
        a("    rows: $.schedule")
        for line in w.tune.get("schedule", {}).get("extra", []):
            a(line)
        if kind == "ladder":
            a("    highlight: \"#index == $.nextIndex\"")
        if p.schedule in SCHEDULE_PIVOTS:     # a Pivot tab over the schedule's own columns (named by their fields)
            for line in pivot_lines(SCHEDULE_PIVOTS[p.schedule]):
                a(line)
        a("    columns:")
        for label, fld, fmt, tone, total in cols:
            a(f"      - {col(label, '@.' + fld, fmt, tone, total)}")
    a("  - id: explain")
    a("    kind: waterfall")
    a(f"    title: {q('P&L explain (USD, opening to closing MTM)')}")
    a("    code: PNLX")
    a("    key: F5")
    a("    rows: $.pnlExplain")
    a("    label: step")
    a("    value: pnl")
    a("    sum: Closing MTM")
    a("    fmt: signed0")
    a("  - id: lifecycle")
    a("    kind: timeline")
    a("    title: Lifecycle")
    a("    code: LIFE")
    a("    key: F6")
    a("    rows: \"sort($.lifecycle.timeline, @.date)\"")      # level 1.4: a timeline keeps the producer's order; this keeps the date order of the lower levels (SPEC 2.11.9)
    a("    detail: description")
    a("  - { id: built, kind: provenance, title: How this view was built }")
    chart = chart_from_market_data(p)
    if chart:
        kind_of = next(k for f, k, _ in p.md if T.KIND.get(k) and any(x.kind == "line" for x in T.KIND[k].panels))
        fld = next(f for f, k, _ in p.md if k == kind_of)
        line = next(x for x in T.KIND[kind_of].panels if x.kind == "line")
        a("  - id: marketData")
        a("    kind: line")
        a(f"    title: {q(chart.title)}")
        a(f"    code: {chart.code}")
        a("    key: F4")
        a("    area: right")
        a(f"    source: \"link($.{fld}, '{kind_of}')\"")
        a(f"    rows: {q(line.rows[2:] if line.rows and line.rows.startswith('$.') else line.rows)}")
        a(f"    x: {line.x}")
        a(f"    y: {line.y}")
        if line.fmt:
            a(f"    fmt: {line.fmt}")
    if p.risk:
        r = p.risk[0]
        a("  - id: sensitivities")
        a("    kind: hbar")
        a(f"    title: {q(S.RISK_LABELS[r] + ' by bucket (USD)')}")
        a("    code: SENS")
        a("    area: right")
        a("    rows: $.sensitivities")
        a("    label: bucket")
        a(f"    value: {r}")
        a("    fmt: signed0")
        a("    tone: sign")
    a("  - id: pnl")
    a("    kind: line")
    a("    title: Daily P&L, last 20 days (USD)")
    a("    code: PNL")
    a("    area: right")
    a("    rows: $.pnlHistory")
    a("    x: date")
    a("    y: pnl")
    a("    fmt: signed0")
    a("  - { id: refs, kind: links, title: Linked entities, code: REFS, area: right }")
    a("keys: { F7: \"link($.nettingSet, 'netting-set')\", F8: impact, F9: raw }")
    return w.text()


def product_doc(p: Product) -> str:
    return sutra_file(product_yaml(p))


def desk_pnl_yaml() -> str:
    """The trading pack's derived desk P&L (DPNL DESK-RATES): its totals, and every trade of the desk as a table whose
    Pivot tab opens on MTM by book and currency (make_packs.py derives the kind from the trades)."""
    w = Writer()
    a = w.add
    a("sutra: desk-pnl")
    a("version: 1")
    a(f"description: {q('A desk’s P&L derived from its trades: totals, and every trade with a Pivot tab (MTM by book and currency).')}")
    a("match: { kind: desk-pnl, priority: 10 }")
    a("title: { pill: Desk P&L, id: $.desk }")
    a("strip:")
    for label, bind, fmt, tone, emph in [("Trades", "$.tradeCount", None, None, False), ("MTM (USD)", "$.mtm", "signed0", "sign", True),
                                         ("P&L 1D (USD)", "$.pnl1d", "signed0", "sign", False), ("DV01 (USD)", "$.dv01", "signed0", "sign", False),
                                         ("Worst trade MTM", "$.worstMtm", "signed0", "sign", False), ("Books", "size($.books)", None, None, False),
                                         ("Currencies", "size($.currencies)", None, None, False)]:
        a(f"  - {flow({'label': label, 'bind': bind, 'fmt': fmt, 'tone': tone, 'emphasis': emph or None})}")
    a("panels:")
    w.panel(Panel("table", "trades", "Trades on the desk", "$.rows",
                  [("Trade", "@.trade", None, None, False), ("Product", "@.product", None, None, False), ("Book", "@.book", None, None, False),
                   ("Currency", "@.currency", None, None, False), ("MTM (USD)", "@.mtm", "signed0", "sign", True),
                   ("P&L 1D (USD)", "@.pnl1d", "signed0", "sign", True)], key="F2", code="TRD",
                  pivot={"rows": ["book"], "columns": ["currency"], "values": [{"field": "mtm", "agg": "sum"}], "filters": ["product"],
                         "heat": True}))
    a("  - { id: built, kind: provenance, title: How this view was built }")
    a("keys: { F7: \"link($.desk, 'desk')\", F9: raw }")
    return w.text()


# ---- output --------------------------------------------------------------------------------------------------
ENDUR_PRODUCTS = [("ComSwap", "Commodity swap", "An Endur commodity swap: fixed price against the average of a floating index (or two indexes, a basis), month by month."),
                  ("ComFut", "Commodity future", "An Endur exchange-traded commodity future: one leg, one settlement against the index."),
                  ("Cash", "Cash payment", "An Endur cash deal: a payment or a fee in one currency, on one date."),
                  ("CallNot", "Call-notice deposit", "An Endur call-notice deposit: interest periods, then the principal on notice."),
                  ("Commodity", "Physical commodity", "An Endur physical commodity deal: a delivery leg in the commodity's unit and a payment leg.")]


def sample_trades() -> dict[tuple[str, str], str]:
    """(source system, product type) -> the first committed sample trade of it (the trading pack's samples/trade.jsonl): what a deal
    Sutra's doc examples open."""
    out: dict[tuple[str, str], str] = {}
    f = pack_dir("trading") / "samples" / "trade.jsonl"
    for line in f.read_text(encoding="utf-8").splitlines() if f.exists() else []:
        if line.strip():
            d = json.loads(line)
            out.setdefault((d.get("SOURCE_SYSTEM"), d.get("PRODUCT_TYPE")), str(d.get("TRADE_ID")))
    return out


def source_sutras(system: str) -> Path:
    """The Sutras folder of a trading system's source pack (modules/trading_systems/packs/<system>/sutras), beside the trading pack."""
    return pack_dir("trading").parent / system.lower() / "sutras"


def files() -> dict[Path, str]:
    out: dict[Path, str] = {}
    if present("trading"):
        trading = pack_dir("trading") / "sutras"
        for name, text in TS.blocks().items():   # the trading pack's fragments every deal screen is made of, written once (sutras/common)
            out[trading / "common" / f"{name}.v1.fragment.yaml"] = sutra_file(text)
        for name, text in TS.page_fragments().items():   # and the derived trade pages' own (payments-metrics, trade-table)
            out[trading / "common" / f"{name}.v1.fragment.yaml"] = sutra_file(text)
        trades = sample_trades()
        for p in T.PRODUCTS:          # a deal screen per product type of the taxonomy, in the source pack of the system that books it (i8)
            system = BK.system_of(p.asset)
            out[source_sutras(system) / f"{product_name(p)}.v1.sutra.yaml"] = sutra_file(
                TS.deal_yaml(p.code, p.name, p.asset, p.desc, system, product_name(p), sample=trades.get((system, p.code))))
        for code, name, desc in ENDUR_PRODUCTS:     # and per product type of the Endur commodity book, its sub types inside by when:
            out[source_sutras("ENDUR") / f"endur-{slug(code)}.v1.sutra.yaml"] = sutra_file(
                TS.deal_yaml(code, name, "Commodity", desc, "ENDUR", f"endur-{slug(code)}", TS.ENDUR_EXTRA.get(code), trades.get(("ENDUR", code))))
        for k in TS.DERIVED:          # a counterparty's, portfolio's, legal entity's and index's trades from every source system
            out[trading / "pages" / f"{k}.v1.sutra.yaml"] = sutra_file(TS.derived_yaml(k))
    for k in T.KINDS:
        if k.kind in HAND_WRITTEN:
            continue
        pack = layout.pack_of(k.kind)
        if not present(pack):
            continue
        out[pack_dir(pack) / "sutras" / group_dir(k.group) / f"{k.kind}.v1.sutra.yaml"] = kind_doc(
            k, pack in FRAGMENT_PACKS, KS.first_ids(pack_dir(pack) / "samples" / "catalog.jsonl").get(k.kind))
    out = {f: sutradoc.enrich(phone_display.apply(f.name, text), f) if f.name.endswith(".sutra.yaml") else phone_display.apply(f.name, text)
           for f, text in out.items()}   # the phone layouts of the Sutras that say one
    names = [f.name for f in out if f.name.endswith(".sutra.yaml")]
    dupes = {n for n in names if names.count(n) > 1}
    if dupes:
        raise SystemExit(f"duplicate Sutra names: {dupes}")
    return out


def main() -> None:
    T.check()
    layout.check([k.kind for k in T.KINDS] + ["trade"])
    want = files()
    outs = [pack_dir(n) / "sutras" for n in layout.PACKS if present(n)] + (
        sorted({f.parent for f in want if f.parent.parent.parent == pack_dir("trading").parent}) if present("trading") else [])
    existing = [f for o in outs if o.exists() for pat in ("*.sutra.yaml", "*.block.yaml", "*.fragment.yaml") for f in o.rglob(pat)
                if GENERATED in f.read_text(encoding="utf-8")]
    # the Markdown Sutras this generator wrote before 1.11 (Sutras are YAML now): removed when it writes
    legacy = [f for o in outs if o.exists() for f in o.rglob("*.sutra.md") if "make_sutras.py" in f.read_text(encoding="utf-8")]
    if "--check" in sys.argv:
        stale = [str(f) for f, text in want.items() if not f.exists() or f.read_text(encoding="utf-8") != text]
        extra = [str(f) for f in existing if f not in want] + [str(f) for f in legacy]
        if stale or extra:
            raise SystemExit(f"Sutras out of date; run make_sutras.py. stale={stale[:5]} extra={extra[:5]}")
        print(f"{len(want)} Sutras up to date")
        return
    for f in existing:
        if f not in want:
            f.unlink()
    for f in legacy:
        f.unlink()
    for f, text in want.items():
        f.parent.mkdir(parents=True, exist_ok=True)
        f.write_text(text, encoding="utf-8")
    print(f"wrote {len(want)} Sutras ({len(T.PRODUCTS)} products, {len(T.KINDS)} kinds) into {len(layout.PACKS)} packs")


if __name__ == "__main__":
    main()
