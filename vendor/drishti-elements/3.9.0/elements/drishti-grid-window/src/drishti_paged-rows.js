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
/* The kernels over column vectors (drishti_vectors.js): pure functions of typed arrays, so the page and a worker run the same code and give the same
/* The pager: a presenter over any row model (not a model of its own rows). It shows one page of the display rows the inner model has (leaves and
   group rows alike), turns pages, and says which rows and how many ("Rows 101-200 of 1,234 · page 2 of 13"); every other call goes to the inner
   model through a proxy, so the client, columnar, window and server models are paged alike. A change of sort, filter or grouping goes back to the first
   page; a transaction or a refresh stays on the page (kept in range). It brings its controls for the grid's status bar (statusControls: first,
   previous, next, last, the rows per page, the status in words) and answers the grid's page keys (pageTurn: PageDown on the last row of a page opens
   the next page, PageUp on the first row the previous one). A page change is announced politely. */
import { EventBus, announce, buttonEl, provide } from '../../drishti-kernel/src/drishti_index.js';
import { formatCount } from '../../drishti-values/src/drishti_index.js';
import { rowModelFor } from '../../drishti-grid-model/src/drishti_index.js';

const SIZES = [25, 50, 100, 250, 1000];
/** @private the events of the inner model the pager passes on as they are */
const PASSED = ['blockLoaded', 'loadFailed', 'loading', 'refused'];

/**
 * The pager over a row model.
 */
export class PagedRowModel {
  /**
   * @param {Object} inner any row model
   * @param {{pageSize: number, sizes: number[], page: number}} [o] pageSize: rows per page (default 100); sizes: the choices the control offers
   */
  constructor(inner, o) {
    o = o || {};
    this.inner = inner;
    this.pageSizes = (o.sizes || SIZES).slice();
    this.size = Math.max(1, Math.floor(o.pageSize || 100));
    this.page = Math.max(0, o.page || 0);
    this.events = new EventBus();
    this.capabilities = inner.capabilities;
    this.pager = true;
    this.back = false;                                         // a change of the order or the rows sent the grid back to the first page
    inner.events.on('rowsChanged', (p) => this.landed(p || {}));
    PASSED.forEach((n) => inner.events.on(n, (p) => this.events.emit(n, p)));
    this.clamp();
  }

  /** @returns {number} the rows of every page together (the inner model's display rows) */
  get total() { return this.inner.rowCount(); }

  /** @returns {number} how many pages there are (at least one) */
  get pageCount() { return Math.max(1, Math.ceil(this.total / this.size)); }

  /** @returns {number} the display index in the inner model of this page's first row */
  get first() { return this.page * this.size; }

  /** @private keeps the page in range */
  clamp() { this.page = Math.max(0, Math.min(this.pageCount - 1, this.page)); }

  /** @private the inner model's rows changed: back to the first page after a change of the order or the rows, else kept in range */
  landed(p) {
    if (this.back) { this.page = 0; this.back = false; } else { this.clamp(); }
    this.events.emit('rowsChanged', Object.assign({}, p));
  }

  /**
   * How many rows this page shows.
   * @returns {number}
   */
  rowCount() { return Math.max(0, Math.min(this.size, this.total - this.first)); }

  /**
   * The row at an index of this page.
   * @param {number} i
   * @returns {?Object}
   */
  rowAt(i) { return i < 0 || i >= this.rowCount() ? null : this.inner.rowAt(this.first + i); }

  /**
   * The index of a row id on this page (-1 when it is on another page or hidden).
   * @param {string} id
   * @returns {number}
   */
  indexOfId(id) { const k = this.inner.indexOfId(id); return k < 0 || k < this.first || k >= this.first + this.size ? -1 : k - this.first; }

  /**
   * The page a row id is on (-1 when the id is not shown).
   * @param {string} id
   * @returns {number}
   */
  pageOfId(id) { const k = this.inner.indexOfId(id); return k < 0 ? -1 : Math.floor(k / this.size); }

  /**
   * The rows of a range of this page are in.
   * @param {number} a
   * @param {number} b
   * @returns {Promise<void>}
   */
  ensureRange(a, b) { return this.inner.ensureRange(this.first + (a || 0), this.first + (b === undefined ? this.size - 1 : b)); }

  /**
   * Sorts as the inner model does, then shows the first page (the order changes which rows come first).
   * @param {Array<{colId: string, sort: string}>} m the sort model
   * @returns {void}
   */
  setSortModel(m) { this.back = true; return this.inner.setSortModel(m); }

  /**
   * Filters as the inner model does, then shows the first page.
   * @param {Object} m the filter model
   * @returns {void}
   */
  setFilterModel(m) { this.back = true; return this.inner.setFilterModel(m); }

  /**
   * Quick-filters as the inner model does, then shows the first page.
   * @param {string} q the words
   * @returns {void}
   */
  setQuickFilter(q) { this.back = true; return this.inner.setQuickFilter(q); }

  /**
   * Groups as the inner model does, then shows the first page.
   * @param {Object} s the grouping
   * @returns {void}
   */
  setGrouping(s) { this.back = true; return this.inner.setGrouping(s); }

  /**
   * Groups by columns as the inner model does, then shows the first page.
   * @param {string[]} ids the columns grouped by
   * @returns {void}
   */
  setGroupBy(ids) { this.back = true; return this.inner.setGroupBy(ids); }

  /**
   * Shows a page.
   * @param {number} n the page, from 0
   * @returns {boolean} whether the page changed
   */
  setPage(n) {
    const was = this.page;
    this.page = Math.max(0, Math.min(this.pageCount - 1, Math.floor(n)));
    if (this.page === was) { return false; }
    this.events.emit('rowsChanged', { reason: 'page' });
    this.events.emit('pageChanged', { page: this.page, pageCount: this.pageCount, text: this.status() });
    announce(this.status());
    return true;
  }

