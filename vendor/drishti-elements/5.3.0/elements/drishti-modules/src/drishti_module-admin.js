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
/* The parts of Admin → Modules: the tab strip (Installed, Available, Access, Activity) over panels the host fills, the per-module drawer (what the
   module is, where each node has it, the reason form for switching it), the per-node summary strip (each node, its fingerprint, whether it agrees)
   and the honest "not available on this server yet" state a tab shows where the server's part is not built. The parts draw what they are given and
   report what the person did; nothing here asks a server. */
import { h, buttonEl, rovingTabindex, announce, tx } from '../../drishti-kernel/src/drishti_index.js';
import { NOT_AVAILABLE } from './drishti_module-model.js';

let serial = 0;

/**
 * The state a part shows where the server cannot answer yet: one sentence, what it needs and the endpoint it will read, so an administrator
 * knows what is missing and nothing is invented.
 * @param {Document} doc
 * @param {{title: string, needs?: string, endpoint?: string, work?: string}} o
 * @returns {HTMLElement}
 */
export function unavailableState(doc, o) {
  return h(doc, 'div', { cls: 'drishti-modunavail', attrs: { role: 'status' }, data: { unavailable: '1' } }, [
    h(doc, 'strong', { cls: 'drishti-modunavail-title', text: o.title }),
    h(doc, 'p', { cls: 'drishti-modunavail-said', text: NOT_AVAILABLE + (o.work ? ' (' + o.work + ')' : '') + '.' }),
    o.needs ? h(doc, 'p', { cls: 'drishti-modunavail-needs', text: o.needs }) : null,
    o.endpoint ? h(doc, 'p', { cls: 'drishti-modunavail-endpoint' }, [h(doc, 'span', { text: tx('It will read ') }), h(doc, 'code', { text: o.endpoint })]) : null
  ]);
}

/**
 * @typedef {Object} TabSpec
 * @property {string} id
 * @property {string} label
 * @property {(number|string)} [count] a chip beside the label
 * @property {HTMLElement} panel what the tab shows
 */

/** A tab strip over panels (the ARIA tab pattern: Left, Right, Home, End move, the panel of the selected tab is shown). */
export class ModuleTabs {
  /**
   * @param {Document} doc
   * @param {{tabs: TabSpec[], active?: string, onChange?: function(string): void, label?: string}} o
   */
  constructor(doc, o) {
    this.doc = doc;
    this.o = o;
    const base = 'drishti-modtabs-' + (++serial);
    this.strip = h(doc, 'div', { cls: 'drishti-modtabs-strip', attrs: { role: 'tablist', 'aria-label': o.label || tx('Modules') } });
    this.tabs = o.tabs.map((t) => {
      const btn = buttonEl(doc, { cls: 'drishti-modtab', attrs: { role: 'tab', id: base + '-t-' + t.id, 'aria-controls': base + '-p-' + t.id, 'aria-selected': 'false', tabindex: '-1' }, data: { tab: t.id }, on: { click: () => this.select(t.id) } }, [
        h(doc, 'span', { text: t.label }), t.count !== undefined && t.count !== null ? h(doc, 'span', { cls: 'drishti-chip drishti-modtab-count', text: String(t.count) }) : null]);
      t.panel.setAttribute('role', 'tabpanel');
      t.panel.setAttribute('id', base + '-p-' + t.id);
      t.panel.setAttribute('aria-labelledby', base + '-t-' + t.id);
      t.panel.hidden = true;
      this.strip.appendChild(btn);
      return { spec: t, btn };
    });
    this.rove = rovingTabindex(this.strip, { selector: 'button', orientation: 'horizontal', wrap: true, onMove: (el) => this.select(el.dataset.tab) });
    this.element = h(doc, 'div', { cls: 'drishti-modtabs', data: { moduleTabs: '1' } }, [this.strip].concat(o.tabs.map((t) => t.panel)));
    this.current = null;
    this.select(o.active && o.tabs.some((t) => t.id === o.active) ? o.active : o.tabs[0].id, true);
  }

  /**
   * Selects a tab.
   * @param {string} id
   * @param {boolean} [quiet] no change event
   * @returns {void}
   */
  select(id, quiet) {
    if (id === this.current) { return; }
    this.current = id;
    this.tabs.forEach((t) => {
      const on = t.spec.id === id;
      t.btn.setAttribute('aria-selected', on ? 'true' : 'false');
      t.btn.setAttribute('tabindex', on ? '0' : '-1');
      t.btn.classList[on ? 'add' : 'remove']('drishti-modtab-on');
      t.spec.panel.hidden = !on;
    });
    if (!quiet && this.o.onChange) { this.o.onChange(id); }
  }
}

/**
 * @typedef {Object} DrawerSection
 * @property {string} title
 * @property {Array<[string, (string|Node)]>} [rows] label and value
 * @property {Node} [node] a ready part instead of rows
 */

/** The per-module drawer: a side panel (not modal) with sections, a switch action with a required reason, and a close button. */
export class ModuleDrawer {
  /**
   * @param {Document} doc
   * @param {{onClose?: function(): void, onSwitch?: function(string, boolean, string): Promise<(string|undefined)>}} [o] onSwitch(id, on, reason)
   */
  constructor(doc, o) {
    this.doc = doc;
    this.o = o || {};
    this.title = h(doc, 'h2', { cls: 'drishti-moddrawer-title', attrs: { id: 'drishti-moddrawer-title-' + (++serial) } });
    this.body = h(doc, 'div', { cls: 'drishti-moddrawer-body' });
    this.said = h(doc, 'p', { cls: 'drishti-moddrawer-said', attrs: { role: 'status', 'aria-live': 'polite' } });
    this.close = buttonEl(doc, { cls: 'drishti-moddrawer-close', attrs: { 'aria-label': tx('Close the module details') }, text: '×', on: { click: () => this.hide() } });
    this.element = h(doc, 'aside', { cls: 'drishti-moddrawer', attrs: { role: 'complementary', 'aria-labelledby': this.title.id, hidden: true }, data: { moduleDrawer: '1' } }, [h(doc, 'div', { cls: 'drishti-moddrawer-head' }, [this.title, this.close]), this.body, this.said]);
    this.element.addEventListener('keydown', (e) => { if (e.key === 'Escape') { this.hide(); } });
  }

