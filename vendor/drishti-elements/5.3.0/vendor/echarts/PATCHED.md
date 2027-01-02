<!--
  Drishti Elements
  Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. PROPRIETARY.
  See the LICENSE file in the root of this repository.
-->
# Apache ECharts 6.1.0: local changes

`echarts.min.js` carries a notice under its licence header saying that it was changed and pointing here, as the Apache License 2.0
(section 4(b)) asks of a changed file. The licence and NOTICE files beside it are upstream's, unchanged.

`echarts.min.js` is Apache ECharts 6.1.0 (Apache-2.0, see LICENSE) with its markup assignments changed so that a page can enforce Trusted Types
(`require-trusted-types-for 'script'`): an `innerHTML` assignment is a violation, even of an empty string, and the tooltip would not appear.

Replaced, and so no longer sinks:

* the five empty-string `innerHTML=""` assignments and the one `innerHTML=null` (the canvas painter's constructor, the canvas and SVG painters'
  `dispose`, the tooltip's clearing of its content, the SVG painter's clear) by `replaceChildren()`;
* the tooltip's arrow, which was written as a markup string, is built as an element (`style.cssText` on a `div`);
* the data view's title and its two buttons (`toolbox.feature.dataView`) take their words with `textContent`.

Seven `innerHTML` assignments existed in 6.1.0 besides the empty ones; three remain, each reached only when a page configures it:

* the tooltip's content when a `formatter` returns a **string** (the default tooltip too): the markup is written with `innerHTML`;
* the data view's body when `optionToContent` returns a string;
* the connected-charts SVG export (`getConnectedDataURL` with the SVG renderer).

No page of Elements configures any of them: every chart gives its tooltip an element (`tooltipElement` in `drishti-chart-core`, and the
formatters of `drishti-chart-report`, which build their elements with the DOM or write text on the canvas with `renderMode: 'richText'`), and none
uses the toolbox's data view. A host page that does, under an enforcing policy, needs an element formatter or its own policy.
The library paints through canvas and SVG otherwise.
