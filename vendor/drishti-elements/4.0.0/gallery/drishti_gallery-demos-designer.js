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
/* The gallery's demos of drishti-designer, the designer kit: a small report designer assembled from the kit alone (the shell in each of
   its three layouts, the palette, the grid canvas, the inspector, the outline and the YAML pane kept in step both ways), and a flow
   canvas (a screen's two columns of panels). The figures and names are invented. */
(function (root) {
  'use strict';
  const NS = (root.Drishti = root.Drishti || {});
  const GAL = (NS.gallery = NS.gallery || {});
  const demos = (GAL.demos = GAL.demos || []);

  const TYPES = [{ id: 'bar', label: 'Bar chart', category: 'Charts', size: [6, 4] }, { id: 'line', label: 'Line chart', category: 'Charts', size: [6, 4] },
    { id: 'card', label: 'Card', category: 'Numbers', size: [3, 2] }, { id: 'table', label: 'Table', category: 'Tables', size: [6, 5] }];
  const SCHEMA = { type: 'object', title: 'Visual', properties: { title: { type: 'string', title: 'Title', maxLength: 40 }, type: { type: 'string', title: 'Type', enum: ['bar', 'line', 'card', 'table'] } }, required: ['title'] };
  const START = [{ id: 'v1', x: 0, y: 0, w: 3, h: 2, data: { type: 'card', title: 'Notional' } }, { id: 'v2', x: 3, y: 0, w: 6, h: 4, data: { type: 'bar', title: 'By desk' } },
    { id: 'v3', x: 0, y: 4, w: 12, h: 4, data: { type: 'table', title: 'Trades' } }];

  /** A report designer from the kit alone, in a layout. */
  function designer(host, values, ctx) {
    const K = ctx.E.designer, doc = host.ownerDocument, h = (t, p, c) => ctx.h(doc, t, p, c);
    const box = h('div', { cls: 'gx-designer' });
    host.appendChild(box);
    const shell = new K.DesignerShell(box, { crumbs: ['Gallery', 'Reports'], title: 'Desk summary', rail: [{ id: 'palette', label: 'Palette' }, { id: 'outline', label: 'Outline' }],
      inspector: true, layout: values.layout || 'studio', actions: K.SHELL_ACTIONS });
    const sel = new K.Selection(), hub = new K.DragHub(), model = new K.LayoutModel({ cols: 12, maxH: 16 });
    const canvasEl = h('div', { attrs: { 'aria-label': 'Report page' } });
    shell.visual.appendChild(canvasEl);
    const label = (it) => it.data.title;
    const canvas = new K.LayoutCanvas(canvasEl, { model, selection: sel, hub, rowPx: 30, gap: 8, handle: '.dd-item-head', label,
      updateItem: (it, el) => { el.querySelector('.dd-item-head').textContent = label(it); el.querySelector('.dd-item-body').textContent = it.data.type + ' · ' + it.w + '×' + it.h; } });
    const palette = new K.Palette(shell.rail('palette'), { entries: TYPES, hub, label: 'Visual types' });
    const outline = new K.Outline(shell.rail('outline'), { selection: sel, label: 'The report' });
    const inspector = new K.Inspector(shell.inspector, { schemaFor: (ids) => (ids.length ? SCHEMA : null), valuesFor: (ids) => K.commonValues(ids.map((id) => model.get(id).data)).values });
    inspector.follow(sel);
    const yaml = new K.YamlPane(shell.yamlBody, { selection: sel, height: 200, label: 'The report as YAML',
      pathOf: (id) => { const i = model.ids().indexOf(id); return i < 0 ? null : 'visuals[' + i + ']'; }, idAt: (p) => { const m = /^visuals\[(\d+)\]$/.exec(p); return m ? model.ids()[+m[1]] : null; } });
    const doc0 = () => ({ title: 'Desk summary', visuals: model.list().map((i) => Object.assign({ id: i.id }, i.data, { at: { x: i.x, y: i.y, w: i.w, h: i.h } })) });
    model.on('change', () => {
      outline.setNodes(model.list().map((i) => ({ id: i.id, label: label(i), detail: i.data.type })));
      yaml.setModel(doc0());
      inspector.refresh();
      shell.setStatus({ status: 'draft', version: 3, origin: 'item', dirty: model.stack.dirty() });
      shell.setStatusBar(model.ids().length + ' visuals');
    });
    yaml.on('model', (m) => { const v = (m.model || {}).visuals; if (Array.isArray(v)) { model.commit('Edit the YAML', (list) => { list.splice(0, list.length, ...v.filter((x) => x && x.at).map((x) => ({ id: x.id, x: x.at.x, y: x.at.y, w: x.at.w, h: x.at.h, data: { type: x.type, title: x.title } }))); return []; }); } });
    inspector.on('change', (c) => model.commit('Set ' + c.path, (list) => { list.filter((i) => c.ids.indexOf(i.id) >= 0).forEach((i) => { i.data[c.path] = c.value; }); return c.ids; }));
    let n = 3;
    const add = (type, cell) => { const t = TYPES.find((x) => x.id === type), id = 'v' + (++n); model.add({ id, x: cell ? cell.x : 0, y: cell ? cell.y : undefined, w: t.size[0], h: t.size[1], data: { type, title: t.label } }); sel.set(id); ctx.log('add', { id, type }); };
    palette.on('add', (a) => add(a.entry.id));
    canvas.on('drop', (d) => { if (d.payload.palette) { add(d.payload.palette, d.cell); } });
    shell.on('action', (a) => { ctx.log('action', a); if (a.id === 'save') { model.stack.markSaved(); model.events.emit('change', {}); } shell.say(a.id + ': the host does it (a server call).'); });
    shell.on('layout', (l) => ctx.log('layout', l));
    shell.setOpen(true);
    model.load(START);
    return { target: box, element: box, ready: yaml.editor.ready || Promise.resolve(), destroy: () => { canvas.destroy(); yaml.destroy(); outline.destroy(); box.remove(); } };
  }

  demos.push({
    id: 'designer-kit', library: 'drishti-designer', kind: 'function', ag: false, keys: [], events: [], sutra: () => null,
    title: 'A designer from the kit', about: 'drishti_shell.js', types: ['ShellOptions', 'LayoutCanvasOptions', 'YamlPaneOptions'],
    summary: 'The designer shell (Visual, YAML or both; versions, Validate, Preview, History, Impact, Propose for review) in its three layouts, with the palette, the layout canvas, the inspector, the outline and the YAML pane kept in step both ways.',
    extra: [{ name: 'layout', control: { kind: 'select', values: ['studio', 'side-by-side', 'terminal'] }, desc: 'The shell\'s layout (A, B or C), remembered per person by the host.' }],
    values: { layout: 'studio' },
    examples: [{ title: 'Studio (the default)', values: { layout: 'studio' } }, { title: 'Side by side ', values: { layout: 'side-by-side' } }, { title: 'Terminal ', values: { layout: 'terminal' } }],
    mount: designer,
    code: (values) => ({ js: "import { DesignerShell, LayoutModel, LayoutCanvas, Selection, Palette, Inspector, Outline, YamlPane } from '/elements/drishti-designer/src/drishti_index.js';\n\n" +
      "const shell = new DesignerShell(el, { layout: '" + ((values && values.layout) || 'studio') + "', rail: [{ id: 'palette', label: 'Palette' }, { id: 'outline', label: 'Outline' }], inspector: true });\n" +
      "const model = new LayoutModel({ cols: 12 }), selection = new Selection();\n" +
      "new LayoutCanvas(shell.visual, { model, selection });\nnew YamlPane(shell.yamlBody, { selection });" })
  });

  demos.push({
    id: 'flow-canvas', library: 'drishti-designer', kind: 'function', ag: false, keys: [], events: [], sutra: () => null,
    title: 'A flow canvas', about: 'drishti_layout-flow.js', types: ['LayoutOptions'],
    summary: 'A screen laid out in two columns: panels in order with a span in columns; drag one by its heading to a place in either column, Alt+arrows move it, Shift+arrows size it, Ctrl+Z takes it back.',
    values: {}, examples: [{ title: 'Main and side columns', values: {} }],
    mount: function (host, values, ctx) {
      const K = ctx.E.designer, doc = host.ownerDocument, h = (t, p, c) => ctx.h(doc, t, p, c);
      const areas = { main: h('div', { cls: 'gx-flow-area', attrs: { 'data-area': 'main' } }), right: h('div', { cls: 'gx-flow-area', attrs: { 'data-area': 'right' } }) };
      const box = h('div', { cls: 'gx-flow', attrs: { 'aria-label': 'A screen' } }, [areas.main, areas.right]);
      host.appendChild(box);
      const model = new K.LayoutModel({ mode: 'flow', areas: ['main', 'right'] }), sel = new K.Selection();
      const canvas = new K.LayoutCanvas(box, { model, selection: sel, keys: 'select', handle: '.gx-flow-h', label: (i) => i.label });
      const draw = () => {
        const map = {};
        areas.main.textContent = ''; areas.right.textContent = '';
        model.list().forEach((i) => { const p = h('section', { cls: 'gx-flow-panel gx-span-' + (i.span || 12) }, [h('div', { cls: 'gx-flow-h', text: '⠿ ' + i.label }), h('span', { cls: 'gx-note', text: (i.span || 12) + '/12' })]); areas[i.area].appendChild(p); map[i.id] = p; });
        canvas.adopt(map, areas);
      };
      model.on('change', draw);
      canvas.on('drop', (d) => { if (d.payload.item && d.target) { model.moveTo(d.payload.item, d.target.id ? { area: d.target.area, [d.target.rel]: d.target.id } : { area: d.target.area }); ctx.log('moved', d.target); } });
      model.load([{ id: 'p1', label: 'Positions', area: 'main' }, { id: 'p2', label: 'By day', area: 'main', span: 6 }, { id: 'p3', label: 'Limits', area: 'main', span: 6 }, { id: 's1', label: 'Key figures', area: 'right' }]);
      return { target: box, element: box, ready: Promise.resolve(), destroy: () => { canvas.destroy(); box.remove(); } };
    },
    code: () => ({ js: "import { LayoutModel, LayoutCanvas, Selection } from '/elements/drishti-designer/src/drishti_index.js';\n\nconst model = new LayoutModel({ mode: 'flow', areas: ['main', 'right'] });\nconst canvas = new LayoutCanvas(screen, { model, selection: new Selection(), keys: 'select' });\ncanvas.adopt(panelsById, { main, right });" })
  });
  const KINDS = {
    role: { label: 'Role', ports: [{ id: 'in', dir: 'in', type: 'message', label: 'In' }, { id: 'out', dir: 'out', type: 'message', label: 'Out' }, { id: 'log', dir: 'out', type: 'log', label: 'Log' }] },
    board: { label: 'Board', ports: [{ id: 'in', dir: 'in', type: 'message', label: 'In' }, { id: 'notes', dir: 'in', type: 'any', label: 'Notes' }] },
    topic: { label: 'Topic', ports: [{ id: 'in', dir: 'in', type: 'log', label: 'Log in' }, { id: 'out', dir: 'out', type: 'message', label: 'Out' }] }
  };
  const FORMATION = { nodes: [{ id: 'planner', kind: 'role', label: 'Planner', at: { x: 24, y: 48 } }, { id: 'writer', kind: 'role', label: 'Writer', at: { x: 288, y: 24 } },
    { id: 'reviewer', kind: 'role', label: 'Reviewer', at: { x: 288, y: 216 } }, { id: 'board', kind: 'board', label: 'Review board', at: { x: 576, y: 96 } }, { id: 'audit', kind: 'topic', label: 'Audit', at: { x: 24, y: 264 } }],
    edges: [{ id: 'e1', from: 'planner.out', to: 'writer.in' }, { id: 'e2', from: 'writer.out', to: 'board.in' }, { id: 'e3', from: 'planner.log', to: 'audit.in' }] };

  /** the host's lint, keyed by id: a role nobody receives from, a board nothing reaches */
  function lint(g) {
    const m = {}, into = (id) => g.edges.some((e) => e.to.slice(0, e.to.lastIndexOf('.')) === id);
    g.nodes.forEach((n) => {
      if (n.kind === 'board' && !into(n.id)) { m[n.id] = { level: 'error', text: n.label + ' receives nothing.' }; }
      else if (n.kind === 'role' && n.id !== 'planner' && !into(n.id)) { m[n.id] = { level: 'warning', text: n.label + ' is never given work.' }; }
    });
    return m;
  }

  /** a formation: nodes with typed ports and messages as directed edges, on the designer's own stack, selection and drag hub */
  function graphCanvas(host, values, ctx) {
    const K = ctx.E.designer, G = ctx.E.designer_graph, doc = host.ownerDocument, h = (t, p, c) => ctx.h(doc, t, p, c);
    const box = h('div', { cls: 'gx-designer' });
    host.appendChild(box);
    const shell = new K.DesignerShell(box, { crumbs: ['Gallery', 'Formations'], title: 'Review formation', rail: [{ id: 'palette', label: 'Palette' }, { id: 'outline', label: 'Outline' }],
      inspector: true, layout: values.layout || 'studio', actions: K.SHELL_ACTIONS });
    const sel = new K.Selection(), hub = new K.DragHub(), stack = new K.CommandStack();
    const g = new G.GraphDoc({ kinds: KINDS, stack });
    const canvasEl = h('div', { attrs: { 'aria-label': 'Formation' } });
    shell.visual.appendChild(canvasEl);
    const canvas = new G.GraphCanvas(canvasEl, { doc: g, selection: sel, hub, label: 'Formation canvas' });
    const palette = new K.Palette(shell.rail('palette'), { entries: Object.keys(KINDS).map((k) => ({ id: k, label: KINDS[k].label, category: 'Nodes', detail: KINDS[k].ports.length + ' ports' })), hub, label: 'Node kinds' });
    palette.on('add', (a) => canvas.addAt(a.entry.id));
    const outline = new K.Outline(shell.rail('outline'), { selection: sel, label: 'The formation' });
    const inspector = new K.Inspector(shell.inspector, { schemaFor: (ids) => (ids.length === 1 && g.node(ids[0]) ? { type: 'object', title: 'Node', properties: { label: { type: 'string', title: 'Label', maxLength: 40 } } } : null),
      valuesFor: (ids) => ({ label: (g.node(ids[0]) || {}).label }) });
    inspector.follow(sel);
    inspector.on('change', (c) => { if (c.path === 'label') { g.rename(c.ids[0], c.value); } });
    const yaml = new K.YamlPane(shell.yamlBody, { selection: sel, height: 200, label: 'The formation as YAML',
      pathOf: (id) => { const i = g.nodes.findIndex((n) => n.id === id), j = g.edges.findIndex((e) => e.id === id); return i >= 0 ? 'nodes[' + i + ']' : j >= 0 ? 'edges[' + j + ']' : null; },
      idAt: (p) => { const m = /^(nodes|edges)\[(\d+)\]$/.exec(p); return m ? ((m[1] === 'nodes' ? g.nodes : g.edges)[+m[2]] || {}).id || null : null; } });
    g.on('change', () => {
      outline.setNodes(g.outline()); yaml.setModel(g.toDocument()); inspector.refresh();
      g.setMarkers(lint(g));
      shell.setStatus({ status: 'draft', version: 1, origin: 'item', dirty: stack.dirty() });
      shell.setStatusBar(plural(g.nodes.length, 'node') + ', ' + plural(g.edges.length, 'connection'));
    });
    g.on('ops', (e) => ctx.log('ops', { how: e.how, label: e.label, ops: e.ops }));
    yaml.on('model', (m) => { const d = m.model || {}; if (Array.isArray(d.nodes) && JSON.stringify(d) !== JSON.stringify(g.toDocument())) { g.load({ nodes: d.nodes.filter((n) => n && n.id && KINDS[n.kind]), edges: Array.isArray(d.edges) ? d.edges.filter((e) => e && e.from && e.to) : [] }); } });
    canvas.on('open', () => { const i = shell.inspector.querySelector('input, select, textarea'); if (i) { i.focus(); } });
    shell.on('action', (a) => { ctx.log('action', a); if (a.id === 'save') { stack.markSaved(); g.events.emit('change', { how: 'saved' }); } shell.say(a.id + ': the host does it (a server call).'); });
    shell.setOpen(true);
    g.load(FORMATION);
    return { target: box, element: box, ready: yaml.editor.ready || Promise.resolve(), destroy: () => { canvas.destroy(); yaml.destroy(); outline.destroy(); box.remove(); } };
  }
  const plural = (n, w) => n + ' ' + w + (n === 1 ? '' : 's');

  demos.push({
    id: 'designer-graph', library: 'drishti-designer-graph', kind: 'function', ag: false, keys: [], events: [], sutra: () => null,
    title: 'A formation on the graph canvas', about: 'drishti_graph-canvas.js', types: ['GraphCanvas', 'GraphDoc', 'NodeKind'],
    summary: 'Roles, a board and a topic as nodes with typed ports; messages as directed edges. Drag a node by its head, drag from a port to another port, drag an end of the selected connection, drag a kind from the palette. By keyboard: arrows pick the next node, C connects (source port, target node, target port), E walks a node\'s connections, R and Shift+R move an end, Alt+arrows move, Ctrl+Shift+arrows align, L arranges, Delete deletes, Ctrl+Z and Ctrl+Y undo and redo. A host lint marks nodes and connections by id. Every change tells the host the operation (see the log).',
    extra: [{ name: 'layout', control: { kind: 'select', values: ['studio', 'side-by-side', 'terminal'] }, desc: 'The shell\'s layout.' }],
    values: { layout: 'studio' }, examples: [{ title: 'Studio', values: { layout: 'studio' } }],
    mount: graphCanvas,
    code: () => ({ js: "import { CommandStack, Selection, DragHub } from '/elements/drishti-designer/src/drishti_index.js';\nimport { GraphDoc, GraphCanvas } from '/elements/drishti-designer-graph/src/drishti_graph-entry.js';\n\n" +
      "const kinds = { role: { label: 'Role', ports: [{ id: 'in', dir: 'in', type: 'message', label: 'In' }, { id: 'out', dir: 'out', type: 'message', label: 'Out' }] } };\n" +
      "const doc = new GraphDoc({ kinds, stack: new CommandStack() });\ndoc.on('ops', (e) => patchTheText(e.ops));   // setKey, insertItem, removeItem ... for the yaml-write primitives\n" +
      "new GraphCanvas(el, { doc, selection: new Selection(), hub: new DragHub() });" })
  });
}(typeof window !== 'undefined' ? window : globalThis));
