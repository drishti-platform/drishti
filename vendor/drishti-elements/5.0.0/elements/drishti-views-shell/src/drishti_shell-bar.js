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
/* The shell's top bars, drawn from the shell model alone. Signed in: the brand; the command line, the search-everything button and the business date (the room
   is theirs); the menus (each a mega panel of columns of items, the current one marked); then the tools: the server, approvals, the inbox, the packs shown,
   the theme, Live and the person's menu. Signed out: the brand, the public links, the theme, the way in and Sign in. A tool without the host's address is a
   button that raises the tool event. */
import { h, tx } from '../../drishti-kernel/src/drishti_index.js';
import { asList as list } from '../../drishti-kernel/src/drishti_index.js';


/** The brand: the model's logo, else the host's mark, and the product's name; a link home. */
export function brand(sh) {
  const doc = sh.doc, b = sh.m.brand || {}, u = sh.m.user || {}, path = sh.m.path || '';
  let home = sh.route('home', {}) || sh.addr('/');
  if (u.signed_in && sh.o.fromParam && path && path !== '/') { home += (home.indexOf('?') < 0 ? '?' : '&') + encodeURIComponent(sh.o.fromParam) + '=' + encodeURIComponent(path).replace(/%2F/g, '/'); }
  const a = sh.link(home, 'dsh-brand', [], { 'aria-label': sh.say('shHome', { product: b.product || '' }) });
  if (b.logo || typeof sh.o.mark === 'function') { a.classList.add('dsh-marked'); }
  if (b.logo) { const img = h(doc, 'img', { cls: 'dsh-logo', attrs: { alt: '' } }); img.src = sh.addr(b.logo); a.appendChild(img); } else if (typeof sh.o.mark === 'function') { const mk = sh.o.mark(doc); if (mk) { a.appendChild(mk); } }
  a.appendChild(h(doc, 'span', { cls: 'dsh-name' }, [h(doc, 'span', { text: b.product || '' })]));
  return a;
}

/** The command line, a form of role search: the host's script finds its input as part('command'). */
function command(sh) {
  const doc = sh.doc, id = sh.uid(), lid = sh.uid();
  const input = h(doc, 'input', { cls: 'dsh-cmd-in', attrs: { id: id, name: 'q', type: 'text', spellcheck: 'false', autocomplete: 'off', value: sh.o.command || '', placeholder: sh.o.commandHint || '',
    role: 'combobox', 'aria-autocomplete': 'list', 'aria-expanded': 'false', 'aria-controls': lid, 'data-sh-part': 'command' } });
  const f = h(doc, 'form', { cls: 'dsh-cmd', attrs: { role: 'search', autocomplete: 'off' } }, [
    h(doc, 'label', { cls: 'dsh-vh', text: sh.say('shCommand'), attrs: { for: id } }),
    h(doc, 'div', { cls: 'dsh-cmd-box' }, [h(doc, 'span', { cls: 'dsh-prompt', text: '>', attrs: { 'aria-hidden': 'true' } }), input,
      h(doc, 'ul', { cls: 'dsh-cmd-list', attrs: { id: lid, role: 'listbox', 'aria-label': sh.say('shSuggestions'), hidden: '', 'data-sh-part': 'suggestions' } })])]);
  f.addEventListener('submit', (e) => { e.preventDefault(); const q = input.value.trim(); if (sh.emit('command', { text: q })) { sh.go('command', { q: q }); } });
  return f;
}

