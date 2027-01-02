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
/* The grid's live mode as one component: LiveSetGrid draws a live result set (a blotter, a FORM or SQL result) in a drishti-grid. It takes a
   snapshot of the rows, then the changes the server streams (merged by key and version, applied as one batched transaction so the changed
   cells tick), tells the server which page the viewer shows (the rows in view and a margin when the set is larger than the grid holds, or
   "all" when it fits), and starts again from a fresh snapshot when the server says resync, when the connection comes back, and when a
   person resumes after Pause. Beside the grid: the record panel (drishti_live-panel.js), grouping with live subtotals (the declaration's
   subtotal columns are summed by difference as rows tick), the tray of the person's changes still waiting (four eyes, on their way to the
   source) and Pivot ›, which hands the same kind, filters, grouping and numbers to the Pivot, refreshing live when the kind is live.
   The page supplies two things and nothing else: api (httpLiveApi, or any object with rows, row, edit, window, history and mine) and channel
   (any object with subscribe(handlers) that answers an unsubscribe function; the console's Drishti.Channel keyed live:<id> is one). */
import { h, announce, url as drishtiUrl, tg } from '../../drishti-kernel/src/drishti_index.js';
import { formatCount } from '../../drishti-values/src/drishti_index.js';
import { selectElement } from '../../drishti-inputs-core/src/drishti_index.js';
import { Grid } from '../../drishti-grid-view/src/drishti_index.js';
import { ROW_KEY, ROW_VERSION, gridRow, gridColumns, pivotLayout, pivotHref, staticSpec, staticApi } from './drishti_live-model.js';
import { RecordPanel, isPending, itemsText, stateWords } from './drishti_live-panel.js';

/** The states the status chip shows. */
export const LIVE_STATES = Object.freeze(['connecting', 'live', 'reconnecting', 'paused', 'ended', 'failed']);

const SNAPSHOT_ROWS = 5000;
/** @private the instant a source went stale, in words (UTC: the same for every reader) */
const staleAt = (ms) => new Date(ms).toISOString().replace('T', ' ').slice(0, 16) + ' UTC';
const WINDOW_DELAY_MS = 200;
const PEEK_HOVER_MS = 450, PEEK_LEAVE_MS = 400, PEEK_PRESS_MS = 500;      // the quick card: the hover delay, the grace after leaving, the long press

/**
 * @typedef {Object} LiveSetOptions
 * @property {Object} spec the declaration as GET /live describes it (id, title, kind, columns, groupBy, subtotals, sort, links, editable,
 *   readOnly, fields, approval, reason, tray)
 * @property {Object} api httpLiveApi's shape
 * @property {{subscribe: function(Object): function(): void}} channel handlers hello, rows, resync, stale ({staleSince: ms|null}), gone, error
 * @property {('wells'|'panel'|'terminal')} [layout='wells']
 * @property {function(string): void} [navigate] where Pivot › goes (default: the page's address is set)
 * @property {function({kind: string, id: string}): ?string} [hrefOf] the host's link hook: where a record of the declaration's kind opens (none: the record panel has no Open link)
 * @property {function(string): Promise<void>} [copy] the clipboard (default: navigator.clipboard)
 * @property {number} [snapshotRows=5000] the most rows held; a larger set is windowed
 * @property {function({title: string, columns: Object[], rows: Object[]}): void} [onChart] when given, a Chart button hands the rows held (as the columns draw them) to it
 * @property {string} [keyField] STATIC MODE: the field that names a row (default: its place)
 * @property {Array<{label: string, run: function(Object): void}>} [rowActions] buttons beside the open record's links (the page decides what they do; given the grid's row)
 * @property {number} [offset=0] the first row read (a page of a larger set: the page's rows tick, the rest of the set is not held)
 * @property {Object[]} [rows] STATIC MODE: plain rows (no api, no channel needed): a result without a record key (an SQL answer, a preview).
 *   The rows are not merged and not edited; the panel shows the row's JSON. The spec may be omitted (the columns come from the rows) or
 *   given as {title, columns}.
 */

/**
 * A live result set in a grid.
 */
