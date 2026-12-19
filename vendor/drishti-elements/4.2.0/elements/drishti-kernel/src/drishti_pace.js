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
/** The live redraw rule: one draw per minMs (250), the newest value. @param {function(*)} draw @param {{minMs: number}} [o] @returns {{push: function(*), cancel: function()}} */
export function pace(draw, o) {
  const g = globalThis, d = g.document, gap = (o && o.minMs) || 250, now = (o && o.now) || Date.now;
  let last = -Infinity, val, has = false, on = 0;
  const hid = () => d && d.hidden, raf = (f) => g.requestAnimationFrame ? g.requestAnimationFrame(f) : g.setTimeout(f, 16);
  const go = () => { on = 0; if (!has || hid()) { return; } if (now() - last < gap) { on = raf(go); return; } has = false; last = now(); draw(val); };
  const back = () => { if (has && !on) { go(); } };
  if (d) { d.addEventListener('visibilitychange', back); }
  return {
    push(v) { val = v; has = true; if (!on && !hid()) { go(); } },
    cancel() { has = false; if (d) { d.removeEventListener('visibilitychange', back); } }
  };
}
