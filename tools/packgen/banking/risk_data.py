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

"""Counterparty, collateral, exposure, capital, market-risk and organisation kinds for the risk pack taxonomy."""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "common"))
from kindspec import Kind, Panel as P  # noqa: E402

CP, COL, EXP, MR, ORG = "Counterparty and legal", "Collateral and margin", "Exposure and capital", "Market risk", "Organisation"
TRADE_COLS = [("Trade", "@.tradeId", None, None, False), ("Product", "@.product", None, None, False), ("Notional", "@.notional", "compact", None, False),
              ("Maturity", "@.maturity", "date", None, False), ("MTM", "@.mtm", "signed0", "sign", True)]
# The Pivot tab of a trade list (a netting set's, a book's, a clearing account's): the fields a trader slices by, opening on
# notional by product and remaining maturity, or MTM by product and currency
TRADE_FIELDS = ["product", "assetClass", "currency", "book", "maturityBucket", {"field": "maturity", "label": "Maturity date"},
                {"field": "notional", "fmt": "compact"}, {"field": "mtm", "label": "MTM (USD)", "fmt": "signed0"}, "tradeId"]
NOTIONAL_BY_MATURITY = {"fields": TRADE_FIELDS, "rows": ["product"], "columns": ["maturityBucket"],
                        "values": [{"field": "notional", "agg": "sum"}], "filters": ["currency", "assetClass"]}
MTM_BY_CURRENCY = {"fields": TRADE_FIELDS, "rows": ["product"], "columns": ["currency"], "values": [{"field": "mtm", "agg": "sum"}],
                   "filters": ["assetClass", "maturityBucket"], "heat": True}
# A netting set's totals derived from its trade valuations ($src: the nset-mtm page, DATA_ARCHITECTURE.md section 12) beside the stored
# figures ($: the netting-set record) with their difference, and the checks of section 8.3 over the record's own figures (Q3)
NSET_COMPUTED = [
    ("Net MTM (computed)", "$src.NET_MTM", "signed0", "sign", False), ("Net MTM (stored)", "$.NET_MTM", "signed0", None, False),
    ("Net MTM difference", "$src.NET_MTM - $.NET_MTM", "signed0", "sign", False),
    ("Trades (computed: live)", "$src.TRADE_COUNT", "amount0", None, False), ("Trades (stored)", "$.TRADE_COUNT", "amount0", None, False),
    ("Gross positive MTM", "$src.GROSS_POSITIVE_MTM", "signed0", None, False), ("Gross negative MTM", "$src.GROSS_NEGATIVE_MTM", "signed0", None, False),
    ("Netting benefit", "$src.NETTING_BENEFIT", "compact", None, False), ("Net-to-gross ratio", "$src.NET_TO_GROSS", "pct0", None, False),
    ("Current exposure, uncollateralised", "$src.CE_UNCOLLATERALISED", "compact", None, False),
    ("Members' MTM (check)", "sum($.TRADES, 'MTM')", "signed0", None, False),
    ("Current exposure from the stored figures (check)", "max($.NET_MTM - $.COLLATERAL, 0)", "compact", None, False),
    ("Past maturity, not matured (data quality)", "$src.PAST_MATURITY_COUNT", "amount0", None, False),
    ("Sum currency", "$src.CURRENCY_NOTE", None, None, False)]
# A counterparty's totals derived from the trade valuations ($src: the cpty-mtm page) beside the stored NET_MTM
CPTY_COMPUTED = [
    ("Net MTM (computed)", "$src.NET_MTM", "signed0", "sign", False), ("Net MTM (stored)", "$.NET_MTM", "signed0", None, False),
    ("Net MTM difference", "$src.NET_MTM - $.NET_MTM", "signed0", "sign", False),
    ("Trades (computed: live)", "$src.TRADE_COUNT", "amount0", None, False), ("Netting sets", "$src.NETTING_SET_COUNT", "amount0", None, False),
    ("Gross positive MTM", "$src.GROSS_POSITIVE_MTM", "signed0", None, False), ("Gross negative MTM", "$src.GROSS_NEGATIVE_MTM", "signed0", None, False),
    ("Current exposure, uncollateralised (per set, then added)", "$src.CE_UNCOLLATERALISED", "compact", None, False),
    ("Past maturity, not matured (data quality)", "$src.PAST_MATURITY_COUNT", "amount0", None, False),
    ("Sum currency", "$src.CURRENCY_NOTE", None, None, False)]