export class LiveSetGrid {
  /**
   * @param {HTMLElement} host
   * @param {LiveSetOptions} o
   */
  constructor(host, o) {
    this.host = host;
    this.doc = host.ownerDocument;
    this.static = Array.isArray(o.rows) && !o.api;
    if (this.static) {                                    // static mode: the same grid and panel over rows with no key, nothing merged or edited
      const given = o.spec || {};
      o = Object.assign({}, o, { spec: staticSpec({ rows: o.rows, columns: given.columns, title: given.title, id: given.id, links: given.links }), api: staticApi(o.rows, o.keyField),
        channel: { subscribe: () => () => undefined } });
    }
    this.o = o;
    this.spec = o.spec;
    this.api = o.api;
    this.rows = null;                                     // the grid's window row model once the grid exists
    this.state = 'connecting';
    this.live = false;
    this.paged = false;
    this.stream = null;
    this.hellos = 0;
    this.paused = false;
    this.panel = null;
    this.pending = [];
    this.timer = 0;
    this.stats = { batches: 0, upserts: 0, stale: 0, resyncs: 0 };
    this.build();
  }

  // ---- the frame ----------------------------------------------------------------------------------------------------------------------------
  /** @private the frame: the bar, the grid and the panel, the tray */
  build() {
    const d = this.doc, spec = this.spec;
    this.host.classList.add('dg-liveset');
    this.host.setAttribute('data-live-set', spec.id);
    this.status = h(d, 'span', { cls: 'dg-live-chip', attrs: { role: 'status', 'aria-live': 'polite' }, data: { state: this.state } });
    this.newRows = 0;
    this.newBtn = this.static ? null : h(d, 'button', { cls: 'dg-live-btn dg-live-new', text: tg('0 new'), data: { act: 'new' },
      attrs: { type: 'button', hidden: true, title: tg('Rows that arrived outside this page: go to the newest') }, on: { click: () => this.toNew() } });
    this.pauseBtn = this.static ? null : h(d, 'button', { cls: 'dg-live-btn', text: tg('Pause'), data: { act: 'pause' }, attrs: { type: 'button' }, on: { click: () => this.pause(!this.paused) } });
    this.pivotBtn = this.static ? null : h(d, 'button', { cls: 'dg-live-btn', text: tg('Pivot ›'), data: { act: 'pivot' }, attrs: { type: 'button', title: tg('The same rows, filters and grouping in the Pivot') }, on: { click: () => this.toPivot() } });
    this.chartBtn = this.o.onChart ? h(d, 'button', { cls: 'dg-live-btn', text: tg('Chart'), data: { act: 'chart' }, attrs: { type: 'button', title: tg('Chart these rows') },
      on: { click: () => this.o.onChart({ title: spec.title || spec.id, columns: spec.columns || [], rows: Array.from(this.rows.byId.values()) }) } }) : null;
    this.trayBtn = spec.tray ? h(d, 'button', { cls: 'dg-live-btn', text: tg('My changes (0)'), data: { act: 'tray' }, attrs: { type: 'button', 'aria-expanded': 'false' }, on: { click: () => this.toggleTray() } }) : null;
    const groupable = (spec.columns || []).filter((c) => c.type !== 'number' && c.type !== 'amount' && c.type !== 'list' && c.type !== 'datetime');
    this.groupSel = selectElement(d, { options: [{ value: '', label: tg('No grouping') }].concat(groupable.map((c) => ({ value: c.field, label: c.label || c.field }))), value: (spec.groupBy || [])[0] || '',
      label: tg('Group by'), search: false }, { class: 'dg-live-group' });
    this.groupSel.component.on('change', (e) => this.group(e.value));
    // the controls of the set (the one count, grouping, Chart, Pause, Pivot ›, the tray) are drawn in the grid's own toolbar once the grid exists (one toolbar);
    // until the snapshot has arrived they wait in a bar of their own
    this.items = [this.status, this.newBtn, h(d, 'label', { cls: 'dg-live-lbl' }, ['Group by ', this.groupSel]), this.chartBtn, this.pauseBtn, this.pivotBtn, this.trayBtn].filter(Boolean);
    this.bar = h(d, 'div', { cls: 'dg-live-bar', attrs: { role: 'toolbar', 'aria-label': (spec.title || spec.id) + ' controls' } },
      [h(d, 'strong', { cls: 'dg-live-title', text: spec.title || spec.id }), h(d, 'span', { cls: 'dg-sp' })].concat(this.items));
    this.gridHost = h(d, 'div', { cls: 'dg-live-grid' });
    this.panelHost = h(d, 'aside', { cls: 'dg-live-panel', attrs: { hidden: true, 'aria-label': tg('Record') } });
    this.trayHost = h(d, 'section', { cls: 'dg-live-tray', attrs: { hidden: true, 'aria-label': tg('My pending changes') }, data: { tray: 'true' } });
    // a source system switched off: the page says what it leaves out ("excludes ENDUR (switched off)")
    this.banner = spec.banner ? h(d, 'div', { cls: 'dg-live-banner', attrs: { role: 'status' }, data: { excludes: (spec.excludes || []).join(',') }, text: spec.banner }) : null;
    this.host.append(...[this.bar, this.banner, h(d, 'div', { cls: 'dg-live-split' }, [this.gridHost, this.panelHost]), this.trayHost].filter(Boolean));
  }

