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
/* The as-of value, without the control: the topic, the value of the present, the one form of a value, whether it is a past, two values equal,
   its words and the headers a call sends. Pure functions, no document: they run in Node, in a worker and on a server. The control that shows
   a value (AsOf) is drishti-app's; the screens that only read one (a view, a grid, a call) need no control. */
/** The topic the control publishes on. */
export const ASOF_TOPIC = 'asof.changed';
/** The value of the present. */
export const LIVE = 'live';

/** A calendar date as text, YYYY-MM-DD (the one test of it: the as-of's date, a filled series). */
export const ISO_DATE = /^\d{4}-\d{2}-\d{2}$/;
const DATE = ISO_DATE;
const INSTANT = /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}(?::\d{2}(?:\.\d{1,3})?)?Z$/;

/**
 * The one form of an as-of value: "live", or an object with the keys it has (date, instant, position). A date string or an instant string
 * stands for itself; null, undefined and an empty object mean live.
 * @param {*} v
 * @returns {(string|{date: string, instant: string, position: string})}
 * @throws {Error} for a malformed date or instant, or a key that is not one of the three
 */
export function normalizeAsOf(v) {
  if (v === null || v === undefined || v === LIVE || v === '') { return LIVE; }
  if (typeof v === 'string') { return normalizeAsOf(DATE.test(v) ? { date: v } : { instant: v }); }
  if (typeof v !== 'object') { throw new Error('asOf: a value is "live" or {date, instant, position}'); }
  const out = {};
  Object.keys(v).forEach((k) => {
    if (v[k] === undefined || v[k] === null || v[k] === '') { return; }
    if (k !== 'date' && k !== 'instant' && k !== 'position') { throw new Error('asOf: no key ' + k + ' (the keys are date, instant, position)'); }
    out[k] = String(v[k]);
  });
  if (out.date && (!DATE.test(out.date) || isNaN(Date.parse(out.date + 'T00:00:00Z')))) { throw new Error('asOf: the date ' + out.date + ' is not YYYY-MM-DD'); }
  if (out.instant && (!INSTANT.test(out.instant) || isNaN(Date.parse(out.instant)))) { throw new Error('asOf: the instant ' + out.instant + ' is not an ISO UTC time (2026-11-27T16:00:00Z)'); }
  return Object.keys(out).length ? out : LIVE;
}

/**
 * Whether the value is a past view (anything but live).
 * @param {*} v
 * @returns {boolean}
 */
export function isHistorical(v) { return normalizeAsOf(v) !== LIVE; }

/**
 * Whether two values are the same.
 * @param {*} a
 * @param {*} b
 * @returns {boolean}
 */
export function asOfEquals(a, b) { return JSON.stringify(normalizeAsOf(a)) === JSON.stringify(normalizeAsOf(b)); }

/**
 * The value in words: "Live", "As of 2026-11-27", "As of 2026-11-27 16:00 UTC", "As of position 4812" (more than one key: joined by "and").
 * @param {*} v
 * @returns {string}
 */
export function asOfLabel(v) {
  const n = normalizeAsOf(v);
  if (n === LIVE) { return 'Live'; }
  const parts = [];
  if (n.date) { parts.push(n.date); }
  if (n.instant) { parts.push(n.instant.replace('T', ' ').replace(/(:\d{2})(?::\d{2}(?:\.\d+)?)?Z$/, '$1 UTC')); }
  if (n.position) { parts.push('position ' + n.position); }
  return 'As of ' + parts.join(' and ');
}

const MONTHS = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];

/**
 * The value as a person says it, for a time strip and an announcement: "Live", "6 Nov 2026", "6 Nov 2026 16:00 UTC", "position 4812". No "As of": the
 * sentence around it says that.
 * @param {*} v
 * @returns {string}
 */
export function asOfWords(v) {
  const n = normalizeAsOf(v);
  if (n === LIVE) { return 'Live'; }
  const day = (d) => { const p = d.split('-'); return Number(p[2]) + ' ' + MONTHS[Number(p[1]) - 1] + ' ' + p[0]; };
  const parts = [];
  if (n.date) { parts.push(day(n.date)); }
  if (n.instant) { parts.push(day(n.instant.slice(0, 10)) + ' ' + n.instant.slice(11, 16) + ' UTC'); }
  if (n.position) { parts.push('position ' + n.position); }
  return parts.join(' and ');
}

/**
 * The headers a call carries for a value, named by the host: {date: 'X-As-Of', instant: 'X-Known-At', position: 'X-Position'}. A key the
 * value lacks, or the host did not name, sends nothing; live sends nothing.
 * @param {*} v
 * @param {{date: string, instant: string, position: string}} names
 * @returns {Object<string, string>}
 */
export function asOfHeaders(v, names) {
  const n = normalizeAsOf(v), out = {};
  if (n === LIVE) { return out; }
  Object.keys(n).forEach((k) => { if (names && names[k]) { out[names[k]] = n[k]; } });
  return out;
}
