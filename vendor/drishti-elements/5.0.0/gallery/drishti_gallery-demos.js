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
/* The gallery's demos of drishti-core and drishti-grid (the chart's and the maps' are in drishti_gallery-demos-chart.js).
   A demo names its library, the typedefs its options panel is made from (the JSDoc, through the catalogue), the frozen event lists it
   listens to, the modules whose opening words give its description and its keys, and its examples. An element demo's build(values) is
   the object the gallery mounts AND prints in the code tabs (the snippet is the example's source, not a copy); a function demo draws
   its own small page with drishti-core. Drishti.gallery.demos is the list, in the order of the gallery's left pane. */
(function (root) {
  'use strict';
  const NS = (root.Drishti = root.Drishti || {});
  const GAL = (NS.gallery = NS.gallery || {});
  const demos = (GAL.demos = GAL.demos || []);

  demos.push({
    id: 'grid',
    library: 'drishti-grid-view',
    title: 'Grid',
    summary: 'Rows, sorting, filtering, pinning, ranges with the status bar, Explain, export and the full keyboard; three layouts and three densities of one component.',
    about: 'drishti_grid-view.js',
    keys: ['drishti_keyboard.js'],
    types: ['GridViewOptions', 'GridOptions'],
    events: ['GRID_EVENTS', 'VIEW_EVENTS'],
    functionKeys: true,
    examples: [
      {
        id: 'grid',
        title: 'Trades, wells layout',
        words: 'Rows, sorting, filtering, pinning, ranges with the status bar, Explain, export and the full keyboard; three layouts and three densities of one component.',
        element: {
          tag: 'drishti-grid',
          attrs: { layout: 'wells', density: 'compact' },
          props: {
            options: {
              columns: { $data: 'trade-columns' },
              rows: { $data: 'trades' },
              getRowId: { $data: 'row-id' },
              explain: { $data: 'trades-explain' },
              download: { $data: 'download' },
              title: 'Trades',
              subtitle: 'synthetic · as of 2026-11-06'
            }
          }
        },
        sutra: 'panels:\n  - id: trades\n    kind: table\n    title: Trades\n    rows: $.TRADES\n    columns:\n      - { label: Trade, bind: "@.ID", link: true }\n      - { label: Desk, bind: "@.DESK" }\n      - { label: Book, bind: "@.BOOK" }\n      - { label: MTM, bind: "@.MTM", fmt: compact, total: true }\n      - { label: VaR 99% 1d, bind: "@.VAR", fmt: compact }   # not additive: never totalled'
      },
      {
        id: 'grid-the-terminal-layout-var-screens',
        title: 'The terminal layout (VaR screens)',
        words: 'layout: \'terminal\' with the terminal density: the arrangement used on VaR screens.',
        element: {
          tag: 'drishti-grid',
          attrs: { layout: 'terminal', density: 'terminal' },
          props: {
            options: {
              columns: { $data: 'trade-columns' },
              rows: { $data: 'trades' },
              getRowId: { $data: 'row-id' },
              explain: { $data: 'trades-explain' },
              download: { $data: 'download' },
              title: 'Trades',
              subtitle: 'synthetic · as of 2026-11-06'
            }
          }
        },
        sutra: 'panels:\n  - id: trades\n    kind: table\n    title: Trades\n    rows: $.TRADES\n    columns:\n      - { label: Trade, bind: "@.ID", link: true }\n      - { label: Desk, bind: "@.DESK" }\n      - { label: Book, bind: "@.BOOK" }\n      - { label: MTM, bind: "@.MTM", fmt: compact, total: true }\n      - { label: VaR 99% 1d, bind: "@.VAR", fmt: compact }   # not additive: never totalled'
      },
      {
        id: 'grid-the-side-panel',
        title: 'The side panel',
        words: 'layout: \'panel\' puts the grouping, pivot and column tools in a panel at the side of the grid.',
        element: {
          tag: 'drishti-grid',
          attrs: { layout: 'panel', density: 'comfortable' },
          props: {
            options: {
              columns: { $data: 'trade-columns' },
              rows: { $data: 'trades' },
              getRowId: { $data: 'row-id' },
              explain: { $data: 'trades-explain' },
              download: { $data: 'download' },
              title: 'Trades',
              subtitle: 'synthetic · as of 2026-11-06'
            }
          }
        },
        sutra: 'panels:\n  - id: trades\n    kind: table\n    title: Trades\n    rows: $.TRADES\n    columns:\n      - { label: Trade, bind: "@.ID", link: true }\n      - { label: Desk, bind: "@.DESK" }\n      - { label: Book, bind: "@.BOOK" }\n      - { label: MTM, bind: "@.MTM", fmt: compact, total: true }\n      - { label: VaR 99% 1d, bind: "@.VAR", fmt: compact }   # not additive: never totalled'
      }
    ]
  });

  demos.push({
    id: 'row-models',
    library: 'drishti-grid-view',
    title: 'Row models',
    summary: 'The rows of one grid held by a row model picked by name (the option rowModel; the registered models are listed by rowModelNames()): "client" keeps them in the page, "server" asks a datasource a block at a time. The grid draws the same either way.',
    about: 'drishti_row-model.js',
    keys: ['drishti_keyboard.js'],
    types: ['GridViewOptions', 'GridOptions'],
    events: ['GRID_EVENTS', 'VIEW_EVENTS'],
    functionKeys: true,
    examples: [
      {
        id: 'row-models',
        title: 'Rows in the page',
        words: 'The rows of one grid held by a row model picked by name (the option rowModel; the registered models are listed by rowModelNames()): "client" keeps them in the page, "server" asks a datasource a block at a time. The grid draws the same either way.',
        element: {
          tag: 'drishti-grid',
          attrs: { layout: 'terminal', density: 'compact' },
          props: {
            options: {
              columns: { $data: 'trade-columns' },
              rows: { $data: 'trades-2000' },
              getRowId: { $data: 'row-id' },
              explain: { $data: 'trades-explain' },
              download: { $data: 'download' },
              title: 'Trades',
              rowModel: 'client'
            }
          }
        }
      },
      {
        id: 'row-models-rows-asked-of-a-datasource',
        title: 'Rows asked of a datasource in blocks',
        words: 'rowModel: \'server\' asks the datasource for the blocks in view, so only those rows are held.',
        element: {
          tag: 'drishti-grid',
          attrs: { layout: 'terminal', density: 'compact' },
          props: {
            options: {
              columns: { $data: 'trade-columns' },
              datasource: { $data: 'trades-source' },
              getRowId: { $data: 'row-id' },
              explain: { $data: 'trades-explain' },
              download: { $data: 'download' },
              title: 'Trades',
              rowModel: 'server'
            }
          }
        }
      }
    ]
  });

  demos.push({
    id: 'pivot',
    library: 'drishti-grid-view',
    title: 'Pivot',
    summary: 'The grid as a pivot: wells, member and value filters, top N, collapsible column groups, pinned totals; VaR and ES totals asked of the server (◆), never summed.',
    about: 'drishti_grid-view.js',
    keys: ['drishti_keyboard.js'],
    types: ['GridViewOptions', 'GridOptions'],
    events: ['GRID_EVENTS', 'VIEW_EVENTS'],
    functionKeys: true,
    examples: [
      {
        id: 'pivot',
        title: 'Wells (the default)',
        words: 'The grid as a pivot: wells, member and value filters, top N, collapsible column groups, pinned totals; VaR and ES totals asked of the server (◆), never summed.',
        element: {
          tag: 'drishti-grid',
          attrs: { layout: 'wells', density: 'compact' },
          props: {
            options: {
              columns: { $data: 'trade-columns' },
              rows: { $data: 'trades' },
              getRowId: { $data: 'row-id' },
              explain: { $data: 'trades-explain' },
              download: { $data: 'download' },
              title: 'Desk P&L and risk by region',
              pivot: {
                rows: ['DESK', 'BOOK'],
                columns: ['REGION', 'CCY'],
                values: [{ colId: 'MTM', agg: 'sum' }, { colId: 'VAR', agg: 'sum' }],
                filters: [{ colId: 'TRADER', filter: null }]
              },
              serverPivot: { $data: 'trades-pivot-server' },
              conditionalFormats: [{ measure: 'VaR 99% 1d', type: 'colourScale' }, { measure: 'MTM', type: 'dataBar' }]
            }
          }
        },
        sutra: 'panels:\n  - id: risk\n    kind: pivot\n    title: Desk P&L and risk\n    rows: $.TRADES\n    by: [DESK, BOOK]\n    across: REGION\n    value: MTM\n    agg: sum\n    fmt: compact\n    expand: 1\n# A Sutra pivot draws drishti-grid; its non-additive measures (VaR, ES) are the server\'s.'
      },
      {
        id: 'pivot-terminal-as-var-screens-open',
        title: 'Terminal, as VaR screens open',
        words: 'The pivot opens in the terminal layout with desk and book down the side and region and currency across.',
        element: {
          tag: 'drishti-grid',
          attrs: { layout: 'terminal', density: 'terminal' },
          props: {
            options: {
              columns: { $data: 'trade-columns' },
              rows: { $data: 'trades' },
              getRowId: { $data: 'row-id' },
              explain: { $data: 'trades-explain' },
              download: { $data: 'download' },
              title: 'Desk P&L and risk by region',
              pivot: {
                rows: ['DESK', 'BOOK'],
                columns: ['REGION', 'CCY'],
                values: [{ colId: 'MTM', agg: 'sum' }, { colId: 'VAR', agg: 'sum' }],
                filters: [{ colId: 'TRADER', filter: null }]
              },
              serverPivot: { $data: 'trades-pivot-server' },
              conditionalFormats: [{ measure: 'VaR 99% 1d', type: 'colourScale' }, { measure: 'MTM', type: 'dataBar' }]
            }
          }
        },
        sutra: 'panels:\n  - id: risk\n    kind: pivot\n    title: Desk P&L and risk\n    rows: $.TRADES\n    by: [DESK, BOOK]\n    across: REGION\n    value: MTM\n    agg: sum\n    fmt: compact\n    expand: 1\n# A Sutra pivot draws drishti-grid; its non-additive measures (VaR, ES) are the server\'s.'
      },
      {
        id: 'pivot-side-panel-desk-region',
        title: 'Side panel, desk × region',
        words: 'Desks against regions, with the pivot\'s wells in the side panel.',
        element: {
          tag: 'drishti-grid',
          attrs: { layout: 'panel', density: 'compact' },
          props: {
            options: {
              columns: { $data: 'trade-columns' },
              rows: { $data: 'trades' },
              getRowId: { $data: 'row-id' },
              explain: { $data: 'trades-explain' },
              download: { $data: 'download' },
              title: 'Desk P&L and risk by region',
              pivot: {
                rows: ['DESK'],
                columns: ['REGION'],
                values: [{ colId: 'MTM', agg: 'sum' }, { colId: 'VAR', agg: 'sum' }, { colId: 'ES', agg: 'sum' }],
                filters: []
              },
              serverPivot: { $data: 'trades-pivot-server' },
              conditionalFormats: [{ measure: 'VaR 99% 1d', type: 'colourScale' }, { measure: 'MTM', type: 'dataBar' }]
            }
          }
        },
        sutra: 'panels:\n  - id: risk\n    kind: pivot\n    title: Desk P&L and risk\n    rows: $.TRADES\n    by: [DESK]\n    across: REGION\n    value: MTM\n    agg: sum\n    fmt: compact\n    expand: 1\n# A Sutra pivot draws drishti-grid; its non-additive measures (VaR, ES) are the server\'s.'
      }
    ]
  });


  demos.push({
    id: 'server-rows',
    library: 'drishti-grid-view',
    title: 'Server-side rows',
    summary: 'Rows asked a block at a time with sort, filter and groups (a datasource), virtual scrolling, loading placeholders, refresh and purge.',
    about: 'drishti_grid-view.js',
    keys: ['drishti_keyboard.js'],
    types: ['GridViewOptions', 'GridOptions'],
    events: ['GRID_EVENTS', 'VIEW_EVENTS'],
    functionKeys: true,
    examples: [
      {
        id: 'server-rows',
        title: '100,000 rows, a block at a time',
        words: 'Rows asked a block at a time with sort, filter and groups (a datasource), virtual scrolling, loading placeholders, refresh and purge.',
        element: {
          tag: 'drishti-grid',
          attrs: { layout: 'wells', density: 'compact' },
          props: {
            options: {
              columns: { $data: 'trade-columns' },
              datasource: { $data: 'trades-100000-source' },
              getRowId: { $data: 'row-id' },
              explain: { $data: 'trades-explain' },
              download: { $data: 'download' },
              title: 'Every trade (server-side)',
              blockSize: 100
            }
          }
        }
      },
      {
        id: 'server-rows-a-slow-server-the-placeholders',
        title: 'A slow server: the placeholders',
        words: 'The server answers after 800 ms: rows not yet here are drawn as placeholders while you scroll.',
        element: {
          tag: 'drishti-grid',
          attrs: { layout: 'wells', density: 'compact' },
          props: {
            options: {
              columns: { $data: 'trade-columns' },
              datasource: { $data: 'trades-20000-slow-source' },
              getRowId: { $data: 'row-id' },
              explain: { $data: 'trades-explain' },
              download: { $data: 'download' },
              title: 'Every trade (server-side)',
              blockSize: 100
            }
          }
        }
      }
    ]
  });

  GAL.dataset('server-tree-has-children', { as: 'hasChildren', words: 'a stand-in for your own hasChildren', make: (G) => (r) => r.treeGroup });
  GAL.dataset('server-tree-get-tree-key', { as: 'getTreeKey', words: 'a stand-in for your own getTreeKey', make: (G) => (r) => r.treeKey });
  demos.push({
    id: 'server-tree',
    library: 'drishti-grid-view',
    title: 'Server-side tree data',
    summary: 'A tree the server answers a level at a time: a node\'s children asked when it opens (groupKeys its path), reopened from the cache, every open level asked again on a sort.',
    about: 'drishti_grid-view.js',
    keys: ['drishti_keyboard.js'],
    types: ['GridViewOptions', 'GridOptions'],
    events: ['GRID_EVENTS', 'VIEW_EVENTS'],
    functionKeys: true,
    examples: [
      {
        id: 'server-tree',
        title: 'Bank, desks, books and trades',
        words: 'A tree the server answers a level at a time: a node\'s children asked when it opens (groupKeys its path), reopened from the cache, every open level asked again on a sort.',
        element: {
          tag: 'drishti-grid',
          attrs: { layout: 'wells', density: 'compact' },
          props: {
            options: {
              columns: { $data: 'trade-columns' },
              datasource: { $data: 'trades-tree-source' },
              getRowId: (r, i, keys) => keys.concat([r.treeKey]).join('/'),
              explain: { $data: 'trades-explain' },
              download: { $data: 'download' },
              title: 'Bank › desk › book › trade (server-side tree)',
              blockSize: 100,
              treeData: true,
              openLevels: 1,
              hasChildren: { $data: 'server-tree-has-children' },
              getTreeKey: { $data: 'server-tree-get-tree-key' }
            }
          }
        }
      },
      {
        id: 'server-tree-a-slow-server-each-level',
        title: 'A slow server: each level\'s placeholders',
        words: 'Each level is asked when its parent opens; placeholders stand in until the slow server answers.',
        element: {
          tag: 'drishti-grid',
          attrs: { layout: 'wells', density: 'compact' },
          props: {
            options: {
              columns: { $data: 'trade-columns' },
              datasource: { $data: 'trades-tree-slow-source' },
              getRowId: (r, i, keys) => keys.concat([r.treeKey]).join('/'),
              explain: { $data: 'trades-explain' },
              download: { $data: 'download' },
              title: 'Bank › desk › book › trade (server-side tree)',
              blockSize: 100,
              treeData: true,
              openLevels: 1,
              hasChildren: { $data: 'server-tree-has-children' },
              getTreeKey: { $data: 'server-tree-get-tree-key' }
            }
          }
        }
      }
    ]
  });


  demos.push({
    id: 'editing',
    library: 'drishti-grid-view',
    title: 'Editing',
    summary: 'Editable columns: a value set by row id becomes a transaction and a cellValueChanged event; server-side and computed columns are never editable.',
    about: 'drishti_grid-view.js',
    keys: ['drishti_keyboard.js'],
    types: ['GridViewOptions', 'GridOptions'],
    events: ['GRID_EVENTS', 'VIEW_EVENTS'],
    functionKeys: true,
    examples: [
      {
        id: 'editing',
        title: 'Trader and MTM editable',
        words: 'Editable columns: a value set by row id becomes a transaction and a cellValueChanged event; server-side and computed columns are never editable.',
        element: {
          tag: 'drishti-grid',
          attrs: { layout: 'wells', density: 'compact' },
          props: {
            options: {
              columns: { $data: 'trade-columns-editable' },
              rows: { $data: 'trades' },
              getRowId: { $data: 'row-id' },
              explain: { $data: 'trades-explain' },
              download: { $data: 'download' },
              title: 'Editable trades'
            }
          }
        },
        after: function (el) {
          // a button that writes into the focused editable cell: the value becomes a transaction and a cellValueChanged event
          const set = Drishti.elements.inputs_core.button(document, { label: 'Set the focused cell to 1,250,000', action: 'set', onClick: function () {
            const grid = el.grid, focus = grid.model.navigator.focus;
            if (!focus) { console.log('Click an editable cell (Trader or MTM) first.'); return; }
            const column = grid.model.shownColumns()[focus.col];
            grid.model.setCellValue(focus.row, focus.col, column && column.type === 'number' ? 1250000 : 'A. Rao');
          } });
          el.before(set);
        }
      }
    ]
  });










  const trades = ['trades', 'trade-columns', 'row-id'];

  demos.push({ id: 'layouts', library: 'drishti-grid-view', title: 'Layouts × densities', about: 'drishti_grid-view.js', types: [],
    summary: 'The three layouts (wells, panel, terminal) in the three densities (comfortable, compact, terminal): nine grids of one component.',
    examples: [{ id: 'layouts-matrix', title: 'Nine grids of one pivot', words: 'layout and density are options (and attributes of the element).', height: 1200, data: trades, component: 'drishti-grid-view#Grid',
      create: function (host, data) {
        const made = [];
        ['wells', 'panel', 'terminal'].forEach(function (layout) {
          ['comfortable', 'compact', 'terminal'].forEach(function (density) {
            const title = document.createElement('h3');
            title.textContent = layout + ' · ' + density;
            const box = document.createElement('div');
            box.style.height = '300px';
            host.appendChild(title);
            host.appendChild(box);
            made.push(new Drishti.elements.grid_view.Grid(box, { rows: data.trades, columns: data.columns, getRowId: data.getRowId, layout: layout, density: density,
              pivot: { rows: ['DESK'], columns: ['REGION'], values: [{ colId: 'MTM', agg: 'sum' }] } }));
          });
        });
        return { destroy: function () { made.forEach(function (g) { g.destroy(); }); host.textContent = ''; } };
      } }] });

  demos.push({ id: 'live', library: 'drishti-grid-view', title: 'Live updates', about: 'drishti_grid-view.js', types: [], events: ['GRID_EVENTS', 'VIEW_EVENTS'],
    summary: 'Changes by row id from a feed (a manual feed here: server-sent events and WebSocket feeds take the same messages), batched, with the up and down flash.',
    examples: [{ id: 'live-feed', title: 'A feed that ticks the MTM', words: 'connectLive takes any feed; push a transaction and the changed cells flash.', height: 440,
      element: { tag: 'drishti-grid', attrs: { layout: 'wells', density: 'compact' },
        props: { options: { rows: { $data: 'trades' }, columns: { $data: 'trade-columns' }, getRowId: { $data: 'row-id' }, title: 'Live MTM', live: { flashMs: 1200, asyncWaitMs: 50 } } } },
      after: function (el, data) {
        // a feed: a server-sent-events or WebSocket feed in a real page; a manual one here, pushed by Tick (one change) or Stream (one every 500 ms)
        const feed = Drishti.elements.grid_live.manualFeed();
        el.grid.connectLive(feed);
        let turn = 0, timer = 0;
        const tick = function () {
          if (!el.isConnected) { clearInterval(timer); return; }   // the grid left the page: the stream stops
          const at = (turn++ * 7) % 40, row = Object.assign({}, data.trades[at], { MTM: Math.round(data.trades[at].MTM + (turn % 2 ? 250000 : -180000)) });
          data.trades[at] = row;
          feed.push({ type: 'transaction', update: [row] });
        };
        const B = Drishti.elements.inputs_core;
        const stream = B.button(document, { label: 'Stream', action: 'stream', pressed: false, toggle: true, onClick: function () {
          clearInterval(timer);
          if (stream.getAttribute('aria-pressed') === 'true') { timer = setInterval(tick, 500); }
        } });
        el.before(B.button(document, { label: 'Tick', action: 'tick', onClick: tick }), stream);
      } }] });

  demos.push({ id: 'export', library: 'drishti-grid-view', title: 'Export (CSV, Excel)', about: 'drishti_grid-view.js', types: [],
    summary: 'CSV and a real .xlsx (values, outline levels, number formats) written in the browser by the grid\'s own writer: no dependency.',
    examples: [{ id: 'export-pivot', title: 'Export a pivot', words: 'runAction does what the Export menu does; the download option says where a file goes.', height: 440, data: trades,
      element: { tag: 'drishti-grid', props: { options: { rows: { $data: 'trades' }, columns: { $data: 'trade-columns' }, getRowId: { $data: 'row-id' }, title: 'Export', download: { $data: 'download' },
        pivot: { rows: ['DESK'], columns: ['REGION'], values: [{ colId: 'MTM', agg: 'sum' }] } } } },
      after: function (el) {
        const button = Drishti.elements.inputs_core.button(document, { label: 'Export to Excel', action: 'export-xlsx', onClick: function () { el.grid.runAction('export-xlsx'); } });
        el.parentNode.insertBefore(button, el);
      } }] });

  const format = (id, title, words, call) => ({ id: id, title: title, words: words, height: 220, component: 'drishti-values#formatNumber',
    options: { call: call }, create: function (host, data, options) {
      const values = Drishti.elements.values;
      const out = document.createElement('ul');
      [1234567.891, -30205543.218, 0.0125].forEach(function (v) {
        const li = document.createElement('li');
        const text = options.call === 'money' ? values.formatCurrency(v, 'USD') : options.call === 'compact' ? values.formatCompact(v) : values.formatNumber(v, { decimals: 2 });
        li.textContent = v + ' shows as ' + text;
        out.appendChild(li);
      });
      host.appendChild(out);
      return { destroy: function () { out.remove(); } };
    } });
  demos.push({ id: 'formats', library: 'drishti-values', title: 'Formats', about: 'drishti_format.js', types: ['NumberOptions'],
    summary: 'Numbers, money and compact figures by the server\'s rules: half up on the decimal value, the true minus sign, the named formats of formats.yaml.',
    examples: [format('format-number', 'Two decimals', 'formatNumber takes decimals, grouping, sign and more.', 'number'),
      format('format-compact', 'Compact (1.2m)', 'For tiles and chart labels.', 'compact'),
      format('format-money', 'Money', 'formatCurrency knows each currency\'s decimals.', 'money')] });

  demos.push({ id: 'theme', library: 'drishti-kernel', title: 'Theme tokens', about: 'drishti_theme.js', types: [],
    summary: 'The theme as CSS custom properties: the themes, the switch and WCAG contrast arithmetic on text tokens.',
    examples: [{ id: 'theme-contrast', title: 'The tokens in force, with contrast', words: 'tokens() reads the active theme; contrastRatio checks a colour against the background.', height: 420, component: 'drishti-kernel#tokens',
      create: function (host) {
        const theme = Drishti.elements.kernel;
        const tokens = theme.tokens(theme.currentTheme(document));
        const table = document.createElement('table');
        ['--d-ink', '--d-accent', '--d-bad'].forEach(function (name) {
          if (!tokens[name]) { return; }
          const row = table.insertRow();
          row.insertCell().textContent = name;
          row.insertCell().textContent = tokens[name];
          row.insertCell().textContent = theme.contrastRatio(tokens[name], tokens['--d-bg']).toFixed(2) + ' : 1';
        });
        host.appendChild(table);
        return { destroy: function () { table.remove(); } };
      } }] });

  demos.push({ id: 'events', library: 'drishti-kernel', title: 'Event bus', about: 'drishti_events.js', types: [],
    summary: 'A small event bus: on, once, off, emit; the grid, the chart and linked selection talk through it.',
    examples: [{ id: 'bus-emit', title: 'Emit and listen', words: 'once is heard a single time.', height: 220, component: 'drishti-kernel#createBus',
      create: function (host) {
        const bus = Drishti.elements.kernel.createBus();
        const out = document.createElement('ol');
        bus.on('trade.booked', function (p) { const li = document.createElement('li'); li.textContent = 'booked ' + p.id; out.appendChild(li); });
        bus.once('limit.breached', function (p) { const li = document.createElement('li'); li.textContent = 'breached ' + p.desk; out.appendChild(li); });
        bus.emit('trade.booked', { id: 'T1' });
        bus.emit('limit.breached', { desk: 'Rates' });
        bus.emit('limit.breached', { desk: 'FX' });
        bus.emit('trade.booked', { id: 'T2' });
        host.appendChild(out);
        return { destroy: function () { bus.clear(); out.remove(); } };
      } }] });

  demos.push({ id: 'tour', library: 'drishti-app', title: 'Tour', about: 'drishti_tour.js', types: ['TourOptions'],
    summary: 'A page walked in steps: the parts marked for a step are shown, with Back and Next and the step in words.',
    examples: [{ id: 'tour-three', title: 'Three steps', words: 'Mark parts with data-tour-say and data-tour-steps and give the controls data-tour.', height: 260, component: 'drishti-app#Tour',
      create: function (host) {
        const box = document.createElement('div');
        [['data-tour-say', '1', 'First, the desks and their limits.'], ['data-tour-say', '2', 'Then the desk that breached.'], ['data-tour-say', '3', 'Finally, what we do about it.'],
          ['data-tour-steps', '1 2', 'Card A: shown at steps 1 and 2'], ['data-tour-steps', '2 3', 'Card B: shown at steps 2 and 3']].forEach(function (part) {
          const p = document.createElement('p');
          p.setAttribute(part[0], part[1]);
          p.textContent = part[2];
          box.appendChild(p);
        });
        const at = document.createElement('span');
        at.setAttribute('data-tour', 'at');
        box.appendChild(Drishti.elements.inputs_core.button(document, { label: '← Back', data: { tour: 'back' } }));
        box.appendChild(at);
        box.appendChild(Drishti.elements.inputs_core.button(document, { label: 'Next →', data: { tour: 'next' } }));
        host.appendChild(box);
        const tour = new Drishti.elements.app.Tour(box, { onStep: function (n) { console.log('step', n); } });
        return { destroy: function () { tour.destroy(); box.remove(); } };
      } }] });

  demos.push({ id: 'overlays', library: 'drishti-kernel', title: 'Dialogs, drawers and toasts', about: 'drishti_overlay.js', types: ['ToastOptions'],
    summary: 'A modal dialog that gives focus back, a drawer that keeps Tab inside and closes on Escape, and toasts in one shared tray.',
    examples: [{ id: 'overlay-toast-dialog', title: 'A toast and a dialog', words: 'openDialog moves focus in and gives it back on close.', height: 300, component: 'drishti-kernel#toast',
      create: function (host) {
        const overlay = Drishti.elements.kernel;
        const dialog = document.createElement('dialog');
        dialog.setAttribute('aria-label', 'Confirm');
        const text = document.createElement('p');
        text.textContent = 'Save the view?';
        dialog.appendChild(text);
        dialog.appendChild(Drishti.elements.inputs_core.button(document, { label: 'Close', onClick: function () { overlay.closeDialog(dialog, 'ok'); } }));
        const toast = Drishti.elements.inputs_core.button(document, { label: 'Toast', onClick: function () { overlay.toast({ text: 'Saved: the view is in your layouts', timeout: 4000 }); } });
        const open = Drishti.elements.inputs_core.button(document, { label: 'Dialog', onClick: function () { overlay.openDialog(dialog); } });
        host.appendChild(toast);
        host.appendChild(open);
        host.appendChild(dialog);
        return { destroy: function () { overlay.closeDialog(dialog); toast.remove(); open.remove(); dialog.remove(); } };
      } }] });

  demos.push({ id: 'explain', library: 'drishti-visual', title: 'Explain', about: 'drishti_explain.js', types: ['ExplainResult'],
    summary: 'How a figure was made, drawn the same for a grid cell, a chart mark and a map place: the scope, the steps, the parts, the worst scenarios and the trend. Your server supplies the figures.',
    examples: [{ id: 'explain-var', title: 'How a VaR was made', words: 'mode: card, drawer or split.', height: 620, component: 'drishti-visual#renderExplain',
      options: { mode: 'card', result: { title: 'VaR 99% 1d', value: '9.42m', scope: 'Rates · as of 2026-11-06 · 54 trades', partsTitle: 'Stand-alone by book',
        parts: [{ label: 'Govt Bonds', value: 5100000, text: '5.10m' }, { label: 'Swaps', value: 3900000, text: '3.90m' }, { label: 'Inflation', value: 1800000, text: '1.80m' }],
        steps: [{ label: 'Scenario P&L vectors added scenario by scenario', value: '' }, { label: 'VaR of the summed vector', value: '9.42m' }, { label: 'Sum of the parts (not used)', value: '10.80m' }, { label: 'Diversification', value: '−1.38m' }],
        scenarios: [{ label: '2024-03-03', value: '−15.1m' }, { label: '2024-06-05', value: '−14.4m' }], trend: [8.1, 8.4, 8.9, 9.6, 9.1, 9.42], limit: 12 } },
      create: function (host, data, options) {
        const box = document.createElement('div');
        host.appendChild(box);
        Drishti.elements.visual.renderExplain(box, { result: options.result }, options.mode, { prefix: 'dg', onClose: function () { console.log('close'); } });
        return { destroy: function () { box.remove(); } };
      } }] });

  if (GAL.dataset) {
    GAL.dataset('stand-in-fetch', { words: 'a stand-in for your server: leave fetch out in a real page', make: () => {
      let tries = 0;
      const json = (status, body) => new Response(JSON.stringify(body), { status: status, headers: { 'content-type': 'application/json' } });
      return (url) => {
        if (url.indexOf('ok') >= 0) { return Promise.resolve(json(200, { rows: [{ desk: 'Rates', var99: 9420000 }] })); }
        if (url.indexOf('problem') >= 0) { return Promise.resolve(json(404, { code: 'E-4040', title: 'No such desk', fix: 'Pick a desk from the list.' })); }
        tries += 1;
        return Promise.resolve(tries % 3 ? json(503, { title: 'Busy' }) : json(200, { rows: [] }));
      };
    } });
  }
  demos.push({ id: 'api-client', library: 'drishti-app', title: 'API client', about: 'drishti_api.js', types: ['ClientOptions'],
    summary: 'fetch with the person\'s token: problems in words with their code and fix, GET retries, a time limit, abort and the as-of header. A stand-in server answers here.',
    examples: [{ id: 'api-problems', title: 'Answers, problems and retries', words: 'Press each button; the third answers only on the third try.', height: 220, component: 'drishti-app#createClient', data: ['stand-in-fetch'],
      create: function (host, data) {
        const api = Drishti.elements.app.createClient({ fetch: data.standInFetch, retries: 2, retryDelay: 100 });
        const out = document.createElement('pre');
        const bar = document.createElement('div');
        [['GET ok', '/desks/ok'], ['GET problem', '/desks/problem'], ['GET flaky', '/desks/flaky']].forEach(function (b) {
          bar.appendChild(Drishti.elements.inputs_core.button(document, { label: b[0], onClick: function () {
            api.get(b[1]).then(function (r) { out.textContent = JSON.stringify(r); }, function (e) { out.textContent = e.message + (e.code ? ' [' + e.code + ']' : ''); });
          } }));
        });
        host.appendChild(bar);
        host.appendChild(out);
        return { destroy: function () { bar.remove(); out.remove(); } };
      } }] });

  demos.push({ id: 'a11y', library: 'drishti-kernel', title: 'Accessibility helpers', about: 'drishti_a11y.js', types: [],
    summary: 'A live region (announce), a roving tab index (one Tab stop, arrows inside) and a focus trap: what every component uses for its keyboard.',
    examples: [{ id: 'a11y-roving', title: 'One Tab stop for a row of choices', words: 'Tab into the row, then use the arrows, Home and End; the choice is announced.', height: 200, component: 'drishti-kernel#rovingTabindex',
      create: function (host) {
        const list = document.createElement('div');
        list.setAttribute('role', 'tablist');
        list.setAttribute('aria-label', 'Period');
        const tabs = ['Day', 'Week', 'Month', 'Year'].map(function (name) {
          const b = Drishti.elements.inputs_core.button(document, { label: name, role: 'tab', selected: false });
          list.appendChild(b);
          return b;
        });
        host.appendChild(list);
        const roving = Drishti.elements.kernel.rovingTabindex(list, { selector: '[role="tab"]', onMove: function (el) {
          tabs.forEach(function (t) { t.setAttribute('aria-selected', String(t === el)); });
          Drishti.elements.kernel.announce(el.textContent + ' selected');
        } });
        return { destroy: function () { roving.destroy(); list.remove(); } };
      } }] });

}(typeof window !== 'undefined' ? window : globalThis));
