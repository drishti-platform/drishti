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
/* Print layout and PDF (E44): one page setup (paper, orientation, margins, fit to the page's width or a scale, repeated heading row, gridlines, a title, a header
   and a footer with {page} {pages} {title} {date}), one pagination that both outputs use, a PDF writer (PDF 1.4, the standard Helvetica fonts, text and rules, no
   library) and a print document for the browser's own print dialog (@page size and margins, the heading row repeated on every page, rows that do not split).
   Both read the grid's table (toTable: the columns and rows as shown), so a print is what is on the screen and what the export holds. */
import { escapeHtml } from '../../drishti-kernel/src/drishti_index.js';
import { formatNamed, hasFormat } from '../../drishti-values/src/drishti_index.js';

/** The paper sizes in points (portrait). */
export const PAPER = Object.freeze({ a3: [841.89, 1190.55], a4: [595.28, 841.89], a5: [419.53, 595.28], letter: [612, 792], legal: [612, 1008], tabloid: [792, 1224] });
const MM = 72 / 25.4;

/**
 * The page setup with every default filled in and every value checked.
 * @param {Object} [o] paper (a4), orientation (portrait|landscape; default landscape when the table is wider than tall), margins (mm: a number or {top,right,bottom,left};
 *   default 12), fit ('width': shrink a wide table to the page; 'none': split its columns across pages with the first column repeated; or a scale 0.4..2),
 *   fontSize (pt, 8), repeatHeader (true), gridlines (true), title, header and footer ({left, center, right} with {page} {pages} {title} {date}), date, zebra (false), dir (ltr|rtl)
 * @returns {Object}
 */
export function pageSetup(o) {
  o = o || {};
  const paper = PAPER[String(o.paper || 'a4').toLowerCase()] ? String(o.paper || 'a4').toLowerCase() : 'a4';
  const m = typeof o.margins === 'number' ? { top: o.margins, right: o.margins, bottom: o.margins, left: o.margins } : Object.assign({ top: 12, right: 12, bottom: 12, left: 12 }, o.margins || {});
  const fit = o.fit === 'none' ? 'none' : typeof o.fit === 'number' && o.fit >= 0.4 && o.fit <= 2 ? o.fit : 'width';
  const clean = (x) => (x && typeof x === 'object' ? { left: String(x.left || ''), center: String(x.center || ''), right: String(x.right || '') } : { left: '', center: '', right: '' });
  return { paper: paper, orientation: o.orientation === 'portrait' || o.orientation === 'landscape' ? o.orientation : null, margins: { top: +m.top || 0, right: +m.right || 0, bottom: +m.bottom || 0, left: +m.left || 0 },
    fit: fit, fontSize: o.fontSize >= 5 && o.fontSize <= 24 ? +o.fontSize : 8, repeatHeader: o.repeatHeader !== false, gridlines: o.gridlines !== false, zebra: !!o.zebra,
    title: o.title ? String(o.title) : '', header: clean(o.header), footer: o.footer === undefined ? { left: '{title}', center: '', right: 'Page {page} of {pages}' } : clean(o.footer),
    date: o.date || new Date().toISOString().slice(0, 10), dir: o.dir === 'rtl' ? 'rtl' : 'ltr' };
}

/** The page's size in points, after orientation: [width, height]. */
export function pageSize(setup, table) {
  const p = PAPER[setup.paper], wide = setup.orientation ? setup.orientation === 'landscape' : (table && table.columns.length > 7);
  return wide ? [p[1], p[0]] : [p[0], p[1]];
}

// Helvetica's advance widths for the characters 32..126, in 1/1000 em (the standard font's metrics); bold is 6 percent wider on average
const HW = [278,278,355,556,556,889,667,191,333,333,389,584,278,333,278,278,556,556,556,556,556,556,556,556,556,556,278,278,584,584,584,556,1015,667,667,722,722,667,611,778,722,278,500,667,556,833,722,778,667,778,722,667,611,722,667,944,667,667,611,278,278,278,469,556,333,556,556,500,556,556,278,556,556,222,222,500,222,833,556,556,556,556,333,500,278,556,500,722,500,500,500,334,260,334,584];
const WIN = { '€': 128, '…': 133, '‘': 145, '’': 146, '“': 147, '”': 148, '•': 149, '–': 150, '—': 151, '™': 153 };

