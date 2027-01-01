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
/* Links a script draws (role-Home cards, Elements widgets, a module page's own script) to an address the server closes to the person: drawn
   disabled with the server's words, as the server-drawn page already is (core/closed_links.py; the server's DoorGate, S15 module doors). The page
   model carries the person's closed addresses (<meta name="drishti-closed" content="[...]">); this watches the page and turns every
   such link into <span class="link-off" aria-disabled="true" data-why="...">, never a live link that answers 403. */
(function () {
  "use strict";
  function query(q) {                    // the decoded parameters, in a canonical order, as one string
    var out = {};
    q.split("&").forEach(function (part) {
      if (!part) { return; }
      var kv = part.split("="), k = decodeURIComponent(kv[0].replace(/\+/g, " ")), v = decodeURIComponent(kv.slice(1).join("=").replace(/\+/g, " "));
      (out[k] = out[k] || []).push(v);
    });
    return JSON.stringify(Object.keys(out).sort().map(function (k) { return [k, out[k]]; }));
  }

  function covers(c, path, whole) {
    var address = String(c.address || "");
    if (!address) { return false; }
    if (address.indexOf("?") >= 0) {     // one door of /doors/open: that address only, its query decoded (DoorGate.Closed.covers); prefix ignored
      var a = address.split("?"), h = whole.split("?");
      try {
        return h.length > 1 && a[0] === h[0] && query(a.slice(1).join("?")) === query(h.slice(1).join("?"));
      } catch (e) { return false; }      // a broken % escape: not this address, and the sweep goes on
    }
    if (c.prefix) {
      var bare = address.replace(/\/+$/, "");
      return path === bare || path.indexOf(bare + "/") === 0;
    }
    return path === address;
  }

  if (typeof module === "object" && module.exports) {       // the shared cases (doors/closed-address-vectors.json) test it under node
    module.exports = {covers: function (c, href) { return covers(c, href.split(/[?#]/)[0], href.split("#")[0]); }};
  }
  if (typeof document === "undefined") { return; }
  var node = document.querySelector('meta[name="drishti-closed"]');
  if (!node) { return; }
  var closed;
  try { closed = JSON.parse(node.getAttribute("content") || "[]"); } catch (e) { return; }
  if (!Array.isArray(closed) || !closed.length) { return; }
  var base = (document.querySelector('meta[name="drishti-base"]') || {}).content || "";

  function why(href) {
    if (!href || href.charAt(0) !== "/" || href.charAt(1) === "/") { return ""; }
    if (base && (href === base || href.indexOf(base + "/") === 0)) { href = href.slice(base.length) || "/"; }
    var path = href.split(/[?#]/)[0], whole = href.split("#")[0];
    for (var i = 0; i < closed.length; i++) {
      if (covers(closed[i], path, whole)) { return String(closed[i].reason || "not available to you"); }
    }
    return "";
  }

  function disable(a) {
    var said = why(a.getAttribute("href"));
    if (!said) { return; }
    var span = document.createElement("span");
    span.className = ("link-off " + (a.className || "")).trim();
    span.setAttribute("aria-disabled", "true");
    span.setAttribute("data-why", said);
    span.title = said;
    while (a.firstChild) { span.appendChild(a.firstChild); }
    a.parentNode.replaceChild(span, a);
  }

  // the other ways an element navigates, as the server's sweep reads them (core/closed_links.py): data-href (dropped), a button's
  // formaction (the button disabled), a form's action (the form made inert)
  var NAVIGATES = "[data-href], button[formaction], input[formaction], form[action]";

  function disableOther(el) {
    var how = el.hasAttribute("data-href") ? "data-href" : el.hasAttribute("formaction") ? "formaction" : el.tagName === "FORM" ? "action" : "";
    var said = how ? why(el.getAttribute(how)) : "";
    if (!said) { return; }
    if (how === "data-href") { el.removeAttribute("data-href"); }
    if (how === "formaction") { el.disabled = true; }
    if (how === "action") { el.setAttribute("inert", ""); }
    el.classList.add("link-off");
    el.setAttribute("aria-disabled", "true");
    el.setAttribute("data-why", said);
    el.title = said;
  }

  function sweep(root) {
    if (root.nodeType !== 1) { return; }
    if (root.matches(NAVIGATES)) { disableOther(root); }
    if (root.tagName === "A" && root.hasAttribute("href")) { disable(root); return; }
    var links = root.querySelectorAll("a[href]");
    for (var i = 0; i < links.length; i++) { disable(links[i]); }
    var others = root.querySelectorAll(NAVIGATES);
    for (var j = 0; j < others.length; j++) { disableOther(others[j]); }
  }

  function start() {
    sweep(document.body);
    new MutationObserver(function (changes) {
      changes.forEach(function (ch) {
        ch.addedNodes.forEach(sweep);
        if (ch.type === "attributes" && ch.target.tagName === "A" && ch.attributeName === "href") { disable(ch.target); }
        else if (ch.type === "attributes" && ch.target.matches(NAVIGATES)) { disableOther(ch.target); }
      });
    }).observe(document.body, { childList: true, subtree: true, attributes: true, attributeFilter: ["href", "data-href", "formaction", "action"] });
  }
  if (document.readyState === "loading") { document.addEventListener("DOMContentLoaded", start); } else { start(); }
})();
