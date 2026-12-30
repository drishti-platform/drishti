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
/* drishti-kits, Vue 3: a component per Elements custom element. Vue is the application's own: vueKit(Vue) takes it, so Elements ships no copy of Vue
   and imports none (a peer, never bundled). Props are the element's attributes (camelCase) and properties; each event the element sends is emitted
   under its name without the prefix (drishti:change: @change; elements-view:painted: @painted) with its detail; any other @kebab-name listener listens
   to drishti:<kebab-name> (@cell-clicked on a grid). class is added and taken off by the binding, so the classes the element gives itself stay.
   The binding is the one of every kit: bindElement. A part of drishti-kits (Drishti.elements.kits_vue): a page with no Vue never loads it.
   vueCellRenderer, vueCellEditor and vueHeaderRenderer give the grid's own hooks (a column's cellRenderer and headerRenderer, the editors option)
   a Vue component; vueHostMenu gives its menuItems option from a ref, a reactive object or a getter. */
import { KIT_ELEMENTS, bindElement, kitElement, markupAttributes, camelName, handlerName, componentCell, componentHeader, componentEditor, hostMenu } from './drishti_index.js';

/**
 * The name a Vue component emits a DOM event under (drishti:cell-clicked: cell-clicked).
 * @param {string} event
 * @returns {string}
 */
export function vueEventName(event) { return String(event).replace(/^[a-z-]+:/, ''); }

/**
 * The Vue 3 component of one custom element. events: the DOM events to emit (default: the element's own, from the contract), each given as a
 * DOM event name (drishti:cell-clicked) or a camelCase event name (cellClicked). The component exposes element().
 * @param {{defineComponent: Function, h: Function, ref: Function, onMounted: Function, onBeforeUnmount: Function, watch: Function}} Vue
 * @param {string} tag
 * @param {{events?: Array<string>, contractOf?: string}} [opts]
 * @returns {Object}
 */
export function vueComponent(Vue, tag, opts) {
  const o = opts || {}, spec = kitElement(o.contractOf || tag);
  const keys = spec ? spec.properties.concat(spec.attributes.map(camelName)) : [];
  const events = (o.events || (spec ? spec.events : [])).filter((e) => e.indexOf('<') < 0)
    .map((e) => (e.indexOf(':') >= 0 ? e : 'drishti:' + String(e).replace(/[A-Z]/g, (c) => '-' + c.toLowerCase())));
  const props = {};
  keys.forEach((k) => { props[k] = null; });
  return Vue.defineComponent({
    name: spec ? spec.name : camelName('-' + tag),
    inheritAttrs: false,
    props: props,
    emits: events.map(vueEventName),
    setup(p, ctx) {
      const el = Vue.ref(null);
      let binding = null;
      const attrs = () => ctx.attrs || {};
      const values = () => {
        const v = {};
        keys.forEach((k) => { if (p[k] !== undefined && p[k] !== null) { v[k] = p[k]; } });
        events.forEach((e) => { v[handlerName(e)] = (d) => ctx.emit(vueEventName(e), d); });
        Object.keys(attrs()).forEach((k) => { const f = attrs()[k]; if (/^on[A-Z]/.test(k) && typeof f === 'function' && !(k in v)) { v[k] = (d) => f(d); } });
        const cls = attrs().class;
        if (cls) { v.className = typeof Vue.normalizeClass === 'function' ? Vue.normalizeClass(cls) : String(cls); }
        return v;
      };
      Vue.onMounted(() => { binding = bindElement(el.value, values(), { tag: o.contractOf || tag }); });
      Vue.onBeforeUnmount(() => { if (binding) { binding.release(); binding = null; } });
      Vue.watch(() => keys.map((k) => p[k]), () => { if (binding) { binding.set(values()); } });
      if (Vue.onUpdated) { Vue.onUpdated(() => { if (binding) { binding.set(values()); } }); }
      ctx.expose({ element: () => el.value });
      return () => {
        const passed = {};
        Object.keys(attrs()).forEach((k) => { if (!/^on[A-Z]/.test(k) && k !== 'class') { passed[k] = attrs()[k]; } });
        const slot = ctx.slots && ctx.slots.default;
        return Vue.h(tag, Object.assign(passed, markupAttributes(values(), spec), { ref: el }), slot ? slot() : undefined);
      };
    }
  });
}

