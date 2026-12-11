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
/* drishti-grid-server: the server-side row model of the grid, second form (grid parity E07). ServerRowModel (drishti-grid-model) asks a data source
   for blocks; this model keeps what comes back as frame slices and adds what a server-side grid over a large table needs:

     blocks         every answer is held as a frame (an Arrow answer as the frame it came in, a JSON answer as one made from its rows) and drawn through
                    the frame's row views: the same rows whichever form the source sent. blockFrame(keys, block) is the held frame
     stores         each level is partial (blocks, asked as they scroll into view) or full: a level the source says is small (rowCount up to fullBelow,
                    default 2,000) is read whole, once, then sorted (and, for a leaf level read unfiltered, filtered) here. A full level is not asked
                    again for a sort; one read under a sort, or under a filter a change would widen, is dropped and asked again
     selection      select-all is carried as "all except these ids" (selectionState), so rows not loaded are counted; a click picks or removes one id
     transactions   applyTransaction({keys, add, update, remove}) changes the loaded blocks of a level (the source's rows are not told)
     members        members(colId, limit): the values a set filter offers, asked of the source (its members(), the Data Protocol's distinct) under the
                    other columns' filters, or read from a full top level

   The model registers as "server-blocks" (the option rowModel, or a datasource with fullBelow or frames). */
import { ServerRowModel, SEP } from '../../drishti-grid-model/src/drishti_index.js';
import { fromJson } from '../../drishti-data-core/src/drishti_index.js';
import { rowFilter, compareRows } from '../../drishti-values/src/drishti_index.js';
import { provide } from '../../drishti-kernel/src/drishti_index.js';

/** The most rows one request asks for: Drishti's block form answers at most this many (BlockForm.MAX_BLOCK). */
const MAX_BLOCK = 5000;
const FRAMES = new WeakMap();           // a block's rows array to the frame it is the views of

/** @private the answer with its rows as the views of a frame (a source's own frame is kept) */
function framed(a) {
  const x = a || {};
  const fr = x.frame || fromJson(x.rows || []), rows = x.frame && x.rows && x.rows.length === fr.length ? x.rows : fr.rows();
  FRAMES.set(rows, fr);
  return Object.assign({}, x, { frame: fr, rows: rows });
}

/** @private a source whose answers are framed */
function framedSource(ds) {
  const out = { getRows: (req) => Promise.resolve(ds.getRows(req)).then(framed) };
  Object.keys(ds).forEach((k) => { if (k !== 'getRows') { out[k] = ds[k]; } });
  return out;
}

/**
 * The server-side row model, second form.
 */
export class BlockServerRowModel extends ServerRowModel {
  /**
   * @param {Object} o ServerRowModel's options (blockSize is at most 5,000), and: fullBelow (the most rows a level may have to be read whole; 0: never; default 2,000)
   */
  constructor(o) {
    super(Object.assign({}, o, { datasource: framedSource(o.datasource), blockSize: Math.min(o.blockSize || 100, MAX_BLOCK) }));
    this.source = o.datasource;
    this.fullBelow = o.fullBelow === undefined ? 2000 : o.fullBelow;
    this.allExcept = null;                    // select-all: the ids that are not selected; null when select-all is off
    this.picked = new Set();                  // the ids selected one by one (select-all off)
    this.capabilities = Object.freeze(Object.assign({}, this.capabilities, { selectAll: 'source', write: 'here' }));
  }

  // ---- stores ------------------------------------------------------------------------------------------------------------------------

  /** @private whether a level of these keys is a group level (its rows are members with figures; a filter changes them) */
  isGroup(lv) { return !this.treeData && lv.keys.length < this.rowGroupCols.length; }

  /** Whether a level is read whole. @param {string[]} keys @returns {boolean} */
  isFull(keys) { const lv = this.levels.get(keys.join(SEP)); return !!(lv && lv.full); }

  /**
   * The frame a held block came in (null when the block is not held or its level is read whole).
   * @param {string[]} keys @param {number} block @returns {?Object}
   */
  blockFrame(keys, block) { const lv = this.levels.get(keys.join(SEP)), b = lv && lv.blocks.get(block); return (b && FRAMES.get(b.rows)) || null; }

