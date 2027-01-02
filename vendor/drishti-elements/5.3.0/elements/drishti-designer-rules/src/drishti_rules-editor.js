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
/* The rules editor: the control a Format pane draws for the format schema's `x-control: rules` and `x-control: conditional`. A card per rule (its kind, what it
   colours, the fields of its kind, a preview, the words of what is wrong), Add a rule with the kind to add, move up and down, remove; the short form is rows of
   a measure, a comparison, a value and a colour. The value in and out is the JSON the key already holds (a list of rules); nothing is typed but numbers and
   names. A field that does not change the shape of a card is written without drawing it again, so a Tab goes on to the next field. Every control is a native one
   (the keyboard and the screen reader come with it), every colour a token, and below 640 px a card is one column of finger-sized controls. */
import { h, buttonEl, announce, tx } from '../../drishti-kernel/src/drishti_index.js';
import { OPS, OP_WORDS, KINDS, KIND_WORDS, ICON_SETS, ICON_GLYPHS, defaultRule, defaultRow, changeKind, tidyAll, ruleProblem, rowProblem, describe, kindWord, move, given, contrastInk } from './drishti_rules-model.js';

let SEQ = 0;
/** @private the list a host gave, each rule copied (the editor never changes the host's own objects) */
const copyList = (v) => (Array.isArray(v) ? v.map((r) => (r && typeof r === 'object' ? Object.assign({}, r) : r)) : []);

/**
 * @typedef {Object} RulesOptions
 * @property {('rules'|'conditional')} [control] the key's x-control: rules (default) or conditional, the short form
 * @property {Array} [value] the list the key holds
 * @property {string[]} [measures] what a rule may colour (the visual's measures); none: a name is typed
 * @property {string[]} [fields] what a colour per value may colour (the visual's fields)
 * @property {string[]} [modelMeasures] the measures a rule may be judged on ("when this measure"); default: measures
 * @property {string} [label] the heading
 * @property {string} [hint] a line under the heading
 * @property {boolean} [readOnly] show the rules and refuse edits
 * @property {string} [bad] the colour a new rule starts with for bad
 * @property {string} [good] the colour a new colour scale ends with
 * @property {string} [stateKey] names the editor for the host that draws the pane again after a change: the card that was open stays open
 * @property {function(Array): void} [onChange] called with the whole list after each change (an empty list when the last rule goes)
 * @property {Document} [document] the page the editor is built in (default the window's)
 */
/** Which card was open, by the state key of an editor (the host draws the pane again after a change; a new editor of the same key opens the same card while the list has the length it had). */
const OPEN = new Map();
/** The rules editor of a Format pane: the cards of the rules of one key, drawn into a host, writing the whole list through onChange. */
export class RulesEditor {
  /**
   * @param {HTMLElement} host
   * @param {RulesOptions} [o]
   */
  constructor(host, o) {
    this.o = Object.assign({ control: 'rules' }, o);
    this.host = host;
    this.doc = this.o.document || host.ownerDocument;
    this.id = 'dr' + (++SEQ);
    this.list = copyList(this.o.value);
    this.sk = this.o.stateKey || '';
    const kept = this.sk ? OPEN.get(this.sk) : null;
    this.open = kept && kept.n === this.list.length ? kept.i : -1;   // the card being edited or just added; the others show their header, summary and preview
    this.kind = this.o.control === 'conditional' ? 'rule' : 'gradient';
    this.render();
  }

  /** @private */
  el(tag, p, kids) { return h(this.doc, tag, p, kids); }
  /** @private a plain button (type button) */
  button(p, kids) { const b = buttonEl(this.doc, p); if (kids) { b.append(...kids); } return b; }
  get short() { return this.o.control === 'conditional'; }
  get ro() { return !!this.o.readOnly; }
  get env() { return { measures: this.o.measures, fields: this.o.fields, bad: this.o.bad, good: this.o.good }; }

  /**
   * The list the editor holds now (a copy, each rule tidied).
   * @returns {Array<Object>}
   */
  getValue() { return tidyAll(this.list).map((r) => (r && typeof r === 'object' ? JSON.parse(JSON.stringify(r)) : r)); }

