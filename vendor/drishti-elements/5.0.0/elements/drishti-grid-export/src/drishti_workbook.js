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
/* The workbook writer II: several sheets, each a table with an optional title row and merged group headings above the headings, fills, fonts,
   borders, column number formats, frozen rows and columns, formulas ({f, v}: the formula and the figure to show until it is calculated),
   a totals row (SUBTOTAL over every row of the sheet, so a filtered view totals what it shows; a table with group rows that already carry the figures totals them twice, so leave totals off there), outline levels, list validation and the filter buttons. Every part is
   well-formed XML written here; nothing is read from a server. */
import { escapeHtml } from '../../drishti-kernel/src/drishti_index.js';
import { isoDate } from '../../drishti-values/src/drishti_index.js';
import { XLSX_TYPE } from '../../drishti-grid-model/src/drishti_index.js';
import { excelFormat, zipStore } from '../../drishti-grid-xlsx/src/drishti_index.js';
import { zipEntries } from './drishti_zip.js';

/** The media type of an .xlsx file. */
export const WORKBOOK_TYPE = XLSX_TYPE;

const XML = '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>\n';
const NS = 'http://schemas.openxmlformats.org/spreadsheetml/2006/main';
const esc = (s) => escapeHtml(s).replace(/[\u0000-\u0008\u000b\u000c\u000e-\u001f]/g, '');
const colName = (i) => { let s = ''; for (let n = i; n >= 0; n = Math.floor(n / 26) - 1) { s = String.fromCharCode(65 + (n % 26)) + s; } return s; };
const serial = (v) => {
  const m = /^(\d{4})-(\d{2})-(\d{2})/.exec(v instanceof Date ? isoDate(v) : String(v));
  return m ? (Date.UTC(+m[1], +m[2] - 1, +m[3]) - Date.UTC(1899, 11, 30)) / 86400000 : null;
};
const argb = (c) => { const s = String(c || '').replace('#', '').toUpperCase(); return /^[0-9A-F]{6}$/.test(s) ? 'FF' + s : /^[0-9A-F]{8}$/.test(s) ? s : null; };
const TOTALS = Object.freeze({ sum: 109, avg: 101, min: 105, max: 104, count: 103 });

