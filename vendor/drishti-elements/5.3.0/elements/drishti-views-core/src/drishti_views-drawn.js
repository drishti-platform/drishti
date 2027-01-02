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
/* Drawn table cells (layout.place[<panel>].draw: a column's header label to how its cells are drawn): the producer's text read as a
   small picture instead of printed. spark: numbers, oldest first, as a sparkline (drishti-core's); bullet: "<ratio> [tone]" as a bar
   filled to the ratio of a limit with the percentage; strip: tone words or 0/1 as a row of marks (a backtest's days, a table's days);
   chip: "<text> [tone]" as a chip; toned: "<text> [tone]" as text in that tone. The text is the server's: it is read defensively, never
   throws, and a text that does not read is printed as it is. Nothing here computes a figure beyond the drawing's geometry. */
import { h, tx } from '../../drishti-kernel/src/drishti_index.js';
import { sparkline } from '../../drishti-visual/src/drishti_index.js';
import { drawCell, cellMask, linkTo, toneClass, DASH } from './drishti_views-cells.js';

/** The presentations of a table panel. */
export const PRESENTS = Object.freeze(['tiles', 'line', 'chips']);

/** The ways a cell can be drawn. */
export const DRAWS = Object.freeze(['spark', 'bullet', 'strip', 'chip', 'toned']);

/** The tone words a drawn cell's text may end with. */
export const DRAW_TONES = Object.freeze(['ok', 'warn', 'bad', 'accent', 'muted', 'pos', 'neg']);

const STRIP_WORDS = ['ok', 'warn', 'bad', 'muted', 'none'];
const words = (t) => (typeof t === 'string' ? t.trim().split(/\s+/).filter(Boolean) : []);
const NUM = /^[+-]?(\d+\.?\d*|\.\d+)(e[+-]?\d+)?$/i;

/**
 * A spark cell's numbers (two or more, every word a number), or null.
 * @param {string} text "1.2 1.4 1.3"
 * @returns {?number[]}
 */
export function parseSpark(text) {
  const w = words(text);
  if (w.length < 2 || !w.every((x) => NUM.test(x))) { return null; }
  const v = w.map(Number);
  return v.every(isFinite) ? v : null;
}

/**
 * A bullet cell's ratio of its limit and its tone, or null.
 * @param {string} text "0.94 warn"
 * @returns {?{ratio: number, tone: ?string}}
 */
export function parseBullet(text) {
  const w = words(text);
  if (!w.length || w.length > 2 || !NUM.test(w[0])) { return null; }
  const ratio = Number(w[0]);
  if (!isFinite(ratio) || ratio < 0) { return null; }
  if (w.length === 2 && DRAW_TONES.indexOf(w[1]) < 0) { return null; }
  return { ratio: ratio, tone: w.length === 2 ? w[1] : null };
}

/**
 * A strip cell's marks (each ok, warn, bad, muted or none; 0 reads muted, 1 reads bad), or null.
 * @param {string} text "0 0 1 0" or "ok ok warn none"
 * @returns {?string[]}
 */
export function parseStrip(text) {
  const w = words(text);
  if (!w.length) { return null; }
  const out = w.map((x) => (x === '0' ? 'muted' : x === '1' ? 'bad' : STRIP_WORDS.indexOf(x) >= 0 ? x : null));
  return out.every(Boolean) ? out : null;
}

/**
 * A chip's (or a toned text's) words and its trailing tone; a text of one tone word is its own words.
 * @param {string} text "Breach bad"
 * @returns {?{text: string, tone: ?string}}
 */
export function parseChip(text) {
  const w = words(text);
  if (!w.length) { return null; }
  const last = w[w.length - 1];
  if (w.length > 1 && DRAW_TONES.indexOf(last) >= 0) { return { text: w.slice(0, -1).join(' '), tone: last }; }
  return { text: w.join(' '), tone: DRAW_TONES.indexOf(last) >= 0 && w.length === 1 ? last : null };
}

/**
 * The words a strip says to a screen reader ("3 of 250 bad, 2 warn").
 * @param {string[]} marks
 * @returns {string}
 */
export function stripWords(marks) {
  const n = (t) => marks.filter((m) => m === t).length, warn = n('warn');
  return n('bad') + ' of ' + marks.length + ' bad' + (warn ? ', ' + warn + ' warn' : '');
}

const SVG_SIZE = { table: 'dv-spark-s', tile: 'dv-spark-m' };

