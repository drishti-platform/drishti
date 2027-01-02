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
/* <drishti-board>: the web component of the board component. Its rows are a property (el.rows = [...], or options.rows), its
   options too (el.options = {columns, card, counts, ...}), the density attribute, its events DOM events (drishti:board-select, drishti:board-move)
   and el.board the plain JavaScript Board. No shadow root: the page's tokens and sheets reach it. */
import { Board } from './drishti_board-view.js';

/** The element's tag name. */
export const BOARD_ELEMENT = 'drishti-board';

/**
 * Defines <drishti-board> in a registry (once).
 * @param {CustomElementRegistry} [registry] default: the window's
 * @param {Window} [win] the window whose HTMLElement the element extends
 * @returns {boolean} whether it was defined now
 */
export function defineBoardElement(registry, win) {
  const w = win || (typeof window !== 'undefined' ? window : null);
  const reg = registry || (w && w.customElements);
  if (!w || !reg || reg.get(BOARD_ELEMENT)) { return false; }
  class DrishtiBoardElement extends w.HTMLElement {
    static get observedAttributes() { return ['density']; }

    constructor() { super(); this.board = null; this._rows = null; this._options = {}; }

    connectedCallback() { if (!this.board && this._rows) { this.mount(); } }

    disconnectedCallback() { if (this.board) { this.board.destroy(); this.board = null; } }

    attributeChangedCallback(name, old, value) { if (this.board && old !== value && value) { this.mount(); } }

    set rows(m) { this._rows = m; if (this.isConnected) { this.mount(); } }

    get rows() { return this._rows; }

    set options(o) { this._options = o || {}; if (this._options.rows) { this._rows = this._options.rows; } if (this.isConnected && this._rows) { this.mount(); } }

    get options() { return this._options; }

    mount() {
      if (this.board) { this.board.destroy(); }
      const o = Object.assign({}, this._options, { rows: this._rows });
      if (this.getAttribute('density')) { o.density = this.getAttribute('density'); }
      this.board = new Board(this, o);
      this.dispatchEvent(new w.CustomEvent('drishti:ready', { detail: { board: this.board }, bubbles: true }));
    }
  }
  reg.define(BOARD_ELEMENT, DrishtiBoardElement);
  return true;
}

/**
 * Cards in columns (and lanes) by status, moved by drag or keyboard.
 * @element drishti-board
 * @fires drishti:ready {{ board: import('./drishti_board-view.js').Board }} After the element has drawn; `detail.board` is the plain JavaScript Board.
 * @attr density `comfortable`, `compact` or `terminal`.
 * @prop rows The rows that become cards. Setting them draws the board.
 * @prop options The board options (`BoardOptions`): columns, lanes, card fields.
 * @method mount Draws the board again.
 */
