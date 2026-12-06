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
/* My modules (templates/modules/mine.html): mounts drishti-modules' ModuleCards over the server's `mine` the page carries. The switches are taken away
   with their reason (the activation policy, MM11, is not built): this script never calls the word MODULE ON or OFF. */
(function () {
  'use strict';
  var root = document.querySelector('[data-my-modules]');
  var M = window.Drishti && window.Drishti.Modules;
  if (!root || !M) { return; }
  var mount = root.querySelector('[data-modules-mount]');
  if (root.getAttribute('data-state') === 'unavailable') {
    mount.appendChild(M.unavailableState(document, { title: 'My modules', needs: 'The server publishes the modules you may use as "mine" in GET /api/v1/modules.', endpoint: 'GET /api/v1/modules' }));
    return;
  }
  function drishti_url(p) { var f = globalThis.drishti_url; return typeof f === 'function' && f !== drishti_url ? f(p) : p; }
  var mine = JSON.parse(root.getAttribute('data-mine') || '[]').map(function (m) { return Object.assign({}, m, { landing: m.landing ? drishti_url(m.landing) : m.landing }); });
  var cards = new M.ModuleCards(document, {
    modules: mine,
    selfService: root.getAttribute('data-self-service') !== 'false',
    focus: root.getAttribute('data-focus') || '',
    switchNote: root.getAttribute('data-switch-note') || '',
    adminHref: root.getAttribute('data-admin') ? root.getAttribute('data-admin-href') : '',
    onOpen: function (m) { if (m.landing) { window.location.href = m.landing; } }
  });
  mount.appendChild(cards.element);
})();
