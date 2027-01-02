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
/* Columns: what each column is (its field, type, format, width, pinning, what it may be used for in a pivot, whether its figures add
   up), their order, and the field list a person searches to build a view. Values are read the same way everywhere (getValue) and
   shown the same way (formatValue: the server's named formats through drishti-core). */
import { formatNamed, hasFormat, formatNumber, formatDate, searchWords, isMasked, maskText, maskWords, restrictedValue } from '../../drishti-values/src/drishti_index.js';
import { EventBus, h, safeUrl } from '../../drishti-kernel/src/drishti_index.js';
import { renamedColumn } from './drishti_renamed.js';

/** Aggregation functions the browser computes from members (never from other totals). */
export const ADDITIVE_FUNCS = Object.freeze(['sum', 'count']);

/**
 * @typedef {Object} ColumnDef
 * @property {string} [id] the column's id (default: field)
 * @property {string} [field] the row's property
 * @property {string} [header] the heading (default: the field)
 * @property {('text'|'number'|'date'|'boolean')} [type='text']
 * @property {(string|Object|function(*, Object): string)} [format] a named format (amount0, pct2, compact, dmy), number options, or a function
 * @property {string} [formula] a calculated column (E39): spreadsheet-style arithmetic over the row's other columns, e.g. "NOTIONAL * RATE / 10000" (drishti-grid-formula);
 *   read only, a number unless the column has a type; no pricing, only the values the grid was supplied
 * @property {function(Object): *} [valueGetter] the value from the row (default: row[field])
 * @property {function(*, *): number} [comparator] the order of two values
 * @property {number} [width=120]
 * @property {number} [minWidth=40]
 * @property {number} [maxWidth]
 * @property {('left'|'right'|null)} [pinned]
 * @property {boolean} [hidden=false]
 * @property {boolean} [sortable=true]
 * @property {boolean} [filterable=true]
 * @property {boolean} [resizable=true]
 * @property {(boolean|function(Object, {rowId: string, colId: string, field: string, value: *}): boolean)} [editable=false] a person may change its values (setCellValue); a function is the rule per row (and says which cell)
 * @property {('text'|'number'|'date'|'select'|'checkbox'|'code'|'largeText'|'datetime'|string)} [editor] the cell editor (default: by type); 'code' is a one-line formula, 'largeText' several lines, 'datetime' a date and a time; any other name is a host editor, registered in the grid's `editors` option
 * @property {function(Object): (Array|Promise<Array>)} [loadOptions] a select's options asked of the host when the editor opens (the row is given): the search then runs over what came back
 * @property {string} [codeMode='rachana'] the code editor's mode (rachana, yaml, python, text) for editor 'code'
 * @property {function(Object): (Array|Promise<Array>)} [complete] the code editor's completion hook for editor 'code' (drishti-inputs' CodeEditor)
 * @property {string} [agg] how the column's figures combine in a group or a total: sum, count, min, max, avg, first, last, distinct, median,
 *   p0..p100, wavg, or the name of a server measure
 * @property {string} [aggWeight] the column of the weights when agg is wavg (a weighted average: without it the figure is the server's)
 * @property {boolean} [additive] whether its figures may be summed: false for VaR, ES, ratios (a total is asked of the server);
 *   default: true for numbers
 * @property {string} [aggregate] 'server': the same as additive false
 * @property {string} [measure] the server's measure text when it is not func(field) (var(99, 1d))
 * @property {boolean} [canGroup] the reader may group the rows by it (default: yes for text and date columns)
 * @property {boolean} [canPivot] the reader may spread it across the columns of a pivot (default: yes for text and date columns)
 * @property {boolean} [canAggregate] the reader may put it in the values well and combine its figures (default: yes for numbers)
 * @property {string} [group] a heading above several columns
 * @property {('open'|'closed')} [showWhen] for a column under a group heading: 'open' draws it only while the group is open, 'closed' only while
 *   the group is closed (a summary column); without it the column is always drawn. A group holding such a column has an open and close toggle
 * @property {(number|Function|{when: (import('./drishti_grid-look.js').DataRule|Function), span: number})} [colSpan] the columns a cell takes (itself and those after it in its pane, left or
 *   centre; the ones it covers are not drawn): a number, a function of the record and its place, or data {when: rule, span: n}
 * @property {boolean} [movable=true] false: its heading cannot be dragged (headingDrag)
 * @property {boolean} [fixedPlace=false] the column keeps its place: its heading cannot be dragged, pinned or unpinned, and no other heading
 *   can be dropped on the far side of it (headingDrag)
 * @property {boolean} [fixedPin=false] the column keeps its pin (left, right or none) and can only be moved within its own pane (headingDrag)
 * @property {(string|function(*, Object): ?string)} [tooltip] the words a cell shows on hover or focus (a function of the value and the row), as a tooltip
 * @property {string} [tooltipField] a field of the row whose value is the cell's tooltip
 * @property {string} [headerTooltip] the words the heading shows on hover
 * @property {(number|Function|{when: (import('./drishti_grid-look.js').DataRule|Function), span: number})} [rowSpan] the rows a cell takes (itself and those after it in the same column; the cells it covers are hidden): a number, a function of the record and its place, or data {when: rule, span: n}; the rows keep one height (the lazy part drishti-grid-tools)
 * @property {string} [description] words for the field list
 * @property {('field'|'measure')} [role] the field pickers' group: a field to group or filter by, or a measure (default: a column with a
 *   server measure that cannot group rows is a measure)
 * @property {string} [folder] its display folder in the pickers and the Fields pane (VaR, Contribution, Limits)
 * @property {boolean} [listHidden=false] listed under "More fields" (a hierarchy's level column, the long tail), still usable
 * @property {string[]} [funcs] the functions valid for a value of it (the server's catalogue: sum, count, count_distinct, avg, wavg, min,
 *   max, median, percentile, var_samp, stddev_samp, a custom function's name); default: the grid's by its type
 * @property {boolean} [perCell] its figure is computed per cell by the server (VaR, ES): it takes no function
 * @property {string} [unit] money, rate, pct, count: a rate or a percentage is never summed
 * @property {(string|function(*, Object): (string|string[]))} [cellClass] classes on a row's cell (letters, digits, - and _ only; others are
 *   dropped): a name, or a function of the value and the row
 * @property {Array<{when: (Function|import('./drishti_grid-look.js').DataRule), class: string}>} [cellRules] classes a cell takes when its rule holds, in order: `when` is a
 *   function of the value and the row, or a data rule ({op, value}; {field, op, value} tests another field of the row; a list means all of them,
 *   {any: [...]} one of them, {not: rule} the opposite); `class` is the class name
 * @property {(Object|function(*, Object): Object)} [cellStyle] a row's cell's style, limited to colour, background, font weight and style,
 *   text alignment and decoration (anything else is dropped): an object, or a function of the value and the row
 * @property {(string|function(Object): string)} [link] a leaf's text as a link: an address with {FIELD} replaced by the row's value (encoded), or a
 *   function of the row (only http, https, mailto and relative addresses are drawn as links; others stay text); opens in the same page
 * @property {Object<string, string>} [chips] a leaf's text as a chip, its tone by value ({OPEN: 'good', LATE: 'bad'}: good, warn, bad or info)
 * @property {number} [flex] a share of the width the other columns leave (a column with flex 2 takes twice what flex 1 takes), within its
 *   minWidth and maxWidth; the grid's own width follows its element. A person who drags its edge gives it a width of its own.
 * @property {boolean} [wrap=false] its text wraps and the row grows to fit it (measured as rows are drawn; a long table stays virtual)
 * @property {(boolean|string)} [restricted=false] the reader may not see this column (true, or the reason word the host registered): it is
 *   never sorted, filtered, grouped, pivoted or summed, and a try is refused in words (restrictedWords); its cells are the restricted chip
 * @property {boolean} [system=false] a column the grid adds itself (a group column): never in the field list
 * @property {function({value: *, text: string, row: Object, doc: Document}): (Node|string|null)} [cellRenderer] a leaf's cell content
 *   drawn by the host (a link, a button); null keeps the formatted text. Copy, export and sort still use the value and its text.
 * @property {function({column: Object, label: string, sort: (string|null), doc: Document}): (Node|string|null)} [headerRenderer] a leaf
 *   heading's label drawn by the host (a component, an icon with the words): it is drawn in the place of the label, inside the heading, which keeps
 *   its sort mark, menu button and resize edge; sort is 'asc', 'desc' or null; null keeps the label. The heading is drawn again when the columns,
 *   the sort or the width change. Its accessible name stays the label (the menu button and exports use it), so give the drawing the same words.
 */

