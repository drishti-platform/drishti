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
/* The marks an answer carries. The server's own are {partial, thinned, thinnedIn, thinnedOut, method, rule, cap, rowsSeen, cut, reason, why, order, asOf, staleSince (epoch ms), count, highlighted (labels)}, in
   the answer's `marks` (/pivot/chart, /pivot/rows, the m4 detail); the page adds {version: {epoch, seq}, historical, stale, liveOnly, asOfNotices} beside
   them. They are read as given: the browser never infers a mark from the rows it holds, and the server's `cut`, `rule` and `why` are words shown as
   given, never re-worded. A panel shows them in its status line. An official or sign-off figure is refused when an answer is partial or thinned, never
   cut (C1). The data-quality summary of the data behind an answer, `marks.quality` = {state, warn, fail, notRun, held, runAt, holds: [{id, reason,
   placedBy, placedAt, rule}], issues, links: {issues, page}, columns, columnWords}, is read as given too (qualityOf). Pure functions. */

/** The names of the server's marks: the only place this library spells them (a renamed mark is one line). */
export const MARK_NAMES = Object.freeze({
  partial: 'partial', thinned: 'thinned', thinnedIn: 'thinnedIn', thinnedOut: 'thinnedOut', method: 'method', rule: 'rule', cap: 'cap', rowsSeen: 'rowsSeen',
  cut: 'cut', reason: 'reason', why: 'why', order: 'order', asOf: 'asOf', staleSince: 'staleSince', count: 'count', highlighted: 'highlighted'
});

const text = (x) => (typeof x === 'string' ? x : null);
const count = (x) => (typeof x === 'number' ? x : null);
const labels = (x) => (Array.isArray(x) ? x.map(String) : []);
const num = (x) => (typeof x === 'number' && x > 0 ? x : 0);

/**
 * The data-quality summary of an answer, normalised and frozen, or null when the answer carries none.
 * @param {?Object} q the server's `marks.quality`
 * @returns {?Readonly<{state: ?string, warn: number, fail: number, notRun: number, held: boolean, runAt: ?string, holds: {id: ?string, reason: ?string, placedBy: ?string, placedAt: ?string, rule: ?string}[], issues: number, links: {issues: ?string, page: ?string}, columns: string[], columnWords: Object<string, string>}>}
 */
export function qualityOf(q) {
  if (!q || typeof q !== 'object') { return null; }
  const links = q.links && typeof q.links === 'object' ? q.links : {}, words = q.columnWords && typeof q.columnWords === 'object' ? q.columnWords : {};
  const columnWords = {};
  Object.keys(words).forEach((k) => { if (typeof words[k] === 'string') { columnWords[k] = words[k]; } });
  return Object.freeze({
    state: text(q.state), warn: num(q.warn), fail: num(q.fail), notRun: num(q.notRun), held: q.held === true, runAt: text(q.runAt),
    holds: (Array.isArray(q.holds) ? q.holds : []).filter((x) => x && typeof x === 'object')
      .map((x) => Object.freeze({ id: text(x.id), reason: text(x.reason), placedBy: text(x.placedBy), placedAt: text(x.placedAt), rule: text(x.rule) })),
    issues: num(q.issues), links: Object.freeze({ issues: text(links.issues), page: text(links.page) }), columns: labels(q.columns), columnWords: Object.freeze(columnWords)
  });
}

/**
 * The marks of an answer, normalised and frozen.
 * @param {?Object} a an answer: the server's marks in `a.marks` (or the same names flat on `a`), and {version, historical, stale, liveOnly, asOfNotices?} on `a`
 * @returns {Readonly<{version: ?{epoch: number, seq: number}, partial: boolean, cap: ?number, rowsSeen: ?number, cut: ?string, reason: ?string, why: ?string, order: ?string, thinned: boolean, thinnedIn: ?number, thinnedOut: ?number, method: ?string, rule: ?string, asOf: ?string, staleSince: ?number, count: ?number, highlighted: string[], historical: boolean, stale: boolean, liveOnly: boolean, notices: string[], quality: ?Object}>} quality: qualityOf(marks.quality)
 */
