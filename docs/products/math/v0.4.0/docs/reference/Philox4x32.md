<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->

# Philox4x32

## `void block(int[] ctr, int[] key, int[] out)`

One block: ten rounds on the counter `ctr` (four words) with the key `key` (two words); the result is written to `out`.

- since: 0.1.0
- complexity: O(1) time and memory
- accuracy: exact: equals the published Random123 known-answer vectors
