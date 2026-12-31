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
(function (g) { g.Drishti = g.Drishti || {}; })(typeof window !== 'undefined' ? window : globalThis);
/* The F1 panel: the guide's section about this screen beside the work, with "Open in Help". drishti_app.js calls
   Drishti.helpPeek.open(screen, full); F1 again (the panel open) or a screen with no section runs full(), which opens the guide. Escape
   or the close button shuts it and gives the focus back. */
(function (g) {
  'use strict';
  var panel = null, from = null;
  function close() {
    if (!panel) { return false; }
    panel.remove(); panel = null;
    if (from && from.focus) { from.focus(); }
    return true;
  }
  function open(screen, full) {
    if (panel) { full(); return; }
    from = document.activeElement;
    panel = document.createElement('aside');
    panel.className = 'hc-peek';
    panel.setAttribute('role', 'dialog');
    panel.setAttribute('aria-modal', 'false');
    panel.setAttribute('aria-label', 'Help for this screen');
    panel.innerHTML = '<header><h2 tabindex="-1">Help for this screen</h2><button type="button" class="hc-peek-x" aria-label="Close help">×</button></header><div class="hc-peek-body"><p>Loading…</p></div>';
    document.body.appendChild(panel);
    panel.querySelector('.hc-peek-x').addEventListener('click', close);
    panel.querySelector('h2').focus();
    var mine = panel;
    g.fetch(drishti_url('/help/peek/' + encodeURIComponent(screen)), { credentials: 'same-origin' })
      .then(function (r) { if (!r.ok) { throw new Error('none'); } return r.text(); })
      .then(function (body) {
        if (panel !== mine) { return; }
        var doc = new DOMParser().parseFromString(body, 'text/html').querySelector('[data-help-peek-doc]');
        if (!doc) { throw new Error('none'); }
        mine.querySelector('.hc-peek-body').replaceChildren(document.importNode(doc, true));
      })
      .catch(function () { if (panel === mine) { full(); } });
  }
  g.Drishti.helpPeek = { open: open, close: close };
  if (g.Drishti.keys) {               // the console's keymap: Esc closes the screen's Help while it is open
    g.Drishti.keys.register({ id: 'help.peek.close', keys: ['Escape'], scope: 'dialog', area: 'help', group: 'Help', description: 'Close the Help beside the work', typing: true,
      open: function () { return !!panel; }, run: function () { close(); } });
  }
})(typeof window !== 'undefined' ? window : globalThis);
