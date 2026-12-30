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
/* The gallery's demo of drishti-math: a small what-if over a made-up daily P&L sample. The examples shift and scale the sample and pick a
   probability and a quantile rule; each shows the sample's moments, its empirical quantile and the quantile of a normal fit beside each
   other, every figure labelled Preview (computed in the browser; an official figure is the server's). */
(function (root) {
  'use strict';
  const NS = (root.Drishti = root.Drishti || {});
  const GAL = (NS.gallery = NS.gallery || {});
  const demos = (GAL.demos = GAL.demos || []);

  if (GAL.dataset) {
    GAL.dataset('pnl-daily', { as: 'pnl', words: '250 made-up daily P&L values in thousands: a slow wave, a little skew, two bad days (your scenario or daily P&L vector)', make: () => {
      const out = new Array(250);
      let s = 7;
      for (let i = 0; i < out.length; i++) {
        s = (s * 16807) % 2147483647;
        const u = s / 2147483647 - 0.5;
        out[i] = Math.round((40 * Math.sin(i / 9) * 0.3 + 55 * u + (u > 0.45 ? 60 : 0)) * 100) / 100;
      }
      out[40] = -210; out[171] = -180;
      return out;
    } });
  }

  const moments = function (box, data, options) {
    const M = Drishti.elements.math;
    const x = Float64Array.from(data.pnl, (v) => v * options.scale + options.shift);
    const s = M.summary(x), q = M.quantile(x, options.p, options.rule);
    const fit = M.normal(s.mean, Math.sqrt(s.sampleVariance)).quantile(options.p);
    const table = document.createElement('table');
    table.appendChild(document.createElement('caption')).textContent = 'A made-up daily P&L sample of ' + s.count + ' days (thousands)';
    [['Mean', s.mean], ['Standard deviation (ddof 1)', Math.sqrt(s.sampleVariance)], ['Skewness (SAMPLE)', s.sampleSkewness], ['Excess kurtosis (SAMPLE)', s.sampleExcessKurtosis],
      ['Quantile ' + options.p + ' (' + options.rule + ')', q], ['Quantile ' + options.p + ' of a normal fit', fit]].forEach(function (row) {
      const tr = table.appendChild(document.createElement('tr'));
      const th = tr.appendChild(document.createElement('th'));
      th.scope = 'row'; th.textContent = row[0];
      const td = tr.appendChild(document.createElement('td'));
      td.appendChild(document.createElement('span')).textContent = row[1].toFixed(2);
      M.markPreview(td);                                  // the word Preview: an official figure is the server's
    });
    box.appendChild(table);
    return { destroy: () => table.remove() };
  };

  const example = (id, title, words, options) => ({ id, title, words, height: 320, data: ['pnl-daily'], component: 'drishti-math#summary', options, create: moments });

  demos.push({
    id: 'math-what-if', library: 'drishti-math', title: 'Maths in the browser: a what-if on a P&L sample', about: 'drishti_math-stats.js', types: [], events: [], keys: [],
    summary: 'Moments, an empirical quantile under a named rule and the quantile of a normal fit of a made-up P&L sample, computed in the browser as the person changes the inputs. Every figure is a preview with the word Preview beside it: an official figure is the server\'s.',
    examples: [example('math-moments', 'The sample as it is', 'Every argument is named: the probability, and the quantile rule (Hyndman and Fan, as on the server). Shift adds to each value, scale multiplies it.', { shift: 0, scale: 1, p: 0.01, rule: 'R7' }),
      example('math-moments-worst', 'Twice the size, the k-th worst value', 'Rule R1 takes an observed value rather than interpolating between two.', { shift: 0, scale: 2, p: 0.01, rule: 'R1' }),
      example('math-moments-shifted', 'Shifted up by 20, at 5 percent', 'The same sample, shifted, with the lower 5 percent quantile.', { shift: 20, scale: 1, p: 0.05, rule: 'R7' })]
  });
}(typeof window !== 'undefined' ? window : globalThis));
