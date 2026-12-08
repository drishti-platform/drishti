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
/* The Shell: a page's chrome drawn from the shell model a host's server builds once per request (the brand, the person, the menus decided and marked current,
   the section tabs, the rail, the footer, the business date, the notices, the themes, the phone's tools), with what the page asks of it (ViewModel.page: its
   title, breadcrumb, current section, notices, head tools and chrome mode). The chrome is the host's, never the page's: an embedded view, a streamed fragment
   and a generated answer ignore page. The Shell builds no address of its own: a link is the model's, a tool's address is the host's (options.routes), and
   everything else is an event the host answers. Colours and spacing are drishti_views-shell.css, tokens only. */
import { h, buttonEl, safeUrl, url, setTheme, themes, THEME_STORAGE_KEY, openDialog, closeDialog, need, loaded } from '../../drishti-kernel/src/drishti_index.js';
import { say } from '../../drishti-views-core/src/drishti_index.js';
import { Menus } from './drishti_shell-menus.js';
import { slotIcon, fillIcons } from './drishti_shell-icons.js';
import { topBar, publicBar } from './drishti_shell-bar.js';
import { notices, strip, head, footer, printHead } from './drishti_shell-parts.js';

/** The chrome modes, as the Sutra language names them. */
export const SHELL_MODES = Object.freeze(['full', 'bare', 'embed', 'print']);

/** The events of a Shell (detail in brackets); the cancelable ones stop the Shell's own default (a route of options.routes). */
export const SHELL_EVENTS = Object.freeze(['link', 'command', 'fill', 'find', 'asof', 'live', 'theme', 'packs', 'server', 'tool', 'sign-out', 'keys', 'action', 'route', 'dismiss', 'menu']);
const CANCELABLE = { link: 1, command: 1, fill: 1, asof: 1, live: 1, theme: 1, route: 1 };

let seq = 0;

/**
 * @typedef {Object} PageShellOptions
 * @property {Object} model the shell model the host's server built for this request: mode, path, brand, user, menus, section_tabs, rail, section_label (the name of
 *   the tabs or the rail, as the host's own pages name them: "Administration"; default: Sections, Section), footer, public_nav,
 *   servers, packs, business_date, notices, themes and phone (the same JSON the host's own templates draw)
 * @property {Object} [page] what the page asks of its chrome: ViewModel.page ({title, breadcrumb, section, notices, tools, chrome})
 * @property {string} [mode] the mode the request decided (full, bare, embed, print); wins over the page's ask and the model's
 * @property {Object<string, string>} [routes] the host's addresses of the chrome's own tools, each a template of {name} words filled and encoded: home, command
 *   ({q}), asof ({date}, {known}, {path}), live and pause ({current}, {path}), approvals, bell, server ({id}), servers, signIn, signInHelp, enter; a tool with
 *   none is a button that raises its event
 * @property {string} [fromParam] the query word that carries the page's address on the home link of someone signed in (none: no address)
 * @property {(string|function(Document, string): ?Node)} [icon] the model's icon names: a class prefix of the host's icon font ('bi bi-', kept as a fallback), or a function;
 *   default: the icons part (Bootstrap Icons drawn as SVG), by the name or the nearest name
 * @property {function(Document): Node} [mark] the host's brand mark, drawn before the name when the model has no logo
 * @property {{route: function(Object): ?string}} [links] a breadcrumb's RouteRef as an address (as the painter's links.route)
 * @property {function(string): boolean} [allowed] answers a head tool's requires
 * @property {function(string): (boolean|Promise<boolean>)} [confirm] asks a head tool's confirm question (default: the Shell's own dialog)
 * @property {Object<string, string>} [messages] the host's words for any of the Shell's
 * @property {string} [command] the command line's text
 * @property {string} [commandHint] the command line's placeholder
 * @property {string} [footer='auto'] auto (none beside a rail), on, off
 * @property {boolean} [rememberTheme=true] put the theme this browser kept (or the person's, data-user-theme) in force when the Shell is made
 * @property {boolean} [title=true] write page.title (and the product) into the document's title
 * @property {string} [mainId] the main region's id, the skip link's target (default: one of this shell's own; a host whose scripts name it passes theirs)
 */

