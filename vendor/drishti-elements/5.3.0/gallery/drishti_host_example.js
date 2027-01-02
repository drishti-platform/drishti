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
/* The example of a host's own library: register drishti-extra (the library of gallery/host), look at the registry before anything is loaded,
   ask for the pill with need() (which loads the library on the first ask), draw two pills and leave a report on window.__host. */
(function () {
  'use strict';
  const K = window.Drishti.elements.kernel;
  const report = window.__host = { state: 'loading', error: null, providers: [], before: null, after: null, libs: [] };
  K.register('drishti-extra', {
    base: new URL('host/elements/', document.baseURI).href, bundle: 'drishti-extra/drishti_extra.js',
    requires: ['drishti-kernel'], provides: { 'extra.badge': ['status-pill'] }
  });
  report.providers = K.providers('extra.badge');
  report.before = K.provided('extra.badge', 'status-pill') === undefined ? 'not loaded' : 'loaded';
  document.getElementById('before').textContent = report.before;
  K.need('extra.badge', 'status-pill').then((pill) => {
    const box = document.getElementById('pills');
    box.appendChild(pill(document, 'Settled', 'ok'));
    box.appendChild(pill(document, 'Stale', 'warn'));
    report.after = K.provided('extra.badge', 'status-pill') === undefined ? 'not loaded' : 'loaded';
    report.libs = Object.keys(window.Drishti.elements.libs || {});
    report.state = 'ready';
  }).catch((e) => { report.error = String(e && e.message || e); report.state = 'failed'; });
})();