/** Text as WinAnsi codes (a character the font does not have becomes ?). */
function winAnsi(s) {
  const out = [];
  for (const ch of String(s)) { const c = ch.codePointAt(0); out.push(c >= 32 && c < 127 ? c : WIN[ch] || (c >= 160 && c <= 255 ? c : 63)); }
  return out;
}

/**
 * The width of a text in points at a font size.
 * @param {string} s
 * @param {number} size
 * @param {boolean} [bold]
 * @returns {number}
 */
export function textWidth(s, size, bold) {
  let w = 0;
  winAnsi(s).forEach((c) => { w += c >= 32 && c < 127 ? HW[c - 32] : 556; });
  return w * size / 1000 * (bold ? 1.06 : 1);
}

/** A cell as the text printed: a named format when the column has one, else the value as it is. */
function cellText(col, v) {
  if (v === null || v === undefined) { return ''; }
  if (typeof v === 'number' && col.format && typeof col.format === 'string' && hasFormat(col.format)) { return String(formatNamed(col.format, v)); }
  if (typeof v === 'number') { return Number.isInteger(v) ? String(v) : String(Math.round(v * 1e6) / 1e6); }
  if (v instanceof Date) { return v.toISOString().slice(0, 10); }
  return String(v);
}

/** Fits a text into a width: the text, or its start with an ellipsis. */
function fitText(s, width, size, bold) {
  if (textWidth(s, size, bold) <= width) { return s; }
  let t = s;
  while (t.length > 1 && textWidth(t + '…', size, bold) > width) { t = t.slice(0, -1); }
  return t + '…';
}

/**
 * Lays a table out on pages: the same answer for the PDF and for a test. Columns are as wide as the grid's own columns (width px) or their content; a table wider than the page
 * is shrunk to it (fit 'width', not below 40 percent, then its columns split) or split into bands of columns with the first column repeated (fit 'none').
 * @param {Object} table toTable's answer: {columns:[{header,type,format,width}], rows, levels, bold}
 * @param {Object} [o] pageSetup's options
 * @returns {{setup: Object, page: number[], pages: Array<{band: number, from: number, to: number, cols: number[], number: number}>, scale: number, widths: number[], rowHeight: number, headHeight: number, bands: number[][], bodyHeight: number}}
 */
export function layout(table, o) {
  const setup = pageSetup(o), pg = pageSize(setup, table);
  const L = setup.margins.left * MM, R = setup.margins.right * MM, T = setup.margins.top * MM, B = setup.margins.bottom * MM;
  const avail = pg[0] - L - R;
  const base = setup.fontSize;
  let scale = typeof setup.fit === 'number' ? setup.fit : 1;
  const natural = table.columns.map((c, j) => {
    const px = typeof c.width === 'number' && c.width > 0 ? c.width * 0.75 : 0;
    let w = textWidth(String(c.header || ''), base, true) + 10;
    for (let i = 0; i < Math.min(table.rows.length, 200); i++) { w = Math.max(w, textWidth(cellText(c, table.rows[i][j]), base, !!(table.bold && table.bold[i])) + 10); }
    return Math.max(24, px ? Math.min(Math.max(px, 24), Math.max(w, px)) : Math.min(w, 220));
  });
  const total = natural.reduce((a, b) => a + b, 0);
  if (setup.fit === 'width' && total > avail) { scale = Math.max(0.4, avail / total); }
  const widths = natural.map((w) => w * scale);
  const size = base * Math.min(1, scale) * (typeof setup.fit === 'number' ? Math.max(1, scale) : 1);
  // bands of columns: all columns when they fit, else as many as fit with the first repeated
  const bands = [];
  if (widths.reduce((a, b) => a + b, 0) <= avail + 0.5 || widths.length < 2) { bands.push(widths.map((_, j) => j)); } else {
    let cur = [0], w = widths[0];
    for (let j = 1; j < widths.length; j++) { if (w + widths[j] > avail && cur.length > 1) { bands.push(cur); cur = [0]; w = widths[0]; } cur.push(j); w += widths[j]; }
    bands.push(cur);
  }
  const rowHeight = Math.round(size * 1.6 * 100) / 100, headHeight = rowHeight + 2;
  const titleH = setup.title ? size * 2.2 : 0, bandH = (setup.header.left || setup.header.center || setup.header.right ? size * 1.8 : 0) + (setup.footer.left || setup.footer.center || setup.footer.right ? size * 1.8 : 0);
  const bodyHeight = pg[1] - T - B - bandH - 4;
  const pages = [];
  bands.forEach((cols, b) => {
    let i = 0, first = true;
    while (i < table.rows.length || first) {
      const room = bodyHeight - (first ? titleH : 0) - (setup.repeatHeader || first ? headHeight : 0);
      const n = Math.max(1, Math.floor(room / rowHeight));
      pages.push({ band: b, from: i, to: Math.min(table.rows.length, i + n), cols: cols, number: pages.length + 1, first: first });
      i += n; first = false;
      if (table.rows.length === 0) { break; }
    }
  });
  return { setup: setup, page: pg, pages: pages, scale: scale, size: size, widths: widths, rowHeight: rowHeight, headHeight: headHeight, bands: bands, bodyHeight: bodyHeight, titleHeight: titleH, margins: { l: L, r: R, t: T, b: B } };
}