/** The page chrome from a shell model. */
export class Shell {
  /**
   * @param {HTMLElement} el the element the chrome fills; what it holds becomes the main region's content
   * @param {PageShellOptions} o
   */
  constructor(el, o) {
    if (!o || !o.model || typeof o.model !== 'object') { throw new Error('Shell: options.model, the shell model, is required'); }
    this.el = el;
    this.doc = el.ownerDocument;
    this.id = 'dsh' + (++seq);
    this.n = 0;
    this.o = Object.assign({ footer: 'auto', rememberTheme: true, title: true }, o);
    this.m = o.model;
    this.page = o.page || null;
    this.listeners = new Map();
    this.closed = new Set();
    this.timers = [];
    this.menus = new Menus(this);
    /** The main region: the page's content goes here. */
    this.main = h(this.doc, 'div', { cls: 'dsh-main' });
    while (el.firstChild) { this.main.appendChild(el.firstChild); }
    if (o.main) { this.main.appendChild(o.main); }
    this.root = h(this.doc, 'div', { cls: 'dsh' });
    el.appendChild(this.root);
    if (this.o.rememberTheme) { this.remembered(); }
    this.draw();
  }

  /** @private A fresh element id of this shell. */
  uid() { return this.id + '-' + (++this.n); }

  /** The mode in force: the host's, else the request's embed, else the page's ask, else the model's, else full. */
  get mode() {
    const ok = (x) => (SHELL_MODES.indexOf(x) >= 0 ? x : '');
    return ok(this.o.mode) || (this.m.mode === 'embed' ? 'embed' : '') || ok(this.page && this.page.chrome) || ok(this.m.mode) || 'full';
  }

  /** @private A word of the Shell's (the host's messages win). */
  say(key, vars) { return say(this.o.messages, key, vars); }

  /** @private A root-absolute address of the model under the page's base path, made safe; '' when unsafe. */
  addr(href) { return safeUrl(url(String(href || ''))) || ''; }

  /** @private A host route filled with its words, or '' when the host gave none. */
  route(name, vars) {
    const r = this.o.routes && this.o.routes[name];
    return typeof r === 'string' && r ? this.addr(r.replace(/\{(\w+)\}/g, (m, k) => encodeURIComponent(vars[k] === undefined || vars[k] === null ? '' : String(vars[k])))) : '';
  }

  /** @private Goes to a host route, when there is one. */
  go(name, vars) { const a = this.route(name, vars); if (a) { this.doc.defaultView.location.assign(a); } }

  /** @private A link of the chrome: a click raises the cancelable link event (an embedding host takes it over). */
  link(href, cls, kids, attrs) {
    const a = h(this.doc, 'a', { cls: cls, attrs: Object.assign({ href: this.addr(href) || '#' }, attrs || {}) }, kids);
    a.addEventListener('click', (e) => { if (!this.emit('link', { href: a.getAttribute('href') })) { e.preventDefault(); } });
    return a;
  }

  /** @private A route link of a breadcrumb: the host's address for it (options.links.route), else a button raising the route event. */
  routeLink(ref, kids) {
    const to = this.o.links && typeof this.o.links.route === 'function' ? safeUrl(this.o.links.route(ref)) : null;
    if (to) { const a = h(this.doc, 'a', { attrs: { href: to } }, kids); a.addEventListener('click', (e) => { if (!this.emit('route', { route: ref })) { e.preventDefault(); } }); return a; }
    return this.btn('dsh-linkbtn', kids, {}, () => this.emit('route', { route: ref }));
  }

  /** @private A button of the chrome. */
  btn(cls, kids, attrs, click) { return buttonEl(this.doc, { cls: cls, attrs: attrs || {}, on: click ? { click: click } : null }, kids); }

  /** @private An icon: the model's names, drawn by the icons part (or the host's font when options.icon names one); sutra true: a name of the Sutra icon set, always the set's. */
  icon(name, sutra) {
    if (!sutra) { return slotIcon(this, name); }
    if (!name) { return null; }
    const slot = h(this.doc, 'span', { cls: 'dsh-ic', attrs: { 'aria-hidden': 'true', 'data-icon': String(name) } });
    this.icons();
    return slot;
  }