  /**
   * Shows another list (the document changed: an undo, another panel); nothing is emitted.
   * @param {Array} v
   * @returns {void}
   */
  setValue(v) {
    const n = this.list.length;
    this.list = copyList(v);
    if (this.list.length !== n) { this.open = -1; }   // another list (an undo, another panel): all closed; the same count (the host's echo of a change): the open card stays
    this.render();
  }

  /**
   * Puts the focus on the first control.
   * @returns {void}
   */
  focus() { const f = this.host.querySelector('[data-rk]'); if (f) { f.focus(); } }

  /**
   * Takes the editor out of its host.
   * @returns {void}
   */
  destroy() { this.host.textContent = ''; }

  /** @private keeps which card is open for the next editor of this key */
  remember() { if (this.sk) { OPEN.set(this.sk, { i: this.open, n: this.list.length }); } }

  /** @private tells the host: the whole list, tidied */
  emit() {
    this.remember(); if (this.o.onChange) { this.o.onChange(this.getValue()); } }

  /** @private draws the whole editor; focus goes to the control with this key when given */
  render(focusKey) {
    const box = this.el('fieldset', { cls: 'dr-rules', data: { rules: this.o.control }, attrs: { 'aria-label': this.o.label || (this.short ? tx('Conditional colours') : tx('Conditional formatting')) } });
    box.appendChild(this.el('legend', { cls: 'dr-legend', text: this.o.label || (this.short ? tx('Conditional colours') : tx('Conditional formatting')) }));
    this.cards = this.el('div', { cls: 'dr-cards', data: { rulesList: '' } });
    this.list.forEach((r, i) => this.cards.appendChild(this.card(i)));
    if (!this.list.length) { this.cards.appendChild(this.el('p', { cls: 'dr-empty', text: this.short ? tx('No colours yet.') : tx('No rules yet.') })); }
    box.appendChild(this.cards);
    const bar = this.ro ? null : this.addBar();
    if (bar) { box.appendChild(bar); }
    if (this.o.hint) { box.appendChild(this.el('small', { cls: 'dr-hint', text: this.o.hint })); }
    this.host.textContent = '';
    this.host.appendChild(box);
    if (focusKey) { this.focusKey(focusKey); }
  }

  /** @private */
  focusKey(key) {
    const f = this.host.querySelector('[data-rk="' + key + '"]') || this.host.querySelector('[data-rk="add-kind"]');
    if (f) { f.focus(); }
  }

  // ---- fields
  /** @private a labelled field around a control */
  field(label, control, cls) { return this.el('div', { cls: 'dr-field' + (cls ? ' ' + cls : '') }, [this.el('label', { attrs: { for: control.id } , text: label }), control]); }
  /** @private a unique id for a control of this editor */
  uid(k) { return this.id + '-' + k; }

  /** @private a select */
  pick(i, key, label, values, words, value, apply, o) {
    o = o || {};
    const s = this.el('select', { cls: 'dr-control', attrs: { id: this.uid(i + '-' + key), disabled: this.ro || null }, data: { rk: i + '.' + key, ruleField: key } });
    if (o.empty !== undefined) { s.appendChild(this.el('option', { attrs: { value: '' }, text: o.empty })); }
    values.forEach((v, j) => s.appendChild(this.el('option', { attrs: { value: v }, text: words ? words[j] : v })));
    if (value && values.indexOf(value) < 0) { s.appendChild(this.el('option', { attrs: { value: value }, text: value })); }
    s.value = value === undefined || value === null ? '' : value;
    s.addEventListener('change', () => apply(s.value));
    return this.field(label, s);
  }

  /** @private a number, written when the person leaves the field or presses Enter */
  num(i, key, label, value, apply, o) {
    o = o || {};
    const n = this.el('input', { cls: 'dr-control', attrs: { id: this.uid(i + '-' + key), type: 'number', step: 'any', inputmode: 'decimal', disabled: this.ro || null, placeholder: o.placeholder, 'aria-describedby': o.describedBy }, data: { rk: i + '.' + key, ruleField: key } });
    n.value = given(value) ? String(value) : '';
    n.addEventListener('change', () => apply(n.value === '' || isNaN(Number(n.value)) ? undefined : Number(n.value)));
    return this.field(label, n);
  }

