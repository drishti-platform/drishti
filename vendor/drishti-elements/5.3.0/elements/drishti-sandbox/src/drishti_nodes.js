/*
 * Drishti Elements
 *
 * Copyright (c) 2026 Ashutosh Sinha.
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
/* drishti-sandbox: DrishtiNodes, the ONE node builder of Drishti's generated screens (S16-1b). It is the frame renderer's own builder
   (frame/drishti_sandbox_nodes.js, createNodeBuilder), loaded here so that the painter of a page and the renderer of a frame make DOM nodes
   with the same code: createElementNS, createTextNode, setAttribute and style.setProperty against a closed policy, never markup.
   - strict(doc): exactly the render vocabulary (contract 7.1), the policy the frame applies to a worker's patches;
   - host(doc): the vocabulary widened by HOST for the painter's own chrome (trusted code: its own class names, data-* hooks, a few more
     HTML elements and roles, custom elements, listeners). No policy can name a barred element or attribute (on*, style, href, src, ...).
   A builder answers element/text (a node or the reason), attr/style/listen (true or the reason), build(tag, props, kids) (throws). */
import '../frame/drishti_sandbox_nodes.js';
import { VOCABULARY } from './drishti_sandbox_vocabulary.js';

const F = globalThis.DrishtiSandboxNodes;
if (!F || typeof F.createNodeBuilder !== 'function') { throw new Error('drishti-sandbox: drishti_sandbox_nodes.js did not load its node builder'); }

/** Freezes an object and everything under it: a page script cannot widen a policy by changing HOST or the vocabulary after load. */
function deepFreeze(o) {
  if (o && typeof o === 'object' && !Object.isFrozen(o)) { Object.freeze(o); Object.values(o).forEach(deepFreeze); }
  return o;
}
deepFreeze(VOCABULARY);

const ARIA = ['aria-current', 'aria-busy', 'aria-modal', 'aria-haspopup', 'aria-invalid', 'aria-required', 'aria-readonly', 'aria-orientation',
  'aria-sort', 'aria-atomic', 'aria-roledescription', 'aria-multiselectable', 'aria-valuetext', 'aria-posinset', 'aria-setsize',
  'aria-colindex', 'aria-rowindex', 'aria-colcount', 'aria-rowcount', 'aria-keyshortcuts', 'aria-placeholder', 'aria-autocomplete'];

/** The host widening of the render vocabulary: what the painter's own chrome may use beyond it (trusted code only; the frame never widens). */
export const HOST = deepFreeze({
  html: { section: [], article: [], header: [], footer: [], nav: [], aside: [], h5: [], h6: [], strong: [], em: [], small: [], code: [], pre: [],
    kbd: [], dl: [], dt: [], dd: [], hr: [], br: [], details: ['open'], summary: [], fieldset: ['disabled'], legend: [], caption: [], tfoot: [],
    output: [], progress: ['value', 'max'], meter: ['value', 'min', 'max', 'low', 'high', 'optimum'], time: ['datetime'], abbr: [], mark: [],
    figure: [], figcaption: [], blockquote: [], s: [], sub: [], sup: [] },
  htmlGlobal: ARIA.concat(['lang', 'dir', 'translate', 'spellcheck', 'autocomplete', 'inputmode', 'enterkeyhint']),
  attrTypes: Object.assign({ open: 'flag', low: 'num', high: 'num', optimum: 'num', datetime: 'text', lang: 'text', dir: 'text', translate: 'text',
    spellcheck: 'bool', autocomplete: 'text', inputmode: 'text', enterkeyhint: 'text' }, Object.fromEntries(ARIA.map((a) => [a, 'text']))),
  attrPattern: '^data-[a-z][a-z0-9-]{0,62}$',
  enums: { role: ['alert', 'alertdialog', 'dialog', 'navigation', 'main', 'banner', 'contentinfo', 'complementary', 'toolbar', 'menu', 'menubar',
    'menuitem', 'menuitemcheckbox', 'menuitemradio', 'listbox', 'option', 'tree', 'treeitem', 'treegrid', 'progressbar', 'separator', 'search',
    'switch', 'radio', 'radiogroup', 'combobox', 'textbox', 'searchbox', 'spinbutton', 'log', 'timer', 'heading', 'article', 'document',
    'feed', 'form', 'link', 'math', 'none', 'rowgroup', 'scrollbar', 'definition', 'term', 'tooltip', 'application', 'meter'],
  inputType: ['password', 'email', 'date', 'time', 'datetime-local', 'search', 'tel', 'url', 'radio', 'month', 'week', 'color'] },
  classPattern: '^[A-Za-z_][A-Za-z0-9_-]{0,63}$',
  customElements: true,
  listeners: true,
  limits: { text: 1000000, attrChars: 1000000 },
});

// both policies compiled once, at load, from the frozen data: nothing read later can change what a builder accepts
const strictPolicy = F.compile(VOCABULARY), hostPolicy = F.compile(VOCABULARY, null, HOST);
const builders = { strict: new WeakMap(), host: new WeakMap() };
function builderOf(kind, doc, C) {
  if (!doc || typeof doc.createElementNS !== 'function') { throw new TypeError('drishti-sandbox: a document is needed'); }
  let b = builders[kind].get(doc);
  if (!b) { b = Object.freeze(F.createNodeBuilder(doc, C)); builders[kind].set(doc, b); }
  return b;
}

/** The one node builder, page side. */
export const DrishtiNodes = Object.freeze({
  contract: F.contract,
  vocabulary: VOCABULARY,
  HOST,
  /** Exactly the render vocabulary: what the frame accepts from a worker. */
  strict(doc) { return builderOf('strict', doc, strictPolicy); },
  /** The painter's builder: the vocabulary and HOST. */
  host(doc) { return builderOf('host', doc, hostPolicy); },
});

if (typeof window !== 'undefined' && window && !window.DrishtiNodes) {
  Object.defineProperty(window, 'DrishtiNodes', { value: DrishtiNodes, configurable: false, writable: false });
}