  /** @private Fills the icon slots once the icons part (the one icon library) is in the page. */
  icons() {
    if (this.iconsAsked) { return; }
    this.iconsAsked = Promise.resolve().then(() => need('views.part', 'icons')).then((lib) => loaded(lib)).then((I) => { this.iconsAsked = null; if (!this.gone) { fillIcons(this.root, I); } }, () => { this.iconsAsked = null; });
  }

  /** @private Puts a command in the command line to finish (a menu item that fills); false when there is no command line or a listener took it. */
  fill(cmd) {
    const input = this.part('command');
    if (!input) { return false; }
    if (!this.emit('fill', { command: cmd })) { return true; }
    input.value = cmd + ' ';
    input.focus();
    this.menus.hide();
    return true;
  }

  /** @private A clock in a time zone, kept current while the Shell lives. */
  clock(el, c) {
    const tick = () => {
      let t;
      try { t = new Date().toLocaleTimeString('en-GB', { timeZone: c.tz || undefined, hour12: false }); } catch (e) { t = new Date().toLocaleTimeString('en-GB', { hour12: false }); }
      el.textContent = t + (c.label ? ' ' + c.label : '');
    };
    tick();
    this.timers.push(this.doc.defaultView.setInterval(tick, 30000));
  }

  /** @private Asks a question (the host's confirm, else a small dialog). */
  ask(text) {
    if (typeof this.o.confirm === 'function') { return Promise.resolve(this.o.confirm(text)).then((v) => v === true); }
    const doc = this.doc;
    return new Promise((resolve) => {
      const dlg = h(doc, 'dialog', { cls: 'dsh-ask', attrs: { 'aria-label': text } });
      const no = this.btn('dsh-hbtn', [this.say('shNo')], { 'data-ask': 'no' }, () => closeDialog(dlg, 'no'));
      dlg.append(h(doc, 'p', { text: text }), h(doc, 'div', { cls: 'dsh-ask-bar' }, [no, this.btn('dsh-hbtn dsh-t-accent', [this.say('shYes')], { 'data-ask': 'yes' }, () => closeDialog(dlg, 'yes'))]));
      dlg.addEventListener('close', () => { const ok = dlg.returnValue === 'yes'; dlg.remove(); resolve(ok); });
      this.root.appendChild(dlg);
      openDialog(dlg, { focus: no });
    });
  }

  /** @private The theme this browser kept (or the person's) put in force, when the model offers it. */
  remembered() {
    const de = this.doc.documentElement, offered = (this.m.themes || []).map((t) => t.id), known = themes().map((t) => t.name);
    let kept = de.getAttribute('data-user-theme');
    if (!kept) { try { kept = this.doc.defaultView.localStorage.getItem(THEME_STORAGE_KEY); } catch (e) { kept = null; } }
    kept = kept || de.getAttribute('data-theme') || (this.m.brand || {}).default_theme;
    if (kept && offered.indexOf(kept) >= 0 && known.indexOf(kept) >= 0 && de.getAttribute('data-theme') !== kept) { setTheme(kept, { document: this.doc, persist: false }); }
  }

  /**
   * Puts a theme in force (remembered in this browser) and marks it in the menu; the theme event tells the host (which may keep it for the person).
   * @param {string} name one of the model's themes
   * @returns {boolean} whether it was put in force
   */
  theme(name) {
    if (!(this.m.themes || []).some((t) => t.id === name) || themes().every((t) => t.name !== name)) { return false; }
    if (!this.emit('theme', { theme: name })) { return false; }
    setTheme(name, { document: this.doc });
    this.marks();
    return true;
  }

  /** @private marks the theme in force in the menu */
  marks() {
    const now = this.doc.documentElement.getAttribute('data-theme');
    this.root.querySelectorAll('[data-theme-choice]').forEach((b) => { const on = b.getAttribute('data-theme-choice') === now; b.setAttribute('aria-pressed', on ? 'true' : 'false'); b.classList.toggle('dsh-active', on); });
  }