  /** @private the status chip */
  setState(s, note) {
    this.state = s;
    this.status.setAttribute('data-state', s);
    const n = this.rows ? this.rows.size : 0, total = this.rows ? this.rows.total : 0;
    const count = (this.paged ? formatCount(n) + ' of ' + formatCount(total) : formatCount(total)) + ' ' + (this.spec.noun || 'rows');
    this.status.textContent = ({ connecting: 'CONNECTING', live: this.live ? 'LIVE' : 'STATIC', reconnecting: 'RECONNECTING', paused: 'PAUSED', ended: 'ENDED', failed: 'FAILED' })[s] + ' · ' + count
      + (note ? ' · ' + note : '') + (this.staleSince === null || this.staleSince === undefined ? '' : ' · STALE since ' + staleAt(this.staleSince));
    this.status.setAttribute('data-rows', total);
    if (this.staleSince === null || this.staleSince === undefined) { this.status.removeAttribute('data-tone'); this.status.removeAttribute('data-stale-since'); }
    else { this.status.setAttribute('data-tone', 'warn'); this.status.setAttribute('data-stale-since', String(this.staleSince)); }
  }

  /**
   * The server's staleSince mark: the chip says "STALE since <time>" in the warn tone; null (the source is fresh again) takes it away. The word is the
   * server's: the grid never decides a source is stale by its own clock.
   * @param {?number} at the instant the source went stale (epoch milliseconds), or null
   * @returns {void}
   */
  setStale(at) {
    this.staleSince = at === undefined ? null : at;
    this.setState(this.state);
  }

  // ---- start and the snapshot -----------------------------------------------------------------------------------------------------------------
  /**
   * Loads the snapshot, draws the grid and follows the stream.
   * @returns {Promise<LiveSetGrid>}
   */
  start() {
    return this.snapshot().then((rows) => {
      const spec = this.spec;
      this.grid = new Grid(this.gridHost, { columns: gridColumns(spec, this.o.hrefOf), rows: rows, getRowId: (r) => r[ROW_KEY], rowModel: 'window', windowKey: ROW_KEY, windowVersion: ROW_VERSION,
        windowRow: gridRow, windowTotal: this.first.total, windowSeq: this.first.seq, layout: this.o.layout || 'wells', density: 'compact', title: spec.title || spec.id,
        label: spec.title || spec.id, rowSelection: 'single', clientAggregation: true, live: { flashMs: 1200 }, toolbarItems: this.items, pivotToggle: false, ribbon: false, quietStatus: true,
        getRowData: (r) => ({ key: r[ROW_KEY] }) });
      this.rows = this.grid.model.rowModel;                           // the rows held, merged by key and version, and the window to tell the server
      if (this.bar) { this.bar.remove(); this.bar = null; }          // its controls are in the grid's toolbar now
      if ((spec.groupBy || []).length) { this.grid.model.setRowGroups(spec.groupBy.slice(0, 1)); }
      // the declaration's own order on the grid too: a row added by a tick takes its place (newest first: on top), not the end
      if (spec.sort && spec.sort.field) { this.grid.model.setSortModel([{ colId: spec.sort.field, sort: spec.sort.descending ? 'desc' : 'asc' }]); }
      this.grid.on('sortChanged', () => this.sendWindow());
      this.grid.on('cellClicked', (c) => { if (c && c.kind === 'leaf' && c.data) { this.open(c.data); } });
      this.wirePeek();
      this.gridHost.addEventListener('scroll', () => this.windowSoon(), true);
      this.off = this.o.channel.subscribe({ hello: (m) => this.onHello(m || {}), rows: (m) => this.onRows(m || {}), resync: () => this.resync('the server asked'),
        stale: (m) => this.setStale(m && m.staleSince !== undefined ? m.staleSince : null),
        gone: (m) => this.setState('ended', (m && m.detail) || 'the stream ended'), error: () => { if (this.state !== 'paused') { this.setState('reconnecting'); } } });
      this.setState(this.state === 'connecting' ? 'connecting' : this.state);
      if (this.static) { this.setState('live'); }
      this.loadTray();
      return this;
    });
  }

