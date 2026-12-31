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
/* <drishti-grid>: the web component, for hosts with any framework or none. Its options are a property (el.options = {...}), its layout and
   density attributes (layout="terminal" density="compact"), its events DOM events on the element (drishti:cell-clicked,
   drishti:pivot-changed, drishti:explain-shown ...) and el.grid the plain JavaScript Grid with every method. No shadow root: the page's
   theme tokens and style sheet reach it, as they reach the rest of the page.

     <drishti-grid layout="terminal" density="compact"></drishti-grid>
     <script>document.querySelector('drishti-grid').options = { columns, rows, pivot: { rows: ['DESK'], values: [{ colId: 'VAR' }] } };</script> */
import { Grid } from './drishti_grid-view.js';

/** The element's tag name. */
export const ELEMENT_NAME = 'drishti-grid';

/**
 * Defines <drishti-grid> in a registry (once; the bundle does it when it loads in a page).
 * @param {CustomElementRegistry} [registry] default: the window's
 * @param {Window} [win] the window whose HTMLElement the element extends (default: the page's)
 * @returns {boolean} whether it was defined now (false: no registry, or defined already)
 */
export function defineGridElement(registry, win) {
  const w = win || (typeof window !== 'undefined' ? window : null);
  const reg = registry || (w && w.customElements);
  if (!w || !reg || reg.get(ELEMENT_NAME)) { return false; }
  class DrishtiGridElement extends w.HTMLElement {
    static get observedAttributes() { return ['layout', 'density']; }

    constructor() { super(); this.grid = null; this._options = null; }

    connectedCallback() { if (!this.grid && this._options) { this.mount(); } }

    attributeChangedCallback(name, old, value) {
      if (!this.grid || old === value || !value) { return; }
      if (name === 'layout' && value !== this.grid.model.layout) { this.grid.setLayout(value); }
      if (name === 'density' && value !== this.grid.model.density) { this.grid.setDensity(value); }
    }

    set options(o) { this._options = o; if (this.isConnected) { this.mount(); } }

    get options() { return this._options; }

    mount() {
      if (this.grid) { this.grid.destroy(); }
      const o = Object.assign({}, this._options);
      if (this.getAttribute('layout')) { o.layout = this.getAttribute('layout'); }
      if (this.getAttribute('density')) { o.density = this.getAttribute('density'); }
      this.grid = new Grid(this, o);
      this.dispatchEvent(new w.CustomEvent('drishti:ready', { detail: { grid: this.grid }, bubbles: true }));
    }
  }
  reg.define(ELEMENT_NAME, DrishtiGridElement);
  return true;
}

/**
 * The data grid as an element: give it `options`; it makes a Grid and reports it.
 * @element drishti-grid
 * @fires drishti:ready {{ grid: import("./drishti_grid-view.js").Grid }} The grid was made; detail.grid is its plain API.
 * @fires drishti:layout-changed {{ layout: ('wells'|'panel'|'terminal') }} The reader changed the layout.
 * @fires drishti:density-changed {{ density: ('comfortable'|'compact'|'terminal') }} The reader changed the density.
 * @fires drishti:menu-opened {{ menu: ('column'|'cell'), column: string, row: number }} A column or cell menu opened (row: the cell's row in the view).
 * @fires drishti:menu-action {{ menu: ('column'|'cell'), action: string, column: string, row: number }} An item of a menu was chosen (action: its id).
 * @fires drishti:chart-requested {{ ranges: Array<{r1: number, r2: number, c1: number, c2: number}>, table: {columns: string[], rows: Array<Array<*>>} }} The reader asked for a chart of the selected cells.
 * @fires drishti:drill-through {{ context: import('../../drishti-grid-model/src/drishti_index.js').GridCellContext, rows: number }} The rows behind a cell were shown (context: the cell's members).
 * @fires drishti:view-saved {{ state: Object }} The reader saved the view (state: the grid's state, for setState).
 * @fires drishti:measure-switched {{ measure: string }} The value menu switched the measure shown.
 * @fires drishti:phone-changed {{ phone: boolean, width: number }} The grid crossed its phone width.
 * @fires drishti:explain-shown {{ context: import('../../drishti-grid-model/src/drishti_index.js').GridCellContext, result: * }} An explanation was shown for a cell.
 * @fires drishti:copied {{ text: string, headers: boolean }} Cells were copied.
 * @fires drishti:cut {{ cells: number, text: string }} Cells were cut.
 * @fires drishti:filled {{ filled: number, skipped: number, problems: number }} The fill handle filled cells.
 * @fires drishti:exported {{ format: ('csv'|'xlsx'|'pdf'|'print'), size: number, pages: number, report: boolean }} The grid was exported (size in bytes; pages when printed).
 * @fires drishti:customize-changed {{ open: boolean }} The Customize panes opened or closed.
 * @fires drishti:detail-failed {{ id: string, error: string }} A detail row's content could not be loaded.
 * @fires drishti:rows-moved {{ ids: string[], target: ?string, where: string }} Rows were dragged to another place in the grid.
 * @fires drishti:rows-dropped {{ ids: string[], from: Object, target: ?string, zone: boolean }} Rows were dropped from another grid or onto the host's drop zone.
 * @attr density Row height and spacing: comfortable, compact or terminal.
 * @method mount Draws the grid again from the current options (the element calls it itself when options are set).
 */
