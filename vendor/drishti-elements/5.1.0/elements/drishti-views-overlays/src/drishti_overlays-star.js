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
/* The star menu (contract 1.6: the Sutra's `bookmarks` and the effect `apply-bookmark`): ONE menu of a page's saved views in the page header, never a row of buttons.
   The button names it and says whether it is open (aria-haspopup, aria-expanded); Arrow keys, Home and End move, Enter and Space choose, Escape and a press outside
   close it and give the focus back. A bookmark applied runs the host effect `analytic.apply-bookmark` (the host applies it: the Sutra holds the bookmark); Save the
   current view hands the host the view state (every state value as text) under a new name, and nothing is kept in the browser. The current one is marked. */
import { h, buttonEl, isObject } from '../../drishti-kernel/src/drishti_index.js';
import { say } from '../../drishti-views-core/src/drishti_index.js';

import { asList as list } from '../../drishti-kernel/src/drishti_index.js';

const OPEN = new WeakMap();

/**
 * Opens (or closes, when open) the star menu under its button.
 * @param {Object} handle the ViewHandle
 * @param {HTMLElement} button
 * @param {{list?: {name: string, label?: string}[], current?: string, save?: boolean, onSave?: function({name: string, state: Object}): *, onApply?: function(string): *}} spec
 * @returns {void}
 */
export function starMenu(handle, button, spec) {
  if (OPEN.has(button)) { OPEN.get(button)('toggle'); return; }
  const ctx = handle.ctx, doc = ctx.doc, root = button.getRootNode ? button.getRootNode() : doc, saved = list(spec.list).filter((b) => isObject(b) && typeof b.name === 'string');
  const ul = h(doc, 'ul', { cls: 'dv-menu dv-star-menu', attrs: { role: 'menu', 'aria-label': say(ctx.messages, 'bookmarks') } });
  const item = (label, attrs, run, cls) => {
    const b = buttonEl(doc, { cls: 'dv-menu-item' + (cls ? ' ' + cls : ''), text: label, attrs: Object.assign({ role: 'menuitem', tabindex: '-1' }, attrs) });
    b.addEventListener('click', () => { close(true); run(); });
    ul.appendChild(h(doc, 'li', { attrs: { role: 'none' } }, [b]));
    return b;
  };
  const items = saved.map((b) => item(b.label || b.name, { 'data-bookmark': b.name, role: 'menuitemradio', 'aria-checked': spec.current === b.name ? 'true' : 'false' }, () => {
    handle.emit('bookmark', { action: 'apply', name: b.name });
    if (typeof spec.onApply === 'function') { spec.onApply(b.name); } else { handle.runHost('analytic.apply-bookmark', { name: b.name }, { panel: null, trigger: 'bookmark' }); }
  }, spec.current === b.name ? 'dv-star-on' : ''));
  if (!saved.length) { ul.appendChild(h(doc, 'li', { cls: 'dv-star-none', text: say(ctx.messages, 'bookmarkNone'), attrs: { role: 'none' } })); }
  if (spec.save) {
    const sv = item('+ ' + say(ctx.messages, 'bookmarkSave'), { 'data-bookmark-save': '' }, () => {
      const out = { name: say(ctx.messages, 'bookmarkNew', { n: saved.length + 1 }), state: handle.state.values() };
      handle.emit('bookmark', { action: 'save', name: out.name, state: out.state });
      if (typeof spec.onSave === 'function') { spec.onSave(out); }
    }, 'dv-star-save');
    items.push(sv);
  }
  const move = (to) => { if (items.length) { items[(to + items.length) % items.length].focus(); } };
  ul.addEventListener('keydown', (e) => {
    const at = items.findIndex((x) => x === (root.activeElement || doc.activeElement));
    if (e.key === 'ArrowDown') { e.preventDefault(); move(at + 1); } else if (e.key === 'ArrowUp') { e.preventDefault(); move(at < 0 ? -1 : at - 1); }
    else if (e.key === 'Home') { e.preventDefault(); move(0); } else if (e.key === 'End') { e.preventDefault(); move(-1); }
    else if (e.key === 'Escape') { e.preventDefault(); e.stopPropagation(); close(true); } else if (e.key === 'Tab') { close(false); }
  });
  const away = (e) => { if (!ul.contains(e.target) && e.target !== button && !button.contains(e.target)) { close(false); } };
  function close(refocus) {
    if (refocus === 'toggle') { refocus = true; }
    root.removeEventListener('pointerdown', away, true);
    ul.remove();
    OPEN.delete(button);
    button.setAttribute('aria-expanded', 'false');
    if (refocus) { button.focus(); }
  }
  OPEN.set(button, close);
  button.parentNode.appendChild(ul);
  button.setAttribute('aria-expanded', 'true');
  root.addEventListener('pointerdown', away, true);
  if (items.length) { items[0].focus(); } else { ul.setAttribute('tabindex', '-1'); ul.focus(); }
}
