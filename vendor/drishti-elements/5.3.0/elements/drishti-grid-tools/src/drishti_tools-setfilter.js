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
/* The set filter panel (grid parity E23): a column's members as a checked list in a menu, for any number of them (100,000 and more): the list is
   windowed (only the rows in view are drawn), a search box narrows it (case and accents ignored), each member shows its count, (Select all) works on
   what the search shows, blanks are a member of their own. A member list that arrives late (the members option answers with a promise) fills the open
   panel. The filter is the column's {type: 'set'} filter: values when few are kept, excluded when few are left out. */
import { h, tg } from '../../drishti-kernel/src/drishti_index.js';

const ROW = 24, VIEW = 9;                                                       // a row's height, the rows in view
const fold = (s) => String(s).normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase();

/**
 * What a set filter keeps, as the members' texts.
 * @param {?Object} f the column's filter
 * @param {Array<{text: string, value: *}>} members
 * @returns {Set<string>} the texts kept (all of them when the filter is not a set filter)
 */
export function keptBy(f, members) {
  const key = (x) => (x === null || x === undefined ? null : String(x));
  if (!f || f.type !== 'set') { return new Set(members.map((x) => x.text)); }
  if (f.values) { const want = new Set(f.values.map(key)); return new Set(members.filter((x) => want.has(key(x.value))).map((x) => x.text)); }
  const out = new Set(f.excluded ? f.excluded.map(key) : []);
  return new Set(members.filter((x) => !out.has(key(x.value))).map((x) => x.text));
}

/**
 * The set filter for the members kept (null when all are kept).
 * @param {Set<string>} kept texts
 * @param {Array<{text: string, value: *}>} members
 * @returns {?Object}
 */
export function setFilterOf(kept, members) {
  if (kept.size >= members.length) { return null; }
  const left = members.length - kept.size;
  const val = (x) => (x.value === undefined ? null : x.value);
  return left <= kept.size ? { type: 'set', excluded: members.filter((x) => !kept.has(x.text)).map(val) } : { type: 'set', values: members.filter((x) => kept.has(x.text)).map(val) };
}

/**
 * Opens a column's set filter panel under an anchor.
 * @param {Object} v the Grid
 * @param {Object} col the column
 * @param {Element} anchor
 * @returns {void}
 */
