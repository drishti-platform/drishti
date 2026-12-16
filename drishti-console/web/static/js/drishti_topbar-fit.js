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
/* The desktop top bar gives way in order as the room runs out (the owner's rule: the brand is never cut mid-word):
     1. the tool icons move, lowest data-tbar-prio first, into the More menu (a real dropdown button: focusable, Enter/Space/arrows open it; the moved
        elements are the real ones, so their menus and counts keep working);
     2. only when all that can move has moved and the bar still overflows, the brand shows its short name (ui.product_short) beside the logo.
   The tools come back in front of the person's menu, in the template's order (restored by `insertBefore` the menu, never appended after it). The person's own menu, never moved, and the phone bar (its own row) are left alone. Fitting is measured, not guessed from a width. */
(function (g) {
  'use strict';
  var doc = g.document;
  if (!doc) { return; }
  var tools, more, panel, row, items, anchor, brand, queued = false;

  function overflows() {
    if (row.scrollWidth > row.clientWidth + 1) { return true; }
    var top = row.firstElementChild ? row.firstElementChild.offsetTop : 0;     /* narrow bars wrap the command line only; the brand, menus and tools stay on the first line */
    var kids = row.children;
    for (var i = 0; i < kids.length; i++) {
      var k = kids[i];
      if (k.classList.contains('tbar-find') || k.offsetParent === null) { continue; }
      if (Math.abs(k.offsetTop - top) > k.offsetHeight / 2) { return true; }
    }
    return false;
  }

  function fit() {
    queued = false;
    if (!row || row.offsetParent === null) { return; }                           /* the phone bar is showing: nothing to fit */
    brand.classList.remove('tbar-brand-short');
    items.forEach(function (el) { tools.insertBefore(el, anchor); });
    more.hidden = true;
    var order = items.slice().sort(function (a, b) { return (+a.getAttribute('data-tbar-prio')) - (+b.getAttribute('data-tbar-prio')); });
    var moved = 0;
    while (overflows() && moved < order.length) {
      more.hidden = false;
      panel.appendChild(order[moved++]);
      items.forEach(function (el) { if (el.parentNode === panel) { panel.appendChild(el); } });   /* keep the menu in the bar's own order */
    }
    if (overflows()) { brand.classList.add('tbar-brand-short'); }
    items.forEach(function (el) { if (el.parentNode === panel) { nameInMenu(el); } });
  }

  /* A tool moved into the More menu shows its name beside its icon: the words of its aria-label (else its title), in a span the bar's own CSS shows
     only inside the menu. Refreshed on every fit, so a label that changes (the Live toggle's) is never stale; the span is aria-hidden: the control keeps its own name. */
  function nameInMenu(el) {
    var c = el.matches('.tool, .theme-btn, .asof-live') ? el : el.querySelector('.tool, .theme-btn, .asof-live');
    if (!c || c.querySelector('.srv-name')) { return; }                           /* the server chip already shows its name */
    var words = c.getAttribute('aria-label') || c.getAttribute('title') || '', s = c.querySelector(':scope > .tbar-more-label');
    if (!words) { return; }
    if (!s) { s = doc.createElement('span'); s.className = 'tbar-more-label'; s.setAttribute('aria-hidden', 'true'); c.appendChild(s); }
    if (s.textContent !== words) { s.textContent = words; }
  }

  function queue() {
    if (!queued) { queued = true; g.requestAnimationFrame(fit); }
  }

  function start() {
    tools = doc.querySelector('[data-tbar-tools]');
    if (!tools) { return; }
    more = tools.querySelector('[data-tbar-more]');
    panel = tools.querySelector('[data-tbar-panel]');
    row = tools.parentNode;
    brand = row.querySelector('.tbar-brand');
    if (!more || !panel || !brand) { return; }
    items = Array.prototype.slice.call(tools.querySelectorAll(':scope > [data-tbar-prio]'));
    anchor = items.length ? items[items.length - 1].nextElementSibling : null;    /* the person's menu: the tools are put back in front of it */
    panel.addEventListener('click', function (e) {                               /* a plain choice (a link, a theme) closes the menu; a nested menu keeps it open */
      var hit = e.target.closest('a, [data-theme-choice], .dropdown-item');
      if (hit && !hit.closest('.dropdown-menu:not(.tbar-more-panel)') && !hit.hasAttribute('data-bs-toggle')) {
        var t = more.querySelector('[data-bs-toggle]');
        if (t && g.bootstrap && g.bootstrap.Dropdown) { var d = g.bootstrap.Dropdown.getInstance(t); if (d) { d.hide(); } }
      }
    });
    panel.addEventListener('show.bs.dropdown', function (e) {                    /* a menu inside the More menu opens in place, not by Popper */
      var tog = e.target.querySelector(':scope > [data-bs-toggle]') || e.target;
      if (tog && tog.setAttribute) { tog.setAttribute('data-bs-display', 'static'); }
    }, true);
    g.addEventListener('resize', queue);
    if (g.ResizeObserver) { new g.ResizeObserver(queue).observe(row); }
    if (doc.fonts && doc.fonts.ready) { doc.fonts.ready.then(queue); }
    fit();
  }

  if (doc.readyState === 'loading') { doc.addEventListener('DOMContentLoaded', start); } else { start(); }
  g.addEventListener('load', queue);
  g.Drishti = g.Drishti || {};
  g.Drishti.TopbarFit = { fit: fit };
})(typeof window !== 'undefined' ? window : globalThis);