/** The styles part: fonts, fills, borders, number formats and the cell formats built from them, each once. */
class Styles {
  constructor() {
    this.fonts = [['', 0, 0, null]]; this.fills = [null, 'gray125']; this.borders = [0, 1]; this.fmts = []; this.xfs = [{ n: 0, f: 0, l: 0, b: 0, a: '' }]; this.seen = { '': 0 };
  }
  /** The index of a cell format from {fmt, bold, italic, color, fill, border, align, wrap}. */
  get(s) {
    s = s || {};
    const key = JSON.stringify([s.fmt || '', !!s.bold, !!s.italic, s.color || '', s.fill || '', !!s.border, s.align || '', !!s.wrap]);
    if (key in this.seen) { return this.seen[key]; }
    const idx = (list, v) => { const k = JSON.stringify(v); let i = list.findIndex((x) => JSON.stringify(x) === k); if (i < 0) { i = list.push(v) - 1; } return i; };
    const font = idx(this.fonts, ['', s.bold ? 1 : 0, s.italic ? 1 : 0, argb(s.color)]);
    const fill = s.fill && argb(s.fill) ? idx(this.fills, argb(s.fill)) : 0;
    const border = s.border ? 1 : 0;
    let n = 0;
    if (s.fmt) { n = 164 + idx(this.fmts, s.fmt); }
    const a = (s.align ? ' horizontal="' + esc(s.align) + '"' : '') + (s.wrap ? ' wrapText="1"' : '');
    this.xfs.push({ n: n, f: font, l: fill, b: border, a: a });
    return (this.seen[key] = this.xfs.length - 1);
  }
  xml() {
    const fonts = this.fonts.map((f) => '<font>' + (f[1] ? '<b/>' : '') + (f[2] ? '<i/>' : '') + '<sz val="11"/>' + (f[3] ? '<color rgb="' + f[3] + '"/>' : '') + '<name val="Calibri"/></font>').join('');
    const fills = this.fills.map((f) => '<fill>' + (f === null ? '<patternFill patternType="none"/>' : f === 'gray125' ? '<patternFill patternType="gray125"/>'
      : '<patternFill patternType="solid"><fgColor rgb="' + f + '"/><bgColor indexed="64"/></patternFill>') + '</fill>').join('');
    const side = (n) => '<' + n + ' style="thin"><color rgb="FFBFBFBF"/></' + n + '>';
    const borders = '<border><left/><right/><top/><bottom/><diagonal/></border><border>' + side('left') + side('right') + side('top') + side('bottom') + '<diagonal/></border>';
    const xfs = this.xfs.map((x) => '<xf numFmtId="' + x.n + '" fontId="' + x.f + '" fillId="' + x.l + '" borderId="' + x.b + '" xfId="0"' + (x.n ? ' applyNumberFormat="1"' : '')
      + (x.f ? ' applyFont="1"' : '') + (x.l ? ' applyFill="1"' : '') + (x.b ? ' applyBorder="1"' : '') + (x.a ? ' applyAlignment="1"><alignment' + x.a + '/></xf>' : '/>')).join('');
    return XML + '<styleSheet xmlns="' + NS + '">' + (this.fmts.length ? '<numFmts count="' + this.fmts.length + '">'
      + this.fmts.map((f, i) => '<numFmt numFmtId="' + (164 + i) + '" formatCode="' + esc(f) + '"/>').join('') + '</numFmts>' : '')
      + '<fonts count="' + this.fonts.length + '">' + fonts + '</fonts><fills count="' + this.fills.length + '">' + fills + '</fills><borders count="2">' + borders + '</borders>'
      + '<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs><cellXfs count="' + this.xfs.length + '">' + xfs + '</cellXfs></styleSheet>';
  }
}

function cellXml(ref, v, col, style, st) {
  const s = style ? ' s="' + style + '"' : '';
  if (v === null || v === undefined || v === '') { return style ? '<c r="' + ref + '"' + s + '/>' : ''; }
  if (typeof v === 'object' && !(v instanceof Date) && typeof v.f === 'string') {         // a formula and the figure to show until it is calculated
    const shown = v.v;
    const t = typeof shown === 'string' ? ' t="str"' : typeof shown === 'boolean' ? ' t="b"' : '';
    return '<c r="' + ref + '"' + t + s + '><f>' + esc(v.f.replace(/^=/, '')) + '</f>' + (shown === undefined || shown === null ? '' : '<v>' + esc(typeof shown === 'boolean' ? (shown ? 1 : 0) : shown) + '</v>') + '</c>';
  }
  if (typeof v === 'number' && isFinite(v)) { return '<c r="' + ref + '"' + s + '><v>' + v + '</v></c>'; }
  if (col.type === 'date' && serial(v) !== null) { return '<c r="' + ref + '"' + s + '><v>' + serial(v) + '</v></c>'; }
  if (typeof v === 'boolean') { return '<c r="' + ref + '" t="b"' + s + '><v>' + (v ? 1 : 0) + '</v></c>'; }
  return '<c r="' + ref + '" t="inlineStr"' + s + '><is><t xml:space="preserve">' + esc(v) + '</t></is></c>';
}

