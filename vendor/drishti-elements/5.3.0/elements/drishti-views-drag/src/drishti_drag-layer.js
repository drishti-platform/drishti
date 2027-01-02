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
/* The drag layer (Elements 5.3; Rachana level 1.13, 2.21.9), drawn "in place": a reader picks an item up (a pointer drag, or a long press
   on a touch screen), the target says what will happen (a line where a row lands, an outline round a new parent or a board cell, a panel
   that says in words whether it takes the item's type), and on release the layer raises one view event: `move`, `reorder` or `drop`. The
   item is then drawn dimmed at its target ("Saving…") until the host answers: answer(panel, key) keeps it there until the host draws its
   data, answer(panel, key, {refused}) sends it back with the server's words on it and Dismiss. Every drag has a keyboard and menu way: M,
   Shift+F10, the menu key, a right click or a long press without moving raise `move-to` {panel, key}, and the host draws "Move to…" from
   the same targets. Escape puts a held item back. The layer changes no data and draws no row: a panel's own painter draws the rows (each
   carrying its key) and calls refresh(id) after each draw, so the marks follow the host's rows. Everything goes in through textContent. */
import { tx, announce } from '../../drishti-kernel/src/drishti_index.js';
import { reorderBefore, takes, eventDetail, opensMenu, lifts } from './drishti_drag-model.js';

const ITEM = '[data-dv-key]';
const NO_LIFT = 'button, a, input, select, textarea, label, summary, [contenteditable="true"], [data-dv-nodrag]';

/**
 * How the layer finds the items of a panel and the places in it.
 * @typedef {Object} DragAdapter
 * @property {string} [items='[data-dv-key]'] the selector of an item
 * @property {function(Element): string} [keyOf] an item's key (default: its data-dv-key)
 * @property {function(Element): string} [labelOf] an item's words (default: its aria-label, else its text, cut to 60)
 * @property {string} [slots] a board's cells: the selector of a cell, which carries data-column and data-lane
 * @property {boolean} [roving=true] the layer moves the focus between items with the arrows (false: the panel's painter does)
 */

/** The drag layer of one painted view. */
export class DragLayer {
  /**
   * @param {Element} root the view's root (every panel is inside it)
   * @param {{emit: function(string, Object): boolean, longPressMs?: number, threshold?: number, edge?: number}} options emit raises a view
   *   event and answers false when a listener cancelled it
   */
  constructor(root, options) {
    this.root = root;
    this.doc = root.ownerDocument;
    this.win = this.doc.defaultView;
    this.o = Object.assign({ longPressMs: 500, threshold: 5, edge: 40 }, options || {});
    this.panels = new Map();            // id -> {id, el, facts, adapter}
    this.moves = new Map();             // panel + key -> {panel, key, label, state: 'pending'|'done'|'refused', words, copy, item, place}
    this.held = null;                   // the gesture under way
    this.hint = this.doc.createElement('span');
    this.hint.hidden = true;
    this.hint.id = 'dv-drag-hint-' + Math.random().toString(36).slice(2, 9);
    this.hint.textContent = tx('Press M or Shift+F10 to move it');
    root.appendChild(this.hint);
    this.on = [];
    const listen = (t, n, fn, opt) => { t.addEventListener(n, fn, opt); this.on.push(() => t.removeEventListener(n, fn, opt)); };
    listen(root, 'pointerdown', (e) => this.down(e));
    listen(root, 'keydown', (e) => this.key(e));
    listen(root, 'contextmenu', (e) => { const it = this.itemAt(e.target); if (it && !this.held) { e.preventDefault(); this.menu(it); } });
    listen(this.doc, 'pointermove', (e) => this.moveTo(e));
    listen(this.doc, 'pointerup', (e) => this.up(e));
    listen(this.doc, 'pointercancel', () => this.drop(true));
    listen(this.doc, 'keydown', (e) => { if (this.held && this.held.lifted && e.key === 'Escape') { e.preventDefault(); this.drop(true); announce(tx('Move cancelled'), { document: this.doc }); } });
    listen(this.doc, 'touchmove', (e) => { if (this.held && this.held.lifted && e.cancelable) { e.preventDefault(); } }, { passive: false });
  }