  /** @private */
  blockRow(lv, i) { if (!lv.full) { return super.blockRow(lv, i); } const r = lv.view[i]; return r === undefined ? null : r; }

  /** @private */
  levelCount(lv) { return lv.full ? lv.view.length : super.levelCount(lv); }

  /** @private a level is asked block by block; the first block that shows the level is small makes it a full store */
  ensureBlock(levelKey, block) {
    const lv = this.levels.get(levelKey);
    if (lv && lv.full) { return Promise.resolve(); }
    const stamp = this.stamp;
    return super.ensureBlock(levelKey, block).then(() => { if (stamp === this.stamp && lv) { return this.promote(levelKey, lv, stamp); } return undefined; });
  }

  /** @private forgets a level's full store (and what is in flight for it): the level is partial again and its blocks are asked again */
  unfull(lv) {
    lv.full = false;
    lv.all = lv.view = null;
    lv.rowCount = null;
    lv.knownEnd = 0;
    lv.epoch = (lv.epoch || 0) + 1;
    if (lv.ctl) { lv.ctl.abort(); }
    lv.promoting = null;
  }

  /** @private reads the rest of a small level (in requests of at most MAX_BLOCK rows) and makes it a full store; a failure is reported and not retried */
  promote(key, lv, stamp) {
    const n = lv.rowCount;
    if (lv.full || lv.promoting || lv.noPromote || this.treeData || !(this.fullBelow > 0) || n === null || n > this.fullBelow || this.levels.get(key) !== lv || !lv.blocks.has(0)) { return lv.promoting || undefined; }
    const rows = [], names = new Set(), note = (rs) => { const fr = FRAMES.get(rs); if (fr) { fr.names.forEach((k) => names.add(k)); } };
    for (let b = 0; lv.blocks.has(b); b++) { const rs = lv.blocks.get(b).rows; note(rs); rs.forEach((r) => rows.push(r)); }
    const epoch = lv.epoch || 0, current = () => stamp === this.stamp && this.levels.get(key) === lv && (lv.epoch || 0) === epoch;
    const done = () => {
      lv.full = true;
      lv.all = rows;
      lv.names = Array.from(names);
      lv.sortedAtRead = this.sortModel.length > 0;
      lv.filtered = (this.filterModel && Object.keys(this.filterModel).length > 0) || !!this.quickFilter;
      lv.blocks.clear();
      this.lru = this.lru.filter((x) => x.level !== key);
      this.arrange(lv);
      this.display = null;
      this.events.emit('rowsChanged', { reason: 'full' });
    };
    const ctl = typeof AbortController !== 'undefined' ? new AbortController() : null;
    lv.ctl = ctl;
    const next = () => {
      if (rows.length >= n) { return current() ? done() : undefined; }
      const q = this.request(lv, 0, ctl ? ctl.signal : undefined);
      q.startRow = rows.length;
      q.endRow = Math.min(n, rows.length + MAX_BLOCK);
      return Promise.resolve(this.datasource.getRows(q)).then((a) => {
        if (!current()) { return undefined; }
        if (!a || !a.rows || !a.rows.length) { throw new Error('the source answered no rows for ' + q.startRow + '..' + q.endRow + ' of a level of ' + n); }
        note(a.rows);
        a.rows.forEach((r) => rows.push(r));
        return next();
      });
    };
    const p = Promise.resolve().then(next).then(() => { if (lv.promoting === p) { lv.promoting = null; } }, (e) => {
      if (lv.promoting === p) { lv.promoting = null; }
      if (!current() || (e && (e.aborted || e.name === 'AbortError'))) { return; }
      lv.noPromote = true;                                                // not asked again: the level stays partial
      this.events.emit('loadFailed', { error: e, keys: lv.keys, block: 0 });
    });
    lv.promoting = p;
    return p;
  }