/** The business date: the date field, time travel when a past date is picked, and the note of a date moved to a business day. */
function asOf(sh) {
  const doc = sh.doc, bd = sh.m.business_date || {}, live = bd.asof === undefined || bd.asof === 'live', cal = bd.calendar || '', id = sh.uid();
  const date = h(doc, 'input', { cls: 'dsh-date', attrs: { id: id, type: 'date', name: 'd', value: bd.selected || (live ? bd.current : bd.asof) || '', min: bd.earliest || null, max: bd.current || null,
    'data-holidays': list(bd.holidays).join(','), 'data-calendar-name': cal, 'data-current': bd.current || '', 'data-sh-part': 'date' } });
  const f = h(doc, 'form', { cls: 'dsh-asof' + (live ? '' : ' dsh-past'), attrs: { title: live ? sh.say('shDateLive', { calendar: cal }) : sh.say('shDatePast') } },
    [h(doc, 'label', { cls: 'dsh-vh', text: sh.say('shDate'), attrs: { for: id } }), date]);
  const send = (known) => { const d = { date: date.value, knownAt: known === undefined ? (bd.known_at || '') : known }; if (sh.emit('asof', d)) { sh.go('asof', { date: d.date, known: d.knownAt, path: sh.m.path || '' }); } };
  date.addEventListener('change', () => send());
  f.addEventListener('submit', (e) => { e.preventDefault(); send(); });
  if (!live) {
    const kid = sh.uid(), known = bd.known_at || '';
    const kin = h(doc, 'input', { cls: 'dsh-known-in', attrs: { id: kid, type: 'datetime-local', name: 'k', value: known.slice(0, 16), hidden: known ? null : '', 'data-sh-part': 'known' } });
    const open = sh.btn('dsh-known-btn', [sh.icon('clock-history')], { 'aria-label': sh.say('shKnownTip'), hidden: known ? '' : null }, () => { open.hidden = true; kin.hidden = false; kin.focus(); });
    kin.addEventListener('change', () => send(kin.value));
    const box = h(doc, 'span', { cls: 'dsh-known' + (known ? ' dsh-on' : '') }, [h(doc, 'label', { cls: 'dsh-vh', text: sh.say('shKnown'), attrs: { for: kid } }), open, known ? sh.icon('clock-history') : null, kin,
      known ? sh.btn('dsh-known-x', ['×'], { 'aria-label': sh.say('shKnownClear') }, () => send('')) : null]);
    f.appendChild(box);
    if (bd.selected && bd.selected !== bd.asof) { f.appendChild(h(doc, 'span', { cls: 'dsh-note', text: '↩ ' + bd.asof, attrs: { title: sh.say('shDateNote', { calendar: cal }) } })); }
  }
  return f;
}

/** One menu of the bar: its button and its mega panel of columns. */
function menu(sh, m, i) {
  const doc = sh.doc, cols = list(m.columns);
  const b = sh.btn('dsh-mbtn' + (m.active ? ' dsh-active' : ''), [sh.icon(m.icon), h(doc, 'span', { cls: 'dsh-ml', text: m.label })],
    { title: m.label, 'aria-current': m.active ? 'true' : null, 'data-row': '' });
  const panel = h(doc, 'div', { cls: 'dsh-mega dsh-cols-' + cols.length }, cols.map((c) => h(doc, 'div', { cls: 'dsh-mcol' }, [h(doc, 'div', { cls: 'dsh-mtitle', text: c.title || '' })].concat(list(c.items).map((it) => {
    const label = h(doc, 'span', { cls: 'dsh-mlab', text: it.label }, [it.cmd ? h(doc, 'code', { cls: 'dsh-mcmd', text: it.cmd + (it.fill ? ' …' : '') }) : null]);
    const a = sh.link(it.href, 'dsh-mi' + (it.active ? ' dsh-active' : ''), [h(doc, 'span', { cls: 'dsh-mic' }, [sh.icon(it.icon)]),
      h(doc, 'span', { cls: 'dsh-mt' }, [label, h(doc, 'span', { cls: 'dsh-mdesc', text: it.desc || '' })])], { 'aria-current': it.active ? 'page' : null, 'data-fill': it.fill ? it.cmd : null });
    if (it.fill) { a.addEventListener('click', (e) => { if (sh.fill(it.cmd)) { e.preventDefault(); } }); }
    return a;
  })))));
  const wrap = h(doc, 'div', { cls: 'dsh-menu' }, [b, panel]);
  sh.menus.add(wrap, b, panel, 'menu-' + i);
  return wrap;
}

