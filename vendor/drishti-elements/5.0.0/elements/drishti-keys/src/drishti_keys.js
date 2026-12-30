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
/* Keys: one way to name a key press ("Ctrl+Shift+ArrowLeft"), a key map from such names to actions, and the panel keys of the 12-column
   grid shared by layout mode (drishti_layout.js: the arrows move the panel) and the workbench canvas (build/drishti_canvas.js: the arrows
   select a panel and Alt+arrows move it, so a screen reader's and a plain Tab user's arrows keep their meaning). Everything here looks at
   the key and its modifiers only, never at the page, so it runs under Node. */

/** The workbench's scheme of the panel keys. */
export const WORKBENCH = 'workbench';
/** Layout mode's scheme of the panel keys. */
export const LAYOUT = 'layout';

/**
 * A panel key's meaning, or null:
 *   {type: 'span', delta}      width in columns             Shift+Left/Right, - and +
 *   {type: 'height', delta}    height in rows               Shift+Up/Down
 *   {type: 'natural'}          back to the content's height  A
 *   {type: 'move', step}       one place up (-1) or down (+1) in its column
 *   {type: 'column', area}     to the main or the side column
 *   {type: 'hide'}             layout mode: hide or show    H, Delete
 *   {type: 'remove'}           workbench: delete the panel  Delete
 *   {type: 'select', dir}      workbench: 'prev', 'next', 'main', 'side', 'first', 'last' (plain arrows, Home, End)
 * @param {{key: string, shiftKey: boolean, altKey: boolean, ctrlKey: boolean, metaKey: boolean}} e a KeyboardEvent (or its fields)
 * @param {string} scheme LAYOUT or WORKBENCH
 * @returns {?Object}
 */
export function interpretPanelKey(e, scheme) {
  const k = e.key, bench = scheme === WORKBENCH;
  if (e.ctrlKey || e.metaKey) { return null; }
  if (e.shiftKey && !e.altKey) {
    if (k === 'ArrowLeft') { return { type: 'span', delta: -1 }; }
    if (k === 'ArrowRight') { return { type: 'span', delta: 1 }; }
    if (k === 'ArrowUp') { return { type: 'height', delta: -1 }; }
    if (k === 'ArrowDown') { return { type: 'height', delta: 1 }; }
  }
  if (e.shiftKey) { return null; }
  if (k === '-' || k === '_') { return { type: 'span', delta: -1 }; }
  if (k === '+' || k === '=') { return { type: 'span', delta: 1 }; }
  if (k === 'a' || k === 'A') { return { type: 'natural' }; }
  const arrow = { ArrowUp: ['move', -1, 'prev'], ArrowDown: ['move', 1, 'next'], ArrowLeft: ['column', 'main', 'main'], ArrowRight: ['column', 'right', 'side'] }[k];
  if (arrow) {
    if (!bench || e.altKey) { return arrow[0] === 'move' ? { type: 'move', step: arrow[1] } : { type: 'column', area: arrow[1] }; }
    return { type: 'select', dir: arrow[2] };
  }
  if (bench && e.altKey) { return null; }
  if (bench && k === 'Home') { return { type: 'select', dir: 'first' }; }
  if (bench && k === 'End') { return { type: 'select', dir: 'last' }; }
  if (k === 'Delete' || (k === 'Backspace' && bench)) { return { type: bench ? 'remove' : 'hide' }; }
  if (!bench && (k === 'h' || k === 'H')) { return { type: 'hide' }; }
  return null;
}

/** The panel keys as a page knows them (window.Drishti.GridKeys). */
export const GridKeys = Object.freeze({ interpret: interpretPanelKey, WORKBENCH: WORKBENCH, LAYOUT: LAYOUT });

const ALIAS = { Esc: 'Escape', Spacebar: ' ', Left: 'ArrowLeft', Right: 'ArrowRight', Up: 'ArrowUp', Down: 'ArrowDown', Del: 'Delete' };
function keyPart(k) {
  k = ALIAS[k] || k;
  if (k === ' ') { return 'Space'; }
  return k.length === 1 ? k.toUpperCase() : k;
}

