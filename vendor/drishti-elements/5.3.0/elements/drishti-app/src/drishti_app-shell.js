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
/* The application shell: the frame of a screen built from options alone. A skip link, the top bar (the brand, the command line, an
   as-of slot, an icon row with counts), a sub-bar (facts and actions of the page), link tabs, the main region, a footer and a tray of
   notifications; the page's own state travels in one query parameter (route state). Parts are options, each optional; a host changes
   them later with setBar, setSubBar, setTabs, setFooter. It names no product, page or mnemonic: the host's hooks do. Colours and spacing
   are css/drishti_shell.css (tokens only, no style attribute). */
import { h, safeUrl, buttonEl, tx } from '../../drishti-kernel/src/drishti_index.js';
import { announce } from '../../drishti-kernel/src/drishti_index.js';
import { ToastTray } from '../../drishti-kernel/src/drishti_index.js';
import { RouteState } from './drishti_route-state.js';
import { CommandLine } from './drishti_command-line.js';
import { AsOf } from './drishti_asof.js';

/**
 * @typedef {Object} ShellBarItem
 * @property {string} id
 * @property {string} label what it is, in words (the text alternative of an icon)
 * @property {(string|Node|function(Document): Node)} [icon] a glyph, or the host's own drawing; without one the label shows
 * @property {number} [count] a count beside it ("3"); 0 and undefined show none
 * @property {string} [href] a link (a safe address only)
 * @property {function(ShellBarItem): void} [run] or a button's action
 * @property {string} [tone] good, warn or bad: the count's tone
 */

/**
 * @typedef {Object} ShellOptions
 * @property {{text: string, href: string, label: string}} [brand] the product's name and where it goes (the host's, from its config)
 * @property {(CommandLine|Object|Node)} [commandLine] a CommandLine, the options of one (the shell makes it: mnemonics, suggest, ...), or any
 *   node the host puts in the middle of the bar
 * @property {(AsOf|Object|Node)} [asOf] an AsOf control, the options of one, or any node for the as-of slot
 * @property {ShellBarItem[]} [bar] the icon row
 * @property {{facts: Array<{label: string, value: string, tone: string}>, actions: Array<{id: string, label: string, href: string, run: function(): void, disabled: boolean}>, title: string}} [subBar]
 * @property {Array<{id: string, label: string, href: string, count: number}>} [tabs]
 * @property {string} [current] the id of the current tab
 * @property {{text: string, items: Array<{text: string, href: string}>}} [footer]
 * @property {Node} [main] the content
 * @property {RouteState} [route] the page's state in the address
 * @property {Object} [state] the state to start with (default: the address's)
 * @property {string} [navLabel='Primary'] names the bar's navigation for a screen reader
 * @property {string} [skipLabel='Skip to content']
 * @property {number} [toastMs=9000]
 */

let seq = 0;

