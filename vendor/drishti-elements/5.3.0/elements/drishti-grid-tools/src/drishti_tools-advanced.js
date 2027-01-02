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
/* The advanced filter dialog (grid parity E25): the condition built from rows (a column, a test, a value; groups of AND or OR, each with NOT) and
   the same condition as text, kept the same: a change in one is a change in the other. Apply sets GridModel.setAdvancedFilter; a bad text is
   named on the dialog and changes nothing. */
import { h, buttonEl, openDialog, tg } from '../../drishti-kernel/src/drishti_index.js';
import { parseAdvanced, formatAdvanced } from '../../drishti-grid-model/src/drishti_index.js';

const NUM_OPS = [['equals', '='], ['notEquals', '!='], ['gt', '>'], ['gte', '>='], ['lt', '<'], ['lte', '<='], ['between', 'between'], ['in', 'in'], ['notIn', 'not in'], ['blank', 'is blank'], ['notBlank', 'is not blank']];
const TXT_OPS = [['equals', '='], ['notEquals', '!='], ['contains', 'contains'], ['notContains', 'not contains'], ['startsWith', 'starts with'], ['endsWith', 'ends with'], ['in', 'in'], ['notIn', 'not in'], ['blank', 'is blank'], ['notBlank', 'is not blank']];

/** @private a tree as the builder's: a group has join and items; a leaf is as the tree's; negate marks a NOT */
function toDraft(n) {
  if (!n) { return { join: 'and', items: [] }; }
  if (n.not) { const d = toDraft(n.condition); d.negate = !d.negate; return d.join ? d : Object.assign({ join: 'and', items: [d] }, { negate: true }); }
  if (n.join) { return { join: n.join, items: n.conditions.map(toDraft) }; }
  return Object.assign({}, n);
}

/** @private the builder's draft as a tree (an empty leaf or group is left out) */
function fromDraft(d) {
  let node;
  if (d.join) {
    const parts = d.items.map(fromDraft).filter(Boolean);
    if (!parts.length) { return null; }
    node = parts.length === 1 ? parts[0] : { join: d.join, conditions: parts };
  } else {
    const blank = d.op === 'blank' || d.op === 'notBlank';
    if (!d.column || (!blank && (d.op === 'in' || d.op === 'notIn' ? !(d.values || []).length : d.value === undefined || d.value === ''))) { return null; }
    node = { column: d.column, op: d.op };
    if (d.op === 'in' || d.op === 'notIn') { node.values = d.values; } else if (!blank) { node.value = d.value; if (d.op === 'between') { if (d.valueTo === undefined || d.valueTo === '') { return null; } node.valueTo = d.valueTo; } }
  }
  return d.negate ? { not: true, condition: node } : node;
}

/**
 * Opens the advanced filter dialog.
 * @param {Object} v the Grid
 * @returns {HTMLDialogElement}
 */
