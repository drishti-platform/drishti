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
/* <drishti-progress> (Elements 5.3; Rachana level 1.13, 2.21.2): the runs of one long job. The newest run is drawn as a bar (its percent,
   indeterminate without one) or as steps (the `steps` words, 1..12), earlier runs as a short list; each state in the host's words, any
   unknown state word as its own text. Cancel only offers: a press raises `cancel {id}` and the button says "Cancel asked"; nothing is drawn
   as cancelled until a row says so. `done`, `failed`, `cancelled` are decided when rows arrive (RunWatch): once per run, never for a run
   already ended when first seen. Paints are capped (Pacer, level 1.5) and draw the newest rows. Text only (textContent), no address, no
   function option. Roles: group, progressbar, list; the end of a run is announced politely. The element contract is
   docs/element-contracts/drishti-progress.md */
import { tx, announce } from '../../drishti-kernel/src/drishti_index.js';
import { InputBase, uid, button } from '../../drishti-inputs-core/src/drishti_index.js';
import { RUN_STATES, RunWatch, Pacer, normalizeRuns, stepWords, timeText, plainText } from './drishti_runs-model.js';

/** @private the default words of each known state, through the words hook */
function defaultStates() {
  return { queued: tx('Waiting'), running: tx('Running'), done: tx('Done'), failed: tx('Failed'), cancelled: tx('Cancelled') };
}

/**
 * The settings of a progress panel (docs/element-contracts/drishti-progress.md): text, numbers, booleans and lists or maps of text only.
 * @typedef {Object} ProgressOptions
 * @property {Array<Object>} [rows] the run rows, newest first: {id, state, step, of, percent, words, started, ended, by, result}
 * @property {string[]} [steps] the words of steps 1..n (at most 12): the newest run is drawn as steps instead of a bar
 * @property {Object<string, string>} [states] the host's words per state (queued, running, done, failed, cancelled, or its own), over the defaults
 * @property {boolean} [cancel=false] offer Cancel on the newest running run (only when the reader may cancel)
 * @property {number} [last=50] the runs drawn, the newest included (1..50)
 * @property {string} [label='Progress'] the name of the group
 * @property {string} [empty='No runs yet'] the words while there is no run
 * @property {number} [every=0] the least milliseconds between paints; 0: one animation frame
 */

/**
 * The runs of a job: the newest as a bar or steps, the earlier ones as a list. Events: done {run}, failed {run}, cancelled {run}, cancel {id}.
 */
export class Progress extends InputBase {
  /**
   * @param {HTMLElement} host
   * @param {ProgressOptions} options
   */
  constructor(host, options) {
    super(host, options, 'di-runs');
    const o = this.o;
    this.id = uid('progress');
    this.watch = new RunWatch();
    this.asked = new Set();                                   // runs whose cancel the reader asked for, until a row says they stopped running
    this.runs = [];
    this.pacer = new Pacer(this.win, o.every, () => this.paint());
    host.setAttribute('role', 'group');
    host.setAttribute('aria-label', plainText(o.label) || tx('Progress'));
    this.take(o.rows);
    this.paint();
  }

  /** @private the host's words for a state (an unknown word is its own text) */
  stateWords(state) {
    const own = this.o.states && typeof this.o.states === 'object' && Object.prototype.hasOwnProperty.call(this.o.states, state) ? plainText(this.o.states[state]) : '';
    return own || (RUN_STATES.includes(state) ? defaultStates()[state] : state);
  }

  /** @private takes rows: the watch decides the ends now (a capped paint never loses one), then a paint is asked for */
  take(rows) {
    this.runs = normalizeRuns(rows, this.o.last);
    this.runs.forEach((r) => { if (r.state !== 'running' && r.state !== 'queued') { this.asked.delete(r.id); } });
    const ended = this.watch.update(this.runs);
    ended.forEach((e) => {
      announce([this.stateWords(e.state), e.run.words].filter(Boolean).join(': '), { document: this.doc });
      const d = { run: Object.assign({}, e.run) };            // one literal name per end (RUN_ENDS), so the element's events are declared
      if (e.state === 'done') { this.emit('done', d); } else if (e.state === 'failed') { this.emit('failed', d); } else { this.emit('cancelled', d); }
    });
  }

