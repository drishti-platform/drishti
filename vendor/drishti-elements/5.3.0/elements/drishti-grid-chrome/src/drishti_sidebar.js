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
/* drishti-grid-chrome, the side panel (grid parity E20): a strip of tabs at the grid's right edge that opens a pane: Columns (a search, a check box and two pin
   buttons for each column, Show all, Autosize all, Size to fit), Filters (each active filter in words, cleared one by one) and the host's own panes
   (`render(el, ctx)` draws into the pane each time it opens and may give back a function that cleans up). One pane is open at a time; a tab opens and closes
   it; Escape in a pane closes it and the focus goes back to its tab. A phone gets the strip under the grid and the pane over the rows. */
import { buttonEl, tg } from '../../drishti-kernel/src/drishti_index.js';
import { filterWords } from '../../drishti-values/src/drishti_index.js';
import { sizeToFit } from './drishti_fit.js';

/** @private the panes the option names, as {id, label, icon, render} (a name of a built-in, or the host's object) */
function panesOf(o, builtins) {
  const want = o === true || !o || !Array.isArray(o.panes) ? ['columns', 'filters'] : o.panes;
  return want.map((p) => (typeof p === 'string' ? builtins[p] : p && p.id && typeof p.render === 'function' ? { id: p.id, label: p.label || p.id, icon: p.icon || '▤', render: p.render } : null)).filter(Boolean);
}

/** @private a number for each panel's id */
let paneSeq = 0;

/**
 * Puts the side panel on a grid.
 * @param {Object} view the Grid
 * @returns {{open: function(string): boolean, close: function(): void, toggle: function(string): void, isOpen: function(): ?string, el: ?Element, panes: string[]}}
 */