  /** @private a full level's rows in display order: sorted here, and filtered here when it is a leaf level read unfiltered */
  arrange(lv) {
    let list = lv.all;
    if (!this.isGroup(lv) && lv.filtered === false) {
      const first = list[0] || {}, cols = lv.names.map((k) => ({ id: k, field: k, type: typeof first[k] === 'number' ? 'number' : 'text' }));
      const model = {};
      Object.keys(this.filterModel || {}).forEach((k) => { if (this.filterModel[k]) { model[k] = this.filterModel[k]; } });
      const test = rowFilter(model, this.quickFilter, cols, (r, c) => r[c.field]);
      if (test) { list = list.filter(test); }
    }
    const group = this.isGroup(lv), dim = group ? this.rowGroupCols[lv.keys.length] : null;
    const sm = group ? this.sortModel.filter((s) => s.colId === dim || s.colId === 'childCount' || this.valueCols.some((v) => v.colId === s.colId)) : this.sortModel;
    if (sm.length) {
      const cmp = compareRows(sm, (id) => ({ id: id, field: id }), (r, c) => r[c.field]);
      list = list.map((r, i) => [r, i]).sort((a, b) => cmp(a[0], b[0]) || a[1] - b[1]).map((x) => x[0]);
    } else if (list === lv.all) { list = lv.all.slice(); }
    lv.view = list;
  }

  /** @private forgets everything except the full levels the change leaves valid; keep(lv) says which */
  resetKeeping(keep) {
    const kept = [];
    this.levels.forEach((lv, key) => { if (lv.full && keep(lv)) { kept.push([key, lv]); } });
    super.reset();
    kept.forEach((x) => { this.levels.set(x[0], x[1]); this.arrange(x[1]); });
  }

  /** Sorts by a sort model: a full level read unsorted is sorted here, every other level is asked again. @param {Array} m @returns {void} */
  setSortModel(m) { this.sortModel = (m || []).slice(); this.resetKeeping((lv) => !lv.sortedAtRead); this.events.emit('rowsChanged', { reason: 'sort' }); }

  /** Filters by a filter model: only a leaf level read unfiltered is kept (and filtered here); a selection of all rows is cleared. @param {Object} m @returns {void} */
  setFilterModel(m) { this.filterModel = Object.assign({}, m); this.afterFilter(); }

  /** Filters by words (see setFilterModel). @param {string} q @returns {void} */
  setQuickFilter(q) { this.quickFilter = q || ''; this.afterFilter(); }

  /** @private */
  afterFilter() {
    this.resetKeeping((lv) => !lv.sortedAtRead && !lv.filtered && !this.isGroup(lv));
    this.clearSelection();
    this.events.emit('rowsChanged', { reason: 'filter' });
  }

  /** Sets the row groups (every level is asked again; the selection is cleared). @param {Object} s @returns {void} */
  setGrouping(s) { this.clearSelection(); super.setGrouping(s); }

  /** Drops what is held of a level (or of all) and asks again; a full level becomes partial again. @param {{keys: string[], purge: boolean}} [o] @returns {void} */
  refresh(o) {
    if (o && o.keys) {
      const k = o.keys.join(SEP);
      this.levels.forEach((lv, key) => {
        if ((lv.full || lv.promoting) && (key === k || key.indexOf(k ? k + SEP : '') === 0)) { this.unfull(lv); }
      });
    }
    super.refresh(o);
  }

  /** @private a full level holds no blocks: a notice that names its rows, its blocks or its level asks the level again (refresh) */
  dataChanged(notice) {
    const n = notice || {};
    let hit = '';
    if (!n.purge && (n.rows || n.blocks)) {
      const ids = n.rows ? new Set(n.rows.map(String)) : null, mine = n.keys ? n.keys.join(SEP) : null;
      Array.from(this.levels.values()).forEach((lv) => {
        if (!lv.full) { return; }
        if (ids ? lv.all.some((r, i) => ids.has(this.getRowId(r, i, lv.keys))) : lv.keys.join(SEP) === mine) { this.refresh({ keys: lv.keys }); hit = ids ? 'rows' : 'blocks'; }
      });
    }
    const what = super.dataChanged(notice);
    return what === 'nothing' && hit ? hit : what;
  }

