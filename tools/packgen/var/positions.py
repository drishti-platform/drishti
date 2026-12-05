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

"""The demo risk batch: one P&L vector per live trade, and the positions Drishti derives from them (modules/banking/guides/VAR_GUIDE.md section 15.6).

**Positions are Drishti's**, derived by the server when it loads a date, by the rules of the market-risk pack's ``positions:`` section
(the same rules are read here, :class:`Rules`, and applied the same way as the server's ``PositionRules``): a trade is live when its
status is live and it has not matured; securities (bonds, bills, shares, warrants) are keyed by book and security id, listed futures and
options by book and contract, everything else (OTC) is a position of one trade. ``POSITION_ID = POS-<TT_BOOK>~<key>``. The generator
derives them too, for the vectors' model (a position's trades share its market path), the portfolios' members and the pack's samples.

The committed trades carry no security id: the batch gives each trade of a securities or listed product a deterministic synthetic
``SECURITY_ID`` (``SEC-GOVT_BOND-USD-03``, ``XCH-BOND_FUTURE-EUR-01``), a few securities per product type and currency, so several
trades share one and fungible positions (long and short trades netting) exist; a bank's batch copies the trade's own security id.

The **vector grain is the trade**: each live trade gets its own 509 scenario P&Ls (``pnl-vector``), and a position's vector is the sum
of its trades' (P&L adds). A trade's P&L is its signed quantity times its position's P&L per unit (factors.unit_path) plus a little of
its own (different dates, strikes, counterparties), rounded to whole USD.

**What the batch sends** (the demo's scenario_fx.PV_SYSTEMS and POSITION_SYSTEMS, all three systems): one record per position
(``GRAIN: POSITION``, ``POSITION_ID``, the trades it sums in ``TRADE_IDS``), as scenario PVs (``scenario-pv``) with the supplied scenario FX
(``fx-scenario``). Endur's positions are valued in their trades' own currency (scenario_fx.py), so a currency translates exactly; Calypso's
and Murex's are valued in USD (scenario_fx.USD_PV_SYSTEMS: ``CURRENCY`` USD, ``TRADE_CURRENCY`` their trades' own). ``trade_vectors`` keeps every
trade's factor-model USD P&L (the limits and portfolios are set from it); ``engine_vectors`` holds the USD P&L the server computes
from the files. A record's hierarchy placement is its promoted columns (LEGAL_ENTITY, DIVISION, DESK, TT_BOOK, LIMIT_LETTER), so a position
under two limit letters is sent as one record per letter, ``POSITION_ID`` ``<position>@<division>/<letter>`` (:meth:`Batch.supply_parts`): the id the
engine gives the same split from trade-grain inputs. The flags keep the trade grain (each trade's own record; a position derived by the
server) and P&L vectors.

Since 2.9.5 every record carries its **limit letter** (``LIMIT_LETTER``, :func:`limit_letters`): the letter of authority its VaR limit is
granted under. The demo's twelve letters each hold a few books across desks, and two books are split between two letters trade by trade
(a letter holds part of a book), so the pack's hierarchy ``LL`` (``LIMIT_LETTER > DESK``) is built from the rows, not from books. A P&L
vector's id is ``PNL-<trade or position>-<SCENARIO_SET_ID>`` (``PV-`` before 2.9.5)."""
from __future__ import annotations

import hashlib
import json
import sys
from collections import defaultdict
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[2] / "lake"))     # tools/lake: feedfiles (our dated feed files)
import factors as F  # noqa: E402
import scenario_fx as SFX  # noqa: E402

LIVE = ("NEW", "VALIDATED", "AMENDED")
DIVISIONS = {"DESK-MM": "DIV-TREASURY", "DESK-SFT": "DIV-TREASURY"}       # every other desk is in DIV-MARKETS
DIVISION_NAMES = {"DIV-MARKETS": "Markets", "DIV-TREASURY": "Treasury"}
#: the synthetic security id's prefix by the rule that keys the trade's position
PREFIX = {"securities": "SEC", "listed": "XCH"}
#: trades per synthetic security, about (a product type and currency with fewer trades has one security)
PER_SECURITY = 6