  /**
   * Registers a panel (or registers it again after its facts changed) and marks its items.
   * @param {string} id
   * @param {Element} el the panel's element
   * @param {Object} facts dragFacts of its PanelView
   * @param {DragAdapter} [adapter]
   * @returns {void}
   */
  panel(id, el, facts, adapter) {
    const a = Object.assign({ items: ITEM, roving: true }, adapter || {});
    this.panels.set(String(id), { id: String(id), el: el, facts: facts, adapter: a });
    el.setAttribute('data-dv-drag-panel', String(id));
    this.refresh(id);
  }

  /**
   * Forgets a panel (it left the view).
   * @param {string} id
   * @returns {void}
   */
  forget(id) { this.panels.delete(String(id)); this.moves.forEach((m, k) => { if (m.panel === String(id)) { this.moves.delete(k); } }); }

  /** @private */
  keyOf(p, it) { return p.adapter.keyOf ? String(p.adapter.keyOf(it)) : String(it.getAttribute('data-dv-key')); }

  /** @private */
  labelOf(p, it) {
    if (p.adapter.labelOf) { return String(p.adapter.labelOf(it)); }
    const t = it.getAttribute('aria-label') || String(it.textContent || '').replace(/\s+/g, ' ').trim();
    return t.length > 60 ? t.slice(0, 59) + '\u2026' : t;
  }

  /** @private the panel an element is in */
  panelAt(node) {
    for (let n = node; n && n !== this.root.parentNode; n = n.parentNode) {
      if (n.getAttribute && n.getAttribute('data-dv-drag-panel') !== null) { return this.panels.get(n.getAttribute('data-dv-drag-panel')) || null; }
    }
    return null;
  }

  /** @private the item an element is in, with its panel */
  itemAt(node) {
    const p = this.panelAt(node);
    if (!p || !node || !node.closest) { return null; }
    const el = node.closest(p.adapter.items);
    return el && p.el.contains(el) ? { p: p, el: el, key: this.keyOf(p, el) } : null;
  }

  /** @private the items of a panel in the order shown (the layer's own copies left out) */
  items(p) { return Array.from(p.el.querySelectorAll(p.adapter.items)).filter((x) => !x.classList.contains('dv-drag-copy')); }

  /**
   * Marks a panel's items again after its painter drew them: the hint, the focus order, and every move not yet settled (a pending move is
   * dimmed wherever the host drew the row; a refused one carries its words).
   * @param {string} id
   * @returns {void}
   */
  refresh(id) {
    const p = this.panels.get(String(id));
    if (!p) { return; }
    const list = this.items(p), up = lifts(p.facts);
    let tab = null;
    list.forEach((it) => {
      if (up) {
        // the row's own description stays
        const by = (it.getAttribute('aria-describedby') || '').split(/\s+/).filter(Boolean);
        if (!by.includes(this.hint.id)) { by.push(this.hint.id); it.setAttribute('aria-describedby', by.join(' ')); }
        it.setAttribute('aria-keyshortcuts', 'M Shift+F10'); it.classList.add('dv-drag-item');
      }
      if (up && p.adapter.roving) { if (it.getAttribute('tabindex') === '0') { tab = tab || it; } it.setAttribute('tabindex', '-1'); }
    });
    if (up && p.adapter.roving && list.length) { (tab || list[0]).setAttribute('tabindex', '0'); }
    p.el.querySelectorAll('.dv-drag-copy').forEach((c) => c.remove());
    this.moves.forEach((m, id) => {
      if (m.panel !== p.id && m.target !== p.id) { return; }
      // a drop: its copy lives in the target, its item stays in its own panel
      if (m.drop) {
        if (m.target === p.id) { m.copy = m.state === 'pending' ? this.dropCopy(m.drop, m.label) : null; if (m.state === 'done') { this.moves.delete(id); } }
        const at = m.panel === p.id ? list.find((x) => this.keyOf(p, x) === m.key) : null;
        if (at) { if (m.state === 'refused') { this.mark(m, at); } else { m.item = at; } }
        return;
      }
      m.copy = null;
      const it = list.find((x) => this.keyOf(p, x) === m.key);
      if (m.panel === p.id && it) { this.mark(m, it); }
      if (m.state === 'done' && m.panel === p.id) { this.moves.delete(id); }
    });
  }

