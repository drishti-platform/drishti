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
/* The historical state of a view: it shows the past, not the present. The as-of value comes from outside (drishti-core's AsOf control
   publishes asof.changed {value, live, historical, actionsDisabled} on a bus; a ViewModel may also say historical: true). A historical
   view is marked (the class dv-historical, data-historical on its root, a line in the banner naming the moment), and when the value says
   actionsDisabled (a past view is read only) the panels' action buttons and form submits are disabled and a trigger that would write is
   refused with a blocked event {panel, trigger, why: "historical"}; reading (rows, marks, controls) goes on. It sits beside the frozen state
   of a deleted view and does not replace it. The view asks nothing of the past: the host reads it (the view's address, the bind) and paints. */
import { h } from '../../drishti-kernel/src/drishti_index.js';
import { ASOF_TOPIC, asOfLabel } from '../../drishti-values/src/drishti_index.js';
import { bus as sharedBus } from '../../drishti-kernel/src/drishti_index.js';

/** The triggers that write (refused in a read-only past view). */
export const WRITING_TRIGGERS = Object.freeze(['action', 'submit', 'row-action', 'menu-action']);

/** One view's historical state. */
export class Historical {
  /**
   * @param {Object} view the ViewHandle
   */
  constructor(view) {
    this.view = view;
    this.on = false;
    this.readOnly = false;
    this.value = null;
    this.off = null;
    const a = view.options.asOf;
    if (a) { this.listen(a === true ? sharedBus : (a.bus || a)); }
  }

  /** @private */
  listen(bus) {
    if (!bus || typeof bus.on !== 'function') { return; }
    this.off = bus.on(ASOF_TOPIC, (e) => { const p = e && e.detail ? e.detail : e; if (p && typeof p === 'object') { this.set(!!p.historical, { value: p.value, actionsDisabled: p.actionsDisabled !== false }); } });
  }

  /**
   * Sets the state.
   * @param {boolean} on
   * @param {{value?: *, actionsDisabled?: boolean}} [o] actionsDisabled default true
   * @returns {boolean} whether it changed
   */
  set(on, o) {
    o = o || {};
    const ro = !!on && o.actionsDisabled !== false, same = this.on === !!on && this.readOnly === ro && JSON.stringify(this.value) === JSON.stringify(o.value === undefined ? null : o.value);
    this.on = !!on;
    this.readOnly = ro;
    this.value = on && o.value !== undefined ? o.value : null;
    if (same) { return false; }
    this.apply();
    this.view.emit('historical', { historical: this.on, value: this.value, actionsDisabled: this.readOnly });
    return true;
  }

  /** Paints the state on the view (after each build, and when it changes). @returns {void} */
  apply() {
    const v = this.view, root = v.root, ctx = v.ctx;
    root.classList.toggle('dv-historical', this.on);
    if (this.on) { root.setAttribute('data-historical', 'true'); } else { root.removeAttribute('data-historical'); }
    if (v.screen && v.screen.banner) {
      const old = v.screen.banner.querySelector('.dv-asof');
      if (old) { old.remove(); }
      if (this.on) {
        let words = 'A past view';
        try { if (this.value !== null && this.value !== undefined) { words = 'A past view · ' + asOfLabel(this.value); } } catch (e) { /* an unreadable value: the plain words */ }
        v.screen.banner.insertBefore(h(ctx.doc, 'div', { cls: 'dv-banner dv-asof dv-t-warn', attrs: { role: 'status' } }, [words + (this.readOnly ? ' · read only' : '')]), v.screen.banner.firstChild);
      }
    }
    if (v.frames) { v.frames.forEach((f) => { if (f.panel && f.panel.select === 'multi' && f.past !== this.readOnly) { f.draw(f.panel); } }); }     // select: multi: no checkboxes and no bulk bar in a past view
    root.querySelectorAll('.dv-panel-acts button, .dv-form button[type="submit"]').forEach((b) => {
      if (this.readOnly) { if (!b.disabled) { b.disabled = true; b.setAttribute('data-historical-off', ''); } } else if (b.hasAttribute('data-historical-off')) { b.disabled = false; b.removeAttribute('data-historical-off'); }
    });
  }

  /**
   * Whether a trigger is refused now (and says so as an event).
   * @param {?string} panel
   * @param {string} trigger
   * @returns {boolean}
   */
  blocks(panel, trigger) {
    if (!this.readOnly || WRITING_TRIGGERS.indexOf(trigger) < 0) { return false; }
    this.view.emit('blocked', { panel: panel === null || panel === undefined ? null : String(panel), trigger: trigger, why: 'historical' });
    return true;
  }

  /** Stops listening. @returns {void} */
  stop() { if (this.off) { this.off(); this.off = null; } }
}
