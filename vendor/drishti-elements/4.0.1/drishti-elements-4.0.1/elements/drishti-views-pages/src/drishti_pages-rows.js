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
/* The actions of a table's rows (contract 1.5, Row.actions): each an ActionView already resolved for its row, drawn as buttons in the row's last cell. A click asks first
   when the action has a confirm, then hands the row's effects to the painter exactly as a panel's action does (trigger row-action). requires and a past view disable them
   as they do a panel's action. */
import { h, buttonEl } from '../../drishti-kernel/src/drishti_index.js';
import { say, iconInto, disabledWords } from '../../drishti-views-core/src/drishti_index.js';

/**
 * @param {Object} ctx the painter's context
 * @param {string} panelId
 * @param {HTMLElement} td the row's last cell
 * @param {Object[]} actions the row's ActionViews
 * @returns {void}
 */
export function rowActions(ctx, panelId, td, actions) {
  const doc = ctx.doc, past = !!(ctx.readOnly && ctx.readOnly());
  const wrap = h(doc, 'span', { cls: 'dv-ra-set', attrs: { role: 'group', 'aria-label': say(ctx.messages, 'rowActions') } });
  (Array.isArray(actions) ? actions : []).filter((a) => a && typeof a === 'object' && typeof a.label === 'string').forEach((a) => {
    const why = typeof a.disabled === 'string' && a.disabled, allowed = !why && (typeof a.requires !== 'string' || !a.requires || ctx.allowed(a.requires)), menu = Array.isArray(a.menu) && a.menu.length && allowed && !past;
    const b = buttonEl(doc, { cls: 'dv-btn dv-ra-btn' + (a.tone ? ' dv-t-' + a.tone : ''), text: a.label, attrs: { 'data-action': String(a.id), disabled: allowed && !past ? null : '', 'data-historical-off': allowed && past ? '' : null } });
    iconInto(ctx, b, a.icon);
    if (menu) { b.setAttribute('aria-haspopup', 'menu'); b.setAttribute('aria-expanded', 'false'); }
    b.addEventListener('click', () => {
      if (menu) { ctx.menu(panelId, a, b); return; }
      const go = () => ctx.fire(panelId, 'row-action', { id: String(a.id), effects: Array.isArray(a.effects) ? a.effects : [] });
      if (a.confirm === true || (typeof a.confirm === 'string' && a.confirm)) { ctx.ask(typeof a.confirm === 'string' ? a.confirm : say(ctx.messages, 'sure', { label: a.label })).then((ok) => { if (ok) { go(); } }); } else { go(); }
    });
    wrap.appendChild(menu ? h(doc, 'span', { cls: 'dv-menu-wrap' }, [b]) : disabledWords(ctx, b, why));
  });
  if (wrap.firstChild) { td.appendChild(wrap); }
}