  /** @private one item drawn as its move's state */
  mark(m, it) {
    m.item = it;
    it.hidden = false;
    it.classList.remove('dv-drag-ghost', 'dv-drag-pending', 'dv-drag-refused');
    it.querySelectorAll('.dv-drag-said').forEach((x) => x.remove());
    it.removeAttribute('aria-busy');
    if (m.state === 'pending') {
      it.classList.add('dv-drag-pending');
      it.setAttribute('aria-busy', 'true');
      this.said(it, tx('Saving\u2026'));
    } else if (m.state === 'refused') {
      it.classList.add('dv-drag-refused');
      const box = this.said(it, m.words ? m.words + ' ' + tx('Back where it was.') : tx('Back where it was.'));
      const x = this.doc.createElement('button');
      x.type = 'button';
      x.className = 'di-btn dv-drag-dismiss';
      x.textContent = tx('Dismiss');
      x.setAttribute('aria-label', tx('Dismiss: {item} was not moved', { item: m.label }));
      x.addEventListener('click', (e) => { e.stopPropagation(); this.dismiss(m.panel, m.key); });
      box.appendChild(x);
    }
  }

  /** @private words on an item (in its last cell for a table row) */
  said(it, words) {
    const s = this.doc.createElement('span');
    s.className = 'dv-drag-said';
    s.textContent = words;
    const cells = it.tagName === 'TR' ? it.children : null;
    (cells && cells.length ? cells[cells.length - 1] : it).appendChild(s);
    return s;
  }

  /**
   * Takes away a refusal's words (its Dismiss does this).
   * @param {string} panel
   * @param {string} key
   * @returns {void}
   */
  dismiss(panel, key) {
    const id = String(panel) + '\u0000' + String(key), m = this.moves.get(id);
    if (!m) { return; }
    this.moves.delete(id);
    if (m.item) { m.item.classList.remove('dv-drag-refused'); m.item.querySelectorAll('.dv-drag-said').forEach((x) => x.remove()); m.item.focus(); }
  }

  // ---- keyboard ---------------------------------------------------------------------------------------------------------------------

  /** @private M / Shift+F10 / menu key: "Move to…"; the arrows move the focus between items */
  key(e) {
    const it = this.itemAt(e.target);
    if (!it || e.target !== it.el || !lifts(it.p.facts)) { return; }
    if (opensMenu(e)) { e.preventDefault(); this.menu(it); return; }
    if (!it.p.adapter.roving || e.ctrlKey || e.altKey || e.metaKey) { return; }
    const list = this.items(it.p), at = list.indexOf(it.el);
    const to = e.key === 'ArrowDown' ? at + 1 : e.key === 'ArrowUp' ? at - 1 : e.key === 'Home' ? 0 : e.key === 'End' ? list.length - 1 : -2;
    if (to === -2) { return; }
    e.preventDefault();
    const next = list[Math.max(0, Math.min(list.length - 1, to))];
    list.forEach((x) => x.setAttribute('tabindex', x === next ? '0' : '-1'));
    next.focus();
  }

  /** @private raises move-to: the host draws "Move to…" */
  menu(it) {
    if (!lifts(it.p.facts)) { return; }
    this.o.emit('move-to', eventDetail('move-to', { panel: it.p.id, key: it.key }));
  }

  // ---- the pointer ------------------------------------------------------------------------------------------------------------------

  /** @private a press on an item: a mouse lifts after a few pixels, a touch after a long press */
  down(e) {
    if (this.held || (e.button !== undefined && e.button !== 0)) { return; }
    const it = this.itemAt(e.target);
    if (!it || !lifts(it.p.facts) || (e.target.closest && e.target.closest(NO_LIFT) && e.target.closest(NO_LIFT) !== it.el)) { return; }
    const touch = e.pointerType === 'touch' || e.pointerType === 'pen';
    this.held = { it: it, x: e.clientX, y: e.clientY, touch: touch, lifted: false, over: null, timer: 0 };
    if (touch) { this.held.timer = this.win.setTimeout(() => this.lift(), this.o.longPressMs); }
  }

  /** @private the item leaves its place: a ghost where it was, its words under the pointer */
  lift() {
    const g = this.held;
    if (!g || g.lifted) { return; }
    g.lifted = true;
    g.timer = 0;
    g.it.el.classList.add('dv-drag-ghost');
    const f = this.doc.createElement('div');
    f.className = 'dv-drag-lift';
    f.setAttribute('aria-hidden', 'true');
    f.textContent = this.labelOf(g.it.p, g.it.el);
    this.root.appendChild(f);
    g.float = f;
    this.root.classList.add('dv-dragging');
    this.place(g.x, g.y);
  }