  /** @private a text */
  text(i, key, label, value, apply, o) {
    o = o || {};
    const n = this.el('input', { cls: 'dr-control', attrs: { id: this.uid(i + '-' + key), type: 'text', autocomplete: 'off', disabled: this.ro || null, placeholder: o.placeholder }, data: { rk: i + '.' + key, ruleField: key } });
    n.value = value === undefined || value === null ? '' : String(value);
    n.addEventListener('change', () => apply(n.value.trim()));
    return this.field(label, n);
  }

  /** @private a colour: the native picker; an optional one has a button that takes it away */
  colour(i, key, label, value, apply, o) {
    o = o || {};
    const c = this.el('input', { cls: 'dr-colour', attrs: { id: this.uid(i + '-' + key), type: 'color', disabled: this.ro || null }, data: { rk: i + '.' + key, ruleField: key } });
    c.value = /^#[0-9a-fA-F]{6}$/.test(value || '') ? String(value).toLowerCase() : '#000000';
    const none = !value;
    if (none) { c.classList.add('dr-colour-none'); }
    c.addEventListener('input', () => { c.classList.remove('dr-colour-none'); });
    c.addEventListener('change', () => apply(c.value));
    const kids = [c];
    if (o.optional && !this.ro) {
      kids.push(this.button({ cls: 'dr-btn dr-clear', attrs: { type: 'button', 'aria-label': tx('No {x}', { x: label.toLowerCase() }), disabled: none || null }, data: { rk: i + '.' + key + '-none' }, text: tx('None'), on: { click: () => apply(undefined, true) } }));
    }
    const w = this.el('div', { cls: 'dr-field dr-field-colour' }, [this.el('label', { attrs: { for: c.id }, text: label }), this.el('span', { cls: 'dr-colourbox' }, kids)]);
    return w;
  }

  /** @private a tick */
  tick(i, key, label, value, apply) {
    const c = this.el('input', { attrs: { id: this.uid(i + '-' + key), type: 'checkbox', disabled: this.ro || null }, data: { rk: i + '.' + key, ruleField: key } });
    c.checked = !!value;
    c.addEventListener('change', () => apply(c.checked));
    return this.el('div', { cls: 'dr-field dr-field-tick' }, [c, this.el('label', { attrs: { for: c.id }, text: label })]);
  }

  // ---- a change
  /** @private writes a patch into rule i; structural: the card is drawn again (its fields change) */
  patch(i, p, structural, focus) {
    const next = Object.assign({}, this.list[i], p);
    Object.keys(p).forEach((k) => { if (p[k] === undefined) { delete next[k]; } });
    this.list[i] = next;
    if (structural) { this.replaceCard(i, focus); } else { this.refreshCard(i); }
    this.emit();
  }

  /** @private */
  replaceCard(i, focus) {
    const old = this.cards.children[i], fresh = this.card(i);
    if (old) { this.cards.replaceChild(fresh, old); } else { this.cards.appendChild(fresh); }
    if (focus) { this.focusKey(focus); }
  }

  /** @private the preview, the heading and the problem of a card, after a change that did not move the fields */
  refreshCard(i) {
    const card = this.cards.children[i];
    if (!card) { return; }
    const r = this.list[i];
    const p = card.querySelector('.dr-preview'), prob = card.querySelector('.dr-problem'), t = card.querySelector('.dr-title-words');
    if (p) { this.preview(r, p); }
    if (t) { t.textContent = describe(r); }
    const w = this.short ? rowProblem(r) : ruleProblem(r);
    if (prob) { prob.textContent = w; prob.hidden = !w; }
    card.setAttribute('aria-label', (this.short ? tx('Colour ') : tx('Rule ')) + (i + 1) + ', ' + describe(r));
  }

  // ---- the cards
  /** @private opens card i (-1: none) and closes the others; the toggle's aria-expanded follows */
  setOpen(i) {
    this.open = i;
    this.remember();
    Array.prototype.forEach.call(this.cards.children, (c, n) => {
      const t = c.querySelector('.dr-toggle'), b = c.querySelector('.dr-fields');
      if (!t || !b) { return; }
      t.setAttribute('aria-expanded', String(n === i)); b.hidden = n !== i; c.classList.toggle('dr-open', n === i);
    });
  }