  /** @private reads the set's rows */
  snapshot() {
    const s = this.spec.sort || {};
    return this.api.rows({ limit: this.o.snapshotRows || SNAPSHOT_ROWS, offset: this.o.offset || undefined, sort: s.field, descending: s.descending ? 'true' : '' }).then((r) => {
      this.live = !!r.live;
      const rows = this.rows ? this.rows.load(r.rows || [], r.total, r.seq) : (r.rows || []).map(gridRow);        // the first snapshot: the model is made with it
      this.first = { total: r.total === undefined ? rows.length : r.total, seq: r.seq || 0 };
      this.paged = (this.rows ? this.rows.total : this.first.total) > rows.length;
      return rows;
    });
  }

  /**
   * Starts again from a fresh snapshot (the server could not keep up, the connection came back, or a person resumed).
   * @returns {Promise<void>}
   */
  resync() {
    this.stats.resyncs++;
    this.pending = [];
    return this.snapshot().then((rows) => {
      this.grid.setRows(rows);
      this.refreshPanel();
      this.setState(this.paused ? 'paused' : 'live');
      this.sendWindow();
    }, (e) => this.setState('failed', e.message));
  }

  // ---- the stream -----------------------------------------------------------------------------------------------------------------------------
  /** @private the stream's hello */
  onHello(m) {
    this.stream = m.stream;
    this.hellos++;
    if (m.live !== undefined) { this.live = !!m.live; }
    if (this.hellos > 1) { this.resync(); return; }       // a connection that came back: what was missed is not replayed
    this.setState(this.paused ? 'paused' : 'live');
    this.sendWindow();
  }

  /** @private a rows event: merged by key and version, applied as one batch */
  onRows(ev) {
    if (this.paused) { return; }
    const before = this.rows.total;
    const tx = this.rows.merge(ev, this.paged);
    // rows that landed outside this page (scrolled down, or another order): the count moves and "N new" offers them
    if (this.paged && ev.countOnly && this.rows.total > before) { this.showNew(this.newRows + (this.rows.total - before)); }
    this.stats.batches++;
    this.stats.upserts += tx.add.length + tx.update.length;
    this.stats.stale += tx.stale;
    if (tx.add.length || tx.update.length || tx.remove.length) { this.grid.queueChanges(tx); }
    tx.update.concat(tx.add).forEach((r) => { if (this.panel && this.panel.key === r[ROW_KEY]) { this.panel.update(r); } });
    tx.remove.forEach((id) => { if (this.panel && this.panel.key === id) { this.panel.update(Object.assign({}, this.panel.row, { [ROW_VERSION]: -2 })); } });
    this.setState('live');
  }