/** A tool with a drop-down panel. */
function drop(sh, id, button, panel) {
  const wrap = h(sh.doc, 'div', { cls: 'dsh-drop', attrs: { 'data-sh-tool': id } }, [button, panel]);
  sh.menus.add(wrap, button, panel, id);
  return wrap;
}

/** A tool that is an address of the host's, else a button that raises the tool event; with a count beside it. */
function tool(sh, id, icon, label, tip) {
  const doc = sh.doc, href = sh.route(id, {}), count = h(doc, 'span', { cls: 'dsh-count', text: '0', attrs: { hidden: '', 'data-sh-count': id } });
  const kids = [sh.icon(icon), count], attrs = { 'aria-label': label, title: tip || label, 'data-sh-tool': id };
  return href ? sh.link(href, 'dsh-tool', kids, attrs) : sh.btn('dsh-tool', kids, attrs, () => sh.emit('tool', { name: id }));
}

/** The theme menu: a swatch and a name for each of the model's themes; the one in force is pressed. */
export function themeMenu(sh) {
  const doc = sh.doc;
  const b = sh.btn('dsh-tool dsh-theme-btn', [sh.icon('palette')], { 'aria-label': sh.say('shTheme'), title: sh.say('shTheme') });
  const ul = h(doc, 'ul', { cls: 'dsh-panel dsh-end dsh-themes' }, list(sh.m.themes).map((t) => h(doc, 'li', {}, [
    sh.btn('dsh-item', [h(doc, 'span', { cls: 'dsh-sw dsh-sw-' + t.id, attrs: { 'aria-hidden': 'true' } }), t.label], { 'data-theme-choice': t.id, 'aria-pressed': 'false' }, () => { sh.theme(t.id); sh.menus.hide(); b.focus(); })])));
  return drop(sh, 'theme', b, ul);
}

