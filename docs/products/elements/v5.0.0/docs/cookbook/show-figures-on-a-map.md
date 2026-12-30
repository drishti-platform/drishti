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
# Show figures on a map

A map spec names the field that holds the country code (ISO alpha-3) and the measures to shade by. No map server is needed: the shapes are files your own server serves.

```example chart-map-countries
```

- `scale: { type: 'quantile', classes: 5 }` puts about the same number of countries in each shade.
- `drill: 'regions'` opens the regions of a country on double-click.
- The attribute `map-mode="ranking"` shows a ranked list beside the map, which also reads without a pointer.