  /** @private the step words of a run: "Step 2 of 5" */
  stepOf(run) {
    return run.step !== null && run.of !== null && run.of > 0 ? tx('Step {step} of {of}', { step: run.step, of: run.of }) : '';
  }

  /** @private a <time> for a run's start or end */
  timeEl(v) {
    const t = timeText(v);
    return t.text ? this.el('time', { cls: 'di-runs-time', text: t.text, attrs: { datetime: t.iso || null } }) : null;
  }

  /** @private draws the newest rows */
  paint() {
    const host = this.host, runs = this.runs, refocus = !!this.cancelEl && this.doc.activeElement === this.cancelEl;
    host.textContent = '';
    this.cancelEl = null;
    if (!runs.length) { host.appendChild(this.el('p', { cls: 'di-runs-empty', text: plainText(this.o.empty) || tx('No runs yet') })); return; }
    host.appendChild(this.drawNewest(runs[0]));
    if (runs.length > 1) {
      const list = this.el('ul', { cls: 'di-runs-earlier', attrs: { 'aria-label': tx('Earlier runs') } });
      runs.slice(1).forEach((r) => list.appendChild(this.el('li', { cls: 'di-runs-run', data: { state: this.stateClass(r.state) } }, [
        this.el('span', { cls: 'di-runs-state', text: this.stateWords(r.state) }),
        r.words ? this.el('span', { cls: 'di-runs-words', text: r.words }) : null,
        r.by ? this.el('span', { cls: 'di-runs-by', text: tx('by {name}', { name: r.by }) }) : null,
        this.timeEl(r.ended || r.started),
      ])));
      host.appendChild(list);
    }
    if (refocus && this.cancelEl) { this.cancelEl.focus(); }   // a repaint keeps the reader on Cancel; it never takes the focus otherwise
  }

  /** @private the state's mark for the style sheet: a known word, else "other" */
  stateClass(state) { return RUN_STATES.includes(state) ? state : 'other'; }

  /** @private the newest run: its state line, the bar or the steps, and Cancel when offered */
  drawNewest(run) {
    const box = this.el('div', { cls: 'di-runs-now', data: { state: this.stateClass(run.state) } });
    const steps = stepWords(this.o.steps), state = this.stateWords(run.state), where = this.stepOf(run);
    box.appendChild(this.el('div', { cls: 'di-runs-head' }, [
      this.el('span', { cls: 'di-runs-state', text: state }),
      where && !steps ? this.el('span', { cls: 'di-runs-step', text: where }) : null,
      run.percent !== null && !steps ? this.el('span', { cls: 'di-runs-pct', text: tx('{n} %', { n: Math.round(run.percent) }) }) : null,
      this.timeEl(run.ended || run.started),
    ]));
    box.appendChild(steps ? this.drawSteps(run, steps) : this.drawBar(run, state, where));
    if (run.words) { box.appendChild(this.el('p', { cls: 'di-runs-words', text: run.words })); }
    if (this.o.cancel === true && run.state === 'running' && run.id) { this.cancelEl = this.drawCancel(run); box.appendChild(this.cancelEl); }
    return box;
  }

