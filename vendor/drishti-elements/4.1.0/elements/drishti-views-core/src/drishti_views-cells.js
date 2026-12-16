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
/* What every part of a painted view shares: the painter's own words (English bundled, a host's options.messages over them), a Cell
   drawn as text (the producer's formatted text, never formatted here), a tone as a class the theme colours, and a Link drawn as an
   address the host resolves or as a button that asks the host. A Cell the reader may not see (contract 1.3: Cell.masked, with the host's
   reason when it gave one) is drishti-core's one mask chip, its words from the view's maskReasons; a Cell without masked is drawn as
   contract 1.2 drew it. Every string goes in as text: no innerHTML anywhere in the painter. */
import { h, safeUrl, foreignAttrs } from '../../drishti-kernel/src/drishti_index.js';
import { isMasked, maskChip, maskLabel } from '../../drishti-values/src/drishti_index.js';

/** The words of the painters that load later (the makers part adds them when it loads); a host's own messages still win. */
export const LAZY_MESSAGES = {};

/** The painter's own words; a host's options.messages replaces any of them ({name} is filled in as text). */
export const MESSAGES = Object.freeze({
  noData: 'No data available',
  panelHelp: 'Help: {title}',
  submit: 'Submit',
  cancel: 'Cancel',
  yes: 'Yes',
  no: 'No',
  sure: '{label}: are you sure?',
  noLinks: 'No linked entities',
  denied: 'No access',
  deniedHidden: 'It follows a value that is masked for you, so it shows nothing; pick a row whose value you can see.',
  deniedRole: 'The value it follows is hidden from your role where it is kept.',
  deniedOff: 'An administrator turned off the command this panel reads; it shows nothing until the command is on again.',
  deniedKind: 'This panel reads another kind of entity that your roles do not allow you to open.',
  inactive: 'not active',
  showAll: 'Show all',
  showAllOf: 'Show all of {title}',
  allChart: 'Show the chart',
  allMap: 'Show the map',
  allTabs: 'Show all {count} tabs',
  allCount: 'Show all {count}',
  openSutra: 'Open this Sutra in the designer',
  withWord: 'with',
  openConnector: "Open this connector's page",
  change: 'change',
  pivot: 'Pivot',
  pivotTitle: 'Pivot {title}: rows, columns, values and filters',
  inactiveTitle: 'Not active: an administrator turned this off',
  openExternal: 'Opens {url} in a new tab',
  error: 'This panel could not be filled',
  errorShape: 'The data did not have the shape this panel expects.',
  notDrawn: 'This drishti-views does not draw the kind "{kind}"',
  painterFailed: 'This panel could not be drawn',
  waiting: 'Waiting',
  computing: 'Computing…',
  stalePanel: 'Stale',
  feedWaiting: 'Feed waiting',
  feedStale: 'Feed stale',
  feedOff: 'Feed off',
  failed: 'The computation failed',
  refused: 'The computation was refused',
  loading: 'Loading…',
  viewInvalid: 'This view could not be drawn',
  viewVersion: 'This view needs a newer drishti-views ({major}.x)',
  viewFetch: 'The view could not be read',
  retry: 'Retry',
  back: 'Back',
  stale: 'stale',
  live: 'live',
  masked: '{count} values hidden',
  deleted: 'This was deleted',
  updated: 'updated {at}',
  businessDate: 'business date {date}',
  inferred: 'inferred',
  fold: 'Fold {title}',
  unfold: 'Open {title}',
  keys: 'Function keys',
  bookmarks: 'Bookmarks',
  divider: 'Divider between {a} and {b}: drag, or use the arrow keys',
  moreEvents: '{count} earlier events not shown',
  moreRows: '{count} more rows',
  rowActions: 'Actions',
  showMore: 'Show {count} more',
  filterRows: 'Filter rows',
  filterColumn: 'Filter {label}',
  columnMenu: 'Column menu: {label}',
  clearFilters: 'Clear filters',
  searchValues: 'Search the values',
  selectAll: 'Select all',
  selectAllLoaded: 'Select all loaded rows',
  selectRow: 'Select {label}',
  selectedCount: '{count} selected',
  bulkBar: 'Actions for the selected rows',
  blankValue: '(Blanks)',
  conditionHint: 'A condition, e.g. > 1m',
  conditionLabel: 'A condition on {label}',
  conditionBad: 'Write a number, or a comparison and a number: > 1m, <= 250k, = 0',
  ok: 'OK',
  clear: 'Clear',
  cancel: 'Cancel',
  chartTable: 'Chart',
  chartTableTitle: 'Chart this table',
  rowsMatch: '{count} rows match',
  sortBy: 'Sort by {label}',
  expandRow: 'Open {label}',
  collapseRow: 'Close {label}',
  expandAll: 'Open all',
  collapseAll: 'Close all',
  layoutStepped: 'Stepped',
  layoutTabular: 'Tabular',
  layoutLabel: 'Row layout',
  total: 'Total',
  measure: 'Measure',
  tooDeep: 'Panels nest at most four deep',
  dataTable: 'Data table',
  noDataset: 'The dataset "{name}" is not in this view',
  dataFailed: 'The rows could not be read',
  rowsLeft: '{count} more rows were not sent',
  rdpLimit: 'First {shown} of {total} rows.',
  liveRows: '{shown} of {total} rows, live',
  colStep: 'Step',
  colAmount: 'Amount',
  colRange: 'Range',
  colCount: 'Count',
  colPoint: 'Point',
  colDate: 'Date',
  colOpen: 'Open',
  colHigh: 'High',
  colLow: 'Low',
  colClose: 'Close',
  colVolume: 'Volume',
  colGroup: 'Group',
  noTables: 'The page handed no live tables (options.tables) for "{name}"',
  noCharts: 'Charts are not available on this page',
  partFailed: 'Part of this panel did not load ({reason})',
  noMaps: 'Maps are turned off on this page',
  linkConnecting: 'connecting',
  linkReconnecting: 'reconnecting',
  linkOffline: 'offline',
  linkRefused: 'the live stream was refused',
  linkClosed: 'disconnected',
  ctlBar: 'View controls',
  ctlSide: 'Filters',
  areaRight: 'Context',
  ctlPanel: 'Controls of this panel',
  ctlAll: '(all)',
  ctlSearch: 'contains…',
  ctlFrom: '{label} from',
  ctlTo: '{label} to',
  ctlFirst: 'first {count} shown',
  ctlUpdated: '{panels} updated.',
  ctlUpdatedAll: 'Updated.',
  ctlSet: '{label} set to {value}.',
  ctlCleared: '{label} cleared.',
  ctlFailed: 'The panels could not be updated: {detail}'
});