/**
 * A key press as one name: modifiers in the order Ctrl, Alt, Shift, Meta, then the key ("Ctrl+Shift+ArrowLeft", "Space", "A").
 * "Mod" in a key map stands for Ctrl, or Meta on a Mac.
 * @param {{key: string, ctrlKey: boolean, altKey: boolean, shiftKey: boolean, metaKey: boolean}} e
 * @returns {string}
 */
export function keyName(e) {
  const k = keyPart(e.key || '');
  const mods = [];
  if (e.ctrlKey && k !== 'Control') { mods.push('Ctrl'); }
  if (e.altKey && k !== 'Alt') { mods.push('Alt'); }
  if (e.shiftKey && k !== 'Shift') { mods.push('Shift'); }
  if (e.metaKey && k !== 'Meta') { mods.push('Meta'); }
  return mods.concat([k]).join('+');
}

/**
 * A name written by a person ("shift+left", "Mod+C") in keyName's form.
 * @param {string} name
 * @param {{mac: boolean}} [o] mac: Mod is Meta (default: Ctrl)
 * @returns {string}
 */
export function normalizeKey(name, o) {
  const parts = String(name).split('+').map((p) => p.trim()).filter(Boolean);
  const key = parts.pop() || '';
  const set = {};
  parts.forEach((p) => {
    const l = p.toLowerCase();
    if (l === 'mod') { set[o && o.mac ? 'Meta' : 'Ctrl'] = 1; }
    else if (l === 'ctrl' || l === 'control') { set.Ctrl = 1; }
    else if (l === 'alt' || l === 'option') { set.Alt = 1; }
    else if (l === 'shift') { set.Shift = 1; }
    else if (l === 'meta' || l === 'cmd' || l === 'command') { set.Meta = 1; }
    else { throw new Error('normalizeKey: no modifier ' + p + ' in ' + name); }
  });
  const lk = key.toLowerCase();
  const named = { left: 'ArrowLeft', right: 'ArrowRight', up: 'ArrowUp', down: 'ArrowDown', esc: 'Escape', escape: 'Escape', space: 'Space',
    enter: 'Enter', tab: 'Tab', home: 'Home', end: 'End', pageup: 'PageUp', pagedown: 'PageDown', delete: 'Delete', backspace: 'Backspace', f2: 'F2' };
  const k = named[lk] || keyPart(key);
  return ['Ctrl', 'Alt', 'Shift', 'Meta'].filter((m) => set[m]).concat([k]).join('+');
}

/**
 * A key map: names (in any case, "Mod" for Ctrl or Cmd) to actions; the returned function gives a key press's action, or undefined.
 * @param {Object<string, *>} bindings for example {'Mod+C': 'copy', 'Shift+ArrowDown': 'extendDown'}
 * @param {{mac: boolean}} [o]
 * @returns {function(KeyboardEvent): *}
 * @example const act = keymap({'Mod+A': 'selectAll'}); act({key: 'a', ctrlKey: true})   // 'selectAll'
 */
export function keymap(bindings, o) {
  const m = {};
  Object.keys(bindings).forEach((k) => { m[normalizeKey(k, o)] = bindings[k]; });
  return (e) => m[keyName(e)];
}

/** The scopes of a key registry, most specific first: a dialog's keys beat a panel's, a panel's a screen's, a screen's the page's. */
export const KEY_SCOPES = Object.freeze(['dialog', 'panel', 'screen', 'global']);

const TYPING = /^(INPUT|TEXTAREA|SELECT)$/;
function typingIn(t) { return !!t && (TYPING.test(t.tagName || '') || t.isContentEditable === true || (t.getAttribute && t.getAttribute('contenteditable') === 'true')); }
function ancestorAttr(t, attr) {
  const out = [];
  for (let n = t; n && n.getAttribute; n = n.parentNode) { const v = n.getAttribute(attr); if (v) { out.push(...v.split(/\s+/)); } }
  return out;
}

