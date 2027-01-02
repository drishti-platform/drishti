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
/* The board, drawn: columns of cards (and lanes as horizontal bands), each cell a scroll window of fixed-height cards (only the cards in view are
   made: 10,000 cards are a spacer and a dozen nodes). The header's count is the host's when given. The board changes nothing itself: a move
   (the keyboard: M, the arrows, Enter; or a drag) only raises `move`, and the card stays until the host's transaction moves it. A restricted
   title or chip is the one restricted chip. The table alternative lists every card. */
import { h, announce, EventBus, tx } from '../../drishti-kernel/src/drishti_index.js';
import { isMasked, maskChip, maskText } from '../../drishti-values/src/drishti_index.js';
import { DENSITIES } from '../../drishti-visual/src/drishti_index.js';
import { toneClass } from '../../drishti-views-core/src/drishti_index.js';
import { BoardModel, OTHER } from './drishti_board-model.js';

/** Every event the board emits (on board.on, and as drishti:board-<name> on its host). */
export const BOARD_EVENTS = Object.freeze(['select', 'move']);

/** The words the board says; a host passes `words` to say them its own way. */
export const BOARD_WORDS = Object.freeze({ cards: 'cards', loaded: 'loaded', shown: 'shown', other: 'Other', table: 'The cards as a table', get empty() { return tx('No cards'); }, leftOut: 'not in a listed column', moved: '{title} moved to {column}',
  movedMany: '{n} cards moved', moveTo: 'Move {title} to {column}: Enter to move, Escape to cancel', cancelled: 'Move cancelled', raised: 'Move requested: {column}' });

/**
 * The options of the board component.
 * @typedef {Object} BoardOptions
 * @property {Object[]} rows the cards' rows
 * @property {string} [key='id'] the field that identifies a row
 * @property {import('./drishti_board-model.js').BoardColumns} columns which row field says the column, and the columns in order
 * @property {{field: string, order?: string[], labels?: Object<string, string>}} [lanes] horizontal bands
 * @property {{title: string, chips?: Array<(string|{field: string, tone?: string})>, measure?: {field: string, format?: function(*): string}, link?: string}} card which fields draw a card
 * @property {(Object<string, (number|Object<string, number>)>|function(string, ?string): ?number)} [counts] the host's counts per column (or per lane then column)
 * @property {boolean} [paged=false] the rows arrive in pages: a count the host did not give is said to be "loaded"
 * @property {boolean} [move=false] the keyboard and a drag raise `move`
 * @property {('comfortable'|'compact'|'terminal')} [density='compact'] how tight the cards are
 * @property {number} [height=360] the height of a column's scroll window in pixels
 * @property {Object<string, string>} [words] the board's words over BOARD_WORDS
 * @property {string} [label] the name for a screen reader (default "Board")
 * @property {function(): number} [now] the clock (the announcements' pace)
 */

const CARD = { comfortable: 76, compact: 64, terminal: 48 };
const fill = (t, v) => String(t).replace(/\{(\w+)\}/g, (m, k) => (v && v[k] !== undefined ? String(v[k]) : ''));
const textOf = (v) => (v === null || v === undefined ? '' : isMasked(v) ? maskText(v) : Array.isArray(v) ? v.map(textOf).join(', ') : String(v));

/** The board component. */
export class Board {
  /**
   * @param {HTMLElement} host the element it fills
   * @param {BoardOptions} options
   */
  constructor(host, options) {
    if (!host || !host.ownerDocument) { throw new Error('board needs an element to fill'); }
    const o = this.o = Object.assign({ height: 360, label: tx('Board'), now: () => Date.now() }, options);
    if (!o.columns || !Array.isArray(o.columns.order) || !o.columns.field) { throw new Error('board needs columns: {field, order}'); }
    this.card = Object.assign({ title: o.key || 'id' }, o.card || {});
    this.host = host; this.doc = host.ownerDocument; this.win = this.doc.defaultView;
    this.words = Object.assign({}, BOARD_WORDS, o.words || {});
    this.events = new EventBus();
    this.model = new BoardModel({ rows: o.rows, key: o.key, columns: o.columns, lanes: o.lanes, card: this.card, counts: o.counts, otherLabel: this.words.other });
    this.density = DENSITIES.indexOf(o.density) >= 0 ? o.density : 'compact';
    this.cardH = CARD[this.density];
    this.focusId = null; this.selected = null; this.moving = null; this.cells = new Map(); this.movedNow = new Set(); this.told = -Infinity; this.queued = 0; this.timer = 0; this.pending = false;
    this.build();
    this.off = this.model.onChange(() => this.schedule());
    this.draw();
  }