  /**
   * Draws (again) the whole chrome around the main region.
   * @returns {void}
   */
  draw() {
    const doc = this.doc, mode = this.mode, full = mode === 'full', M = this.m, page = this.page || {};
    this.menus.hide();
    this.timers.forEach((t) => this.doc.defaultView.clearInterval(t));
    this.timers = [];
    const mainId = this.o.mainId || this.id + '-main';
    const main = h(doc, mode === 'embed' ? 'div' : 'main', { cls: 'dsh-region', attrs: { id: mainId, tabindex: mode === 'embed' ? null : '-1' } }, [this.main]);
    const tabs = full ? strip(this, Array.isArray(M.section_tabs) ? M.section_tabs : [], false) : null;
    const rail = full ? strip(this, Array.isArray(M.rail) ? M.rail : [], true) : null;
    const showFoot = mode === 'print' || (full && (this.o.footer === 'on' || (this.o.footer === 'auto' && !rail)));
    const bar = full ? ((M.user || {}).signed_in ? topBar(this) : publicBar(this)) : (mode === 'print' ? printHead(this) : null);
    const skip = full ? h(doc, 'a', { cls: 'dsh-skip', text: this.say('shSkip'), attrs: { href: '#' + mainId }, on: { click: (e) => { e.preventDefault(); main.focus(); } } }) : null;
    const column = h(doc, 'div', { cls: 'dsh-col' }, [tabs, full ? head(this) : null, main]);
    this.root.replaceChildren(...[skip, bar, notices(this), h(doc, 'div', { cls: 'dsh-body' + (rail ? ' dsh-with-rail' : '') }, [rail, column]), showFoot ? footer(this) : null].filter(Boolean));
    this.root.setAttribute('data-mode', mode);
    this.root.classList.toggle('dsh-signed-in', !!(M.user || {}).signed_in);
    this.marks();
    if (this.o.title && page.title && mode !== 'embed') { doc.title = page.title + ((M.brand || {}).product ? ' · ' + M.brand.product : ''); }
  }

  /**
   * A new model, page or mode (the next request's, a page that changed what it asks); the main region's content stays.
   * @param {{model: Object, page: Object, mode: string}} next any of them
   * @returns {void}
   */
  update(next) {
    next = next || {};
    if (next.model) { this.m = next.model; }
    if ('page' in next) { this.page = next.page || null; }
    if ('mode' in next) { this.o.mode = next.mode; }
    this.draw();
  }

  /**
   * An element of the chrome a host's own script drives: command (the command line's input), suggestions (its list), date, known, clock.
   * @param {string} name
   * @returns {?HTMLElement}
   */
  part(name) { return this.root.querySelector('[data-sh-part="' + name + '"]'); }

  /**
   * The count beside a tool (approvals, bell); 0 hides it.
   * @param {string} tool
   * @param {number} n
   * @returns {void}
   */
  setCount(tool, n) {
    const c = this.root.querySelector('[data-sh-count="' + tool + '"]');
    if (c) { c.textContent = String(n); c.hidden = !(n > 0); }
  }

  /**
   * Listens to an event of the Shell (SHELL_EVENTS); the listener receives {type, detail, preventDefault()}.
   * @param {string} name
   * @param {function(Object): void} fn
   * @returns {function(): void} stops listening
   */
  on(name, fn) {
    if (SHELL_EVENTS.indexOf(name) < 0) { throw new Error('Shell: no event ' + name + '; the events are ' + SHELL_EVENTS.join(', ')); }
    if (!this.listeners.has(name)) { this.listeners.set(name, new Set()); }
    this.listeners.get(name).add(fn);
    return () => { const s = this.listeners.get(name); if (s) { s.delete(fn); } };
  }

  /** @private Raises an event; false when a listener cancelled a cancelable one. */
  emit(name, detail) {
    let prevented = false;
    const ev = { type: name, detail: detail, preventDefault: () => { if (CANCELABLE[name]) { prevented = true; } } };
    (this.listeners.get(name) || []).forEach((fn) => { try { fn(ev); } catch (e) { this.doc.defaultView.setTimeout(() => { throw e; }); } });
    if (this.onEvent) { this.onEvent(name, detail, ev); }
    return !prevented;
  }

  /**
   * Removes the chrome; the main region's content goes back into the element.
   * @returns {void}
   */
  dispose() {
    if (this.gone) { return; }
    this.gone = true;
    this.menus.hide();
    this.menus.dispose();
    this.timers.forEach((t) => this.doc.defaultView.clearInterval(t));
    while (this.main.firstChild) { this.el.appendChild(this.main.firstChild); }
    this.root.remove();
    this.listeners.clear();
  }
}