def replay(folder: Path, key: str, dates: list[str]) -> dict[str, dict]:
    """A dataset's documents on its last day: the first day's snapshot, then each later day's changes by key (its dated files,
    <table>.<YYYY-MM-DD>.jsonl.gz: tools/lake/feedfiles.py)."""
    import feedfiles
    state: dict[str, dict] = {}
    parts = feedfiles.read_table(folder)
    for day in dates:
        for part in parts.get(day, []):
            for line in part.lines():
                d = json.loads(line)
                state[str(d[key])] = d
    return state


def latest(folder: Path, key: str, dates: list[str]) -> dict[str, dict]:
    """replay() when the folder has the dated files, else empty (a dataset this generator can do without, as trade valuations)."""
    return replay(folder, key, dates) if folder.is_dir() else {}


class Rules:
    """The ``positions:`` section of the market-risk pack (the server's ``PositionRules``, the same semantics)."""

    def __init__(self, section: dict | None):
        section = section or {}
        self.live = {s.upper() for s in section.get("live-statuses") or LIVE}
        self.rules = []
        for n, r in enumerate(section.get("rules") or [], 1):
            self.rules.append({"name": r.get("name") or f"rule-{n}", "groups": {g.upper() for g in r.get("groups") or []},
                               "types": {t.upper() for t in r.get("types") or []}, "key": list(r.get("key") or [])})

    @classmethod
    def of_pack(cls, pack_yaml: Path) -> "Rules":
        import yaml
        return cls(yaml.safe_load(pack_yaml.read_text(encoding="utf-8")).get("positions"))

    def is_live(self, status) -> bool:
        return not status or str(status).upper() in self.live

    def rule(self, group, ptype) -> dict | None:
        for r in self.rules:
            if not r["groups"] and not r["types"]:
                return r
            if (group and str(group).upper() in r["groups"]) or (ptype and str(ptype).upper() in r["types"]):
                return r
        return None

    def derive(self, trade_id: str, book: str, group, ptype, field) -> dict:
        """POSITION_ID, INSTRUMENT_ID, SECURITY_ID and the rule's name, as the server derives them."""
        r = self.rule(group, ptype)
        if r is not None:
            for k in r["key"]:
                v = field(k)
                if v is not None and str(v).strip():
                    v = str(v).strip()
                    return {"POSITION_ID": f"POS-{book or ''}~{v}", "INSTRUMENT_ID": v, "SECURITY_ID": v, "POSITION_RULE": r["name"]}
            name = r["name"] if not r["key"] else "otc"
        else:
            name = "otc"
        return {"POSITION_ID": f"POS-{book or ''}~{trade_id}", "INSTRUMENT_ID": trade_id, "SECURITY_ID": None, "POSITION_RULE": name}


def book_of(t: dict) -> str:
    return t.get("TT_BOOK") or t.get("PORTFOLIO") or ""


def group_of(t: dict) -> str:
    g = str(t.get("PRODUCT_GROUP") or "")
    return g if g else "Commodity"


def signed_qty(t: dict) -> float:
    q = float(t.get("QUANTITY") or 0.0)
    return -abs(q) if str(t.get("BUY_SELL_CODE") or "B").upper().startswith("S") else abs(q)


def instrument_name(t: dict) -> str:
    what = t.get("PRODUCT_SUB_TYPE") or t.get("PRODUCT_TYPE") or "Instrument"
    return f"{what} {t.get('CURRENCY') or 'USD'} {str(t.get('MATURITY_DATE') or '')[:7]}".strip()


def _h(text: str) -> int:
    return int(hashlib.sha256(text.encode("utf-8")).hexdigest()[:12], 16)


def security_ids(trades: list[dict], rules: Rules) -> dict[str, str]:
    """trade id -> a synthetic SECURITY_ID for the trades of a securities or listed rule keyed by SECURITY_ID: a few securities per
    product type and currency (about PER_SECURITY trades each), a trade's chosen by a hash of its id (deterministic)."""
    groups: dict[tuple[str, str, str], list[str]] = defaultdict(list)
    for t in trades:
        r = rules.rule(group_of(t), t.get("PRODUCT_TYPE"))
        if r is not None and "SECURITY_ID" in r["key"]:
            groups[(r["name"], str(t.get("PRODUCT_TYPE")), str(t.get("CURRENCY") or "USD"))].append(str(t["TRADE_ID"]))
    out = {}
    for (rule, ptype, ccy), ids in sorted(groups.items()):
        n = max(1, round(len(ids) / PER_SECURITY))
        for tid in sorted(ids):
            out[tid] = f"{PREFIX.get(rule, 'SEC')}-{ptype}-{ccy}-{_h(tid) % n + 1:02d}"
    return out