  /** @private */
  emit(name, detail) {
    this.events.emit(name, detail);
    this.host.dispatchEvent(new this.win.CustomEvent('drishti:board-' + name, { detail: detail || {}, bubbles: true, composed: true }));
  }

  /**
   * Listens to an event of BOARD_EVENTS.
   * @param {string} name @param {function(Object): void} fn
   * @returns {function(): void} stops listening
   */
  on(name, fn) {
    if (BOARD_EVENTS.indexOf(name) < 0) { throw new Error('board: no event ' + name + '; the events are ' + BOARD_EVENTS.join(', ')); }
    return this.events.on(name, fn);
  }

  /** @private */
  build() {
    const d = this.doc, o = this.o;
    this.host.textContent = '';
    this.root = h(d, 'div', { cls: 'dv-bd', attrs: { 'data-density': this.density } });
    this.root.style.setProperty('--dv-bd-h', o.height + 'px');
    this.root.style.setProperty('--dv-bd-card', this.cardH + 'px');
    this.scroller = h(d, 'div', { cls: 'dv-bd-scroll', attrs: { role: 'group', 'aria-label': o.label } });
    this.root.appendChild(this.scroller);
    this.status = h(d, 'p', { cls: 'dv-bd-status' });
    this.root.appendChild(this.status);
    this.alt = h(d, 'details', { cls: 'dv-bd-alt' }, [h(d, 'summary', { text: this.words.table })]);
    this.alt.addEventListener('toggle', () => this.drawAlt());
    this.root.appendChild(this.alt);
    this.host.appendChild(this.root);
    this.scroller.addEventListener('keydown', (e) => this.key(e));
    this.scroller.addEventListener('click', (e) => { const c = e.target.closest ? e.target.closest('[data-id]') : null; if (c) { this.select(c.getAttribute('data-id')); } });
  }

  /** @private */
  schedule() {
    if (this.pending) { return; }
    this.pending = true;
    const run = () => { this.pending = false; if (!this.gone) { this.draw(); } };
    if (this.win && this.win.requestAnimationFrame) { this.win.requestAnimationFrame(run); } else { setTimeout(run, 0); }
  }

  /** @private the structure: a header row of columns, then a band per lane of one cell per column */
  draw() {
    const d = this.doc, m = this.model, cols = m.columns(), lanes = m.lanes(), w = this.words;
    const hadId = this.activeId();
    this.scroller.textContent = '';
    this.cells.clear();
    this.root.style.setProperty('--dv-bd-cols', String(cols.length));
    const head = h(d, 'div', { cls: 'dv-bd-heads', attrs: { role: 'presentation' } });
    cols.forEach((c) => {
      const n = m.count(c.value), tag = n.host ? (n.n > n.held ? ' (' + n.held + ' ' + w.shown + ')' : '') : (this.o.paged ? ' ' + w.loaded : '');
      head.appendChild(h(d, 'div', { cls: 'dv-bd-head', attrs: { 'data-column': c.value } }, [h(d, 'span', { cls: 'dv-bd-title', text: c.label }), h(d, 'span', { cls: 'dv-bd-count', text: String(n.n) + tag })]));
    });
    this.scroller.appendChild(head);
    lanes.forEach((l) => {
      const band = h(d, 'div', { cls: 'dv-bd-lane', attrs: { 'data-lane': l.value } });
      if (this.o.lanes) { band.appendChild(h(d, 'div', { cls: 'dv-bd-lanehead', text: l.label || '(none)' })); }
      const row = h(d, 'div', { cls: 'dv-bd-cells' });
      cols.forEach((c) => row.appendChild(this.cell(l, c)));
      band.appendChild(row);
      this.scroller.appendChild(band);
    });
    const n = m.size, left = m.leftOut;
    this.status.textContent = n + ' ' + w.cards + (left ? ', ' + left + ' ' + w.leftOut : '');
    if (!n) { this.scroller.appendChild(h(d, 'p', { cls: 'dv-bd-empty', text: w.empty })); }
    if (hadId) { this.reveal(hadId, true); }
    if (!this.scroller.querySelector('[tabindex="0"]')) { const first = this.scroller.querySelector('.dv-bd-card'); if (first) { first.setAttribute('tabindex', '0'); } }
    this.movedNow.clear();
    if (this.alt.open) { this.drawAlt(); }
    this.markTarget();
  }