/** One sheet's XML, and what the workbook needs from it (the merged ranges, the filter's range, the list sheet's cells). */
function sheetXml(t, st, o, lists, index) {
  const cols = t.columns, n = cols.length, last = colName(Math.max(0, n - 1));
  const hs = o.header === false ? null : Object.assign({ bold: true, border: !!o.borders }, o.header || {});
  const rows = [], merges = [], valid = [];
  let r = 0;
  const push = (cells, attrs) => { rows.push('<row r="' + r + '"' + (attrs || '') + '>' + cells + '</row>'); };
  if (t.title) {
    r++; merges.push('A' + r + ':' + last + r);
    push(cellXml('A' + r, t.title, {}, st.get({ bold: true, align: 'left' })), ' ht="22" customHeight="1"');
  }
  if (t.groups && t.groups.length) {
    r++;
    const cells = [];
    t.groups.forEach((g) => {
      const a = Math.max(0, g.from | 0), b = Math.min(n - 1, g.to === undefined ? a : g.to | 0), sid = st.get(Object.assign({ bold: true, align: 'center', border: !!o.borders }, g.style || hs));
      for (let c = a; c <= b; c++) { cells.push(c === a ? cellXml(colName(c) + r, g.header, {}, sid) : '<c r="' + colName(c) + r + '" s="' + sid + '"/>'); }
      if (b > a) { merges.push(colName(a) + r + ':' + colName(b) + r); }
    });
    push(cells.join(''));
  }
  r++;
  const headRow = r;
  if (hs) { push(cols.map((c, i) => cellXml(colName(i) + r, c.header, {}, st.get(Object.assign({}, hs, { wrap: !!c.wrap })))).join('')); }
  else { r--; }
  const first = r + 1;
  const xfFor = cols.map((c) => excelFormat(c));
  t.rows.forEach((row, ri) => {
    r++;
    const rs = Object.assign({}, t.rowStyles && t.rowStyles[ri], t.bold && t.bold[ri] ? { bold: true } : null), level = t.levels ? t.levels[ri] || 0 : 0;
    push(row.map((v, ci) => cellXml(colName(ci) + r, v, cols[ci], st.get(Object.assign({ fmt: xfFor[ci], border: !!o.borders }, rs)))).join(''),
      level ? ' outlineLevel="' + Math.min(7, level) + '"' : '');
  });
  const lastBody = r;
  let totalRow = 0;
  if (t.totals && lastBody >= first) {                                                    // SUBTOTAL: a filtered view totals the rows it shows
    totalRow = ++r;
    const sums = cols.map((c, ci) => {
      const how = t.totals === true ? (c.type === 'number' ? 'sum' : null) : t.totals[c.field || c.header] || t.totals[ci];
      if (!how) { return cellXml(colName(ci) + r, ci === 0 ? 'Total' : null, c, st.get({ bold: true, border: !!o.borders })); }
      if (!TOTALS[how]) { throw new Error('no total "' + how + '" (' + Object.keys(TOTALS).join(', ') + ')'); }
      const nums = t.rows.map((x) => (x[ci] && typeof x[ci] === 'object' && 'f' in x[ci] ? x[ci].v : x[ci])).filter((x) => typeof x === 'number' && isFinite(x));
      const v = how === 'sum' ? nums.reduce((a, b) => a + b, 0) : how === 'count' ? t.rows.filter((x) => x[ci] !== null && x[ci] !== '' && x[ci] !== undefined).length
        : how === 'avg' ? (nums.length ? nums.reduce((a, b) => a + b, 0) / nums.length : 0) : how === 'min' ? Math.min(...nums) : Math.max(...nums);
      return cellXml(colName(ci) + r, { f: 'SUBTOTAL(' + TOTALS[how] + ',' + colName(ci) + first + ':' + colName(ci) + lastBody + ')', v: isFinite(v) ? v : 0 }, c,
        st.get({ fmt: xfFor[ci], bold: true, border: !!o.borders }));
    });
    push(sums.join(''));
  }
  cols.forEach((c, ci) => {                                                               // list validation over the body rows
    if (!Array.isArray(c.list) || !c.list.length || lastBody < first) { return; }
    const text = c.list.map((x) => String(x).replace(/,/g, ' ')).join(',');
    let f;
    if (text.length <= 250) { f = '"' + esc(text) + '"'; } else {                         // too long for the cell: the members go in a hidden sheet
      const at = lists.push(c.list) - 1;
      f = "'_lists'!$" + colName(at) + '$1:$' + colName(at) + '$' + c.list.length;
    }
    valid.push('<dataValidation type="list" allowBlank="1" showErrorMessage="1" sqref="' + colName(ci) + first + ':' + colName(ci) + lastBody + '"><formula1>' + f + '</formula1></dataValidation>');
  });
  const fr = t.freeze === undefined ? (hs ? headRow : 0) : (t.freeze && t.freeze.rows) | 0, fc = (t.freeze && t.freeze.cols) | 0;
  const pane = fr || fc ? '<pane' + (fc ? ' xSplit="' + fc + '"' : '') + (fr ? ' ySplit="' + fr + '"' : '') + ' topLeftCell="' + colName(fc) + (fr + 1) + '" activePane="'
    + (fr && fc ? 'bottomRight' : fr ? 'bottomLeft' : 'topRight') + '" state="frozen"/>' : '';
  const maxLevel = Math.max(0, ...(t.levels || [0]));
  const widths = '<cols>' + cols.map((c, i) => '<col min="' + (i + 1) + '" max="' + (i + 1) + '" width="' + Math.max(8, Math.min(60, Math.round((c.width || 120) / 7))) + '" customWidth="1"/>').join('') + '</cols>';
  const filterRef = 'A' + headRow + ':' + last + (totalRow ? lastBody : r);
  const wantFilter = o.filter !== false && hs && n && lastBody >= first && !t.title;
  const xml = XML + '<worksheet xmlns="' + NS + '">' + (maxLevel ? '<sheetPr><outlinePr summaryBelow="' + (o.summaryBelow ? 1 : 0) + '"/></sheetPr>' : '')
    + '<dimension ref="A1:' + last + Math.max(1, r) + '"/><sheetViews><sheetView workbookViewId="0"' + (index === 0 ? ' tabSelected="1"' : '') + '>' + pane + '</sheetView></sheetViews>'
    + '<sheetFormatPr defaultRowHeight="15"' + (maxLevel ? ' outlineLevelRow="' + Math.min(7, maxLevel) + '"' : '') + '/>' + (n ? widths : '')
    + '<sheetData>' + rows.join('') + '</sheetData>' + (wantFilter ? '<autoFilter ref="' + filterRef + '"/>' : '')
    + (merges.length ? '<mergeCells count="' + merges.length + '">' + merges.map((m) => '<mergeCell ref="' + m + '"/>').join('') + '</mergeCells>' : '')
    + (valid.length ? '<dataValidations count="' + valid.length + '">' + valid.join('') + '</dataValidations>' : '') + '</worksheet>';
  return { xml: xml, filter: wantFilter ? filterRef : null };
}

