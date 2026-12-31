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
/* The answer to a posted form (contract 1.5, FormAnswer {outcome, problems?, effects?, notice?, go?}): the problems shown where they belong (a field's at its field, with
   its words linked to the control; a problem with no field, or a field the form does not have, at the form), the notice the host gave drawn in the view's tray (tone, icon,
   a Dismiss button when it says so), a password field emptied (a secret is never kept or shown back). The effects and `go` are run by the painter (handle.answer). */
import { h, buttonEl, isObject } from '../../drishti-kernel/src/drishti_index.js';
import { say, iconInto, toneClass, formFields } from '../../drishti-views-core/src/drishti_index.js';
import { OverlayManager } from './drishti_overlays-manager.js';
import { asList as list } from '../../drishti-kernel/src/drishti_index.js';


/**
 * A Notice drawn: its icon (the author's, hidden from assistive technology), its words, and a Dismiss button when `dismiss` is true.
 * @param {Object} ctx the painter's context
 * @param {Object} n the Notice {text, tone?, icon?, dismiss?}
 * @param {function(): void} [gone] called when the reader dismisses it
 * @returns {HTMLElement}
 */
export function noticeEl(ctx, n, gone) {
  const doc = ctx.doc, el = h(doc, 'div', { cls: 'dv-notice ' + toneClass(n.tone || 'muted'), attrs: { 'data-tone': String(n.tone || 'muted') } });
  if (typeof n.icon === 'string' && n.icon) { const s = h(doc, 'span', { cls: 'dv-ic', attrs: { 'aria-hidden': 'true' } }); iconInto(ctx, s, n.icon); el.appendChild(s); }
  el.appendChild(h(doc, 'span', { cls: 'dv-notice-t', text: String(n.text === undefined || n.text === null ? '' : n.text) }));
  if (n.dismiss === true) {
    el.appendChild(buttonEl(doc, { cls: 'dv-btn dv-notice-x', text: '\u00d7', attrs: { 'aria-label': say(ctx.messages, 'noticeDismiss') }, on: { click: () => { el.remove(); if (gone) { gone(); } } } }));
  }
  return el;
}

/**
 * Applies a FormAnswer to the form it answers.
 * @param {Object} handle the ViewHandle
 * @param {string} id the form panel's id
 * @param {Object} ans the FormAnswer
 * @returns {void}
 */
export function answer(handle, id, ans) {
  const ctx = handle.ctx, doc = ctx.doc, frame = handle.frames.get(id) || (handle.ovl && handle.ovl.frame(id)), panel = handle.panelOf(id);
  const form = frame && frame.instance && typeof frame.instance.component === 'function' ? frame.instance.component() : null, box = frame ? frame.body.querySelector('.dv-form') : null;
  const fields = new Set(formFields(panel).map((f) => f.id)), errors = {}, notes = {}, loose = [];
  list(ans.problems).filter((p) => isObject(p) && typeof p.message === 'string').forEach((p) => {
    const at = typeof p.field === 'string' && fields.has(p.field) && form ? (p.severity === 'warn' ? notes : errors) : null;
    if (at) { at[p.field] = at[p.field] ? at[p.field] + '; ' + p.message : p.message; } else { loose.push(p); }
  });
  if (box) {
    const old = box.querySelector(':scope > .dv-answer-problems');
    if (old) { old.remove(); }
    if (loose.length) {
      const bad = loose.some((p) => p.severity !== 'warn');
      box.insertBefore(h(doc, 'div', { cls: 'dv-answer-problems ' + (bad ? 'dv-t-bad' : 'dv-t-warn'), attrs: { role: bad ? 'alert' : 'status', 'data-answer': String(ans.outcome) } },
        [h(doc, 'p', { cls: 'dv-answer-h', text: say(ctx.messages, 'answerProblems') }), h(doc, 'ul', {}, loose.map((p) => h(doc, 'li', { text: p.message })))]), box.firstChild);
    }
  }
  if (form) {
    formFields(panel).filter((f) => f.type === 'password').forEach((f) => {              // a secret is never shown back or kept
      form.setField(f.id, undefined);
      const part = form.parts && form.parts.get(f.id);
      if (part && part.input) { part.input.value = ''; }
    });
    form.setErrors(errors);
    form.setNotes(notes);
    const first = Object.keys(errors)[0];
    if (first && ans.outcome === 'refused') { form.focusField(first); } else if (loose.length && box) { const a = box.querySelector(':scope > .dv-answer-problems'); if (a) { a.setAttribute('tabindex', '-1'); a.focus(); } }
  }
  if (isObject(ans.notice) && typeof ans.notice.text === 'string') {
    handle.ovl = handle.ovl || new OverlayManager(handle);
    handle.ovl.notice(noticeEl(ctx, ans.notice));
  }
}

/**
 * A FormAnswer applied (handle.answer): its problems and notice shown, a refused answer runs nothing, a sent or cancelled one runs its effects (the state writes go into the
 * next bind; notify, host, open and close are handed on), and `go` is followed through the route event.
 * @param {Object} handle the ViewHandle
 * @param {string} id the form panel's id
 * @param {*} ans the FormAnswer
 * @param {Object} [where] {panel, trigger, mark}
 * @returns {Promise<{effects: Object[], problems: Object[], state: Object<string, *>, outcome: string}>}
 */
export async function apply(handle, id, ans, where) {
  const a = isObject(ans) ? ans : { outcome: 'sent' }, refused = a.outcome === 'refused';
  const problems = list(a.problems).filter((p) => isObject(p) && typeof p.message === 'string');
  where = where || { panel: id, trigger: 'submit', mark: 0 };
  handle.emit('answer', { panel: id, outcome: a.outcome, problems: problems, notice: a.notice || null });
  try { answer(handle, id, a); } catch (x) { handle.emit('error', { code: 'view.answer', error: x }); }
  if (refused) { return { effects: [], problems: problems.map((p) => ({ code: 'RCH-5003', message: p.message, severity: p.severity || 'error' })), state: handle.state.values(), outcome: 'refused' }; }
  const done = handle.state.run(list(a.effects).filter(isObject));
  await handle.land(done, where, []);
  if (isObject(a.go)) { handle.emit('route', { route: a.go, from: 'answer' }); }
  return { effects: done.ran, problems: [], state: handle.state.values(), outcome: String(a.outcome || 'sent') };
}