  /** @private a card */
  card(i) {
    const r = this.list[i], short = this.short;
    const known = r && typeof r === 'object' && (short || KINDS.indexOf(r.type) >= 0);
    const card = this.el('div', { cls: 'dr-card', attrs: { role: 'group', 'aria-label': (short ? tx('Colour ') : tx('Rule ')) + (i + 1) + ', ' + describe(r) }, data: { rule: String(i), ruleType: short ? 'short' : String(r && r.type) } });
    const open = this.open === i && known, bodyId = this.uid(i + '-body');
    const toggle = this.button({ cls: 'dr-toggle', attrs: { type: 'button', 'aria-expanded': known ? String(open) : null, 'aria-controls': known ? bodyId : null, disabled: known ? null : true }, data: { rk: i + '.toggle' }, on: { click: () => this.setOpen(this.open === i ? -1 : i) } },
      [(short ? tx('Colour ') : tx('Rule ')) + (i + 1) + ' ', this.el('span', { cls: 'dr-chip', text: short ? tx('short form') : kindWord(r && r.type) })]);
    const head = this.el('div', { cls: 'dr-card-head' }, [
      this.el('strong', { cls: 'dr-title' }, [toggle]),
      this.el('span', { cls: 'dr-title-words', text: describe(r) })]);
    if (!this.ro) {
      const tools = this.el('span', { cls: 'dr-tools' });
      const btn = (text, label, key, fn, off) => tools.appendChild(this.button({ cls: 'dr-btn', attrs: { type: 'button', 'aria-label': label, disabled: off || null }, data: { rk: i + '.' + key }, text: text, on: { click: fn } }));
      btn('Up', 'Move rule ' + (i + 1) + ' up', 'up', () => this.shift(i, -1), i === 0);
      btn('Down', 'Move rule ' + (i + 1) + ' down', 'down', () => this.shift(i, 1), i === this.list.length - 1);
      btn('Remove', 'Remove rule ' + (i + 1), 'remove', () => this.remove(i));
      head.appendChild(tools);
    }
    card.appendChild(head);
    card.addEventListener('keydown', (e) => {
      if (this.ro || !e.altKey || (e.key !== 'ArrowUp' && e.key !== 'ArrowDown')) { return; }
      e.preventDefault();
      this.shift(i, e.key === 'ArrowUp' ? -1 : 1);
    });
    if (!known) {
      card.appendChild(this.el('p', { cls: 'dr-problem', attrs: { role: 'status' }, text: tx('This rule is not one the editor knows; change it in Advanced. It is kept as it is.') }));
      return card;
    }
    card.appendChild(this.el('div', { cls: 'dr-preview', attrs: { 'aria-hidden': 'true' } }));
    const body = this.el('div', { cls: 'dr-fields', attrs: { id: bodyId, hidden: open ? null : true } });
    (short ? this.shortFields(i, r) : this.kindFields(i, r)).forEach((f) => body.appendChild(f));
    card.appendChild(body);
    if (open) { card.classList.add('dr-open'); }
    const w = short ? rowProblem(r) : ruleProblem(r);
    card.appendChild(this.el('p', { cls: 'dr-problem', attrs: { role: 'status' }, text: w}));
    card.querySelector('.dr-problem').hidden = !w;
    this.preview(r, card.querySelector('.dr-preview'));
    return card;
  }

