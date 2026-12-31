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
/* The prose of contract 1.5 (a document the server parsed from Markdown) and the image: blocks drawn by their `is` (heading, para, list, code, quote, table, rule,
   image) from spans (em, strong, strike, code, br, a link, a route, a picture). The painter draws nodes it makes itself, with textContent and setAttribute only:
   no HTML ever arrives and none is made. A link goes only to http, https, mailto or an anchor of the document; any other address is dropped and its words stay;
   a route is the host's (routeLink). */
import { h } from '../../drishti-kernel/src/drishti_index.js';
import { formatCount } from '../../drishti-values/src/drishti_index.js';
import { say, safeHref } from '../../drishti-views-core/src/drishti_index.js';
import { routeLink } from './drishti_pages-links.js';
import { asList as list } from '../../drishti-kernel/src/drishti_index.js';

const LINK_OK = /^(?:https?:|mailto:|#)/i;
const IMG_OK = /^(?:https?:\/\/|\/(?!\/)|\.\/|data:image\/(?:png|jpe?g|gif|webp);base64,)/i;

/** An image's address when it is safe to put in an img, or null. */
const imageUrl = (v) => (v && typeof v.url === 'string' && IMG_OK.test(v.url.replace(/[\u0000- ]/g, '')) ? v.url : null);

/** An img from an ImageView and its alternative text, or the words alone when there is no picture to show. */
export function imageEl(doc, view, alt, cls) {
  const url = imageUrl(view);
  if (!url) { return h(doc, 'span', { cls: 'dv-img-alt', text: alt }); }
  const img = h(doc, 'img', { cls: cls || null, attrs: { src: url, alt: alt, loading: 'lazy', width: Number.isInteger(view.width) ? view.width : null, height: Number.isInteger(view.height) ? view.height : null } });
  return img;
}

class Doc {
  constructor(ctx, root) { this.ctx = ctx; this.doc = ctx.doc; this.root = root; this.anchors = new Map(); }

  /** The element id of an anchor of this document (one per panel). */
  idOf(anchor) {
    if (!this.anchors.has(anchor)) { this.anchors.set(anchor, this.ctx.uid('pa-' + anchor)); }
    return this.anchors.get(anchor);
  }

  spans(spans) {
    const doc = this.doc;
    return list(spans).filter((s) => s && typeof s === 'object').map((s) => {
      if (s.br === true) { return h(doc, 'br'); }
      const words = s.text === null || s.text === undefined ? '' : String(s.text);
      let node = s.image && typeof s.image === 'object' ? imageEl(doc, s.image, words, 'dv-prose-img') : doc.createTextNode(words);
      [['code', 'code'], ['strike', 's'], ['em', 'em'], ['strong', 'strong']].forEach(([key, tag]) => { if (s[key] === true) { node = h(doc, tag, {}, [node]); } });
      if (s.route && typeof s.route === 'object') { return routeLink(this.ctx, s.route, node); }
      if (typeof s.href === 'string' && LINK_OK.test(s.href.trim())) { return this.link(s.href.trim(), node); }
      return node;
    });
  }

  link(href, node) {
    const doc = this.doc;
    if (href[0] === '#') {
      const a = h(doc, 'a', { cls: 'dv-link', attrs: { href: href }, on: { click: (e) => { e.preventDefault(); this.jump(href.slice(1)); } } }, [node]);
      return a;
    }
    return h(doc, 'a', { cls: 'dv-link dv-ext', attrs: { href: safeHref(href) || href, rel: 'noopener noreferrer nofollow', target: /^https?:/i.test(href) ? '_blank' : null } }, [node]);
  }

  /** A link to an anchor of this document scrolls to its heading (inside the view's own root, never the page's address). */
  jump(anchor) {
    const id = this.anchors.get(anchor), el = id ? this.root.querySelector('[id="' + id + '"]') : null;
    if (el) { el.setAttribute('tabindex', '-1'); el.focus({ preventScroll: true }); if (typeof el.scrollIntoView === 'function') { el.scrollIntoView({ block: 'start' }); } }
  }

  blocks(blocks, into) {
    list(blocks).forEach((b) => { if (b && typeof b === 'object') { const n = this.block(b); if (n) { into.appendChild(n); } } });
    return into;
  }

  block(b) {
    const doc = this.doc;
    switch (b.is) {
      case 'heading': {
        const level = Math.max(1, Math.min(6, Number.isInteger(b.level) ? b.level : 2));
        const el = h(doc, 'h' + level, { cls: 'dv-prose-h', attrs: { id: typeof b.anchor === 'string' && b.anchor ? this.idOf(b.anchor) : null } });
        this.spans(b.spans).forEach((n) => el.appendChild(n));
        return el;
      }
      case 'para': { const p = h(doc, 'p'); this.spans(b.spans).forEach((n) => p.appendChild(n)); return p; }
      case 'list': {
        const ol = b.ordered === true, el = h(doc, ol ? 'ol' : 'ul', { attrs: { start: ol && Number.isInteger(b.start) && b.start !== 1 ? b.start : null } });
        list(b.items).forEach((item) => el.appendChild(this.blocks(item, h(doc, 'li'))));
        return el;
      }
      case 'code': return h(doc, 'pre', { cls: 'dv-prose-code', attrs: { tabindex: '0', 'data-lang': b.lang || null } }, [h(doc, 'code', { text: String(b.text === undefined || b.text === null ? '' : b.text) })]);
      case 'quote': return this.blocks(b.blocks, h(doc, 'blockquote'));
      case 'rule': return h(doc, 'hr');
      case 'table': return this.table(b);
      case 'image': return h(doc, 'p', {}, [imageEl(doc, b.image || {}, spanText(b.spans) || String(b.text || ''), 'dv-prose-img')]);
      default: return null;
    }
  }

  table(b) {
    const doc = this.doc, cols = list(b.columns), align = (i) => { const a = cols[i] && cols[i].align; return a === 'left' || a === 'right' || a === 'center' ? 'dv-al-' + a : null; };
    const head = h(doc, 'tr', {}, cols.map((c, i) => { const th = h(doc, 'th', { cls: align(i), attrs: { scope: 'col' } }); this.spans(c && c.spans).forEach((n) => th.appendChild(n)); return th; }));
    const rows = list(b.rows).map((r) => h(doc, 'tr', {}, list(r).map((cell, i) => { const td = h(doc, 'td', { cls: align(i) }); this.spans(cell).forEach((n) => td.appendChild(n)); return td; })));
    return h(doc, 'div', { cls: 'dv-prose-tbl', attrs: { tabindex: '0', role: 'region', 'aria-label': say(this.ctx.messages, 'dataTable') } },
      [h(doc, 'table', {}, [h(doc, 'thead', {}, [head]), h(doc, 'tbody', {}, rows)])]);
  }
}

const spanText = (spans) => list(spans).map((s) => (s && s.text) || '').join('');

/** The painter of the kind prose. */
export function proseKind(body, panel, ctx) {
  const d = panel.data || {}, doc = ctx.doc, art = h(doc, 'article', { cls: 'dv-prose', attrs: { 'data-drawn': '' } }), D = new Doc(ctx, art);
  const toc = list(d.toc).filter((t) => t && typeof t.anchor === 'string');
  if (toc.length) {
    art.appendChild(h(doc, 'nav', { cls: 'dv-prose-toc', attrs: { 'aria-label': say(ctx.messages, 'contents') } }, [h(doc, 'ul', {}, toc.map((t) => h(doc, 'li', { cls: 'dv-toc-' + (Number.isInteger(t.level) ? t.level : 2) },
      [D.link('#' + t.anchor, String(t.text === undefined ? '' : t.text))])))]));
  }
  toc.forEach((t) => D.idOf(t.anchor));
  D.blocks(d.blocks, art);
  if (Number.isInteger(d.more) && d.more > 0) { art.appendChild(h(doc, 'p', { cls: 'dv-more', text: say(ctx.messages, 'moreRows', { count: formatCount(d.more) }) })); }
  body.appendChild(art);
  return { dispose() { art.remove(); } };
}

/** The painter of the kind image: the picture the host resolved (never an address of the Sutra's), its caption, and a route link around it; without a picture, its alt words. */
export function imageKind(body, panel, ctx) {
  const d = panel.data || {}, doc = ctx.doc, fit = ['contain', 'cover', 'none'].indexOf(d.fit) >= 0 ? d.fit : 'contain';
  const alt = typeof d.alt === 'string' ? d.alt : '', pic = imageEl(doc, d.image, alt, 'dv-img-' + fit);
  const fig = h(doc, 'figure', { cls: 'dv-image', attrs: { 'data-drawn': '', 'data-fit': fit } }, [d.link && typeof d.link === 'object' && alt ? routeLink(ctx, d.link, pic, { label: alt }) : pic]);
  if (d.caption) { fig.appendChild(h(doc, 'figcaption', { text: String(d.caption) })); }
  body.appendChild(fig);
  return { dispose() { fig.remove(); } };
}
