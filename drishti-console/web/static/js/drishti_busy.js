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
/*
 * Busy protection's calm message in place (docs/guides/OPERATIONS_GUIDE.md "Busy protection"; mock-up A). When the server asks new work to wait
 * (503, DRS-9501 to DRS-9505, Retry-After), the panel that asked says so where it is: what is busy, a countdown ring driven by the server's
 * Retry-After, Try now and Cancel, and it tries again by itself up to three times. Nothing else on the screen changes, and the console keeps
 * no list of waiting requests: the server decides, the page only counts down.
 *
 * An engine still preparing the date asked ("preparing … ask again": DRS-1024 from the server, ENG-5025 from an engine) is the same calm
 * message with its own words: "Preparing …", asked again by itself with a growing wait (the server's Retry-After, half as long again
 * each time, at most 15 s apart) up to eight times, then the server's words. Every page that asks risk routes fetches through
 * Drishti.Busy.fetch, so this is one behaviour, never a copy per page.
 *
 *   Drishti.Busy.problem(e)          the busy refusal in an error or a problem body, or null ({ preparing: true } for a preparing answer)
 *   Drishti.Busy.render(host, p, o)  the message in host; o = { retry, cancel, auto (true), tries (3; 8 preparing), cli }
 *   Drishti.Busy.fetch(url, init, o) window.fetch with a preparing answer waited for and asked again (a note in o.host, else the page's
 *                                    one status note); resolves to the last Response, as fetch does
 */
