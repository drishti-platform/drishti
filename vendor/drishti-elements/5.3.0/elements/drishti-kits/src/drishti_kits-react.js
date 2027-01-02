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
/* drishti-kits, React: a component per Elements custom element. React is the application's own: reactKit(React) takes it, so Elements ships no copy
   of React and imports none (a peer, never bundled). Each component draws the custom element with its attributes in the markup (a server-drawn
   page has them; an attribute the element reads once is there when it joins the page) and binds the rest after the first render through bindElement:
   properties (options, data, rows ...) set when they changed, on<Name> handlers as listeners of drishti:<name>, className's classes. The ref is the
   element itself. A part of drishti-kits (Drishti.elements.kits_react): a page with no React never loads it. reactCellRenderer, reactCellEditor
   and reactHeaderRenderer give the grid's own hooks (a column's cellRenderer and headerRenderer, the editors option) a React component;
   useHostMenu gives its menuItems option from the component's newest state. */
import { KIT_ELEMENTS, bindElement, kitElement, markupAttributes, passedAttributes, camelName, componentCell, componentHeader, componentEditor, hostMenu } from './drishti_index.js';

/**
 * The props a React component gives the element it draws: the ref, the element's attributes among the props (true as present, false or null
 * left out), style, and data-*, aria-* and the plain HTML attributes with primitive values (passedAttributes). className is not among them: the
 * binding adds and takes off its classes, so React never overwrites the classes the element gives itself.
 * @param {Object} props
 * @param {?KitElement} spec
 * @param {Object} ref
 * @returns {Object}
 */
export function reactMarkup(props, spec, ref) {
  const p = props || {};
  return Object.assign({ ref: ref }, markupAttributes(p, spec), passedAttributes(p));
}

/**
 * The React component of one custom element (its tag, or the tag a page registered it under with define({ tag })). Props: the element's
 * attributes (camelCase or as written: asOf or as-of) and properties, onName handlers called with (detail, event), className, style,
 * id, data-* and aria-*. The ref is the element (ref.current.grid, .chart ... once onReady fired).
 * @param {{createElement: Function, forwardRef: Function, useRef: Function, useEffect: Function, useImperativeHandle: Function}} React
 * @param {string} tag
 * @param {string} [contractOf] the tag whose contract to use when tag is another name for it
 * @returns {Function}
 */
export function reactComponent(React, tag, contractOf) {
  const spec = kitElement(contractOf || tag);
  const C = React.forwardRef(function DrishtiElement(props, ref) {
    const el = React.useRef(null), binding = React.useRef(null);
    React.useImperativeHandle(ref, () => el.current, []);
    React.useEffect(() => {
      binding.current = bindElement(el.current, {}, { tag: contractOf || tag });
      return () => { binding.current.release(); binding.current = null; };
    }, []);
    React.useEffect(() => { if (binding.current) { binding.current.set(props); } });
    return React.createElement(tag, reactMarkup(props, spec, el), props.children);
  });
  C.displayName = spec ? spec.name : camelName('-' + tag);
  return C;
}

/**
 * Every Elements custom element as a React component, by its component name (DrishtiGrid, DrishtiChart, DrishtiSelect, ElementsView ...), and
 * component(tag) for another tag. React is the application's own copy.
 * @param {{createElement: Function, forwardRef: Function, useRef: Function, useEffect: Function, useImperativeHandle: Function}} React
 * @returns {Object<string, Function>}
 */
export function reactKit(React) {
  const kit = { component: (tag, contractOf) => reactComponent(React, tag, contractOf) };
  KIT_ELEMENTS.forEach((e) => { kit[e.name] = reactComponent(React, e.tag); });
  return Object.freeze(kit);
}

/* The mount of a React component into a host: its own root (ReactDOM's createRoot); now draws it at once (flushSync, when given: an editor that
   takes focus), and the root is taken down after the current task, never while React draws. */
function reactMount(React, dom, Component, now) {
  return (host, props) => {
    const root = dom.createRoot(host), node = React.createElement(Component, props);
    if (now && typeof dom.flushSync === 'function') { dom.flushSync(() => root.render(node)); } else { root.render(node); }
    return () => { setTimeout(() => root.unmount(), 0); };
  };
}

/**
 * A grid column's cellRenderer that draws a React component in each cell, with props {value, text, row, pinned}:
 * { field: 'pnl', cellRenderer: reactCellRenderer(React, { createRoot }, PnlCell) }. Keep the component small: it is drawn once per cell shown.
 * @param {{createElement: Function}} React
 * @param {{createRoot: Function, flushSync?: Function}} dom createRoot of react-dom/client (flushSync of react-dom is not used here)
 * @param {*} Component a React component
 * @returns {function(KitCellContext): Node}
 */
export function reactCellRenderer(React, dom, Component) {
  return componentCell(reactMount(React, dom, Component, false)).render;
}

/**
 * A grid host editor that draws a React component, with props {value, row, column, label, initial, commit, cancel, setValue}: the grid's option
 * editors: { desk: reactCellEditor(React, { createRoot, flushSync }, DeskEditor) } and the column's editor: 'desk'. The component calls setValue
 * as the value changes and commit() to save; flushSync (of react-dom), when given, draws it before the grid gives it focus.
 * @param {{createElement: Function}} React
 * @param {{createRoot: Function, flushSync?: Function}} dom
 * @param {*} Component a React component
 * @returns {function(KitEditorContext): {getValue: function(): *, destroy: function(): void}}
 */
export function reactCellEditor(React, dom, Component) {
  return componentEditor(reactMount(React, dom, Component, true));
}

/**
 * A grid column's headerRenderer that draws a React component in the place of the heading's words, with props {label, column, sort}:
 * { field: 'pnl', headerRenderer: reactHeaderRenderer(React, { createRoot }, PnlHeader) }. The heading keeps its sort mark, menu button and
 * resize edge; a control of the component that should not sort the column stops its click (event.stopPropagation()).
 * @param {{createElement: Function}} React
 * @param {{createRoot: Function}} dom createRoot of react-dom/client
 * @param {*} Component a React component
 * @returns {function(KitHeaderContext): Node}
 */
export function reactHeaderRenderer(React, dom, Component) {
  return componentHeader(reactMount(React, dom, Component, false)).render;
}

/**
 * A React hook: the grid's menuItems option from the component's items, read again each time a menu opens, so the newest state, props and
 * callbacks are what the menus show and run; the answer stays the same object across renders. const menuItems = useHostMenu(React, { column:
 * [{ label: 'Chart this column', icon: '📈', run: (ctx) => chart(ctx.column), visible: (ctx) => numeric(ctx.column) }] }).
 * @param {{useRef: Function}} React
 * @param {KitMenuItems} items
 * @returns {{column: Array<KitMenuItem>, cell: Array<KitMenuItem>}}
 */
export function useHostMenu(React, items) {
  const latest = React.useRef(items);
  latest.current = items;
  const made = React.useRef(null);
  if (made.current === null) { made.current = hostMenu(() => latest.current); }
  return made.current;
}