  /** Forgets one block (asked again when in view); a block of a full level is the level: the level is asked again. @param {string[]} keys @param {number} block @returns {boolean} */
  invalidateBlock(keys, block) {
    const lv = this.levels.get(keys.join(SEP));
    if (lv && lv.full) { this.refresh({ keys: keys }); return true; }
    return super.invalidateBlock(keys, block);
  }

  // ---- selection ---------------------------------------------------------------------------------------------------------------------

  /** Selects every row of the filtered set, loaded or not (carried as "all except": none yet). @returns {void} */
  selectAll() { this.allExcept = new Set(); this.picked.clear(); this.events.emit('selectionChanged', this.selectionState()); }

  /** Clears the selection. @returns {void} */
  deselectAll() { this.clearSelection(); this.events.emit('selectionChanged', this.selectionState()); }

  /** @private */
  clearSelection() { this.allExcept = null; this.picked.clear(); }

  /**
   * Selects or deselects one row by its id (after select-all it is added to or removed from the exceptions).
   * @param {string} id @param {boolean} [on] default true @returns {void}
   */
  setSelected(id, on) {
    const want = on === undefined ? true : !!on, set = this.allExcept || this.picked;
    if (this.allExcept ? want : !want) { set.delete(String(id)); } else { set.add(String(id)); }
    this.events.emit('selectionChanged', this.selectionState());
  }

  /** Whether a row is selected, loaded or not. @param {string} id @returns {boolean} */
  isSelected(id) { return this.allExcept ? !this.allExcept.has(String(id)) : this.picked.has(String(id)); }

  /**
   * What is selected, in the form a server can be told: {all, ids (picked one by one), except (after select-all), count (null when the set's size is
   * not known: grouped rows), label ('all', 'all except 2', '3 selected', 'none')}.
   * @returns {{all: boolean, ids: string[], except: string[], count: ?number, label: string}}
   */
  selectionState() {
    const top = this.levels.get(''), total = !this.rowGroupCols.length && !this.treeData && top ? (top.full ? top.view.length : top.rowCount) : null;
    if (this.allExcept) {
      const n = this.allExcept.size;
      return { all: true, ids: [], except: Array.from(this.allExcept), count: total === null ? null : Math.max(0, total - n), label: n ? 'all except ' + n : 'all' };
    }
    const n = this.picked.size;
    return { all: false, ids: Array.from(this.picked), except: [], count: n, label: n ? n + ' selected' : 'none' };
  }

  // ---- transactions and members -------------------------------------------------------------------------------------------------------