const fill = (s, n, total, setup) => String(s).replace(/\{page\}/g, n).replace(/\{pages\}/g, total).replace(/\{title\}/g, setup.title).replace(/\{date\}/g, setup.date);

// ---- the PDF -------------------------------------------------------------------------------------------------------------------------
const num = (x) => (Math.round(x * 100) / 100).toString();
const hex = (codes) => '<' + codes.map((c) => (c < 16 ? '0' : '') + c.toString(16)).join('') + '>';

/**
 * The table as a PDF (bytes): a page per layout page, the heading row repeated, the title, header and footer, numbers right-aligned, bold rows (groups, totals).
 * @param {Object} table toTable's answer
 * @param {Object} [o] pageSetup's options
 * @returns {Uint8Array}
 */
export function toPdf(table, o) {
  const lay = layout(table, o), s = lay.setup, total = lay.pages.length, rtl = s.dir === 'rtl';
  const objs = [];   // 1-based: 1 catalog, 2 pages, 3 Helvetica, 4 Helvetica-Bold, then (page, content) pairs
  const kids = [];
  const L = lay.margins.l, T = lay.margins.t, W = lay.page[0], Hh = lay.page[1];
  lay.pages.forEach((p, idx) => {
    const c = [], size = lay.size;
    const text = (x, y, str, bold, align, width) => {
      const t = winAnsi(str), w = textWidth(str, size, bold);
      let px = x;
      if (align === 'right') { px = x + width - w; } else if (align === 'center') { px = x + (width - w) / 2; }
      c.push('BT /F' + (bold ? 2 : 1) + ' ' + num(size) + ' Tf ' + num(px) + ' ' + num(Hh - y) + ' Td ' + hex(t) + ' Tj ET');
    };
    const line = (x1, y1, x2, y2, g) => c.push(num(g) + ' G 0.4 w ' + num(x1) + ' ' + num(Hh - y1) + ' m ' + num(x2) + ' ' + num(Hh - y2) + ' l S');
    const inner = W - lay.margins.l - lay.margins.r;
    let y = T;
    const band = (spec, top) => {
      ['left', 'center', 'right'].forEach((k) => {
        const str = fill(spec[k], p.number, total, s);
        if (str) { text(L, top, str, false, rtl ? (k === 'left' ? 'right' : k === 'right' ? 'left' : 'center') : k, inner); }
      });
    };
    if (s.header.left || s.header.center || s.header.right) { band(s.header, y + size); y += size * 1.8; }
    if (p.first && s.title) { text(L, y + size * 1.4, s.title, true, rtl ? 'right' : 'left', inner); y += lay.titleHeight; }
    const cols = rtl ? p.cols.slice().reverse() : p.cols;
    const xs = [];
    let x = L;
    cols.forEach((j) => { xs.push(x); x += lay.widths[j]; });
    const right = x;
    const head = p.first || s.repeatHeader;
    if (head) {
      c.push('0.92 g ' + num(L) + ' ' + num(Hh - y - lay.headHeight) + ' ' + num(right - L) + ' ' + num(lay.headHeight) + ' re f 0 g');
      cols.forEach((j, k) => { const col = table.columns[j]; text(xs[k] + 3, y + lay.headHeight - 4, fitText(String(col.header || ''), lay.widths[j] - 6, size, true), true, col.type === 'number' !== rtl && col.type === 'number' ? 'right' : rtl ? 'right' : 'left', lay.widths[j] - 6); });
      if (s.gridlines) { line(L, y + lay.headHeight, right, y + lay.headHeight, 0.3); }
      y += lay.headHeight;
    }
    for (let i = p.from; i < p.to; i++) {
      const bold = !!(table.bold && table.bold[i]);
      if (s.zebra && (i - p.from) % 2 === 1) { c.push('0.97 g ' + num(L) + ' ' + num(Hh - y - lay.rowHeight) + ' ' + num(right - L) + ' ' + num(lay.rowHeight) + ' re f 0 g'); }
      cols.forEach((j, k) => {
        const col = table.columns[j], v = table.rows[i][j], first = j === 0, indent = first && table.levels ? (table.levels[i] || 0) * 8 * lay.scale : 0;
        const str = fitText(cellText(col, v), lay.widths[j] - 6 - indent, size, bold);
        const numeric = typeof v === 'number';
        text(xs[k] + 3 + (rtl ? 0 : indent), y + lay.rowHeight - 4, str, bold, numeric ? (rtl ? 'left' : 'right') : rtl ? 'right' : 'left', lay.widths[j] - 6 - indent);
      });
      y += lay.rowHeight;
      if (s.gridlines) { line(L, y, right, y, 0.85); }
    }
    if (s.gridlines && y > T) { cols.forEach((j, k) => line(xs[k], y - (p.to - p.from) * lay.rowHeight - (head ? lay.headHeight : 0), xs[k], y, 0.9)); line(right, y - (p.to - p.from) * lay.rowHeight - (head ? lay.headHeight : 0), right, y, 0.9); }
    if (s.footer.left || s.footer.center || s.footer.right) { band(s.footer, Hh - lay.margins.b - 2); }
    const content = c.join('\n');
    objs.push({ dict: '<< /Length ' + content.length + ' >>', stream: content });
    kids.push(idx);
  });
  // assemble: object numbers
  const parts = [], offsets = [];
  let len = 0;
  const push = (str) => { const b = new Uint8Array(str.length); for (let i = 0; i < str.length; i++) { b[i] = str.charCodeAt(i) & 0xFF; } parts.push(b); len += b.length; };
  const obj = (n, body) => { offsets[n] = len; push(n + ' 0 obj\n' + body + '\nendobj\n'); };
  push('%PDF-1.4\n%\u00e2\u00e3\u00cf\u00d3\n');
  const pageNo = (i) => 5 + i * 2, contentNo = (i) => 6 + i * 2;
  obj(1, '<< /Type /Catalog /Pages 2 0 R >>');
  obj(2, '<< /Type /Pages /Count ' + total + ' /Kids [' + kids.map((i) => pageNo(i) + ' 0 R').join(' ') + '] >>');
  obj(3, '<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>');
  obj(4, '<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold /Encoding /WinAnsiEncoding >>');
  kids.forEach((i) => {
    obj(pageNo(i), '<< /Type /Page /Parent 2 0 R /MediaBox [0 0 ' + num(W) + ' ' + num(Hh) + '] /Resources << /Font << /F1 3 0 R /F2 4 0 R >> >> /Contents ' + contentNo(i) + ' 0 R >>');
    obj(contentNo(i), objs[i].dict + '\nstream\n' + objs[i].stream + '\nendstream');
  });
  const count = 5 + total * 2;
  const xref = len;
  let x = 'xref\n0 ' + count + '\n0000000000 65535 f \n';
  for (let n = 1; n < count; n++) { x += String(offsets[n]).padStart(10, '0') + ' 00000 n \n'; }
  push(x + 'trailer\n<< /Size ' + count + ' /Root 1 0 R /Info << /Title ' + hex(winAnsi(s.title || 'Grid')) + ' /Producer ' + hex(winAnsi('Drishti Elements')) + ' >> >>\nstartxref\n' + xref + '\n%%EOF\n');
  const out = new Uint8Array(len);
  let at = 0;
  parts.forEach((b) => { out.set(b, at); at += b.length; });
  return out;
}

