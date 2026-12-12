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
/* A route link of the pages part: a RouteRef ({route?, args?, target?}) handed to the host and never turned into an address here. With the host's links.route(ref) an
   address, it is an anchor to it (a click still raises the cancelable route event); without, a button that raises the route event, which the host answers by navigating. */
import { h, buttonEl } from '../../drishti-kernel/src/drishti_index.js';

/**
 * @param {Object} ctx the painter's context (doc, routeHref, route)
 * @param {Object} ref the RouteRef
 * @param {(Node|string)} content
 * @param {{cls?: string, label?: string}} [o]
 * @returns {HTMLElement}
 */
export function routeLink(ctx, ref, content, o) {
  o = o || {};
  const doc = ctx.doc, href = ctx.routeHref(ref), attrs = { 'aria-label': o.label || null, 'data-route': ref && ref.route ? ref.route : null };
  if (href) {
    const a = h(doc, 'a', { cls: 'dv-link ' + (o.cls || ''), attrs: Object.assign({ href: href }, attrs, ref && ref.target === 'new' ? { target: '_blank', rel: 'noopener noreferrer' } : {}) }, [content]);
    a.addEventListener('click', (e) => { if (!ctx.route(ref)) { e.preventDefault(); } });
    return a;
  }
  return buttonEl(doc, { cls: 'dv-link dv-link-button ' + (o.cls || ''), attrs: attrs, on: { click: () => ctx.route(ref) } }, [content]);
}