  /** @private the fields of a rule by its kind */
  kindFields(i, r) {
    const env = this.env, ms = this.o.measures || [], fs = this.o.fields || [], on = this.o.modelMeasures || ms;
    const out = [];
    out.push(this.pick(i, 'type', 'Kind of rule', KINDS, KIND_WORDS, r.type, (x) => { this.list[i] = changeKind(this.list[i], x, env); this.replaceCard(i, i + '.type'); this.emit(); }));
    const targets = r.type === 'values' ? fs : ms;
    out.push(targets.length ? this.pick(i, 'apply', r.type === 'values' ? 'Field to colour' : 'What it colours', targets, null, r.apply, (x) => this.patch(i, { apply: x }, false), { empty: r.apply ? undefined : 'Choose' })
      : this.text(i, 'apply', r.type === 'values' ? 'Field to colour' : 'What it colours', r.apply, (x) => this.patch(i, { apply: x }, false), { placeholder: r.type === 'values' ? 'a field' : 'a measure' }));
    if (r.type === 'rule') {
      const others = on.filter((m) => m !== r.apply);
      out.push(others.length ? this.pick(i, 'on', 'When this measure', others, null, r.on || '', (x) => this.patch(i, { on: x || undefined }, false), { empty: tx('its own value') })
        : this.text(i, 'on', 'When this measure', r.on, (x) => this.patch(i, { on: x || undefined }, false), { placeholder: tx('its own value') }));
      out.push(this.pick(i, 'op', 'Comparison', OPS, OP_WORDS, r.op, (x) => this.patch(i, x === 'between' ? { op: x } : { op: x, to: undefined }, true, i + '.op')));
      out.push(this.num(i, 'value', r.op === 'between' ? 'From' : 'Value', r.value, (x) => this.patch(i, { value: x }, false)));
      if (r.op === 'between') { out.push(this.num(i, 'to', 'and', r.to, (x) => this.patch(i, { to: x }, false))); }
      out.push(this.colour(i, 'colour', 'Text colour', r.colour, (x) => this.patch(i, { colour: x }, x === undefined, i + '.colour'), { optional: true }));
      out.push(this.colour(i, 'background', 'Background colour', r.background, (x) => this.patch(i, { background: x }, x === undefined, i + '.background'), { optional: true }));
    } else if (r.type === 'gradient') {
      out.push(this.colour(i, 'min', 'Lowest value', r.min, (x) => this.patch(i, { min: x }, false)));
      out.push(this.tick(i, 'three', 'A middle colour (three colours)', !!r.mid, (x) => this.patch(i, x ? { mid: '#ffffff' } : { mid: undefined, midValue: undefined }, true, i + '.three')));
      if (r.mid) { out.push(this.colour(i, 'mid', 'Middle value', r.mid, (x) => this.patch(i, { mid: x }, false))); }
      out.push(this.colour(i, 'max', 'Highest value', r.max, (x) => this.patch(i, { max: x }, false)));
      out.push(this.pick(i, 'target', 'Colours the', ['font'], ['text'], r.target === 'font' ? 'font' : '', (x) => this.patch(i, { target: x || undefined }, false), { empty: 'background' }));
      out.push(this.num(i, 'minValue', 'Lowest number', r.minValue, (x) => this.patch(i, { minValue: x }, false), { placeholder: tx('lowest shown') }));
      if (r.mid) { out.push(this.num(i, 'midValue', 'Middle number', r.midValue, (x) => this.patch(i, { midValue: x }, false), { placeholder: tx('the middle') })); }
      out.push(this.num(i, 'maxValue', 'Highest number', r.maxValue, (x) => this.patch(i, { maxValue: x }, false), { placeholder: tx('highest shown') }));
    } else if (r.type === 'icons') {
      const t = Array.isArray(r.thresholds) ? r.thresholds : [];
      out.push(this.pick(i, 'icons', 'Icons', ICON_SETS, null, r.icons || 'arrows', (x) => this.patch(i, { icons: x }, false)));
      const now = () => (Array.isArray(this.list[i].thresholds) ? this.list[i].thresholds : []);     // read when written: the card is not drawn again for a number
      out.push(this.num(i, 't1', 'Low below', t[0], (x) => this.patch(i, { thresholds: x === undefined ? [] : now().length > 1 ? [x, now()[1]] : [x] }, false)));
      out.push(this.num(i, 't2', 'High from', t[1], (x) => this.patch(i, { thresholds: x === undefined ? now().slice(0, 1) : [now()[0], x] }, false), { placeholder: tx('the same as low') }));
      out.push(this.tick(i, 'reverse', 'Low is good (reverse the icons)', !!r.reverse, (x) => this.patch(i, { reverse: x || undefined }, false)));
    } else if (r.type === 'values') {
      out.push(this.pick(i, 'target', 'Colours the', ['background'], null, r.target === 'background' ? 'background' : '', (x) => this.patch(i, { target: x || undefined }, false), { empty: 'text' }));
      out.push(this.valueMap(i, r));
    }
    return out;
  }