_CPTY_SRC = {"source": {"kind": "cpty-mtm", "id": "$.COUNTERPARTY_ID"}}

KINDS = [
    Kind("counterparty", "CPTY", "CP-", "Counterparty", CP, "A legal entity the bank trades with: identifiers (LEI, UEN), rating, sector, country of risk and parent group.", "counterpartyId",
         [("Name", "$.name", None, None, False), ("LEI", "$.lei", None, None, False), ("Rating", "$.rating", None, None, True), ("Sector", "$.sector", None, None, False), ("Country of risk", "$.COUNTRY_OF_RISK", None, None, False), ("UEN", "$.UEN", None, None, False), ("Type", "$.type", None, None, False), ("Net MTM", "$.netMtm", "signed0", "sign", False), ("PFE 95 peak (engine)", "$.exposureEngine.peakPfe", "compact", None, False)],
         [P("table", "nettingSets", "Netting sets", "$.nettingSets", [("Netting set", "@.id", None, None, False), ("Agreement", "@.agreement", None, None, False), ("Trades", "@.trades", "amount0", None, True), ("Net MTM", "@.netMtm", "signed0", "sign", True)], key="F2"),
          # the KYC fields one by one, each in its own format (the one-year probability of default as a percentage, the review a date)
          P("kv", "kyc", "KYC and classification", None, [("Status", "$.kyc.status", None, "status", False), ("Risk rating", "$.kyc.riskRating", None, None, False),
                                                          ("Last review", "$.kyc.lastReview", "date", None, False), ("EMIR classification", "$.kyc.emirClassification", None, None, False),
                                                          ("PD (1 year)", "$.kyc.pd1y", "pct2", None, False)], area="right"),
          P("graph", "hierarchy", "Group hierarchy (agreements and netting sets)", key="F3", code="HIER",
            opts={"nodes": "$.hierarchy.nodes", "edges": "$.hierarchy.edges", "label": "label", "group": "type", "layout": "tree"}),
          # the counterparty's totals derived from the trade valuations (cpty-mtm, DATA_ARCHITECTURE.md section 12, Q2), beside the stored
          P("kv", "computed", "Computed from the trade valuations, beside the stored figures", None, CPTY_COMPUTED, key="F4", code="CMP",
            area="right", opts=dict(_CPTY_SRC)),
          P("table", "computedSets", "Netting sets (computed from the trade valuations)", "$src.NETTING_SETS",
            [("Netting set", "@.label", None, None, False), ("Trades", "@.count", "amount0", None, True), ("Net MTM", "@.value", "signed0", "sign", True)],
            opts=dict(_CPTY_SRC))],
         links={"group": ("counterparty-group", "Group"), "creditLimit": ("credit-limit", "Credit limit"), "creditCurve": ("credit-curve", "Credit curve")}, badge="$.rating"),
    Kind("counterparty-group", "GRP", "GRP-", "Counterparty group", CP, "Economic group of related counterparties (obligor group).", "groupId",
         [("Name", "$.name", None, None, False), ("Members", "size($.members)", None, None, False), ("Group limit", "$.limit", "compact", None, False), ("Utilisation", "$.utilisation", "pct0", None, True)],
         [P("table", "members", "Members", "$.members", [("Counterparty", "@.id", None, None, False), ("Name", "@.name", None, None, False), ("Rating", "@.rating", None, None, False)], key="F2")]),
    Kind("issuer", "ISS", "ISS-", "Issuer", CP, "Issuer of bonds and reference entity for CDS.", "issuerId",
         [("Name", "$.name", None, None, False), ("Rating", "$.rating", None, None, True), ("Sector", "$.sector", None, None, False), ("Country", "$.country", None, None, False)],
         [P("table", "bonds", "Bonds outstanding", "$.bonds", [("ISIN", "@.isin", None, None, False), ("Coupon", "@.coupon", "pct2", None, False), ("Maturity", "@.maturity", "date", None, False)], key="F2")],
         links={"creditCurve": ("credit-curve", "Credit curve"), "equity": ("equity", "Equity")}, badge="$.rating"),
    Kind("legal-entity", "LE", "LE-", "Bank legal entity", ORG, "The bank's own booking entity.", "entityId",
         [("Name", "$.name", None, None, False), ("LEI", "$.lei", None, None, False), ("Jurisdiction", "$.jurisdiction", None, None, False), ("Regulator", "$.regulator", None, None, False),
          ("VaR 99% 1D (engine)", "$.varEngine.var", "compact", None, True)],
         [P("table", "desks", "Desks", "$.desks", [("Desk", "@.id", None, None, False), ("Name", "@.name", None, None, False)], key="F2"),
          # the books' VaR is the VaR engine's (BOOK:<id>), added under VAR_ENGINE as the page opens; the record stores none (2.9.2)
          P("scatter", "riskReturn", "Risk and return (books: VaR against today's P&L, USD)", "$.varEngine.books", x="var", y="pnl", label="book", fmt="signed0", key="F3",
            code="RR", opts={"size": "trades", "group": "desk", "xFmt": "compact", "xLabel": "VaR 99% 1D (USD)", "yLabel": "P&L 1D (USD)"})]),
    Kind("agreement", "AGR", "AGR-", "Master agreement", CP, "ISDA, GMRA or GMSLA master agreement with its key elections.", "agreementId",
         [("Type", "$.type", None, None, False), ("Counterparty", "$.counterpartyName", None, None, False), ("Governing law", "$.governingLaw", None, None, False), ("Signed", "$.signed", "date", None, False), ("Close-out netting", "$.closeOutNetting", None, None, True)],
         [P("kv", "elections", "Elections", "$.elections", key="F2")], links={"counterparty": ("counterparty", "Counterparty"), "csas": ("csa", "CSA")}),
    Kind("csa", "CSA", "CSA-", "Credit support annex", COL, "Collateral terms: thresholds, minimum transfer, eligible collateral and haircuts.", "csaId",
         [("Margin", "$.marginType", None, None, False), ("Threshold (us)", "$.thresholdUs", "compact", None, False), ("Threshold (them)", "$.thresholdThem", "compact", None, False), ("MTA", "$.mta", "compact", None, False), ("IA", "$.independentAmount", "compact", None, False), ("Currency", "$.csaCurrency", None, None, False), ("Frequency", "$.frequency", None, None, False), ("MPoR (business days)", "$.mporDays", "amount0", None, True), ("Legal entity", "$.legalEntity", None, None, False)],
         [P("table", "eligible", "Eligible collateral and haircuts", "$.eligible", [("Asset", "@.asset", None, None, False), ("Haircut", "@.haircut", "pct2", None, False)], key="F2")],
         links={"agreement": ("agreement", "Agreement"), "counterparty": ("counterparty", "Counterparty"), "collateralBalances": ("collateral-balance", "Collateral"),
                "nettingSets": ("netting-set", "Netting set")}, badge="'threshold ' + fmt($.thresholdThem, 'compact')"),
    Kind("netting-set", "NSET", "NS-", "Netting set", EXP, "Trades that net on close-out under one agreement and CSA, with exposure and collateral.", "nettingSetId",
         [("Trades", "$.tradeCount", None, None, False), ("Net MTM", "$.netMtm", "signed0", "sign", False), ("Collateral (+ held, − posted)", "$.collateral", "signed0", None, False), ("EPE (engine)", "$.exposureEngine.epe", "compact", None, False), ("PFE 95 peak (engine)", "$.exposureEngine.peakPfe", "compact", None, True), ("Limit", "$.limit", "compact", None, False), ("CVA", "$.cva", "signed0", "sign", False)],
         # the exposure engine's profile, computed as the page opens (EXPOSURE_ENGINE, EXPOSURE_GUIDE.md section 22): never stored on the set
         [P("area", "exposure", "Exposure profile (computed from the paths, USD)", "$.exposureEngine.profile", x="tenor", series=[("Expected exposure", "ee", "link"), ("PFE 95", "pfe", "accent"), ("PFE 99", "pfe99", "neg")], limit="$.limit", key="F2", code="EXP"),
          P("kv", "exposureEngine", "How the exposure was computed", None, [("Status", "$.exposureEngine.status", None, "status", False), ("Business date", "$.exposureEngine.businessDate", "date", None, False), ("Run", "$.exposureEngine.runId", None, None, False), ("Paths", "$.exposureEngine.paths", "amount0", None, False), ("Current exposure", "$.exposureEngine.ce", "compact", None, False), ("EEPE", "$.exposureEngine.eepe", "compact", None, False), ("Peak PFE date", "$.exposureEngine.peakPfeDate", "date", None, False), ("Note", "$.exposureEngine.note", None, None, False)], area="right"),
          P("table", "trades", "Member trades", "$.trades", TRADE_COLS[:1] + [("Status", "@.status", None, "status", False)] + TRADE_COLS[1:], key="F3", code="TRD", pivot=NOTIONAL_BY_MATURITY),
          P("hbar", "byAsset", "Net MTM by asset class", "$.byAsset", label="asset", value="mtm", fmt="signed0", tone="sign", area="right"),
          # the totals derived from the trade valuations (derived kind nset-mtm, DATA_ARCHITECTURE.md section 12, Q1), beside the stored
          # figures with their difference until the stored ones retire (section 9.3, stage 1), and the identity checks of section 8.3 (Q3)
          P("kv", "computed", "Computed from the trade valuations, beside the stored figures", None, NSET_COMPUTED, key="F4", code="CMP",
            opts={"source": {"kind": "nset-mtm", "id": "$.NETTING_SET_ID"}}),
          P("hbar", "byProductGroup", "Net MTM by product group (computed)", "$src.BY_PRODUCT_GROUP", label="label", value="value", fmt="signed0",
            tone="sign", area="right", opts={"source": {"kind": "nset-mtm", "id": "$.NETTING_SET_ID"}}),
          P("table", "pastMaturity", "Live-status trades past their maturity date (data quality: in no total)", "$src.PAST_MATURITY",
            [("Trade", "@.TRADE_ID", None, None, False), ("Status", "@.TRADE_STATUS", None, "status", False), ("Product", "@.PRODUCT_TYPE", None, None, False),
             ("Maturity", "@.MATURITY_DATE", "date", None, False), ("MTM", "@.MTM", "signed0", "sign", True)],
            opts={"source": {"kind": "nset-mtm", "id": "$.NETTING_SET_ID"}})],
         links={"counterparty": ("counterparty", "Counterparty"), "agreement": ("agreement", "Agreement"), "csa": ("csa", "CSA"), "creditLimit": ("credit-limit", "Credit limit"),
                "cvaResult": ("cva", "CVA"), "saccr": ("sa-ccr", "SA-CCR"), "simm": ("simm", "SIMM"), "collateralBalance": ("collateral-balance", "Collateral")},
         badge="'net ' + fmt($.netMtm, 'compact')", live={"netMtm": 25000}),
    Kind("collateral-balance", "COLL", "COLL-", "Collateral balance", COL, "Collateral held and posted under a CSA, by asset, after haircuts.", "balanceId",
         [("Held (we hold)", "$.held", "compact", None, False), ("Posted (we posted)", "$.posted", "compact", None, False), ("Net (held − posted)", "$.net", "signed0", "sign", True), ("As of", "$.asOf", "date", None, False)],
         [P("table", "positions", "Positions", "$.positions", [("Asset", "@.asset", None, None, False), ("Direction", "@.direction", None, None, False), ("Market value", "@.marketValue", "amount0", None, True), ("Haircut", "@.haircut", "pct2", None, False), ("Collateral value", "@.value", "amount0", None, True)], key="F2",
           pivot={"rows": ["direction"], "values": [{"field": "marketValue", "agg": "sum"}, {"field": "value", "agg": "sum"}], "filters": ["asset"]}),
          # the collateral after haircut from the positions (DATA_ARCHITECTURE.md section 12, Q3): equal to Held and Posted since F3
          P("kv", "checks", "Checks: collateral after haircut, from the positions", None,
            [("Held after haircut (check)", "sum($.POSITIONS[?@.DIRECTION == 'Held'], 'VALUE')", "amount0", None, False),
             ("Posted after haircut (check)", "sum($.POSITIONS[?@.DIRECTION == 'Posted'], 'VALUE')", "amount0", None, False),
             ("Net after haircut (check)", "sum($.POSITIONS[?@.DIRECTION == 'Held'], 'VALUE') - sum($.POSITIONS[?@.DIRECTION == 'Posted'], 'VALUE')", "signed0", "sign", False),
             ("Haircut taken", "sum($.POSITIONS, 'MARKET_VALUE') - sum($.POSITIONS, 'VALUE')", "amount0", None, False)], area="right")],
         links={"csa": ("csa", "CSA"), "nettingSet": ("netting-set", "Netting set")}),
    Kind("margin-call", "MC", "MC-", "Margin call", COL, "A variation or initial margin call and its settlement status.", "callId",
         [("Date", "$.callDate", "date", None, False), ("Type", "$.marginType", None, None, False), ("Direction", "$.direction", None, None, False), ("Amount", "$.amount", "amount0", None, True), ("Status", "$.status", None, "status", False), ("Dispute", "$.disputeAmount", "amount0", None, False)],
         [P("ladder", "events", "Workflow", "$.events", [("Time", "@.at", None, None, False), ("Event", "@.event", None, None, False), ("By", "@.by", None, None, False)], key="F2")],
         links={"nettingSet": ("netting-set", "Netting set"), "csa": ("csa", "CSA")}),
    Kind("credit-limit", "LIM", "LIM-", "Credit limit", EXP, "PFE limit by tenor bucket for a counterparty, with utilisation.", "limitId",
         [("Counterparty", "$.counterpartyName", None, None, False), ("Measure", "$.measure", None, None, False), ("Limit", "$.limit", "compact", None, False), ("Used", "$.used", "compact", None, False), ("Utilisation", "$.utilisation", "pct0", None, True), ("Status", "$.status", None, "status", False)],
         [P("table", "buckets", "By tenor bucket", "$.buckets", [("Bucket", "@.bucket", None, None, False), ("Limit", "@.limit", "compact", None, False), ("Used", "@.used", "compact", None, False), ("Utilisation", "@.utilisation", "pct0", None, False)], key="F2"),
          P("hbar", "util", "Utilisation", "$.buckets", label="bucket", value="utilisation", fmt="pct0", area="right"),
          # headroom and the utilisation identity from the record's own figures (DATA_ARCHITECTURE.md section 12, Q3)
          P("kv", "checks", "Checks: headroom and utilisation", None,
            [("Headroom", "$.LIMIT - $.USED", "compact", "sign", False),
             ("Utilisation (check: used / limit)", "$.LIMIT > 0 ? $.USED / $.LIMIT : null", "pct0", None, False),
             ("Utilisation difference", "$.LIMIT > 0 ? $.USED / $.LIMIT - $.UTILISATION : null", "pct2", None, False)], area="right")],
         links={"counterparty": ("counterparty", "Counterparty")}, badge="fmt($.utilisation, 'pct0') + ' used'"),
    Kind("cva", "CVA", "CVA-", "CVA / XVA", EXP, "Credit, debit and funding valuation adjustments with sensitivities.", "resultId",
         [("CVA", "$.cva", "signed0", "sign", True), ("DVA", "$.dva", "signed0", "sign", False), ("FVA", "$.fva", "signed0", "sign", False), ("KVA", "$.kva", "signed0", "sign", False), ("CS01 (cpty)", "$.cs01", "signed0", "sign", False)],
         [P("hbar", "components", "Adjustments", "$.components", label="name", value="amount", fmt="signed0", tone="sign", key="F2"),
          P("table", "sens", "Sensitivities", "$.sensitivities", [("Risk factor", "@.factor", None, None, False), ("Bump", "@.bump", None, None, False), ("Δ CVA", "@.delta", "signed0", "sign", False)])],
         links={"nettingSet": ("netting-set", "Netting set"), "creditCurve": ("credit-curve", "Counterparty curve")}),
    Kind("sa-ccr", "SACCR", "SACCR-", "SA-CCR exposure", EXP, "Regulatory EAD: replacement cost, PFE add-ons by asset class, multiplier.", "calcId",
         [("RC", "$.replacementCost", "compact", None, False), ("Add-on", "$.addOn", "compact", None, False), ("Multiplier", "$.multiplier", "df4", None, False), ("EAD", "$.ead", "compact", None, True), ("RWA", "$.rwa", "compact", None, False)],
         [P("hbar", "addons", "Add-on by asset class", "$.addOns", label="assetClass", value="addOn", fmt="compact", key="F2"),
          P("table", "hedging", "Hedging sets", "$.hedgingSets", [("Asset class", "@.assetClass", None, None, False), ("Hedging set", "@.hedgingSet", None, None, False), ("Effective notional", "@.effectiveNotional", "compact", None, False), ("SF", "@.sf", "pct2", None, False)]),
          # the EAD identity of CRE52 over the record's own figures (DATA_ARCHITECTURE.md section 12, Q3)
          P("kv", "checks", "Checks: the EAD identity", None,
            [("EAD (check: alpha × (RC + multiplier × add-on))", "$.ALPHA * ($.REPLACEMENT_COST + $.MULTIPLIER * $.ADD_ON)", "compact", None, False),
             ("EAD difference", "$.ALPHA * ($.REPLACEMENT_COST + $.MULTIPLIER * $.ADD_ON) - $.EAD", "signed0", "sign", False),
             ("Add-on (check: sum by asset class)", "sum($.ADD_ONS, 'ADD_ON')", "compact", None, False)], area="right")],
         links={"nettingSet": ("netting-set", "Netting set")}),
    Kind("simm", "SIMM", "SIMM-", "ISDA SIMM initial margin", COL, "Initial margin by risk class and product class.", "calcId",
         [("Total IM", "$.total", "compact", None, True), ("Posted", "$.posted", "compact", None, False), ("Received", "$.received", "compact", None, False), ("Version", "$.version", None, None, False)],
         [P("hbar", "classes", "IM by risk class", "$.riskClasses", label="riskClass", value="im", fmt="compact", key="F2")], links={"nettingSet": ("netting-set", "Netting set")}),
    Kind("stress-scenario", "SCN", "SCN-", "Stress scenario", MR, "A named historical or hypothetical shock set.", "scenarioId",
         [("Name", "$.name", None, None, False), ("Type", "$.type", None, None, False), ("Severity", "$.severity", None, None, True)],
         [P("table", "shocks", "Shocks", "$.shocks", [("Risk factor", "@.factor", None, None, False), ("Shock", "@.shock", None, None, False)], key="F2"),
          # the bank's P&L under the scenario: the desks' stress results added (derived kind stress-scenario-pnl, DATA_ARCHITECTURE.md section 12
          # section 8.2, Q4), each desk's limit use and breach against its positive limit
          P("kv", "bank", "Bank P&L under this scenario (the desks' results added)", None,
            [("P&L (all desks)", "$src.PNL", "signed0", "sign", False), ("Desks", "$src.DESK_COUNT", "amount0", None, False),
             ("Worst desk P&L", "$src.WORST_DESK_PNL", "signed0", "sign", False), ("Desks in breach", "$src.BREACHES", "amount0", None, False),
             ("Worst limit use", "$src.WORST_LIMIT_USE", "pct0", None, False)], key="F3", code="BANK", area="right",
            opts={"source": {"kind": "stress-scenario-pnl", "id": "$.SCENARIO_ID"}}),
          P("table", "desks", "Desks under this scenario", "$src.DESKS",
            [("Result", "@.RESULT_ID", None, None, False), ("Desk", "@.DESK", None, None, False), ("P&L", "@.PNL", "signed0", "sign", True),
             ("Limit", "@.LIMIT", "compact", None, False), ("Limit use", "@.LIMIT_USE", "pct0", None, False), ("Status", "@.STATUS", None, "status", False)],
            opts={"source": {"kind": "stress-scenario-pnl", "id": "$.SCENARIO_ID"}})]),
    Kind("stress-result", "STR", "STR-", "Stress result", MR, "P&L of a desk under a scenario, by book.", "resultId",
         [("Scenario", "$.scenarioName", None, None, False), ("P&L", "$.pnl", "signed0", "sign", True), ("Limit", "$.limit", "compact", None, False)],
         [P("hbar", "books", "P&L by book", "$.byBook", label="book", value="pnl", fmt="signed0", tone="sign", key="F2"),
          # the limit's use and breach (a positive limit, F5) and the books' sum (DATA_ARCHITECTURE.md section 12, Q3)
          P("kv", "checks", "Limit use and checks", None,
            [("Limit use (loss / limit)", "$.LIMIT > 0 ? max(-$.PNL, 0) / $.LIMIT : null", "pct0", None, False),
             ("Limit status", "$.LIMIT > 0 ? (max(-$.PNL, 0) / $.LIMIT > 1 ? 'BREACH' : 'OK') : null", None, "status", False),
             ("Headroom", "$.LIMIT > 0 ? $.LIMIT - max(-$.PNL, 0) : null", "compact", "sign", False),
             ("P&L by book (check: sum)", "sum($.BY_BOOK, 'PNL')", "signed0", None, False)], area="right")],
         links={"scenario": ("stress-scenario", "Scenario"), "desk": ("desk", "Desk")}),
    Kind("frtb-sensitivity", "FRTB", "FRTB-", "FRTB sensitivities", MR, "Delta, vega and curvature by risk class and bucket (SBM).", "resultId",
         [("Book", "$.book", None, None, False), ("Delta charge", "$.deltaCharge", "compact", None, False), ("Vega charge", "$.vegaCharge", "compact", None, False), ("Curvature", "$.curvatureCharge", "compact", None, False), ("SBM total", "$.total", "compact", None, True)],
         [P("table", "buckets", "Sensitivities", "$.sensitivities", [("Risk class", "@.riskClass", None, None, False), ("Bucket", "@.bucket", None, None, False), ("Measure", "@.measure", None, None, False), ("Value", "@.value", "signed0", "sign", False)], key="F2"),
          P("hbar", "classes", "Charge by risk class", "$.byClass", label="riskClass", value="charge", fmt="compact", area="right")],
         links={"book": ("book", "Book")}),
    Kind("pnl-explain", "PNL", "PNL-", "P&L explain", MR, "Daily P&L attributed to risk factors, new trades and residual.", "resultId",
         [("Date", "$.date", "date", None, False), ("Actual", "$.actual", "signed0", "sign", True), ("Explained", "$.explained", "signed0", "sign", False), ("Unexplained", "$.unexplained", "signed0", "sign", False)],
         [P("hbar", "attribution", "Attribution", "$.attribution", label="factor", value="pnl", fmt="signed0", tone="sign", key="F2"),
          P("waterfall", "explain", "P&L waterfall (risk factors to actual, USD)", "$.explainSteps", label="step", value="pnl", fmt="signed0", key="F3",
            code="PNLX", opts={"sum": "Actual", "unit": "USD"})], links={"book": ("book", "Book")}),
    Kind("book", "BOOK", "BOOK-", "Book", ORG, "A trading book: owner desk, trades and risk.", "bookId",
         [("Name", "$.name", None, None, False), ("Desk", "$.deskName", None, None, False), ("Trades", "$.tradeCount", None, None, False), ("MTM", "$.mtm", "signed0", "sign", True), ("DV01", "$.dv01", "signed0", "sign", False)],
         [P("table", "trades", "Largest trades", "$.topTrades", TRADE_COLS, key="F2", pivot=MTM_BY_CURRENCY)], links={"desk": ("desk", "Desk")}),
    Kind("desk", "DESK", "DESK-", "Desk", ORG, "A trading desk: books, limits and risk results.", "deskId",
         [("Name", "$.name", None, None, False), ("Head", "$.head", None, None, False), ("Books", "size($.books)", None, None, False), ("VaR 99% 1D (engine)", "$.varEngine.var", "compact", None, True), ("MTM", "$.mtm", "signed0", "sign", False)],
         [P("table", "books", "Books", "$.books", [("Book", "@.id", None, None, False), ("Trades", "@.trades", "amount0", None, True), ("MTM", "@.mtm", "signed0", "sign", True)], key="F2"),
          P("pivot", "mtmGrid", "MTM grid (by book and currency, USD)", "$.positions", fmt="compact", tone="sign", key="F3", code="PIV",
            opts={"by": "@.book", "across": "@.currency", "value": "sum(@.mtm)", "heat": True}),  # Rachana paths, the engine aggregates
          P("pivot", "tradeCount", "Trades by book and product family", "$.positions",
            opts={"by": "book", "across": "family", "agg": "count"}),
          P("table", "positions", "Trades by book", "$.positions",
            [("Trade", "@.tradeId", None, None, False), ("Book", "@.book", None, None, False), ("Currency", "@.currency", None, None, False),
             ("Family", "@.family", None, None, False), ("MTM", "@.mtm", "signed0", "sign", True)], key="F4", code="TRD",
            pivot={"rows": ["book"], "columns": ["currency"], "values": [{"field": "mtm", "agg": "sum"}], "filters": ["family"], "heat": True})],
         links={"legalEntity": ("legal-entity", "Legal entity")}),
    Kind("trader", "TRDR", "TRDR-", "Trader", ORG, "A trader and their books.", "traderId",
         [("Name", "$.name", None, None, False), ("Desk", "$.deskName", None, None, False), ("Trades", "$.tradeCount", None, None, True)],
         [P("table", "books", "Books", "$.books", [("Book", "@.id", None, None, False)], key="F2")], links={"desk": ("desk", "Desk")}),
    Kind("ccp", "CCP", "CCP-", "Central counterparty", CP, "A clearing house with its default fund and margin model.", "ccpId",
         [("Name", "$.name", None, None, False), ("Default fund", "$.defaultFund", "compact", None, False), ("IM posted", "$.imPosted", "compact", None, True), ("Model", "$.marginModel", None, None, False)],
         [P("table", "accounts", "Clearing accounts", "$.accounts", [("Account", "@.id", None, None, False), ("IM", "@.im", "compact", None, True)], key="F2")]),
    Kind("clearing-account", "CLR", "CLR-", "Clearing account", COL, "An account at a CCP holding cleared trades and margin.", "accountId",
         [("CCP", "$.ccpName", None, None, False), ("IM", "$.im", "compact", None, True), ("VM today", "$.vmToday", "signed0", "sign", False), ("Excess", "$.excess", "compact", None, False)],
         [P("table", "trades", "Cleared trades", "$.trades", TRADE_COLS, key="F2", pivot=NOTIONAL_BY_MATURITY)], links={"ccp": ("ccp", "CCP")},
         badge="'IM ' + fmt($.im, 'compact')"),
    # a trade's valuation is the risk engine's, not the booking system's: the trade (TRD) carries the booking, this its value
    Kind("trade-valuation", "TVAL", "TVAL-", "Trade valuation", MR,
         "A trade's valuation from the risk engine, for every source system: MTM, one-day P&L and DV01, with what it values (source system, "
         "portfolio, desk, product).", "VALUATION_ID",
         [("Trade", "link($.TRADE_ID, 'trade')", None, None, False), ("Source", "$.SOURCE_SYSTEM", None, None, False),
          ("MTM", "$.MTM", "signed0", "sign", True), ("P&L 1D", "$.PNL_1D", "signed0", "sign", False), ("DV01", "$.DV01", "signed0", "sign", False),
          ("Notional", "$.NOTIONAL", "compact", None, False), ("Valued", "$.VALUATION_DATE", "date", None, False)],
         [P("kv", "valuation", "Valuation", None, [("Trade", "link($.TRADE_ID, 'trade')", None, None, False), ("Source system", "$.SOURCE_SYSTEM", None, None, False),
                                                    ("Product", "$.PRODUCT_TYPE", None, None, False), ("Group", "$.PRODUCT_GROUP", None, None, False),
                                                    ("Portfolio", "link($.PORTFOLIO, 'book')", None, None, False), ("Desk", "link($.DESK, 'desk')", None, None, False),
                                                    ("Counterparty", "link($.COUNTERPARTY, 'counterparty')", None, None, False),
                                                    ("Currency", "$.CURRENCY", None, None, False), ("Notional", "$.NOTIONAL", "amount0", None, False),
                                                    ("MTM (USD)", "$.MTM", "signed0", "sign", False), ("P&L 1D (USD)", "$.PNL_1D", "signed0", "sign", False),
                                                    ("DV01 (USD)", "$.DV01", "signed0", "sign", False), ("Status", "$.TRADE_STATUS", None, "status", False),
                                                    ("Maturity", "$.MATURITY_DATE", "date", None, False)], key="F2")],
         links={"TRADE_ID": ("trade", "Trade"), "DESK": ("desk", "Desk"), "NETTING_SET": ("netting-set", "Netting set")}, live={"MTM": 2500.0}),
]