  /**
   * Changes fields of rows the page holds (a static set that a page feeds itself: a monitor's ticks): the grid's rows are updated in place and the open
   * record follows.
   * @param {Array<{id: string, fields: Object}>} changes the row's key and the fields that changed
   * @returns {number} how many rows changed
   */
  patch(changes) {
    const update = [];
    (changes || []).forEach((c) => {
      const held = this.rows.byId.get(String(c.id));
      if (!held) { return; }
      Object.assign(held, c.fields);
      update.push(held);
    });
    if (update.length) { this.grid.queueChanges({ add: [], update: update, remove: [] }); }
    update.forEach((r) => { if (this.panel && this.panel.key === r[ROW_KEY]) { this.panel.update(r); } });
    return update.length;
  }

  /**
   * Pauses the grid (rows that arrive are not applied) or resumes it from a fresh snapshot.
   * @param {boolean} on
   * @returns {void}
   */
  pause(on) {
    this.paused = !!on;
    this.pauseBtn.textContent = on ? tg('Resume') : tg('Pause');
    this.pauseBtn.setAttribute('aria-pressed', on ? 'true' : 'false');
    if (on) { this.setState('paused'); announce(tg('Live updates paused')); } else { this.resync(); announce(tg('Live updates resumed')); }
  }

  // ---- the page window ------------------------------------------------------------------------------------------------------------------------
  /** @private the window after the scroll settles */
  windowSoon() {
    if (!this.paged) { return; }
    clearTimeout(this.timer);
    this.timer = setTimeout(() => this.sendWindow(), WINDOW_DELAY_MS);
  }

  /**
   * Tells the server the page this viewer shows: the ids in view and a margin, or all when the viewer holds the whole set.
   * @returns {Promise<void>}
   */
  sendWindow() {
    if (!this.stream || !this.grid) { return Promise.resolve(); }
    const m = this.grid.model;
    let ids = null;
    if (this.paged) { const v = m.viewport.rows(); ids = this.rows.windowIds(v.firstVisible, v.lastVisible); }
    // top: the page starts at the first row of the declaration's own order, so the server inserts new and changed rows on it
    this.lastWindow = ids === null ? { all: true } : { ids: ids, top: this.atTop() };
    if (this.lastWindow.top) { this.showNew(0); }
    return this.api.window(this.stream, this.lastWindow).then(() => undefined, () => undefined);
  }

  /** @private true when the grid shows the first rows in the declaration's own order (its sort, unfiltered by the person) */
  atTop() {
    const m = this.grid.model, s = this.spec.sort || {}, sort = m.sortModel || [];
    const own = !s.field ? sort.length === 0 : sort.length === 1 && sort[0].colId === s.field && sort[0].sort === (s.descending ? 'desc' : 'asc');
    return own && !(this.o.offset > 0) && m.viewport.rows().firstVisible <= 0;
  }

  /**
   * @private shows (n > 0) or hides the "N new" button: rows that arrived outside the page; pressing it goes to the top with a fresh page
   * @param {number} n
   */
  showNew(n) {
    this.newRows = n;
    if (!this.newBtn) { return; }
    this.newBtn.hidden = n <= 0;
    this.newBtn.textContent = formatCount(n) + ' new';
  }

  /** @private the "N new" button: back to the top of the declaration's own order, from a fresh snapshot */
  toNew() {
    const s = this.spec.sort || {};
    if (s.field) { this.grid.model.setSortModel([{ colId: s.field, sort: s.descending ? 'desc' : 'asc' }]); }
    this.gridHost.querySelectorAll('*').forEach((el) => { if (el.scrollTop) { el.scrollTop = 0; } });
    this.showNew(0);
    return this.resync();
  }

  // ---- grouping, the panel, the tray, the Pivot -----------------------------------------------------------------------------------------------
  /**
   * Groups the rows by a field (none: ungrouped); the subtotal columns follow the ticks.
   * @param {string} field
   * @returns {void}
   */
  group(field) { this.grid.model.setRowGroups(field ? [field] : []); this.grid.refresh(); }

