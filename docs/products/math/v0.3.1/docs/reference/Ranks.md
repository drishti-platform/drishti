<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->

# Ranks

## `double[] rank(Vec x, TieRule ties)`

The rank of each value, 1 for the smallest, ties by the rule. NaN is refused in words.

- since: 0.1.0
- complexity: O(n log n) time, O(n) memory
- accuracy: exact (ranks are exact; the average of tied ranks is a multiple of 0.5)

## `double spearman(Vec x, Vec y)`

Spearman's rank correlation: the Pearson correlation of the average ranks. NaN when either variable is constant.

- since: 0.1.0
- complexity: O(n log n) time, O(n) memory
- accuracy: as correlation of the ranks; compared with Apache Commons Math 3.6.1 SpearmansCorrelation to 1e-12