/** @private a link cell: the text as an anchor when the address is a safe one */
function linkRenderer(spec) {
  return (c) => {
    const raw = typeof spec === 'function' ? spec(c.row) : String(spec).replace(/\{([A-Za-z0-9_.]+)\}/g, (m, f) => encodeURIComponent(c.row && c.row[f] !== undefined && c.row[f] !== null ? c.row[f] : ''));
    const href = safeUrl(raw);
    return href && c.text ? h(c.doc, 'a', { cls: 'dg-link dg-text', text: c.text, attrs: { href: href, rel: 'noopener' } }) : null;
  };
}

/** @private a chip cell: the text as a chip whose tone follows the value */
function chipRenderer(tones) {
  return (c) => {
    if (!c.text) { return null; }
    const tone = tones[c.value] || tones[c.text] || '';
    return h(c.doc, 'span', { cls: 'drishti-chip dg-chip', text: c.text, data: tone ? { tone: /^(good|warn|bad|info)$/.test(tone) ? tone : 'info' } : {} });
  };
}

/**
 * A column definition with every default filled in.
 * @param {ColumnDef} def
 * @param {number} [index]
 * @returns {Object}
 */
export function normalizeColumn(def, index) {
  def = renamedColumn(def);                                             // an earlier spelling (5.0.0) moved to its new name
  const id = def.id || def.field;
  if (!id) { throw new Error('column ' + (index || 0) + ': give it an id or a field'); }
  const type = def.type || (def.formula ? 'number' : 'text');             // a calculated column (E39) is a number unless it says otherwise
  const num = type === 'number';
  const drawn = !def.cellRenderer && (def.link || def.chips) ? { cellRenderer: def.link ? linkRenderer(def.link) : chipRenderer(def.chips) } : null;
  const shut = def.restricted ? { sortable: false, filterable: false, canGroup: false, canPivot: false, canAggregate: false, editable: false, agg: null } : null;
  return Object.assign({
    id: id, field: def.field || id, header: def.header || def.field || id, type: type, width: 120, minWidth: 40, maxWidth: null,
    pinned: null, hidden: false, sortable: true, filterable: true, resizable: true, editable: false, agg: num ? 'sum' : null,
    additive: num, canGroup: !num, canPivot: !num, canAggregate: num, group: null, description: '', format: null,
    valueGetter: null, comparator: null, measure: null, cellClass: null, cellStyle: null, cellRenderer: null, headerRenderer: null, system: false
  }, def, { id: id, type: type }, def.aggregate === 'server' ? { additive: false } : {}, drawn, shut);
}