  /** @private the colour per value: a row for each value, and one to add */
  valueMap(i, r) {
    const map = r.colours && typeof r.colours === 'object' ? r.colours : {}, held = () => (this.list[i].colours && typeof this.list[i].colours === 'object' ? this.list[i].colours : {});
    const box = this.el('div', { cls: 'dr-map', attrs: { role: 'group', 'aria-label': tx('Colour per value') }, data: { ruleColours: '' } });
    Object.keys(map).forEach((name, j) => {
      const c = this.el('input', { cls: 'dr-colour', attrs: { type: 'color', 'aria-label': tx('Colour of {name}', { name }), disabled: this.ro || null }, data: { rk: i + '.v' + j, ruleValueColour: name } });
      c.value = /^#[0-9a-fA-F]{6}$/.test(map[name]) ? map[name].toLowerCase() : '#000000';
      c.addEventListener('change', () => this.patch(i, { colours: Object.assign({}, held(), { [name]: c.value }) }, false));
      const row = this.el('div', { cls: 'dr-map-row', data: { ruleColourOf: name } }, [this.el('span', { cls: 'dr-map-name', text: name }), c]);
      if (!this.ro) {
        row.appendChild(this.button({ cls: 'dr-btn', attrs: { type: 'button', 'aria-label': tx('Remove the colour of {name}', { name }) }, data: { rk: i + '.v' + j + 'x' }, text: tx('Remove'), on: { click: () => {
          const next = Object.assign({}, held()); delete next[name];
          this.patch(i, { colours: next }, true, i + '.vnew');
          announce(tx('Removed the colour of {name}', { name }), { document: this.doc });
        } } }));
      }
      box.appendChild(row);
    });
    if (!this.ro) {
      const nm = this.el('input', { cls: 'dr-control', attrs: { type: 'text', autocomplete: 'off', 'aria-label': tx('A value of {x} to colour', { x: (r.apply || 'the field') }), placeholder: tx('A value of {x}', { x: (r.apply || 'the field') }) }, data: { rk: i + '.vnew' } });
      const go = () => {
        const v = nm.value.trim();
        if (!v || Object.prototype.hasOwnProperty.call(held(), v)) { nm.setAttribute('aria-invalid', v ? 'true' : 'false'); return; }
        this.patch(i, { colours: Object.assign({}, held(), { [v]: '#1565c0' }) }, true, i + '.vnew');
      };
      nm.addEventListener('keydown', (e) => { if (e.key === 'Enter') { e.preventDefault(); go(); } });
      box.appendChild(this.el('div', { cls: 'dr-map-add' }, [nm, this.button({ cls: 'dr-btn', attrs: { type: 'button' }, data: { ruleValueAdd: '' }, text: tx('Colour it'), on: { click: go } })]));
    }
    return box;
  }

  /** @private the fields of one row of the short form */
  shortFields(i, r) {
    const ms = this.o.measures || [];
    return [
      ms.length ? this.pick(i, 'measure', 'Measure', ms, null, r.measure, (x) => this.patch(i, { measure: x }, false)) : this.text(i, 'measure', 'Measure', r.measure, (x) => this.patch(i, { measure: x }, false)),
      this.pick(i, 'op', 'Comparison', OPS.slice(0, 6), OP_WORDS.slice(0, 6), r.op, (x) => this.patch(i, { op: x }, false)),
      this.num(i, 'value', 'Value', r.value, (x) => this.patch(i, { value: x }, false)),
      this.colour(i, 'colour', 'Colour', r.colour, (x) => this.patch(i, { colour: x }, false))];
  }

