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
/* The shell's other regions: the notices (the host's, then the page's), the section tabs and the side rail (drawn only on a page they hold: one of their
   entries is current by the page's section, else by the address), the page's head (its breadcrumb and its head tools, the actions of ViewModel.page), the
   footer, and the paper header of print. */
import { h, need, loaded } from '../../drishti-kernel/src/drishti_index.js';
import { asList as list } from '../../drishti-kernel/src/drishti_index.js';


/**
 * Which entry of a strip is current: the page's section (a dotted name whose last word, or whose words joined by "-", is the entry's id or tab), else the
 * entry whose address is the path or whose match starts it; -1 for none.
 * @param {Object[]} items section tabs or rail entries ({id, tab, href, match})
 * @param {string} section the page's section ('' for none)
 * @param {string} path the page's address
 * @returns {number}
 */
export function currentOf(items, section, path) {
  if (section) {
    const s = String(section), last = s.split('.').pop(), joined = s.replace(/\./g, '-');
    const i = items.findIndex((t) => [t.id, t.tab].some((k) => k && (k === s || k === last || k === joined)));
    if (i >= 0) { return i; }
  }
  const bare = (x) => String(x || '').split(/[?#]/)[0];
  const exact = items.findIndex((t) => bare(t.href) === path);
  return exact >= 0 ? exact : items.findIndex((t) => t.match && path.indexOf(t.match) === 0);
}

/** The notices: the host's (an older server ...), then the page's; a warning or a fault is an alert, the rest a status; a dismissible one has Close. */
export function notices(sh) {
  const doc = sh.doc, page = (sh.mode === 'embed' ? null : sh.page) || {};
  const all = list(sh.m.notices).map((n) => Object.assign({ tone: n.kind || 'warn' }, n)).concat(list(page.notices));
  const shown = all.filter((n) => n && n.text && !sh.closed.has(String(n.id)));
  if (!shown.length) { return null; }
  const mine = new Set(list(page.notices));
  const box = h(doc, 'div', { cls: 'dsh-notices' }, shown.map((n) => {
    const tone = ['ok', 'warn', 'bad', 'accent', 'muted'].indexOf(n.tone) >= 0 ? n.tone : 'muted', loud = tone === 'warn' || tone === 'bad';
    const p = h(doc, 'div', { cls: 'dsh-notice dsh-t-' + tone, attrs: { role: loud ? 'alert' : 'status', 'data-notice': n.id || null } }, [n.icon ? sh.icon(n.icon, true) : null, h(doc, 'span', { cls: 'dsh-ntext', text: n.text })]);
    if (n.dismiss && sh.mode !== 'print') {
      p.appendChild(sh.btn('dsh-x', ['×'], { 'aria-label': sh.say('shDismiss') }, () => { sh.closed.add(String(n.id)); p.remove(); sh.emit('dismiss', { id: n.id }); }));
    }
    if (mine.has(n)) { p.__page = n; }
    return p;
  }));
  const own = [...box.children].filter((e) => e.__page);
  if (own.length && sh.mode !== 'print') { pageNotices(sh, own); }
  return box;
}

/** One of the views family's lazy parts, from the registry (views.part): the library that holds it is loaded, its API answers. */
function viewsPart(name) { return need('views.part', name).then((lib) => loaded(lib)); }

/** The page's own notices, drawn by the overlays part's noticeEl (icon, dismiss and the accent tone as the painter draws them) once it is in; until then the plain ones stand. */
function pageNotices(sh, els) {
  viewsPart('overlays').then((O) => {
    if (sh.gone) { return; }
    const ctx = { doc: sh.doc, messages: O.OVERLAY_WORDS, library: (name) => viewsPart(name.split(':')[1]) };
    els.forEach((old) => {
      if (!old.isConnected) { return; }
      const n = old.__page, el = O.noticeEl(ctx, n, () => { sh.closed.add(String(n.id)); sh.emit('dismiss', { id: n.id }); });
      el.classList.add('dsh-notice');
      el.setAttribute('role', n.tone === 'warn' || n.tone === 'bad' ? 'alert' : 'status');
      if (n.id) { el.setAttribute('data-notice', n.id); }
      old.replaceWith(el);
    });
  }, () => {});
}

/** A strip of section tabs or the rail: links, the current one marked; null when the page is not in it. */
export function strip(sh, items, rail) {
  const doc = sh.doc, page = sh.page || {}, at = currentOf(items, page.section || '', sh.m.path || '');
  if (at < 0) { return null; }
  const kids = items.map((t, i) => sh.link(t.href, rail ? 'dsh-rlink' : 'dsh-tab', [sh.icon(t.icon), h(doc, 'span', { text: t.label })],
    { title: t.desc || null, 'aria-current': i === at ? 'page' : null, 'data-tab': t.id || null }));
  if (rail) { kids.push(sh.btn('dsh-rlink dsh-rkeys', [sh.icon('keyboard'), h(doc, 'span', {}, [sh.say('shKeys') + ' ', h(doc, 'kbd', { text: '?' })])], { 'aria-label': sh.say('shRailKeys'), 'data-sh-tool': 'keys' }, () => sh.emit('keys', {}))); }
  return h(doc, 'nav', { cls: rail ? 'dsh-rail' : 'dsh-tabs', attrs: { 'aria-label': (typeof sh.m.section_label === 'string' && sh.m.section_label) || sh.say(rail ? 'shRail' : 'shSections') } }, kids);
}

/** A head tool: an ActionView, or a menu of them; requires the host refuses, or the compiler's disabled words, disable it with the reason. */
function headTool(sh, a) {
  const doc = sh.doc, no = typeof a.disabled === 'string' && a.disabled ? a.disabled : (a.requires && typeof sh.o.allowed === 'function' && !sh.o.allowed(a.requires) ? ' ' : '');
  const attrs = { 'data-action': a.id || null, disabled: no ? '' : null, title: no.trim() || null };
  if (Array.isArray(a.menu)) {
    const b = sh.btn('dsh-hbtn' + (a.tone ? ' dsh-t-' + a.tone : ''), [sh.icon(a.icon, true), a.label], attrs);
    const p = h(doc, 'div', { cls: 'dsh-panel dsh-end' }, a.menu.filter((x) => x && x.label).map((x) => headButton(sh, x, 'dsh-item')));
    const wrap = h(doc, 'div', { cls: 'dsh-drop' }, [b, p]);
    sh.menus.add(wrap, b, p, 'tool-' + (a.id || a.label));
    return wrap;
  }
  return headButton(sh, a, 'dsh-hbtn');
}

function headButton(sh, a, cls) {
  const no = typeof a.disabled === 'string' && a.disabled ? a.disabled : (a.requires && typeof sh.o.allowed === 'function' && !sh.o.allowed(a.requires) ? ' ' : '');
  return sh.btn(cls + (a.tone ? ' dsh-t-' + a.tone : ''), [sh.icon(a.icon, true), a.label], { 'data-action': a.id || null, disabled: no ? '' : null, title: no.trim() || null }, () => {
    sh.menus.hide();
    const go = () => sh.emit('action', { id: a.id, label: a.label, effects: list(a.effects) });
    const q = a.confirm === true ? sh.say('shSure', { label: a.label }) : (typeof a.confirm === 'string' ? a.confirm : '');
    if (q) { sh.ask(q).then((ok) => { if (ok) { go(); } }); } else { go(); }
  });
}

/** The page's head: its breadcrumb (the last entry is the page) and its head tools. Only in full. */
export function head(sh) {
  const doc = sh.doc, page = sh.page || {}, crumbs = list(page.breadcrumb).filter((c) => c && c.label), tools = list(page.tools).filter((a) => a && a.label);
  const title = typeof page.title === 'string' ? page.title.trim() : '';
  if (!crumbs.length && !tools.length && !title) { return null; }
  const trail = crumbs.length ? h(doc, 'nav', { cls: 'dsh-crumbs', attrs: { 'aria-label': sh.say('shCrumbs') } }, [h(doc, 'ol', {}, crumbs.map((c, i) => {
    const last = i === crumbs.length - 1, kids = [sh.icon(c.icon, true), c.label];
    return h(doc, 'li', { attrs: { 'aria-current': last ? 'page' : null } }, [!last && c.link ? sh.routeLink(c.link, kids) : h(doc, 'span', {}, kids)]);
  }))]) : null;
  return h(doc, 'div', { cls: 'dsh-head' }, [trail, title ? h(doc, 'h1', { cls: 'dsh-title', text: title }) : null, tools.length ? h(doc, 'div', { cls: 'dsh-htools', attrs: { role: 'group', 'aria-label': sh.say('shTools') } }, tools.map((a) => headTool(sh, a))) : null]);
}

/** The footer: the tagline, the product and its version, the links, Keys, then the fine print. */
export function footer(sh) {
  const doc = sh.doc, F = sh.m.footer || {}, b = sh.m.brand || {}, name = F.name || b.product || '', fine = [F.fine || b.copyright, F.notice].filter(Boolean).join(' · ');
  const links = list(F.links).map((l) => sh.link(l.href, 'dsh-flink', [sh.icon(l.icon), ' ' + l.label]));
  const keys = sh.mode === 'print' ? null : sh.btn('dsh-fkeys', [sh.say('shKeys') + ' ', h(doc, 'kbd', { text: '?' })], { title: sh.say('shKeysTip'), 'data-sh-tool': 'keys' }, () => sh.emit('keys', {}));
  return h(doc, 'footer', { cls: 'dsh-foot', attrs: { role: 'contentinfo' } }, [h(doc, 'div', { cls: 'dsh-foot-in' }, [
    F.tagline || b.tagline ? h(doc, 'p', { cls: 'dsh-tag', text: F.tagline || b.tagline }) : null,
    sh.mode === 'print' ? null : h(doc, 'p', { cls: 'dsh-flinks' }, [h(doc, 'span', { cls: 'dsh-fname', text: name }), F.version ? h(doc, 'span', { cls: 'dsh-mono', text: F.version }) : null].concat(links, [keys])),
    fine ? h(doc, 'p', { cls: 'dsh-fine', text: fine }) : null])]);
}

/** The paper header of print: the product, the page's title and the business date, as words. */
export function printHead(sh) {
  const doc = sh.doc, b = sh.m.brand || {}, page = sh.page || {}, bd = sh.m.business_date || {}, date = bd.asof && bd.asof !== 'live' ? bd.asof : bd.current;
  return h(doc, 'header', { cls: 'dsh-print', attrs: { role: 'banner' } }, [h(doc, 'span', { cls: 'dsh-name' }, [h(doc, 'span', { text: b.product || '' })]),
    page.title ? h(doc, 'span', { cls: 'dsh-ptitle', text: page.title }) : null, date ? h(doc, 'span', { cls: 'dsh-mono', text: sh.say('shPrinted', { date: date }) }) : null]);
}