/** The tones of the specification; a word outside it is drawn untoned. */
export const TONES = Object.freeze(['pos', 'neg', 'link', 'accent', 'ok', 'warn', 'bad', 'muted', 'inactive']);

/** The empty value: a missing text prints as this. */
export const DASH = '—';

/**
 * The words for a message name, with {name} filled in from vars.
 * @param {Object<string, string>} messages the host's messages over MESSAGES
 * @param {string} key
 * @param {Object<string, *>} [vars]
 * @returns {string}
 */
export function say(messages, key, vars) {
  const text = (messages && typeof messages[key] === 'string') ? messages[key] : (MESSAGES[key] || LAZY_MESSAGES[key] || key);
  return vars ? text.replace(/\{(\w+)\}/g, (m, k) => (vars[k] === undefined || vars[k] === null ? '' : String(vars[k]))) : text;
}

/**
 * The class of a tone, or '' for a word the specification does not name.
 * @param {*} tone
 * @returns {string}
 */
export function toneClass(tone) { return TONES.indexOf(tone) >= 0 ? 'dv-t-' + tone : ''; }

/**
 * Draws a Link around a node: an address when the host's links.href answers one (a click still raises the cancelable link event),
 * otherwise a button that asks the host (handle.open). A link is never followed by the painter on its own.
 * @param {Object} ctx the paint's context (doc, open)
 * @param {Object} link the specification's Link ({kind, id, mnemonic})
 * @param {(Node|string)} content
 * @param {string} [label] the accessible name when the content is not words
 * @returns {HTMLElement}
 */