export function openSetFilter(v, col, anchor) {
  const m = v.model, doc = v.doc;
  let members = [], shown = [], kept = new Set(), top = 0, active = 0, built = null;
  const q = { text: '' };
  const make = () => {
    const search = h(doc, 'input', { cls: 'dg-sf-search', attrs: { type: 'search', placeholder: tg('Search…'), 'aria-label': tg('Search {name}', { name: col.header }), autocomplete: 'off' } });
    const all = h(doc, 'input', { cls: 'dg-sf-all', attrs: { type: 'checkbox', id: 'dg-sf-all-' + col.id } });
    const allLabel = h(doc, 'label', { cls: 'dg-sf-allrow', attrs: { for: 'dg-sf-all-' + col.id } }, [all, h(doc, 'span', { cls: 'dg-sf-alltext', text: tg('(Select all)') })]);
    const spacer = h(doc, 'div', { cls: 'dg-sf-spacer' });
    const rows = h(doc, 'div', { cls: 'dg-sf-rows' });
    const list = h(doc, 'div', { cls: 'dg-sf-list', attrs: { role: 'listbox', 'aria-multiselectable': 'true', 'aria-label': tg('{name} members', { name: col.header }), tabindex: '0' } }, [spacer, rows]);
    const note = h(doc, 'div', { cls: 'dg-sf-note', attrs: { role: 'status' } });
    const root = h(doc, 'div', { cls: 'dg-sf', attrs: { role: 'group', 'aria-label': tg('Filter {name}', { name: col.header }) } }, [search, allLabel, list, note]);
    const apply = () => {
      const fm = Object.assign({}, m.filterModel), f = setFilterOf(kept, members);
      if (f) { fm[col.id] = f; } else { delete fm[col.id]; }
      m.setFilterModel(fm);
    };
    const draw = () => {
      spacer.style.height = shown.length * ROW + 'px';
      const first = Math.max(0, Math.floor(list.scrollTop / ROW) - 2), last = Math.min(shown.length, first + VIEW + 5);
      rows.textContent = '';
      rows.style.transform = 'translateY(' + first * ROW + 'px)';
      for (let i = first; i < last; i++) {
        const x = shown[i], on = kept.has(x.text);
        const box = h(doc, 'input', { attrs: { type: 'checkbox', tabindex: '-1', 'aria-hidden': 'true' } });
        box.checked = on;
        rows.appendChild(h(doc, 'div', { cls: 'dg-sf-row' + (on ? ' on' : '') + (i === active ? ' active' : ''), attrs: { role: 'option', 'aria-selected': String(on), id: 'dg-sf-' + i }, data: { i: String(i) },
          style: { height: ROW + 'px' } }, [box, h(doc, 'span', { cls: 'dg-sf-text', text: x.text }), h(doc, 'span', { cls: 'dg-sf-count', text: x.count === undefined ? '' : String(x.count) })]));
      }
      list.setAttribute('aria-activedescendant', active < shown.length ? 'dg-sf-' + active : '');
      const n = shown.filter((x) => kept.has(x.text)).length;
      all.checked = shown.length > 0 && n === shown.length;
      all.indeterminate = n > 0 && n < shown.length;
      allLabel.querySelector('.dg-sf-alltext').textContent = q.text ? tg('(Select all results)') : tg('(Select all)');
      note.textContent = kept.size + ' of ' + members.length + ' selected' + (q.text ? ', ' + shown.length + ' shown' : '');
    };
    const refilter = () => {
      const words = fold(q.text).split(/\s+/).filter(Boolean);
      shown = words.length ? members.filter((x) => { const t = fold(x.text); return words.every((w) => t.indexOf(w) >= 0); }) : members;
      active = Math.min(active, Math.max(0, shown.length - 1));
      list.scrollTop = 0;
      draw();
    };
    const toggle = (i) => {
      const x = shown[i];
      if (!x) { return; }
      if (kept.has(x.text)) { kept.delete(x.text); } else { kept.add(x.text); }
      apply(); draw();
    };
    list.addEventListener('scroll', draw);
    rows.addEventListener('click', (e) => { const r = e.target.closest('.dg-sf-row'); if (r) { active = +r.dataset.i; toggle(active); } });
    all.addEventListener('change', () => {
      shown.forEach((x) => { if (all.checked) { kept.add(x.text); } else { kept.delete(x.text); } });
      apply(); draw();
    });
    search.addEventListener('input', () => { q.text = search.value; refilter(); });
    root.addEventListener('keydown', (e) => {
      if (e.key === 'Escape') { return; }                                         // the menu closes
      e.stopPropagation();
      const mv = (to) => { active = Math.max(0, Math.min(shown.length - 1, to)); const lo = active * ROW; if (lo < list.scrollTop) { list.scrollTop = lo; } else if (lo + ROW > list.scrollTop + VIEW * ROW) { list.scrollTop = lo + ROW - VIEW * ROW; } draw(); };
      if (e.key === 'ArrowDown') { e.preventDefault(); if (e.target === search) { list.focus(); } else { mv(active + 1); } }
      else if (e.key === 'ArrowUp') { e.preventDefault(); if (e.target === list && active === 0) { search.focus(); } else { mv(active - 1); } }
      else if (e.key === 'PageDown') { e.preventDefault(); mv(active + VIEW); }
      else if (e.key === 'PageUp') { e.preventDefault(); mv(active - VIEW); }
      else if ((e.key === ' ' || e.key === 'Enter') && e.target === list) { e.preventDefault(); toggle(active); }
    });
    return { root: root, search: search, list: list, set: (next) => { members = next; kept = keptBy(m.filterModel[col.id], members); refilter(); } };
  };
  const panel = () => {
    if (!built) { built = make(); }
    const now = v.membersOf(col.id);
    if (now !== members && (now.length !== members.length || !members.length)) { built.set(now); }
    return built.root;
  };
  const menu = v.menu.open([{ heading: tg('Show {name}', { name: col.header }) }, { panel: panel }], { anchor: anchor, label: tg('Filter {name}', { name: col.header }), theme: v.host, run: () => {} });
  if (built) { built.search.focus(); }
  return menu;
}