  /** @private */
  moveTo(e) {
    const g = this.held;
    if (!g) { return; }
    const far = Math.abs(e.clientX - g.x) > this.o.threshold || Math.abs(e.clientY - g.y) > this.o.threshold;
    if (!g.lifted) {
      if (g.touch) { if (far) { this.clearHeld(); } return; }                 // a plain swipe still scrolls
      if (!far) { return; }
      this.lift();
    }
    g.moved = true;
    this.place(e.clientX, e.clientY);
  }

  /** @private where the held item would land under the pointer, drawn */
  place(x, y) {
    const g = this.held;
    if (g.float) { g.float.style.setProperty('--dv-drag-x', x + 'px'); g.float.style.setProperty('--dv-drag-y', y + 'px'); }
    this.edgeScroll(y);
    // inside a shadow root (the painter's <elements-view>) the document answers the host element: ask the root the view is in
    const top = this.root.getRootNode ? this.root.getRootNode() : null, hit = top && typeof top.elementFromPoint === 'function' ? top : this.doc;
    const under = hit.elementFromPoint ? hit.elementFromPoint(x, y) : null;
    const target = this.whereIs(under, x, y);
    this.unmark();
    g.over = target;
    if (!target) { return; }
    if (target.line) { target.line.classList.add(target.after ? 'dv-drag-line-after' : 'dv-drag-line-before'); }
    if (target.into) { target.into.classList.add('dv-drag-into'); }
    if (target.zone) {
      target.zone.classList.add(target.ok ? 'dv-drag-ok' : 'dv-drag-no');
      const w = this.doc.createElement('p');
      w.className = 'dv-drag-zone-words';
      w.textContent = target.words;
      target.zone.appendChild(w);
    }
  }

  /** @private the marks of the last place taken away */
  unmark() {
    const o = this.held && this.held.over;
    if (!o) { return; }
    if (o.line) { o.line.classList.remove('dv-drag-line-before', 'dv-drag-line-after'); }
    if (o.into) { o.into.classList.remove('dv-drag-into'); }
    if (o.zone) { o.zone.classList.remove('dv-drag-ok', 'dv-drag-no'); o.zone.querySelectorAll('.dv-drag-zone-words').forEach((w) => w.remove()); }
  }

  /** @private the page scrolls while the held item is at the edge of the window */
  edgeScroll(y) {
    const h = this.win.innerHeight || 0, e = this.o.edge;
    if (!h || typeof this.win.scrollBy !== 'function') { return; }
    if (y < e) { this.win.scrollBy(0, -Math.ceil((e - y) / 4)); } else if (y > h - e) { this.win.scrollBy(0, Math.ceil((y - (h - e)) / 4)); }
  }

  /** @private the place under the pointer: {name, gesture, line?, after?, into?, zone?, ok?, words?} or null */
  whereIs(under, x, y) {
    const g = this.held, src = g.it.p, f = src.facts;
    const p = under ? this.panelAt(under) : null;
    if (!p) { return null; }
    const overIt = under.closest ? under.closest(p.adapter.items) : null;
    const over = overIt && p.el.contains(overIt) && !overIt.classList.contains('dv-drag-copy') ? overIt : null;
    const half = (el) => { const r = el.getBoundingClientRect ? el.getBoundingClientRect() : null; return r && r.height ? (y - r.top) / r.height : 0.25; };
    if (p === src) {
      if (f.reorder) {
        const keys = this.items(p).map((x) => this.keyOf(p, x)), after = over ? half(over) > 0.5 : true;
        const before = reorderBefore(keys, g.it.key, over ? this.keyOf(p, over) : '', after);
        if (before === null) { return null; }
        const lineAt = over || this.items(p)[keys.length - 1];
        return { name: 'reorder', gesture: { key: g.it.key, before: before }, line: lineAt, after: !over || after };
      }
      if (f.move === 'board' && src.adapter.slots) {
        const cell = under.closest ? under.closest(src.adapter.slots) : null;
        if (!cell || !p.el.contains(cell)) { return null; }
        const to = cell.getAttribute('data-column'), lane = cell.getAttribute('data-lane');
        const from = g.it.el.closest ? g.it.el.closest(src.adapter.slots) : null;
        const before = over && over !== g.it.el ? this.keyOf(p, over) : '';
        if (from === cell && !before) { return null; }
        return { name: 'move', gesture: { key: g.it.key, to: to, lane: lane && lane !== 'null' ? lane : undefined, before: before }, into: cell };
      }
      if (f.move === 'tree') {
        if (over === g.it.el) { return null; }
        if (over) { return { name: 'move', gesture: { key: g.it.key, parent: this.keyOf(p, over) }, into: over }; }
        return { name: 'move', gesture: { key: g.it.key, parent: '' }, into: p.el };
      }
    }
    if (p !== src && f.drag && p.facts.accepts.length) {
      const t = takes(f.drag, p.facts.accepts, tx);
      return { name: t.ok ? 'drop' : null, gesture: { panel: p.id, type: f.drag, key: g.it.key, at: over ? this.keyOf(p, over) : undefined }, zone: p.el, ok: t.ok, words: t.words };
    }
    return null;
  }