/**
 * The widths of the columns when some have a flex share: the fixed ones keep theirs, the rest of `available` is shared by flex within each
 * column's minWidth and maxWidth (a column that hits its limit gives its surplus or shortfall to the others).
 * @param {Array<{col: Object, width: number}>} list the shown columns with their widths
 * @param {number} available px
 * @returns {number[]} the widths, in order
 */
export function flexWidths(list, available) {
  const out = list.map((d) => d.width);
  let open = list.map((d, i) => (d.col.flex > 0 ? i : -1)).filter((i) => i >= 0);
  if (!open.length || !(available > 0)) { return out; }
  let free = available - list.reduce((a, d, i) => a + (open.indexOf(i) < 0 ? d.width : 0), 0);
  for (let pass = 0; pass < 4 && open.length; pass++) {
    const total = open.reduce((a, i) => a + list[i].col.flex, 0), stuck = [];
    open.forEach((i) => {
      const col = list[i].col, w = free * col.flex / total, lo = col.minWidth || 40, hi = col.maxWidth || Infinity;
      out[i] = Math.max(lo, Math.min(hi, Math.floor(w)));
      if (out[i] !== Math.floor(w)) { stuck.push(i); }
    });
    if (!stuck.length) { break; }
    stuck.forEach((i) => { free -= out[i]; });
    open = open.filter((i) => stuck.indexOf(i) < 0);
    if (!open.length) { break; }
  }
  return out;
}