  /** @private a small picture of what the rule does (the viewer draws the real one) */
  preview(r, p) {
    p.textContent = '';
    const sw = (colour, bg, text) => {
      const s = this.el('span', { cls: 'dr-sample', text: text || tx('Aa') });
      const ink = colour || (bg ? contrastInk(bg) : '');   // text on a fill the rule sets reads by contrast; the rule's own text colour stays what it says
      if (ink) { s.style.setProperty('color', ink); }
      if (bg) { s.style.setProperty('background', bg); }
      return s;
    };
    if (!r || typeof r !== 'object') { return; }
    if (this.short) { p.appendChild(sw(r.colour, null, r.measure ? '12' : 'Aa')); return; }
    if (r.type === 'rule') { p.appendChild(sw(r.colour, r.background, '12,345')); }
    else if (r.type === 'gradient') {
      const stops = [r.min, r.mid, r.max].filter(Boolean).join(', ');
      const bar = this.el('span', { cls: 'dr-scale' });
      if (r.min && r.max) { bar.style.setProperty('background', 'linear-gradient(90deg, ' + stops + ')'); }
      p.appendChild(bar);
    } else if (r.type === 'icons') {
      const g = ICON_GLYPHS[r.icons || 'arrows'] || ICON_GLYPHS.arrows, colours = r.icons === 'arrows' || !r.icons ? [null, null, null] : ['#b3261e', '#b88a00', '#1b873f'];
      const order = r.reverse ? [2, 1, 0] : [0, 1, 2];
      order.forEach((k, n) => p.appendChild(sw(colours[n] || (n === 0 ? '#b3261e' : n === 2 ? '#1b873f' : '#b88a00'), null, g[k])));
    } else if (r.type === 'values') {
      Object.keys(r.colours || {}).slice(0, 6).forEach((k) => { const bg = r.target === 'background'; p.appendChild(sw(bg ? null : r.colours[k], bg ? r.colours[k] : null, k)); });
    }
  }

  // ---- the list
  /** @private the row that adds a rule */
  addBar() {
    const bar = this.el('div', { cls: 'dr-add' });
    if (this.short) { return null; }                  // one way to add: the short form only shows the rows a Sutra already has
    const s = this.el('select', { cls: 'dr-control', attrs: { id: this.uid('add'), 'aria-label': tx('Kind of the new rule') }, data: { rk: 'add-kind', addRuleKind: '' } });
    KINDS.forEach((k, j) => s.appendChild(this.el('option', { attrs: { value: k }, text: KIND_WORDS[j] })));
    s.value = this.kind;
    s.addEventListener('change', () => { this.kind = s.value; });
    bar.appendChild(s);
    bar.appendChild(this.button({ cls: 'dr-btn dr-add-btn', attrs: { type: 'button' }, data: { addRule: '' }, text: tx('Add a rule'), on: { click: () => this.add() } }));
    return bar;
  }

  /**
   * Adds a rule of the chosen kind at the end and puts the focus on its first field.
   * @returns {void}
   */
  add() {
    const max = this.short ? 20 : 30;
    if (this.list.length >= max) { announce(tx('No more than {max} rules', { max }), { document: this.doc }); return; }
    this.list.push(this.short ? defaultRow(this.env) : defaultRule(this.kind, this.env));
    this.open = this.list.length - 1;
    this.render((this.list.length - 1) + (this.short ? '.measure' : '.type'));
    announce((this.short ? tx('Colour ') : tx('Rule ')) + this.list.length + tx(' added'), { document: this.doc });
    this.emit();
  }

  /**
   * Removes rule i; the focus goes to the same place, or to the add control.
   * @param {number} i
   * @returns {void}
   */
  remove(i) {
    this.list.splice(i, 1);
    this.open = -1;
    this.render(this.list.length ? Math.min(i, this.list.length - 1) + '.remove' : 'add-kind');
    announce((this.short ? tx('Colour ') : tx('Rule ')) + (i + 1) + tx(' removed'), { document: this.doc });
    this.emit();
  }

  /**
   * Moves rule i one place (-1 up, 1 down); the focus stays on the same rule's button.
   * @param {number} i
   * @param {number} by
   * @returns {void}
   */
  shift(i, by) {
    const j = i + by, next = move(this.list, i, j);
    if (next === this.list) { return; }
    this.list = next;
    this.open = this.open === i ? j : (this.open === j ? i : this.open);
    this.render(j + '.' + (by < 0 ? (j === 0 ? 'down' : 'up') : (j === this.list.length - 1 ? 'up' : 'down')));
    announce((this.short ? tx('Colour ') : tx('Rule ')) + (i + 1) + tx(' moved to place ') + (j + 1), { document: this.doc });
    this.emit();
  }
}