  /** @private release: the event, then the item dimmed at its target */
  up() {
    const g = this.held;
    if (!g) { return; }
    if (!g.lifted) { this.clearHeld(); return; }                       // a click or a tap
    const at = g.over;
    this.drop(false);
    if (g.touch && !g.moved) { this.menu(g.it); return; }               // a long press let go without moving: "Move to…"
    if (!at || !at.name) { return; }
    this.raise(at.name, g.it, at.gesture, at);
  }

  /**
   * Raises a gesture as the host would get it from a drag (a host or a test that drives the layer without a pointer, or "Move to…" when
   * the host wants the same pending look): move {key, to, lane?, before?} or {key, parent, before?}, reorder {key, before?}, drop
   * {panel, type, key, at?}.
   * @param {string} panel the panel of the item
   * @param {string} name move, reorder or drop
   * @param {Object} gesture
   * @returns {boolean} false when a listener cancelled it
   */
  gesture(panel, name, gesture) {
    const p = this.panels.get(String(panel));
    if (!p) { return false; }
    const el = this.items(p).find((x) => this.keyOf(p, x) === String(gesture.key));
    return this.raise(name, { p: p, el: el || null, key: String(gesture.key) }, gesture, {});
  }

  /** @private */
  raise(name, it, gesture, at) {
    const detail = eventDetail(name, name === 'drop' ? gesture : Object.assign({ panel: it.p.id }, gesture));
    const label = it.el ? this.labelOf(it.p, it.el) : it.key;
    const place = name === 'drop' ? (this.panels.get(detail.panel) || {}).facts : null;
    if (this.o.emit(name, detail) === false) { return false; }
    announce(tx('Moving {item} to {place}.', { item: label, place: this.placeWords(name, detail, place) }), { document: this.doc });
    const id = it.p.id + '\u0000' + it.key;
    const m = { panel: it.p.id, key: it.key, label: label, state: 'pending', words: '', item: it.el, copy: null };
    this.moves.set(id, m);
    if (name === 'drop') { m.drop = detail; m.target = detail.panel; m.copy = this.dropCopy(detail, label); return true; }
    if (it.el) { this.inPlace(m, it, at); }
    return true;
  }

  /** @private the words of a target for the announcement */
  placeWords(name, d, target) {
    if (name === 'drop') { return target ? target.title : d.panel; }
    if (d.to !== undefined) { return d.to; }
    if (d.parent !== undefined) { return d.parent || tx('the top level'); }
    return d.before ? tx('before {key}', { key: d.before }) : tx('the end');
  }

  /** @private the item drawn dimmed at its target: a copy there, the original hidden (it comes back if the move is refused) */
  inPlace(m, it, at) {
    const copy = this.copyOf(it.el, m.label);
    if (at.line) { if (at.after) { at.line.parentNode.insertBefore(copy, at.line.nextSibling || null); } else { at.line.parentNode.insertBefore(copy, at.line); } }
    else if (at.into && at.into !== it.p.el) {
      const want = at.gesture && at.gesture.before, p = it.p;
      const b = want ? this.items(p).find((x) => this.keyOf(p, x) === want && at.into.contains(x)) : null;
      if (b) { b.parentNode.insertBefore(copy, b); }
      else if (at.into.matches && at.into.matches(p.adapter.items)) { copy.classList.add('dv-drag-child'); at.into.parentNode.insertBefore(copy, at.into.nextSibling || null); }
      else { (at.into.querySelector('ul, ol, [role="list"], tbody') || at.into).appendChild(copy); }
    } else { it.el.parentNode.insertBefore(copy, it.el.nextSibling || null); }
    m.copy = copy;
    it.el.classList.remove('dv-drag-ghost');
    it.el.hidden = true;
  }