// ---- the browser's print ------------------------------------------------------------------------------------------------------------
/**
 * A print document for the browser's own print dialog: @page with the paper, orientation and margins, the heading row repeated on every page (thead), rows that do not
 * split, the title, and the header and footer as page margin boxes ({page}, {pages}); numbers right-aligned, bold rows, the first column indented by the row's level.
 * @param {Object} table
 * @param {Object} [o] pageSetup's options
 * @returns {string} an HTML document
 */
export function printHtml(table, o) {
  const s = pageSetup(o), pg = pageSize(s, table), landscape = pg[0] > pg[1], m = s.margins, rtl = s.dir === 'rtl';
  const box = (spec, pos) => ['left', 'center', 'right'].map((k) => {
    const t = fill(spec[k], 'PAGE', 'PAGES', s);
    if (!t) { return ''; }
    const content = t.split(/(PAGES|PAGE)/).filter((x) => x).map((x) => (x === 'PAGE' ? 'counter(page)' : x === 'PAGES' ? 'counter(pages)' : '"' + x.replace(/\\/g, '\\\\').replace(/"/g, '\\"') + '"')).join(' ');
    return '@' + pos + '-' + k + ' { content: ' + content + '; font: ' + s.fontSize + 'pt Helvetica, Arial, sans-serif; }';
  }).join(' ');
  const css = '@page { size: ' + s.paper.toUpperCase() + ' ' + (landscape ? 'landscape' : 'portrait') + '; margin: ' + m.top + 'mm ' + m.right + 'mm ' + m.bottom + 'mm ' + m.left + 'mm; ' + box(s.header, 'top') + ' ' + box(s.footer, 'bottom') + ' }'
    + ' body { font: ' + s.fontSize + 'pt Helvetica, Arial, sans-serif; margin: 0; color: #000; } h1 { font-size: ' + Math.round(s.fontSize * 1.5) + 'pt; margin: 0 0 4pt; }'
    + ' table { border-collapse: collapse; width: 100%; ' + (typeof s.fit === 'number' ? 'zoom: ' + s.fit + ';' : '') + ' } thead { display: table-header-group; } tr { page-break-inside: avoid; }'
    + ' th, td { padding: 1pt 3pt; ' + (s.gridlines ? 'border: 0.4pt solid #bbb;' : '') + ' white-space: nowrap; overflow: hidden; text-overflow: ellipsis; } th { background: #eee; text-align: ' + (rtl ? 'right' : 'left') + '; }'
    + ' td.n, th.n { text-align: ' + (rtl ? 'left' : 'right') + '; } tr.b td { font-weight: bold; }' + (s.zebra ? ' tbody tr:nth-child(even) td { background: #f6f6f6; }' : '');
  const head = '<tr>' + table.columns.map((c) => '<th' + (c.type === 'number' ? ' class="n"' : '') + '>' + escapeHtml(String(c.header || '')) + '</th>').join('') + '</tr>';
  const body = table.rows.map((r, i) => '<tr' + (table.bold && table.bold[i] ? ' class="b"' : '') + '>' + r.map((v, j) => {
    const c = table.columns[j], pad = j === 0 && table.levels && table.levels[i] ? ' style="padding-' + (rtl ? 'right' : 'left') + ':' + (3 + table.levels[i] * 8) + 'pt"' : '';
    return '<td' + (typeof v === 'number' ? ' class="n"' : '') + pad + '>' + escapeHtml(cellText(c, v)) + '</td>';
  }).join('') + '</tr>').join('');
  return '<!DOCTYPE html><html dir="' + s.dir + '"><head><meta charset="utf-8"><title>' + escapeHtml(s.title || 'Grid') + '</title><style>' + css + '</style></head><body>'
    + (s.title ? '<h1>' + escapeHtml(s.title) + '</h1>' : '') + '<table><thead>' + (s.repeatHeader ? head : '') + '</thead><tbody>' + (s.repeatHeader ? '' : head) + body + '</tbody></table></body></html>';
}

/**
 * Prints the table with the browser's print dialog: a hidden frame holding printHtml, printed, then removed.
 * @param {Object} table
 * @param {Object} [o] pageSetup's options, and doc (the Document to print from; default the page's)
 * @returns {Promise<{pages: number}>} when the dialog has been asked for (the page count is the PDF layout's, a guide)
 */
export function printTable(table, o) {
  const doc = (o && o.doc) || document, html = printHtml(table, o), n = layout(table, o).pages.length;
  return new Promise((resolve, reject) => {
    const f = doc.createElement('iframe');
    f.setAttribute('aria-hidden', 'true'); f.setAttribute('tabindex', '-1');
    f.style.cssText = 'position:fixed;right:0;bottom:0;width:0;height:0;border:0;visibility:hidden';
    f.onload = () => {
      try { const w = f.contentWindow; w.focus(); w.print(); } catch (e) { f.remove(); reject(e); return; }
      resolve({ pages: n });
      doc.defaultView.setTimeout(() => f.remove(), 60000);
    };
    f.srcdoc = html;
    doc.body.appendChild(f);
  });
}
