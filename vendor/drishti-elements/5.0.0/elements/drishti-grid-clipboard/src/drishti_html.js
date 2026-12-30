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
/* Clipboard forms (tested in Node, no DOM): a block of cell text as the HTML table a spreadsheet pastes, and an HTML table (what Excel,
   LibreOffice and a web page put on the clipboard) read back as the same block */

import { escapeHtml } from '../../drishti-kernel/src/drishti_index.js';

/** @private the named entities a spreadsheet writes (a numeric one is read by its code) */
const NAMED = { amp: '&', lt: '<', gt: '>', quot: '"', apos: "'", nbsp: ' ' };

/** @private the text of an HTML fragment: tags dropped, entities read, a line break kept */
function plainText(html) {
  return html.replace(/<br\s*\/?>/gi, '\n').replace(/<[^>]*>/g, '').replace(/\r\n?/g, '\n')
    .replace(/&(#x[0-9a-f]+|#\d+|[a-z]+);/gi, (m, n) => (n[0] === '#' ? String.fromCodePoint(n[1] === 'x' || n[1] === 'X' ? parseInt(n.slice(2), 16) : +n.slice(1)) : NAMED[n.toLowerCase()] !== undefined ? NAMED[n.toLowerCase()] : m)).trim();
}

/**
 * Cells as an HTML table (the clipboard's text/html form): one row per line, one cell per td; text only, no style.
 * @param {Array<Array<*>>} grid rows of cell text
 * @returns {string}
 */
export function toHtmlTable(grid) {
  return '<table>' + grid.map((r) => '<tr>' + r.map((v) => '<td>' + (v === null || v === undefined ? '' : escapeHtml(v).replace(/\n/g, '<br>')) + '</td>').join('') + '</tr>').join('') + '</table>';
}

/**
 * The first table of an HTML text as rows of cell text (th and td; a colspan or rowspan repeats the value over the cells it covers);
 * null when there is no table.
 * @param {string} html
 * @returns {?string[][]}
 */
export function parseHtmlTable(html) {
  const m = /<table[\s>][\s\S]*?<\/table\s*>/i.exec(String(html || '')) || /<table[\s>][\s\S]*/i.exec(String(html || ''));
  if (!m) { return null; }
  const rows = [], carry = [];   // carry: column -> {left, text} for a rowspan
  const trs = m[0].split(/<tr[\s>]/i).slice(1);
  trs.forEach((tr) => {
    const row = [], cellRe = /<t[dh]([^>]*)>([\s\S]*?)(?=<\/t[dh]\s*>|<t[dh][\s>]|<\/tr|$)/gi;
    let c, col = 0;
    const take = () => { while (carry[col] && carry[col].left > 0) { row[col] = carry[col].text; carry[col].left--; col++; } };
    take();
    while ((c = cellRe.exec(tr))) {
      const attrs = c[1] || '', text = plainText(c[2]), cs = Math.max(1, +(/colspan\s*=\s*["']?(\d+)/i.exec(attrs) || [0, 1])[1]), rs = Math.max(1, +(/rowspan\s*=\s*["']?(\d+)/i.exec(attrs) || [0, 1])[1]);
      for (let k = 0; k < cs; k++) { row[col] = text; if (rs > 1) { carry[col] = { left: rs - 1, text: text }; } col++; }
      take();
    }
    if (row.length) { for (let k = 0; k < row.length; k++) { if (row[k] === undefined) { row[k] = ''; } } rows.push(row); }
  });
  return rows.length ? rows : null;
}