/**
 * The parts of a workbook (the files of the zip), in order.
 * @param {Array<Object>} sheets ExportTables with name, title, groups [{header, from, to}], rowStyles [{fill, color, bold, italic}], freeze {rows, cols},
 *   totals (true, or {field-or-index: sum|avg|min|max|count}); a column may carry list [...]; a cell may be {f, v}
 * @param {{title: string, borders: boolean, header: (Object|false), filter: boolean, summaryBelow: boolean}} [o]
 * @returns {Array<{name: string, data: string}>}
 */
export function workbookParts(sheets, o) {
  o = o || {};
  if (!Array.isArray(sheets) || !sheets.length) { throw new Error('a workbook needs at least one sheet'); }
  const st = new Styles(), lists = [], names = [];
  const made = sheets.map((t, i) => {
    let nm = String(t.name || 'Sheet' + (i + 1)).replace(/[\\/?*[\]:]/g, ' ').slice(0, 31) || 'Sheet' + (i + 1);
    for (let k = 2; names.indexOf(nm.toLowerCase()) >= 0; k++) { nm = nm.slice(0, 28) + ' ' + k; }
    names.push(nm.toLowerCase());
    return Object.assign({ name: nm }, sheetXml(t, st, o, lists, i));
  });
  const all = made.map((m) => m.xml);
  if (lists.length) {
    all.push(XML + '<worksheet xmlns="' + NS + '"><sheetData>' + Array.from({ length: Math.max(...lists.map((l) => l.length)) }, (x, ri) => '<row r="' + (ri + 1) + '">'
      + lists.map((l, ci) => l[ri] === undefined ? '' : '<c r="' + colName(ci) + (ri + 1) + '" t="inlineStr"><is><t>' + esc(l[ri]) + '</t></is></c>').join('') + '</row>').join('') + '</sheetData></worksheet>');
    made.push({ name: '_lists', hidden: true });
  }
  const sheetTags = made.map((m, i) => '<sheet name="' + esc(m.name) + '" sheetId="' + (i + 1) + '"' + (m.hidden ? ' state="hidden"' : '') + ' r:id="rId' + (i + 1) + '"/>').join('');
  const defined = made.map((m, i) => m.filter ? '<definedName name="_xlnm._FilterDatabase" localSheetId="' + i + '" hidden="1">\'' + m.name.replace(/'/g, "''") + '\'!'
    + m.filter.replace(/([A-Z]+)(\d+)/g, '$$$1$$$2') + '</definedName>' : '').join('');
  const REL = 'http://schemas.openxmlformats.org/officeDocument/2006/relationships';
  const title = o.title || made[0].name;
  return [
    { name: '[Content_Types].xml', data: XML + '<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>'
      + '<Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>'
      + made.map((m, i) => '<Override PartName="/xl/worksheets/sheet' + (i + 1) + '.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>').join('')
      + '<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>'
      + '<Override PartName="/docProps/core.xml" ContentType="application/vnd.openxmlformats-package.core-properties+xml"/></Types>' },
    { name: '_rels/.rels', data: XML + '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="' + REL + '/officeDocument" Target="xl/workbook.xml"/>'
      + '<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties" Target="docProps/core.xml"/></Relationships>' },
    { name: 'docProps/core.xml', data: XML + '<cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties" xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>' + esc(title) + '</dc:title></cp:coreProperties>' },
    { name: 'xl/workbook.xml', data: XML + '<workbook xmlns="' + NS + '" xmlns:r="' + REL + '"><sheets>' + sheetTags + '</sheets>' + (defined ? '<definedNames>' + defined + '</definedNames>' : '') + '<calcPr calcId="191029" fullCalcOnLoad="1"/></workbook>' },
    { name: 'xl/_rels/workbook.xml.rels', data: XML + '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">'
      + made.map((m, i) => '<Relationship Id="rId' + (i + 1) + '" Type="' + REL + '/worksheet" Target="worksheets/sheet' + (i + 1) + '.xml"/>').join('')
      + '<Relationship Id="rId' + (made.length + 1) + '" Type="' + REL + '/styles" Target="styles.xml"/></Relationships>' }
  ].concat(all.map((x, i) => ({ name: 'xl/worksheets/sheet' + (i + 1) + '.xml', data: x })), [{ name: 'xl/styles.xml', data: st.xml() }]);
}

/**
 * The workbook as bytes, every part stored.
 * @param {Array<Object>} sheets see workbookParts
 * @param {Object} [o] see workbookParts
 * @returns {Uint8Array}
 */
export function toWorkbook(sheets, o) { return zipStore(workbookParts(sheets, o)); }

/**
 * The workbook as bytes, every part deflated (a context without CompressionStream stores).
 * @param {Array<Object>} sheets see workbookParts
 * @param {Object} [o] see workbookParts
 * @returns {Promise<Uint8Array>}
 */
export function toWorkbookDeflated(sheets, o) { return zipEntries(workbookParts(sheets, o), { deflate: true }); }