/** The application shell. */
export class AppShell {
  /** @param {Document} doc @param {ShellOptions} [o] */
  constructor(doc, o) {
    this.doc = doc;
    this.o = Object.assign({ navLabel: 'Primary', skipLabel: 'Skip to content', toastMs: 9000 }, o);
    this.id = 'drishti-shell-' + (++seq);
    this.hear = new Map();
    this.state = Object.assign({}, this.o.state || (this.o.route && this.o.route.read()) || {});
    this.items = [];
    this.tabs = [];
    this.skip = h(doc, 'a', { cls: 'drishti-shell-skip', text: this.o.skipLabel, attrs: { href: '#' + this.id + '-main' },
      on: { click: (e) => { e.preventDefault(); this.main.focus(); } } });
    this.brand = h(doc, 'a', { cls: 'drishti-shell-brand', attrs: { href: (this.o.brand && safeUrl(this.o.brand.href)) || '/' }, text: (this.o.brand && this.o.brand.text) || '' });
    if (this.o.brand && this.o.brand.label) { this.brand.setAttribute('aria-label', this.o.brand.label); }
    const part = (v, Make) => (!v ? null : v instanceof Make ? v : v.nodeType ? v : new Make(doc, v));
    const cl = part(this.o.commandLine, CommandLine), ao = part(this.o.asOf, AsOf);
    /** the shell's command line, when it has one (a CommandLine) */
    this.commandLine = cl && cl.el ? cl : null;
    /** the shell's as-of control, when it has one (an AsOf) */
    this.asOf = ao && ao.el ? ao : null;
    this.cmd = h(doc, 'div', { cls: 'drishti-shell-cmd' }, [cl && cl.el ? cl.el : cl]);
    this.asOfSlot = h(doc, 'div', { cls: 'drishti-shell-asof' }, [ao && ao.el ? ao.el : ao]);
    this.iconRow = h(doc, 'ul', { cls: 'drishti-shell-icons', attrs: { role: 'list' } });
    this.nav = h(doc, 'nav', { cls: 'drishti-shell-nav', attrs: { 'aria-label': this.o.navLabel } }, [this.iconRow]);
    this.top = h(doc, 'header', { cls: 'drishti-shell-bar', attrs: { role: 'banner' } }, [this.brand, this.cmd, this.asOfSlot, this.nav]);
    this.sub = h(doc, 'div', { cls: 'drishti-shell-sub', attrs: { role: 'region', hidden: '' } });
    this.tabBar = h(doc, 'nav', { cls: 'drishti-shell-tabs', attrs: { 'aria-label': tx('Sections'), hidden: '' } });
    this.main = h(doc, 'main', { cls: 'drishti-shell-main', attrs: { id: this.id + '-main', tabindex: '-1' } }, [this.o.main]);
    this.foot = h(doc, 'footer', { cls: 'drishti-shell-foot', attrs: { role: 'contentinfo', hidden: '' } });
    this.toasts = new ToastTray({ document: doc, className: 'drishti-shell-toasts', timeout: this.o.toastMs, max: 4, parent: null });
    this.el = h(doc, 'div', { cls: 'drishti-shell', attrs: { id: this.id } }, [this.skip, this.top, this.sub, this.tabBar, this.main, this.foot, this.toasts.tray]);
    this.setBar(this.o.bar || []);
    if (this.o.subBar) { this.setSubBar(this.o.subBar); }
    if (this.o.tabs) { this.setTabs(this.o.tabs, this.o.current); }
    if (this.o.footer) { this.setFooter(this.o.footer); }
    if (this.o.route) { this.stop = this.o.route.onChange((s) => { this.state = s || {}; this.emit('state', { state: this.get() }); }); }
  }

  /**
   * Hears an event: tab {id}, bar {id}, action {id}, state {state}.
   * @param {('tab'|'bar'|'action'|'state')} type
   * @param {function(Object): void} fn
   * @returns {function(): void}
   */
  on(type, fn) {
    if (!this.hear.has(type)) { this.hear.set(type, []); }
    this.hear.get(type).push(fn);
    return () => { this.hear.set(type, this.hear.get(type).filter((f) => f !== fn)); };
  }

  /** @private */
  emit(type, payload) { (this.hear.get(type) || []).slice().forEach((f) => f(payload)); }

  /** @private an icon as a node */
  icon(i) {
    if (!i) { return null; }
    if (typeof i === 'function') { return i(this.doc); }
    if (typeof i === 'string') { return h(this.doc, 'span', { cls: 'drishti-shell-glyph', text: i, attrs: { 'aria-hidden': 'true' } }); }
    return i;
  }

  /** @private an item's inner nodes */
  inner(it, withLabel) {
    const n = it.count > 0 ? h(this.doc, 'span', { cls: 'drishti-shell-count' + (it.tone ? ' drishti-shell-count-' + it.tone : ''), text: it.count > 99 ? '99+' : String(it.count), attrs: { 'aria-hidden': 'true' } }) : null;
    return [this.icon(it.icon), withLabel || !it.icon ? h(this.doc, 'span', { cls: 'drishti-shell-label', text: it.label }) : h(this.doc, 'span', { cls: 'drishti-visually-hidden', text: it.label }), n];
  }