  /** @private */
  activeId() {
    const a = this.doc.activeElement;
    return a && a.getAttribute && this.scroller.contains(a) ? a.getAttribute('data-id') : null;
  }

  /** @private one cell: a group named by its column (and lane) and count, a scroll window of cards inside */
  cell(l, c) {
    const d = this.doc, m = this.model, ids = m.ids(l.value, c.value), n = m.count(c.value, this.o.lanes ? l.value : null);
    const name = (this.o.lanes ? l.label + ', ' : '') + c.label + ', ' + n.n + ' ' + this.words.cards;
    const box = h(d, 'div', { cls: 'dv-bd-cell', attrs: { role: 'group', 'aria-label': name, 'data-lane': l.value, 'data-column': c.value } });
    const list = h(d, 'div', { cls: 'dv-bd-list', attrs: { tabindex: '-1' } });
    box.appendChild(list);
    const state = { l: l, c: c, list: list, box: box, ids: ids };
    this.cells.set(l.value + '\u001f' + c.value, state);
    list.addEventListener('scroll', () => this.fillCell(state));
    this.fillCell(state);
    if (this.o.move) {
      box.addEventListener('dragover', (e) => { e.preventDefault(); });
      box.addEventListener('drop', (e) => { e.preventDefault(); if (this.dragId) { this.raise(this.dragId, { column: c.value, lane: l.value }); this.dragId = null; } });
    }
    return box;
  }

  /** @private the cards in the window of a cell */
  fillCell(s) {
    const d = this.doc, ids = s.ids, H = this.cardH, top = s.list.scrollTop || 0, view = Math.min(this.o.height, ids.length * H) || this.o.height;
    const a = Math.max(0, Math.floor(top / H) - 3), b = Math.min(ids.length, Math.ceil((top + view) / H) + 3);
    s.list.textContent = '';
    const ul = h(d, 'ul', { cls: 'dv-bd-ul', attrs: { role: 'list' } });
    ul.style.setProperty('padding-top', a * H + 'px');
    ul.style.setProperty('padding-bottom', (ids.length - b) * H + 'px');
    for (let i = a; i < b; i++) { ul.appendChild(this.cardEl(ids[i], i, ids.length)); }
    s.list.appendChild(ul);
  }

  /** @private */
  cardEl(id, i, n) {
    const d = this.doc, r = this.model.get(id), c = this.card, o = this.o;
    const first = this.focusId === null ? false : this.focusId === id;
    const li = h(d, 'li', { cls: 'dv-bd-card' + (this.selected === id ? ' is-selected' : '') + (this.movedNow.has(id) ? ' dv-bd-moved' : '') + (this.moving && this.moving.id === id ? ' is-moving' : ''),
      attrs: { 'data-id': id, tabindex: first ? '0' : '-1', 'aria-posinset': String(i + 1), 'aria-setsize': String(n), draggable: o.move ? 'true' : null } });
    if (o.move) { li.addEventListener('dragstart', (e) => { this.dragId = id; if (e.dataTransfer) { e.dataTransfer.setData('text/plain', id); } }); }
    const t = r[c.title];
    li.appendChild(isMasked(t) ? maskChip(d, t, { compact: true }) : h(d, 'div', { cls: 'dv-bd-card-title', text: textOf(t) }));
    const chips = h(d, 'div', { cls: 'dv-bd-chips' });
    (c.chips || []).forEach((x) => {
      const f = typeof x === 'string' ? x : x.field, v = r[f];
      if (v === null || v === undefined || v === '') { return; }
      if (isMasked(v)) { chips.appendChild(maskChip(d, v, { compact: true })); return; }
      (Array.isArray(v) ? v : [v]).forEach((one) => chips.appendChild(h(d, 'span', { cls: 'dv-chip ' + (toneClass(typeof x === 'string' ? '' : x.tone) || 'dv-t-muted'), text: textOf(one) })));
    });
    li.appendChild(chips);
    if (c.measure) {
      const v = r[c.measure.field];
      li.appendChild(isMasked(v) ? maskChip(d, v, { compact: true }) : h(d, 'div', { cls: 'dv-bd-measure', text: v === null || v === undefined ? '' : typeof c.measure.format === 'function' ? c.measure.format(v) : String(v) }));
    }
    return li;
  }