/**
 * Every Elements custom element as a Vue 3 component, by its component name, and component(tag, opts) for another tag or another event list.
 * Register them with app.component(name, kit[name]) or import them where used.
 * @param {{defineComponent: Function, h: Function, ref: Function, onMounted: Function, onBeforeUnmount: Function, watch: Function}} Vue
 * @returns {Object<string, Object>}
 */
export function vueKit(Vue) {
  const kit = { component: (tag, opts) => vueComponent(Vue, tag, opts) };
  KIT_ELEMENTS.forEach((e) => { kit[e.name] = vueComponent(Vue, e.tag); });
  return Object.freeze(kit);
}

/* The mount of a Vue component into a host: Vue's render (no app per cell); with opts.app the component sees that application's context (its
   plugins, provide, components). */
function vueMount(Vue, Component, opts) {
  const app = opts && opts.app;
  return (host, props) => {
    const node = Vue.h(Component, props);
    if (app && app._context) { node.appContext = app._context; }
    Vue.render(node, host);
    return () => { Vue.render(null, host); };
  };
}

/**
 * A grid column's cellRenderer that draws a Vue component in each cell, with props {value, text, row, pinned}:
 * { field: 'pnl', cellRenderer: vueCellRenderer(Vue, PnlCell, { app }) }. Keep the component small: it is drawn once per cell shown.
 * @param {{h: Function, render: Function}} Vue
 * @param {*} Component a Vue component
 * @param {{app?: Object}} [opts] app: the application whose context the cells share
 * @returns {function(KitCellContext): Node}
 */
export function vueCellRenderer(Vue, Component, opts) {
  return componentCell(vueMount(Vue, Component, opts)).render;
}

/**
 * A grid host editor that draws a Vue component, with props {value, row, column, label, initial, commit, cancel, setValue}: the grid's option
 * editors: { desk: vueCellEditor(Vue, DeskEditor) } and the column's editor: 'desk'. The component calls setValue as the value changes and
 * commit() to save.
 * @param {{h: Function, render: Function}} Vue
 * @param {*} Component a Vue component
 * @param {{app?: Object}} [opts] app: the application whose context the editor shares
 * @returns {function(KitEditorContext): {getValue: function(): *, destroy: function(): void}}
 */
export function vueCellEditor(Vue, Component, opts) {
  return componentEditor(vueMount(Vue, Component, opts));
}

/**
 * A grid column's headerRenderer that draws a Vue component in the place of the heading's words, with props {label, column, sort}:
 * { field: 'pnl', headerRenderer: vueHeaderRenderer(Vue, PnlHeader, { app }) }. The heading keeps its sort mark, menu button and resize edge.
 * @param {{h: Function, render: Function}} Vue
 * @param {*} Component a Vue component
 * @param {{app?: Object}} [opts] app: the application whose context the headings share
 * @returns {function(KitHeaderContext): Node}
 */
export function vueHeaderRenderer(Vue, Component, opts) {
  return componentHeader(vueMount(Vue, Component, opts)).render;
}

/**
 * The grid's menuItems option from a ref, a reactive object or a getter of the items, read again each time a menu opens:
 * menuItems: vueHostMenu(Vue, () => ({ cell: [{ label: 'Open the trade', run: (ctx) => open(ctx.rowId), disabled: () => !canOpen.value }] })).
 * @param {{unref: Function, toValue?: Function}} Vue
 * @param {*} source a ref, a reactive object or a function answering the items (KitMenuItems)
 * @returns {{column: Array<KitMenuItem>, cell: Array<KitMenuItem>}}
 */
export function vueHostMenu(Vue, source) {
  return hostMenu(() => (typeof source === 'function' ? source() : (typeof Vue.toValue === 'function' ? Vue.toValue(source) : Vue.unref(source))));
}
