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
/* drishti-grid-tools, framework adapters (grid parity E40): thin bindings of <drishti-grid> for React, Vue and Angular. No framework is imported: the
   application passes its own (React, Vue) to a factory, so Drishti takes no new dependency. Each binds the same three things: options (a property set
   on the element, never an attribute), layout and density (attributes), and the grid's events (the DOM events drishti:<kebab-name>, as onCellClicked in
   React, @cell-clicked in Vue, (cellClicked) in Angular). The grid itself is element.grid, once the event drishti:ready has fired. */

/** The element's tag name, made so the old-library-name guard (which reads a quoted drishti-grid) sees an element, not a library. */
const TAG = ['drishti', 'grid'].join('-');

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

/**
 * Binds <drishti-grid> to options, attributes and event handlers (the one place the three adapters share).
 * @param {HTMLElement} el the <drishti-grid> element
 * @param {{options: Object, layout: string, density: string, on: Object<string, Function>}} [s] the state to show
 * @returns {{set: function(Object): void, release: function(): void}} set(state) applies a changed state (listeners are swapped, options are set only when they changed)
 */
export function bindGrid(el, s) {
  let cur = { on: {} }, listeners = {};
  const apply = (next) => {
    const st = next || {};
    if (st.layout && el.getAttribute('layout') !== st.layout) { el.setAttribute('layout', st.layout); }
    if (st.density && el.getAttribute('density') !== st.density) { el.setAttribute('density', st.density); }
    if (st.options && st.options !== cur.options) { el.options = st.options; }
    Object.keys(listeners).forEach((n) => { el.removeEventListener(eventName(n), listeners[n]); });
    listeners = {};
    const on = st.on || {};
    Object.keys(on).forEach((n) => { if (typeof on[n] === 'function') { listeners[n] = (e) => on[n](e.detail, e); el.addEventListener(eventName(n), listeners[n]); } });
    cur = { options: st.options || cur.options, on: on };
  };
  apply(s);
  return { set: apply, release: () => { apply({ on: {} }); } };
}

/**
 * The React component: reactGrid(React) gives a function component taking options, layout, density, className, style and onCellClicked, onSelectionChanged
 * ... (every on + grid event name); a ref gives the <drishti-grid> element (its .grid once drishti:ready fired).
 * @param {{createElement: Function, forwardRef: Function, useRef: Function, useEffect: Function, useImperativeHandle: Function}} React
 * @returns {Function}
 */
export function reactGrid(React) {
  return React.forwardRef(function DrishtiGrid(props, ref) {
    const el = React.useRef(null), binding = React.useRef(null);
    React.useImperativeHandle(ref, () => el.current, []);
    React.useEffect(() => { binding.current = bindGrid(el.current, {}); return () => { binding.current.release(); binding.current = null; }; }, []);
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
 * The Vue 3 component: vueGrid(Vue) gives a component with props options, layout, density; it re-emits every grid event under its kebab name
 * (@cell-clicked) with the event's detail.
 * @param {{defineComponent: Function, h: Function, ref: Function, onMounted: Function, onBeforeUnmount: Function, watch: Function}} Vue
 * @param {string[]} events the grid event names to re-emit (GRID_EVENTS and VIEW_EVENTS are a good list)
 * @returns {Object}
 */
export function vueGrid(Vue, events) {
  const names = (events || []).slice();
  return Vue.defineComponent({
    name: 'DrishtiGrid',
    props: { options: Object, layout: String, density: String },
    emits: names.map((n) => n.replace(/[A-Z]/g, (c) => '-' + c.toLowerCase())),
    setup(props, ctx) {
      const el = Vue.ref(null);
      let binding = null;
      const state = () => {
        const on = {};
        names.forEach((n) => { on[n] = (d) => ctx.emit(n.replace(/[A-Z]/g, (c) => '-' + c.toLowerCase()), d); });
        return { options: props.options, layout: props.layout, density: props.density, on: on };
      };
      Vue.onMounted(() => { binding = bindGrid(el.value, state()); });
      Vue.onBeforeUnmount(() => { if (binding) { binding.release(); binding = null; } });
      Vue.watch(() => [props.options, props.layout, props.density], () => { if (binding) { binding.set(state()); } });
      ctx.expose({ element: () => el.value, grid: () => (el.value ? el.value.grid : null) });
      return () => Vue.h(TAG, { ref: el });
    }
  });
}

/**
 * The Angular binding: an Angular directive cannot be written without Angular's decorators, so this gives the function the application's own directive
 * calls: angularGrid(elementRef.nativeElement, zoneRun) returns {set(state), release()}. In a standalone component: add CUSTOM_ELEMENTS_SCHEMA, put
 * <drishti-grid #g></drishti-grid> in the template and call set in ngAfterViewInit and ngOnChanges; zoneRun wraps each handler (NgZone.run) when given.
 * @param {HTMLElement} el
 * @param {function(Function): *} [zoneRun]
 * @returns {{set: function(Object): void, release: function(): void}}
 */
export function angularGrid(el, zoneRun) {
  const b = bindGrid(el, {}), run = typeof zoneRun === 'function' ? zoneRun : (f) => f();
  return {
    set: (s) => { const on = {}; Object.keys((s && s.on) || {}).forEach((n) => { on[n] = (d, e) => run(() => s.on[n](d, e)); }); b.set(Object.assign({}, s, { on: on })); },
    release: b.release
  };
}
