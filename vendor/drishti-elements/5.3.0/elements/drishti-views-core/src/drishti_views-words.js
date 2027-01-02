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
/* The kinds of words and figures: kv and provenance (label and value pairs), status (the values as toned chips), metric (one large
   figure, its change, its unit and caption), markdown (text in a basic markup: headings, emphasis, code, lists, links; built as DOM
   nodes, never HTML), links (related things, each with its badge and status) and timeline (dated events, in the producer's order). Every figure is
   the producer's text; nothing is formatted or computed here. A kind whose cells keep their count updates them in place (the live path). */
import { h, tx } from '../../drishti-kernel/src/drishti_index.js';
import { formatCount } from '../../drishti-values/src/drishti_index.js';
import { sparkline } from '../../drishti-visual/src/drishti_index.js';
import { defineKind } from './drishti_views-kinds.js';
import { drawCell, updateCell, linkTo, safeHref, toneClass, say } from './drishti_views-cells.js';
import { marksOf, clickable } from './drishti_views-state.js';
import { inertText, inertLink } from './drishti_views-inert-text.js';
import { asList as list } from '../../drishti-kernel/src/drishti_index.js';

/** The words of the link statuses (a status outside them is drawn as its own word). */
export const LINK_STATUS = Object.freeze({ resolved: 'resolved', pending: 'pending', missing: 'missing', denied: 'no access', inactive: 'inactive' });


/** "Sutra <name> v<N>[ rest]" of a provenance Layout field: its words, or null. */
function sutraWords(c) {
  const w = c && c.label === 'Layout' && typeof c.text === 'string' ? c.text.split(' ') : [];
  return w.length >= 3 && w[0] === 'Sutra' && /^v\d+$/.test(w[2]) ? w : null;
}

/** The Sutra of a provenance field drawn as a link when the host answers an address (options.links.sutra), else null (the text is drawn). */
function sutraCell(ctx, c, panel) {
  const w = sutraWords(c), href = w ? ctx.sutraHref(w[1], w[2].slice(1), panel.ref || ctx.viewRef()) : null;
  if (!w || !href) { return null; }
  const a = h(ctx.doc, 'a', { cls: 'dv-link dv-sutra', text: w[1] + ' ' + w[2], attrs: { href: href, title: say(ctx.messages, 'openSutra') } });
  a.addEventListener('click', () => ctx.emit('sutra', { name: w[1], version: w[2].slice(1) }));
  return h(ctx.doc, 'span', { cls: 'dv-cell' }, ['Sutra ', a, w.length > 3 ? ' ' + w.slice(3).join(' ') : '']);
}

/** The connector of a provenance Source field ("<name>[, gen N]") drawn as a link when the host answers an address (options.links.connector), else null. */
function sourceCell(ctx, c, panel) {
  const w = c && c.label === 'Source' && typeof c.text === 'string' ? /^(.+?)(, gen \d+)?$/.exec(c.text) : null, href = w ? ctx.connectorHref(w[1], panel.ref || ctx.viewRef()) : null;
  return href ? h(ctx.doc, 'span', { cls: 'dv-cell' }, [h(ctx.doc, 'a', { cls: 'dv-link dv-connector', text: w[1], attrs: { href: href, title: say(ctx.messages, 'openConnector') } }), w[2] || '']) : null;
}

/* ---- kv, provenance and status: label and value pairs in a description list ---- */
function fieldsKind(chips, prov) {
  return {
    paint(body, panel, ctx) {
      const doc = ctx.doc, dl = h(doc, 'dl', { cls: 'dv-kv' + (chips ? ' dv-kv-status' : '') });
      let nodes = [];
      const draw = (fields) => {
        while (dl.firstChild) { dl.removeChild(dl.firstChild); }
        nodes = fields.map((c) => {
          const dd = h(doc, 'dd', {}, [(prov && (sutraCell(ctx, c, panel) || sourceCell(ctx, c, panel))) || drawCell(ctx, c, 'span')]);
          if (chips) { dd.firstChild.classList.add('dv-chip'); }
          dl.append(h(doc, 'dt', { text: c && typeof c.label === 'string' ? c.label : '' }), dd);
          return dd.firstChild;
        });
      };
      draw(list(panel.data.fields));
      body.appendChild(dl);
      clickable(ctx, dl, panel, 'point-click', 0, marksOf(panel)[0]);            // the record is one mark (contract 1.2)
      return {
        update(p) {
          const fields = list(p.data && p.data.fields);
          const same = fields.length === nodes.length && fields.every((c, i) => (c && c.label) === dl.children[i * 2].textContent);
          if (!same || (prov && fields.some((c) => sutraWords(c) || (c && c.label === 'Source')))) { draw(fields); return; }
          nodes = nodes.map((n, i) => { const m = updateCell(ctx, n, fields[i]); if (chips) { m.classList.add('dv-chip'); } return m; });
        },
        dispose() { dl.remove(); }
      };
    }
  };
}

