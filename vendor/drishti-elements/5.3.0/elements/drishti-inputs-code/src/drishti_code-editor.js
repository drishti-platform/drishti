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
/* The code editor: the vendored CodeMirror 5 (static/vendor/codemirror, loaded the first time an editor is made, never from a CDN)
   with Drishti's languages (Rachana, Rachana YAML, Python), completion from the function catalogue through a hook (as a person types a
   name, or Ctrl+Space: the arrows, Enter or Tab to put it in, Escape), lint markers from a lint hook (a mark under the text, a sign in
   the gutter, and the problems listed under the editor, each a link to its line), read-only, and a diff view (CodeDiff: side by side
   or unified, highlighted by the same languages, without CodeMirror). Until CodeMirror is on the page the text sits in a plain text
   area, so the value is never lost. */
import { staticUrl, loadScript, loadStyle, announce, h, tx } from '../../drishti-kernel/src/drishti_index.js';
import { modes, defineModes, tokens } from './drishti_code-modes.js';
import { provide } from '../../drishti-kernel/src/drishti_index.js';
import { jsonComplete, jsonLint } from './drishti_code-json.js';
import { wordAt, completions, insertText, lineDiff, sideBySide, diffStats } from './drishti_code-text.js';
import { InputBase, Listbox, Popover, debounce } from '../../drishti-inputs-core/src/drishti_index.js';

let cmReady = null;

/** A text on one line: its line breaks as spaces. @param {*} t @returns {string} */
function oneLine(t) { return String(t || '').replace(/\r?\n/g, ' '); }

/**
 * The indentation of a new YAML line after the text before the cursor: the line's own, a list item's content column, two more after a
 * key that opens a block ("key:", "key: |").
 * @param {string} before
 * @returns {number}
 */