(function () {
  "use strict";
  var CODE = /^DRS-950[1-5]$/;
  var PREPARING = /^(DRS-1024|ENG-5025)$/;
  var MAX_TRIES = 3;
  var PREPARE_TRIES = 8;
  var PREPARE_MAX_WAIT = 15;

  function num(v) { var n = parseInt(v, 10); return isNaN(n) || n < 1 ? 0 : n; }

  /** The busy refusal carried by an error (.body, .problem, the error itself) or a problem body; null when it is something else. */
  function problem(e) {
    if (!e) return null;
    var b = e.body || e.problem || e.extra || e;
    var code = b.code || e.code;
    var detail = String(b.detail || e.detail || e.message || "").replace(/^(DRS|ENG)-\d{4}\s*/, "");
    var preparing = PREPARING.test(String(code || "")) || b.work === "preparing" || /\bENG-5025\b/.test(String(b.detail || e.message || ""));
    if (!(b.busy || e.busy || preparing || CODE.test(String(code || "")))) return null;
    return {
      code: code || (preparing ? "ENG-5025" : ""),
      title: b.title && !/^(busy|service unavailable)$/i.test(b.title) ? b.title
        : preparing ? "Preparing the date" : (detail.split(":")[0] || "The server is busy"),
      because: b.because || "",
      detail: detail,
      work: b.work || (preparing ? "preparing" : ""),
      preparing: preparing,
      retryAfter: num(b.retryAfterSeconds) || num(e.retryAfter) || (preparing ? 2 : 30)
    };
  }

  /** The wait before try number tries + 1 of a preparing answer: the server's Retry-After, half as long again each time, at most 15 s. */
  function backoff(p, tries) {
    if (!p.preparing) return p.retryAfter;
    return Math.min(PREPARE_MAX_WAIT, Math.max(1, Math.round(p.retryAfter * Math.pow(1.5, tries))));
  }

  /** How many times a message asks again by itself. */
  function bound(p, o) {
    return (o && o.tries) || (p.preparing ? PREPARE_TRIES : MAX_TRIES);
  }

  function el(tag, cls, text) {
    var x = document.createElement(tag);
    if (cls) x.className = cls;
    if (text !== undefined && text !== null) x.textContent = text;
    return x;
  }

  function clock(s) { return Math.floor(s / 60) + ":" + ("0" + (s % 60)).slice(-2); }

  function sentence(p) {
    var b = p.because ? p.because.charAt(0).toUpperCase() + p.because.slice(1) + "." : "";
    return b || p.detail;
  }

  /** The calm message in host; the countdown follows the server's Retry-After; tries again by itself up to three times. */
  function render(host, p, o) {
    o = o || {};
    if (!host) return;
    if (host.__busyTimer) clearInterval(host.__busyTimer);
    if (Date.now() - (host.__busyAt || 0) > 300000) host.__busyTries = 0;      // a refusal long after the last one starts afresh
    host.__busyAt = Date.now();
    var tries = host.__busyTries || 0;
    var most = bound(p, o);
    var auto = o.auto !== false && typeof o.retry === "function" && tries < most;
    var total = backoff(p, tries), left = total;
    host.textContent = "";
    var card = el("div", "busy-card");
    card.setAttribute("role", "status");
    card.setAttribute("aria-live", "polite");
    card.setAttribute("data-busy", p.code);
    var ring = el("div", "busy-ring");
    var ns = "http://www.w3.org/2000/svg";
    var svg = document.createElementNS(ns, "svg");
    svg.setAttribute("viewBox", "0 0 46 46");
    svg.setAttribute("aria-hidden", "true");
    var r = 19, len = 2 * Math.PI * r;
    [["busy-track", 0], ["busy-arc", 0]].forEach(function (c) {
      var ci = document.createElementNS(ns, "circle");
      ci.setAttribute("cx", "23"); ci.setAttribute("cy", "23"); ci.setAttribute("r", String(r));
      ci.setAttribute("class", c[0]);
      if (c[0] === "busy-arc") { ci.style.strokeDasharray = String(len); ci.style.strokeDashoffset = "0"; }
      svg.appendChild(ci);
    });
    var arc = svg.lastChild;
    var count = el("span", null, clock(left));
    ring.appendChild(svg);
    ring.appendChild(count);
    var body = el("div", "busy-body");
    body.appendChild(el("b", "busy-title", p.title));
    var text = el("p", "busy-text");
    body.appendChild(text);
    var actions = el("div", "busy-actions");
    var now = el("button", "btn-pill btn-accent", "Try now");
    now.type = "button";
    now.setAttribute("data-busy-try", "");
    actions.appendChild(now);
    var cancel = el("button", "btn-pill btn-ghost", "Cancel");
    cancel.type = "button";
    cancel.setAttribute("data-busy-cancel", "");
    if (typeof o.retry === "function") actions.appendChild(cancel); else now.hidden = true;
    if (o.cli) {
      var copy = el("button", "btn-pill btn-ghost", "Copy CLI line");
      copy.type = "button";
      copy.addEventListener("click", function () {
        if (navigator.clipboard) navigator.clipboard.writeText(o.cli).then(function () { copy.textContent = "Copied"; });
      });
      actions.appendChild(copy);
    }
    body.appendChild(actions);
    body.appendChild(el("small", "busy-ref", p.code + " · try again after " + total + " s"));
    card.appendChild(ring);
    card.appendChild(body);
    host.appendChild(card);

    function words() {
      text.textContent = "";
      text.appendChild(document.createTextNode(sentence(p) + " "));
      if (left > 0 && auto) {
        text.appendChild(document.createTextNode("We will try again in "));
        text.appendChild(el("b", null, left + " second" + (left === 1 ? "" : "s")));
        text.appendChild(document.createTextNode(o.keep ? "; " + o.keep : "."));
      } else if (left > 0) {
        text.appendChild(document.createTextNode("You can try again in "));
        text.appendChild(el("b", null, left + " second" + (left === 1 ? "" : "s")));
        text.appendChild(document.createTextNode("."));
      } else if (tries >= most && typeof o.retry === "function") {
        text.appendChild(document.createTextNode("We tried " + tries + " times and the server is still " + (p.preparing ? "preparing" : "busy")
          + "; try again when you are ready."));
      } else {
        text.appendChild(document.createTextNode("You can try again now."));
      }
      count.textContent = clock(Math.max(0, left));
      arc.style.strokeDashoffset = String(len * (1 - Math.max(0, left) / total));
    }
    function go() {
      clearInterval(host.__busyTimer);
      host.__busyTimer = null;
      host.__busyTries = tries + 1;
      now.disabled = true;
      cancel.disabled = true;
      text.textContent = "Trying again…";
      Promise.resolve(o.retry()).then(function () { if (!host.querySelector(".busy-card")) host.__busyTries = 0; });
    }
    now.addEventListener("click", function () { host.__busyTries = 0; tries = 0; go(); });
    cancel.addEventListener("click", function () {
      clearInterval(host.__busyTimer);
      host.__busyTimer = null;
      host.__busyTries = 0;
      if (typeof o.cancel === "function") { o.cancel(); return; }
      auto = false;
      left = 0;
      text.textContent = "Cancelled. Try now when you are ready.";
      cancel.hidden = true;
    });
    words();
    host.__busyTimer = setInterval(function () {
      if (!document.body.contains(card)) { clearInterval(host.__busyTimer); return; }
      left -= 1;
      if (left <= 0) {
        clearInterval(host.__busyTimer);
        host.__busyTimer = null;
        if (auto) { go(); return; }
        left = 0;
      }
      words();
    }, 1000);
  }

  /** Forgets the tries of host (a success). */
  function done(host) {
    if (!host) return;
    if (host.__busyTimer) clearInterval(host.__busyTimer);
    host.__busyTimer = null;
    host.__busyTries = 0;
  }

  /** The note a waiting fetch shows: in host when given (above what it holds), else the page's one status note. */
  function note(host, p, wait, tries, most) {
    var box = host ? host.querySelector(":scope > .busy-note") : document.getElementById("drishti-preparing");
    if (!box) {
      box = el("div", "busy-note" + (host ? "" : " busy-note-page"));
      box.setAttribute("role", "status");
      box.setAttribute("aria-live", "polite");
      if (host) host.insertBefore(box, host.firstChild); else { box.id = "drishti-preparing"; document.body.appendChild(box); }
    }
    box.setAttribute("data-busy", p.code);
    box.textContent = "";
    box.appendChild(el("b", null, p.title));
    box.appendChild(document.createTextNode(" " + (p.because ? p.because.charAt(0).toUpperCase() + p.because.slice(1) + ". " : "")
      + "Asking again in " + wait + " second" + (wait === 1 ? "" : "s") + " (" + tries + " of " + most + ")."));
  }

  function unnote(host) {
    var box = host ? host.querySelector(":scope > .busy-note") : document.getElementById("drishti-preparing");
    if (box && box.parentNode) box.parentNode.removeChild(box);
  }

  /**
   * window.fetch with the one preparing behaviour: a 503 whose problem is "preparing … ask again" (DRS-1024, ENG-5025) shows a calm note and
   * is asked again with a growing wait, at most PREPARE_TRIES times; any other answer (and the last preparing one) resolves as fetch's would,
   * so the page shows its own result or the server's words. A refused ask did no work, so asking again is safe for any method.
   * o = { host, tries }.
   */
  function preparingFetch(url, init, o) {
    o = o || {};
    var tries = 0;
    function once() {
      return fetch(url, init).then(function (r) {
        if (r.status !== 503) { unnote(o.host); return r; }
        return r.clone().json().then(problem, function () { return null; }).then(function (p) {
          var most = p ? bound(p, o) : 0;
          if (!p || !p.preparing || tries >= most) { unnote(o.host); return r; }
          var wait = backoff(p, tries);
          tries += 1;
          note(o.host, p, wait, tries, most);
          return new Promise(function (res) { setTimeout(res, wait * 1000); }).then(once);
        });
      });
    }
    return once();
  }

  window.Drishti.Busy = { problem: problem, render: render, done: done, fetch: preparingFetch };
})();
