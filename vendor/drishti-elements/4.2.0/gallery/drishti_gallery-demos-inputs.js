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
/* The gallery's demos of drishti-inputs (every input: the date and range pickers, the tree picker, the multi-select, the combobox, the
   form from a schema with four eyes, the filter bar with a grid following it, the code editor and the diff) and of drishti-data (a
   memory source paged into a grid, a JSON frame as grid columns). The gallery
   shows a demo only when its library is in the manifest, so these appear with the libraries (drishti-inputs and drishti-data). */
(function (root) {
  'use strict';
  const NS = (root.Drishti = root.Drishti || {});
  const GAL = (NS.gallery = NS.gallery || {});
  const demos = (GAL.demos = GAL.demos || []);
  const INPUT_EVENTS = ['change', 'open', 'close', 'search', 'invalid', 'proposed', 'submitted', 'lint', 'loadFailed', 'reset', 'completed'];
  const later = (v, ms) => new Promise((resolve) => setTimeout(() => resolve(v), ms === undefined ? 30 : ms));

  function typed(values, names) {
    const o = {};
    names.forEach((n) => { if (values[n] !== undefined && values[n] !== '') { o[n] = values[n]; } });
    return o;
  }

  /** An input element mounted: its options set as a page sets them, its value and events. */
  function mountInput(host, b) {
    const el = host.ownerDocument.createElement(b.tag);
    host.appendChild(el);
    el.options = b.options;
    const c = el.component;
    return { target: el, element: el, component: c, ready: c && c.ready ? Promise.resolve(c.ready).catch(() => {}) /* silent: a demo whose component failed still gets its frame; the component shows its own error */ : Promise.resolve(), destroy: () => { if (el.component && el.component.destroy) { el.component.destroy(); } el.remove(); } };
  }

  const DESKS = { Rates: ['Govt Bonds', 'Swaps', 'Inflation'], Credit: ['IG Corp', 'HY Corp'], FX: ['G10 Spot', 'EM Forwards'], Equities: ['Cash EQ', 'Index Options'] };
  const TRADERS = ['A. Rao', 'M. Chen', 'J. Smith', 'L. Duval'];
  const CCYS = ['USD', 'EUR', 'GBP', 'JPY', 'CHF', 'CAD', 'AUD', 'NZD', 'SEK', 'NOK', 'DKK', 'PLN', 'CZK', 'HUF', 'TRY', 'ZAR', 'MXN', 'BRL', 'CNY', 'HKD', 'SGD', 'KRW', 'INR', 'IDR'];
  const CPTYS = [];
  ['Acme', 'Borealis', 'Cobalt', 'Delta', 'Everest', 'Fjord', 'Granite', 'Harbor'].forEach((n) => ['Bank', 'Capital', 'Partners', 'Holdings'].forEach((k) => CPTYS.push({ value: 'C' + (CPTYS.length + 1), label: n + ' ' + k, detail: ['US', 'UK', 'DE', 'JP'][CPTYS.length % 4] })));

  function inputDemo(spec) {
    return Object.assign({
      library: 'drishti-inputs-core', kind: 'element', ag: false, keys: [], domEvents: INPUT_EVENTS, sutra: () => null,
      mount: function (host, values, ctx) { return mountInput(host, this.build(values, ctx)); }
    }, spec);
  }
  /* the library that holds each class (the code, dates, forms and filters libraries beside the core of the inputs) */
  const HOME = { DatePicker: 'dates', DateRangePicker: 'dates', CodeEditor: 'code', CodeDiff: 'code', Form: 'forms', ColumnMap: 'forms', FilterBar: 'filters' };
  function build(tag, ctor, options, names) {
    return { tag: tag, ctor: ctor, library: 'drishti-inputs-' + (HOME[ctor] || 'core'), attrs: {}, options: options, names: names || new Map(), given: Array.from((names || new Map()).values()) };
  }

  demos.push(inputDemo({
    id: 'date-picker', title: 'Date picker', about: 'drishti_date-picker.js', keys: ['drishti_date-picker.js'], types: ['DatePickerOptions'],
    summary: 'A business date by a holiday calendar (US, UK, TARGET, CA, combined): T, T-1 and the previous month-end as shortcuts, typed dates read, weekends and holidays refused.',
    values: { calendar: 'US', asOf: '2026-11-06', value: '2026-11-05', label: 'Business date' },
    examples: [{ title: 'US calendar', values: {} }, { title: 'TARGET, any day', values: { calendar: 'TARGET', businessOnly: false } }],
    build: (values) => build('drishti-date', 'DatePicker', typed(values, ['value', 'calendar', 'asOf', 'businessOnly', 'min', 'max', 'format', 'weekStart', 'shortcuts', 'required', 'label', 'placeholder']))
  }));

  demos.push(inputDemo({
    id: 'date-range', title: 'Date range', about: 'drishti_date-range.js', types: ['DateRangeOptions'],
    summary: 'A range with presets (month to date, last quarter, year to date …) counted from the business date, ends on business days when asked, a longest range.',
    values: { calendar: 'US', asOf: '2026-11-06', label: 'Period' },
    examples: [{ title: 'Month to date', values: {} }],
    build: (values) => build('drishti-date-range', 'DateRangePicker', Object.assign({ value: { preset: 'mtd' } }, typed(values, ['calendar', 'asOf', 'businessOnly', 'min', 'max', 'maxDays', 'weekStart', 'label'])))
  }));

  demos.push(inputDemo({
    id: 'tree-picker', title: 'Tree picker', about: 'drishti_tree-picker.js', types: ['TreePickerOptions'],
    summary: 'A hierarchy (desks, books, traders): search, partial selection, a node standing for everything under it, children asked of a server the first time a node opens.',
    values: { label: 'Books', inline: true },
    examples: [{ title: 'Desks, books and traders (traders from a stand-in server)', values: {} }],
    build: function (values, ctx) {
      const nodes = ctx.memo('tree', () => Object.keys(DESKS).map((d) => ({ id: d, label: d, children: DESKS[d].map((b) => ({ id: d + '/' + b, label: b, hasChildren: true })) })));
      const loadChildren = ctx.memo('tree-load', () => (n) => later(TRADERS.map((t) => ({ id: n.id + '/' + t, label: t })), 120));
      return build('drishti-tree-picker', 'TreePicker', Object.assign({ nodes: nodes, loadChildren: loadChildren }, typed(values, ['multiple', 'inline', 'label', 'placeholder'])), new Map([[nodes, 'nodes'], [loadChildren, 'loadChildren']]));
    }
  }));

  demos.push(inputDemo({
    id: 'multiselect', title: 'Multi-select', about: 'drishti_multiselect.js', types: ['MultiSelectOptions'],
    summary: 'Many values with search, groups, chips with "+N", Select all and Clear, a most-picked limit; keyboard first.',
    values: { label: 'Currencies', maxChips: 3 },
    examples: [{ title: 'Currencies, G10 and emerging', values: {} }, { title: 'At most three', values: { max: 3 } }],
    build: function (values, ctx) {
      const options = ctx.memo('ccys', () => CCYS.map((c, i) => ({ value: c, label: c, group: i < 9 ? 'G10' : 'Emerging' })));
      return build('drishti-multiselect', 'MultiSelect', Object.assign({ options: options, value: ['USD', 'EUR'] }, typed(values, ['maxChips', 'max', 'selectAll', 'label', 'placeholder'])), new Map([[options, 'options']]));
    }
  }));

  demos.push(inputDemo({
    id: 'combobox', title: 'Combobox', about: 'drishti_combobox.js', types: ['ComboboxOptions'],
    summary: 'Type-ahead over a server search (debounced, cancelled when the text changes), or a list; free text when allowed.',
    values: { label: 'Counterparty', placeholder: 'Type a name', debounceMs: 120 },
    examples: [{ title: 'Counterparties from a stand-in search', values: {} }],
    build: function (values, ctx) {
      const I = ctx.E.inputs_core;
      const source = ctx.memo('combo', () => (text, signal) => later(null, 60).then(() => { if (signal && signal.aborted) { const e = new Error('aborted'); e.name = 'AbortError'; throw e; } return I.searchOptions(I.normalizeOptions(CPTYS), text).slice(0, 20); }));
      return build('drishti-combobox', 'Combobox', Object.assign({ source: source }, typed(values, ['debounceMs', 'minChars', 'allowFree', 'label', 'placeholder'])), new Map([[source, 'search']]));
    }
  }));

  demos.push(inputDemo({
    id: 'select', title: 'Select', about: 'drishti_select.js', types: ['SelectOptions'],
    summary: 'One value from a list (the ARIA select-only combobox): arrows, Home and End, Page keys, type-ahead, groups, disabled options; a search on top of a long list.',
    values: { label: 'Reporting currency', search: 'auto' },
    examples: [{ title: 'Currencies, G10 and emerging (searchable)', values: {} }, { title: 'Horizon, three choices', values: { label: 'Horizon', short: true } },
      { title: 'Nothing picked yet', values: { placeholder: 'Pick a currency' } }],
    build: function (values, ctx) {
      const short = values.short;
      const options = ctx.memo(short ? 'horizons' : 'ccys-one', () => (short ? [{ value: '1d', label: '1-day' }, { value: '10d:sqrt10', label: '10-day (√10)' }, { value: '10d:sum', label: '10-day (sum)' }]
        : CCYS.map((c, i) => ({ value: c, label: c, group: i < 9 ? 'G10' : 'Emerging', disabled: c === 'RUB', detail: c === 'RUB' ? 'no FX on the date' : '' }))));
      const v = values.placeholder ? {} : { value: short ? '1d' : 'USD' };
      return build('drishti-select', 'Select', Object.assign({ options: options }, v, typed(values, ['label', 'placeholder', 'search', 'searchMin', 'disabled'])), new Map([[options, 'options']]));
    }
  }));

  demos.push(inputDemo({
    id: 'split-pane', title: 'Split pane', about: 'drishti_split-pane.js', types: ['SplitPaneOptions'],
    summary: 'Two or more panes with a draggable separator: minimum and maximum sizes, the arrows, Home, End and Enter on the separator, sizes kept as shares of the container and remembered when asked.',
    values: { direction: 'horizontal', label: 'Editor and preview' },
    examples: [{ title: 'Side by side', values: {} }, { title: 'One above another', values: { direction: 'vertical' } }],
    build: (values) => build('drishti-split', 'SplitPane', Object.assign({ panes: [{ id: 'editor', content: 'Editor (minimum 120 px)', size: 1, min: 120 }, { id: 'preview', content: 'Preview', size: 2, min: 120 },
      { id: 'help', content: 'Help (at most 320 px)', size: 1, min: 80, max: 320 }] }, typed(values, ['direction', 'label', 'persistKey', 'step'])))
  }));

  demos.push(inputDemo({
    id: 'tabs', title: 'Tabs', about: 'drishti_tabs.js', types: ['TabsOptions'],
    summary: 'A tablist over panels: arrows, Home and End, a disabled tab skipped, a badge, a closable tab, a panel made the first time it opens; horizontal or vertical.',
    values: { label: 'Sections', orientation: 'horizontal' },
    examples: [{ title: 'Horizontal', values: {} }, { title: 'Vertical, Enter or Space opens', values: { orientation: 'vertical', manual: true } }],
    build: (values) => build('drishti-tabs', 'Tabs', Object.assign({ tabs: [{ id: 'overview', label: 'Overview', content: 'The overview panel.' }, { id: 'problems', label: 'Problems', badge: 3, content: 'Three problems.' },
      { id: 'later', label: 'Later', disabled: true, content: 'Not yet.' }, { id: 'history', label: 'History', closable: true, content: 'The history panel.' }] }, typed(values, ['orientation', 'manual', 'label', 'value'])))
  }));

  demos.push(inputDemo({
    id: 'nav-list', title: 'Navigator list', about: 'drishti_nav-list.js', types: ['NavListOptions'],
    summary: 'A searchable list under headings that may nest into a tree: the search matches label, detail and group and keeps a match\'s parents; the arrows, Right and Left, Enter.',
    values: { label: 'Blocks', placeholder: 'Search blocks' },
    examples: [{ title: 'Blocks by group', values: {} }, { title: 'Branches open', values: { expanded: true } }],
    build: function (values, ctx) {
      const items = ctx.memo('nav-items', () => [{ id: 'kv', label: 'Key values', detail: 'fields', group: 'Text' }, { id: 'note', label: 'Note', group: 'Text' }, { id: 'grid', label: 'Grid', detail: 'rows', group: 'Data' },
        { id: 'chart', label: 'Chart', group: 'Data', children: [{ id: 'bar', label: 'Bar' }, { id: 'line', label: 'Line' }] }, { id: 'tree', label: 'Tree', group: 'Data', disabled: true }]);
      return build('drishti-nav-list', 'NavList', Object.assign({ items: items }, typed(values, ['label', 'placeholder', 'search', 'expanded', 'empty'])), new Map([[items, 'items']]));
    }
  }));

  demos.push(inputDemo({
    id: 'column-map', title: 'Column mapping', about: 'drishti_column-map.js', types: ['ColumnMapOptions'],
    summary: 'A table of a program\'s own columns, each with a select of your columns: the same names start mapped, a required column left out and a type that does not fit are said in words.',
    values: { label: 'Trade columns', unique: false },
    examples: [{ title: 'Trade columns (NOTIONAL is a string in your file)', values: {} }, { title: 'Each column used once', values: { unique: true } }],
    build: function (values, ctx) {
      const targets = ctx.memo('cm-targets', () => [{ name: 'TRADE_ID', type: 'string', required: true }, { name: 'NOTIONAL', type: 'number', required: true }, { name: 'DESK', type: 'string' }, { name: 'TRADE_DATE', type: 'date', required: true }]);
      const columns = ctx.memo('cm-columns', () => [{ name: 'trade_id', type: 'string' }, { name: 'notional', type: 'string' }, { name: 'desk', type: 'string' }, { name: 'trade_date', type: 'date' }, { name: 'qty', type: 'number' }]);
      return build('drishti-column-map', 'ColumnMap', Object.assign({ targets: targets, columns: columns }, typed(values, ['label', 'unique', 'autoMatch', 'disabled'])), new Map([[targets, 'targets'], [columns, 'columns']]));
    }
  }));

  demos.push(inputDemo({
    id: 'file-drop', title: 'File drop', about: 'drishti_file-drop.js', keys: ['drishti_file-drop.js'], types: ['FileDropOptions'],
    summary: 'A file to send: dropped or chosen, its type said and checked, then its name, a progress bar and Cancel; send() streams it, nothing held in memory.',
    values: { label: 'Drop a data file here' },
    examples: [{ title: 'JSON Lines and archives', values: {} }],
    build: function (values) { return build('drishti-file-drop', 'FileDrop', Object.assign({ accept: ['.jsonl', '.gz', '.zip', '.tar', '.tar.gz'] }, typed(values, ['label']))); }
  }));

  demos.push(inputDemo({
    id: 'form', title: 'Form', about: 'drishti_form.js', types: ['FormOptions'],
    summary: 'A form from a schema: validation in words, conditional fields, arrays, dates by a calendar, the server\'s checks, a four-eyes submit to a second person.',
    values: { submitLabel: 'Propose', layout: 'columns' },
    examples: [{ title: 'Amend a trade (four eyes)', values: {} }, { title: 'Read-only', values: { readOnly: true } }],
    build: function (values, ctx) {
      const schema = ctx.memo('schema', () => ({ type: 'object', title: 'Amend a trade', required: ['book', 'side', 'notional', 'tradeDate'], order: ['book', 'side', 'product', 'notional', 'currency', 'tradeDate', 'strike', 'comment'],
        properties: { book: { type: 'string', title: 'Book code', pattern: '[A-Z]{2}-\\d{3}', patternMessage: 'a book code such as RT-123' },
          side: { type: 'string', enum: ['BUY', 'SELL'], enumLabels: ['Buy', 'Sell'] }, product: { type: 'string', enum: ['SWAP', 'OPTION', 'BOND'], enumLabels: ['Swap', 'Option', 'Bond'] },
          notional: { type: 'number', minimum: 1000, maximum: 5e9, description: 'Write 25m, 1,250,000 or 300k' }, currency: { type: 'string', enum: CCYS.slice(0, 6), default: 'USD' },
          tradeDate: { type: 'date', title: 'Trade date', options: { calendar: 'US', businessOnly: true, asOf: '2026-11-06' } },
          strike: { type: 'number', minimum: 0, when: { field: 'product', equals: 'OPTION' } }, comment: { type: 'string', format: 'textarea', maxLength: 200 } } }));
      const fourEyes = ctx.memo('foureyes', () => ({ approvers: ['M. Chen', 'J. Smith'].map((n) => ({ value: n, label: n })), submit: (p) => { ctx.log('proposal', p); return later({ id: 'P-501', status: 'proposed' }, 40); } }));
      const value = ctx.memo('form-value', () => ({ book: 'RT-101', side: 'BUY', product: 'SWAP', notional: 25000000, currency: 'USD', tradeDate: '2026-11-02' }));
      return build('drishti-form', 'Form', Object.assign({ schema: schema, value: value, fourEyes: fourEyes }, typed(values, ['submitLabel', 'readOnly', 'layout', 'locale'])), new Map([[schema, 'schema'], [fourEyes, 'fourEyes'], [value, 'value']]));
    }
  }));

  demos.push(inputDemo({
    id: 'filter-bar', title: 'Filter bar', about: 'drishti_filter-bar.js', types: ['FilterBarOptions'],
    summary: 'Filters as chips (sets, numbers, text, dates with presets) and a quick search; its filter model goes out on a bus, and a grid follows it.',
    values: { label: 'Filters', asOf: '2026-11-06', calendar: 'US' },
    examples: [{ title: 'A grid following the bar', values: {} }],
    build: function (values, ctx) {
      const fields = ctx.memo('fbar-fields', () => [{ id: 'DESK', label: 'Desk', type: 'set', options: Object.keys(DESKS) }, { id: 'CCY', label: 'Currency', type: 'set', options: CCYS.slice(0, 6) },
        { id: 'MTM', label: 'MTM', type: 'number' }, { id: 'BOOK', label: 'Book', type: 'text' }]);
      const bus = ctx.memo('fbar-bus', () => ctx.E.kernel.createBus());
      return build('drishti-filter-bar', 'FilterBar', Object.assign({ fields: fields, bus: bus }, typed(values, ['quick', 'asOf', 'calendar', 'label', 'channel'])), new Map([[fields, 'fields'], [bus, 'bus']]));
    },
    mount: function (host, values, ctx) {
      const b = this.build(values, ctx), m = mountInput(host, b);
      const g = host.ownerDocument.createElement('drishti-grid');
      g.setAttribute('density', 'compact');
      host.appendChild(g);
      g.options = { columns: ctx.data.COLUMNS, rows: ctx.memo('trades:231', () => ctx.data.trades(231)), getRowId: ctx.getRowId, title: 'Trades, following the filters', checkboxes: false };
      const off = g.grid.followFilters ? g.grid.followFilters(b.options.bus) : null;
      const destroy = m.destroy;
      m.destroy = () => { if (typeof off === 'function') { off(); } g.grid.destroy(); g.remove(); destroy(); };
      return m;
    },
    code: function (values, ctx) { const c = ctx.code.elementCode(this.build(values, ctx)); c.js += '\n\ngrid.followFilters(bus);   // a drishti-grid on the same bus follows the bar'; return c; }
  }));

  demos.push(inputDemo({
    id: 'code-editor', title: 'Code editor', about: 'drishti_code-editor.js', types: ['CodeEditorOptions'],
    summary: 'The vendored CodeMirror with Rachana, YAML, JSON and Python modes, completion from the function catalogue (Ctrl+Space), lint in words, read-only. A JSON editor given a JSON Schema completes the property names valid at the cursor (and enum values after a colon) and lints type, required, enum and additionalProperties. A host\'s own language is added with registerMode.',
    values: { mode: 'rachana', height: 140, label: 'Limit rule' },
    examples: [{ title: 'A Rachana rule with lint', values: {} }, { title: 'YAML, read-only', values: { mode: 'yaml', readOnly: true } }, { title: 'JSON with a schema: completion and lint', values: { mode: 'json' } }],
    build: function (values, ctx) {
      const catalogue = ctx.memo('code-cat', () => [{ name: 'sum', signature: 'sum(measure)', description: 'adds the members' }, { name: 'var', signature: 'var(confidence, horizon)', description: 'value at risk, not additive' },
        { name: 'es', signature: 'es(confidence, horizon)' }, { name: 'round', signature: 'round(x, digits)' }, { name: 'if', signature: 'if(test, then, else)' }]);
      const lint = ctx.memo('code-lint', () => (text) => later(text.split('\n').map((line, i) => { let depth = 0; for (const ch of line) { if (ch === '(') { depth++; } if (ch === ')') { depth--; } } return depth ? { line: i + 1, severity: 'error', message: depth > 0 ? 'a "(" is not closed' : 'a ")" has no "("' } : null; }).filter(Boolean), 5));
      const schema = ctx.memo('code-json-schema', () => ({ type: 'object', required: ['name'], additionalProperties: false, properties: { name: { type: 'string', description: 'What the limit is called' }, mode: { enum: ['hard', 'soft'], description: 'Whether a breach blocks' }, amount: { type: 'number', description: 'The limit, in the currency' }, currency: { type: 'string' } } }));
      const json = values.mode === 'json';
      const value = json ? '{\n  "mode": "strict",\n  "amount": "big",\n  "extra": 1\n}' : values.mode === 'yaml' ? 'kind: view\ntitle: Desk risk\npanels:\n  - grid: $positions\n' : values.mode === 'python' ? 'def var(pnl, q=0.99):\n    return -sorted(pnl)[int(len(pnl) * (1 - q))]\n' : 'if(var(99, 1d) > 1.5m, "breach", "ok")\nround(sum(NOTIONAL) / 1e6, 2)';
      return build('drishti-code', 'CodeEditor', Object.assign({ value: value, catalogue: catalogue }, json ? { jsonSchema: schema } : { lint: lint }, typed(values, ['mode', 'readOnly', 'lineNumbers', 'height', 'lintDelay', 'label'])), json ? new Map([[schema, 'jsonSchema']]) : new Map([[catalogue, 'catalogue'], [lint, 'lint']]));
    }
  }));

  demos.push(inputDemo({
    id: 'code-diff', title: 'Code diff', about: 'drishti_code-editor.js', types: [],
    summary: 'Two versions side by side, lines added and removed marked, the counts in words (a Sutra\'s published and draft versions).',
    values: {}, examples: [{ title: 'Published against draft', values: {} }],
    build: () => build('drishti-code-diff', 'CodeDiff', { mode: 'yaml', labels: ['Published', 'Draft'], original: 'kind: view\ntitle: Desk risk\npanels:\n  - grid: $positions\n  - chart: $pnl\n',
      value: 'kind: view\ntitle: Desk risk and limits\npanels:\n  - grid: $positions\n  - chart: $pnl\n  - grid: $limits\n' })
  }));

  /* ---------------- drishti-data ---------------- */
  function dataDemo(spec) { return Object.assign({ library: 'drishti-data-core', kind: 'function', ag: false, keys: [], events: [], sutra: () => null }, spec); }

  demos.push(dataDemo({
    id: 'data-source', title: 'Data sources', about: 'drishti_sources.js', types: [],
    summary: 'One data-source contract the grid and the chart share: rows in memory, REST pages, server-side rows, Arrow and live; here a memory source paged into a grid as a server would.',
    extra: [{ name: 'delay', control: { kind: 'select', values: ['30', '300'] }, desc: 'The source\'s answer time (ms), as a server\'s.' }],
    values: { delay: '30' }, examples: [{ title: '20,000 rows from a memory source', values: {} }],
    mount: function (host, values, ctx) {
      const D = ctx.E.data_core, rows = ctx.memo('trades:20000', () => ctx.data.trades(20000));
      const src = D.memorySource(rows, { delay: +values.delay });
      const g = host.ownerDocument.createElement('drishti-grid');
      host.appendChild(g);
      g.options = { columns: ctx.data.COLUMNS, datasource: src, getRowId: ctx.getRowId, title: 'Trades (memorySource)', blockSize: 100 };
      return { target: g, element: g, ready: Promise.resolve(), destroy: () => { g.grid.destroy(); g.remove(); } };
    },
    code: (values) => ({ js: "import { memorySource } from '/elements/drishti-data-core/src/drishti_index.js';\nimport { Grid } from '/elements/drishti-grid-view/src/drishti_index.js';\n\nconst datasource = memorySource(rows, { delay: " + values.delay + " });   // or restSource(url), serverSideSource(url), arrowSource(url)\nnew Grid(document.getElementById('grid'), { columns, datasource, getRowId, blockSize: 100 });" })
  }));

  demos.push(dataDemo({
    id: 'frames', title: 'Frames (Arrow and JSON)', about: 'drishti_arrow.js', types: [],
    summary: 'A frame: typed columns (numbers as Float64Array), rows as views over them, from Arrow (Flight over HTTP where offered) or JSON; toGrid() gives a grid its columns and rows.',
    values: {}, examples: [{ title: 'A JSON answer as a frame and a grid', values: {} }],
    mount: function (host, values, ctx) {
      const D = ctx.E.data_core, doc = host.ownerDocument;
      const json = { columns: ['ID', 'DESK', 'MTM', 'TRADE_DATE'], rows: ctx.data.trades(40).map((r, i) => [r.ID, r.DESK, r.MTM, '2026-10-' + String(1 + (i % 28)).padStart(2, '0')]) };
      const fr = D.fromJson(json), gg = fr.toGrid({ id: 'ID', formats: { MTM: 'amount0' } });
      const note = ctx.h(doc, 'p', { cls: 'gx-note', text: fr.length + ' rows, ' + fr.names.length + ' columns: ' + fr.fields().map((f) => f.name + ' ' + f.type).join(', ') });
      host.appendChild(note);
      const g = doc.createElement('drishti-grid');
      host.appendChild(g);
      g.options = { columns: gg.columns, rows: gg.rows, getRowId: gg.getRowId, title: 'From a frame', checkboxes: false };
      return { target: g, element: g, ready: Promise.resolve(), destroy: () => { g.grid.destroy(); g.remove(); note.remove(); } };
    },
    code: () => ({ js: "import { ArrowClient, fromJson } from '/elements/drishti-data-core/src/drishti_index.js';\n\nconst frame = await new ArrowClient({}).read({ url: '/api/v1/rows.arrow' });   // or fromJson(answer)\nconst { columns, rows, getRowId } = frame.toGrid({ id: 'ID' });" })
  }));

  demos.push({
    id: 'guarded-action', library: 'drishti-inputs-forms', kind: 'function', title: 'Guarded action', about: 'drishti_guarded-action.js', types: ['GuardedActionOptions', 'PreviewItem'],
    events: [], keys: [], ag: false, sutra: () => null,
    summary: 'The careful way to change something that matters: a dialog shows what will happen and what each change blocks, takes the fields the action needs, asks for a reason, can ask for a typed word, expires, and hands the host one answer with the hash it gave. The host owns the words and the hook that applies it.',
    extra: [{ name: 'reason', control: { kind: 'select', values: ['required', 'optional', 'none'] }, desc: 'Whether a reason is asked.' },
      { name: 'typed', control: { kind: 'switch' }, desc: 'Ask the person to type APPLY before the main action.' },
      { name: 'expires', control: { kind: 'select', values: ['never', '5 minutes', 'already'] }, desc: 'When the preview stops being good.' },
      { name: 'secondary', control: { kind: 'switch' }, desc: 'A second named action (Reject).' }],
    values: { reason: 'required', typed: false, expires: 'never', secondary: true },
    examples: [{ title: 'A reason, then apply', values: {} }, { title: 'Typed word', values: { typed: true } }, { title: 'An expired preview', values: { expires: 'already' } }],
    mount: function (host, values, ctx) {
      const doc = host.ownerDocument, out = doc.createElement('p');
      const open = ctx.E.inputs_core.button(doc, { label: 'Review 2 changes…', onClick: () => {
        const at = values.expires === '5 minutes' ? Date.now() + 300000 : values.expires === 'already' ? Date.now() - 1000 : undefined;
        ctx.E.inputs_forms.guardedAction({
          title: 'Switch off 2 engines', intro: 'Each stops running everywhere at the next minute.',
          preview: [{ id: 'cva', text: 'Switch off the CVA engine', blocks: ['the nightly CVA run', 'the credit dashboard'], tone: 'warn' }, { id: 'esg', text: 'Switch off the ESG engine' }],
          form: { type: 'object', properties: { notify: { type: 'boolean', title: 'Tell the desk heads', default: true } } },
          reason: values.reason, typedConfirm: values.typed ? 'APPLY' : undefined, expiresAt: at, hash: 'sha256:9f2c…',
          actions: [{ id: 'apply', label: 'Apply' }].concat(values.secondary ? [{ id: 'reject', label: 'Reject', tone: 'bad' }] : []),
          run: (a) => { ctx.log('run', JSON.stringify({ action: a.action, reason: a.reason, hash: a.hash, values: a.values })); }
        }).then((r) => { out.textContent = r.ok ? 'Answered: ' + r.action + (r.reason ? ' (' + r.reason + ')' : '') : 'Walked away: ' + r.why; });
      } });
      host.append(open, out);
      return { target: host, element: open, ready: Promise.resolve(), destroy: () => { open.remove(); out.remove(); } };
    },
    code: () => ({ js: "const answer = await Drishti.elements.inputs_forms.guardedAction({\n  title: 'Switch off 2 engines',\n  preview: [{ id: 'cva', text: 'Switch off the CVA engine', blocks: ['the nightly CVA run'] }],\n  form: { type: 'object', properties: { notify: { type: 'boolean', title: 'Tell the desk heads' } } },\n  reason: 'required', typedConfirm: 'APPLY', expiresAt: preview.expiresAt, hash: preview.hash,\n  actions: [{ id: 'apply', label: 'Apply' }, { id: 'reject', label: 'Reject', tone: 'bad' }],\n  run: (a) => api.post('/switches', { ...a.values, reason: a.reason, hash: a.hash })   // the hash goes back unchanged\n});\nif (!answer.ok) { /* answer.why: 'cancelled' or 'expired' */ }", element: '<!-- any host element; the dialog is placed in the body -->' })
  });

  /** A synthetic change request: a limit raised on a desk, with the figure and the date to check. */
  function limitRequest(values) {
    const day = 86400000, at = values.deadline === 'passed' ? Date.now() - 3600000 : values.deadline === 'in 5 minutes' ? Date.now() + 300000 : undefined;
    return {
      subject: 'Raise the limit of the Rates desk', hash: 'sha256:9f2c61d0a47be83c5a1f0d2e7b94c6a83e51d7f0b2a4c96e8d13f57a0c2b9e44', deadline: at,
      payload: { desk: 'Rates', limit: { amount: 5000000, currency: 'USD' }, effective: '2026-12-02', owner: 'A. Rao', review: { cadence: 'monthly', next: '2027-01-02' }, note: 'Seasonal increase' },
      schema: { type: 'object', properties: { desk: { type: 'string', title: 'Desk' }, limit: { type: 'object', title: 'Limit', properties: { amount: { type: 'money', title: 'Amount' }, currency: { type: 'string', title: 'Currency' } } },
        effective: { type: 'string', title: 'Effective' }, owner: { type: 'string', title: 'Owner' }, note: { type: 'string', title: 'Note' } } },
      risky: ['limit.amount', 'effective', 'limit.hedge'],
      context: [{ label: 'Current limit', text: '3,500,000 USD' }, { label: 'Used today', text: '82%', tone: 'warn' }],
      approvals: [{ who: 'M. Chen', at: Date.now() - day, state: 'approved', reason: 'within appetite' }, { who: 'J. Smith', at: Date.now() - day / 2, state: 'void', reason: 'the amount changed' }]
    };
  }

  demos.push({
    id: 'approval', library: 'drishti-inputs-core', kind: 'function', title: 'Approval panel', about: 'drishti_approval.js', types: ['ApprovalOptions', 'ApprovalRequest', 'ApprovalEntry'], events: ['APPROVAL_EVENTS'], keys: [], ag: false, sutra: () => null,
    summary: 'The page a person reads before deciding on a proposed change: the fields to check first (marked by the word, not only the colour), the whole request as a read-only tree, the hash in full with a Copy button, the earlier approvals (a void one struck through and said), a reason, and the decisions. The hash sent back is the hash shown. An edit is a form; the host re-hashes it, earlier approvals read void on screen, and another person must approve. A change under the person is caught (a stale answer asks for a reload). A part of drishti-inputs, loaded when a page draws it.',
    extra: [{ name: 'reason', control: { kind: 'select', values: ['required', 'optional', 'none'] }, desc: 'Whether a reason is asked.' },
      { name: 'deadline', control: { kind: 'select', values: ['none', 'in 5 minutes', 'passed'] }, desc: 'When the request stops being open.' },
      { name: 'stale', control: { kind: 'switch' }, desc: 'The host answers "this request changed" to the decision.' }],
    values: { reason: 'optional', deadline: 'none', stale: false },
    examples: [{ title: 'Optional reason', values: {} }, { title: 'A reason is required', values: { reason: 'required' } }, { title: 'Past its deadline', values: { deadline: 'passed' } }, { title: 'The request changed under the person', values: { stale: true } }],
    mount: function (host, values, ctx) {
      const doc = host.ownerDocument, el = doc.createElement('div');
      host.appendChild(el);
      let panel = null;
      const ready = ctx.E.kernel.load('drishti-inputs-approval').then((AP) => {
        panel = new AP.ApprovalPanel(el, { request: limitRequest(values), reason: values.reason, keys: true,
          decide: (d) => { ctx.log('decide', JSON.stringify({ decision: d.decision, hash: d.hash.slice(0, 14) + '…', reason: d.reason, amended: !!d.amended })); return values.stale ? Promise.reject(Object.assign(new Error('changed'), { stale: true })) : Promise.resolve(); },
          check: (amended) => Promise.resolve({ hash: 'sha256:' + Array.from(JSON.stringify(amended)).reduce((a, c) => (a * 31 + c.charCodeAt(0)) >>> 0, 7).toString(16).padStart(8, '0') + '7d1e0c93b5a2468f' }) });
        return panel;
      });
      return { target: el, element: el, ready: ready.then(() => {}), destroy: () => { if (panel) { panel.destroy(); } el.remove(); } };
    },
    code: () => ({ js: "const AP = await Drishti.elements.kernel.load('drishti-inputs-approval');\nconst panel = new AP.ApprovalPanel(host, {\n  request: { subject, payload, schema, hash, risky: ['limit.amount'], approvals },\n  decide: ({ decision, hash, reason, amended }) => api.post('/decisions', { decision, hash, reason, amended }),   // the hash goes back unchanged\n  check: (amended) => api.post('/rehash', amended)                                                              // the server re-hashes an amendment\n});\npanel.on('decided', (d) => next());", element: '<!-- any host element; the panel fills it -->' })
  });
}(typeof window !== 'undefined' ? window : globalThis));