export function yamlIndentAfter(before) {
  before = String(before).replace(/\s+#.*$/, '');
  const m = before.match(/^(\s*)((?:-\s+)*)/), rest = before.slice(m[0].length);
  let n = m[1].length + m[2].length;
  if (m[2] && (/^[{["']/.test(rest) || !/^[^\s#][^:#]*:(\s|$)/.test(rest))) { n = m[1].length; }
  if (/^\s*(?:-\s+)*[^\s#][^:#]*:\s*([|>][-+0-9]*)?\s*$/.test(before) && !/[{[]/.test(before)) { n += 2; }
  return n;
}

/** @private resolves once CodeMirror's style sheet applies: an editor made before it measures a line number as wide as the page (seen in Firefox) */
function styled(doc) {
  const l = doc && doc.querySelector ? doc.querySelector('link[href*="vendor/codemirror/codemirror.css"]') : null;
  if (!l || !l.addEventListener) { return Promise.resolve(); }
  try { if (l.sheet && l.sheet.cssRules.length) { return Promise.resolve(); } } catch (e) { /* not loaded yet */ }
  return new Promise((resolve) => { l.addEventListener('load', () => resolve(), { once: true }); l.addEventListener('error', () => resolve(), { once: true }); });
}

/**
 * CodeMirror on the page: the one given, the page's, or the vendored one loaded now (with its style sheet).
 * @param {Object} [given] a CodeMirror to use
 * @returns {Promise<Object>}
 */
export function ensureCodeMirror(given) {
  const root = typeof window !== 'undefined' ? window : globalThis;
  if (given) { defineModes(given); return Promise.resolve(given); }
  if (root.CodeMirror) { defineModes(root.CodeMirror); return Promise.resolve(root.CodeMirror); }
  if (!cmReady) {
    loadStyle(staticUrl('vendor/codemirror/codemirror.css'));
    cmReady = Promise.all([loadScript(staticUrl('vendor/codemirror/codemirror.js')), styled(root.document)]).then(() => { defineModes(root.CodeMirror); return root.CodeMirror; }, (e) => { cmReady = null; throw e; });
  }
  return cmReady;
}

/**
 * A lint problem.
 * @typedef {Object} LintProblem
 * @property {number} line 1-based
 * @property {number} [from] the first column (0-based; default the line's start)
 * @property {number} [to] after the last column (default the line's end)
 * @property {('error'|'warning'|'info')} [severity='error']
 * @property {string} message in words
 */

/**
 * @typedef {Object} CodeEditorOptions
 * @property {string} [value] the text when the editor is made
 * @property {('rachana'|'yaml'|'json'|'python'|'javascript'|'html'|'text')} [mode='rachana'] a built-in language, or the name of one the host added with registerMode
 * @property {boolean} [readOnly=false] the text is shown and selectable but cannot be edited
 * @property {boolean} [lineNumbers=true] a numbered gutter beside the text
 * @property {(number|'auto')} [height=200] px, or 'auto': the editor grows with its text (a formula bar), between minHeight and maxHeight
 * @property {number} [minHeight] px, with height 'auto'
 * @property {number} [maxHeight] px, with height 'auto' (past it the editor scrolls)
 * @property {import('./drishti_code-text.js').CatalogueEntry[]} [catalogue] the functions completion offers
 * @property {function({word: string, line: string, ch: number, mode: string}): (Promise<Array>|Array)} [complete] the completion hook
 *   (the server's catalogue); answers CatalogueEntry objects
 * @property {function(string): (Promise<LintProblem[]>|LintProblem[])} [lint] the lint hook (mode json without one: parse errors, and with jsonSchema the schema's problems)
 * @property {import('./drishti_code-json.js').EditorSchema} [jsonSchema] a JSON Schema for mode json: completion offers the property names valid at the cursor's path (with the schema's description) and, with Ctrl+Space after a colon, the enum values; lint reports type, required, enum and additionalProperties: false, with line numbers. Read: type, properties, required, enum, items, additionalProperties, description and a local $ref (#/$defs/name); every other word is ignored and a remote $ref is never fetched
 * @property {number} [lintDelay=400] ms after typing stops
 * @property {string} [label] the editor's accessible name, read by a screen reader
 * @property {number} [indentUnit=2] spaces an indent is (Python: 4)
 * @property {Object<string, function(): *>} [keys] the page's own keys in the editor, CodeMirror's names ('Ctrl-Enter': run, Esc: close);
 *   Tab and Shift-Tab indent and dedent a selection
 * @property {function(HTMLElement, Object): Object} [CodeMirror] a CodeMirror to use (default: the vendored one)
 * @property {function(string): boolean} [completeAfter] also opens the completions when the text before the cursor passes this test
 *   (a YAML key's "kind: ", a path's "$.")
 * @property {boolean} [lineWrapping=false] long lines wrap inside the editor instead of scrolling sideways
 * @property {boolean} [tabLeaves=false] Tab and Shift+Tab move the focus out of the editor (a small box in a form) instead of indenting
 * @property {boolean} [singleLine=false] one line, as a form's text field (a formula, a filter): Enter adds no line (the page's Enter key
 *   still runs), a line break pasted or set becomes a space; with height 'auto' it grows as the line wraps
 */

/**
 * The code editor. Events: change {value, origin} (origin 'setValue' when the page set the text), ready, lint {problems}, completed {entry},
 * cursor {line, ch} (0-based, as the cursor moves).
 */
export class CodeEditor extends InputBase {
  /**
   * @param {HTMLElement} host
   * @param {CodeEditorOptions} [options]
   */
  constructor(host, options) {
    super(host, options, 'di-code');
    const o = this.o = Object.assign({ mode: 'rachana', lineNumbers: true, height: 200, lintDelay: 400, value: '', indentUnit: 2 }, this.o);
    if (o.singleLine) { o.value = oneLine(o.value); }
    if (!modes()[o.mode]) { throw new Error('no code mode ' + o.mode + ' (' + Object.keys(modes()).join(', ') + ')'); }
    if (o.mode === 'json') {                                                           // the schema's help, unless the host gave its own hooks
      if (!o.lint) { o.lint = (text) => jsonLint(o.jsonSchema, text); }
      if (!o.complete && o.jsonSchema) { o.complete = (ctx) => { const ls = ctx.text.split('\n'); let off = ctx.ch; for (let i = 0; i < ctx.lineNo; i++) { off += ls[i].length + 1; } return jsonComplete(o.jsonSchema, ctx.text, off); }; }
    }
    this.value = String(o.value || '');
    this.problems = [];
    this.marks = [];
    this.area = this.el('textarea', { cls: 'di-field di-code-fallback', attrs: { 'aria-label': o.label || tx('Code'), spellcheck: 'false', readonly: o.readOnly || null } });
    this.area.value = this.value;
    if (o.height === 'auto') { this.area.rows = 1; this.area.style.minHeight = (o.minHeight || 0) + 'px'; } else { this.area.style.height = o.height + 'px'; }
    this.area.addEventListener('input', () => { this.value = this.area.value; this.changed(); });
    this.area.addEventListener('keydown', (e) => {                                     // the page's keys before CodeMirror is in
      const name = (e.ctrlKey ? 'Ctrl-' : '') + (e.metaKey ? 'Cmd-' : '') + (e.shiftKey ? 'Shift-' : '') + (e.key === 'Escape' ? 'Esc' : e.key);
      const fn = o.keys && o.keys[name];
      if (fn) { e.preventDefault(); fn(); }
    });
    this.box = this.el('div', { cls: 'di-code-box' }, [this.area]);
    this.list = this.el('ul', { cls: 'di-problems', attrs: { 'aria-label': tx('Problems'), hidden: true } });
    host.append(this.box, this.list);
    host.toggleAttribute('data-readonly', !!o.readOnly);
    this.pop = new Popover(this.doc, { cls: 'di-complete-pop', role: 'presentation', theme: host, onClose: () => { this.completing = null; } });
    this.listbox = new Listbox(this.doc, { label: tx('Completions'), cap: 50, onPick: (it) => this.accept(it.entry),
      render: (it, el) => { el.append(h(this.doc, 'span', { cls: 'di-option-label', text: it.label }), h(this.doc, 'span', { cls: 'di-option-detail', text: it.detail })); } });
    const B = this.busy = [1, 0, 0], mark = () => host.toggleAttribute('data-ce-busy', B.some(Boolean));          // engine, lint waited, lints running: Drishti.settled waits
    const lint = debounce(() => { B[1] = 0; B[2] += 1; const d = () => { B[2] -= 1; mark(); }; this.runLint().then(d, d); }, o.lintDelay);
    this.lintSoon = () => { B[1] = 1; mark(); lint(); };
    this.lintSoon.cancel = () => { lint.cancel(); B[1] = 0; mark(); };
    mark();
    this.ready = ensureCodeMirror(o.CodeMirror).then((CM) => this.mount(CM), () => { this.say(tx('The code editor could not load; the text is edited as plain text')); return null; }).then((r) => { B[0] = 0; mark(); return r; });
  }

  /** @private CodeMirror in place of the text area */
  mount(CM) {
    if (!this.host.isConnected && !this.box.isConnected) { return null; }
    const o = this.o, mode = modes()[o.mode];
    const go = () => {
      defineModes(CM);                                                                   // a language registered after CodeMirror loaded
      this.area.remove();
      const cm = this.cm = CM(this.box, { value: this.value, mode: mode.cm, readOnly: o.readOnly ? true : false, lineNumbers: o.lineNumbers, gutters: ['di-lint-gutter', 'CodeMirror-linenumbers'],
        indentUnit: o.indentUnit, tabSize: o.indentUnit, indentWithTabs: false, lineWrapping: !!o.lineWrapping, screenReaderLabel: o.label || 'Code', extraKeys: this.extraKeys(),
        viewportMargin: o.height === 'auto' ? Infinity : 10 });
      cm.setSize(null, o.height);
      if (o.height === 'auto') {                                                       // grows with the text, scrolls past maxHeight
        const sc = cm.getScrollerElement();
        if (o.minHeight) { sc.style.minHeight = o.minHeight + 'px'; }
        if (o.maxHeight) { sc.style.maxHeight = o.maxHeight + 'px'; }
      }
      if (this.invalid) { this.setInvalid(true); }
      const ta = cm.getInputField();
      if (ta) { ta.setAttribute('aria-label', (o.label || tx('Code')) + (o.readOnly ? tx(' (read-only)') : '')); }
      if (o.singleLine) { cm.on('beforeChange', (x, ch) => { if (ch.update && ch.text.length > 1) { ch.update(ch.from, ch.to, [ch.text.join(' ')]); } }); }
      cm.on('change', (x, ch) => {
        this.value = cm.getValue();
        this.changed(ch.origin);
        const before = ch.origin === '+input' && o.completeAfter ? cm.getLine(cm.getCursor().line).slice(0, cm.getCursor().ch) : '';
        if (ch.origin === '+input' && (/[\w.$@]/.test(ch.text.join('')) || (before && o.completeAfter(before)))) { this.complete(!!(before && o.completeAfter(before))); } else if (ch.origin !== 'complete') { this.pop.close(); }
      });
      cm.on('cursorActivity', () => { const c = cm.getCursor(); this.emit('cursor', { line: c.line, ch: c.ch }); });
      cm.on('keydown', (x, e) => this.completionKey(e));
      cm.on('blur', () => this.doc.defaultView.setTimeout(() => { if (!this.cm.hasFocus()) { this.pop.close(); } }, 150));
      this.lintSoon();
      this.emit('ready');
      return cm;
    };
    if (mode.vendor && !(CM.modes && CM.modes[mode.cm])) { return loadScript(staticUrl(mode.vendor)).then(go); }
    return go();
  }

  /** @private CodeMirror's keys: completion, indenting a selection, then the page's own */
  extraKeys() {
    const unit = ' '.repeat(this.o.indentUnit), keys = { 'Ctrl-Space': () => this.complete(true), 'Cmd-Space': () => this.complete(true),
      Tab: (cm) => { if (cm.somethingSelected()) { cm.indentSelection('add'); } else { cm.replaceSelection(unit, 'end'); } },
      'Shift-Tab': (cm) => { cm.indentSelection('subtract'); } };
    if (this.o.tabLeaves) { keys.Tab = false; keys['Shift-Tab'] = false; }
    if (this.o.singleLine) { keys.Enter = () => {}; keys['Shift-Enter'] = () => {}; }
    if (this.o.mode === 'yaml') { keys.Enter = (cm) => { const c = cm.getCursor(); cm.replaceSelection('\n' + ' '.repeat(yamlIndentAfter(cm.getLine(c.line).slice(0, c.ch))), 'end', '+input'); }; }
    Object.keys(this.o.keys || {}).forEach((k) => { keys[k] = () => this.o.keys[k](); });
    return keys;
  }

  /**
   * Lays the editor out again (after it was hidden: a drawer or a tab opened).
   * @returns {void}
   */
  refresh() { if (this.cm) { this.cm.refresh(); } }

  /** @private */
  changed(origin) { this.emit('change', { value: this.value, origin: origin || 'input' }); if (this.o.lint) { this.lintSoon(); } }

  /** @private */
  say(t) { this.host.setAttribute('data-note', t); announce(t); }

  // ---- completion ------------------------------------------------------------------------------------------------------------------------
  /**
   * Opens the completions at the cursor (forced: even for an empty word).
   * @param {boolean} [forced]
   * @returns {Promise<void>}
   */
  complete(forced) {
    if (!this.cm || this.o.readOnly || (!this.o.catalogue && !this.o.complete)) { return Promise.resolve(); }
    const cur = this.cm.getCursor(), line = this.cm.getLine(cur.line), w = wordAt(line, cur.ch);
    if (!forced && w.word.replace(/^[$@]/, '').length < 1) { this.pop.close(); return Promise.resolve(); }
    this.asked = (this.asked || 0) + 1;
    const ask = this.asked;
    const ctx = { word: w.word, line: line, ch: cur.ch, mode: this.o.mode, lineNo: cur.line, text: this.cm.getValue(), forced: !!forced };
    return Promise.resolve(this.o.complete ? this.o.complete(ctx) : completions(this.o.catalogue, w.word)).then((list) => {
      if (ask !== this.asked) { return; }
      list = (list || []).slice(0, 50);
      if (!list.length) { this.pop.close(); return; }
      const from = list[0] && list[0].from !== undefined ? list[0].from : w.from;           // an entry may say where its word starts (a YAML key's '-')
      this.completing = { line: cur.line, from: from, to: list[0] && list[0].to !== undefined ? list[0].to : cur.ch, list: list };
      this.listbox.render(list.map((e) => ({ value: e.name, label: e.name, detail: e.signature || e.description || e.kind || '', entry: e })), () => false);
      this.listbox.setActive(0);
      const at = this.cm.cursorCoords(true, 'window');
      const anchor = this.anchor || (this.anchor = h(this.doc, 'span', { cls: 'di-complete-anchor' }));
      if (!anchor.isConnected) { this.doc.body.appendChild(anchor); }
      anchor.style.left = at.left + 'px';
      anchor.style.top = at.top + 'px';
      anchor.style.height = (at.bottom - at.top) + 'px';
      if (!this.pop.isOpen()) { this.pop.open(anchor, this.listbox.el, { focus: false }); } else { this.pop.place(); }
      const ta = this.cm.getInputField();
      if (ta) { ta.setAttribute('aria-controls', this.listbox.id); this.listbox.setActive(0, ta); }
      announce(list.length + (list.length === 1 ? ' completion' : ' completions') + ': ' + list[0].name);
    });
  }

  /** @private the completion's keys while it is open */
  completionKey(e) {
    if (!this.pop.isOpen()) { return; }
    const ta = this.cm.getInputField();
    if (e.key === 'Escape') { e.preventDefault(); this.pop.close(); return; }
    if (e.key === 'Tab' || e.key === 'Enter') { const it = this.listbox.items[this.listbox.active]; if (it) { e.preventDefault(); this.accept(it.entry); } return; }
    if (e.key === 'ArrowDown' || e.key === 'ArrowUp' || e.key === 'PageDown' || e.key === 'PageUp') { this.listbox.key(e, ta); e.preventDefault(); }
  }

  /**
   * Puts a completion in place of the word at the cursor.
   * @param {import('./drishti_code-text.js').CatalogueEntry} entry
   * @returns {void}
   */
  accept(entry) {
    const c = this.completing;
    if (!c || !this.cm) { return; }
    const t = insertText(entry);
    this.cm.replaceRange(t.text, { line: c.line, ch: c.from }, { line: c.line, ch: c.to }, 'complete');
    this.cm.setCursor({ line: c.line, ch: c.from + t.caret });
    this.pop.close();
    this.cm.focus();
    this.emit('completed', { entry: entry });
  }

  // ---- lint -------------------------------------------------------------------------------------------------------------------------------
  /**
   * Asks the lint hook now and draws its problems.
   * @returns {Promise<LintProblem[]>}
   */
  runLint() {
    if (!this.o.lint) { return Promise.resolve([]); }
    const text = this.value;
    return Promise.resolve(this.o.lint(text)).then((problems) => {
      if (text !== this.value) { return this.problems; }
      this.setProblems(problems || []);
      return this.problems;
    }, (err) => { this.setProblems([{ line: 1, severity: 'info', message: tx('The check could not run: {err}', { err: (err && err.message ? err.message : err) }) }]); return this.problems; });
  }

  /**
   * Draws problems: marks under the text, signs in the gutter, the list under the editor.
   * @param {LintProblem[]} problems
   * @returns {void}
   */
  setProblems(problems) {
    this.problems = problems.slice().sort((a, b) => a.line - b.line || (a.from || 0) - (b.from || 0));
    this.marks.forEach((m) => m.clear());
    this.marks = [];
    if (this.cm) {
      this.cm.clearGutter('di-lint-gutter');
      this.problems.forEach((p) => {
        const ln = Math.max(0, Math.min(this.cm.lineCount() - 1, p.line - 1)), text = this.cm.getLine(ln), sev = p.severity || 'error';
        const from = p.from === undefined ? 0 : p.from, to = p.to === undefined ? Math.max(text.length, from + 1) : p.to;
        this.marks.push(this.cm.markText({ line: ln, ch: from }, { line: ln, ch: to }, { className: 'di-lint-' + sev, attributes: { title: p.message } }));
        this.cm.setGutterMarker(ln, 'di-lint-gutter', h(this.doc, 'span', { cls: 'di-lint-sign di-lint-' + sev, text: sev === 'error' ? '●' : sev === 'warning' ? '▲' : 'i', attrs: { title: p.message } }));
      });
    }
    this.list.textContent = '';
    this.list.hidden = !this.problems.length;
    this.problems.forEach((p) => this.list.appendChild(h(this.doc, 'li', { cls: 'di-problem di-lint-' + (p.severity || 'error') }, [h(this.doc, 'button', { cls: 'di-link', text: tx('Line {line}: {error}', { line: p.line, error: p.message }),
      attrs: { type: 'button' }, on: { click: () => this.goTo(p.line, p.from || 0) } })])));
    this.host.classList.toggle('di-invalid', this.problems.some((p) => (p.severity || 'error') === 'error'));
    this.emit('lint', { problems: this.problems.slice() });
  }

  /**
   * Puts the cursor at a line (1-based) and column.
   * @param {number} line
   * @param {number} [ch]
   * @returns {void}
   */
  goTo(line, ch) { if (this.cm) { this.cm.setCursor({ line: line - 1, ch: ch || 0 }); this.cm.focus(); } else { this.area.focus(); } }

  // ---- value -----------------------------------------------------------------------------------------------------------------------------
  /**
   * The text.
   * @returns {string}
   */
  getValue() { return this.cm ? this.cm.getValue() : this.value; }

  /**
   * Replaces the text.
   * @param {string} text
   * @returns {void}
   */
  setValue(text) { this.value = this.o.singleLine ? oneLine(text) : String(text || ''); if (this.cm) { this.cm.setValue(this.value); } else { this.area.value = this.value; } }

  /**
   * Replaces the text where it differs, keeping the cursor, the selection and the scroll (the document changed elsewhere: an undo,
   * the visual side). Answers whether anything changed.
   * @param {string} text
   * @returns {boolean}
   */
  updateValue(text) {
    text = this.o.singleLine ? oneLine(text) : String(text || '');
    if (text === this.getValue()) { return false; }
    if (!this.cm) { this.setValue(text); return true; }
    const cm = this.cm, cur = cm.getCursor(), scroll = cm.getScrollInfo();
    this.value = text;
    cm.operation(() => { cm.setValue(text); cm.setCursor({ line: Math.min(cur.line, cm.lineCount() - 1), ch: cur.ch }); cm.scrollTo(scroll.left, scroll.top); });
    return true;
  }

  /**
   * Marks lines (0-based, inclusive) as the selected item's, and brings them into view; null clears the mark.
   * @param {?number} from
   * @param {number} [to]
   * @param {{scroll: boolean}} [o] scroll: bring the lines into view (default true)
   * @returns {void}
   */
  highlight(from, to, o) {
    this.lit = this.lit || [];
    if (this.cm) { this.lit.forEach((n) => this.cm.removeLineClass(n, 'background', 'di-code-hl')); }
    this.lit = [];
    this.host.removeAttribute('data-hl');
    if (from === null || from === undefined) { return; }
    to = to === undefined ? from : to;
    this.host.setAttribute('data-hl', (from + 1) + '-' + (to + 1));
    if (!this.cm) { return; }
    for (let n = from; n <= to && n < this.cm.lineCount(); n++) { this.lit.push(this.cm.addLineClass(n, 'background', 'di-code-hl')); }
    if (!o || o.scroll !== false) { this.cm.scrollIntoView({ from: { line: from, ch: 0 }, to: { line: Math.min(to, from + 12), ch: 0 } }, 24); }
  }

  /**
   * The cursor (0-based line and column).
   * @returns {{line: number, ch: number}}
   */
  cursor() { if (this.cm) { const c = this.cm.getCursor(); return { line: c.line, ch: c.ch }; } const before = this.area.value.slice(0, this.area.selectionStart).split('\n'); return { line: before.length - 1, ch: before[before.length - 1].length }; }

  /**
   * Puts text in place of the selection (at the cursor), as if typed: a key of the page's own (Shift+Enter: a new line).
   * @param {string} text
   * @returns {void}
   */
  insert(text) {
    if (this.cm) { this.cm.replaceSelection(String(text), 'end', '+input'); return; }
    const a = this.area, at = a.selectionStart;
    a.setRangeText(String(text), at, a.selectionEnd, 'end');
    this.value = a.value;
    this.changed();
  }

  /**
   * Marks the text as not valid (aria-invalid on the input, the editor drawn as an error) or valid again: a host's own check (a
   * formula the server could not read).
   * @param {boolean} on
   * @returns {void}
   */
  setInvalid(on) {
    this.invalid = !!on;
    this.host.classList.toggle('di-invalid', this.invalid);
    const ta = this.cm ? this.cm.getInputField() : this.area;
    if (ta) { if (this.invalid) { ta.setAttribute('aria-invalid', 'true'); } else { ta.removeAttribute('aria-invalid'); } }
  }

  /**
   * Makes it read-only, or editable.
   * @param {boolean} on
   * @returns {void}
   */
  setReadOnly(on) { this.o.readOnly = !!on; this.host.toggleAttribute('data-readonly', !!on); if (this.cm) { this.cm.setOption('readOnly', !!on); } else { this.area.readOnly = !!on; } }

  /**
   * Puts the keyboard focus in the editor.
   * @returns {void}
   */
  focus() { if (this.cm) { this.cm.focus(); } else { this.area.focus(); } }

  /**
   * Takes the editor out.
   * @returns {void}
   */
  destroy() { this.lintSoon.cancel(); if (this.anchor) { this.anchor.remove(); } super.destroy(); }
}

/**
 * The options of a CodeDiff.
 * @typedef {Object} CodeDiffOptions
 * @property {string} original the older text
 * @property {string} value the newer text
 * @property {string} [mode] the language that highlights both (as a CodeEditor's mode)
 * @property {('side'|'unified')} [layout='side'] side: the two texts in two columns; unified: one column, removed lines above added ones
 * @property {string[]} [labels] the two sides' names (default Before, After)
 */

/**
 * A diff of two texts, side by side or unified, highlighted by the language; no CodeMirror needed. Events: none (read-only).
 */
export class CodeDiff extends InputBase {
  /**
   * @param {HTMLElement} host
   * @param {CodeDiffOptions} o
   */
  constructor(host, o) {
    super(host, o, 'di-diff-view');
    this.o = Object.assign({ mode: 'text', layout: 'side', labels: ['Before', 'After'] }, this.o);
    this.render();
  }

  /**
   * Draws the diff again (after setTexts or a layout change).
   * @returns {void}
   */
  render() {
    const o = this.o, ops = this.ops = lineDiff(o.original || '', o.value || ''), st = diffStats(ops);
    this.host.textContent = '';
    const hl = (text) => { const span = this.el('span', { cls: 'di-code-line' }); tokens(o.mode, text)[0].forEach((t) => span.appendChild(this.el('span', { cls: t.style ? 'cm-' + t.style.split(' ').join(' cm-') : null, text: t.text }))); return span; };
    this.host.appendChild(this.el('div', { cls: 'di-diff-head' }, [this.el('b', { text: o.labels[0] + ' → ' + o.labels[1] }), ' ', this.el('span', { cls: 'di-diff-add', text: '+' + st.added }), ' ',
      this.el('span', { cls: 'di-diff-del', text: '−' + st.removed }), this.el('span', { cls: 'di-sp' }),
      this.el('button', { cls: 'di-btn', text: o.layout === 'side' ? tx('Unified') : tx('Side by side'), attrs: { type: 'button' }, data: { act: 'layout' }, on: { click: () => { o.layout = o.layout === 'side' ? 'unified' : 'side'; this.render(); } } })]));
    const table = this.el('div', { cls: 'di-diff di-diff-' + o.layout, attrs: { role: 'table', 'aria-label': tx('Changes: {added} lines added, {removed} removed', { added: st.added, removed: st.removed }) } });
    const cell = (side, mark) => side ? [this.el('span', { cls: 'di-ln', text: String(side.n), attrs: { role: 'cell' } }), this.el('span', { cls: 'di-mark', text: mark, attrs: { role: 'cell', 'aria-label': mark === '+' ? 'added' : mark === '−' ? 'removed' : null } }), this.el('span', { cls: 'di-code-cell', attrs: { role: 'cell' } }, [hl(side.text)])]
      : [this.el('span', { cls: 'di-ln', attrs: { role: 'cell' } }), this.el('span', { cls: 'di-mark', attrs: { role: 'cell' } }), this.el('span', { cls: 'di-code-cell di-empty-side', attrs: { role: 'cell' } })];
    if (o.layout === 'side') {
      sideBySide(ops).forEach((r) => table.appendChild(this.el('div', { cls: 'di-diff-row', attrs: { role: 'row' } }, [this.el('span', { cls: 'di-side di-k-' + (r.left ? r.left.kind : 'none') }, cell(r.left, r.left && r.left.kind !== 'equal' ? '−' : ' ')),
        this.el('span', { cls: 'di-side di-k-' + (r.right ? r.right.kind : 'none') }, cell(r.right, r.right && r.right.kind !== 'equal' ? '+' : ' '))])));
    } else {
      ops.forEach((x) => table.appendChild(this.el('div', { cls: 'di-diff-row di-k-' + x.op, attrs: { role: 'row' } }, cell({ n: x.op === 'insert' ? x.b : x.a, text: x.text }, x.op === 'insert' ? '+' : x.op === 'delete' ? '−' : ' '))));
    }
    this.host.appendChild(table);
  }

  /**
   * Shows two other texts.
   * @param {string} original
   * @param {string} value
   * @returns {void}
   */
  setTexts(original, value) { this.o.original = original; this.o.value = value; this.render(); }

  /**
   * The newer text (what the element's value reads).
   * @returns {string}
   */
  getValue() { return this.o.value; }

  /**
   * Shows another newer text against the same older one (what setting the element's value does).
   * @param {string} value
   * @returns {void}
   */
  setValue(value) { this.setTexts(this.o.original, String(value == null ? '' : value)); }

  /**
   * How many lines were added, removed and kept.
   * @returns {{added: number, removed: number, same: number}}
   */
  stats() { return diffStats(this.ops); }
}

/* The registry: a cell editor (and any host) asks for this widget by name at inputs.widget. */
provide('inputs.widget', 'CodeEditor', CodeEditor);

/**
 * A code editor with completion and checks.
 * @element drishti-code
 * @bind value change value
 * @fires drishti:ready {null} The editor is on the page.
 * @fires drishti:change {{ value: string, origin: string }} The text changed.
 * @fires drishti:cursor {{ line: number, ch: number }} The cursor moved.
 * @fires drishti:completed {{ entry: import('./drishti_code-text.js').CatalogueEntry }} A completion was taken.
 * @fires drishti:lint {{ problems: import('./drishti_code-editor.js').LintProblem[] }} The checks ran.
 * @attr label The editor's name, read aloud.
 * @attr value The text when the element joins the page.
 * @prop disabled Reads the `disabled` option; setting it has no effect on this element (it has no switch for it).
 * @prop value The text; setting it sends no event.
 */

/**
 * Two texts side by side with their differences.
 * @element drishti-code-diff
 * @prop disabled Reads the `disabled` option; setting it has no effect on this element (it has no switch for it).
 * @prop value The text of the newer side.
 * @prop options Every option at once; setting it draws the element again.
 * @method focus Moves the keyboard focus into the control.
 */
