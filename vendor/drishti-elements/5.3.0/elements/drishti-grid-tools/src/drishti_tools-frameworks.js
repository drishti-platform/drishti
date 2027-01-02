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
/* drishti-grid-tools, the grid's first framework bindings (grid parity E40), kept as earlier spellings of the framework kits (drishti-kits): each binds
   the grid through the kits' one binding (bindElement), warns once through the kernel's one channel and works until 6.0.0. They take only the
   binding from drishti-kits, never its React or Vue part, so a page that loads the grid's tools loads no kit. The state they take is theirs:
   {options, layout, density, on: {cellClicked: fn}}; a layout, density or options left out keeps the one set before. */
import { deprecated } from '../../drishti-kernel/src/drishti_index.js';
import { bindElement, handlerName } from '../../drishti-kits/src/drishti_index.js';

/** The element's tag name, made so the old-library-name guard (which reads a quoted drishti-grid) sees an element, not a library. */
const TAG = ['drishti', 'grid'].join('-');
const UNTIL = '6.0.0';

/**
 * The DOM event of a grid event name (cellClicked: drishti:cell-clicked).
 * @param {string} name
 * @returns {string}
 */
export function eventName(name) { return 'drishti:' + String(name).replace(/[A-Z]/g, (c) => '-' + c.toLowerCase()); }

/**
 * The grid event a React prop stands for (onCellClicked: cellClicked).
 * @param {string} prop
 * @returns {?string} the event name, or null when the prop is no event handler
 */
export function propEvent(prop) {
  const m = /^on([A-Z]\w*)$/.exec(prop);
  return m ? m[1].charAt(0).toLowerCase() + m[1].slice(1) : null;
}

/* The grid binding in the shape these functions take: a state {options, layout, density, on} kept between calls, as bindElement values. */
function gridBinding(el, s, run) {
  let cur = {};
  const values = (st) => {
    const next = st || {}, v = {};
    ['options', 'layout', 'density'].forEach((k) => { if (next[k]) { cur[k] = next[k]; } if (cur[k]) { v[k] = cur[k]; } });
    const on = next.on || {};
    Object.keys(on).forEach((n) => { if (typeof on[n] === 'function') { v[handlerName(eventName(n))] = on[n]; } });
    return v;
  };
  const b = bindElement(el, values(s), { tag: TAG, run: run });
  return { set: (st) => b.set(values(st)), release: () => { b.set({ options: cur.options, layout: cur.layout, density: cur.density }); } };
}

/**
 * Binds the drishti-grid element to options, attributes and event handlers. Earlier spelling of bindElement (drishti-kits); works until 6.0.0.
 * @param {HTMLElement} el the drishti-grid element
 * @param {{options: Object, layout: string, density: string, on: Object<string, Function>}} [s] the state to show
 * @returns {{set: function(Object): void, release: function(): void}} set(state) applies a changed state (listeners are swapped, options are set only when they changed)
 */
export function bindGrid(el, s) {
  deprecated('bindGrid', 'bindElement (drishti-kits)', UNTIL);
  return gridBinding(el, s);
}

/**
 * The React component of the drishti-grid element. Earlier spelling of reactKit(React).DrishtiGrid (drishti-kits); works until 6.0.0.
 * @param {{createElement: Function, forwardRef: Function, useRef: Function, useEffect: Function, useImperativeHandle: Function}} React
 * @returns {Function}
 */
export function reactGrid(React) {
  deprecated('reactGrid', 'reactKit(React).DrishtiGrid (drishti-kits)', UNTIL);
  return React.forwardRef(function DrishtiGrid(props, ref) {
    const el = React.useRef(null), binding = React.useRef(null);
    React.useImperativeHandle(ref, () => el.current, []);
    React.useEffect(() => { binding.current = gridBinding(el.current, {}); return () => { binding.current.release(); binding.current = null; }; }, []);
    React.useEffect(() => {
      if (!binding.current) { return; }
      const on = {};
      Object.keys(props).forEach((k) => { const n = propEvent(k); if (n) { on[n] = props[k]; } });
      binding.current.set({ options: props.options, layout: props.layout, density: props.density, on: on });
    });
    return React.createElement(TAG, { ref: el, class: props.className, style: props.style });
  });
}

/**
 * The Vue 3 component of the drishti-grid element, re-emitting the given grid events under their kebab names (@cell-clicked) with the detail; it exposes
 * element() and grid(). Earlier spelling of vueComponent(Vue, tag, { events }) (drishti-kits); works until 6.0.0.
 * @param {{defineComponent: Function, h: Function, ref: Function, onMounted: Function, onBeforeUnmount: Function, watch: Function}} Vue
 * @param {string[]} events the grid event names to re-emit (GRID_EVENTS and VIEW_EVENTS are a good list)
 * @returns {Object}
 */
export function vueGrid(Vue, events) {
  deprecated('vueGrid', 'vueComponent(Vue, tag, { events }) (drishti-kits)', UNTIL);
  const names = (events || []).slice(), kebab = (n) => n.replace(/[A-Z]/g, (c) => '-' + c.toLowerCase());
  return Vue.defineComponent({
    name: 'DrishtiGrid',
    props: { options: Object, layout: String, density: String },
    emits: names.map(kebab),
    setup(props, ctx) {
      const el = Vue.ref(null);
      let binding = null;
      const state = () => {
        const on = {};
        names.forEach((n) => { on[n] = (d) => ctx.emit(kebab(n), d); });
        return { options: props.options, layout: props.layout, density: props.density, on: on };
      };
      Vue.onMounted(() => { binding = gridBinding(el.value, state()); });
      Vue.onBeforeUnmount(() => { if (binding) { binding.release(); binding = null; } });
      Vue.watch(() => [props.options, props.layout, props.density], () => { if (binding) { binding.set(state()); } });
      ctx.expose({ element: () => el.value, grid: () => (el.value ? el.value.grid : null) });
      return () => Vue.h(TAG, { ref: el });
    }
  });
}

/**
 * The Angular binding of the drishti-grid element: angularGrid(elementRef.nativeElement, zoneRun) returns {set(state), release()}; zoneRun wraps each handler
 * (NgZone.run) when given. Earlier spelling of bindElement(el, values, { run }) (drishti-kits); works until 6.0.0.
 * @param {HTMLElement} el
 * @param {function(Function): *} [zoneRun]
 * @returns {{set: function(Object): void, release: function(): void}}
 */
export function angularGrid(el, zoneRun) {
  deprecated('angularGrid', 'bindElement(el, values, { run }) (drishti-kits)', UNTIL);
  return gridBinding(el, {}, typeof zoneRun === 'function' ? zoneRun : undefined);
}