  /**
   * Shows a module.
   * @param {{id: string, title: string, enabled: boolean, subtitle?: string, sections: DrawerSection[], canSwitch?: boolean}} m
   * @returns {void}
   */
  show(m) {
    const doc = this.doc;
    this.current = m;
    this.title.textContent = m.title;
    this.body.textContent = '';
    this.said.textContent = '';
    this.element.setAttribute('data-module', m.id);
    if (m.subtitle) { this.body.appendChild(h(doc, 'p', { cls: 'drishti-moddrawer-sub', text: m.subtitle })); }
    m.sections.forEach((s) => {
      const sec = h(doc, 'section', { cls: 'drishti-moddrawer-sec' }, [h(doc, 'h3', { text: s.title })]);
      if (s.node) { sec.appendChild(s.node); }
      if (s.rows) {
        const dl = h(doc, 'dl', { cls: 'drishti-moddrawer-rows' });
        s.rows.forEach((r) => { dl.appendChild(h(doc, 'dt', { text: r[0] })); dl.appendChild(h(doc, 'dd', {}, [typeof r[1] === 'string' ? r[1] : r[1]])); });
        sec.appendChild(dl);
      }
      this.body.appendChild(sec);
    });
    if (m.canSwitch !== false && this.o.onSwitch) { this.body.appendChild(this.switchForm(m)); }
    this.element.hidden = false;
  }

  /** @private */
  switchForm(m) {
    const doc = this.doc, next = !m.enabled;
    const why = h(doc, 'input', { cls: 'drishti-moddrawer-reason', attrs: { type: 'text', maxlength: '500', placeholder: tx('Reason (required, kept in the audit log)'), 'aria-label': tx('Reason for the change'), required: true } });
    const go = buttonEl(doc, { cls: 'drishti-btn' + (next ? ' drishti-primary' : ''), text: next ? tx('Switch on') : tx('Switch off'), attrs: { 'data-switch-to': next ? 'on' : 'off' } });
    go.addEventListener('click', async () => {
      const reason = String(why.value || '').trim();
      if (!reason) { this.say(tx('A reason is needed.'), true); why.focus(); return; }
      go.disabled = true;
      try {
        const text = await this.o.onSwitch(m.id, next, reason);
        m.enabled = next;
        this.show(m);
        this.say(text || (m.title + (next ? ' is on.' : ' is off.')), false);
      } catch (e) { this.say(String(e && e.message ? e.message : e), true); go.disabled = false; }
    });
    return h(doc, 'form', { cls: 'drishti-moddrawer-switch', attrs: { novalidate: true, 'data-switch-form': '1' }, on: { submit: (e) => e.preventDefault() } }, [h(doc, 'label', {}, [h(doc, 'span', { text: next ? tx('Switch ') + m.title + ' on for everyone' : tx('Switch ') + m.title + tx(' off for everyone') }), why]), go]);
  }

  /**
   * Says a sentence in the drawer.
   * @param {string} text
   * @param {boolean} [bad]
   * @returns {void}
   */
  say(text, bad) {
    this.said.textContent = text;
    if (bad) { this.said.setAttribute('data-bad', '1'); } else { this.said.removeAttribute('data-bad'); }
    announce(text, { politeness: bad ? 'assertive' : 'polite', document: this.doc });
  }

  /** Hides the drawer. @returns {void} */
  hide() {
    this.element.hidden = true;
    this.current = null;
    if (this.o.onClose) { this.o.onClose(); }
  }
}

/**
 * The per-node summary strip: one chip per node (its name, a "this node" mark, its fingerprint, agree or differs) and the cluster's sentence.
 * @param {Document} doc
 * @param {{nodes: Array<{id: string, self?: boolean, routable?: boolean, fingerprint?: string, agrees?: boolean}>, summary?: string}} o
 * @returns {HTMLElement}
 */
export function nodeStrip(doc, o) {
  const nodes = o.nodes || [];
  const chips = nodes.map((n) => h(doc, 'li', { cls: 'drishti-nodechip' + (n.agrees === false ? ' drishti-bad' : n.routable === false ? ' drishti-warn' : ' drishti-ok'), data: { node: n.id, agrees: n.agrees === false ? 'false' : 'true' } }, [
    h(doc, 'b', { text: n.id + (n.self ? tx(' (this node)') : '') }),
    h(doc, 'code', { text: n.fingerprint ? String(n.fingerprint).slice(0, 8) : 'no fingerprint' }),
    h(doc, 'span', { text: n.routable === false ? tx('not reachable') : n.agrees === false ? 'differs' : 'agrees' })]));
  const agree = nodes.filter((n) => n.agrees !== false).length;
  return h(doc, 'div', { cls: 'drishti-nodestrip', data: { nodeStrip: '1' } }, [
    h(doc, 'span', { cls: 'drishti-nodestrip-sum', text: o.summary || (nodes.length ? agree + tx(' of ') + nodes.length + (nodes.length === 1 ? tx(' node agrees on the set') : tx(' nodes agree on the set')) : tx('No node reported')) }),
    h(doc, 'ul', { cls: 'drishti-nodestrip-list', attrs: { 'aria-label': tx('Nodes') } }, chips)]);
}