/**
 * What a restricted column is refused, in words: "Cannot sort by Notional: it is restricted for you (no entitlement to this desk)." The
 * reason words are the host's (registerMaskReasons); a reason it did not register, or none, leaves the plain sentence.
 * @param {Object} col a normalized column
 * @param {('sort'|'filter'|'group'|'pivot'|'value')} what
 * @returns {string}
 */
export function restrictedWords(col, what) {
  const verb = { sort: 'sort by', filter: 'filter on', group: 'group by', pivot: 'pivot on', value: 'total' }[what] || what;
  const words = typeof col.restricted === 'string' ? maskWords({ $masked: true, reason: col.restricted }) : '';
  return 'Cannot ' + verb + ' ' + (col.header || col.id) + ': it is restricted for you' + (words ? ' (' + words + ')' : '') + '.';
}

/**
 * A column's value in a row.
 * @param {Object} row
 * @param {Object} col a normalized column
 * @returns {*}
 */
export function getValue(row, col) {
  if (!row) { return undefined; }
  if (col.restricted) { return restrictedValue(typeof col.restricted === 'string' ? col.restricted : ''); }   // the whole column is restricted: every cell is the one value
  return col.valueGetter ? col.valueGetter(row) : row[col.field];
}

/**
 * A value as the column shows it; a nested list or record as words (plain values joined, records counted, a record as JSON).
 * @param {*} v
 * @param {Object} col a normalized column
 * @param {Object} [row]
 * @returns {string}
 */
export function formatValue(v, col, row) {
  if (isMasked(v)) { return maskText(v); }                              // a restricted value: its words in a copy, an export and a header-less read
  const f = col.format;
  if (typeof f === 'function') { return f(v, row); }
  if (typeof f === 'string' && hasFormat(f)) { return formatNamed(f, v); }
  if (v === null || v === undefined || v === '') { return ''; }
  if (f && typeof f === 'object') { return formatNumber(v, f); }
  if (col.type === 'number' && typeof v === 'number') { return formatNumber(v, { decimals: 0, maxDecimals: Number.isInteger(v) ? 0 : 2 }); }
  if (col.type === 'date') { return formatDate(v, typeof f === 'string' ? f : 'yyyy-MM-dd'); }
  if (typeof v === 'object' && !(v instanceof Date)) { return nestedText(v); }
  return String(v);
}

/**
 * A nested value in one cell (a curve's points, a trade's legs): a list of plain values joined; a list of records counted (the record
 * opens them whole); a record as JSON. Never "[object Object]". Every place that writes a nested value as one line of text uses this
 * (the grid's cells, a live list's list columns, the record panel's plain lists, a chart of a list's rows).
 * @param {Object|Array} v
 * @returns {string}
 */
export function nestedText(v) {
  if (Array.isArray(v)) {
    if (v.every((x) => x === null || typeof x !== 'object')) { return v.map((x) => (x === null || x === undefined ? '' : String(x))).join(', '); }
    return v.length + (v.length === 1 ? ' item' : ' items');
  }
  try { return JSON.stringify(v); } catch (e) { return String(v); }
}

/**
 * The columns of a grid: their order, widths, pinning and visibility, and the field list.
 */
