/*
 * Project Drishti · Any data. Any domain. One grammar.
 *
 * Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
 * All rights reserved.
 *
 * PROPRIETARY AND CONFIDENTIAL.
 *
 * This file is the confidential and proprietary property of Ashutosh Sinha.
 * Unauthorised copying, use, modification, distribution or disclosure of this
 * file, via any medium, is strictly prohibited except with the express prior
 * written permission of the copyright holder.
 *
 * See the LICENSE file in the root of this repository for the full terms.
 */
(function (g) { g.Drishti = g.Drishti || {}; })(typeof window !== 'undefined' ? window : globalThis); /* one namespace for everything the console puts on window (tools/dev/asset_prefix.py) */
/* The command palette (Ctrl+K, or the Commands button): one filterable list of everything the workbench can do without the mouse:
 * add a panel (any kind), go to a panel, next and previous sample, run the check, switch a tab, undo and redo, preview, save or
 * propose, compare with the base, open a file, open the guide. It is drishti-core's CommandPalette (Drishti.elements.core): the search box
 * is a combobox, Up and Down move through the options (aria-activedescendant), Enter runs, Escape closes and puts the focus back.
 * The commands are built when it opens, so the panel list and the state of undo are current.
 *
 *   new WB.Commands(store, ctx) -> {open(), items()}   ctx: {actions, centre, right, canvas, tests, saving, versions, yaml, guide}   */
