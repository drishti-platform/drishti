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
/* The submit buttons of a view's controls (contract 1.5, ViewModel.submit): the controls a button applies hold what the reader picks and types, and apply it together when
   the button is pressed or Enter is pressed in one of them, as the server-drawn search and filter forms do. The picks wait in the Controls (`pend`); this applies them in order, the
   last one asking the host's bind (one request for all). With nothing waiting the button asks again with the values now. A button names its controls (`controls`), or applies all of them;
   it sits after the last one it applies. */
import { buttonEl } from '../../drishti-core/src/drishti_index.js';

const handed = (d, text) => (d.kind === 'multi-select' ? (text ? text.split(',') : []) : text);

/** The ids of the controls a button applies, in the order the Controls hold them. */
const idsOf = (ctl, b) => ctl.defs.map((d) => d.id).filter((id) => !b.controls || b.controls.indexOf(id) >= 0);

/**
 * Applies the picks that wait for one button (or, with none, the values now).
 * @param {Object} ctl the view's Controls
 * @param {Object} b the button's {label, controls?}
 * @returns {void}
 */
export function applyPicks(ctl, b) {
  const ids = idsOf(ctl, b), defs = ctl.defs.filter((d) => ids.indexOf(d.id) >= 0), order = defs.filter((d) => ctl.pend.has(d.id));
  if (!order.length) { if (defs.length) { ctl.view.change(defs[0].id, handed(defs[0], ctl.value(defs[0].id))); } return; }
  const picks = order.map((d) => [d, ctl.pend.get(d.id)]);
  picks.forEach(([d]) => ctl.pend.delete(d.id));
  picks.forEach(([d, v], i) => { if (i < picks.length - 1) { ctl.view.takeControl(d.id, handed(d, v)); } else { ctl.view.change(d.id, handed(d, v)); } });
}

/**
 * Draws each button after the last control it applies and answers Enter in a field of its controls.
 * @param {Object} ctl the view's Controls
 * @returns {void}
 */
export function submitBar(ctl) {
  ctl.subs.forEach((b, i) => {
    const ids = idsOf(ctl, b).filter((id) => ctl.ui.has(id));
    if (!ids.length || ctl.ui.get(ids[0]).wrap.parentNode.querySelector('[data-ctl-submit="' + i + '"]')) { return; }
    const last = ctl.ui.get(ids[ids.length - 1]).wrap;
    last.after(buttonEl(ctl.doc, { cls: 'dv-btn dv-ctl-submit', text: String(b.label), attrs: { type: 'submit', 'data-ctl-submit': String(i) }, on: { click: () => applyPicks(ctl, b) } }));
    ids.forEach((id) => ctl.ui.get(id).wrap.addEventListener('keydown', (e) => { if (e.key === 'Enter' && e.target && e.target.localName === 'input') { e.preventDefault(); applyPicks(ctl, b); } }));
  });
}
