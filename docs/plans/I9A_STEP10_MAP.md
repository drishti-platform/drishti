<!-- Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. Drishti. Proprietary: see LICENSE. -->
# i9a step 10: every `VarBook` use, what moves to the engine and what stays

2026-11-29. Lane F, first part (code only). Source: Drishti `i8/develop` 2a4d0d4245, worktree `drishti-lanes/i9a-step10`, branch
`i9a/step10`. Read with `grep -w VarBook` over every `src/main/java` (39 production classes, as `I9A_ANALYSIS.md` risk 1 says).
Paths: `BC` = `modules/banking/java/banking-compute/src/main/java/com/ash/drishti/banking/compute/var`, `BS` =
`modules/banking/java/banking-service/src/main/java/com/ash/drishti/banking/var`.

**The rule step 10 enforces (`BS` test `NoVarBookOutsideEngineTest`):** a production class names `VarBook` only when it is in the
allowed list below; the list only shrinks. i9a keeps the in-tree engine as the shipped default and the rollback (owner: "shipped defaults
stay in-tree"), so step 10 in i9a does **not** delete the in-tree engine: it takes the *figures* of the F2 readers to the engine when
`drishti.module.banking.var.route` is `engine`, takes one reader off the list (MR cube extras), and freezes the rest with a reason each.

**What "moves" means here.** A reader moves when, on `var.route=engine`, every VaR, ES, vector and capture figure it shows is the engine's
answer (`market-risk`: `scope-var` over the reader's rows, `what-if`), and the host only does the reader's own arithmetic on those
vectors (the lens, the pivot's Euler parts, the explain steps), as it does in-tree. The rows are mapped host ordinal → trade id → engine
ordinal (`EngineVectors`), ascending, so the engine sums in the order the host sums. A shape the engine cannot answer yet (the stress set,
a sharded date's remote rows without ids) is refused in words with `path=in-tree`, never answered half from each.

## A. Moves to the engine in i9a (lane F)

| Class | `VarBook` uses | What moves | What stays on the host, and why |
|---|---|---|---|
| `BS/MrCubeExtras` | 2 | headline figures (VaR, ES, k, esCount, limit use) from the lens's engine vector; what-if rows from the engine's `what-if` | nothing: the node limit and position count are read through `VarPivotLens` (**off the list**) |
| `BS/VarPivotProvider` | 5 | every cell's and total's 1-day vector (`var es comp_var comp_es incr_var limit_use pvar`, the right rail) | dimension codes, drill rows, the catalogue: the engine's `scope-positions` has no attribute columns yet (V5); stays listed |
| `BS/VarPivotLens` | 6 | the base vector, the batch of cell vectors, one cell's vector (`oneDay`, `vectors`, `vector`) | the node limit (`limitNode`), PV, sensitivities, provenance from the host book; stressed VaR per cell (`svar`): stress set, engine has no lens params until E1 |
| `BS/VarExplain` | 18 | the two dates' scope vectors and every churn, group and part vector (`Vectors` seam: one ask per set) | the trades told apart by id on two dates, the groupings by child node: the host's book of each date (no engine output lists two dates' churn) |
| `BS/VarOfficial` | 11 | the capture's node figures on the engine path (asked as `EngineVectors.SYSTEM`, every row): VaR, ES, limit use, sum of parts, diversification (engine headline), k, esCount, vector, hypothetical P&L, `varAt` (the engine's vector, same rank rule), components (engine contributions), worst scenarios (engine path) | the node walk and membership record (structure); the words (confidences, horizon, limit, provenance) from the host headline until lane B's one shaper, then from the engine headline alone; stressed VaR in-tree until E1 |
| `BS/VarFlightForm` | 0 | `var.scenarios` vector and its VaR/ES metadata from the engine | parts (`views.parts`): V5 |
| `BS/VarNumberExplainer` | 0 | the headline it explains (`VarEnginePath.headline`, lane B's one shaper) and the VaR scenario from the engine's vector | words |
| `BS/VarSyntheticHistory` | 0 | the synthetic records published to the separate kind `var-official-synthetic` (D1), bound to the engine only when `drishti.regulatory.synthetic-history` is true | the seed's node vectors (in-tree `scoped`): a demo-only feature, the records are the same either way |

| `BS/EngineVectors` (new) | 2 | the bridge every reader above uses: host ordinals → trade id → engine ordinals (ascending), `scope-var`, a whole node its aggregate; refuses in words a missing trade, a hidden row, another window, the stress set | names `VarBook` for the trade ids only: listed, goes with the in-tree engine |

## B. Stays in i9a, by D6 (named openly by the guard)

| Class | `VarBook` uses | Route | Reason |
|---|---|---|---|
| `BS/VarShards` | 12 | `/shards*` | cluster shards: the host's book is split across nodes; the engine has no shard protocol (D6) |
| `BS/VarShardBooks` | 16 | `/shards*` | same |
| `BS/VarShardController` | 5 | `/shards*`, `/partial(s)` | same |
| `BS/VarShardRows` | 5 | `/partial(s)` | same |
| `BC/ShardAssembly` | 15 | (shard assembly) | same |
| `BS/VarPlayground` | 5 | `/playground*` workbooks | D6: the playground workbooks stay in-tree |
| `BS/VarBasketCheck` | 3 | `/basket/sheet*` | D6 |

## C. Stays: the in-tree engine itself (the shipped default and the rollback)

These are the engine the `in-tree` path *is*. They leave the list only when the in-tree VaR engine is retired (after i9a's flip has
run a release; not before the owner's word).

| Class | Uses | What it is |
|---|---|---|
| `BC/VarBook` | 8 | the in-tree book (allowed: the type itself) |
| `BC/Cells`, `BC/CurrencyBook`, `BC/CurrencyTotals`, `BC/VarHotFile`, `BC/VarIntraday`, `BC/ScopeResolver` | 1, 6, 4, 9, 28, 5 | the in-tree engine's cells, currencies, hot file, intraday layer and resolver (`ScopeResolver.Book` is also what `EngineScopeBook` implements) |
| `BS/VarService` | 7 | opens dates, `scoped`, the cache of books |
| `BS/VarLoader`, `BS/VarIntake`, `BS/VarTier`, `BS/VarCurrencies`, `BS/VarDate`, `BS/VarPvStream` | 22, 26, 14, 8, 5, 2 | loads the book from the lake, tiers, currencies, PV stream windows |
| `BS/VarViews` | 27 | the in-tree answers of every `/risk/var` route (the `in-tree` path) |
| `BS/VarSelection`, `BS/VarAccess`, `BS/VarAttributeGroups`, `BS/VarPositions`, `BS/VarPartTotals` | 3, 4, 3, 5, 9 | the in-tree path's parts, sight, attribute groups, position rows and part totals |
| `BS/VarConfiguration` | 3 | the heap tier's cache size and the trade columns (`VarBook.TRADE_TEXTS`) |

## D. Stays in i9a, owned by another lane or recorded first

| Class | Uses | Owner | Reason / exact change for that lane |
|---|---|---|---|
| `BS/VarEnginePath` (lane S splits it) | 3 | S, B, H | the host bridge: `hostPositions` builds position parts from the host book (V5). Leaves the list with V5 (engine `scope-positions` attribute columns) |
| `BS/VarEngineParts` | 2 | H | same (V5) |
| `BS/VarCaptures` | 2 | H | user captures' membership digest from the host book; leaves with V5 |
| `BS/VarPivotCodes` | 10 | F (later) | the pivot's per-trade dimension codes: needs attribute columns from the engine (V5) |
| `BS/VarMatrix` | 3 | not lane F | `GET /matrix`: section 1.2 says "record first"; not wired in i9a |
| `BS/VarSystemBasketEdit` | 2 | not lane F | an admin edit of system baskets checks members on the date's book: words, no figure |

## E. Counts

39 classes at the start; after lane F part 1: **39** (MR cube extras off, the bridge `EngineVectors` on: the guard's `CEILING`).
Floor for i9a: 39 unless V5 lands (then `VarEnginePath`, `VarEngineParts`, `VarCaptures`, `VarPivotCodes`, `VarPivotProvider` can go: 34). The guard fails on a new name and on a listed class
that no longer names `VarBook` (so the list is shrunk in the same commit).

## F. For lanes B and H (exact changes, not made here)

1. **H, `VarEngineHistory` (from `VarEnginePath` 832-1023):** the two refusals on `synthetic` records (`statistics` at
   `rec.get("synthetic")`, `backtest` at the same test) go when `drishti.regulatory.synthetic-history` is true: the engine then reads
   `var-official-synthetic` as a second kind of `var-history` (bound by `config/engines/market-risk.yaml`, see below), so the store and
   the engine agree on the count. Keep the refusal when the setting is false (a store holding synthetic rows the engine is not bound to).
2. **H, `VarEnginePath.history` V11 (line 733):** publish of other currencies is not in this lane's first part; the refusal stays.
3. **B, `VarEngineHeadline`:** `VarNumberExplainer` and `MrCubeExtras` read `k`, `esCount`, `scenarios`, `provenance`, `label`, `kind`,
   `businessDate` from `VarEnginePath.headline`; T9's explain case is green only once B's shaper returns the i7n key set.
4. **Engine (drishti-risk, E1):** `var-history` bound to a list of two kinds (`InputBinder`), contract `risk/var-official` 1.7 optional
   `SYNTHETIC`; until then the binding line for the demo is ignored by an engine that reads the first kind only.

## G. Lane F part 1, as committed (`i9a/step10`)

1. `8b0e801530` D1: kind `var-official-synthetic` (contract VOFS 1.0, `SYNTHETIC` true; lake table, pack, module, needs, policy);
   `VarSyntheticHistory` publishes each seeded date there (`VarOfficial.publishSynthetic`, `VarPublisher.publishSynthetic`); the
   `var-history` binding line is `${drishti.regulatory.history-kinds.${drishti.regulatory.synthetic-history:false}:var-official}`
   (`engines/var.yaml` holds the two texts); `ProductionProfile` refuses `drishti.regulatory.synthetic-history`.
2. `11951178c2` F2: `EngineVectors`; pivot (`VarPivotLens.oneDay/vectors/vector/measures`), MR cube extras (headline, what-if via the
   engine's `what-if`), Flight (`var.scenarios`, `var.parts`), `VarExplain` (`Sums` seam), `VarNumberExplainer`, `VarOfficial` capture.
3. `aaaf28fd9a` guard `NoVarBookOutsideEngineTest`. 4. `4844834e61` T5 `SyntheticHistoryOnEngineTest`, T9 `F2ReadersOnEngineTest`.

Generated files to refresh in the build (Python, needs the built jar): `drishti.py contract docs` (the VOFS page) and the configuration
document (the two `drishti.regulatory.history-kinds.*` keys).
