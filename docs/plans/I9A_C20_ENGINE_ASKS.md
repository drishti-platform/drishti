# i9a C20: engine asks left by the refusal-sentence sweep

The five refusal sentences that still say "ask it in-tree (path=in-tree)" (NoInTreeRefusalLiteralTest.MAX_LEFT = 5). Each closes when
the engine offers what is written here; then delete the sentence and lower MAX_LEFT.

| # | Host site | Shape refused | Engine addition (market-risk) |
|---|---|---|---|
| 1 | VarEngineHeadline.path | P&L path of an expression or a list (its parts are terms or positions) | `scope-path` takes `parts` (row sets, each ended by -1) and `part-nodes` as `scope-contributions` does, and answers the part that lost most per scenario (FROM columns) over those parts |
| 2 | VarEngineHeadline.hostPositions | the parts of a position or a trade (the parts are trades) | `scope-contributions` `part-by` gains `trade` (each trade of the rows a part), with the same columns as `position` |
| 3 | VarEngineHeadline.hostPositions | more positions than max-parts | `scope-contributions` `top` with `part-by position`: the largest N parts are rows while the TOTAL VAR/ES stay over every part (the host now asks every one, uncut, and cuts itself) |
| 4 | VarEngineHistory.history | official records stored in a currency other than USD | `var-history` and `official-history` take `currency` and answer the published records converted as the host's store converts them (or publish the records per currency) |
| 5 | VarEngineHistory.statistics | the regulatory options differ (average days, stressed weeks) | `official-statistics` takes `average-days` and `stress-weeks` as params (today only settings); echo them in AVERAGE_N_DAYS / STRESS_WEEKS |

Closed on the host without an engine change: stressed lens (scope-var `stressed`, USD), the leaf-node parametric matrix (scope-pmatrix `parts`
= each position's rows). Answered in-tree by design: no official record yet, synthetic demo history, records before contract 1.6.
