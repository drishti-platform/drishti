/*
 * Project Drishti · Any data. Any domain. One grammar.
 *
 * Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
 * All rights reserved.
 *
 * PROPRIETARY AND CONFIDENTIAL.
 *
 * This file is the confidential and proprietary property of Ashutosh Sinha.
 * Unauthorised copying, use, modification, distribution or disclosure of this
 * file, via any medium, is strictly prohibited except with the express prior
 * written permission of the copyright holder.
 *
 * See the LICENSE file in the root of this repository for the full terms.
 */
/* drishti-grid's document table without a page: the sort keys the console's tables use (drishti-core), what a tree shows with and
   without a query, a pager's words, heat buckets rounded half up, and the markup itself, element for element the same as the frozen
   renderer 1.2.0 drew (its tables.js, run here on a small stand-in document): plain tables, trees, drills, the pivot kind and the
   Data tables under charts. The behaviours on a real page are tested by the renderer's browser files. */
import test from 'node:test';
import assert from 'node:assert/strict';
import * as G from '../../../vendor/drishti-elements/4.0.0/elements/drishti-tables/src/drishti_index.js';
import * as C_0 from '../../../vendor/drishti-elements/4.0.0/elements/drishti-kernel/src/drishti_index.js';
import * as C_1 from '../../../vendor/drishti-elements/4.0.0/elements/drishti-values/src/drishti_index.js';
const C = { ...C_0, ...C_1 };

// ---- a stand-in document: enough DOM for an element maker -------------------------------------------------------------------
class Node0 { constructor(t) { this.nodeType = t; this.childNodes = []; } appendChild(c) { if (c.nodeType === 11) { c.childNodes.forEach((x) => this.childNodes.push(x)); c.childNodes = []; } else { this.childNodes.push(c); } return c; } }
class El extends Node0 {
  constructor(tag) { super(1); this.tagName = tag.toUpperCase(); this.attrs = {}; }
  setAttribute(k, v) { this.attrs[k] = String(v); }
  getAttribute(k) { return k in this.attrs ? this.attrs[k] : null; }
  set className(v) { this.attrs.class = v; }
  get className() { return this.attrs.class || ''; }
  set textContent(v) { this.childNodes = [new Text0(v)]; }
  get textContent() { return this.childNodes.map((c) => c.textContent).join(''); }
}
class Text0 extends Node0 { constructor(s) { super(3); this.data = String(s); } get textContent() { return this.data; } }
const doc = { createElement: (t) => new El(t), createTextNode: (s) => new Text0(s), createDocumentFragment: () => new Node0(11) };
globalThis.document = doc;
const ser = (n) => (n.nodeType === 3 ? JSON.stringify(n.data) : '<' + n.tagName + Object.keys(n.attrs).sort().map((k) => ' ' + k + '=' + JSON.stringify(n.attrs[k])).join('') + '>'
  + n.childNodes.map(ser).join('') + '</>');
const serAll = (x) => (Array.isArray(x) ? x.map(serAll).join('') : ser(x));
const R = { server: '', outsideLinks: 'event' };
C.configure({ endpoints: { pivotPage: '/pivot' } });    // as the console's host script does (static/js/drishti_elements-host.js): the Pivot link's page
const hooks = { content: (c) => (c.text == null ? '' : String(c.text)), rowAttrs: (r, i) => ({ 'data-r-row': String(i) }) };

const cell = (text, extra) => Object.assign({ text }, extra);
const PLAIN = { columns: ['Trade', 'Book', 'MTM'], numeric: [false, false, true],
  rows: [{ cells: [cell('IRS-1', { link: { kind: 'trade', id: 'IRS-1' } }), cell('RATES'), cell('−1,250', { tone: 'neg' })], highlight: true, path: '$.a' },
    { cells: [cell('IRS-2'), cell('https://example.com/x'), cell('3.2m', { tone: 'pos' })], ev: 'pick', pick: 'IRS-2' },
    { cells: [cell('OFF', { tone: 'inactive' }), cell(''), cell(null)] }],
  total: { cells: [cell('Total'), cell(''), cell('3.19m', { tone: 'pos' })] }, more: '12 more rows', search: false };
const TREE = { columns: ['Node', 'VaR'], numeric: [false, true], expand: 2,
  rows: [{ cells: [cell('BANK'), cell('10m')], children: [{ cells: [cell('RATES'), cell('6m')], children: [{ cells: [cell('IRS'), cell('4m')] }] }, { cells: [cell('FX'), cell('5m')] }] }] };