  /** @private the card's cell */
  where(id) { const r = this.model.get(id); return r ? this.model.place(r) : null; }

  /**
   * Selects a card (emits select with its row and link).
   * @param {?string} id
   * @returns {void}
   */
  select(id) {
    const r = id === null ? null : this.model.get(id);
    this.selected = r ? String(id) : null; this.focusId = this.selected || this.focusId;
    this.draw();
    if (r) { const f = this.card.link; this.emit('select', { id: String(id), row: r, link: f && r[f] !== undefined ? r[f] : null }); }
  }

  /**
   * Adds, replaces and removes cards; a card whose column changed moves, and it is told once a second at most.
   * @param {{add?: Object[], update?: Object[], remove?: string[]}} t
   * @returns {void}
   */
  applyTransaction(t) {
    const moved = this.model.applyTransaction(t);
    if (!moved.length) { return; }
    const reduced = this.win && this.win.matchMedia && this.win.matchMedia('(prefers-reduced-motion: reduce)').matches;
    if (!reduced) { moved.forEach((x) => this.movedNow.add(x.id)); }
    this.tell(moved);
  }

  /** @param {(Object|function)} c the host's counts @returns {void} */
  setCounts(c) { this.model.setCounts(c); }

  /** @private at most one announcement a second; the rest are counted into the next */
  tell(moved) {
    const t = this.o.now();
    this.queued += moved.length; this.lastMoved = moved[moved.length - 1];
    const say = () => {
      const n = this.queued, last = this.lastMoved, r = this.model.get(last.id);
      this.queued = 0; this.timer = 0; this.told = this.o.now();
      if (!r) { return; }
      const col = this.model.columns().find((c) => c.value === last.to.column), title = textOf(r[this.card.title]);
      announce(n === 1 ? fill(this.words.moved, { title: title, column: col ? col.label : last.to.column }) : fill(this.words.movedMany, { n: n }), { document: this.doc });
    };
    if (t - this.told >= 1000) { say(); } else if (!this.timer) { this.timer = setTimeout(say, Math.max(0, 1000 - (t - this.told))); }
  }

  /** @private */
  key(e) {
    if (e.ctrlKey || e.metaKey || e.altKey) { return; }
    const k = e.key;
    if (this.moving) { e.preventDefault(); this.keyMoving(k); return; }
    const card = e.target.closest ? e.target.closest('[data-id]') : null;
    if (!card) { return; }
    const id = card.getAttribute('data-id');
    if (k === 'Enter') { e.preventDefault(); this.select(id); return; }
    if ((k === 'm' || k === 'M') && this.o.move) { e.preventDefault(); const p = this.where(id); this.moving = { id: id, to: { column: p.column, lane: p.lane } }; this.markTarget(); this.sayTarget(); return; }
    const p = this.where(id), cols = this.model.columns();
    if (!p) { return; }
    const ids = this.model.ids(p.lane, p.column), at = ids.indexOf(id);
    if (k === 'ArrowDown') { e.preventDefault(); if (at + 1 < ids.length) { this.reveal(ids[at + 1]); } } else if (k === 'ArrowUp') { e.preventDefault(); if (at > 0) { this.reveal(ids[at - 1]); } } else if (k === 'Home') { e.preventDefault(); this.reveal(ids[0]); } else if (k === 'End') { e.preventDefault(); this.reveal(ids[ids.length - 1]); } else if (k === 'ArrowRight' || k === 'ArrowLeft') {
      e.preventDefault();
      const step = k === 'ArrowRight' ? 1 : -1;
      for (let i = cols.findIndex((c) => c.value === p.column) + step; i >= 0 && i < cols.length; i += step) {
        const there = this.model.ids(p.lane, cols[i].value);
        if (there.length) { this.reveal(there[Math.min(at, there.length - 1)]); return; }
      }
    }
  }

  /** @private the keys while a move is chosen: arrows pick the column and lane, Enter raises it, Escape cancels */
  keyMoving(k) {
    const mv = this.moving, cols = this.model.columns(), lanes = this.model.lanes();
    if (k === 'Escape') { this.moving = null; this.markTarget(); announce(this.words.cancelled, { document: this.doc }); return; }
    if (k === 'Enter') { const to = mv.to, id = mv.id; this.moving = null; this.markTarget(); this.raise(id, to); this.reveal(id); return; }
    const ci = cols.findIndex((c) => c.value === mv.to.column), li = lanes.findIndex((l) => l.value === mv.to.lane);
    if (k === 'ArrowRight') { mv.to.column = cols[Math.min(cols.length - 1, ci + 1)].value; } else if (k === 'ArrowLeft') { mv.to.column = cols[Math.max(0, ci - 1)].value; } else if (k === 'ArrowDown') { mv.to.lane = lanes[Math.min(lanes.length - 1, li + 1)].value; } else if (k === 'ArrowUp') { mv.to.lane = lanes[Math.max(0, li - 1)].value; } else { return; }
    this.markTarget(); this.sayTarget();
  }

