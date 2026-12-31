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
# Maths in the browser (Preview)

`drishti-math` and `drishti-math-finance` compute in the page, for figures that follow a slider or summarise rows already on screen. Both are **Preview** libraries: what they show is not an official figure. Anything stored, reported or used for a limit is computed by your server.

## The preview rule

Label every figure computed in the browser with the word Preview, not with colour alone. `markPreview(element)` does that and adds a description for screen readers; `unmarkPreview` removes it when the server's figure arrives.

## Value at risk of a P&L vector

A P&L vector has gains positive. Value at risk and expected shortfall come back as positive losses, with the server's definitions. Nothing has a default: the confidence and the rank rule are always named.

```js
await Drishti.elements.load('drishti-math-finance');   // loads drishti-math with it
const { historicalVar, expectedShortfall } = Drishti.elements.math_finance;
const pnl = Float64Array.from([-210, 35, 12, -48, 91, -5, 27, -130]);

cell.textContent = historicalVar(pnl, 0.99, 'INTERPOLATED').toFixed(0);   // or 'KTH_WORST'
other.textContent = expectedShortfall(pnl, 0.975).toFixed(0);
Drishti.elements.math.markPreview(cell);
Drishti.elements.math.markPreview(other);
```

The same library has the normal portfolio figure and its components, Student t, Cornish-Fisher and the year fraction.

## Statistics

```js
const M = Drishti.elements.math;
const s = M.summary(pnl);                  // count, mean, variance and the rest
const q = M.quantile(pnl, 0.01, 'R7');     // the rule is 'R1' to 'R9'
const h = M.histogram(pnl, 20, NaN, NaN);  // NaN takes the data's own minimum and maximum
```

A NaN in the input is refused with a `MathError` by the functions that would otherwise give a wrong number.

## Large arrays

`MathRunner` runs a function in a worker so the page stays responsive. It needs `worker-src 'self'` in the page's security policy.

```js
const runner = new M.MathRunner();
const [low, high] = await runner.run('quantiles', [pnl, [0.01, 0.05], 'R7']);
```

The gallery's what-if example resizes three books and shows the figures follow.