  /**
   * Replaces the icon row.
   * @param {ShellBarItem[]} items
   * @returns {AppShell}
   */
  setBar(items) {
    this.items = items.slice();
    while (this.iconRow.firstChild) { this.iconRow.removeChild(this.iconRow.firstChild); }
    this.items.forEach((it) => {
      const href = it.href ? safeUrl(it.href) : null;
      const common = { cls: 'drishti-shell-item', data: { id: it.id }, attrs: { title: it.label, 'aria-label': it.count > 0 ? it.label + ', ' + it.count : it.label } };
      const el = href ? h(this.doc, 'a', Object.assign({}, common, { attrs: Object.assign({ href: href }, common.attrs), on: { click: () => this.emit('bar', { id: it.id }) } }), this.inner(it))
        : buttonEl(this.doc, Object.assign({}, common, { attrs: Object.assign({ type: 'button' }, common.attrs), on: { click: () => { this.emit('bar', { id: it.id }); if (it.run) { it.run(it); } } } }), this.inner(it));
      this.iconRow.appendChild(h(this.doc, 'li', {}, [el]));
    });
    return this;
  }

  /**
   * Sets the count of one bar item (the bell, the inbox); announced when it grows.
   * @param {string} id
   * @param {number} count
   * @returns {AppShell}
   */
  setCount(id, count) {
    const it = this.items.find((x) => x.id === id);
    if (!it) { return this; }
    const grew = count > (it.count || 0);
    it.count = count;
    this.setBar(this.items);
    if (grew) { announce(it.label + ': ' + count, { document: this.doc }); }
    return this;
  }

  /**
   * Replaces the sub-bar: the facts about the page and its actions.
   * @param {?Object} sub {title, facts: [{label, value, tone}], actions: [{id, label, href, run, disabled}]}; null hides it
   * @returns {AppShell}
   */
  setSubBar(sub) {
    while (this.sub.firstChild) { this.sub.removeChild(this.sub.firstChild); }
    this.sub.hidden = !sub;
    if (!sub) { return this; }
    const d = this.doc;
    if (sub.title) { this.sub.setAttribute('aria-label', sub.title); this.sub.appendChild(h(d, 'h1', { cls: 'drishti-shell-title', text: sub.title })); }
    if (sub.facts && sub.facts.length) {
      const dl = h(d, 'dl', { cls: 'drishti-shell-facts' });
      sub.facts.forEach((f) => { dl.appendChild(h(d, 'div', { cls: 'drishti-shell-fact' + (f.tone ? ' drishti-shell-fact-' + f.tone : '') }, [h(d, 'dt', { text: f.label }), h(d, 'dd', { text: f.value })])); });
      this.sub.appendChild(dl);
    }
    const acts = h(d, 'div', { cls: 'drishti-shell-actions', attrs: { role: 'toolbar', 'aria-label': (sub.title || tx('Page')) + tx(' actions') } });
    (sub.actions || []).forEach((a) => {
      const href = a.href ? safeUrl(a.href) : null;
      const el = href && !a.disabled ? h(d, 'a', { cls: 'drishti-shell-action', text: a.label, attrs: { href: href }, data: { id: a.id }, on: { click: () => this.emit('action', { id: a.id }) } })
        : buttonEl(d, { cls: 'drishti-shell-action', text: a.label, attrs: { type: 'button', disabled: !!a.disabled }, data: { id: a.id }, on: { click: () => { this.emit('action', { id: a.id }); if (a.run) { a.run(a); } } } });
      acts.appendChild(el);
    });
    if (acts.firstChild) { this.sub.appendChild(acts); }
    return this;
  }

  /**
   * Disables or enables the sub-bar's actions that write (a past view is read only): every action with write: true, or all when ids is null.
   * @param {boolean} disabled
   * @param {?string[]} [ids]
   * @returns {AppShell}
   */
  disableActions(disabled, ids) {
    this.sub.querySelectorAll('.drishti-shell-action').forEach((el) => {
      if (!ids || ids.indexOf(el.dataset.id) >= 0) { if (el.tagName === 'BUTTON') { el.disabled = !!disabled; } else if (disabled) { el.setAttribute('aria-disabled', 'true'); } else { el.removeAttribute('aria-disabled'); } }
    });
    return this;
  }