/** The servers: the current one's colour and name, the others to move to. */
function servers(sh) {
  const doc = sh.doc, S = sh.m.servers || {}, cur = S.current || {};
  const dot = (s) => { const d = h(doc, 'span', { cls: 'dsh-dot', attrs: { 'aria-hidden': 'true' } }); if (s.color && /^#[0-9a-fA-F]{3,8}$/.test(s.color)) { d.style.setProperty('--dsh-dot', s.color); } return d; };
  const b = sh.btn('dsh-tool dsh-srv', [dot(cur), h(doc, 'span', { cls: 'dsh-srv-name', text: cur.name || '' })], { title: sh.say('shServerTip', { name: cur.name || '', url: cur.url || '' }) });
  const all = sh.route('servers', {});
  const p = h(doc, 'div', { cls: 'dsh-panel dsh-end' }, [h(doc, 'h6', { cls: 'dsh-ph', text: sh.say('shServers') })].concat(list(S.list).map((s) => {
    const to = sh.route('server', { id: s.id }), kids = [dot(s), ' ' + (s.name || '')], cls = 'dsh-item' + (s.id === cur.id ? ' dsh-active' : '');
    return to ? sh.link(to, cls, kids, { 'aria-current': s.id === cur.id ? 'true' : null }) : sh.btn(cls, kids, {}, () => sh.emit('server', { id: s.id }));
  }), all ? [h(doc, 'hr', { cls: 'dsh-sep' }), sh.link(all, 'dsh-item', [sh.icon('hdd-stack'), ' ' + sh.say('shAllServers')])] : []));
  return drop(sh, 'servers', b, p);
}

/** The packs shown: a count, and a form of a checkbox each with all, none and Apply (the packs event carries the names). */
function packs(sh) {
  const doc = sh.doc, P = list(sh.m.packs), on = P.filter((p) => p.active).map((p) => p.title || p.name);
  const b = sh.btn('dsh-tool', [sh.icon('box-seam'), h(doc, 'span', { cls: 'dsh-count dsh-tcount', text: String(on.length) })], { 'aria-label': sh.say('shPacks'), title: sh.say('shPacksTip', { names: on.join(', ') }) });
  const boxes = P.map((p) => h(doc, 'input', { attrs: { type: 'checkbox', name: 'pack', value: p.name, checked: p.active ? '' : null } }));
  const every = (v) => () => boxes.forEach((x) => { x.checked = v; });
  const f = h(doc, 'form', { cls: 'dsh-panel dsh-end dsh-packs' }, [
    h(doc, 'div', { cls: 'dsh-packs-h' }, [h(doc, 'span', { text: sh.say('shPacksHead') }), h(doc, 'span', {}, [sh.btn('dsh-fk', [sh.say('shAll')], {}, every(true)), ' · ', sh.btn('dsh-fk', [sh.say('shNone')], {}, every(false))])]),
    h(doc, 'div', { cls: 'dsh-packs-list' }, P.map((p, i) => h(doc, 'label', { cls: 'dsh-pack' }, [boxes[i], h(doc, 'span', {}, [h(doc, 'span', { cls: 'dsh-pack-t', text: p.title || p.name }),
      p.description ? h(doc, 'span', { cls: 'dsh-pack-d', text: p.description }) : null])]))),
    h(doc, 'div', { cls: 'dsh-packs-f' }, [sh.btn('dsh-pill', [sh.say('shApply')], { type: 'submit' })])]);
  f.addEventListener('submit', (e) => { e.preventDefault(); const names = boxes.filter((x) => x.checked).map((x) => x.value); if (names.length) { sh.emit('packs', { names: names }); sh.menus.hide(); } });
  return drop(sh, 'packs', b, f);
}

/** Live: a toggle, on while the page streams the current business date. */
function liveTool(sh) {
  const bd = sh.m.business_date || {}, on = bd.asof === undefined || bd.asof === 'live', tip = sh.say(on ? 'shLiveOn' : 'shLiveOff');
  return sh.btn('dsh-live' + (on ? ' dsh-on' : ''), [h(sh.doc, 'span', { cls: 'dsh-ring', attrs: { 'aria-hidden': 'true' } }, [h(sh.doc, 'span', { cls: 'dsh-ldot' })])],
    { 'aria-pressed': on ? 'true' : 'false', 'aria-label': tip, title: tip, 'data-sh-tool': 'live' }, () => {
      if (sh.emit('live', { on: !on })) { sh.go(on ? 'pause' : 'live', { current: bd.current || '', path: sh.m.path || '' }); }
    });
}

/** The person's menu: initials and name; who they are, their clock, their links and Sign out. */
export function userMenu(sh, pub) {
  const doc = sh.doc, u = sh.m.user || {}, who = u.display || u.user || '';
  const b = sh.btn('dsh-tool dsh-user', [h(doc, 'span', { cls: 'dsh-avatar', text: u.initial || who.slice(0, 1).toUpperCase(), attrs: { 'aria-hidden': 'true' } }), h(doc, 'span', { cls: 'dsh-uname', text: who })],
    { title: who, 'aria-label': pub ? sh.say('shAccount', { name: who }) : null });
  const facts = [u.desk, list(u.roles).join(', ')].filter(Boolean).join(' · ');
  const clock = h(doc, 'div', { cls: 'dsh-clock', attrs: { 'data-tz': (u.clock && u.clock.tz) || '', 'data-sh-part': 'clock' } });
  sh.clock(clock, u.clock || {});
  const kids = [h(doc, 'div', { cls: 'dsh-ph dsh-who' }, [h(doc, 'div', { cls: 'dsh-strong', text: who }), facts ? h(doc, 'div', { cls: 'dsh-muted', text: facts }) : null, clock]), h(doc, 'hr', { cls: 'dsh-sep' })]
    .concat(list(u.links).map((l) => sh.link(l.href, 'dsh-item', [sh.icon(l.icon), ' ' + l.label], { 'data-sh-link': l.id || null })));
  if (u.auth_enabled) { kids.push(h(doc, 'hr', { cls: 'dsh-sep' }), sh.btn('dsh-item', [sh.icon('box-arrow-right'), ' ' + sh.say('shSignOut')], { 'data-sh-tool': 'sign-out' }, () => sh.emit('sign-out', {}))); } else {
    const help = sh.route('signInHelp', {});
    kids.push(h(doc, 'hr', { cls: 'dsh-sep' }), h(doc, 'div', { cls: 'dsh-ph dsh-muted' }, [sh.icon('unlock'), ' ' + sh.say('shSignInOff')]), help ? sh.link(help, 'dsh-item', [sh.icon('question-circle'), ' ' + sh.say('shSignInHelp')]) : null);
  }
  return drop(sh, 'account', b, h(doc, 'div', { cls: 'dsh-panel dsh-end dsh-umenu' }, kids));
}

/** The top bar of someone signed in. */
export function topBar(sh) {
  const doc = sh.doc, M = list(sh.m.menus), u = sh.m.user || {}, phone = list((sh.m.phone || {}).tools);
  const nav = h(doc, 'nav', { cls: 'dsh-menus', attrs: { 'aria-label': sh.say('shMain'), 'data-many': M.length > 6 ? '' : null, 'data-row-of': '' } }, M.map((m, i) => menu(sh, m, i)));
  const find = sh.btn('dsh-tool dsh-findbtn', [sh.icon('search')], { 'aria-label': sh.say('shFind'), title: sh.say('shFind'), 'data-sh-tool': 'find' }, () => sh.emit('find', {}));
  const tools = [list((sh.m.servers || {}).list).length ? servers(sh) : null, u.signed_in ? tool(sh, 'approvals', 'patch-check', sh.say('shApprovals')) : null,
    tool(sh, 'bell', 'bell', sh.say('shBell'), sh.say('shBellTip')), list(sh.m.packs).length > 1 ? packs(sh) : null, themeMenu(sh), liveTool(sh), userMenu(sh, false)].filter(Boolean);
  if (phone.length) { tools.forEach((t) => { const id = t.getAttribute('data-sh-tool'); if (id && phone.indexOf(id === 'account' ? 'account' : id) < 0) { t.setAttribute('data-phone-off', ''); } }); }
  return h(doc, 'header', { cls: 'dsh-bar', attrs: { role: 'banner' } }, [h(doc, 'div', { cls: 'dsh-row' }, [brand(sh), h(doc, 'div', { cls: 'dsh-find' }, [command(sh), find, asOf(sh)]), nav,
    h(doc, 'div', { cls: 'dsh-tools' }, tools)])]);
}

/** The bar of someone not signed in: the brand, the public links, the way in, the theme and Sign in. */
export function publicBar(sh) {
  const doc = sh.doc, u = sh.m.user || {}, enter = sh.route('enter', {}), signIn = sh.route('signIn', {});
  const links = list(sh.m.public_nav).map((l) => sh.link(l.href, 'dsh-plink' + (l.narrow_hidden ? ' dsh-wide' : ''), [l.label]));
  if (enter) { links.push(sh.link(enter, 'dsh-pill', [sh.say('shEnter')])); }
  links.push(themeMenu(sh));
  if (u.auth_enabled && !u.signed_in && signIn) { links.push(sh.link(signIn, 'dsh-pill dsh-ghost', [sh.say('shSignIn')], { 'data-sh-tool': 'sign-in' })); }
  if (u.auth_enabled && u.signed_in) { links.push(userMenu(sh, true)); }
  return h(doc, 'header', { cls: 'dsh-bar dsh-pub', attrs: { role: 'banner' } }, [h(doc, 'nav', { cls: 'dsh-row', attrs: { 'aria-label': sh.say('shPublic') } }, [brand(sh), h(doc, 'div', { cls: 'dsh-plinks' }, links)])]);
}
