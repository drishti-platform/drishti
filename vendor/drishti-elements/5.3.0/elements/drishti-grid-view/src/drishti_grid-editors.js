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
/* The cell editor as a person sees it: a field over the cell (it floats in the grid's scrolling area, so drawing the rows again never
   loses it, and it follows the cell as the grid scrolls). Per type: large text (a box of several lines: Enter is a new line, Ctrl+Enter saves), a date and time, a host's own editor (the grid's `editors` option, by the column's editor name), text, a number (shown with every digit in the grid's locale, read
   back loosely: 1.25m, (2,000), −5k), a date (drishti-inputs' business-date picker when that library is on the page, else the browser's
   date field), a formula (drishti-inputs' one-line CodeEditor in the column's codeMode, completing through its complete hook, when that
   library is on the page), a choice of the column's options (drishti-inputs' Select when that library is on the page, else a field that
   takes an option's words or value), and a checkbox (no field: Space, Enter or a double click turns it). Started by Enter,
   F2, a double click or typing (the typed character replaces the value); Enter commits and moves down (Shift+Enter up), Tab commits and
   moves right (Shift+Tab left), Escape cancels, leaving the field commits. A value that is not valid keeps the field open with the
   problem in words under it (role alert). The model's editing (drishti_grid-edit.js) does the rest. */
import { h, provided, announce, tg } from '../../drishti-kernel/src/drishti_index.js';
import { numberEditText, isoDate } from '../../drishti-values/src/drishti_index.js';
import { editorOf, parseCellText } from '../../drishti-grid-model/src/drishti_index.js';

/**
 * The floating cell editor of a drawn grid.
 */
export class CellEditor {
  /**
   * @param {Object} view the Grid (drishti_grid-view.js)
   */
  constructor(view) {
    this.view = view;
    this.doc = view.doc;
    this.at = null;
    this.el = null;
    this.busy = false;
  }

  /**
   * Whether a cell is being edited.
   * @returns {boolean}
   */
  isActive() { return !!this.at; }