#: how many limit letters the demo has, and the books split between two letters (a letter holding part of a book)
LETTERS = 12
SPLIT_BOOKS = ("BOOK-RATES-1", "BOOK-FX-1")
#: a P&L vector's id prefix (2.9.5: PNL-<trade or position>-<set>; PV- before)
PNL_ID = "PNL-"
#: positions whose source still names a trade that matured before the date (VAR_GUIDE.md, "Matured items": the PVs are sent whole, so the
#: figures stay; the date's record flags the position, provenance.matured.inside): (date, position) -> the matured trades named after its own,
#: each a MATURED trade of the position's book and product in the trade feed. Only in TRADE_IDS: never summed into a PV.
MATURED_NAMED = {("2026-09-30", "POS-BOOK-COMM-1~1000022"): ["1004953"], ("2026-09-30", "POS-BOOK-COMM-2~1000035"): ["1004320"]}


def letter_id(n: int) -> str:
    return f"LL-{n:04d}"


def limit_letters(books: list[str]) -> dict[str, tuple[str, str | None]]:
    """book -> (its limit letter, the second letter part of its trades sit under, or None): the books in order dealt round the letters
    (so a letter holds books of several desks), two books split with the next letter."""
    out = {}
    for k, b in enumerate(sorted(books)):
        first = k % LETTERS + 1
        out[b] = (letter_id(first), letter_id(first % LETTERS + 1) if b in SPLIT_BOOKS else None)
    return out


def letter_of(letters: dict, book: str, trade_id: str) -> str:
    """A trade's limit letter: its book's, or for a split book the second letter for about a third of its trades (by a hash of the id)."""
    first, second = letters.get(book, (letter_id(1), None))
    return second if second and _h("letter|" + trade_id) % 3 == 0 else first


def lead(value_type: str, grain: str, ident: str, currency: str, system) -> dict:
    """The fields a PV record leads with, saying what it is (VAR_GUIDE.md section 15.13): VALUE_TYPE (PV or PNL), GRAIN (TRADE or
    POSITION), its id (TRADE_ID or POSITION_ID), CURRENCY and SOURCE_SYSTEM."""
    return {"VALUE_TYPE": value_type, "GRAIN": grain, ("TRADE_ID" if grain == "TRADE" else "POSITION_ID"): ident, "CURRENCY": currency,
            "SOURCE_SYSTEM": system}


def own(rows: list[dict], ccy: str) -> dict:
    """A position's TRADE_CURRENCY when its trades share one that is not the currency of its PVs (else nothing: the record's CURRENCY)."""
    ccys = {r.get("TRADE_CURRENCY") or ccy for r in rows}
    return {"TRADE_CURRENCY": ccys.pop()} if len(ccys) == 1 and ccys != {ccy} else {}