export class ColumnModel {
  /**
   * @param {ColumnDef[]} defs
   */
  constructor(defs) {
    /** @type {EventBus} column events: changed {what, id} */
    this.events = new EventBus();
    /** @private the names of the column groups that are closed (E19) */ this.closed = new Set();
    this.setColumns(defs || []);
  }

  /**
   * Replaces every column.
   * @param {ColumnDef[]} defs
   * @returns {void}
   */
  setColumns(defs) {
    const seen = {};
    /** @private */ this.cols = defs.map((d, i) => {
      const c = normalizeColumn(d, i);
      if (seen[c.id]) { throw new Error('two columns are called ' + c.id); }
      seen[c.id] = true;
      return c;
    });
    this.changed('columns');
  }

  /** @private */
  changed(what, id) { this._layout = null; this.events.emit('changed', { what: what, id: id }); }

  /**
   * Every column, in order (hidden ones too).
   * @returns {Object[]}
   */
  all() { return this.cols.slice(); }

  /**
   * A column by id.
   * @param {string} id
   * @returns {?Object}
   */
  get(id) { return this.cols.find((c) => c.id === id) || null; }

  /** @private */
  need(id) { const c = this.get(id); if (!c) { throw new Error('no column ' + id); } return c; }

  /**
   * The shown columns in display order: pinned left, the middle, pinned right.
   * @returns {Object[]}
   */
  visible() {
    const v = this.cols.filter((c) => !c.hidden && this.shownByGroup(c));
    return v.filter((c) => c.pinned === 'left').concat(v.filter((c) => !c.pinned), v.filter((c) => c.pinned === 'right'));
  }

  /**
   * Where each part of the shown columns sits: the pinned ones and the middle, each column's left edge within its part, and widths.
   * @returns {{left: Object[], center: Object[], right: Object[], centerOffsets: Float64Array, centerWidth: number, leftWidth: number, rightWidth: number}}
   */
  layout() {
    if (this._layout) { return this._layout; }
    const v = this.visible();
    const left = v.filter((c) => c.pinned === 'left'), right = v.filter((c) => c.pinned === 'right'), center = v.filter((c) => !c.pinned);
    const offs = new Float64Array(center.length + 1);
    center.forEach((c, i) => { offs[i + 1] = offs[i] + c.width; });
    const sum = (l) => l.reduce((a, c) => a + c.width, 0);
    this._layout = { left: left, center: center, right: right, centerOffsets: offs, centerWidth: offs[center.length], leftWidth: sum(left), rightWidth: sum(right) };
    return this._layout;
  }

  /**
   * Sets a column's width, within its least and most.
   * @param {string} id
   * @param {number} width px
   * @returns {number} the width set
   */
  setWidth(id, width) {
    const c = this.need(id);
    c.width = Math.max(c.minWidth, c.maxWidth ? Math.min(c.maxWidth, width) : width);
    if (c.flex) { c.flex = null; }                                       // a width of the person's own ends the share
    this.changed('width', id);
    return c.width;
  }

  /** @private whether a column's group state lets it show: 'open' columns need their group open, 'closed' ones need it closed */
  shownByGroup(c) {
    if (!c.group || !c.showWhen) { return true; }
    return c.showWhen === 'open' ? !this.closed.has(c.group) : this.closed.has(c.group);
  }

  /**
   * The groups that can open and close: those with a column that says showWhen.
   * @returns {string[]} the group names, in column order
   */
  collapsibleGroups() {
    const out = [];
    this.cols.forEach((c) => { if (c.group && c.showWhen && out.indexOf(c.group) < 0) { out.push(c.group); } });
    return out;
  }

  /**
   * Whether a column group is open (a group nobody closed is open).
   * @param {string} name
   * @returns {boolean}
   */
  isGroupOpen(name) { return !this.closed.has(name); }