  /**
   * Starts editing a cell (when it may be edited); a checkbox turns at once.
   * @param {number} r
   * @param {number} c
   * @param {{initial: string}} [o] initial: a typed character that replaces the value
   * @returns {boolean} whether editing started (or the checkbox turned)
   */
  start(r, c, o) {
    const v = this.view, m = v.model;
    if (this.at) { this.cancel(); }
    if (!m.editing.canEdit(r, c)) { v.say(m.pivotMode ? 'A pivot\'s figures are computed: edit the rows behind them' : 'This cell cannot be edited'); return false; }
    const col = m.shownColumns()[c], hostMake = col.editor && v.o.editors && typeof v.o.editors[col.editor] === 'function' ? v.o.editors[col.editor] : null;
    const ed = hostMake ? 'host' : editorOf(col), shown = m.cellValue(r, c), rowX = m.rowAt(r), own = m.formulas && rowX && rowX.row && col.hasCellFormulas ? m.formulas.formulaOf(rowX.row, col.id) : null, cur = own || shown;     // a cell formula is edited as its text, not its figure
    if (ed === 'select' && col.loadOptions && !(o && o.loaded)) {      // the options are the host's to give (a search over a server's list): ask, then open on them
      const row = m.rowAt(r);
      Promise.resolve(col.loadOptions(row && row.row)).then((list) => { if (!this.at) { this.start(r, c, Object.assign({}, o, { loaded: list || [] })); } }, (err) => v.say('Not loaded: {why}', { why: err && err.message }));
      return true;
    }
    if (ed === 'checkbox') { this.save(r, c, !cur, null); return true; }
    v.focusCell(r, c);
    // the rows in view drawn now when the cell is not: the editor goes over its cell at once (an editor without its cell is hidden, and its
    // focus would scroll the grid back to where the editor last was, so the cell never came into view)
    if (!v.cellEl(r, c)) { v.body.render(); }
    this.at = { r: r, c: c, ed: ed, col: col, old: cur, options: (o && o.loaded) || col.options || [] };
    const box = this.el = h(this.doc, 'div', { cls: 'dg-editor dg-editor-' + ed, attrs: { role: 'presentation' } });
    const msg = this.msg = h(this.doc, 'div', { cls: 'dg-editor-msg', attrs: { role: 'alert', id: v.uid + '-edit-msg', hidden: true } });
    const label = col.header + ', row ' + (r + 1);
    if (ed === 'host') {                                                  // a host editor: its factory gets the box, the value and the cell, and answers getValue (focus, destroy optional)
      const hostEl = h(this.doc, 'div', { cls: 'dg-editor-host' });
      box.appendChild(hostEl);
      const row = m.rowAt(r), api = this.host = hostMake({ host: hostEl, value: cur, row: row && row.row, column: col, label: label, initial: o && o.initial, commit: () => this.commit({ dr: 0, dc: 0 }), cancel: () => this.cancel() }) || {};
      this.input = { focus: () => (api.focus ? api.focus() : (hostEl.querySelector('input, textarea, select, button, [tabindex]') || hostEl).focus()), setAttribute: (k, val) => hostEl.setAttribute(k, val), get value() { return api.getValue ? api.getValue() : undefined; } };
    } else if (ed === 'select' && provided('inputs.widget', 'Select')) {   // drishti-inputs' Select: the options by their index
      const host = h(this.doc, 'div', { cls: 'dg-editor-picker dg-editor-select' });
      box.appendChild(host);
      const opts = this.at.options.map((x, i) => ({ value: String(i), label: x !== null && typeof x === 'object' && x.label !== undefined ? x.label : String(x !== null && typeof x === 'object' ? x.value : x) }));
      let at = this.at.options.findIndex((x) => (x !== null && typeof x === 'object' ? x.value : x) === cur);
      if (o && o.initial) { const t = opts.findIndex((x) => x.label.toLowerCase().indexOf(o.initial.toLowerCase()) === 0); if (t >= 0) { at = t; } }   // a typed letter picks the first option it starts
      const sel = this.choice = new (provided('inputs.widget', 'Select'))(host, { options: opts, value: at >= 0 ? String(at) : null, placeholder: at >= 0 ? undefined : 'Pick one', label: label });
      this.input = sel.control;
      this.input.setAttribute('aria-describedby', msg.id);
      sel.on('pick', () => Promise.resolve().then(() => { if (this.at && this.choice === sel) { this.commit({ dr: 0, dc: 0 }); } }));
    } else if (ed === 'date' && provided('inputs.widget', 'DatePicker')) {
      const host = h(this.doc, 'div', { cls: 'dg-editor-picker' });
      box.appendChild(host);
      const picker = this.picker = new (provided('inputs.widget', 'DatePicker'))(host, { value: cur || null, businessOnly: !!col.businessOnly, calendar: col.calendar, label: label, shortcuts: true });
      this.input = picker.input;
      this.input.setAttribute('aria-describedby', msg.id);
      picker.on('change', () => Promise.resolve().then(() => { if (this.at && this.picker === picker) { this.commit({ dr: 0, dc: 0 }); } }));
      if (o && o.initial) { this.input.value = o.initial; }
    } else if (ed === 'code' && provided('inputs.widget', 'CodeEditor')) {
      const host = h(this.doc, 'div', { cls: 'dg-editor-code' });
      box.appendChild(host);
      const code = this.code = new (provided('inputs.widget', 'CodeEditor'))(host, { mode: col.codeMode || 'rachana', singleLine: true, lineNumbers: false, height: 'auto',
        tabLeaves: true, lineWrapping: false, label: label, complete: col.complete || null, value: o && o.initial ? o.initial : cur === null || cur === undefined ? '' : String(cur) });
      this.input = { focus: () => code.focus(), setAttribute: (k, val) => host.setAttribute(k, val), get value() { return code.getValue(); } };
      Promise.resolve(code.ready).then(() => {
        if (this.code !== code || !code.cm) { return; }
        code.cm.getInputField().setAttribute('aria-describedby', msg.id);
        code.focus();
        code.cm.setCursor(code.cm.lineCount(), 0);
      });
    } else {
      const big = ed === 'largeText';
      const inp = this.input = h(this.doc, big ? 'textarea' : 'input', { cls: 'dg-editor-input' + (ed === 'number' ? ' dg-num' : '') + (big ? ' dg-editor-area' : ''), attrs: { type: big ? null : ed === 'date' ? 'date' : ed === 'datetime' ? 'datetime-local' : 'text', 'aria-label': label,
        'aria-describedby': msg.id, inputmode: ed === 'number' ? 'decimal' : null, spellcheck: 'false', autocomplete: 'off', rows: big ? '4' : null } });
      inp.value = o && o.initial ? o.initial : ed === 'number' && !own ? numberEditText(cur, m.editing.o.locale) : ed === 'date' ? isoDate(cur) : ed === 'datetime' ? String(cur === null || cur === undefined ? '' : cur).slice(0, 16) : cur === null || cur === undefined ? '' : String(cur);
      box.appendChild(inp);
    }
    box.appendChild(msg);
    box.addEventListener('keydown', (e) => this.key(e), true);
    box.addEventListener('focusout', () => this.doc.defaultView.setTimeout(() => this.left(), 0));
    v.body.area.appendChild(box);
    this.place();
    this.input.focus();
    if (this.input.select && !(o && o.initial)) { this.input.select(); }
    if (this.picker && !(o && o.initial)) { this.picker.open(); this.input.focus(); }
    if (this.choice) {                                                                 // the list opens on the value once the focus has settled: arrows, Enter picks
      const sel = this.choice;
      this.doc.defaultView.setTimeout(() => { if (this.at && this.choice === sel) { sel.focus(); sel.open(); } }, 0);
    }
    m.live.emit('cellEditStarted', { row: r, col: c, colId: col.id, rowId: m.idAt(r), value: cur, editor: ed });
    announce(tg('Editing {name}. Enter saves, Escape cancels', { name: label }));
    return true;
  }