const DRILL = { id: 'pos', title: 'Positions', data: { columns: ['Desk', 'MTM'], numeric: [false, true], root: 'All desks',
  levels: [{ title: 'Desks' }, { title: 'Books', columns: ['Book', 'MTM'], numeric: [false, true] }, { title: 'Trades', columns: ['Trade', 'MTM'], numeric: [false, true] }],
  rows: [{ crumb: 'Rates', cells: [cell('Rates'), cell('5m', { tone: 'pos' })], kidsTotal: { cells: [cell('Total'), cell('5m')] },
    children: [{ crumb: 'B1', cells: [cell(''), cell('5m')], children: [{ crumb: 'T1', cells: [cell('T1', { link: { kind: 'trade', id: 'T1' } }), cell('5m')] }] }] },
  { crumb: 'FX', cells: [cell('FX'), cell('0')], children: [] }], total: { cells: [cell('Total'), cell('5m')] }, more: 'and 3 more' } };
const PIVOT = { by: 'desk', columns: ['2026-11-05', '2026-11-06'], heat: true, min: -10, max: 10, totals: [cell('1', { tone: 'pos' }), cell('2')], more: 3,
  rows: [{ label: 'Rates', cells: [cell('−10', { tone: 'neg' }), cell('2.5')], values: [-10, 2.5], total: cell('−7.5', { tone: 'neg' }) },
    { label: 'FX', group: true, path: ['FX'], cells: [cell('10'), cell('x')], values: [10, 'x'] }] };

test('the sort keys read amounts, signs, units, dates and text as the console does', () => {
  assert.deepEqual(C.textSortKey('−1,250.5'), { n: -1250.5 });
  assert.deepEqual(C.textSortKey('3.2m'), { n: 3.2e6 });
  assert.deepEqual(C.textSortKey('2 bn'), { n: 2e9 });
  assert.deepEqual(C.textSortKey('1tn'), { n: 1e12 });
  assert.deepEqual(C.textSortKey('5mm'), { n: 5e6 });
  assert.deepEqual(C.textSortKey('12.5%'), { n: 12.5 });
  assert.deepEqual(C.textSortKey('–40bp'), { n: -40 });
  assert.equal(C.textSortKey('2026-11-06').n, Date.parse('2026-11-06'));
  assert.deepEqual(C.textSortKey('Rates Desk'), { s: 'rates desk' });
  const shown = ['b', '10k', '−3', 'A', '2026-01-01', '2m', ''];
  const sorted = shown.slice().sort((a, b) => C.compareTextKeys(C.textSortKey(a), C.textSortKey(b)));
  assert.deepEqual(sorted, ['−3', '10k', '2m', '2026-01-01', '', 'a'.toUpperCase(), 'b']);
});

test('a pager says which rows it shows, or that none match', () => {
  assert.equal(G.pageInfo(60, 0, 25).text, '1–25 of 60');
  assert.deepEqual(G.pageInfo(60, 2, 25), { page: 2, pages: 3, first: 50, last: 60, text: '51–60 of 60' });
  assert.equal(G.pageInfo(60, 9, 25).page, 2);
  assert.deepEqual(G.pageInfo(0, 0, 25), { page: 0, pages: 1, first: 0, last: 0, text: 'No rows match' });
});

test('heat buckets run 0 to 9, half up, and 5 on a flat scale', () => {
  assert.equal(G.heatBucket(-10, -10, 10), 0);
  assert.equal(G.heatBucket(10, -10, 10), 9);
  assert.equal(G.heatBucket(0, -10, 10), 5);              // 4.5: half up (Python's half to even said 4)
  assert.equal(G.heatBucket(3, 3, 3), 5);
  assert.equal(G.heatBucket(1, 0, 4), 2);                 // 2.25
});



test('the Data table under a chart: figures, a row heading drawn by the host, a cell of another class', () => {
  const t = G.docPlainTable(doc, ['Step', 'Amount (USD)'], [['Start', '1.0m'], ['End', '−2m']]);
  assert.equal(t.tagName, 'DETAILS');
  const s = ser(t);
  assert.match(s, /<SUMMARY>"Data"<\/>/);
  assert.match(s, /<TABLE class="tbl" data-plain="">/);
  assert.match(s, /<TH class="num" scope="col">"Amount \(USD\)"<\/>/);
  assert.match(s, /<TH scope="row">"Start"<\/><TD class="mono num">"1.0m"<\/>/);
  const sc = ser(G.docPlainTable(doc, ['Point', { text: 'Group', num: false }, 'x', 'y'], [[{ label: 'P1' }, { content: 'G1', cls: null }, '1', '2']],
    { rowHeader: (c) => doc.createTextNode('#' + c.label) }));
  assert.match(sc, /<TH scope="col">"Group"<\/>/);
  assert.match(sc, /<TH scope="row">"#P1"<\/><TD>"G1"<\/><TD class="mono num">"1"<\/>/);
  assert.equal(G.docPlainTable(doc, ['a', 'b'], [['x', '1']], { details: false }).attrs.class, 'tbl-wrap');
});