/**
 * @typedef {Object} KeyBinding
 * @property {string} id the binding's name, unique in the registry ("palette.open")
 * @property {(string|string[])} keys one or more key names; a name is a chord ("Mod+K", "Shift+ArrowLeft") or a sequence of chords
 *   separated by spaces ("G P": press G, then P)
 * @property {string} [scope='global'] dialog, panel, screen or global (the registry's own list): the most specific active scope wins
 * @property {string} [area=''] a part of the page the binding belongs to; it fires only where the event's target sits inside an element
 *   with data-keys-area="<area>" (or where the host's areaOf says so). No area: everywhere
 * @property {string} [group] the heading of its row in a keys sheet and a palette
 * @property {string} [description] what it does, in words (a binding without one is not listed to a person)
 * @property {function(KeyboardEvent): boolean} [when] a condition; false lets the next binding or the browser have the key
 * @property {function(KeyboardEvent): void} run what it does
 * @property {boolean} [typing=false] fires while a text field has the focus (by default a key typed into a field is the field's)
 * @property {boolean} [capture=false] heard before the page's own handlers
 */

/**
 * The key registry: every key a page, a panel or a dialog binds is registered here with its scope, so a clash is found at once (a second
 * claim of a chord in one scope and area throws, naming both ids), the most specific scope wins, and one list() feeds a keys sheet and the
 * command palette. Chords and sequences ("G P") with a time-out between presses. It looks at the key events it is given; install() lends
 * it a document's. Nothing here names a host's keys.
 */
export class Keys {
  /**
   * @param {{mac: boolean, timeout: number, scopes: string[], areaOf: function(Event): string}} [o] mac: Mod is Meta; timeout: ms between the
   *   presses of a sequence (default 1000); scopes: the scope names, most specific first (default KEY_SCOPES; the last is always active);
   *   areaOf: the area an event is in (default: the nearest data-keys-area above its target)
   */
  constructor(o) {
    this.o = Object.assign({ mac: false, timeout: 1000, scopes: KEY_SCOPES.slice() }, o);
    this.items = [];
    this.on = new Set();          // scopes entered with enter()
    this.pending = [];            // the chords of a sequence pressed so far
    this.timer = 0;
    this.removers = [];
  }

  /**
   * Registers a binding; the function returned unregisters it.
   * @param {KeyBinding} b
   * @returns {function(): void}
   * @throws {Error} when the id is taken, a scope is unknown, or a key is already claimed in the same scope and area (names both ids)
   */
  register(b) {
    if (!b || !b.id || typeof b.run !== 'function') { throw new Error('keys: a binding needs an id and a run function'); }
    if (this.items.some((x) => x.id === b.id)) { throw new Error('keys: the binding ' + b.id + ' is registered already'); }
    const scope = b.scope || 'global', area = b.area || '';
    if (this.o.scopes.indexOf(scope) < 0) { throw new Error('keys: ' + b.id + ' names the scope ' + scope + ', which is not one of ' + this.o.scopes.join(', ')); }
    const raw = Array.isArray(b.keys) ? b.keys : [b.keys];
    if (!raw.length || raw.some((k) => !k)) { throw new Error('keys: ' + b.id + ' needs at least one key'); }
    const seqs = raw.map((k) => String(k).trim().split(/\s+/).map((c) => normalizeKey(c, this.o)));
    const rec = { id: b.id, def: b, scope: scope, area: area, seqs: seqs, names: seqs.map((s) => s.join(' ')) };
    this.items.forEach((x) => {
      if (x.scope !== scope || x.area !== area) { return; }
      x.seqs.forEach((xs) => seqs.forEach((s) => {
        const n = Math.min(xs.length, s.length);
        if (xs.slice(0, n).join(' ') === s.slice(0, n).join(' ')) {
          throw new Error('keys: ' + b.id + ' and ' + x.id + ' both claim ' + (xs.length === s.length ? s.join(' ') : xs.length < s.length ? xs.join(' ') + ' (the start of ' + s.join(' ') + ')' : s.join(' ') + ' (the start of ' + xs.join(' ') + ')')
            + ' in the ' + scope + ' scope' + (area ? ', area ' + area : ''));
        }
      }));
    });
    this.items.push(rec);
    return () => { this.items = this.items.filter((x) => x !== rec); };
  }