/* ---- metric: one large figure ---- */
const metric = {
  paint(body, panel, ctx) {
    const doc = ctx.doc, d = panel.data;
    const box = h(doc, 'div', { cls: 'dv-metric' });
    const draw = (m) => {
      while (box.firstChild) { box.removeChild(box.firstChild); }
      const value = drawCell(ctx, m.value, 'span');
      value.classList.add('dv-metric-value');
      const vl = m.value && typeof m.value.label === 'string' && m.value.label ? m.value.label : '';
      if (vl) { box.append(h(doc, 'span', { cls: 'dv-metric-label', text: vl })); }
      const mv = m.value || {}, md = m.delta && typeof m.delta === 'object' ? m.delta : null;
      box.setAttribute('role', 'group');
      if (Array.isArray(m.spark) && m.spark.length) { box.setAttribute('data-spark', m.spark.join(',')); } else { box.removeAttribute('data-spark'); }      // contract 1.7: what the series was, to see a change on a live patch
      box.setAttribute('aria-label', (panel.title || panel.id) + ': ' + (typeof mv.text === 'string' ? mv.text : '') + (m.unit ? ' ' + m.unit : '') + (md ? ', ' + say(ctx.messages, 'change') + ' ' + (md.text || '') : ''));
      const line = h(doc, 'div', { cls: 'dv-metric-line' }, [value, typeof m.unit === 'string' && m.unit ? h(doc, 'span', { cls: 'dv-metric-unit', text: m.unit }) : null]);
      box.append(line);
      if (m.delta) { const dl = drawCell(ctx, m.delta, 'span'); dl.classList.add('dv-metric-delta'); box.append(dl); }
      const series = Array.isArray(m.spark) ? m.spark.filter((x) => typeof x === 'number' && isFinite(x)) : [];      // contract 1.7: the server's series, every point written
      if (series.length > 1) {
        const svg = sparkline(doc, series, undefined, 'dv');
        svg.setAttribute('preserveAspectRatio', 'none');
        svg.setAttribute('class', 'dv-spark dv-spark-m dv-metric-spark');
        svg.setAttribute('role', 'img');
        svg.setAttribute('aria-label', tx('from {x} to {x2}', { x: series[0], x2: series[series.length - 1] }));
        box.append(svg);
      }
      if (typeof m.caption === 'string' && m.caption) { box.append(h(doc, 'div', { cls: 'dv-metric-caption', text: m.caption })); }
    };
    draw(d);
    body.appendChild(box);
    clickable(ctx, box, panel, 'point-click', 0, marksOf(panel)[0]);            // the figure is one mark (contract 1.2)
    return {
      update(p) {
        const m = p.data || {}, v = box.querySelector('.dv-metric-value'), dl = box.querySelector('.dv-metric-delta');
        panel = p;
        if (!v || !!m.delta !== !!dl || (Array.isArray(m.spark) && m.spark.length ? m.spark.join(',') : '') !== (box.getAttribute('data-spark') || '') || !!box.querySelector('.dv-metric-label') !== !!(m.value && m.value.label) || (m.value && m.value.label)) { draw(m); return; }
        const was = v.textContent, wasDelta = dl ? dl.textContent : '';
        const nv = updateCell(ctx, v, m.value);
        nv.classList.add('dv-metric-value');
        if (ctx.flash && nv.textContent !== was) { ctx.flash(nv); }                      // a live tick: the figure that changed flashes once (reduced motion: none)
        if (dl) { const nd = updateCell(ctx, dl, m.delta); nd.classList.add('dv-metric-delta'); if (ctx.flash && nd.textContent !== wasDelta) { ctx.flash(nd); } }
      },
      dispose() { box.remove(); }
    };
  }
};

