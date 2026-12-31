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
/* An action's menu (contract 1.5, ActionView.menu): the entries are actions of their own, each with its own words, confirm, requires and disabled. The menu opens under
   its button (aria-haspopup, aria-expanded), Arrow keys, Home and End move, Enter and Space choose, Escape and a click outside close it and give the focus back. A disabled
   entry shows its words and runs nothing. A chosen entry runs as a row's action does (trigger menu-action). */
import { h, buttonEl, isObject } from '../../drishti-kernel/src/drishti_index.js';
import { say, iconInto } from '../../drishti-views-core/src/drishti_index.js';

const OPEN = new WeakMap();

/**
 * Opens (or closes, when open) the menu of an action under its button.
 * @param {Object} handle the ViewHandle
 * @param {string} panelId the panel the action belongs to
 * @param {Object} a the ActionView with a menu
 * @param {HTMLElement} button
 * @returns {void}
 */
export function menu(handle, panelId, a, button) {
  if (OPEN.has(button)) { OPEN.get(button)('toggle'); return; }
  const ctx = handle.ctx, doc = ctx.doc, root = button.getRootNode ? button.getRootNode() : doc;
  const entries = (Array.isArray(a.menu) ? a.menu : []).filter((e) => isObject(e) && typeof e.label === 'string');
  const ul = h(doc, 'ul', { cls: 'dv-menu', attrs: { role: 'menu', 'aria-label': say(ctx.messages, 'menuOf', { label: a.label }) } });
  const items = entries.map((e) => {
    const why = typeof e.disabled === 'string' && e.disabled, allowed = !why && (typeof e.requires !== 'string' || !e.requires || ctx.allowed(e.requires));
    const b = buttonEl(doc, { cls: 'dv-menu-item' + (e.tone ? ' dv-t-' + e.tone : ''), text: e.label, attrs: { role: 'menuitem', tabindex: '-1', 'data-action': String(e.id), 'aria-disabled': allowed ? null : 'true' } });
    iconInto(ctx, b, e.icon);
    const li = h(doc, 'li', { attrs: { role: 'none' } }, [b]);
    if (why) { const note = h(doc, 'span', { cls: 'dv-why', text: why, attrs: { id: ctx.uid('why-m' + Math.random().toString(36).slice(2, 7)) } }); b.setAttribute('aria-describedby', note.id); b.title = why; li.appendChild(note); }
    b.addEventListener('click', () => {
      if (!allowed) { return; }
      close(true);
      const go = () => ctx.fire(panelId, 'menu-action', { id: String(e.id), effects: Array.isArray(e.effects) ? e.effects : [] });
      if (e.confirm === true || (typeof e.confirm === 'string' && e.confirm)) { ctx.ask(typeof e.confirm === 'string' ? e.confirm : say(ctx.messages, 'sure', { label: e.label })).then((ok) => { if (ok) { go(); } }); } else { go(); }
    });
    ul.appendChild(li);
    return b;
  });
  const move = (to) => { if (items.length) { items[(to + items.length) % items.length].focus(); } };
  ul.addEventListener('keydown', (e) => {
    const at = items.indexOf(doc.activeElement) >= 0 ? items.indexOf(doc.activeElement) : items.findIndex((x) => x === (root.activeElement || null));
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
  if (items.length) { items[0].focus(); }
}