  /**
   * Puts the editor over its cell again (after the rows were drawn or scrolled); hidden while the cell is out of view.
   * @returns {void}
   */
  place() {
    if (!this.at || !this.el) { return; }
    const v = this.view, cell = v.cellEl(this.at.r, this.at.c);
    if (!cell) { this.el.style.visibility = 'hidden'; return; }
    const a = v.body.area.getBoundingClientRect(), r = cell.getBoundingClientRect();
    const shown = this.el.style.visibility === 'hidden';               // a cell scrolled into view after editing started (out of view at first)
    this.el.style.visibility = 'visible';
    if (shown && this.input && !this.el.contains(this.doc.activeElement)) { this.doc.defaultView.setTimeout(() => { if (this.at && this.input) { this.input.focus(); } }, 0); }
    this.el.style.left = (r.left - a.left) + 'px';
    this.el.style.top = (r.top - a.top) + 'px';
    this.el.style.width = Math.max(r.width, this.at.ed === 'date' ? 150 : this.at.ed === 'datetime' ? 200 : this.at.ed === 'largeText' ? 260 : this.at.ed === 'code' ? 220 : 60) + 'px';
    this.el.style.height = Math.max(r.height, this.at.ed === 'largeText' ? 96 : 0) + 'px';
  }

  /** @private the editor's keys (seen before the field's own) */
  key(e) {
    if (!this.at) { return; }
    const k = e.key;
    if (this.picker && this.picker.pop.isOpen() && (k === 'Escape' || k === 'ArrowDown' || k === 'ArrowUp')) { return; }   /* the calendar's own */
    if (this.choice && this.choice.pop.isOpen() && k !== 'Tab') { return; }                                                     /* the open list's own: Enter picks, Escape closes */
    if (this.code && this.code.pop.isOpen() && (k === 'Escape' || k === 'Enter' || k === 'Tab' || k === 'ArrowDown' || k === 'ArrowUp')) { return; }   /* the completion's own */
    if (k === 'Escape') { e.preventDefault(); e.stopPropagation(); this.cancel(); return; }
    if (k === 'Enter' && this.at.ed === 'largeText' && !(e.ctrlKey || e.metaKey)) { return; }                                         /* a new line */
    if (k === 'Enter') { e.preventDefault(); e.stopPropagation(); this.commit({ dr: e.shiftKey ? -1 : 1, dc: 0 }); return; }
    if (k === 'Tab') { e.preventDefault(); e.stopPropagation(); this.commit({ dr: 0, dc: e.shiftKey ? -1 : 1 }); }
  }

  /** @private the focus left the editor (and its calendar): commit, or give up when the value is not valid */
  left() {
    if (!this.at || this.busy) { return; }
    const a = this.doc.activeElement;
    if (this.el && this.el.contains(a)) { return; }
    if (this.picker && this.picker.pop.el && this.picker.pop.el.contains(a)) { return; }
    if (this.choice && this.choice.pop.el && this.choice.pop.el.contains(a)) { return; }
    if (this.code && this.code.pop.el && this.code.pop.el.contains(a)) { return; }
    this.commit(null, true);
  }