export function attach(view) {
  const m = view.model, doc = view.doc, opt = view.o.sidePanel;
  let el = null, tabs = null, pane = null, openId = null, cleanup = null, search = '';
  const head = (id) => (m.columns.get(id) || {}).header || id;

  const columnsPane = (box) => {
    const bar = doc.createElement('div'); bar.className = 'dg-sb-row';
    const q = doc.createElement('input'); q.type = 'search'; q.className = 'dg-sb-search'; q.placeholder = tg('Search columns'); q.value = search; q.setAttribute('aria-label', tg('Search columns'));
    bar.appendChild(q);
    const list = doc.createElement('ul'); list.className = 'dg-sb-list'; list.setAttribute('aria-label', tg('Columns'));
    const draw = () => {
      list.textContent = '';
      const words = search.toLowerCase().split(/\s+/).filter(Boolean);
      m.columns.all().filter((c) => !c.system && !c.rowNumber && words.every((w) => (c.header + ' ' + c.id).toLowerCase().indexOf(w) >= 0)).forEach((c) => {
        const li = doc.createElement('li'); li.className = 'dg-sb-item'; li.setAttribute('data-col', c.id);
        const lab = doc.createElement('label'), cb = doc.createElement('input'); cb.type = 'checkbox'; cb.checked = !c.hidden; cb.setAttribute('aria-label', tg('Show {name}', { name: c.header }));
        cb.addEventListener('change', () => m.columns.setVisible(c.id, cb.checked));
        const t = doc.createElement('span'); t.textContent = c.header;
        lab.append(cb, t);
        const locked = !!(c.fixedPin || c.fixedPlace);
        const pin = (side, glyph) => buttonEl(doc, { cls: 'dg-sb-pin' + (c.pinned === side ? ' on' : ''), text: glyph, attrs: { 'aria-pressed': String(c.pinned === side), 'aria-label': (c.pinned === side ? tg('Unpin ') : tg('Pin ')) + c.header + (c.pinned === side ? '' : ' ' + side), disabled: locked || null, title: locked ? c.header + ' stays ' + (c.pinned ? 'pinned ' + c.pinned : 'unpinned') : null },
          on: { click: () => m.columns.pin(c.id, c.pinned === side ? null : side) } });
        li.append(lab, pin('left', '⇤'), pin('right', '⇥'));
        list.appendChild(li);
      });
    };
    q.addEventListener('input', () => { search = q.value; draw(); });
    const acts = doc.createElement('div'); acts.className = 'dg-sb-row';
    const act = (text, fn) => buttonEl(doc, { cls: 'dg-btn', text: text, on: { click: fn } });
    acts.append(act('Show all', () => { m.columns.all().forEach((c) => { if (c.hidden) { m.columns.setVisible(c.id, true); } }); }), act('Autosize all', () => view.autosize(-1)), act('Size to fit', () => sizeToFit(view)));
    box.append(bar, list, acts);
    draw();
    const off = m.columns.events.on('changed', (p) => { if (p.what !== 'width') { draw(); } });
    return () => { if (typeof off === 'function') { off(); } };
  };

  const filtersPane = (box) => {
    const list = doc.createElement('ul'); list.className = 'dg-sb-list'; list.setAttribute('aria-label', tg('Active filters'));
    const draw = () => {
      list.textContent = '';
      const ids = Object.keys(m.filterModel || {});
      if (!ids.length && !(m.rowModel.quickFilter)) { const li = doc.createElement('li'); li.className = 'dg-sb-empty'; li.textContent = tg('No filters'); list.appendChild(li); }
      ids.forEach((id) => {
        const li = doc.createElement('li'); li.className = 'dg-sb-item'; li.setAttribute('data-col', id);
        const t = doc.createElement('span'); t.textContent = filterWords({ [id]: m.filterModel[id] }, head);
        const next = Object.assign({}, m.filterModel); delete next[id];
        li.append(t, buttonEl(doc, { cls: 'dg-sb-x', text: '×', attrs: { 'aria-label': tg('Clear the filter on {name}', { name: head(id) }) }, on: { click: () => { m.setFilterModel(next); } } }));
        list.appendChild(li);
      });
    };
    const acts = doc.createElement('div'); acts.className = 'dg-sb-row';
    acts.appendChild(buttonEl(doc, { cls: 'dg-btn', text: tg('Clear all filters'), on: { click: () => { m.setFilterModel({}); } } }));
    box.append(list, acts);
    draw();
    const off = m.on('filterChanged', draw);
    return () => { if (typeof off === 'function') { off(); } };
  };

  const builtins = { columns: { id: 'columns', label: tg('Columns'), icon: '▥', render: columnsPane }, filters: { id: 'filters', label: tg('Filters'), icon: '⏷', render: filtersPane } };
  const panes = panesOf(opt, builtins);

  /** @private the one tab in the tab order */
  const rove = (id) => {
    const list = Array.from(tabs.children), at = list.findIndex((b) => b.getAttribute('data-pane') === id);
    list.forEach((b, i) => { b.tabIndex = i === (at < 0 ? 0 : at) ? 0 : -1; });
  };
  const show = (id) => {
    if (cleanup) { cleanup(); cleanup = null; }
    pane.textContent = '';
    openId = id;
    el.setAttribute('data-open', id || '');
    pane.hidden = !id;
    Array.from(tabs.children).forEach((b) => { const on = b.getAttribute('data-pane') === id; b.setAttribute('aria-selected', String(on)); b.classList.toggle('on', on); });
    rove(id);
    if (!id) { return; }
    const p = panes.find((x) => x.id === id);
    pane.setAttribute('aria-label', p.label);
    const out = p.render(pane, { view: view, model: m, close: () => api.close() });
    cleanup = typeof out === 'function' ? out : null;
  };
  const api = {
    open: (id) => { if (!panes.some((p) => p.id === id)) { return false; } show(id); return true; },
    close: () => show(null),
    toggle: (id) => show(openId === id ? null : id),
    isOpen: () => openId,
    get el() { return el; },
    panes: panes.map((p) => p.id)
  };
  view.sidePanelApi = api;
  view.sizeToFit = () => sizeToFit(view);
  const start = opt && typeof opt === 'object' && opt.open ? opt.open : null;
  view.onShell((v, R) => {
    if (cleanup) { cleanup(); cleanup = null; }
    el = doc.createElement('aside'); el.className = 'dg-sidebar'; el.setAttribute('aria-label', tg('Side panel'));
    tabs = doc.createElement('div'); tabs.className = 'dg-sb-tabs'; tabs.setAttribute('role', 'tablist'); tabs.setAttribute('aria-orientation', 'vertical');
    panes.forEach((p) => {
      const b = buttonEl(doc, { cls: 'dg-sb-tab', attrs: { role: 'tab', 'aria-selected': 'false', 'aria-label': p.label, title: p.label }, data: { pane: p.id }, on: { click: () => api.toggle(p.id) } });
      const g = doc.createElement('span'); g.setAttribute('aria-hidden', 'true'); g.textContent = p.icon; const t = doc.createElement('span'); t.className = 'dg-sb-label'; t.textContent = p.label;
      b.append(g, t); tabs.appendChild(b);
    });
    pane = doc.createElement('div'); pane.className = 'dg-sb-pane'; pane.setAttribute('role', 'tabpanel'); pane.hidden = true;
    pane.id = 'dg-sbp-' + (++paneSeq);
    Array.from(tabs.children).forEach((b) => b.setAttribute('aria-controls', pane.id));
    tabs.addEventListener('keydown', (e) => {
      const list = Array.from(tabs.children), at = list.indexOf(doc.activeElement);
      if (at < 0 || e.altKey || e.ctrlKey || e.metaKey) { return; }
      const to = e.key === 'ArrowDown' || e.key === 'ArrowRight' ? (at + 1) % list.length : e.key === 'ArrowUp' || e.key === 'ArrowLeft' ? (at + list.length - 1) % list.length
        : e.key === 'Home' ? 0 : e.key === 'End' ? list.length - 1 : -1;
      if (to < 0) { return; }
      e.preventDefault(); e.stopPropagation();
      rove(list[to].getAttribute('data-pane') === openId ? openId : null);
      list[to].tabIndex = 0; list[to].focus();
    });
    rove(null);
    el.addEventListener('keydown', (e) => { if (e.key === 'Escape' && openId) { e.stopPropagation(); const id = openId; api.close(); const b = tabs.querySelector('[data-pane="' + id + '"]'); if (b) { b.focus(); } } });
    el.append(pane, tabs);
    R.main.insertBefore(el, R.center.nextSibling);
    const keep = openId || start;
    openId = null;
    if (keep) { api.open(keep); }
  });
  return api;
}
