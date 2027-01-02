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
/* The figure tile (a KPI tile): a label, one value, a delta with a tone, and optionally a sparkline, a meter against a limit or any
   visual a host draws. The value is text or a restricted value (the one chip); a delta is told in words as well as an arrow and a colour
   ("up 2.1 against the prior day"), so no meaning rests on colour alone. Notices and a state go under the figure through the shared kits.
   Colours and spacing are css/drishti_figure.css (tokens only). */
import { h, tx } from '../../drishti-kernel/src/drishti_index.js';
import { isMasked } from '../../drishti-values/src/drishti_index.js';
import { maskChip, noticeSlot } from '../../drishti-values/src/drishti_index.js';
import { sparkline } from './drishti_explain.js';

/**
 * @typedef {Object} FigureDelta
 * @property {(number|string)} value the change ("+2.1", 2.1, "1.4%")
 * @property {string} [text] the change as shown, when value is not the words ("+2.1 bp")
 * @property {string} [label] against what ("prior day")
 * @property {('good'|'bad'|'neutral')} [tone] by default from the sign of a number: up good, down bad (goodWhen 'down' flips it)
 * @property {('up'|'down'|'flat')} [direction] by default from the sign
 * @property {('up'|'down')} [goodWhen='up'] which direction is good
 */

/**
 * @typedef {Object} FigureOptions
 * @property {string} label what the figure is ("VaR 99% 1d")
 * @property {*} value the figure (text, a number already shown as text, or a restricted value)
 * @property {string} [unit] shown small after the value ("USD m")
 * @property {FigureDelta} [delta]
 * @property {number[]} [spark] a trend, drawn as a sparkline
 * @property {{value: number, limit: number, label: string}} [meter] the figure against a limit, drawn as a native meter
 * @property {(Node|function(Document): Node)} [visual] a visual the host draws (a bullet bar from drishti-chart)
 * @property {Array<{id: string, text: string, tone: string}>} [notices] the facts about the whole figure ("as of 10:04")
 * @property {string} [href] the tile is a link
 * @property {function(Event): void} [onClick] the tile is a button
 * @property {string} [id]
 */

const ARROW = { up: '▲', down: '▼', flat: '▬' };
const WORD = { up: 'up', down: 'down', flat: 'unchanged' };

/**
 * The tone and direction a delta has, from its own fields or its number's sign.
 * @param {FigureDelta} d
 * @returns {{tone: string, direction: string}}
 */
export function deltaTone(d) {
  const n = typeof d.value === 'number' ? d.value : parseFloat(String(d.value).replace(/[^0-9eE.+-]/g, ''));
  const direction = d.direction || (isNaN(n) || n === 0 ? 'flat' : n > 0 ? 'up' : 'down');
  const good = d.goodWhen || 'up';
  const tone = d.tone || (direction === 'flat' ? 'neutral' : direction === good ? 'good' : 'bad');
  return { tone: tone, direction: direction };
}

/**
 * Draws a figure tile.
 * @param {Document} doc
 * @param {FigureOptions} o
 * @returns {HTMLElement}
 */
export function figure(doc, o) {
  if (!o || !o.label) { throw new Error('figure: a tile needs a label'); }
  const tag = o.href ? 'a' : o.onClick ? 'button' : 'div';
  const attrs = { role: tag === 'div' ? 'group' : null, 'aria-label': tag === 'div' ? o.label : null, href: o.href || null, type: tag === 'button' ? 'button' : null };
  const kids = [h(doc, 'span', { cls: 'drishti-figure-label', text: o.label })];
  const masked = isMasked(o.value);
  const value = h(doc, 'span', { cls: 'drishti-figure-value' }, [masked ? maskChip(doc, o.value, { words: true }) : String(o.value === undefined || o.value === null ? '' : o.value)]);
  if (o.unit) { value.appendChild(h(doc, 'span', { cls: 'drishti-figure-unit', text: ' ' + o.unit })); }
  kids.push(value);
  if (o.delta && !masked) {
    const t = deltaTone(o.delta), shown = o.delta.text || String(o.delta.value);
    kids.push(h(doc, 'span', { cls: 'drishti-figure-delta drishti-figure-' + t.tone, data: { direction: t.direction } }, [
      h(doc, 'span', { cls: 'drishti-figure-arrow', text: ARROW[t.direction], attrs: { 'aria-hidden': 'true' } }),
      h(doc, 'span', { text: shown }),
      h(doc, 'span', { cls: 'drishti-visually-hidden', text: ' (' + WORD[t.direction] + (o.delta.label ? tx(' against ') + o.delta.label : '') + ')' }),
      o.delta.label ? h(doc, 'span', { cls: 'drishti-figure-against', text: ' ' + o.delta.label, attrs: { 'aria-hidden': 'true' } }) : null]));
  }
  if (!masked) {
    if (o.spark && o.spark.length) { kids.push(h(doc, 'span', { cls: 'drishti-figure-visual' }, [sparkline(doc, o.spark, undefined, 'drishti-figure')])); }
    if (o.meter) {
      const m = o.meter;
      kids.push(h(doc, 'span', { cls: 'drishti-figure-visual' }, [h(doc, 'meter', { cls: 'drishti-figure-meter', attrs: { min: 0, max: m.limit, high: m.limit * 0.9, optimum: 0, value: m.value,
        'aria-label': m.label || (o.label + tx(' against its limit')), title: m.value + tx(' of ') + m.limit } })]));
    }
    if (o.visual) { kids.push(h(doc, 'span', { cls: 'drishti-figure-visual' }, [typeof o.visual === 'function' ? o.visual(doc) : o.visual])); }
  }
  if (o.notices && o.notices.length) { kids.push(noticeSlot(doc, o.notices).el); }
  const el = h(doc, tag, { cls: 'drishti-figure' + (masked ? ' drishti-figure-restricted' : ''), attrs: attrs, data: o.id ? { figure: o.id } : null,
    on: o.onClick ? { click: o.onClick } : null }, kids);
  return el;
}