  /** @private the editor's value as the column's */
  read() {
    const at = this.at;
    if (at.ed === 'host') { return { value: this.host && this.host.getValue ? this.host.getValue() : null, error: this.host && this.host.error ? this.host.error() || null : null }; }
    if (at.ed === 'select') {
      const pick = this.choice ? this.choice.getValue() : this.input.value, i = pick === null || pick === '' ? -1 : +pick, x = at.options[i];
      return { value: x !== null && typeof x === 'object' ? x.value : x, error: null };
    }
    if (this.picker) {
      const t = this.input.value.trim();
      if (!t) { return { value: null, error: null }; }
      if (!this.picker.validate()) { return { value: undefined, error: this.picker.msg.textContent || at.col.header + ': not a date' }; }
      return { value: this.picker.getValue(), error: null };
    }
    return parseCellText(at.col, this.input.value, { locale: this.view.model.editing.o.locale });
  }

  /**
   * Saves the editor's value (validated; a problem keeps the editor open) and moves the focus.
   * @param {?{dr: number, dc: number}} move where the focus goes after (null: it stays)
   * @param {boolean} [leaving] the focus left: a value that is not valid is given up, not kept open
   * @returns {Promise<boolean>} whether it was saved
   */
  commit(move, leaving) {
    if (!this.at || this.busy) { return Promise.resolve(false); }
    const at = this.at, got = this.read();
    if (got.error) { return Promise.resolve(this.problem(got.error, leaving)); }
    return this.save(at.r, at.c, got.value, move, leaving);
  }

  /** @private one cell's value through the model's editing: validated now, the editor closed and the focus moved at once (the value is
   *  in the row already), the write-back's answer told when it comes (a refusal puts the old value back) */
  save(r, c, value, move, leaving) {
    const v = this.view, m = v.model, col = m.shownColumns()[c];
    const plan = m.editing.plan([{ r: r, c: c, value: value }]);
    if (plan.problems.length) { return Promise.resolve(this.problem(plan.problems[0].message, leaving)); }
    const p = m.editing.apply(plan.edits, 'edit');
    this.close(true);
    if (move && move.dr === 0 && m.editing.o.tabEditable) { const n = this.nextEditable(r, c, move.dc); if (n) { move = { dr: n.r - r, dc: n.c - c }; } }   // Tab: the next cell that can be edited
    if (move) { m.navigator.setFocus(r + move.dr, c + move.dc); m.selection.startRange(m.navigator.focus.row, m.navigator.focus.col, {}); v.afterFocus(true); }
    v.body.scroller.focus({ preventScroll: true });
    return p.then((tx) => {
      if (tx.status === 'proposed') { v.say('Sent for approval ({id}): the cell is marked until a second person decides', { id: tx.proposalId }); }
      else if (tx.edits.length) { v.say(tx.status === 'pending' ? 'Sending {name}' : 'Saved {name}', { name: col.header }); }
      return true;
    }, (err) => { v.say('Not saved: {why}', { why: err.message }); return false; });
  }

  /**
   * The next cell after (r, c) that may be edited, going right (dc 1) or left (dc -1) and on to the next or the previous row; null when none.
   * @param {number} r
   * @param {number} c
   * @param {number} dc
   * @returns {?{r: number, c: number}}
   */
  nextEditable(r, c, dc) {
    const m = this.view.model, C = m.shownColumns().length, R = m.rowCount(), step = dc < 0 ? -1 : 1;
    let i = r * C + c + step;
    for (; i >= 0 && i < R * C; i += step) { const rr = Math.floor(i / C), cc = i % C; if (m.editing.canEdit(rr, cc)) { return { r: rr, c: cc }; } }
    return null;
  }

  /** @private a value that is not valid */
  problem(text, leaving) {
    if (leaving || !this.el) { this.close(false); this.view.say('Not saved: {why}', { why: text }); return false; }
    this.msg.hidden = false;
    this.msg.textContent = text;
    this.input.setAttribute('aria-invalid', 'true');
    this.el.classList.add('dg-editor-bad');
    this.input.focus();
    return false;
  }

  /**
   * Leaves the cell as it was.
   * @returns {void}
   */
  cancel() { if (this.at) { this.close(false); this.view.say('Edit cancelled'); this.view.body.scroller.focus({ preventScroll: true }); } }

  /** @private */
  close(saved) {
    const at = this.at;
    this.at = null;
    if (this.picker) { this.picker.close(); this.picker = null; }
    if (this.code) { this.code.pop.close(); this.code = null; }
    if (this.choice) { this.choice.destroy(); this.choice = null; }
    if (this.host) { if (this.host.destroy) { this.host.destroy(); } this.host = null; }
    if (this.el) { this.el.remove(); this.el = null; }
    if (at) { this.view.model.live.emit('cellEditStopped', { row: at.r, col: at.c, saved: !!saved }); }
    this.view.body.schedule();
  }
}