export function openAdvancedFilter(v) {
  const m = v.model, doc = v.doc, cols = m.columns.all().filter((c) => !c.system && !c.hidden);
  let draft = toDraft(m.getAdvancedFilter());
  const text = h(doc, 'textarea', { cls: 'dg-adv-text', attrs: { rows: '3', spellcheck: 'false', 'aria-label': tg('The filter as text'), placeholder: "Desk = 'RATES' AND (Qty > 5 OR Qty < -5)" } });
  const err = h(doc, 'div', { cls: 'dg-adv-error', attrs: { role: 'alert' } });
  const body = h(doc, 'div', { cls: 'dg-adv-body' });
  const dlg = h(doc, 'dialog', { cls: 'dg-dialog dg-adv', attrs: { 'aria-label': tg('Advanced filter') } });
  const treeNow = () => fromDraft(draft);
  const syncText = () => { text.value = formatAdvanced(treeNow(), m.columns); err.textContent = ''; };
  const opsOf = (c) => (c && c.type === 'number' ? NUM_OPS : TXT_OPS);
  const select = (options, value, label, on) => {
    const s = h(doc, 'select', { cls: 'dg-adv-sel', attrs: { 'aria-label': label } }, options.map(([k, t]) => h(doc, 'option', { text: t, attrs: { value: k } })));
    s.value = value;
    s.addEventListener('change', () => on(s.value));
    return s;
  };
  const input = (value, label, on, ph) => {
    const i = h(doc, 'input', { cls: 'dg-adv-in', attrs: { type: 'text', 'aria-label': label, placeholder: ph || '', value: value === undefined ? '' : String(value) } });
    i.addEventListener('input', () => on(i.value));
    return i;
  };
  const group = (g, parent, at) => {
    const box = h(doc, 'div', { cls: 'dg-adv-group' + (g.negate ? ' not' : ''), attrs: { role: 'group', 'aria-label': (g.negate ? tg('NOT ') : '') + g.join.toUpperCase() + ' group' } });
    const head = h(doc, 'div', { cls: 'dg-adv-head' });
    const neg = h(doc, 'label', { cls: 'dg-adv-neg' }, [h(doc, 'input', { attrs: { type: 'checkbox' } }), ' NOT']);
    neg.firstChild.checked = !!g.negate;
    neg.firstChild.addEventListener('change', () => { g.negate = neg.firstChild.checked; draw(); });
    head.append(neg, select([['and', 'all of (AND)'], ['or', 'any of (OR)']], g.join, 'Join', (x) => { g.join = x; draw(); }),
      buttonEl(doc, { cls: 'dg-btn', text: tg('+ Condition'), attrs: { type: 'button' }, on: { click: () => { g.items.push({ column: cols[0] ? cols[0].id : '', op: opsOf(cols[0])[0][0], value: '' }); draw(); } } }),
      buttonEl(doc, { cls: 'dg-btn', text: tg('+ Group'), attrs: { type: 'button' }, on: { click: () => { g.items.push({ join: 'and', items: [] }); draw(); } } }));
    if (parent) { head.append(buttonEl(doc, { cls: 'dg-btn', text: tg('Remove group'), attrs: { type: 'button' }, on: { click: () => { parent.items.splice(at, 1); draw(); } } })); }
    box.appendChild(head);
    g.items.forEach((n, i) => box.appendChild(n.join ? group(n, g, i) : leaf(n, g, i)));
    return box;
  };
  const leaf = (n, parent, at) => {
    const c = m.columns.get(n.column), row = h(doc, 'div', { cls: 'dg-adv-leaf' });
    const neg = h(doc, 'label', { cls: 'dg-adv-neg' }, [h(doc, 'input', { attrs: { type: 'checkbox', 'aria-label': tg('NOT') } }), ' NOT']);
    neg.firstChild.checked = !!n.negate;
    neg.firstChild.addEventListener('change', () => { n.negate = neg.firstChild.checked; syncText(); });
    const blank = n.op === 'blank' || n.op === 'notBlank';
    row.append(neg, select(cols.map((x) => [x.id, x.header]), n.column, 'Column', (x) => { n.column = x; if (!opsOf(m.columns.get(x)).some((o) => o[0] === n.op)) { n.op = 'equals'; } draw(); }),
      select(opsOf(c), n.op, 'Test', (x) => { n.op = x; draw(); }));
    if (n.op === 'in' || n.op === 'notIn') { row.append(input((n.values || []).join(', '), 'Values', (x) => { n.values = x.split(',').map((t) => t.trim()).filter(Boolean); syncText(); }, 'a, b, c')); }
    else if (!blank) {
      row.append(input(n.value, 'Value', (x) => { n.value = x; syncText(); }));
      if (n.op === 'between') { row.append(' and ', input(n.valueTo, 'Up to', (x) => { n.valueTo = x; syncText(); })); }
    }
    row.append(buttonEl(doc, { cls: 'dg-btn', text: '×', attrs: { type: 'button', 'aria-label': tg('Remove the condition') }, on: { click: () => { parent.items.splice(at, 1); draw(); } } }));
    return row;
  };
  const draw = () => { body.textContent = ''; body.appendChild(group(draft, null, 0)); syncText(); };
  text.addEventListener('input', () => {
    try { const t = text.value.trim() ? parseAdvanced(text.value, m.columns) : null; draft = toDraft(t); err.textContent = ''; body.textContent = ''; body.appendChild(group(draft, null, 0)); }
    catch (e) { err.textContent = e.message; }
  });
  const apply = () => {
    const tree = treeNow(), r = m.setAdvancedFilter(tree);
    if (!r.ok) { err.textContent = r.error; return; }
    v.say(tree ? 'Advanced filter: {n} rows' : 'Advanced filter cleared', tree ? { n: m.rowCount() } : undefined);
    dlg.close();
  };
  dlg.append(h(doc, 'div', { cls: 'dg-dialog-head' }, [h(doc, 'b', { text: tg('Advanced filter') }),
    buttonEl(doc, { cls: 'dg-btn dg-dialog-close', text: tg('Close'), attrs: { type: 'button' }, on: { click: () => dlg.close() } })]),
  body, text, err, h(doc, 'div', { cls: 'dg-adv-foot' }, [
    buttonEl(doc, { cls: 'dg-btn dg-adv-apply', text: tg('Apply'), attrs: { type: 'button' }, on: { click: apply } }),
    buttonEl(doc, { cls: 'dg-btn dg-adv-clear', text: tg('Clear'), attrs: { type: 'button' }, on: { click: () => { draft = toDraft(null); draw(); apply(); } } })]));
  (v.host.getRootNode && v.host.getRootNode().nodeType === 11 ? v.host.getRootNode() : doc.body).appendChild(dlg);
  draw();
  openDialog(dlg, { focus: '.dg-adv-apply' });
  dlg.addEventListener('close', () => dlg.remove());
  return dlg;
}
