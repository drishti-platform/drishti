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
/* The demos of drishti-inputs-runs (job progress, bulk Save bar, upload file list) and of drishti-views-drag (the
   drag layer over rows the page draws). Each element draws what the page gives it and sends nothing: the handlers here stand in for your
   server and say what happened in the console. */
(function (root) {
  'use strict';
  const NS = (root.Drishti = root.Drishti || {});
  const GAL = (NS.gallery = NS.gallery || {});
  const demos = (GAL.demos = GAL.demos || []);
  const log = function (detail) { console.log(detail); };
  const runs = [
    { id: 'R-3', state: 'running', step: 2, of: 4, percent: 55, words: 'Pricing 1,240 of 2,250 positions', started: '2026-12-31T09:12:00Z' },
    { id: 'R-2', state: 'done', words: '2,248 positions', started: '2026-12-30T09:10:00Z', ended: '2026-12-30T09:31:00Z', by: 'A. Rao' },
    { id: 'R-1', state: 'failed', words: 'The market data was not ready', started: '2026-12-29T09:10:00Z', ended: '2026-12-29T09:11:00Z', by: 'M. Ito' }];

  demos.push({
    id: 'progress', library: 'drishti-inputs-runs', title: 'Job progress', about: 'drishti_progress.js', keys: ['drishti_progress.js'], types: ['ProgressOptions'],
    summary: 'The runs of a long job from the rows your server sends: the newest as a bar or as named steps, the earlier ones as a list; each end said once; Cancel only asks.',
    domEvents: ['done', 'failed', 'cancelled', 'cancel'],
    examples: [
      { id: 'progress', title: 'A nightly revaluation', words: 'The newest run as a bar with its step and words, two earlier runs under it; Cancel raises cancel for your page to confirm.', height: 260,
        element: { tag: 'drishti-progress', props: { options: { rows: runs, cancel: true, label: 'Nightly revaluation' } }, on: { cancel: log } } },
      { id: 'progress-steps', title: 'Named steps', words: 'With steps the newest run is drawn as the list of steps, the current one marked.', height: 240,
        element: { tag: 'drishti-progress', props: { options: { rows: [runs[0]], steps: ['Load trades', 'Price', 'Aggregate', 'Publish'], label: 'Steps of the run' } } } },
      { id: 'progress-every-field', title: 'Every attribute and event', words: 'The label as an attribute, the rows as the value property and a handler for each event (see the console).', height: 260,
        element: { tag: 'drishti-progress', attrs: { label: 'Month-end load' }, props: { options: { cancel: true }, value: runs, disabled: false },
          on: { done: log, failed: log, cancelled: log, cancel: log } } }
    ]
  });

  demos.push({
    id: 'bulk-bar', library: 'drishti-inputs-runs', title: 'Bulk Save bar', about: 'drishti_bulk-bar.js', keys: ['drishti_bulk-bar.js'], types: ['BulkBarOptions'],
    summary: 'The changes made in a table or grid and its ticked rows, counted in words; Save sends every change at once and keeps them until your server answers; actions on the selection.',
    domEvents: ['change', 'save', 'discard', 'action'],
    examples: [
      { id: 'bulk-bar', title: 'Two changed limits and a selection', words: 'The page reports each cell change and the ticked rows; Save raises save once with the records, and the stand-in server takes them.', height: 160,
        element: { tag: 'drishti-bulk-bar', props: { options: { max: 50, actions: [{ id: 'approve', label: 'Approve' }], label: 'Limit changes' } },
          on: { save: function (detail, e) { console.log('save', detail.records); setTimeout(function () { e.target.component.saved(); }, 400); } } },
        after: function (el) {
          el.component.change('L-7', 'limit', 6000000, { original: 5000000, version: 3 });
          el.component.change('L-9', 'limit', 2500000, { original: 2000000, version: 8 });
          el.component.setSelection(['L-7', 'L-9', 'L-12']);
        } },
      { id: 'bulk-bar-every-field', title: 'Every attribute and event', words: 'The label and max as attributes and a handler for each event (see the console).', height: 120,
        element: { tag: 'drishti-bulk-bar', attrs: { label: 'Row changes', max: 100 }, props: { options: { actions: [{ id: 'close', label: 'Close' }] }, disabled: false },
          on: { change: log, save: log, discard: log, action: log } } }
    ]
  });

  const report = function (detail, e) {
    const list = e.target.component;
    let sent = 0;
    const tick = setInterval(function () {
      sent = Math.min(detail.file.size, sent + Math.max(1, Math.ceil(detail.file.size / 5)));
      list.setProgress(detail.id, sent, detail.file.size);
      if (sent >= detail.file.size) {
        clearInterval(tick);
        list.setReply(detail.id, { handle: 'H-' + detail.id, name: detail.file.name, bytes: detail.file.size, mediaType: 'application/x-ndjson', checks: [{ name: 'columns', ok: true, words: 'Every column is known' }] });
      }
    }, 300);
  };

  demos.push({
    id: 'upload-list', library: 'drishti-inputs-runs', title: 'Upload file list', about: 'drishti_upload-list.js', keys: ['drishti_upload-list.js'], types: ['UploadListOptions'],
    summary: 'Files on their way to your server: a large drop area, then a card per file with its state in words, its own bar, the server\'s checks and Cancel or Remove; a wrong file is refused before it is sent.',
    domEvents: ['send', 'remove', 'files', 'refused', 'ready'],
    examples: [
      { id: 'upload-list', title: 'Up to three data files', words: 'Drop or choose files: the handler stands in for your server, reports the bytes sent, then a reply whose checks pass.', height: 360,
        element: { tag: 'drishti-upload-list', props: { options: { accept: ['.jsonl', '.gz'], multiple: 3, maxBytes: 2147483648, label: 'Position files' } },
          on: { send: report, files: log } } },
      { id: 'upload-list-every-field', title: 'Every attribute and event', words: 'The label as an attribute, the disabled state as a property, and a handler for each event (see the console).', height: 300,
        element: { tag: 'drishti-upload-list', attrs: { label: 'Trade file' }, props: { options: { accept: ['.jsonl'] }, disabled: false },
          on: { send: report, remove: log, files: log, refused: log, ready: log } } }
    ]
  });

  demos.push({
    id: 'views-drag', library: 'drishti-views-drag', title: 'Drag layer', about: 'drishti_drag-layer.js', keys: ['drishti_drag-layer.js'], types: ['DragAdapter'],
    summary: 'Rows picked up by a pointer, a long press or the keyboard (M or Shift+F10 asks where to): a line shows where a row lands, the row waits dimmed until your server answers, a refusal comes back with its words.',
    examples: [
      { id: 'views-drag-reorder', title: 'Reorder a queue', words: 'Drag a row, or focus it and press M: the layer raises reorder; the page answers, here by moving the row after 300 ms.', component: 'drishti-views-drag#DragLayer', height: 260,
        options: {},
        create: function (host) {
          const D = Drishti.elements.views_drag;
          const table = document.createElement('table');
          const body = table.appendChild(document.createElement('tbody'));
          ['Margin call: Northwind', 'Break: EUR swap', 'Confirm: FX forward', 'Limit review: Credit desk'].forEach(function (words, i) {
            const tr = body.appendChild(document.createElement('tr'));
            tr.setAttribute('data-dv-key', 'Q-' + (i + 1));
            tr.appendChild(document.createElement('td')).textContent = words;
          });
          host.appendChild(table);
          let layer = null;
          layer = new D.DragLayer(host, { emit: function (name, d) {
            console.log(name, d);
            if (name === 'reorder') {
              setTimeout(function () {
                const row = body.querySelector('[data-dv-key="' + d.key + '"]'), before = d.before ? body.querySelector('[data-dv-key="' + d.before + '"]') : null;
                body.insertBefore(row, before);
                layer.answer('queue', d.key);
                layer.refresh('queue');
              }, 300);
            }
            return true;
          } });
          layer.panel('queue', table, D.dragFacts({ id: 'queue', kind: 'table', title: 'Queue', reorder: true }));
          return { destroy: function () { layer.destroy(); table.remove(); } };
        } }
    ]
  });
}(typeof window !== 'undefined' ? window : globalThis));