  /**
   * Opens or closes a column group (E19): its 'open' columns show or go, its 'closed' columns the other way.
   * @param {string} name the group's name (a column's group)
   * @param {boolean} [open] true to open, false to close; omitted: the other state
   * @returns {void}
   */
  setGroupOpen(name, open) {
    const on = open === undefined ? this.closed.has(name) : !!open;
    if (on === !this.closed.has(name)) { return; }
    if (on) { this.closed.delete(name); } else { this.closed.add(name); }
    this.changed('groups', name);
  }

  /**
   * The closed groups, to keep (state) or to give back.
   * @returns {string[]}
   */
  getClosedGroups() { return Array.from(this.closed); }

  /**
   * Gives back the closed groups (every other column group is open).
   * @param {string[]} names the groups that are closed; every other is open
   * @returns {void}
   */
  setClosedGroups(names) { this.closed = new Set(names || []); this.changed('groups'); }

  /**
   * Shows or hides a column.
   * @param {string} id
   * @param {boolean} shown
   * @returns {void}
   */
  setVisible(id, shown) { this.need(id).hidden = !shown; this.changed('visible', id); }

  /**
   * Pins a column left or right, or unpins it (null).
   * @param {string} id
   * @param {('left'|'right'|null)} side
   * @returns {void}
   */
  pin(id, side) {
    if (side !== null && side !== 'left' && side !== 'right') { throw new Error('pin: left, right or null'); }
    this.need(id).pinned = side;
    this.changed('pinned', id);
  }

  /**
   * Moves a column to a place in the order of all columns.
   * @param {string} id
   * @param {number} to the new index
   * @returns {void}
   */
  move(id, to) {
    const i = this.cols.indexOf(this.need(id));
    const [c] = this.cols.splice(i, 1);
    this.cols.splice(Math.max(0, Math.min(this.cols.length, to)), 0, c);
    this.changed('order', id);
  }

  /**
   * The field list a person picks from to build a view: every column with what it can be used for, filtered by words (all of them, in
   * the header, the id or the description; case and accents ignored), grouped columns kept together.
   * @param {string} [search]
   * @returns {Array<{id: string, header: string, type: string, group: ?string, rowGroup: boolean, pivot: boolean, value: boolean, additive: boolean, description: string}>}
   */
  fields(search) {
    const fold = (s) => String(s || '').normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase();
    const words = searchWords(search, fold);
    return this.cols.filter((c) => {
      if (c.system) { return false; }
      const hay = fold(c.header + ' ' + c.id + ' ' + c.description + ' ' + (c.group || ''));
      return words.every((w) => hay.indexOf(w) >= 0);
    }).map((c) => ({ id: c.id, header: c.header, type: c.type, group: c.group, rowGroup: !!c.canGroup, pivot: !!c.canPivot,
      value: !!c.canAggregate, additive: c.additive !== false, description: c.description,
      // the field list's metadata (the server's catalogue): measure or field, the display folder, under "More fields", the unit
      role: c.role || (c.measure && !c.canGroup ? 'measure' : 'field'), folder: c.folder || null, more: !!c.listHidden, unit: c.unit || null,
      measure: c.measure || null }));
  }

  /**
   * The columns' state, to keep and give back (widths, order, pinning, visibility).
   * @returns {Array<{id: string, width: number, pinned: ?string, hidden: boolean}>}
   */
  getState() { return this.cols.map((c) => ({ id: c.id, width: c.width, pinned: c.pinned, hidden: c.hidden })); }

  /**
   * Gives back a kept state (columns it does not name keep theirs, after the named ones).
   * @param {Array<{id: string, width: number, pinned: ?string, hidden: boolean}>} state
   * @returns {void}
   */
  setState(state) {
    const by = {};
    state.forEach((s, i) => { by[s.id] = Object.assign({ i: i }, s); });
    this.cols.forEach((c) => { const s = by[c.id]; if (s) { if (s.width) { c.width = s.width; } c.pinned = s.pinned || null; c.hidden = !!s.hidden; } });
    this.cols.sort((a, b) => (by[a.id] ? by[a.id].i : 1e9) - (by[b.id] ? by[b.id].i : 1e9));
    this.changed('state');
  }
}