/** @private a sparkline (drishti-core's), stretched to its box, said "from X to Y" */
function spark(doc, values, raw, where) {
  const svg = sparkline(doc, values, undefined, 'dv');
  svg.setAttribute('preserveAspectRatio', 'none');
  svg.setAttribute('class', 'dv-spark ' + (SVG_SIZE[where] || SVG_SIZE.table));
  svg.setAttribute('aria-label', tx('from {x} to {x2}', { x: raw[0], x2: raw[raw.length - 1] }));
  return svg;
}

/**
 * Draws a Cell the way a draw hint asks; a text that does not read is drawn as the plain cell.
 * @param {Object} ctx the paint's context
 * @param {Object} cell the specification's Cell
 * @param {string} how one of DRAWS
 * @param {string} [where='table'] table, tile or line (a chip in a line is a dot and its words)
 * @returns {HTMLElement}
 */
export function drawnCell(ctx, cell, how, where) {
  cell = cell || {};
  if (cellMask(cell)) { return drawCell(ctx, cell, 'span'); }                      // a restricted cell is the one chip, never the producer's text
  const doc = ctx.doc, text = typeof cell.text === 'string' ? cell.text : '';
  let inner = null, tone = cell.tone;
  try {
    if (how === 'spark') {
      const v = parseSpark(text);
      if (v) { inner = spark(doc, v, words(text), where); }
    } else if (how === 'bullet') {
      const b = parseBullet(text);
      if (b) {
        tone = b.tone || cell.tone || 'accent';
        const pct = Math.round(b.ratio * 100) + '%';
        inner = h(doc, 'span', { cls: 'dv-cbul-box' }, [
          h(doc, 'span', { cls: 'dv-cbul', attrs: { role: 'img', 'aria-label': pct + tx(' of the limit') } }, [
            h(doc, 'span', { cls: 'dv-cbul-fill', style: { '--dv-share': String(Math.min(b.ratio, 1)) } }),
            b.ratio > 1 ? h(doc, 'span', { cls: 'dv-cbul-over' }) : null]),
          h(doc, 'span', { cls: 'dv-cbul-pct', text: pct })]);
      }
    } else if (how === 'strip') {
      const s = parseStrip(text);
      if (s) {
        const sq = s.length <= 31;
        inner = h(doc, 'span', { cls: 'dv-tstrip' + (sq ? ' dv-tstrip-sq' : (s.length > 100 ? ' dv-tstrip-fine' : '')), attrs: { role: 'img', 'aria-label': stripWords(s) },
          style: { '--dv-n': String(s.length) } }, s.map((m) => h(doc, 'span', { cls: 'dv-tk dv-tk-' + m })));
      }
    } else if (how === 'chip' || how === 'toned') {
      const c = parseChip(text);
      if (c) {
        tone = c.tone || cell.tone;
        if (how === 'toned') { inner = c.text; } else if (where === 'line') {
          inner = h(doc, 'span', { cls: 'dv-dotted' }, [h(doc, 'span', { cls: 'dv-dot', attrs: { 'aria-hidden': 'true' } }), c.text]);
        } else { inner = h(doc, 'span', { cls: 'dv-chip dv-cchip', text: c.text }); }
      }
    }
  } catch (e) { inner = null; }
  if (inner === null) { return drawCell(ctx, cell, 'span'); }
  const cls = ['dv-cell', 'dv-drawn', 'dv-draw-' + how, toneClass(tone), cell.emphasis ? 'dv-emph' : ''].filter(Boolean).join(' ');
  const content = cell.link && typeof cell.link === 'object' ? linkTo(ctx, cell.link, inner, text || DASH) : inner;
  return h(doc, 'span', { cls: cls, attrs: { 'data-draw': how } }, [content]);
}

/**
 * A panel's draw hints as column places: {index: how} from {header label: how}.
 * @param {?Object} place the panel's layout.place entry
 * @param {string[]} columns the table's header labels
 * @returns {Object<number, string>}
 */
export function drawsOf(place, columns) {
  const out = {}, d = place && place.draw && typeof place.draw === 'object' && !Array.isArray(place.draw) ? place.draw : null;
  if (!d) { return out; }
  (columns || []).forEach((c, i) => { if (Object.prototype.hasOwnProperty.call(d, c) && DRAWS.indexOf(d[c]) >= 0) { out[i] = d[c]; } });
  return out;
}