  /**
   * Opens a row's record panel (pinned: it docks beside the grid and stays until it is closed).
   * @param {Object} row the grid's row
   * @param {boolean} [peeked] the quick card of a hover, a focus or a long-press of the id: it floats over the grid (the grid does not move) and goes
   *   away when the pointer or the focus leaves; any use of it, or a click on a cell, pins it
   * @returns {void}
   */
  open(row, peeked) {
    if (this.panel && this.panel.key === row[ROW_KEY]) { if (!peeked) { this.setPeeked(false); } return; }
    if (this.panel) { this.panel.destroy(); }
    this.panelHost.hidden = false;
    this.host.setAttribute('data-panel', 'open');
    this.setPeeked(!!peeked);
    this.panel = new RecordPanel(this.panelHost, { spec: this.spec, api: this.api, row: row, copy: this.o.copy || ((t) => navigator.clipboard.writeText(t)),
      actions: this.o.rowActions, hrefOf: this.o.hrefOf, onSaved: () => this.loadTray(), onClose: () => this.close() });
  }

  /**
   * The quick card of a row: its record panel as a floating card. A panel the person pinned (clicked a cell, used the panel) is never replaced by a hover.
   * @param {Object} row the grid's row
   * @returns {void}
   */
  peek(row) {
    if (this.panel && !this.peeked && this.panel.key !== row[ROW_KEY]) { return; }
    this.open(row, true);
  }

  /** @private */
  setPeeked(on) {
    this.peeked = on;
    if (on) { this.host.setAttribute('data-peeked', ''); } else { this.host.removeAttribute('data-peeked'); }
  }

  /** @private closes a quick card a moment after the pointer or the focus left its id and the card (a pinned panel stays) */
  peekLeave() {
    clearTimeout(this.leaveT);
    if (!this.peeked) { return; }
    this.leaveT = setTimeout(() => {
      if (this.peeked && !this.panelHost.matches(':hover') && !this.panelHost.contains(this.doc.activeElement)) { this.close(); }
    }, PEEK_LEAVE_MS);
  }

  /**
   * @private The id of a record is a link (gridColumns): a click goes to the full page. The same link shows the quick card: on hover after a short
   * delay, on keyboard focus at once, and on a touch screen by a long press (a plain tap follows the link).
   */
  wirePeek() {
    const host = this.gridHost, SEL = 'a[data-peek]', doc = this.doc;
    let hover = null, press = null, pressed = false;
    const link = (e) => (e.target && e.target.closest ? e.target.closest(SEL) : null);
    const show = (a) => { const row = this.rows.byId.get(a.getAttribute('data-peek')); if (row) { this.peek(row); } };
    host.addEventListener('mouseover', (e) => {
      const a = link(e);
      if (!a || (e.relatedTarget && a.contains(e.relatedTarget))) { return; }
      clearTimeout(this.leaveT); clearTimeout(hover);
      hover = setTimeout(() => show(a), PEEK_HOVER_MS);
    });
    host.addEventListener('mouseout', (e) => {
      const a = link(e);
      if (!a || (e.relatedTarget && a.contains(e.relatedTarget))) { return; }
      clearTimeout(hover); this.peekLeave();
    });
    host.addEventListener('focusin', (e) => {
      const a = link(e);
      let visible = true;
      try { visible = !!a && a.matches(':focus-visible'); } catch (x) { visible = true; }
      if (a && visible) { clearTimeout(this.leaveT); show(a); }
    });
    host.addEventListener('focusout', (e) => { if (link(e) && !(e.relatedTarget && this.panelHost.contains(e.relatedTarget))) { this.peekLeave(); } });
    host.addEventListener('pointerdown', (e) => {
      pressed = false; clearTimeout(press); press = null;
      const a = e.pointerType === 'touch' ? link(e) : null;
      if (!a) { return; }
      press = setTimeout(() => { pressed = true; show(a); }, PEEK_PRESS_MS);
    });
    ['pointerup', 'pointercancel', 'pointermove'].forEach((t) => host.addEventListener(t, (e) => {
      if (e.pointerType !== 'touch') { return; }
      if (t === 'pointermove' && (e.movementX || e.movementY) && Math.abs(e.movementX) + Math.abs(e.movementY) < 3) { return; }
      clearTimeout(press);
    }, true));
    host.addEventListener('click', (e) => { if (pressed && link(e)) { pressed = false; e.preventDefault(); } }, true);      // the long press showed the card: its release follows nothing
    host.addEventListener('contextmenu', (e) => { if (link(e) && (pressed || press)) { e.preventDefault(); } });
    this.panelHost.addEventListener('mouseenter', () => clearTimeout(this.leaveT));
    this.panelHost.addEventListener('mouseleave', () => this.peekLeave());
    ['pointerdown', 'focusin'].forEach((t) => this.panelHost.addEventListener(t, () => { if (this.peeked) { this.setPeeked(false); } }));
    host.addEventListener('keydown', (e) => { if (e.key === 'Escape' && this.peeked) { this.close(); } });
  }