  /**
   * Changes the rows held of one level ({keys: [] for the top, default}); rows the model does not hold are not touched, the source is not told.
   * update: rows by id, their fields set; remove: ids; add: rows appended to a level whose end is held (or counted). On a partial level a removed id in a block
   * that is not loaded is ignored, so later loaded blocks can be off by one row until the level is refreshed.
   * @param {{keys: string[], add: Object[], update: Object[], remove: string[]}} tx
   * @returns {{add: Object[], update: Object[], remove: string[]}} what was done
   */
  applyTransaction(tx) {
    const t = tx || {}, keys = t.keys || [], lv = this.levels.get(keys.join(SEP)), out = { add: [], update: [], remove: [] };
    if (!lv) { return out; }
    if (lv.promoting && !lv.full && (t.add || t.remove)) { lv.epoch = (lv.epoch || 0) + 1; if (lv.ctl) { lv.ctl.abort(); } lv.promoting = null; }     // a level being read whole is read again later
    const idOf = (r, i) => this.getRowId(r, i, keys), held = [];
    if (lv.full) { lv.all.forEach((r, i) => held.push([r, i, -1])); }
    else { lv.blocks.forEach((b, bi) => b.rows.forEach((r, i) => held.push([r, bi * this.blockSize + i, bi]))); }
    const byId = new Map(held.map((x) => [idOf(x[0], x[1]), x]));
    (t.update || []).forEach((u) => { const x = byId.get(idOf(u, -1)); if (x) { Object.keys(u).forEach((k) => { x[0][k] = u[k]; }); out.update.push(x[0]); } });
    const gone = new Set((t.remove || []).map(String));
    gone.forEach((id) => { if (this.allExcept) { this.allExcept.delete(id); } this.picked.delete(id); });
    if (gone.size) {
      if (lv.full) {
        held.forEach((x) => { const id = idOf(x[0], x[1]); if (gone.has(id)) { out.remove.push(id); } });
        lv.all = lv.all.filter((r, i) => !gone.has(idOf(r, i)));
        lv.rowCount = lv.all.length;
      }
      else {
        let first = Infinity;
        held.forEach((x) => { const id = idOf(x[0], x[1]); if (gone.has(id)) { out.remove.push(id); first = Math.min(first, x[2]); } });
        if (out.remove.length) {                                  // the rows after a removed one move up: its block and every later block are asked again
          Array.from(lv.blocks.keys()).forEach((b) => { if (b >= first) { lv.blocks.delete(b); } });
          this.lru = this.lru.filter((x) => !(x.level === keys.join(SEP) && x.block >= first));
          if (lv.rowCount !== null) { lv.rowCount -= out.remove.length; }
          lv.knownEnd = Math.min(lv.knownEnd, first * this.blockSize);
        }
      }
    }
    (t.add || []).forEach((r) => {
      if (lv.full) { lv.all.push(r); lv.rowCount = lv.all.length; out.add.push(r); return; }
      if (lv.rowCount === null) { return; }
      const at = lv.rowCount, b = Math.floor(at / this.blockSize), blk = lv.blocks.get(b);
      lv.rowCount++;
      if (blk && blk.rows.length === at - b * this.blockSize) { blk.rows = blk.rows.concat([r]); lv.knownEnd = Math.max(lv.knownEnd, at + 1); out.add.push(r); }
      else if (!blk && at % this.blockSize === 0) { lv.blocks.set(b, { rows: [r] }); this.touch(keys.join(SEP), b); lv.knownEnd = Math.max(lv.knownEnd, at + 1); out.add.push(r); }
    });
    if (lv.full) { this.arrange(lv); }
    this.display = null;
    this.events.emit('rowsChanged', { reason: 'transaction' });
    return out;
  }

  /**
   * The values a set filter on a column offers: read from a full, unfiltered top level, else asked of the source's members(column, {limit, filterModel,
   * quickFilter}) (the Data Protocol's distinct), under the other columns' filters.
   * @param {string} colId @param {number} [limit] @returns {Promise<Array>}
   */
  members(colId, limit) {
    const top = this.levels.get('');
    if (top && top.full && !this.rowGroupCols.length && !top.filtered) {
      const seen = new Set();
      top.all.forEach((r) => seen.add(r[colId] === undefined ? null : r[colId]));
      const vals = Array.from(seen).sort((a, b) => (a === null) - (b === null) || (a < b ? -1 : a > b ? 1 : 0));
      return Promise.resolve(limit ? vals.slice(0, limit) : vals);
    }
    if (typeof this.source.members !== 'function') { return Promise.reject(new Error('this source cannot list the members of a column (it has no members())')); }
    return Promise.resolve(this.source.members(colId, { limit: limit, filterModel: this.filterModel, quickFilter: this.quickFilter })).then((r) => (Array.isArray(r) ? r : r.values).map((v) => (v !== null && typeof v === 'object' && 'value' in v ? v.value : v)));
  }
}

provide('grid.rowModel', 'server-blocks', {
  name: 'server-blocks',
  title: 'Server-side rows held as frame slices: full or partial level stores, select-all as all-except, transactions, members',
  priority: 20,
  match: (o) => !!o.datasource && (o.frames === true || o.fullBelow !== undefined),
  create: (o) => new BlockServerRowModel({ datasource: o.datasource, blockSize: o.blockSize, maxBlocks: o.maxBlocks, fullBelow: o.fullBelow, isServerSideGroup: o.isServerSideGroup,
    getServerSideGroupKey: o.getServerSideGroupKey, treeData: o.treeData, groupDefaultExpanded: o.groupDefaultExpanded, getRowId: o.getRowId })
});
