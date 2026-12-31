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
/* The shell's icons. A shell model names its icons by Rachana's names (limit, breach) or by Bootstrap Icons ids (a name such as "person-circle"): the shell
   draws them through the icons part (the one icon library: drishti-views:icons, loaded the first time the shell has an icon). A name the part does not have
   draws by the nearest name: a near name from the table below, then the name less a common suffix; a name with none draws nothing (the label stays the control's
   name). Every icon is aria-hidden. A host that still loads an icon font passes its class prefix (options.icon, "bi bi-" for example) and every glyph is the
   font's instead; a function draws what it returns. */
import { h } from '../../drishti-kernel/src/drishti_index.js';

/** Near names: an icon-font name to a name of the set. */
export const NEAR = Object.freeze({
  'person': 'user', 'people': 'users', 'question': 'help-circle', 'info': 'info', 'sliders': 'settings', 'sliders2': 'settings', 'gear': 'settings',
  'gear-wide-connected': 'settings', 'house': 'home', 'palette': 'image', 'patch-check': 'check-circle', 'box-seam': 'archive', 'box-arrow-right': 'log-out',
  'box-arrow-in-right': 'log-in', 'shield-lock': 'shield', 'journal': 'book', 'journal-text': 'book', 'journal-code': 'code', 'grid-1x2': 'grid',
  'grid-3x3-gap': 'grid', 'compass': 'globe', 'plus-square': 'plus', 'list-ul': 'list', 'list-columns': 'table', 'card-checklist': 'list', 'diagram-3': 'layers',
  'cloud-arrow-down': 'download', 'cloud-upload': 'upload', 'file-earmark-bar-graph': 'chart-bar', 'file-earmark': 'file', 'collection': 'folder',
  'person-workspace': 'briefcase', 'boxes': 'database', 'hdd-stack': 'server', 'bounding-box': 'grid', 'arrow-left-right': 'refresh', 'funnel': 'filter',
  'plug': 'link', 'pencil-square': 'edit', 'puzzle': 'layers', 'cpu': 'server', 'chat-square-text': 'message', 'window-stack': 'layers',
  'heart-pulse': 'activity', 'speedometer': 'activity', 'basket': 'briefcase', 'keyboard': 'grid', 'clock-history': 'clock', 'unlock': 'unlock',
  'graph-up': 'chart-line', 'bar-chart': 'chart-bar', 'pie-chart': 'chart-pie', 'table': 'table', 'envelope': 'mail', 'inbox': 'inbox', 'tags': 'tag'
});

const SUFFIX = /-(?:circle|square|fill|heart|gear|text|alt|lg|sm)$/;

/**
 * The name of the set an icon-font name draws as, or '' for none.
 * @param {string} name
 * @param {string[]} names the set's names
 * @returns {string}
 */
export function nearIcon(name, names) {
  const has = (n) => names.indexOf(n) >= 0;
  let n = String(name || '');
  for (let i = 0; n && i < 3; i++) {
    if (has(n)) { return n; }
    if (NEAR[n] && has(NEAR[n])) { return NEAR[n]; }
    n = SUFFIX.test(n) ? n.replace(SUFFIX, '') : '';
  }
  return '';
}

/**
 * An icon of the shell model, aria-hidden, before a control's words: the host's font or function when it has one, else a slot the icons part fills.
 * @param {Object} sh the shell (doc, o.icon, icons())
 * @param {string} name
 * @returns {?HTMLElement}
 */
export function slotIcon(sh, name) {
  if (!name) { return null; }
  const pick = sh.o.icon, doc = sh.doc;
  if (typeof pick === 'function') {
    const n = pick(doc, String(name));
    if (!n) { return null; }
    const wrap = h(doc, 'span', { cls: 'dsh-ic', attrs: { 'aria-hidden': 'true' } }, [n]);
    return wrap;
  }
  if (typeof pick === 'string' && pick) { return h(doc, 'i', { cls: 'dsh-ic ' + pick + name, attrs: { 'aria-hidden': 'true' } }); }
  const slot = h(doc, 'span', { cls: 'dsh-ic', attrs: { 'aria-hidden': 'true', 'data-icon': String(name) } });
  sh.icons();
  return slot;
}

/**
 * Fills every empty icon slot under a root from the icons part (loaded once, by the caller's library hook): the name itself, else the nearest name.
 * @param {Element} root
 * @param {Object} I the icons part (icon, hasIcon, ICON_NAMES)
 * @returns {void}
 */
export function fillIcons(root, I) {
  root.querySelectorAll('.dsh-ic[data-icon]:empty').forEach((slot) => {
    const want = slot.getAttribute('data-icon'), n = I.hasIcon(want) ? want : nearIcon(want, I.ICON_NAMES);
    if (!n || !I.icon(slot, n)) { slot.remove(); }
  });
}
