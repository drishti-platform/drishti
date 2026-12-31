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
/* The gallery's demos of drishti-tree (every mode: the tree grid, the org chart, the sunburst and the icicle; the edit mode with its
   proposal; a lineage drawn as an org chart with a second parent). The hierarchies are
   synthetic and made here; a stand-in server answers the non-additive figures (never the children's sum) and Explain. The options
   panel is made from TreeOptions' JSDoc; the event log listens to TREE_EVENTS. */
(function (root) {
  'use strict';
  const NS = (root.Drishti = root.Drishti || {});
  const GAL = (NS.gallery = NS.gallery || {});
  const demos = (GAL.demos = GAL.demos || []);
  /** A deterministic company: four divisions, their departments and teams (headcount and cost add up; engagement and budget use do not). */
  function makeCompany() {
      let seed = 5;
      const rnd = () => { seed = (seed * 16807) % 2147483647; return seed / 2147483647; };
      const DIV = { ENG: ['Engineering', ['Platform', 'Apps', 'Data']], OPS: ['Operations', ['Support', 'Logistics']], SAL: ['Sales', ['Americas', 'EMEA', 'APAC']], FIN: ['Finance', ['Accounting', 'Planning']] };
      const rows = [{ id: 'CO', label: 'Company (synthetic)', kind: 'company' }], teams = {};
      Object.keys(DIV).forEach((d) => {
        rows.push({ id: d, parent: 'CO', label: DIV[d][0], kind: 'division' });
        DIV[d][1].forEach((dep, i) => {
          const id = d + '-' + (i + 1);
          rows.push({ id: id, parent: d, label: dep, kind: 'department' });
          for (let t = 1; t <= 3; t++) {
            const hc = 4 + Math.floor(rnd() * 26), budget = hc * (90 + rnd() * 60) * 1e3;
            const r = { id: id + '-T' + t, parent: id, label: dep + ' team ' + t, kind: 'team', headcount: hc, cost: Math.round(budget * (0.75 + rnd() * 0.4)), budget: Math.round(budget),
              engagement: Math.round((55 + rnd() * 40) * 10) / 10 };
            r.use = Math.round(r.cost / r.budget * 1000) / 1000;
            teams[r.id] = r;
            rows.push(r);
          }
        });
      });
      const kids = {};
      rows.forEach((r) => { if (r.parent) { (kids[r.parent] = kids[r.parent] || []).push(r.id); } });
      const sum = (id, f) => (teams[id] ? teams[id][f] : kids[id].reduce((a, k) => a + sum(k, f), 0));
      const eng = (id) => (teams[id] ? teams[id].engagement : Math.round(kids[id].reduce((a, k) => a + eng(k) * sum(k, 'headcount'), 0) / sum(id, 'headcount') * 10) / 10);
      const used = (id) => Math.round(sum(id, 'cost') / sum(id, 'budget') * 1000) / 1000;
      const said = (u) => (u > 1 ? 'over' : u >= 0.9 ? 'near' : 'within');            // the stand-in server's status; the tree only shows it
      const server = (reqs) => new Promise((resolve) => setTimeout(() => resolve(reqs.map((r) => ({ id: r.id, values: { engagement: eng(r.id), use: used(r.id), useStatus: said(used(r.id)) } }))), 20));
      const explain = (c) => ({ title: (c.measure || 'Node') + ' · ' + c.label, value: c.text, scope: c.path.join(' › '),
        steps: c.additive ? [{ label: 'Its teams added up', value: c.text }] : [{ label: 'Weighted by headcount, by the server', value: c.text }, { label: 'The children\'s figures', value: (kids[c.id] || []).length + ' parts' }],
        note: c.additive ? null : 'Not additive: the server computes it for the node; it is never the sum of the children.' });
      const measures = [{ field: 'headcount', label: 'Headcount', format: 'integer' }, { field: 'cost', label: 'Cost', format: 'money' },
        { field: 'engagement', label: 'Engagement', format: 'number', additive: false, childSum: false },
        { field: 'use', label: 'Budget use', format: 'percent', additive: false, bar: { max: 1, status: 'useStatus', tones: { within: 'good', near: 'warn', over: 'bad' } } }];
      return { rows: rows, measures: measures, server: server, explain: explain };
  }
  let made = null;
  const company = () => made || (made = makeCompany());


  GAL.dataset('company-rows', { as: 'rows', words: 'a company of four divisions, their departments and teams, synthetic (your rows, each naming its parent)', make: () => company().rows });
  GAL.dataset('company-measures', { as: 'measures', words: 'headcount and cost add up; engagement and budget use do not (your measures)', make: () => company().measures });
  GAL.dataset('company-server', { as: 'serverMeasures', words: 'a stand-in server for the figures that do not add up (your server\'s call)', make: () => company().server });
  GAL.dataset('company-explain', { as: 'treeExplain', words: 'a stand-in for your server\'s Explain of a figure', make: () => company().explain });

  const companyEx = (id, title, words, attrs, more, extra) => Object.assign({ id, title, words, height: 480, element: { tag: 'drishti-tree', attrs: Object.assign({ density: 'compact' }, attrs),
    props: { options: Object.assign({ data: { rows: { $data: 'company-rows' }, measures: { $data: 'company-measures' } }, serverMeasures: { $data: 'company-server' }, explain: { $data: 'company-explain' },
      download: { $data: 'download' }, title: 'Company', openDepth: 1 }, more) } } }, extra);
  const base = { library: 'drishti-tree-core', about: 'drishti_tree-view.js', keys: ['drishti_tree-io.js'], types: ['TreeOptions'], events: ['TREE_EVENTS'] };

  demos.push(Object.assign({ id: 'tree', title: 'Tree', summary: 'Hierarchies in four modes of one component: the tree grid, the org chart, the sunburst and the icicle. Search with breadcrumbs, measures that do not add up asked of the server and never summed, Explain, linked selection, export, keyboard.',
    examples: [companyEx('tree-as-grid', 'The tree grid', 'The default mode; the diamond marks a measure that is not summed.', { mode: 'grid' }),
      companyEx('tree-as-org', 'The org chart', 'The same data with mode="org".', { mode: 'org' }),
      companyEx('tree-terminal', 'Terminal density, everything open', 'openDepth -1 opens every level.', { mode: 'grid', density: 'terminal' }, { openDepth: -1 })] }, base));

  demos.push(Object.assign({ id: 'sunburst', title: 'Sunburst', summary: 'Size by an additive measure, colour by a non-additive one read per node. Click a part to select; zoom from the side panel.',
    examples: [companyEx('sunburst-headcount', 'Sized by headcount', 'mode="sunburst" draws rings, one per level.', { mode: 'sunburst' }, { openDepth: -1 }),
      companyEx('sunburst-cost', 'Sized by cost', 'sizeBy names the measure that sizes the parts.', { mode: 'sunburst' }, { openDepth: -1, sizeBy: 'cost' })] }, base));

  demos.push(Object.assign({ id: 'icicle', title: 'Icicle', summary: 'The same hierarchy as bands, one per level, sized by an additive measure.',
    examples: [companyEx('icicle-headcount', 'Sized by headcount', 'mode="icicle".', { mode: 'icicle' }, { openDepth: -1 }),
      companyEx('icicle-cost', 'Sized by cost', 'sizeBy: "cost".', { mode: 'icicle' }, { openDepth: -1, sizeBy: 'cost' })] }, base));

  demos.push(Object.assign({ id: 'tree-edit', title: 'Tree: propose a change', summary: 'Drag a node onto its new parent, or pick it from Move to. The moves collect into one proposal for another person to approve; nothing changes until your code applies it.',
    examples: [companyEx('tree-edit-org', 'Re-parent in the org chart', 'editable turns editing on; setEditing(true) starts it.', { mode: 'org' }, { editable: true, proposalNote: 'Approver: anyone in HR but the proposer' },
        { after: (el) => { el.tree.setEditing(true); } }),
      companyEx('tree-edit-grid', 'Re-parent in the tree grid', 'The same edit in grid mode.', { mode: 'grid' }, { editable: true, proposalNote: 'Approver: anyone in HR but the proposer' },
        { after: (el) => { el.tree.setEditing(true); } })] }, base));

  GAL.dataset('tree-lineage-rows', { as: 'treeLineageRows', words: 'the example data, rows, synthetic (your own)', make: (G) => ([
      { id: 'LAKE', label: 'Lake', kind: 'lake' },
      { id: 'S1', parent: 'LAKE', label: 'Orders feed', kind: 'source', rows: 120000 },
      { id: 'S2', parent: 'LAKE', label: 'Reference data', kind: 'source', rows: 40000 },
      { id: 'T1', parent: 'S1', label: 'orders', kind: 'table', rows: 118000 },
      { id: 'T2', parent: 'S2', label: 'customers', kind: 'table', rows: 38000, also: ['S1'] },
      { id: 'M1', parent: 'T1', label: 'Sales model', kind: 'model', rows: 9000 },
      { id: 'M2', parent: 'T2', label: 'Customer model', kind: 'model', rows: 2000 },
      { id: 'R1', parent: 'M1', label: 'Daily sales', kind: 'report', rows: 300 },
      { id: 'R2', parent: 'M2', label: 'Churn report', kind: 'report', rows: 120 }
    ]) });
  demos.push({
    id: 'tree-lineage',
    library: 'drishti-tree-core',
    title: 'Tree: a lineage',
    summary: 'Sources, tables, models and reports drawn as an org chart; a node read from two parents is marked ⧉ and its second link is dashed.',
    about: 'drishti_tree-view.js',
    keys: ['drishti_tree-io.js'],
    types: ['TreeOptions'],
    events: ['TREE_EVENTS'],
    examples: [
      {
        id: 'tree-lineage',
        title: 'The lineage',
        words: 'Sources, tables, models and reports drawn as an org chart; a node read from two parents is marked ⧉ and its second link is dashed.',
        element: {
          tag: 'drishti-tree',
          attrs: { mode: 'org', density: 'compact' },
          props: {
            options: {
              data: {
                rows: { $data: 'tree-lineage-rows' },
                measures: [{ field: 'rows', label: 'Rows', format: 'integer' }]
              },
              download: { $data: 'download' },
              title: 'Lineage',
              openDepth: -1
            }
          }
        }
      },
      {
        id: 'tree-lineage-as-a-tree-grid',
        title: 'As a tree grid',
        words: 'The same lineage as rows with a measure column, every level open.',
        element: {
          tag: 'drishti-tree',
          attrs: { mode: 'grid', density: 'compact' },
          props: {
            options: {
              data: {
                rows: { $data: 'tree-lineage-rows' },
                measures: [{ field: 'rows', label: 'Rows', format: 'integer' }]
              },
              download: { $data: 'download' },
              title: 'Lineage',
              openDepth: -1
            }
          }
        }
      }
    ]
  });
  /** A synthetic load run as a trace: a job, its steps and calls, one still running, markers on the way; figures with a non-additive p99. */
  function loadRun() {
      const rows = [{ id: 'run', label: 'Nightly load (synthetic)', kind: 'job', start: 0, end: 9200, status: 'ok', values: { rows: 1180000, p99: 41 } }];
      const step = (id, label, start, end, rowsN, p99, extra) => rows.push(Object.assign({ id: id, parent: 'run', label: label, kind: 'step', start: start, end: end, status: 'ok', values: { rows: rowsN, p99: p99 } }, extra || {}));
      step('read', 'Read files', 0, 2400, 1180000, 12, { markers: [{ at: 1500, label: 'slow disk', tone: 'warn' }] });
      step('parse', 'Parse', 2400, 5200, 1180000, 33, { after: ['read'] });
      step('write', 'Write the table', 5200, 8700, 1180000, 41, { after: ['parse'], status: 'warn' });
      step('index', 'Build the index', 5200, null, 0, 9, { after: ['parse'] });
      [['c1', 'part 1', 5200, 6400], ['c2', 'part 2', 6400, 7600], ['c3', 'part 3', 7600, 8700]].forEach((c, i) => rows.push({ id: c[0], parent: 'write', label: c[1], kind: 'call', start: c[2], end: c[3],
        status: i === 1 ? 'failed' : 'ok', after: i ? ['c' + i] : [], values: { rows: 393000 + i * 1000, p99: 30 + i * 6 }, markers: i === 1 ? [{ at: 7000, label: 'retry after a timeout', tone: 'bad' }] : [] }));
      rows.push({ id: 'audit', parent: 'run', label: { $masked: true, reason: 'audit' }, kind: 'step', start: 8700, end: 9200, status: 'ok', after: ['write'], values: { rows: { $masked: true, reason: 'audit' }, p99: 3 } });
      return rows;
  }

  GAL.dataset('load-spans', { as: 'spans', words: 'a nightly load as a trace: a job, its steps and calls, one still running, synthetic (your spans)', make: () => loadRun() });

  const spansEx = (id, title, words, mode, more) => ({ id, title, words, height: 360,
    element: { tag: 'drishti-spans', attrs: { mode, density: 'compact' }, on: { ready: function () { console.log('ready'); } }, props: { options: Object.assign({ rows: { $data: 'load-spans' }, label: 'A nightly load', height: 320, liveMs: 0, openDepth: 1, now: () => 9800, tones: { warn: 'warn' },
      measures: [{ field: 'rows', label: 'Rows' }, { field: 'p99', label: 'p99 ms', additive: false }] }, more) } },
    after: () => { Drishti.elements.values.registerMaskReasons({ audit: 'the audit step is restricted to its owners' }); } });

  demos.push({ id: 'spans', library: 'drishti-tree-spans', title: 'Spans: trace, Gantt, timeline', about: 'drishti_spans-view.js', types: ['SpansOptions', 'Span', 'SpanMeasure'], events: ['SPANS_EVENTS'], keys: [],
    summary: 'One time-axis component, three modes: a trace (parents above children on a shared axis), a Gantt chart (with dependencies) and a timeline (parents ignored). A span with no end is open and grows with the clock.',
    examples: [spansEx('spans-trace', 'A trace', 'mode="tree": children under their parents on one time axis.', 'tree'),
      spansEx('spans-gantt', 'A Gantt chart', 'after names what a span waits for, and the dependency is drawn.', 'gantt', { openDepth: -1 }),
      spansEx('spans-timeline', 'A timeline', 'mode="timeline" ignores parents.', 'timeline')] });

  /** A synthetic request through a few services: calls and replies, a denied one, a late one, a self event and a folded group of workers. */
  function requestRun() {
      const participants = [{ id: 'web', label: 'Web page' }, { id: 'api', label: 'API' }, { id: 'cache', label: 'Cache' }, { id: 'w1', label: 'Worker 1', group: 'Workers' },
        { id: 'w2', label: 'Worker 2', group: 'Workers' }, { id: 'store', label: 'Store' }];
      const E = (id, from, to, at, label, kind, status) => ({ id: id, from: from, to: to, at: at, label: label, kind: kind, status: status, link: 'event/' + id });
      const events = [E('e1', 'web', 'api', 0, 'GET /report', 'call'), E('e2', 'api', 'cache', 12, 'lookup', 'call'), E('e3', 'cache', 'api', 15, 'miss', 'reply', 'late'),
        E('e4', 'api', 'w1', 20, 'build part 1', 'call'), E('e5', 'api', 'w2', 21, 'build part 2', 'call'), E('e6', 'w1', 'store', 40, 'read', 'call'), E('e7', 'w2', 'store', 41, 'read', 'call', 'denied'),
        E('e8', 'store', 'w1', 90, 'rows', 'reply'), E('e9', 'w2', 'api', 95, 'refused', 'reply', 'denied'), E('e10', 'w1', 'w2', 96, 'hand over', 'note'), E('e11', 'api', null, 98, 'merge', 'note'),
        E('e12', 'w1', 'api', 100, 'part 1', 'reply'), E('e13', 'api', 'web', 120, 'partial report', 'reply', 'late')];
      return { participants: participants, events: events };
  }

  GAL.dataset('request-participants', { as: 'participants', words: 'the lifelines of a request, two of them in a group, synthetic (your participants)', make: () => requestRun().participants });
  GAL.dataset('request-events', { as: 'events', words: 'calls and replies of one request, a refused and a late one, synthetic (your events)', make: () => requestRun().events });

  const seqEx = (id, title, words, more) => ({ id, title, words, height: 400,
    element: { tag: 'drishti-sequence', attrs: { density: 'compact' }, on: { ready: function () { console.log('ready'); } }, props: { options: Object.assign({ participants: { $data: 'request-participants' }, events: { $data: 'request-events' }, label: 'A report request', height: 360, unit: 'ms', critical: ['e7', 'e9'],
      statuses: { late: { label: 'Late', tone: 'warn', line: 'dotted' }, denied: { label: 'Denied', tone: 'bad', line: 'dashed', end: 'cross' } },
      kinds: { call: { label: 'Call', opens: true }, reply: { label: 'Reply', closes: true, glyph: 'open' }, note: { label: 'Note', glyph: 'dot' } } }, more) } },
    after: (el) => { Drishti.elements.kernel.load('drishti-tree-sequence').then(() => { el.options = Object.assign({}, el.options); }); } });

  demos.push({ id: 'sequence', library: 'drishti-tree-sequence', title: 'Sequence diagram', about: 'drishti_sequence.js', types: ['SequenceOptions', 'SequenceEvent', 'SequenceParticipant'], events: ['SEQUENCE_EVENTS'], keys: [],
    summary: 'Participants as lifelines, events as arrows. A status is drawn by its line style and end, never by colour alone; a group folds into one lifeline; the axis is steps or proportional time.',
    examples: [seqEx('sequence-steps', 'Steps', 'Equal steps in time order.'),
      seqEx('sequence-time', 'Proportional time', 'axis: "time".', { axis: 'time' }),
      { id: 'sequence-axis-attribute', title: 'The axis from the attribute', words: 'axis="time" on the element.', height: 400,
        element: { tag: 'drishti-sequence', attrs: { axis: 'time', density: 'compact' }, props: { options: { participants: { $data: 'request-participants' }, events: { $data: 'request-events' }, label: 'A report request', height: 360, unit: 'ms' } } } },
      seqEx('sequence-folded', 'A group folded into one lifeline', 'groups: "folded".', { groups: 'folded' })] });
}(typeof window !== 'undefined' ? window : globalThis));