  /** @private a drop: a dimmed copy in the target panel until the host draws it (null when the target is not here) */
  dropCopy(d, label) {
    const t = this.panels.get(d.panel);
    if (!t) { return null; }
    const last = this.items(t).pop();
    const copy = this.copyOf(last || null, label);
    if (last) { last.parentNode.insertBefore(copy, last.nextSibling || null); } else { t.el.appendChild(copy); }
    return copy;
  }

  /** @private an element of the item's tag with its words, dimmed and "Saving…" */
  copyOf(el, label) {
    const tag = el ? el.tagName.toLowerCase() : 'div';
    const c = this.doc.createElement(tag === 'tr' || tag === 'li' ? tag : 'div');
    c.className = 'dv-drag-copy dv-drag-pending';
    c.setAttribute('aria-busy', 'true');
    let box = c;
    if (tag === 'tr') { box = this.doc.createElement('td'); box.setAttribute('colspan', String(Math.max(1, el.children.length))); c.appendChild(box); }
    const w = this.doc.createElement('span');
    w.textContent = label;
    const s = this.doc.createElement('span');
    s.className = 'dv-drag-said';
    s.textContent = tx('Saving\u2026');
    box.append(w, s);
    return c;
  }

  /**
   * The host's answer to a move or a reorder. Without a refusal the item stays at its target until the host draws its data (refresh);
   * with one it goes back where it was and carries the server's words and Dismiss. A drop is answered by its item's panel or by the target
   * panel the drop named; a refused drop's copy leaves the target and the item, which never left, carries the words.
   * @param {string} panel
   * @param {string} key
   * @param {{refused?: (string|boolean), words?: string}} [result] refused: the server's words (or true with words)
   * @returns {void}
   */
  answer(panel, key, result) {
    const id = String(panel) + '\u0000' + String(key);
    const m = this.moves.get(id) || [...this.moves.values()].find((x) => x.drop && x.target === String(panel) && x.key === String(key));
    if (!m) { return; }
    const r = result || {};
    if (r.refused) {
      m.state = 'refused';
      m.words = typeof r.refused === 'string' ? r.refused : String(r.words || '');
      if (m.copy) { m.copy.remove(); m.copy = null; }
      if (m.item) { this.mark(m, m.item); }
      announce(m.words ? tx('Not moved: {why}', { why: m.words }) : tx('Not moved.'), { document: this.doc, politeness: 'assertive' });
      return;
    }
    m.state = 'done';
    if (m.copy) { m.copy.classList.remove('dv-drag-pending'); m.copy.removeAttribute('aria-busy'); m.copy.querySelectorAll('.dv-drag-said').forEach((x) => x.remove()); }
    announce(tx('Moved.'), { document: this.doc });
  }

  /**
   * The moves the host has not answered: [{panel, key, state, words}].
   * @returns {Array<{panel: string, key: string, state: string, words: string}>}
   */
  get pending() { return Array.from(this.moves.values()).map((m) => ({ panel: m.panel, key: m.key, state: m.state, words: m.words })); }

  /** @private the gesture ends: the marks, the floating words and the ghost go */
  drop(cancelled) {
    const g = this.held;
    if (!g) { return; }
    this.unmark();
    if (g.float) { g.float.remove(); }
    g.it.el.classList.remove('dv-drag-ghost');
    this.root.classList.remove('dv-dragging');
    this.clearHeld();
    if (cancelled && g.lifted) { g.it.el.focus(); }
  }

  /** @private */
  clearHeld() { if (this.held && this.held.timer) { this.win.clearTimeout(this.held.timer); } this.held = null; }

  /**
   * Takes the layer out of the view.
   * @returns {void}
   */
  destroy() { this.drop(true); this.on.forEach((off) => off()); this.on = []; this.hint.remove(); this.panels.clear(); this.moves.clear(); }
}
