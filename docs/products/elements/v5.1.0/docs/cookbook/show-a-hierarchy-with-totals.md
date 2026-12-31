<!--
  Drishti Elements

  Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
  All rights reserved.

  PROPRIETARY.

  This file is the proprietary property of Ashutosh Sinha.
  Copying, use, modification or distribution of this file, via any medium,
  is not permitted except with the express prior written permission of the
  copyright holder.

  See the LICENSE file in the root of this repository.
-->
# Show a hierarchy with totals

Give rows that name their parent, and say for each measure whether it adds up.

```example tree-grid-budget
```

A measure with `additive: false` is never summed: a ratio or a percentage is shown only where you supply it. Use `loadChildren` when a branch is large, so it loads on first opening.