  /** @private */
  sayTarget() {
    const mv = this.moving, r = this.model.get(mv.id), col = this.model.columns().find((c) => c.value === mv.to.column), lane = this.model.lanes().find((l) => l.value === mv.to.lane);
    announce(fill(this.words.moveTo, { title: textOf(r[this.card.title]), column: (col ? col.label : '') + (this.o.lanes && lane ? ', ' + lane.label : '') }), { document: this.doc });
  }

  /** @private the cell a move would land in */
  markTarget() {
    this.cells.forEach((s) => s.box.classList.remove('dv-bd-target'));
    if (!this.moving) { return; }
    const s = this.cells.get(this.moving.to.lane + '\u001f' + this.moving.to.column);
    if (s) { s.box.classList.add('dv-bd-target'); }
  }

  /** @private raises the host's decision: the board changes nothing */
  raise(id, to) {
    const from = this.where(id);
    if (!from || (from.column === to.column && from.lane === to.lane)) { return; }
    announce(fill(this.words.raised, { column: (this.model.columns().find((c) => c.value === to.column) || {}).label || to.column }), { document: this.doc });
    this.emit('move', { id: String(id), from: { column: from.column, lane: from.lane }, to: { column: to.column, lane: to.lane } });
  }

  /** @private scrolls a card into its cell's window and puts the focus on it */
  reveal(id, quiet) {
    const p = this.where(id);
    if (!p) { return; }
    const s = this.cells.get(p.lane + '\u001f' + p.column);
    if (!s) { return; }
    const at = s.ids.indexOf(id), H = this.cardH, top = at * H, st = s.list.scrollTop || 0, view = Math.min(this.o.height, s.ids.length * H);
    if (top < st) { s.list.scrollTop = top; } else if (top + H > st + view) { s.list.scrollTop = top + H - view; }
    this.focusId = id;
    this.fillCell(s);
    const el = s.list.querySelector('[data-id="' + id + '"]');
    this.cells.forEach((x) => { const t = x.list.querySelector('[tabindex="0"]'); if (t && t !== el) { t.setAttribute('tabindex', '-1'); } });
    if (el) { el.setAttribute('tabindex', '0'); if (!quiet || this.doc.activeElement !== el) { el.focus({ preventScroll: true }); } }
  }

  /** @private the text cells of one card for the table */
  cardCells(r) {
    const c = this.card, out = [textOf(r[c.title])];
    (c.chips || []).forEach((x) => out.push(textOf(r[typeof x === 'string' ? x : x.field])));
    if (c.measure) { const v = r[c.measure.field]; out.push(isMasked(v) ? maskText(v) : v === null || v === undefined ? '' : typeof c.measure.format === 'function' ? c.measure.format(v) : String(v)); }
    return out;
  }

  /** @private the table alternative: every card, made when opened */
  drawAlt() {
    const d = this.doc, old = this.alt.querySelector('table');
    if (old) { old.remove(); }
    if (!this.alt.open) { return; }
    const c = this.card, heads = ['Lane', 'Column', 'Title'].concat((c.chips || []).map((x) => typeof x === 'string' ? x : x.field)).concat(c.measure ? ['Measure'] : []);
    const rows = this.model.table((r) => this.cardCells(r)).map((r) => h(d, 'tr', {}, r.map((x) => h(d, 'td', { text: x }))));
    this.alt.appendChild(h(d, 'table', { cls: 'dv-bd-table' }, [h(d, 'thead', {}, [h(d, 'tr', {}, heads.map((x) => h(d, 'th', { text: x, attrs: { scope: 'col' } })))]), h(d, 'tbody', {}, rows)]));
  }

  /** Removes the component's drawing and stops it. @returns {void} */
  destroy() { this.gone = true; if (this.timer) { clearTimeout(this.timer); } if (this.off) { this.off(); } this.host.textContent = ''; }
}