  /**
   * What is registered, for a keys sheet and the palette: one row per binding in registration order ({id, keys (as written: "Ctrl+K",
   * "G then P"), scope, area, group, description, typing}).
   * @returns {Array<{id: string, keys: string[], scope: string, area: string, group: string, description: string, typing: boolean}>}
   */
  list() {
    return this.items.map((x) => ({ id: x.id, keys: x.names.map((n) => n.split(' ').join(' then ')), scope: x.scope, area: x.area, group: x.def.group || '',
      description: x.def.description || '', typing: !!x.def.typing }));
  }

  /**
   * Makes a scope active (a dialog opened, a panel focused); the function returned leaves it. The last scope (global) is always active; a
   * scope is also active for an event whose target sits inside an element with data-keys-scope="<scope>".
   * @param {string} scope
   * @returns {function(): void}
   */
  enter(scope) { this.on.add(scope); return () => { this.on.delete(scope); }; }

  /**
   * Gives a key event to the registry; true when a binding ran (or a sequence is waiting for its next press).
   * @param {KeyboardEvent} e
   * @param {boolean} [capturing] the event is in the capture phase (only bindings that asked for capture run) or the bubble phase
   * @returns {boolean}
   */
  handle(e, capturing) {
    const name = keyName(e);
    if (/^(Control|Alt|Shift|Meta)$/.test(e.key || '')) { return false; }
    const typing = typingIn(e.target), scopes = this.o.scopes, last = scopes[scopes.length - 1];
    const inScopes = ancestorAttr(e.target, 'data-keys-scope');
    const area = this.o.areaOf ? this.o.areaOf(e) : (ancestorAttr(e.target, 'data-keys-area')[0] || '');
    const seq = this.pending.concat([name]);
    const fits = (x) => (!x.def.capture) === !capturing && (x.area === '' || x.area === area) && (!typing || x.def.typing)
      && (x.scope === last || this.on.has(x.scope) || inScopes.indexOf(x.scope) >= 0);
    const hits = [], more = [];
    this.items.forEach((x) => {
      if (!fits(x)) { return; }
      x.seqs.forEach((s) => {
        if (s.length < seq.length || s.slice(0, seq.length).join(' ') !== seq.join(' ')) { return; }
        (s.length === seq.length ? hits : more).push(x);
      });
    });
    const order = (x) => scopes.indexOf(x.scope);
    hits.sort((a, b) => order(a) - order(b));
    const winner = hits.find((x) => !x.def.when || x.def.when(e));
    if (winner) {
      this.reset();
      winner.def.run(e);
      return true;
    }
    if (more.length) {
      this.pending = seq;
      clearTimeout(this.timer);
      this.timer = setTimeout(() => this.reset(), this.o.timeout);
      if (e.preventDefault) { e.preventDefault(); }
      return true;
    }
    if (this.pending.length) {
      this.reset();
      return this.handle(e, capturing);
    }
    return false;
  }

  /**
   * Forgets a half-pressed sequence.
   * @returns {void}
   */
  reset() { this.pending = []; clearTimeout(this.timer); this.timer = 0; }

  /**
   * Listens to a document's key presses (bindings that asked for capture before the page's handlers, the others after, unless a handler
   * already called preventDefault); the function returned stops.
   * @param {(Document|Window|Element)} target
   * @returns {function(): void}
   */
  install(target) {
    const cap = (e) => { this.handle(e, true); };
    const bub = (e) => { if (!e.defaultPrevented) { this.handle(e, false); } };
    target.addEventListener('keydown', cap, true);
    target.addEventListener('keydown', bub, false);
    const off = () => { target.removeEventListener('keydown', cap, true); target.removeEventListener('keydown', bub, false); this.reset(); };
    this.removers.push(off);
    return off;
  }

  /**
   * Stops listening everywhere and forgets every binding.
   * @returns {void}
   */
  dispose() { this.removers.splice(0).forEach((f) => f()); this.items = []; this.on.clear(); this.reset(); }
}

/**
 * A new key registry.
 * @param {Object} [o] see Keys
 * @returns {Keys}
 */
export function createKeys(o) { return new Keys(o); }
