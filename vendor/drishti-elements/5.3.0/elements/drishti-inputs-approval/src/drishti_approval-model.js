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
/* The approval panel's state without a page: the request's risky paths resolved against the payload (a path that is not there is listed as
   such, never skipped), the payload flattened into tree rows, the approvals normalised (a void one carries its reason), the deadline, and
   the words a host's actions get a key from. Pure: no DOM. The hash is an opaque string the host gave: nothing here changes or recomputes it. */
import { tx } from '../../drishti-kernel/src/drishti_index.js';
import { getPath, changes } from '../../drishti-inputs-forms/src/drishti_index.js';

/** The states an earlier approval may be in. */
export const APPROVAL_STATES = Object.freeze(['approved', 'void', 'rejected']);

/**
 * One earlier decision on the request.
 * @typedef {Object} ApprovalEntry
 * @property {string} who
 * @property {(number|string)} [at]
 * @property {('approved'|'void'|'rejected')} state
 * @property {string} [reason]
 */
/**
 * A request put to someone to decide.
 * @typedef {Object} ApprovalRequest
 * @property {string} subject what is being decided, in words
 * @property {*} payload the whole proposal (JSON)
 * @property {import('./drishti_schema.js').FieldSchema} [schema] when given (and the panel has `check`), the person may edit the payload
 * @property {string} hash an opaque string given by the host (a digest of what is shown), sent back unchanged with the decision
 * @property {string[]} [risky] paths into the payload to check first ("legs[1].notional")
 * @property {Array<{label: string, text: string, tone?: string}>} [context] further cells
 * @property {(number|string)} [deadline] ISO text or milliseconds since the epoch
 * @property {ApprovalEntry[]} [approvals]
 * @property {boolean} [mayApproveOwnEdit] true: the person who edited may also take the main action (default false)
 */

/**
 * A time as milliseconds, or null.
 * @param {*} v
 * @returns {?number}
 */
export function deadlineMs(v) {
  if (v === undefined || v === null || v === '') { return null; }
  const n = typeof v === 'number' ? v : Date.parse(v);
  return isNaN(n) ? null : n;
}

/**
 * Each risky path with its value, or "not in the request" when the payload has nothing there.
 * @param {*} payload
 * @param {string[]} paths
 * @returns {Array<{path: string, present: boolean, value: *}>}
 */
export function riskyFields(payload, paths) {
  return (paths || []).map((p) => {
    let v; try { v = getPath(payload, p); } catch (e) { v = undefined; }
    return { path: p, present: v !== undefined, value: v };
  });
}

/**
 * The payload as rows of a tree (every object and array a row with its children after it), each marked when its path is risky.
 * @param {*} payload
 * @param {string[]} [risky]
 * @returns {Array<{path: string, key: string, depth: number, value: *, branch: boolean, risky: boolean, size: number}>}
 */
export function payloadRows(payload, risky) {
  const bad = new Set(risky || []), rows = [], isObj = (v) => v !== null && typeof v === 'object' && !(v && v.$masked);
  const walk = (v, path, key, depth) => {
    const branch = isObj(v), size = branch ? Object.keys(v).length : 0;
    rows.push({ path: path, key: key, depth: depth, value: v, branch: branch, risky: bad.has(path), size: size });
    if (branch) { Object.keys(v).forEach((k) => walk(v[k], Array.isArray(v) ? path + '[' + k + ']' : (path ? path + '.' : '') + k, Array.isArray(v) ? '[' + k + ']' : k, depth + 1)); }
  };
  if (isObj(payload)) { Object.keys(payload).forEach((k) => walk(payload[k], Array.isArray(payload) ? '[' + k + ']' : k, Array.isArray(payload) ? '[' + k + ']' : k, 0)); } else { walk(payload, '', '', 0); }
  return rows;
}

/**
 * The approvals as the panel lists them: a void one says "void: <reason>", an amended request voids every earlier one on screen only.
 * @param {ApprovalEntry[]} list
 * @param {boolean} [amended] the person edited the request here: every earlier approval is void: amended
 * @returns {Array<{who: string, at: *, state: string, text: string, void: boolean}>}
 */
export function approvalRows(list, amended) {
  return (list || []).map((a) => {
    const state = amended && a.state === 'approved' ? 'void' : a.state, reason = amended && a.state === 'approved' ? 'amended' : a.reason;
    return { who: String(a.who), at: a.at, state: state, void: state === 'void', text: state === 'void' ? 'void: ' + (reason || tx('no reason given')) : state + (reason ? ': ' + reason : '') };
  });
}

/**
 * The letter that triggers each action (the first letter of its label when unique among the actions and not one of the panel's own keys).
 * @param {Array<{id: string, label: string}>} actions
 * @param {string[]} [taken] letters the panel uses (E, J, K)
 * @returns {Object<string, string>} action id to a lower-case letter
 */
export function actionKeys(actions, taken) {
  const count = {}, own = new Set((taken || ['e', 'j', 'k']).map((x) => x.toLowerCase()));
  actions.forEach((a) => { const c = String(a.label || '').charAt(0).toLowerCase(); count[c] = (count[c] || 0) + 1; });
  const out = {};
  actions.forEach((a) => { const c = String(a.label || '').charAt(0).toLowerCase(); if (c && /[a-z0-9]/.test(c) && count[c] === 1 && !own.has(c)) { out[a.id] = c; } });
  return out;
}

/**
 * What an amendment changed: the leaf changes and the two JSON texts (for a diff).
 * @param {*} before
 * @param {*} after
 * @returns {{rows: Array<{path: string, old: *, value: *}>, before: string, after: string}}
 */
export function amendment(before, after) {
  return { rows: changes(before, after), before: JSON.stringify(before, null, 2), after: JSON.stringify(after, null, 2) };
}
