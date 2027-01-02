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
/* The rules of the upload list that need no page (Elements 5.3; Rachana level 1.13, 2.21.4): a server reply kept to the five facts a page
   may read, why a reply is refused, the most files, the name endings of an accept list, a size as words, the size ceiling, the zone's line and a card's state in words. */
import { tx } from '../../drishti-kernel/src/drishti_index.js';
import { plainText } from './drishti_runs-model.js';

/**
 * A reply kept to {handle, name, bytes, mediaType, checks}; everything else (a hash above all) is dropped.
 * @param {Object} reply
 * @returns {{handle: string, name: string, bytes: number, mediaType: string, checks: Array<{name: string, ok: boolean, words: string}>}}
 */
export function replyFacts(reply) {
  const r = reply && typeof reply === 'object' ? reply : {};
  const n = Number(r.bytes);
  return {
    handle: plainText(r.handle), name: plainText(r.name), bytes: Number.isFinite(n) && n >= 0 ? n : 0, mediaType: plainText(r.mediaType),
    checks: (Array.isArray(r.checks) ? r.checks : []).filter((c) => c && typeof c === 'object')
      .map((c) => ({ name: plainText(c.name), ok: c.ok === true, words: plainText(c.words) })),
  };
}

/**
 * Why a reply's file is not a value: '' or the failed checks' words; null when it is accepted.
 * @param {{handle: string, checks: Array}} facts
 * @returns {?string}
 */
export function refusedWords(facts) {
  const bad = facts.checks.filter((c) => !c.ok);
  if (bad.length) { return bad.map((c) => c.words || c.name).filter(Boolean).join('; '); }
  return facts.handle ? null : '';
}

/**
 * The most files a field holds: a whole number from 1; anything else is 1.
 * @param {*} multiple
 * @returns {number}
 */
export function maxFiles(multiple) {
  const n = Math.trunc(Number(multiple));
  return Number.isFinite(n) && n > 1 ? n : 1;
}

/**
 * The name endings of an accept list (media types are the server's to check).
 * @param {string[]} [accept]
 * @returns {string[]}
 */
export function endings(accept) {
  return (Array.isArray(accept) ? accept : []).map(plainText).filter((e) => e.charAt(0) === '.');
}

/**
 * A size in words: 512 B, 1.5 KB, 2 GB.
 * @param {number} bytes
 * @returns {string}
 */
export function sizeText(bytes) {
  const units = ['B', 'KB', 'MB', 'GB', 'TB'];
  let n = Number(bytes), i = 0;
  if (!Number.isFinite(n) || n < 0) { return ''; }
  while (n >= 1000 && i < units.length - 1) { n /= 1000; i++; }
  return (i ? Math.round(n * 10) / 10 : n) + ' ' + units[i];
}

/**
 * The size ceiling in bytes: a whole number above 0; anything else is none (0).
 * @param {*} maxBytes
 * @returns {number}
 */
export function limitBytes(maxBytes) {
  const n = Math.trunc(Number(maxBytes));
  return Number.isFinite(n) && n > 0 ? n : 0;
}

/**
 * The zone's line under its title: ".jsonl, .gz or .zip · up to 2 GB · 4 files at most"; each part only when it applies.
 * @param {string[]} ends the accepted endings
 * @param {number} limit the size ceiling in bytes (0: none)
 * @param {number} max the most files
 * @returns {string}
 */
export function zoneHint(ends, limit, max) {
  const parts = [];
  if (ends.length) { parts.push(ends.length === 1 ? ends[0] : tx('{some} or {last}', { some: ends.slice(0, -1).join(', '), last: ends[ends.length - 1] })); }
  if (limit) { parts.push(tx('up to {size}', { size: sizeText(limit) })); }
  parts.push(max > 1 ? tx('{n} files at most', { n: max }) : tx('one file'));
  return parts.join(' \u00b7 ');
}

/**
 * A card's state in words: sending (with its percent), done, failed (a check failed) or refused.
 * @param {('sending'|'done'|'failed'|'refused')} kind
 * @param {number} [percent]
 * @returns {string}
 */
export function stateWords(kind, percent) {
  if (kind === 'sending') { return tx('Uploading {n} %', { n: Number(percent) || 0 }); }
  return kind === 'done' ? tx('Ready') : kind === 'failed' ? tx('Checks failed') : tx('Refused');
}