export function linkTo(ctx, link, content, label) {
  const doc = ctx.doc, href = ctx.hrefOf(link);
  const attrs = { 'aria-label': label || null };
  if (href) {
    const a = h(doc, 'a', { cls: 'dv-link', attrs: Object.assign({ href: href }, foreignAttrs(doc, href), attrs) }, [content]);
    a.addEventListener('click', (e) => { if (!ctx.open(link, { follow: false })) { e.preventDefault(); } });
    return a;
  }
  return h(doc, 'button', { cls: 'dv-link dv-link-button', attrs: Object.assign({ type: 'button' }, attrs), on: { click: () => ctx.open(link) } }, [content]);
}

/**
 * The mask of a Cell (contract 1.3 Cell.masked: {"$masked": true, "reason"?}), or null for a Cell the reader may see.
 * @param {*} cell
 * @returns {?Object}
 */
export function cellMask(cell) { return cell && isMasked(cell.masked) ? cell.masked : null; }

/** A share the server wrote (contract 1.7: Cell.bar, Cell.level), 0 to 1, or null. */
function unit(v) { return typeof v === 'number' && isFinite(v) ? Math.max(0, Math.min(1, v)) : null; }

/**
 * Draws a Cell: its text as the producer wrote it (a dash when it has none), its tone, emphasis and link; a masked Cell (contract 1.3)
 * is the mask chip, whose label says why when the view's maskReasons name its reason. The label is not drawn here: a strip or a list of
 * fields places it.
 * @param {Object} ctx the paint's context
 * @param {Object} cell the specification's Cell
 * @param {string} [tag='span']
 * @returns {HTMLElement}
 */
export function drawCell(ctx, cell, tag) {
  cell = cell || {};
  const items = textList(cell), url = items ? null : externalUrl(cell), inactive = cell.tone === 'inactive' && !cellMask(cell);
  const text = typeof cell.text === 'string' && cell.text !== '' ? cell.text : DASH, mask = cellMask(cell);
  const bar = unit(cell.bar), level = unit(cell.level);      // contract 1.7: the server's data bar and colour scale (0 to 1), never worked out here
  const cls = ['dv-cell', toneClass(cell.tone), cell.emphasis ? 'dv-emph' : '', mask ? 'dv-masked' : '', bar !== null && !mask ? 'dv-cell-bar' : '', level !== null && !mask ? 'dv-cell-heat' : ''].filter(Boolean).join(' ');
  const doc = ctx.doc;
  let content = text;
  if (mask) { content = maskChip(doc, mask, { compact: true }); }
  else if (items) { content = h(doc, 'span', { cls: 'dv-chips dv-cell-chips' }, items.map((t) => h(doc, 'span', { cls: 'dv-chip', text: t }))); }
  else if (url && !(cell.link && typeof cell.link === 'object')) {
    content = h(doc, 'a', { cls: 'dv-link dv-ext', text: text, attrs: { href: url, target: '_blank', rel: 'noopener noreferrer nofollow', title: text } });
  }
  const ref = !mask && !items && !(cell.link && typeof cell.link === 'object') && cell.route && typeof cell.route === 'object' ? cell.route : null, rhref = ref ? ctx.routeHref(ref) : null;      // contract 1.5: Cell.route: the host's address; a click still raises the route event
  const inner = cell.link && typeof cell.link === 'object' ? linkTo(ctx, cell.link, content, mask ? maskLabel(mask) : undefined) : rhref ? h(doc, 'a', { cls: 'dv-link', text: text, attrs: { href: rhref, 'data-route': ref.route || null }, on: { click: (e) => { if (!ctx.route(ref)) { e.preventDefault(); } } } }) : content;
  const node = h(doc, tag || 'span', { cls: cls }, [inner]);
  if (typeof cell.path === 'string' && cell.path) { node.setAttribute('data-path', cell.path); }      // the explain and lineage hooks of a host read it
  if (bar !== null && !mask) { node.style.setProperty('--dv-bar', String(bar)); }
  if (level !== null && !mask) { node.style.setProperty('--dv-level', String(level)); }
  if (typeof cell.icon === 'string' && cell.icon && !mask) { iconInto(ctx, node, cell.icon); }      // contract 1.7: an icon name of the one icon set; the text beside it names the thing
  if (typeof cell.sub === 'string' && cell.sub) { node.appendChild(h(doc, 'span', { cls: 'dv-sub', text: cell.sub })); }      // contract 1.5: a second, quieter line, never formatted or toned
  if (inactive) {                                  // colour is never the whole signal: the words, hidden visually, and a tooltip
    node.setAttribute('title', say(ctx.messages, 'inactiveTitle'));
    node.appendChild(h(doc, 'span', { cls: 'drishti-visually-hidden', text: ' ' + say(ctx.messages, 'inactive') }));
  }
  return node;
}

