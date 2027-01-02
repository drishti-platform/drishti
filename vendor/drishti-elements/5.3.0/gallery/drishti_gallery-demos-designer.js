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

  GAL.dataset('formation-kinds', { as: 'nodeKinds', words: 'the kinds of node with their typed ports (your kinds)', make: () => KINDS });
  GAL.dataset('formation', { words: 'roles, a board and a topic with their messages, synthetic (your graph)', make: () => FORMATION });
  GAL.dataset('formation-lint', { as: 'formationLint', words: 'your check of a graph: marks by node id', make: () => lint });

  demos.push({ id: 'flow-canvas', library: 'drishti-designer', keys: [], events: [], title: 'A flow canvas', about: 'drishti_layout-flow.js', types: ['LayoutOptions'],
    summary: 'A screen laid out in two columns: drag a panel by its heading to either column, Alt and arrows move it, Shift and arrows size it, Ctrl+Z takes it back.',
    examples: [{ id: 'flow-columns', title: 'Main and side columns', words: 'mode: "flow" with named areas.', height: 420, component: 'drishti-designer#LayoutCanvas',
      create: function (host) {
        const K = Drishti.elements.designer;
        const box = host.appendChild(document.createElement('div'));
        box.style.display = 'flex';
        box.style.gap = '12px';
        const areas = {};
        ['main', 'right'].forEach((name, i) => {
          areas[name] = box.appendChild(document.createElement('div'));
          areas[name].setAttribute('data-area', name);
          areas[name].style.flex = i ? '1' : '2';
        });
        const model = new K.LayoutModel({ mode: 'flow', areas: ['main', 'right'] });
        const selection = new K.Selection();
        const canvas = new K.LayoutCanvas(box, { model, selection, keys: 'select', handle: '.flow-head', label: (i) => i.label });
        const draw = () => {
          const map = {};
          areas.main.textContent = '';
          areas.right.textContent = '';
          model.list().forEach((item) => {
            const panel = areas[item.area].appendChild(document.createElement('section'));
            panel.appendChild(document.createElement('div')).className = 'flow-head';
            panel.firstChild.textContent = item.label + ' (' + (item.span || 12) + '/12)';
            map[item.id] = panel;
          });
          canvas.adopt(map, areas);
        };
        model.on('change', draw);
        canvas.on('drop', (d) => { if (d.payload.item && d.target) { model.moveTo(d.payload.item, d.target.id ? { area: d.target.area, [d.target.rel]: d.target.id } : { area: d.target.area }); } });
        model.load([{ id: 'p1', label: 'Positions', area: 'main' }, { id: 'p2', label: 'By day', area: 'main', span: 6 }, { id: 'p3', label: 'Limits', area: 'main', span: 6 }, { id: 's1', label: 'Key figures', area: 'right' }]);
        return { destroy: () => { canvas.destroy(); box.remove(); } };
      } }] });

  demos.push({ id: 'designer-graph', library: 'drishti-designer-graph', keys: [], events: [], title: 'A formation on the graph canvas', about: 'drishti_graph-canvas.js', types: ['GraphCanvas', 'GraphDoc', 'NodeKind'],
    summary: 'Nodes with typed ports and messages as directed edges. Drag a node by its head, or from a port to another port. By keyboard: arrows pick a node, C connects, L arranges, Delete deletes, Ctrl+Z undoes. Your lint marks nodes by id, and every change tells you the operation.',
    examples: [{ id: 'designer-formation', title: 'A review formation', words: 'Every change emits ops you can turn into your own document.', height: 480, data: ['formation-kinds', 'formation', 'formation-lint'], component: 'drishti-designer-graph#GraphCanvas',
      create: function (host, data) {
        const E = Drishti.elements;
        const box = host.appendChild(document.createElement('div'));
        box.style.height = '440px';
        let canvas = null;
        let gone = false;
        const ready = E.kernel.load(['drishti-designer', 'drishti-designer-graph']).then(() => {
          if (gone) { return; }
          const stack = new E.designer.CommandStack();
          const doc = new E.designer_graph.GraphDoc({ kinds: data.nodeKinds, stack });
          canvas = new E.designer_graph.GraphCanvas(box, { doc, selection: new E.designer.Selection(), hub: new E.designer.DragHub(), label: 'Formation canvas' });
          doc.on('change', () => { doc.setMarkers(data.formationLint(doc.toDocument())); });
          doc.on('ops', (e) => console.log(e.label, e.ops));
          doc.load(data.formation);
        });
        return { ready, destroy: () => { gone = true; if (canvas) { canvas.destroy(); } box.remove(); } };
      } }] });
}(typeof window !== 'undefined' ? window : globalThis));