  /**
   * The page and its size, to keep with the grid's state (the grid's getState carries them when its row model is a pager).
   * @returns {{page: number, size: number}}
   */
  getPaging() { return { page: this.page, size: this.size }; }

  /**
   * Gives back a kept page and size (the page stays in range of what there is now; a change of order or rows in the same state does not send it back).
   * @param {{page: number, size: number}} p
   * @returns {void}
   */
  setPaging(p) {
    if (!p) { return; }
    this.back = false;
    if (p.size > 0 && p.size !== this.size) { this.size = Math.floor(p.size); }
    this.page = Math.max(0, Math.floor(p.page || 0));
    this.clamp();
    this.events.emit('rowsChanged', { reason: 'page' });
    this.events.emit('pageChanged', { page: this.page, pageCount: this.pageCount, text: this.status() });
  }

  /**
   * Shows the next page.
   * @returns {boolean} whether the page changed
   */
  next() { return this.setPage(this.page + 1); }
  /**
   * Shows the previous page.
   * @returns {boolean} whether the page changed
   */
  prev() { return this.setPage(this.page - 1); }

  /**
   * Changes how many rows a page holds, keeping the page's first row on the page.
   * @param {number} n
   * @returns {void}
   */
  setPageSize(n) {
    const first = this.first;
    this.size = Math.max(1, Math.floor(n));
    this.page = Math.floor(first / this.size);
    this.clamp();
    this.events.emit('rowsChanged', { reason: 'page' });
    this.events.emit('pageChanged', { page: this.page, pageCount: this.pageCount, text: this.status() });
    announce(this.status());
  }

  /**
   * The rows and the page in words.
   * @returns {string}
   */
  status() {
    const n = this.total;
    if (!n) { return 'No rows'; }
    return 'Rows ' + formatCount(this.first + 1) + '-' + formatCount(this.first + this.rowCount()) + ' of ' + formatCount(n) + ' · page ' + formatCount(this.page + 1) + ' of ' + formatCount(this.pageCount);
  }

  /**
   * What PageDown and PageUp do at the edge of a page: PageDown on the last row opens the next page at its first row, PageUp on the first row the
   * previous page at its last row.
   * @param {number} dir 1 for PageDown, -1 for PageUp
   * @param {number} row the focused row of this page
   * @returns {?{row: number}} the row to focus on the new page, or null when the keys scroll within the page as usual
   */
  pageTurn(dir, row) {
    if (dir > 0 && row >= this.rowCount() - 1 && this.page < this.pageCount - 1) { this.setPage(this.page + 1); return { row: 0 }; }
    if (dir < 0 && row <= 0 && this.page > 0) { this.setPage(this.page - 1); return { row: Infinity }; }
    return null;
  }

  /**
   * The pager's controls for the grid's status bar: first, previous, the page in words, next, last and the rows per page.
   * @param {Document} doc
   * @returns {HTMLElement[]}
   */
  statusControls(doc) {
    const btn = (label, name, on, off) => { const b = buttonEl(doc, { cls: 'dg-pg-btn', text: label, attrs: { 'aria-label': name }, on: { click: on } }); b.disabled = !!off; return b; };
    const wrap = doc.createElement('span');
    wrap.className = 'dg-st dg-st-pager';
    wrap.setAttribute('role', 'group');
    wrap.setAttribute('aria-label', 'Pages');
    const text = doc.createElement('span');
    text.className = 'dg-pg-text';
    text.textContent = this.status();
    const sel = doc.createElement('select');
    sel.className = 'dg-pg-size';
    sel.setAttribute('aria-label', 'Rows per page');
    (this.pageSizes.indexOf(this.size) < 0 ? this.pageSizes.concat([this.size]).sort((a, b) => a - b) : this.pageSizes).forEach((n) => {
      const o = doc.createElement('option'); o.value = String(n); o.textContent = String(n); if (n === this.size) { o.selected = true; } sel.appendChild(o);
    });
    sel.addEventListener('change', () => this.setPageSize(+sel.value));
    const atFirst = this.page === 0, atLast = this.page >= this.pageCount - 1;
    wrap.append(btn('«', 'First page', () => this.setPage(0), atFirst), btn('‹', 'Previous page', () => this.prev(), atFirst), text,
      btn('›', 'Next page', () => this.next(), atLast), btn('»', 'Last page', () => this.setPage(this.pageCount - 1), atLast), sel);
    return [wrap];
  }
}

/** @private the pager over a model, with every other property and call going to the model */
export function pagedModel(inner, o) {
  const pager = new PagedRowModel(inner, o);
  return new Proxy(pager, {
    get(t, k) { if (k in t) { return t[k]; } const v = inner[k]; return typeof v === 'function' ? v.bind(inner) : v; },
    set(t, k, v) { if (k in t) { t[k] = v; } else { inner[k] = v; } return true; },
    has(t, k) { return k in t || k in inner; }
  });
}

provide('grid.rowModel', 'paged', {
  name: 'paged',
  title: 'Any row model shown a page at a time (the option pagination)',
  priority: 100,
  match: (o) => !!o.pagination,
  create: (o, columns) => {
    const rest = Object.assign({}, o, { pagination: undefined });
    if (rest.rowModel === 'paged') { rest.rowModel = undefined; }                     // the model under the pager is the one the options would pick
    return pagedModel(rowModelFor(rest, columns), o.pagination === true ? {} : o.pagination);
  }
}, { replace: true });