/* ---- markdown: a basic markup drawn as nodes ---- */
const INLINE = /(`[^`]+`)|(\*\*[^*]+\*\*)|(\*[^*]+\*|_[^_]+_)|(\[[^\]]+\]\([^)\s]+\))/;
const INLINE_INERT = /(`[^`]+`)|(\*\*[^*]+\*\*)|(\*[^*]+\*|_[^_]+_)|(\[[^\]]+\]\([^)\s]+\))|(!\[[^\]]*\]\([^)\s]+\))/;

/**
 * The inline parts of a line: code, strong, emphasis and links (an address an href may carry: http, https, mailto or relative;
 * anything else is drawn as text).
 * @param {Document} doc
 * @param {string} text
 * @param {{inert?: boolean}} [o] inert: nothing can act (see drishti_views-inert.js): a link is words and its target as text, an image a placeholder, a hidden character a token
 * @returns {Node[]}
 */
export function inlineNodes(doc, text, o) {
  const inert = !!(o && o.inert), re = inert ? INLINE_INERT : INLINE, txt = inert ? (t) => inertText(doc, t) : (t) => [doc.createTextNode(t)];
  const out = [];
  let rest = String(text);
  for (let guard = 0; rest && guard < 10000; guard++) {
    const m = re.exec(rest);
    if (!m) { txt(rest).forEach((n) => out.push(n)); break; }
    if (m.index) { txt(rest.slice(0, m.index)).forEach((n) => out.push(n)); }
    const t = m[0];
    if (m[1]) { out.push(h(doc, 'code', {}, inert ? inertText(doc, t.slice(1, -1)) : [doc.createTextNode(t.slice(1, -1))])); }
    else if (m[2]) { out.push(h(doc, 'strong', {}, inlineNodes(doc, t.slice(2, -2), o))); }
    else if (m[3]) { out.push(h(doc, 'em', {}, inlineNodes(doc, t.slice(1, -1), o))); }
    else if (inert) { out.push(inertLink(doc, t, !!m[5])); }
    else {
      const k = t.indexOf('](');
      const label = t.slice(1, k), href = safeHref(t.slice(k + 2, -1));
      out.push(href ? h(doc, 'a', { cls: 'dv-link dv-inline', attrs: { href: href, rel: 'noopener noreferrer' } }, inlineNodes(doc, label)) : doc.createTextNode(label));
    }
    rest = rest.slice(m.index + t.length);
  }
  return out;
}

/**
 * Text in the basic markup as nodes: # headings (drawn one level under the panel's title), paragraphs, - and 1. lists, ``` code
 * blocks, and the inline parts. No HTML is read: a tag in the text is text.
 * @param {Document} doc
 * @param {string} text
 * @param {{inert?: boolean}} [o] inert: as inlineNodes
 * @returns {DocumentFragment}
 */
