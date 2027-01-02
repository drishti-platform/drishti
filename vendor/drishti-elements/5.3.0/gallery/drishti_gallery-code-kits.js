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
/* The framework forms of an example, written from its descriptor (drishti_gallery-code.js prepares it and calls these): React with the React
   kit, Vue 3 with the Vue kit, Angular with the kit's standalone directives, Svelte 5 with the kit's components. Each binds the same values the
   plain form binds, printed by the same literal writer, and runs the descriptor's after (or a class's create) in the framework's own mount hook:
   React useEffect, Vue onMounted, Angular ngAfterViewInit, Svelte $effect. Nothing here is stored text. Drishti.gallery.codeKits. */
(function (root) {
  'use strict';

  const attrs = (m) => m.binds.filter((b) => b.kind === 'attr');
  const props = (m) => m.binds.filter((b) => b.kind === 'prop');
  const ons = (m) => m.binds.filter((b) => b.kind === 'on');
  const indent = (text, pad) => text.split('\n').map((l) => (l ? pad + l : l)).join('\n');
  const jsx = (v, T) => (typeof v === 'string' && v.indexOf('"') < 0 ? '"' + v + '"' : '{' + T.literal(v) + '}');
  const tagAttr = (b, T) => { const t = T.attributeText(b.value); return t === null ? '' : t === '' ? ' ' + b.attr : ' ' + b.attr + '=' + T.quoted(t); };

  /** React: the kit's component with props and on<Name> handlers; after and create in an effect on the element. */
  function react(m, G, T) {
    const N = T.namer(G), L = [];
    L.push("import * as React from 'react';");
    if (m.kind === 'class') {
      L.push('', ...T.dataLines(m, '// '), 'export function Example({ data }) {', '  const ref = React.useRef(null);', '  React.useEffect(() => {');
      if (m.options !== undefined) { L.push('    const options = ' + T.literal(m.options, N, '    ') + ';'); }
      L.push('    const create = ' + T.fnText(m.create, '    ') + ';', '    const made = create(ref.current, data' + (m.options !== undefined ? ', options' : '') + ');',
        '    return () => { if (made && made.destroy) { made.destroy(); } };', '  }, [data]);', '  return <div ref={ref} style={{ height: ' + m.height + ' }} />;', '}');
      return L.join('\n');
    }
    L.push("import { reactKit } from '@drishti/elements/kits/react';", '', 'const { ' + m.name + ' } = reactKit(React);   // once, at module level', '');
    T.dataLines(m, '// ').forEach((l) => L.push(l));
    L.push('export function Example({ data }) {');
    if (m.after) { L.push('  const ref = React.useRef(null);'); }
    props(m).forEach((b) => L.push('  const ' + b.name + ' = React.useMemo(() => (' + T.literal(b.value, N, '  ') + '), [data]);'));
    ons(m).forEach((b) => L.push('  const ' + b.name + ' = ' + T.fnText(b.value, '  ') + ';'));
    if (m.after) { L.push('  React.useEffect(() => {', '    const after = ' + T.fnText(m.after, '    ') + ';', '    after(ref.current, data);', '  }, [data]);'); }
    const p = attrs(m).filter((b) => T.attributeText(b.value) !== null).map((b) => b.name + (b.value === true ? '' : '=' + jsx(b.value, T)))
      .concat(props(m).map((b) => b.name + '={' + b.name + '}'), ons(m).map((b) => b.name + '={' + b.name + '}'), m.after ? ['ref={ref}'] : []);
    L.push('  return (', '    <' + m.name + (p.length ? '\n' + p.map((x) => '      ' + x).join('\n') + '\n    ' : ' ') + '/>', '  );', '}');
    return L.join('\n');
  }

  /** Vue 3: a single-file component with the kit's component; after and create in onMounted. */
  function vue(m, G, T) {
    const N = T.namer(G), S = [];
    if (m.kind === 'class') {
      S.push("import { onMounted, onBeforeUnmount, ref } from 'vue';", '', ...T.dataLines(m, '// '), 'const props = defineProps({ data: Object });', 'const host = ref(null);', 'let made = null;',
        'onMounted(() => {', '  const data = props.data;');
      if (m.options !== undefined) { S.push('  const options = ' + T.literal(m.options, N, '  ') + ';'); }
      S.push('  const create = ' + T.fnText(m.create, '  ') + ';', '  made = create(host.value, data' + (m.options !== undefined ? ', options' : '') + ');', '});',
        'onBeforeUnmount(() => { if (made && made.destroy) { made.destroy(); } });');
      return ['<script setup>', S.join('\n'), '</script>', '', '<template>', '  <div ref="host" style="height: ' + m.height + 'px"></div>', '</template>'].join('\n');
    }
    const need = (props(m).length ? ['computed'] : []).concat(m.after ? ['onMounted', 'ref'] : []);
    if (need.length) { S.push('import { ' + need.join(', ') + " } from 'vue';"); }
    S.push('// registered once: app.component(\'' + m.name + '\', vueKit(Vue).' + m.name + ')', '');
    T.dataLines(m, '// ').forEach((l) => S.push(l));
    S.push('const props = defineProps({ data: Object });');
    props(m).forEach((b) => S.push('const ' + b.name + ' = computed(() => { const data = props.data; return ' + T.literal(b.value, N, '') + '; });'));
    ons(m).forEach((b) => S.push('const ' + b.name + ' = ' + T.fnText(b.value, '') + ';'));
    if (m.after) { S.push('const el = ref(null);', 'const after = ' + T.fnText(m.after, '') + ';', 'onMounted(() => after(el.value.element(), props.data));'); }
    const a = attrs(m).map((b) => tagAttr(b, T)).join('') + props(m).map((b) => ' :' + b.name + '="' + b.name + '"').join('') +
      ons(m).map((b) => ' @' + b.local + '="' + b.name + '"').join('') + (m.after ? ' ref="el"' : '');
    return ['<script setup>', S.join('\n'), '</script>', '', '<template>', '  <' + m.name + a + ' />', '</template>'].join('\n');
  }

  /** Angular: a standalone component importing the kit's directive; own events as (drishtiName) outputs, the others through handlers. */
  function angular(m, G, T) {
    const N = T.namer(G), L = [];
    if (m.kind === 'class') {
      L.push("import { AfterViewInit, Component, ElementRef, Input, OnDestroy, ViewChild } from '@angular/core';", '', ...T.dataLines(m, '// '),
        '@Component({', "  selector: 'app-example',", '  standalone: true,', "  template: `<div #host style=\"height: " + m.height + "px\"></div>`,", '})',
        'export class ExampleComponent implements AfterViewInit, OnDestroy {', '  @Input() data: any;', "  @ViewChild('host') host!: ElementRef<HTMLElement>;", '  private made: any;',
        '  ngAfterViewInit(): void {', '    const data = this.data;');
      if (m.options !== undefined) { L.push('    const options = ' + T.literal(m.options, N, '    ') + ';'); }
      L.push('    const create = ' + T.fnText(m.create, '    ') + ';', '    this.made = create(this.host.nativeElement, data' + (m.options !== undefined ? ', options' : '') + ');', '  }',
        '  ngOnDestroy(): void { if (this.made && this.made.destroy) { this.made.destroy(); } }', '}');
      return L.join('\n');
    }
    const own = ons(m).filter((b) => b.own), other = ons(m).filter((b) => !b.own);
    const exportAs = m.name.charAt(0).toLowerCase() + m.name.slice(1);
    const tpl = '<' + m.tag + attrs(m).map((b) => tagAttr(b, T)).join('') + props(m).map((b) => ' [' + b.name + ']="' + b.name + '"').join('') +
      own.map((b) => ' (drishti' + b.name.slice(2) + ')="' + b.name + '($event)"').join('') + (other.length ? ' [handlers]="handlers"' : '') +
      (m.after ? ' #el="' + exportAs + '"' : '') + '></' + m.tag + '>';
    L.push("import { " + (m.after ? 'AfterViewInit, ' : '') + "Component, Input, OnInit" + (m.after ? ', ViewChild' : '') + " } from '@angular/core';",
      "import { " + m.name + " } from '@drishti/elements/kits/angular';", '');
    T.dataLines(m, '// ').forEach((l) => L.push(l));
    L.push('@Component({', "  selector: 'app-example',", '  standalone: true,', '  imports: [' + m.name + '],', '  template: `' + tpl + '`,', '})',
      'export class ExampleComponent implements OnInit' + (m.after ? ', AfterViewInit' : '') + ' {', '  @Input() data: any;');
    if (m.after) { L.push("  @ViewChild('el') el!: " + m.name + ';'); }
    props(m).forEach((b) => L.push('  ' + b.name + ': any;'));
    if (other.length) { L.push('  handlers: Record<string, Function> = {};'); }
    ons(m).forEach((b) => L.push('  ' + b.name + ' = ' + T.fnText(b.value, '  ') + ';'));
    L.push('  ngOnInit(): void {', '    const data = this.data;');
    props(m).forEach((b) => L.push('    this.' + b.name + ' = ' + T.literal(b.value, N, '    ') + ';'));
    if (other.length) { L.push('    this.handlers = { ' + other.map((b) => b.name + ': this.' + b.name).join(', ') + ' };'); }
    L.push('  }');
    if (m.after) { L.push('  ngAfterViewInit(): void {', '    const after = ' + T.fnText(m.after, '    ') + ';', '    after(this.el.element, this.data);', '  }'); }
    L.push('}');
    return L.join('\n');
  }

  /** Svelte 5: the kit's component with on<Name> callback props and bind:element; after and create in $effect. */
  function svelte(m, G, T) {
    const N = T.namer(G), S = [];
    if (m.kind === 'class') {
      S.push(...T.dataLines(m, '  // '), '  let { data } = $props();', '  let host = $state(null);', '  $effect(() => {', '    if (!host) { return; }');
      if (m.options !== undefined) { S.push('    const options = ' + T.literal(m.options, N, '    ') + ';'); }
      S.push('    const create = ' + T.fnText(m.create, '    ') + ';', '    const made = create(host, data' + (m.options !== undefined ? ', options' : '') + ');',
        '    return () => { if (made && made.destroy) { made.destroy(); } };', '  });');
      return ['<script>', S.join('\n'), '</script>', '', '<div bind:this={host} style="height: ' + m.height + 'px"></div>'].join('\n');
    }
    S.push("  import { " + m.name + " } from '@drishti/elements/kits/svelte';");
    T.dataLines(m, '  // ').forEach((l) => S.push(l));
    if (!props(m).some((b) => b.name === 'data')) { S.push('  let { data } = $props();'); }           // a tag whose own property is called data keeps the one name
    props(m).forEach((b) => S.push('  const ' + b.name + ' = $derived(' + T.literal(b.value, N, '  ') + ');'));
    ons(m).forEach((b) => S.push('  const ' + b.name + ' = ' + T.fnText(b.value, '  ') + ';'));
    if (m.after) { S.push('  let el = $state(null);', '  const after = ' + T.fnText(m.after, '  ') + ';', '  $effect(() => { if (el) { after(el, data); } });'); }
    const p = attrs(m).filter((b) => T.attributeText(b.value) !== null).map((b) => b.name + (b.value === true ? '' : '=' + jsx(b.value, T)))
      .concat(props(m).map((b) => '{' + b.name + '}'), ons(m).map((b) => '{' + b.name + '}'), m.after ? ['bind:element={el}'] : []);
    return ['<script>', S.join('\n'), '</script>', '', '<' + m.name + (p.length ? ' ' + p.join(' ') : '') + ' />'].join('\n');
  }

  const api = { react: react, vue: vue, angular: angular, svelte: svelte, indent: indent };
  if (typeof module !== 'undefined' && module.exports) { module.exports = api; }
  if (root && root.document) { root.Drishti = root.Drishti || {}; root.Drishti.gallery = root.Drishti.gallery || {}; root.Drishti.gallery.codeKits = api; }
}(typeof window !== 'undefined' ? window : null));