  /**
   * Replaces the link tabs; the current one carries aria-current="page".
   * @param {Array<{id: string, label: string, href: string, count: number}>} tabs
   * @param {string} [current]
   * @returns {AppShell}
   */
  setTabs(tabs, current) {
    this.tabs = tabs.slice();
    this.current = current !== undefined ? current : this.current;
    while (this.tabBar.firstChild) { this.tabBar.removeChild(this.tabBar.firstChild); }
    this.tabBar.hidden = !tabs.length;
    tabs.forEach((t) => {
      const href = (t.href && safeUrl(t.href)) || '#';
      const a = h(this.doc, 'a', { cls: 'drishti-shell-tab', attrs: { href: href, 'aria-current': t.id === this.current ? 'page' : null }, data: { id: t.id },
        on: { click: (e) => { if (href === '#') { e.preventDefault(); } this.emit('tab', { id: t.id }); } } },
        [t.label, t.count > 0 ? h(this.doc, 'span', { cls: 'drishti-shell-count', text: String(t.count) }) : null]);
      this.tabBar.appendChild(a);
    });
    return this;
  }

  /**
   * Marks a tab current.
   * @param {string} id
   * @returns {AppShell}
   */
  setCurrent(id) { return this.setTabs(this.tabs, id); }

  /**
   * Replaces the footer.
   * @param {?{text: string, items: Array<{text: string, href: string}>}} f null hides it
   * @returns {AppShell}
   */
  setFooter(f) {
    while (this.foot.firstChild) { this.foot.removeChild(this.foot.firstChild); }
    this.foot.hidden = !f;
    if (!f) { return this; }
    if (f.text) { this.foot.appendChild(h(this.doc, 'span', { cls: 'drishti-shell-foot-text', text: f.text })); }
    (f.items || []).forEach((i) => {
      const href = i.href ? safeUrl(i.href) : null;
      this.foot.appendChild(href ? h(this.doc, 'a', { cls: 'drishti-shell-foot-item', text: i.text, attrs: { href: href } }) : h(this.doc, 'span', { cls: 'drishti-shell-foot-item', text: i.text }));
    });
    return this;
  }

  /**
   * Shows a notification in the shell's tray (announced politely; it goes by itself).
   * @param {{text: string, tone: string, action: {label: string, run: function(): void}, timeout: number, href: string}} n
   * @returns {?{element: HTMLElement, close: function(): void}}
   */
  notify(n) {
    return this.toasts.show({ text: n.text, href: n.href ? safeUrl(n.href) || undefined : undefined, action: n.action ? { label: n.action.label, run: n.action.run, className: 'drishti-shell-toast-action' } : undefined,
      timeout: n.timeout, className: 'drishti-shell-toast' + (n.tone ? ' drishti-shell-toast-' + n.tone : '') });
  }

  /**
   * The page's state (a copy).
   * @returns {Object}
   */
  get() { return Object.assign({}, this.state); }

  /**
   * Merges keys into the page's state and writes it to the address (a key set to null leaves it); one state event.
   * @param {Object} patch
   * @param {{push: boolean}} [w]
   * @returns {Object} the state now
   */
  setState(patch, w) {
    Object.keys(patch).forEach((k) => { if (patch[k] === null || patch[k] === undefined) { delete this.state[k]; } else { this.state[k] = patch[k]; } });
    if (this.o.route) { this.o.route.write(this.state, w); }
    this.emit('state', { state: this.get() });
    return this.get();
  }

  /**
   * Takes the shell out of the page.
   * @returns {void}
   */
  destroy() { if (this.stop) { this.stop(); } if (this.commandLine) { this.commandLine.destroy(); } if (this.asOf) { this.asOf.destroy(); } this.el.remove(); }
}

/**
 * A new application shell.
 * @param {Document} doc
 * @param {ShellOptions} [o]
 * @returns {AppShell}
 */
export function appShell(doc, o) { return new AppShell(doc, o); }