(function () {
  'use strict';
  var WB = window.Drishti.WB = window.Drishti.WB || {};

  WB.Commands = function (store, ctx) {
    var say = function (t, bad) { store.emit('say', t, bad); };

    function items() {
      var s = store.state, out = [];
      var cmd = function (label, detail, run, badge) { out.push({ label: label, detail: detail, badge: badge, run: run }); };
      cmd('Add panel…', 'Choose a panel kind and add it after the selected one', function () { ctx.centre.show('design'); ctx.actions.menuAdd(); });
      WB.palette.items().forEach(function (k) {
        cmd('Add panel: ' + k.label, k.detail, function () { ctx.centre.show('design'); ctx.actions.add(k.label, ctx.actions.afterSelected()); }, 'add');
      });
      WB.model(s.yaml).ids.forEach(function (id) {
        cmd('Go to panel: ' + id, 'Select it on the canvas', function () { ctx.centre.show('design'); ctx.canvas().select({ type: 'panel', id: id }); ctx.canvas().focus(); }, 'go to');
      });
      if (s.samples.length > 1) {
        var step = function (n) { var i = s.samples.indexOf(s.sample); store.setSample(s.samples[(i + n + s.samples.length) % s.samples.length]); };
        cmd('Next sample', 'Preview the design with the next sample', function () { step(1); });
        cmd('Previous sample', 'Preview the design with the previous sample', function () { step(-1); });
      }
      s.samples.forEach(function (n) { var base = n.split('/').pop(); cmd('Go to sample: ' + base, n === base ? 'Preview the design with it' : 'Preview ' + n, function () { store.setSample(n); }, 'sample'); });
      cmd('Remove panel', 'Remove the selected panel (Delete); Undo brings it back', function () {
        var sel = ctx.canvas().selected();
        if (sel && sel.type === 'panel') { ctx.canvas().remove(sel.id); } else { say('Select a panel first, then remove it.', true); }
      }, 'panel');
      cmd('Go to canvas', 'Put the focus on the screen (G then C)', goCanvas, 'go to');
      var press = function (sel) { return function () { var b = document.querySelector(sel); if (b && !b.disabled) { b.click(); } else { say('That is not available now.', true); } }; };
      cmd('Auto-design', 'Draft a Sutra from the samples', press('[data-autodesign]'));
      cmd('Split view', 'Design and YAML side by side', press('[data-split]'));
      cmd('Phone width', 'Draw the screen at phone width', press('[data-width="phone"]'));
      cmd('Desktop width', 'Draw the screen at desktop width', press('[data-width="desktop"]'));
      cmd('Bind field…', 'Bind a field of the shape to the selected panel', press('[data-bind-menu]'));
      document.querySelectorAll('[data-theme-choice]').forEach(function (b) { cmd('Theme: ' + b.textContent.trim(), 'Change the colours', function () { b.click(); }, 'theme'); });
      cmd('Run check', 'Check every sample against the design now', function () { ctx.right.show('tests'); ctx.tests.run(); });
      [['design', 'Design', 'centre'], ['yaml', 'YAML', 'centre'], ['summary', 'Summary', 'centre'], ['notes', 'Notes', 'centre'], ['inspector', 'Inspector', 'right'],
       ['problems', 'Problems', 'right'], ['tests', 'Tests', 'right'], ['versions', 'Versions', 'right']].forEach(function (t) {
        cmd('Switch to ' + t[1], 'Show the ' + t[1] + ' tab', function () { ctx[t[2]].show(t[0], true); }, 'tab');
      });
      cmd('Undo', s.opsAt > 0 ? 'Take the last change back' : 'Nothing to undo yet', function () { store.undo(); });
      cmd('Redo', s.opsAt < s.opsCount ? 'Bring back the change undo took' : 'Nothing to redo', function () { store.redo(); });
      cmd('Preview', 'Send what you typed and draw the preview again (Ctrl+Enter)', function () { ctx.saving.preview(); });
      cmd(ctx.saving.review() ? 'Propose: submit for review' : 'Save to the registry', ctx.saving.canSave() ? 'Needs the author right (Ctrl+S)' : 'Not allowed here: saving needs the author right', function () { ctx.saving.save(); }, 'save');
      cmd('Ship: export, share or bind…', 'Pack fragment, read-only link, file binding', function () { if (ctx.ship) { ctx.ship.menu(); } }, 'ship');
      cmd('Compare with the base or an earlier version', 'Open the Versions tab', function () { ctx.right.show('versions', true); ctx.versions.refresh(); }, 'diff');
      cmd('Open a file…', 'A Sutra (.yaml) or sample documents (.json) from your computer', function () { ctx.saving.open(); });
      cmd('Open the screen designer guide', 'The guide, step by step (F1)', function () { window.location.href = drishti_url(ctx.guide); }, 'help');
      return out;
    }

    function goCanvas() { ctx.centre.show('design'); var c = ctx.canvas(); if (c.selected() && c.focus) { c.focus(); } else { var p = document.querySelector('[data-preview] .pnl[data-panel]'); if (p) { c.select({ type: 'panel', id: p.getAttribute('data-panel') }); c.focus(); } } }
    var pal = null;
    function palette() {
      if (pal) { return pal; }
      pal = new window.Drishti.elements.app.CommandPalette(document, {
        label: 'Command palette', empty: 'No command matches. Try "add", "go to", "sample", "check", "undo" or "save".',
        source: function () {
          return items().map(function (it, i) {
            return { id: 'wb.' + i, title: it.label, detail: it.detail, group: it.badge || 'Commands', run: function () { ctx.yaml.flush(); it.run(); say(it.label + '.'); } };
          });
        } });
      // its search box is an <input type="search">, whose own Escape empties the text and leaves the dialog open: Escape closes it at
      // once, as the palette's keys say (Up, Down, Enter, Escape), whatever is typed
      pal.input.addEventListener('keydown', function (e) { if (e.key === 'Escape') { e.preventDefault(); pal.close(); } });
      return pal;
    }
    function open() { palette().open(); }

    var K = window.Drishti.keys;
    K.register({ id: 'build.palette', keys: ['Ctrl+K', 'Meta+K'], scope: 'screen', area: 'build-design', group: 'Workbench', capture: true, typing: true,
      description: 'The command palette', run: function (e) { e.stopPropagation(); palette().toggle(); } });
    // G then C: to the canvas, unless you are typing (a CodeMirror editor counts as typing)
    var chord = 0;
    function notInEditor(e) { return !(e.target.closest && e.target.closest('.CodeMirror')); }
    K.register({ id: 'build.goto.g', keys: ['G'], scope: 'screen', area: 'build-design', group: 'Workbench', label: 'G then C', keepDefault: true,
      description: 'Go to the canvas', when: notInEditor,
      run: function () { chord = Date.now(); setTimeout(function () { chord = 0; }, 1200); } });
    K.register({ id: 'build.goto.c', keys: ['C'], scope: 'screen', area: 'build-design', hidden: true, description: 'Go to the canvas (after G)',
      when: function (e) { return chord && notInEditor(e); }, run: function () { chord = 0; goCanvas(); } });
    var skip = document.querySelector('[data-skip-canvas]');
    if (skip) { skip.addEventListener('click', function (e) { e.preventDefault(); goCanvas(); }); }
    var button = document.querySelector('[data-palette-open]');
    if (button) { button.addEventListener('click', open); }
    return { open: open, items: items };
  };
})();
