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
/* The Shell's first run: the guided setup for an administrator (Place, Add, Grant, Check as four steps, the current one marked, each saying what it
   asks) and the checklist on the empty Home (what is done, what is next, each item a link or a button; an item whose server part is not built is
   said so). The parts draw state they are given; the host decides what is done. */
import { h, buttonEl, safeUrl, tx } from '../../drishti-kernel/src/drishti_index.js';
import { NOT_AVAILABLE } from './drishti_module-model.js';

/**
 * @typedef {Object} SetupStep
 * @property {string} id place, add, grant or check
 * @property {string} title
 * @property {string} about the sentence under the title
 * @property {('done'|'current'|'todo'|'unavailable')} state
 */

/**
 * The four-step strip of the guided setup.
 * @param {Document} doc
 * @param {{steps: SetupStep[], onStep?: function(string): void}} o
 * @returns {HTMLElement}
 */
export function guidedSetup(doc, o) {
  const items = o.steps.map((s, i) => {
    const mark = s.state === 'done' ? '✓' : String(i + 1);
    const el = h(doc, 'li', { cls: 'drishti-setup-step drishti-setup-' + s.state, data: { step: s.id, state: s.state }, attrs: s.state === 'current' ? { 'aria-current': 'step' } : {} }, [
      h(doc, 'span', { cls: 'drishti-chip' + (s.state === 'done' ? ' drishti-ok' : s.state === 'current' ? ' drishti-acc' : ''), attrs: { 'aria-hidden': 'true' }, text: mark }),
      h(doc, 'div', {}, [h(doc, 'b', { text: s.title }), h(doc, 'div', { cls: 'drishti-setup-about', text: s.about }),
        s.state === 'unavailable' ? h(doc, 'div', { cls: 'drishti-setup-unavailable', text: NOT_AVAILABLE + '.' }) : null])]);
    if (o.onStep && s.state !== 'unavailable') { el.addEventListener('click', () => o.onStep(s.id)); }
    return el;
  });
  return h(doc, 'ol', { cls: 'drishti-setup', attrs: { 'aria-label': tx('Setup steps') }, data: { guidedSetup: '1' } }, items);
}

/**
 * @typedef {Object} ChecklistItem
 * @property {string} id
 * @property {string} text
 * @property {boolean} [done]
 * @property {string} [href] where the item goes
 * @property {function(): void} [run] or what it does
 * @property {boolean} [unavailable] the server part is not built yet
 */

/**
 * The checklist card of the empty Home: a title, how far, and the items in order (done ones struck, the first open one marked next).
 * @param {Document} doc
 * @param {{title: string, intro?: string, items: ChecklistItem[]}} o
 * @returns {HTMLElement}
 */
export function firstRunChecklist(doc, o) {
  const done = o.items.filter((i) => i.done).length;
  const nextId = (o.items.find((i) => !i.done && !i.unavailable) || {}).id;
  const lis = o.items.map((i) => {
    let label;
    if (i.href && safeUrl(i.href) && !i.unavailable) { label = h(doc, 'a', { attrs: { href: i.href }, text: i.text }); } else if (i.run && !i.unavailable) { label = buttonEl(doc, { cls: 'drishti-linkbutton', text: i.text, on: { click: () => i.run() } }); } else { label = h(doc, 'span', { text: i.text }); }
    return h(doc, 'li', { cls: 'drishti-check' + (i.done ? ' drishti-check-done' : '') + (i.id === nextId ? ' drishti-check-next' : ''), data: { item: i.id, done: i.done ? 'true' : 'false' } }, [
      h(doc, 'span', { cls: 'drishti-check-box', attrs: { 'aria-hidden': 'true' }, text: i.done ? '✓' : '' }),
      label,
      i.done ? h(doc, 'span', { cls: 'drishti-visually-hidden', text: ' (done)' }) : null,
      i.unavailable ? h(doc, 'span', { cls: 'drishti-check-unavailable', text: NOT_AVAILABLE }) : null,
      i.id === nextId ? h(doc, 'span', { cls: 'drishti-chip drishti-acc', text: 'next' }) : null]);
  });
  return h(doc, 'section', { cls: 'drishti-checklist', attrs: { 'aria-label': o.title }, data: { firstRunChecklist: '1' } }, [
    h(doc, 'h2', { text: o.title }), o.intro ? h(doc, 'p', { cls: 'drishti-checklist-intro', text: o.intro }) : null,
    h(doc, 'p', { cls: 'drishti-checklist-count', text: done + tx(' of ') + o.items.length + tx(' done') }), h(doc, 'ol', {}, lis)]);
}

/**
 * The empty state of the Shell: a name, one headline and what to do, with the actions as links.
 * @param {Document} doc
 * @param {{title: string, body: string, actions?: Array<{label: string, href: string, primary?: boolean}>}} o
 * @returns {HTMLElement}
 */
export function emptyShell(doc, o) {
  return h(doc, 'section', { cls: 'drishti-emptyshell', data: { emptyShell: '1' } }, [
    h(doc, 'h2', { text: o.title }), h(doc, 'p', { text: o.body }),
    h(doc, 'p', { cls: 'drishti-emptyshell-actions' }, (o.actions || []).filter((a) => safeUrl(a.href)).map((a) => h(doc, 'a', { cls: 'drishti-btn' + (a.primary ? ' drishti-primary' : ''), attrs: { href: a.href }, text: a.label })))]);
}
