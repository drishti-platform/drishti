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
/* Batch editing (grid parity E27, option editing.batch): edits are kept as unsaved changes (the cell shows its new value and a dirty mark) until Save sends
   them as one transaction; Discard puts the old values back. The bar says how many changes there are, and what the columns' rules refuse. */
import { h, buttonEl, tg } from '../../drishti-kernel/src/drishti_index.js';

/**
 * The words of a batch's state.
 * @param {number} cells unsaved cells
 * @param {number} rows rows with unsaved cells
 * @returns {string} "" when there is none
 */
export function batchWords(cells, rows) {
  if (!cells) { return ''; }
  return cells + (cells === 1 ? ' unsaved change' : ' unsaved changes') + ' in ' + rows + (rows === 1 ? ' row' : ' rows');
}

/**
 * Puts the batch bar on a grid (it shows only while there is something unsaved).
 * @param {Object} v the Grid
 * @returns {{bar: Element, save: function(): Promise<*>, discard: function(): number, problems: function(): Array}}
 */
export function attachBatch(v) {
  const doc = v.doc, m = v.model, ed = m.editing;
  const words = h(doc, 'span', { cls: 'dg-batch-words', attrs: { role: 'status' } });
  const save = buttonEl(doc, { cls: 'dg-btn dg-batch-save', text: tg('Save changes'), attrs: { type: 'button' } });
  const drop = buttonEl(doc, { cls: 'dg-btn dg-batch-discard', text: tg('Discard'), attrs: { type: 'button' } });
  const list = h(doc, 'ul', { cls: 'dg-batch-problems', attrs: { 'aria-label': tg('What stops the save') } });
  const bar = h(doc, 'div', { cls: 'dg-batch', attrs: { role: 'region', 'aria-label': tg('Unsaved changes') } }, [h(doc, 'div', { cls: 'dg-batch-row' }, [words, save, drop]), list]);
  bar.hidden = true;
  v.host.appendChild(bar);
  const label = (p) => (p.field || p.colId) + ' of ' + p.rowId + ': ' + p.message;
  const showProblems = (ps) => { list.textContent = ''; ps.forEach((p) => list.appendChild(h(doc, 'li', { text: label(p) }))); };
  const refresh = () => {
    const cells = ed.batchEdits().length, rows = ed.dirtyRows().length;
    words.textContent = batchWords(cells, rows);
    bar.hidden = cells === 0 && !list.childNodes.length;
    if (!cells) { showProblems([]); bar.hidden = true; }
  };
  const api = {
    bar: bar,
    problems: () => ed.batchProblems(),
    save() {
      const ps = ed.batchProblems();
      showProblems(ps);
      if (ps.length) { v.say(ps.length === 1 ? '{n} change is not valid: nothing was saved' : '{n} changes are not valid: nothing was saved', { n: ps.length }); return Promise.resolve(null); }
      return ed.commitBatch().then((tx) => { v.say(tx.edits.length === 1 ? 'Saved {n} change' : 'Saved {n} changes', { n: tx.edits.length }); refresh(); return tx; },
        (e) => { v.say(e.message); refresh(); return null; });
    },
    discard() { const n = ed.discardBatch(); showProblems([]); v.say(n === 1 ? 'Discarded {n} change' : 'Discarded {n} changes', { n }); refresh(); return n; }
  };
  save.addEventListener('click', () => { api.save(); });
  drop.addEventListener('click', () => { api.discard(); });
  m.events.on('changed', (p) => { if (p.what === 'edit' || p.what === 'rows') { refresh(); } });
  refresh();
  return api;
}
