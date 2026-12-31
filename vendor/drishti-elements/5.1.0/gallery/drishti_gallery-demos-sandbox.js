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
/* The gallery's demo of drishti-sandbox (preview): the one node builder, DrishtiNodes. A generated panel itself runs only in the server's
   sandboxed frame (the gallery has no server, so it mounts none); what a page can show is the builder the painter shares with the frame's
   renderer: nodes made by createElementNS and setAttribute against a closed policy, never markup, and the reason when a name is refused. */
(function (root) {
  'use strict';
  const NS = (root.Drishti = root.Drishti || {});
  const GAL = (NS.gallery = NS.gallery || {});
  const demos = (GAL.demos = GAL.demos || []);

  const builder = function (box, data, options) {
    const N = Drishti.elements.sandbox.DrishtiNodes;
    const policy = options.policy === 'strict' ? N.strict : N.host;
    const b = policy(document);
    const chrome = N.host(document);
    const tries = [['button', { type: 'button', class: 'dv-btn', text: 'A button' }], ['div', { onclick: 'alert(1)' }], ['button', { commandfor: 'x', command: 'show-modal' }],
      ['div', { style: { background: 'url(x)' } }], ['a', { href: '#' }], ['dd', { 'data-field': 'name', text: '<b>stays text</b>' }]];
    const table = chrome.build('table', { class: 'dr-table' }, [chrome.build('caption', { text: 'DrishtiNodes.' + options.policy + '(document): what each request gives' })]);
    tries.forEach(([tag, props]) => {
      let got;
      try { const n = b.build(tag, props); got = 'made <' + n.localName + '>' + (n.textContent ? ' holding the text "' + n.textContent + '"' : ''); } catch (e) { got = 'refused: ' + e.message; }
      table.appendChild(chrome.build('tr', {}, [chrome.build('th', { scope: 'row', text: tag + ' ' + JSON.stringify(props) }), chrome.build('td', { text: got })]));
    });
    box.appendChild(table);
    return { destroy: () => { table.remove(); } };
  };

  const example = (id, title, words, options) => ({ id, title, words, height: 260, component: 'drishti-sandbox#DrishtiNodes', options, create: builder });

  demos.push({
    id: 'sandbox-nodes', library: 'drishti-sandbox', title: 'The one node builder (preview): DrishtiNodes', about: 'drishti_nodes.js', types: [], events: [], keys: [],
    summary: 'Every DOM node of a generated screen is made by one builder, shared by the page\'s painter and the sandboxed frame\'s renderer. It makes nodes, never markup: an on* handler, a style string, a link, the invoker attributes and every barred element are refused with the reason, and text stays text.',
    examples: [example('sandbox-nodes-host', 'The painter\'s policy (host)', 'The render vocabulary widened for trusted chrome: classes, data-* hooks, listeners.', { policy: 'host' }),
      example('sandbox-nodes-strict', 'The frame\'s policy (strict)', 'Exactly the render vocabulary: what the frame accepts from a worker.', { policy: 'strict' })]
  });
}(typeof window !== 'undefined' ? window : globalThis));