  /**
   * Closes the record panel.
   * @returns {void}
   */
  close() {
    if (this.panel) { this.panel.destroy(); this.panel = null; }
    this.panelHost.hidden = true;
    this.host.removeAttribute('data-panel');
    this.setPeeked(false);
  }

  /** @private the open panel's row after a snapshot */
  refreshPanel() {
    if (!this.panel) { return; }
    const fresh = this.rows.byId.get(this.panel.key);
    if (fresh) { this.panel.update(fresh); }
  }

  /**
   * The person's changes still open (waiting for an approver, on their way to the source), in the tray.
   * @returns {Promise<Object[]>}
   */
  loadTray() {
    if (!this.spec.tray || !this.api.mine) { return Promise.resolve([]); }
    return this.api.mine(this.spec.kind).then((r) => {
      this.pending = (r.changes || []).filter(isPending);
      this.drawTray();
      return this.pending;
    }, () => []);
  }

  /** @private the tray's rows */
  drawTray() {
    const d = this.doc;
    this.trayBtn.textContent = tg('My changes ({n})', { n: this.pending.length });
    this.trayHost.textContent = '';
    if (!this.pending.length) { this.trayHost.append(h(d, 'p', { cls: 'dg-live-note', text: tg('Nothing of yours is waiting.') })); return; }
    this.pending.forEach((c) => this.trayHost.append(h(d, 'p', { cls: 'dg-live-hrow', data: { change: c.id, state: c.state } }, [
      h(d, 'button', { cls: 'dg-live-link', text: c.entity, attrs: { type: 'button' }, on: { click: () => { const r = this.rows.byId.get(String(c.entity)); if (r) { this.open(r); } } } }),
      ' · ', itemsText(c), h(d, 'span', { cls: 'dg-live-state', text: ' (' + stateWords(c.state, c.needed) + ')' })])));
  }

  /** @private shows or hides the tray */
  toggleTray() {
    this.trayHost.hidden = !this.trayHost.hidden;
    this.trayBtn.setAttribute('aria-expanded', this.trayHost.hidden ? 'false' : 'true');
    if (!this.trayHost.hidden) { this.loadTray(); }
  }

  /**
   * The filters on the grid as members of the fields they filter (a set filter), for the Pivot.
   * @returns {Object<string, string[]>}
   */
  filterMembers() {
    const out = {}, fm = this.grid.model.filterModel || {};
    Object.keys(fm).forEach((k) => { const f = fm[k]; if (f && f.type === 'set' && Array.isArray(f.values) && f.values.length) { out[k] = f.values.slice(); } });
    return out;
  }

  /**
   * The address of the Pivot for the same kind, filters, grouping and numbers; live when the kind is.
   * @returns {string}
   */
  pivotAddress() {
    const groups = this.grid.model.rowModel.groupBy || [];
    return pivotHref(pivotLayout(this.spec, { groupBy: groups.slice(), filters: this.filterMembers() }), this.live);
  }

  /**
   * Hands over to the Pivot (the navigate option, else the page's address is set).
   * @returns {void}
   */
  toPivot() {
    const href = this.pivotAddress();
    if (this.o.navigate) { this.o.navigate(href); } else { this.doc.defaultView.location.assign(drishtiUrl(href)); }
  }

  /**
   * Stops following and takes the grid and the panel away.
   * @returns {void}
   */
  destroy() {
    clearTimeout(this.timer);
    if (this.off) { this.off(); this.off = null; }
    if (this.panel) { this.panel.destroy(); }
    if (this.grid) { this.grid.destroy(); }
    this.host.textContent = '';
    this.host.classList.remove('dg-liveset');
  }
}