export function markupNodes(doc, text, o) {
  const inert = !!(o && o.inert), code_ = (lines) => h(doc, 'pre', { cls: 'dv-md-code' }, [h(doc, 'code', {}, inert ? inertText(doc, lines.join('\n')) : [doc.createTextNode(lines.join('\n'))])]);
  const frag = doc.createDocumentFragment(), lines = String(text).replace(/\r\n?/g, '\n').split('\n');
  let para = [], listEl = null, code = null;
  const flush = () => { if (para.length) { frag.appendChild(h(doc, 'p', {}, inlineNodes(doc, para.join(' '), o))); para = []; } };
  for (const line of lines) {
    if (code) {
      if (/^```/.test(line)) { frag.appendChild(code_(code)); code = null; } else { code.push(line); }
      continue;
    }
    if (/^```/.test(line)) { flush(); listEl = null; code = []; continue; }
    const head = /^(#{1,3})\s+(.*)$/.exec(line), bullet = /^\s*[-*]\s+(.*)$/.exec(line), num = /^\s*\d+[.)]\s+(.*)$/.exec(line);
    if (head) { flush(); listEl = null; frag.appendChild(h(doc, 'h' + (head[1].length + 3), { cls: 'dv-md-h' }, inlineNodes(doc, head[2], o))); continue; }
    if (bullet || num) {
      flush();
      const tag = bullet ? 'ul' : 'ol';
      if (!listEl || listEl.tagName.toLowerCase() !== tag) { listEl = h(doc, tag, { cls: 'dv-md-list' }); frag.appendChild(listEl); }
      listEl.appendChild(h(doc, 'li', {}, inlineNodes(doc, (bullet || num)[1], o)));
      continue;
    }
    if (!line.trim()) { flush(); listEl = null; continue; }
    listEl = null;
    para.push(line.trim());
  }
  if (code) { frag.appendChild(code_(code)); }
  flush();
  return frag;
}

const markdown = {
  paint(body, panel, ctx) {
    const box = h(ctx.doc, 'div', { cls: 'dv-md' });
    box.appendChild(markupNodes(ctx.doc, typeof panel.data.text === 'string' ? panel.data.text : '', { inert: panel.data.inert === true }));
    body.appendChild(box);
    return { dispose() { box.remove(); } };
  }
};

/* ---- links: related things ---- */
const links = {
  paint(body, panel, ctx) {
    const doc = ctx.doc, ul = h(doc, 'ul', { cls: 'dv-links' });
    list(panel.data.links).forEach((it) => {          // a denied target is never a link; a missing one is
      it = it || {};
      const label = typeof it.label === 'string' ? it.label : '', text = typeof it.text === 'string' && it.text ? it.text : label;
      const name = it.link && typeof it.link === 'object' && it.status !== 'denied' ? linkTo(ctx, it.link, text) : h(doc, 'span', { cls: 'dv-links-text', text: text });
      const st = typeof it.status === 'string' && it.status && it.status !== 'resolved' ? h(doc, 'span', { cls: 'dv-chip dv-links-st dv-st-' + it.status, text: LINK_STATUS[it.status] || it.status }) : null;
      const badge = typeof it.badge === 'string' && it.badge ? h(doc, 'span', { cls: 'dv-tag', text: it.badge }) : null;
      ul.appendChild(h(doc, 'li', { cls: it.status ? 'dv-st-' + it.status : null }, [label && label !== text ? h(doc, 'span', { cls: 'dv-links-label', text: label }) : null, name, badge, st]));
    });
    if (!ul.children.length) { ul.appendChild(h(doc, 'li', { cls: 'dv-muted', text: say(ctx.messages, 'noLinks') })); }
    body.appendChild(ul);
    return { dispose() { ul.remove(); } };
  }
};

/* ---- timeline: dated events in the producer's order (the browser never sorts) ---- */
const timeline = {
  paint(body, panel, ctx) {
    const doc = ctx.doc, ol = h(doc, 'ol', { cls: 'dv-timeline' });
    const events = list(panel.data.events), marks = marksOf(panel);
    events.forEach((e) => {
      e = e || {};
      const li = h(doc, 'li', { cls: ['dv-tl-item', toneClass(e.tone)].filter(Boolean).join(' ') }, [
        h(doc, 'time', { cls: 'dv-tl-date', text: typeof e.date === 'string' ? e.date : '', attrs: { datetime: typeof e.date === 'string' ? e.date : null } }),
        h(doc, 'span', { cls: 'dv-tl-label', text: typeof e.label === 'string' ? e.label : '' }),
        typeof e.status === 'string' && e.status ? h(doc, 'span', { cls: 'dv-chip ' + toneClass(e.tone), text: e.status }) : null,
        typeof e.detail === 'string' && e.detail ? h(doc, 'span', { cls: 'dv-tl-detail', text: e.detail }) : null]);
      clickable(ctx, li, panel, 'point-click', marks.indexOf(e), e);                 // an event that carries effects (contract 1.2)
      ol.appendChild(li);
    });
    body.appendChild(ol);
    if (Number.isInteger(panel.data.more) && panel.data.more > 0) { body.appendChild(h(doc, 'p', { cls: 'dv-more', text: typeof panel.data.moreLabel === 'string' && panel.data.moreLabel ? panel.data.moreLabel : say(ctx.messages, 'moreEvents', { count: formatCount(panel.data.more) }) })); }
    return { dispose() { while (body.firstChild) { body.removeChild(body.firstChild); } } };
  }
};

defineKind('kv', fieldsKind(false));
defineKind('provenance', fieldsKind(false, true));
defineKind('status', fieldsKind(true));
defineKind('metric', metric);
defineKind('markdown', markdown);
defineKind('links', links);
defineKind('timeline', timeline);
