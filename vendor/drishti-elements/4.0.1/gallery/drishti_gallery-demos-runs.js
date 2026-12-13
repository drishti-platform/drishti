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
/* The gallery's demos of the Vyuha pair: the run compare (drishti-tree-compare; two runs of one job, a trace of a nightly load and its re-run after a fix,
   aligned by id or by a matching the host gives, with change tones, a changes-only filter and the table of pairs) and the AG-UI turn (drishti-events-agui;
   recorded frames played through the codec, the reducer and the turn view, with Commit step and Reconnect). The runs and the frames are made up here. */
(function (root) {
  'use strict';
  const NS = (root.Drishti = root.Drishti || {});
  const GAL = (NS.gallery = NS.gallery || {});
  const demos = (GAL.demos = GAL.demos || []);
  const fn = (spec) => Object.assign({ kind: 'function', ag: false, keys: [], events: [], sutra: () => null, types: [] }, spec);
  const lib = (name) => (root.Drishti && root.Drishti.elements && root.Drishti.elements.libs && root.Drishti.elements.libs[name]) || null;

  /** Two runs of a nightly load: the second after a fix (write is faster, a retry step is gone, an index step is new, the audit step is restricted, one figure is restricted). */
  function runs() {
    const A = [{ id: 'run', label: 'Nightly load', kind: 'job', start: 0, end: 9200, status: 'ok', values: { rows: 1180000, p99: 41 } },
      { id: 'read', parent: 'run', label: 'Read files', kind: 'step', start: 0, end: 2400, status: 'ok', values: { rows: 1180000, p99: 12 }, markers: [{ at: 1500, label: 'slow disk', tone: 'warn' }] },
      { id: 'parse', parent: 'run', label: 'Parse', kind: 'step', start: 2400, end: 5200, status: 'ok', values: { rows: 1180000, p99: 33 } },
      { id: 'write', parent: 'run', label: 'Write the table', kind: 'step', start: 5200, end: 8700, status: 'warn', values: { rows: 1180000, p99: 41 } },
      { id: 'retry', parent: 'write', label: 'Retry after a timeout', kind: 'call', start: 6400, end: 7600, status: 'failed' },
      { id: 'audit', parent: 'run', label: 'Audit', kind: 'step', start: 8700, end: 9200, status: 'ok', values: { rows: 1180000, p99: 3 } },
      { id: 'tidy', parent: 'run', label: 'Tidy up', kind: 'step', start: 9200, end: 9300, status: 'ok' }];
    const B = [{ id: 'run', label: 'Nightly load', kind: 'job', start: 100000, end: 106900, status: 'ok', values: { rows: 1180000, p99: 28 } },
      { id: 'read', parent: 'run', label: 'Read files', kind: 'step', start: 100000, end: 102400, status: 'ok', values: { rows: 1180000, p99: 12 } },
      { id: 'parse', parent: 'run', label: 'Parse', kind: 'step', start: 102400, end: 105200, status: 'ok', values: { rows: 1180000, p99: 33 } },
      { id: 'write', parent: 'run', label: 'Write the table', kind: 'step', start: 105200, end: 106400, status: 'ok', values: { rows: 1180000, p99: 19 } },
      { id: 'index', parent: 'run', label: 'Build the index', kind: 'step', start: 105200, end: 106100, status: 'ok', values: { rows: 0, p99: 9 } },
      { id: 'audit', parent: 'run', label: { $masked: true, reason: 'audit' }, kind: 'step', start: 106400, end: 106900, status: 'ok', values: { rows: { $masked: true, reason: 'audit' }, p99: 3 } },
      { id: 'tidy', parent: 'run', label: 'Tidy up', kind: 'step', start: 106900, end: 107000, status: 'ok' }];
    return { a: A, b: B };
  }

  demos.push(fn({
    id: 'run-compare', library: 'drishti-tree-compare', typesFrom: 'drishti-tree-compare', title: 'Run compare: two waterfalls aligned', about: 'drishti_compare-view.js', types: ['CompareOptions', 'ComparePair'], events: ['COMPARE_EVENTS'],
    summary: 'Two runs of one job on one shared axis, row against row. A change is told by its tone, its mark and its word (Same, Changed, Added, Removed), never by colour alone; the bars of a run are its own offsets from its first start, so two nights line up. Changes only keeps the pairs that changed; ] and [ (or the Change buttons) walk them; the figures show their change (a restricted figure makes a restricted change); the table of pairs is under the drawing.',
    extra: [{ name: 'changesOnly', control: { kind: 'switch' }, desc: 'Only the pairs that changed.' }, { name: 'matching', control: { kind: 'select', values: ['by id', 'given by the host'] }, desc: 'How the rows are paired: by span id, or by a list the host gives (here the retry is paired with the index step).' },
      { name: 'density', control: { kind: 'select', values: ['comfortable', 'compact', 'terminal'] }, desc: 'Row height and type size.' }],
    values: { changesOnly: false, matching: 'by id', density: 'compact' },
    examples: [{ title: 'Two runs', values: {} }, { title: 'Changes only', values: { changesOnly: true } }, { title: 'A matching the host gives', values: { matching: 'given by the host' } }, { title: 'Terminal density', values: { density: 'terminal' } }],
    mount: function (host, values, ctx) {
      const doc = host.ownerDocument, el = doc.createElement('drishti-spans-compare'), r = runs();
      ctx.E.values.registerMaskReasons({ audit: 'the audit step is restricted to its owners' });
      host.appendChild(el);
      const pairs = values.matching === 'given by the host'
        ? [{ a: 'run', b: 'run' }, { a: 'read', b: 'read' }, { a: 'parse', b: 'parse' }, { a: 'write', b: 'write' }, { a: 'retry', b: 'index', change: 'changed' }, { a: 'audit', b: 'audit' }, { a: 'tidy', b: 'tidy' }] : undefined;
      el.options = { a: r.a, b: r.b, pairs: pairs, labels: { a: 'Run 41', b: 'Run 42 (after the fix)' }, measures: [{ field: 'rows', label: 'Rows', format: (v) => Number(v).toLocaleString('en-US') }, { field: 'p99', label: 'p99 ms', additive: false }],
        density: values.density, changesOnly: !!values.changesOnly, height: 300, now: () => 1e6, tones: { warn: 'warn' }, label: 'Two runs of the nightly load' };
      ['select', 'changesOnlyChanged', 'windowChanged'].forEach((n) => el.addEventListener('drishti:compare-' + n.replace(/[A-Z]/g, (c) => '-' + c.toLowerCase()), (e) => ctx.log(n, JSON.stringify(e.detail.key || e.detail))));
      return { target: el, element: el, ready: Promise.resolve(), destroy: () => el.remove() };
    },
    code: () => ({ js: "await Drishti.elements.load('drishti-tree-compare');       // the lazy part; it defines <drishti-spans-compare>\nconst el = document.createElement('drishti-spans-compare');\ndocument.body.appendChild(el);\nel.options = {\n  a: runA, b: runB,                  // the spans of each run (the rows of drishti-spans)\n  pairs,                             // optional: [{ a: 'write', b: 'write', change: 'changed' }]; default: by span id\n  labels: { a: 'Run 41', b: 'Run 42' },\n  measures: [{ field: 'rows' }, { field: 'p99', additive: false }],\n  changesOnly: true\n};\nel.addEventListener('drishti:compare-select', (e) => open(e.detail.a, e.detail.b));", element: '<drishti-spans-compare></drishti-spans-compare>' })
  }));

  /** The recorded stream: the frames an agent run sent (made up). */
  const FRAMES = [{ type: 'RUN_STARTED', threadId: 'desk-fx', runId: 'run-7' }, { type: 'STEP_STARTED', stepName: 'look up' },
    { type: 'TEXT_MESSAGE_START', messageId: 'm1', role: 'assistant' }, { type: 'TEXT_MESSAGE_CONTENT', messageId: 'm1', delta: 'I will look up ' }, { type: 'TEXT_MESSAGE_CONTENT', messageId: 'm1', delta: 'the FX desk P&L.' }, { type: 'TEXT_MESSAGE_END', messageId: 'm1' },
    { type: 'TOOL_CALL_START', toolCallId: 'c1', toolCallName: 'get_pnl', parentMessageId: 'm1' }, { type: 'TOOL_CALL_ARGS', toolCallId: 'c1', delta: '{"desk":' }, { type: 'TOOL_CALL_ARGS', toolCallId: 'c1', delta: '"FX"}' },
    { type: 'TOOL_CALL_END', toolCallId: 'c1' }, { type: 'TOOL_CALL_RESULT', messageId: 'r1', toolCallId: 'c1', content: '{"pnl": 42}' },
    { type: 'STATE_SNAPSHOT', snapshot: { desk: 'FX', pnl: null, checked: [] } }, { type: 'STATE_DELTA', delta: [{ op: 'replace', path: '/pnl', value: 42 }, { op: 'add', path: '/checked/-', value: 'limits' }] },
    { type: 'STEP_FINISHED', stepName: 'look up' }, { type: 'TEXT_MESSAGE_START', messageId: 'm2', role: 'assistant' }, { type: 'TEXT_MESSAGE_CONTENT', messageId: 'm2', delta: 'The FX desk is at 42, ' },
    { type: 'TEXT_MESSAGE_CONTENT', messageId: 'm2', delta: 'inside its limit.' }, { type: 'TEXT_MESSAGE_END', messageId: 'm2' }, { type: 'RUN_FINISHED', threadId: 'desk-fx', runId: 'run-7' }];

  demos.push(fn({
    id: 'agui-turn', library: 'drishti-events-agui', typesFrom: 'drishti-events-agui', title: 'AG-UI: an agent turn, token by token', about: 'drishti_agui-view.js', types: ['TurnOptions'], events: ['TURN_EVENTS'],
    summary: 'Recorded AG-UI frames (as server-sent events, cut at arbitrary points) go through the codec and the reducer into the turn view: text as it arrives, tool arguments and results, the state object with its patch. Everything is a Draft until the host\'s journal step lands (Commit step). Reconnect drops the drafts, shows the last committed step first and goes on with the live frames. Nothing the agent sends is run or drawn as markup.',
    extra: [{ name: 'speed', control: { kind: 'select', values: ['by hand', 'slow', 'fast'] }, desc: 'Play the frames at once (by hand: one frame for each press of Next frame), or one every moment.' }],
    values: { speed: 'by hand' }, examples: [{ title: 'Frame by frame', values: {} }, { title: 'Playing', values: { speed: 'slow' } }],
    mount: function (host, values, ctx) {
      const doc = host.ownerDocument, h = ctx.h, A = lib('drishti-events-agui'), box = h(doc, 'div', { cls: 'gx-fn' }), stage = h(doc, 'div', {});
      const sse = FRAMES.map((e) => A.encodeEvent(e, { as: 'sse' })).join('');
      const decoder = new A.AguiDecoder(), reducer = new A.TurnReducer(), view = new A.TurnView(stage, { reducer: reducer, label: 'The FX desk question' });
      let at = 0, step = 0, timer = 0, frames = [], cut = 0;
      const next = () => {
        if (!frames.length && cut < sse.length) { frames = decoder.push(sse.slice(cut, cut + 37)); cut += 37; }
        const e = frames.shift();
        if (e) { reducer.apply(e); at++; ctx.log('frame', e.type); }
        view.flush();
        return !!e || cut < sse.length;
      };
      const btn = (label, action, on) => ctx.E.inputs_core.button(doc, { label: label, action: action, onClick: on });
      const bar = h(doc, 'div', { cls: 'gx-demo-bar', attrs: { role: 'toolbar', 'aria-label': 'The stand-in stream' } }, [
        btn('Next frame', 'next', () => { next(); }), btn('Commit step', 'commit', () => { step++; const done = reducer.commit('step-' + step); ctx.log('commit', done.messages.concat(done.toolCalls).join(',')); view.flush(); }),
        btn('Reconnect', 'reconnect', () => {
          const t = reducer.turn, keep = (x) => x.state === 'committed';
          reducer.resume({ threadId: t.threadId, runId: t.runId, stepRef: t.stepRef, state: t.state, messages: t.messages.filter(keep), toolCalls: t.toolCalls.filter(keep) });
          decoder.buf = ''; decoder.data = []; frames = [];
          const known = new Set(reducer.turn.messages.map((m) => m.id));
          frames = FRAMES.slice(at).filter((e) => !(e.messageId && known.has(e.messageId)));
          cut = sse.length; ctx.log('reconnect', 'resumed from ' + (t.stepRef || 'nothing'));
          view.flush();
        })]);
      box.appendChild(bar); box.appendChild(stage); host.appendChild(box);
      if (values.speed !== 'by hand') { timer = root.setInterval(() => { if (!next()) { root.clearInterval(timer); timer = 0; } }, values.speed === 'fast' ? 120 : 600); }
      return { target: box, element: box, ready: Promise.resolve(), destroy: () => { if (timer) { root.clearInterval(timer); } view.destroy(); box.remove(); } };
    },
    code: () => ({ js: "import { AguiDecoder, TurnReducer, TurnView, fromMessage, feedReducer } from '/elements/drishti-events-agui/src/drishti_index.js';\n\nconst reducer = new TurnReducer();\nnew TurnView(el, { reducer });\nfeedReducer(events, 'agui.>', reducer, fromMessage);   // or: new AguiDecoder().push(chunk).forEach((e) => reducer.apply(e))\n\njournal.onStep((step) => reducer.commit(step.ref));         // drafts become committed only now\non('reconnect', async () => reducer.resume(await journal.lastCommitted()));", element: '<div id="el"></div>' })
  }));
}(typeof window !== 'undefined' ? window : globalThis));