/**
 * An icon (contract 1.5: an icon name on a panel, action, tab or alert) put in an element, aria-hidden: the text beside it names the thing. The set is the icons part's (the one icon library), loaded the first
 * time a view has an icon; a name it does not have draws none.
 * @param {Object} ctx the paint's context
 * @param {HTMLElement} el
 * @param {*} name
 * @returns {void}
 */
export function iconInto(ctx, el, name) {
  if (typeof name !== 'string' || !name) { return; }
  const slot = h(ctx.doc, 'span', { cls: 'dv-ic', attrs: { 'aria-hidden': 'true' } });
  el.insertBefore(slot, el.firstChild);
  ctx.part('icons').then((I) => I.icon(slot, name)).catch(() => slot.remove());
}

/** A list text (an array of strings) as the strings to draw as chips, or null. */
function textList(cell) {
  return Array.isArray(cell.text) && cell.text.length ? cell.text.filter((t) => t !== null && t !== undefined && t !== '').map(String) : null;
}

/** The address of an http(s) text without spaces, made safe, or null. */
function externalUrl(cell) {
  const t = cell.text;
  if (typeof t !== 'string' || !/^https?:\/\/\S+$/i.test(t)) { return null; }
  return safeHref(t);
}

/**
 * Writes a new Cell into a node drawCell made, in place when only its text and tone changed (the live path: one text node written).
 * @param {Object} ctx
 * @param {HTMLElement} node
 * @param {Object} cell
 * @returns {HTMLElement} the node now showing the cell (a new one when its link changed)
 */
export function updateCell(ctx, node, cell) {
  cell = cell || {};
  const hadLink = !!node.querySelector('.dv-link'), hasLink = !!((cell.link && typeof cell.link === 'object') || (cell.route && typeof cell.route === 'object'));
  if (hadLink || hasLink || cellMask(cell) || textList(cell) || externalUrl(cell) || cell.tone === 'inactive' || cell.sub || unit(cell.bar) !== null || unit(cell.level) !== null || cell.icon || node.querySelector('.drishti-visually-hidden, .dv-chips, .dv-sub, .dv-ic') || /(^|\s)dv-cell-(bar|heat)(\s|$)/.test(node.className) || /(^|\s)dv-masked(\s|$)/.test(node.className)) {      // a link or a mask, before or now: drawn again
    const fresh = drawCell(ctx, cell, node.tagName.toLowerCase());
    node.replaceWith(fresh);
    return fresh;
  }
  const text = typeof cell.text === 'string' && cell.text !== '' ? cell.text : DASH;
  if (node.firstChild && node.firstChild.nodeType === 3) { if (node.firstChild.data !== text) { node.firstChild.data = text; } } else { node.textContent = text; }
  node.className = ['dv-cell', toneClass(cell.tone), cell.emphasis ? 'dv-emph' : ''].filter(Boolean).join(' ');
  if (typeof cell.path === 'string' && cell.path) { node.setAttribute('data-path', cell.path); } else { node.removeAttribute('data-path'); }
  return node;
}

/**
 * An address made safe for an href, or null (javascript:, data: and the like are refused).
 * @param {*} u
 * @returns {?string}
 */
export function safeHref(u) { return typeof u === 'string' ? safeUrl(u) : null; }
