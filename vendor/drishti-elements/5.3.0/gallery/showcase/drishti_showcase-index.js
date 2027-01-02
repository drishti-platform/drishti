/*
 * Drishti Elements
 *
 * Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
 * All rights reserved.
 *
 * PROPRIETARY.
 *
 * This file is the proprietary property of Ashutosh Sinha.
 * Copying, use, modification or distribution of this file, via any medium,
 * is not permitted except with the express prior written permission of the
 * copyright holder.
 *
 * See the LICENSE file in the root of this repository.
 */
/* The showcases of the gallery, in the order of its landing page: id, title, one line, and the file that composes it (drishti_showcase-<id>.js,
   loaded by the showcase page when its address names it). Drishti.gallery.showcase(spec) is what a showcase file calls. A demo tagged
   'showcase' (its one example a whole application) is a showcase too, with no file: the page draws that example full width. */
(function (root) {
  'use strict';
  const NS = (root.Drishti = root.Drishti || {});
  const GAL = (NS.gallery = NS.gallery || {});
  GAL.showcases = [
    { id: 'desk', title: 'A desk at a glance', summary: 'Pick a desk: its trades in the grid and their VaR by book follow, over one set of synthetic trades.' },
    { id: 'risk', title: 'A daily risk overview', summary: 'One screen of market risk: the key figures, VaR against its limit, desks, sensitivities and positions.' },
    { id: 'what-if', title: 'What-if: resize the books', summary: 'Scale three books and read the value at risk of the result. The maths figures are a preview.' },
    { id: 'blotter', title: 'Editable trade blotter', summary: 'Filter chips, desk groups with totals, editable cells and live day P&L.' },
    { id: 'pivot', title: 'Pivot analysis', summary: 'MTM and day P&L by desk, product and currency, with colour scales.' }
  ];
  const specs = (GAL.showcaseSpecs = GAL.showcaseSpecs || {});

  /**
   * Every showcase: those listed above, then every demo tagged 'showcase' (one example that is a whole application), shown full width.
   * @returns {Array<{id: string, title: string, summary: string, example?: string}>}
   */
  GAL.allShowcases = function () {
    const tagged = (GAL.demos || []).filter((d) => (d.tags || []).indexOf('showcase') >= 0 && d.examples && d.examples[0] && d.examples[0].id)
      .map((d) => ({ id: d.id, title: d.title, summary: d.summary || '', example: d.examples[0].id }));
    return GAL.showcases.concat(tagged.filter((t) => !GAL.showcases.some((s) => s.id === t.id)));
  };

  /**
   * Registers a showcase's composition (called by drishti_showcase-<id>.js).
   * @param {{id: string, title: string, summary: string, words?: string, layout: {columns: string, rows?: string, areas: string[]},
   *   panels: Array<{area: string, title: string, example: string, height?: number}>, wire?: function(Object, Object): void}} spec
   *   panels name gallery examples by id; wire(elements by area, data) joins them (printed in the source as it is written)
   * @returns {void}
   */
  GAL.showcase = function (spec) {
    if (!spec || !/^[a-z][a-z0-9-]*$/.test(spec.id || '')) { throw new Error('a showcase needs a kebab-case id'); }
    if (specs[spec.id]) { throw new Error('showcase registered twice: ' + spec.id); }
    specs[spec.id] = spec;
  };
}(typeof window !== 'undefined' ? window : globalThis));