export function marksOf(a) {
  a = a || {};
  const s = a.marks && typeof a.marks === 'object' ? a.marks : a, N = MARK_NAMES;
  const v = a.version && typeof a.version === 'object' ? { epoch: a.version.epoch, seq: a.version.seq } : null;
  return Object.freeze({
    version: v,
    partial: !!s[N.partial],
    cap: count(s[N.cap]),
    rowsSeen: count(s[N.rowsSeen]),
    cut: text(s[N.cut]),
    reason: text(s[N.reason]),
    why: text(s[N.why]),
    order: text(s[N.order]),
    thinned: !!s[N.thinned],
    thinnedIn: count(s[N.thinnedIn]),
    thinnedOut: count(s[N.thinnedOut]),
    method: text(s[N.method]),
    rule: text(s[N.rule]),
    asOf: text(s[N.asOf]),
    staleSince: count(s[N.staleSince]),
    count: count(s[N.count]),
    highlighted: labels(s[N.highlighted]),
    historical: !!a.historical,
    stale: !!a.stale,
    liveOnly: !!a.liveOnly,
    notices: Array.isArray(a.asOfNotices) ? a.asOfNotices.map(String) : (Array.isArray(a.notices) ? a.notices.map(String) : []),
    quality: qualityOf(s.quality || a.quality)
  });
}

/**
 * The marks with some fields changed (a stale mark set by the coordinator, a partial mark set by the frame when it windows an entry).
 * @param {Object} marks
 * @param {Object} change
 * @returns {Object}
 */
export function withMarks(marks, change) { return marksOf(Object.assign({}, marks, change)); }

/**
 * Whether two answers are of one snapshot (the same epoch and seq): what makes the figures of one brush agree.
 * @param {?{epoch: number, seq: number}} a
 * @param {?{epoch: number, seq: number}} b
 * @returns {boolean}
 */
export function sameVersion(a, b) { return !!a && !!b && a.epoch === b.epoch && a.seq === b.seq; }

export const nf = (n) => String(Math.round(n)).replace(/\B(?=(\d{3})+(?!\d))/g, ',');

/**
 * The marks in words, for a panel's status line (none when nothing is marked). The server's `cut` and `rule` are the words of a partial and a thinned
 * answer, as given; `why` (and `order`) stay on the marks for a tooltip.
 * @param {Object} m marksOf(...)
 * @returns {string[]}
 */
export function markWords(m) {
  const out = [];
  if (m.liveOnly) { out.push('Live only'); }
  if (m.partial) { out.push(m.cut || (m.rowsSeen !== null && m.cap !== null ? 'Partial: ' + nf(m.cap) + ' of ' + nf(m.rowsSeen) + ' rows' : 'Partial')); }
  if (m.thinned) { out.push(m.rule || (m.thinnedIn !== null && m.thinnedOut !== null ? 'Thinned: ' + nf(m.thinnedIn) + ' points to ' + nf(m.thinnedOut) : 'Thinned')); }
  if (m.stale) { out.push('Stale'); }
  if (m.historical) { out.push('As of a past date'); }
  m.notices.forEach((n) => out.push(n));
  return out;
}

/**
 * Why an official or sign-off figure cannot be taken from this answer, or null when it can: a partial or thinned answer is refused, never cut.
 * @param {Object} m
 * @returns {?string}
 */
export function officialRefusal(m) {
  if (m.partial) { return 'the answer is partial: an official figure is not drawn from it'; }
  if (m.thinned) { return 'the answer is thinned: an official figure is not drawn from it'; }
  if (m.stale) { return 'the answer is stale: an official figure is not drawn from it'; }
  return null;
}