  /** @private the bar: role progressbar, a value only when the job reports a percent */
  drawBar(run, state, where) {
    const known = run.percent !== null;
    const text = [state, where, known ? tx('{n} %', { n: Math.round(run.percent) }) : '', run.words].filter(Boolean).join(', ');
    const bar = this.el('div', { cls: 'di-runs-bar' + (known ? '' : ' di-runs-indeterminate'), attrs: { role: 'progressbar', id: this.id + '-bar',
      'aria-label': plainText(this.o.label) || tx('Progress'), 'aria-valuemin': '0', 'aria-valuemax': '100', 'aria-valuenow': known ? String(Math.round(run.percent)) : null, 'aria-valuetext': text } });
    const fill = this.el('div', { cls: 'di-runs-fill', attrs: { 'aria-hidden': 'true' } });
    if (known) { fill.style.setProperty('--di-pct', run.percent + '%'); }
    bar.appendChild(fill);
    return bar;
  }

  /** @private the steps: an ordered list, the reached one aria-current="step", the ones before it said done */
  drawSteps(run, steps) {
    const at = run.step === null ? 0 : run.step, over = run.state === 'done';
    const list = this.el('ol', { cls: 'di-runs-steps', attrs: { 'aria-label': tx('Steps') } });
    steps.forEach((words, i) => {
      const n = i + 1, done = over || n < at, current = !over && n === at;
      list.appendChild(this.el('li', { cls: 'di-runs-stepitem' + (done ? ' di-runs-stepdone' : '') + (current ? ' di-runs-stepnow' : ''),
        attrs: { 'aria-current': current ? 'step' : null } }, [
        this.el('span', { cls: 'di-runs-stepword', text: words || this.stepOf({ step: n, of: steps.length }) }),
        done ? this.el('span', { cls: 'drishti-visually-hidden', text: tx(', done') }) : null,
      ]));
    });
    return list;
  }

  /** @private Cancel (drishti-inputs' Button): raises cancel {id}; the run's look waits for the server */
  drawCancel(run) {
    const asked = this.asked.has(run.id);
    return button(this.doc, { label: asked ? tx('Cancel asked') : tx('Cancel'), cls: 'di-runs-cancel', disabled: asked,
      onClick: () => { if (this.asked.has(run.id)) { return; } this.asked.add(run.id); this.emit('cancel', { id: run.id }); this.paint(); } });
  }

  /**
   * Takes new rows (the live path): the end events are decided now, the paint follows within the cap.
   * @param {Array<Object>} rows run rows, newest first
   * @returns {void}
   */
  setRows(rows) { this.o.rows = rows; this.take(rows); this.pacer.request(); }

  /**
   * The host did not cancel the run (refused, or the reader withdrew): Cancel is offered again.
   * @param {string} id
   * @returns {void}
   */
  cancelRefused(id) { if (this.asked.delete(id)) { this.paint(); } }

  /**
   * The rows last given.
   * @returns {Array<Object>}
   */
  getValue() { return Array.isArray(this.o.rows) ? this.o.rows : []; }

  /**
   * Same as setRows (the element's value property).
   * @param {Array<Object>} rows
   * @returns {void}
   */
  setValue(rows) { this.setRows(rows); }

  /**
   * Moves the focus to Cancel when it is offered (else nothing: the panel has no other control).
   * @returns {void}
   */
  focus() { if (this.cancelEl) { this.cancelEl.focus(); } }

  /**
   * Takes the component out of its element and drops a pending paint.
   * @returns {void}
   */
  destroy() { this.pacer.cancel(); super.destroy(); }
}

/**
 * The runs of one long job: the newest as a bar or as steps, earlier runs as a short list; each end said once per run.
 * @element drishti-progress
 * @fires drishti:done {{ run: Object }} A run first seen not ended is now done (once per run; `run` is a copy of the row).
 * @fires drishti:failed {{ run: Object }} A run first seen not ended has failed (once per run).
 * @fires drishti:cancelled {{ run: Object }} A run first seen not ended was cancelled, as the server says it (never on the press of Cancel).
 * @fires drishti:cancel {{ id: string }} The reader asked to cancel the newest running run: the host confirms and runs the cancel.
 * @prop disabled Reads and sets whether the panel is off; the panel has no input of its own, only Cancel.
 * @prop value The run rows last given, newest first; setting them is the live path (setRows).
 */