class Batch:
    """The demo risk batch of one business date: every live trade valued, each with its vector; the positions the rules derive."""

    def __init__(self, trades: dict[str, dict], desks: dict[str, dict], valuations: dict[str, dict], cob: str, rules: Rules, budget: int = 0,
                 market: F.Market | None = None, fx: SFX.Fx | None = None, pv_systems=None, position_systems=None, usd_pv_systems=None):
        self.cob, self.market, self.rules, self.fx = cob, market or F.Market(), rules, fx
        # the systems whose trades come as scenario PVs (the rest as P&L vectors); () makes every trade a P&L vector
        self.pv_systems = tuple(SFX.PV_SYSTEMS if pv_systems is None else pv_systems)
        # the systems whose records come per position, not per trade (GRAIN POSITION, VAR_GUIDE.md section 15.13); () for trade grain
        self.position_systems = tuple(SFX.POSITION_SYSTEMS if position_systems is None else position_systems)
        # the position systems whose PVs are in USD, not in their trades' own currency (scenario_fx.USD_PV_SYSTEMS)
        self.usd_pv_systems = tuple(SFX.USD_PV_SYSTEMS if usd_pv_systems is None else usd_pv_systems)
        self.desk_of_book: dict[str, str] = {}
        self.le_of_desk: dict[str, str] = {}
        for d in desks.values():
            self.le_of_desk[d["DESK_ID"]] = d.get("LEGAL_ENTITY") or ""
            for b in d.get("BOOKS") or []:
                self.desk_of_book[b["ID"]] = d["DESK_ID"]
        live = [t for t in trades.values() if rules.is_live(t.get("TRADE_STATUS")) and str(t.get("MATURITY_DATE") or "9999") >= cob
                and book_of(t) in self.desk_of_book]
        live.sort(key=lambda t: str(t["TRADE_ID"]))
        self.security = security_ids(live, rules)
        groups: dict[str, list[dict]] = defaultdict(list)
        self.derived: dict[str, dict] = {}
        for t in live:
            tid = str(t["TRADE_ID"])
            d = rules.derive(tid, book_of(t), group_of(t), t.get("PRODUCT_TYPE"), lambda k: self.security.get(tid) if k == "SECURITY_ID" else t.get(k))
            self.derived[tid] = d
            groups[d["POSITION_ID"]].append(t)
        self.groups = self._sample(groups, budget)
        self.letters = limit_letters(sorted(self.desk_of_book))       # every book of the desks: the exposure paths' letters are the same
        self.letter: dict[str, str] = {}                    # trade id -> its limit letter (2.9.5)
        self.terms_of: dict[str, tuple] = {}                # trade id -> its row's terms (trade_row)
        self.valuations = valuations
        self.trade_vectors: dict[str, list[int]] = {}       # trade id -> scenario P&Ls, then the business date's own move last
        self.positions: list[dict] = []
        self.vector_rows: list[dict] = []
        self.pv_rows: list[dict] = []                       # the trades sent as scenario PVs (scenario-pv)
        self.engine_vectors: dict[str, list[float]] = {}    # their USD P&L as the server computes it from the files
        self.supplied_parts: list[tuple[str, str, list[dict]]] = []   # (position id of the record, system, its trades' rows): one per record sent
        self.trade_rows: dict[str, dict] = {}               # each trade's own row (its kind's form), for the samples and the stress set
        self._value()

    @staticmethod
    def _sample(groups: dict, budget: int) -> dict:
        """Every position (budget 0, the committed data), or up to ``budget`` trades a book, whole positions, both directions first."""
        if budget <= 0:
            return dict(sorted(groups.items()))
        by_book: dict[str, list] = defaultdict(list)
        for pid, ts in groups.items():
            by_book[book_of(ts[0])].append((pid, ts))
        out = {}
        for book in sorted(by_book):
            cands = sorted(by_book[book], key=lambda x: (len({signed_qty(t) > 0 for t in x[1]}) < 2, len(x[1]), x[0]))
            used = 0
            for pid, ts in cands:
                if used and used + len(ts) > budget:
                    continue
                out[pid] = ts
                used += len(ts)
                if used >= budget:
                    break
        return dict(sorted(out.items()))

    def _value(self) -> None:
        m = self.market
        supplied: dict[tuple[str, str], list[tuple[dict, dict]]] = defaultdict(list)   # (position, system) -> its trades' records
        for pid, ts in self.groups.items():
            t0 = ts[0]
            book = book_of(t0)
            desk = self.desk_of_book[book]
            grp = group_of(t0)
            r = F.seeded("instrument", book, pid)
            risk = F.BASE_RISK.get(grp.lower(), 150_000) * r.lognormvariate(0.0, 0.55)
            gross = sum(abs(signed_qty(t)) for t in ts) or 1.0
            per_unit = risk / gross
            unit = F.unit_path(m, F.loadings(grp, t0.get("PRODUCT_TYPE"), t0.get("PRODUCT_SUB_TYPE"), t0.get("CURRENCY")),
                               F.is_option(t0.get("PRODUCT_TYPE")), r)
            le = self.le_of_desk.get(desk) or t0.get("LEGAL_ENTITY")
            for t in ts:
                tid = str(t["TRADE_ID"])
                q = signed_qty(t)
                noise = m.draws("trade", tid)
                own = 0.06 * abs(q) * per_unit
                vec = [round(q * per_unit * unit[j] + own * noise[j]) for j in range(m.n + 1)]
                self.trade_vectors[tid] = vec
                self.letter[tid] = letter_of(self.letters, book, tid)
                pv = float((self.valuations.get(f"TVAL-{tid}") or {}).get("MTM") or 0.0)
                ccy = t.get("CURRENCY") or "USD"
                terms = {"TRADE_ID": tid, "SECURITY_ID": self.security.get(tid), "INSTRUMENT": instrument_name(t),
                         "BUSINESS_DATE": self.cob, "SCENARIO_SET_ID": "HS-509", "SOURCE_SYSTEM": t.get("SOURCE_SYSTEM"),
                         "TRADE_VERSIONS": f"v{t.get('TRADE_VERSION') or 1}", "TRADE_STATUS": t.get("TRADE_STATUS"),
                         "MATURITY_DATE": t.get("MATURITY_DATE"), "LEGAL_ENTITY": le, "DIVISION": DIVISIONS.get(desk, "DIV-MARKETS"), "DESK": desk,
                         "TT_BOOK": book, "LIMIT_LETTER": self.letter[tid], "PORTFOLIO": t.get("PORTFOLIO") or book, "STRATEGY": t.get("STRATEGY") or "",
                         "PRODUCT_GROUP": grp,
                         "PRODUCT_TYPE": t.get("PRODUCT_TYPE"), "CURRENCY": ccy, "COUNTERPARTY": t.get("COUNTERPARTY") or "",
                         "DIRECTION": "LONG" if q >= 0 else "SHORT", "QUANTITY": q, "TAGS": "|".join(self._tags(t))}
                run = {"STATUS": "ok", "PRICER": "demo-factor-model", "MODEL_VERSION": "demo-2", "COMPUTED_AT": f"{self.cob}T06:00:00Z",   # the morning run; intraday updates come after it
                       "BATCH_ID": f"B-{self.cob}-01", "RESTATEMENT": 0, "RUN_KIND": "FULL"}   # a full run (VAR_GUIDE.md section 8.4)
                sys = t.get("SOURCE_SYSTEM")
                self.terms_of[tid] = (terms, run, ccy, float(round(pv)), sys)
                pv_form = self.fx is not None and sys in self.pv_systems and self.fx.has(ccy)
                row = self.trade_row(tid, "scenario-pv" if pv_form else "pnl-vector", usd=sys in self.position_systems and sys in self.usd_pv_systems, store=True)
                self.trade_rows[tid] = row
                if sys in self.position_systems:
                    supplied[(pid, sys)].append((t, row))             # sent whole per position (below), not per trade
                else:
                    (self.pv_rows if pv_form else self.vector_rows).append(row)
            self.positions.append(self.position(pid, ts))
        for (pid, sys), members in supplied.items():
            self.supply_parts(pid, sys, [r for _, r in members])

    def trade_row(self, tid: str, kind: str, usd: bool = False, store: bool = False) -> dict:
        """A trade's own record of ``kind`` (GRAIN TRADE): scenario PVs in its currency (``usd``: in USD, carrying TRADE_CURRENCY), or a USD
        P&L vector (its factor-model vector); ``store``: ``engine_vectors`` gets the USD P&L the server computes from the record."""
        terms, run, ccy, pv, sys = self.terms_of[tid]
        vec = self.trade_vectors[tid]
        n = self.market.n
        if kind == "scenario-pv":
            if usd:
                base, pvs = pv, [round(pv + x, 2) for x in vec]
                cur = {"CURRENCY": "USD", "TRADE_CURRENCY": ccy}
            else:
                base, pvs = SFX.scenario_pvs(self.fx, ccy, pv, vec)
                cur = {"CURRENCY": ccy}
            if store:
                self.engine_vectors[tid] = SFX.engine_pnl(self.fx, cur["CURRENCY"], base, pvs)
            return {**lead("PV", "TRADE", tid, cur["CURRENCY"], sys), "SCENARIO_PV_ID": f"SPV-{tid}-HS-509", **terms, **cur, "BASE_PV": base,
                    "VALUATION_DATE": self.cob, "BASE_VALUATION_DATE": self.cob, "SCENARIO_PV": pvs[:n], **run}
        # a P&L vector's CURRENCY is its values' (USD here); the trade's own is TRADE_CURRENCY
        return {**lead("PNL", "TRADE", tid, "USD", sys), "VECTOR_ID": f"{PNL_ID}{tid}-HS-509", **terms, "CURRENCY": "USD",
                "TRADE_CURRENCY": ccy, "REPORTING_CCY": "USD", "PV": round(pv), "PNL": vec[:n], **run}

    def supply_parts(self, pid: str, sys: str, rows: list[dict]) -> None:
        """A position of a system sent at position grain: one record per limit letter its trades sit under (one record for almost all;
        ``<position>@<division>/<letter>`` for a position split across two, the hierarchy levels being the record's promoted columns)."""
        letters: dict[str, list[dict]] = defaultdict(list)
        for r in rows:
            letters[r["LIMIT_LETTER"]].append(r)
        for letter in sorted(letters):
            part = pid if len(letters) == 1 else f"{pid}@{letters[letter][0]['DIVISION']}/{letter}"     # the id the engine gives a split position
            self.supplied_parts.append((part, sys, letters[letter]))
            kind, row = self.supply(part, sys, letters[letter])
            (self.pv_rows if kind == "scenario-pv" else self.vector_rows).append(row)

    def supply(self, pid: str, sys: str, rows: list[dict], scenario_set: str = "HS-509") -> tuple[str, dict]:
        """One position of a system sent at position grain: its trades' records summed (PVs or P&L, linear) into one record keyed by
        POSITION_ID, placed by its book (LEGAL_ENTITY, DESK, TT_BOOK), naming its trades (TRADE_IDS). Scenario PVs only when its trades
        share a currency (else as a P&L vector, in USD). ``scenario_set``: the normal set's rows, or the stress set's."""
        pv_form = all("SCENARIO_PV" in r for r in rows) and len({r["CURRENCY"] for r in rows}) == 1
        first = rows[0]
        ids = [r["TRADE_ID"] for r in rows] + MATURED_NAMED.get((self.cob, pid), [])
        qty = sum(float(r["QUANTITY"]) for r in rows)
        cps = sorted({r.get("COUNTERPARTY") or "" for r in rows} - {""})
        place = {k: first.get(k) for k in ("BUSINESS_DATE", "TRADE_STATUS", "LEGAL_ENTITY", "DIVISION", "DESK", "TT_BOOK",
                                            "LIMIT_LETTER", "PORTFOLIO", "STRATEGY", "PRODUCT_GROUP", "PRODUCT_TYPE")}
        place.update({"SCENARIO_SET_ID": scenario_set, "SECURITY_ID": first.get("SECURITY_ID"), "INSTRUMENT": first.get("INSTRUMENT"),
                      "MATURITY_DATE": max(str(r.get("MATURITY_DATE") or "") for r in rows) or None,
                      "COUNTERPARTY": cps[0] if len(cps) == 1 else "", "DIRECTION": "LONG" if qty >= 0 else "SHORT", "QUANTITY": qty,
                      "TAGS": "|".join(sorted({x for r in rows for x in str(r.get("TAGS") or "").split("|") if x}))})
        run = {k: first[k] for k in ("STATUS", "PRICER", "MODEL_VERSION", "COMPUTED_AT", "BATCH_ID", "RESTATEMENT", "RUN_KIND")}
        n = len(first["SCENARIO_PV"] if "SCENARIO_PV" in first else first["PNL"])   # the normal set's 509 or the stress set's 250
        if pv_form:
            ccy = first["CURRENCY"]
            base = round(sum(float(r["BASE_PV"]) for r in rows), 2)
            pvs = [round(sum(float(r["SCENARIO_PV"][j]) for r in rows), 2) for j in range(n)]
            if scenario_set == "HS-509":                              # the stress set's are the stress market's, not this batch's FX
                self.engine_vectors[pid] = SFX.engine_pnl(self.fx, ccy, base, pvs)
            return "scenario-pv", {**lead("PV", "POSITION", pid, ccy, sys), "SCENARIO_PV_ID": f"SPV-{pid}-{scenario_set}", **place, **own(rows, ccy), "BASE_PV": base,
                                   "VALUATION_DATE": self.cob, "BASE_VALUATION_DATE": self.cob, "SCENARIO_PV": pvs, **run, "TRADE_IDS": ids}
        pnl = [0.0] * n
        for r in rows:
            v = r.get("PNL") if "PNL" in r else self.engine_vectors[r["TRADE_ID"]]
            for j in range(n):
                pnl[j] += float(v[j])
        ccys = {r.get("TRADE_CURRENCY") or r["CURRENCY"] for r in rows}
        own_ccy = {"TRADE_CURRENCY": ccys.pop()} if len(ccys) == 1 else {}
        return "pnl-vector", {**lead("PNL", "POSITION", pid, "USD", sys),
                              "VECTOR_ID": f"{PNL_ID}{pid}-{scenario_set}", **place, "CURRENCY": "USD", **own_ccy, "REPORTING_CCY": "USD",
                              "PV": round(sum(float(r.get("PV") or 0) for r in rows if "PV" in r)), "PNL": [round(x, 2) for x in pnl],
                              **run, "TRADE_IDS": ids}

    def position(self, pid: str, ts: list[dict]) -> dict:
        """A position as the server serves it (VarPositions.document): derived from its trades, no VaR figure on it."""
        t0 = ts[0]
        book = book_of(t0)
        desk = self.desk_of_book[book]
        d = self.derived[str(t0["TRADE_ID"])]
        qty = sum(signed_qty(t) for t in ts)
        rows = []
        for t in sorted(ts, key=lambda x: str(x["TRADE_ID"])):
            q = signed_qty(t)
            pv = float((self.valuations.get(f"TVAL-{t['TRADE_ID']}") or {}).get("MTM") or 0.0)
            rows.append({"TRADE_ID": str(t["TRADE_ID"]), "QUANTITY": q, "DIRECTION": "LONG" if q > 0 else "SHORT" if q < 0 else "FLAT",
                         "PV": float(round(pv)), "PRODUCT_TYPE": t.get("PRODUCT_TYPE"), "COUNTERPARTY": t.get("COUNTERPARTY") or "",
                         "TRADE_CURRENCY": t.get("CURRENCY") or "USD"})   # the currency its PVs come in (VAR_GUIDE.md section 15.11)
        cps = sorted({r["COUNTERPARTY"] for r in rows} - {""})
        mv = sum(r["PV"] for r in rows)
        tags = sorted({x for t in ts for x in self._tags(t)})
        return {
            "POSITION_ID": pid, "BUSINESS_DATE": self.cob, "POSITION_RULE": d["POSITION_RULE"], "SECURITY_ID": d["SECURITY_ID"],
            "INSTRUMENT_ID": d["INSTRUMENT_ID"], "INSTRUMENT": instrument_name(t0), "POSITION_TYPE": "fungible" if len(ts) > 1 else "single-trade",
            "DIRECTION": "LONG" if qty > 0 else "SHORT" if qty < 0 else "FLAT", "QUANTITY": qty,
            "GROSS_QUANTITY": float(sum(abs(signed_qty(t)) for t in ts)), "TRADE_COUNT": len(ts),
            "LONG_TRADES": sum(1 for t in ts if signed_qty(t) > 0), "SHORT_TRADES": sum(1 for t in ts if signed_qty(t) < 0),
            "TRADE_IDS": [r["TRADE_ID"] for r in rows], "TRADES": rows,
            "LEGAL_ENTITY": self.le_of_desk.get(desk) or t0.get("LEGAL_ENTITY"), "DIVISION": DIVISIONS.get(desk, "DIV-MARKETS"), "DESK": desk,
            "TT_BOOK": book, "PORTFOLIO": t0.get("PORTFOLIO") or book, "STRATEGY": t0.get("STRATEGY") or "",
            "COUNTERPARTY": cps[0] if len(cps) == 1 and all(r["COUNTERPARTY"] for r in rows) else "", "PRODUCT_GROUP": group_of(t0),
            "PRODUCT_TYPE": t0.get("PRODUCT_TYPE"), "CURRENCY": t0.get("CURRENCY") or "USD", "COUNTERPARTIES": cps,
            "MARKET_VALUE": round(mv), "NOTIONAL": round(sum(abs(signed_qty(t)) for t in ts)), "TAGS": tags,
            "STATUS": "open" if qty else "flat", "SCENARIO_SET_ID": "HS-509", "VAR_SCOPE": "POS:" + pid}

    @staticmethod
    def _tags(t: dict) -> list[str]:
        tags = []
        if str(t.get("INTERNAL_EXTERNAL_CODE") or "").lower() == "internal":
            tags.append("internal")
        if F.is_option(t.get("PRODUCT_TYPE")):
            tags.append("option")
        return tags

    def position_vector(self, pos: dict, upto: int | None = None) -> list[int]:
        """The position's vector: the sum of its trades' (``upto`` scenario days, all with the business date's move when None)."""
        n = len(self.trade_vectors[pos["TRADE_IDS"][0]]) if upto is None else upto
        out = [0] * n
        for tid in pos["TRADE_IDS"]:
            v = self.trade_vectors[tid]
            for j in range(n):
                out[j] += v[j]
        return out
