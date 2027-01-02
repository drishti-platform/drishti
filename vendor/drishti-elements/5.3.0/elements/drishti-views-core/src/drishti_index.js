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
/* drishti-views-core: the painter. It draws a ViewModel into any element (inside a shadow root by default) and applies the frames of its live stream: the title line,
   the strip, the freshness line and the function keys, the panels' frames and their states, the layout, the cells, the state and the patches, the controls and the forms,
   the datasets, the live link, <elements-view>, and the registry of panel kinds (defineKind; the kinds of words and the form are its own, the standard kinds of tables,
   tabs, pages, charts and datasets are drishti-views-kinds). It draws nothing another library draws, and computes nothing: every figure is the producer's text. */
export { MESSAGES, TONES, toneClass, say, drawCell, cellMask, linkTo, iconInto, safeHref, LAZY_MESSAGES } from './drishti_views-cells.js';
export { PANEL_STATES, PanelFrame, feedChipOf } from './drishti_views-panels.js';
export { WIDTHS, arrange, fitMode } from './drishti_views-layout.js';
export { PRESENTS, drawnCell, DRAWS, DRAW_TONES, parseSpark, parseBullet, parseStrip, parseChip, stripWords, drawsOf } from './drishti_views-drawn.js';
export { OPS, conflate, Patcher } from './drishti_views-patch.js';
export { SPECS, ViewHandle, paint } from './drishti_views-paint.js';
export { kinds, defineKind, kindOf } from './drishti_views-kinds.js';
export { StateStore, clickable, marksOf, effectsOf, hasEffects, triggerFor, requestText, resolveFire, resolveWire, pickEvent, formFields } from './drishti_views-state.js';
import { defineKind } from './drishti_views-kinds.js';
export { formSchema, formValues, problemsByField, disabledWords, drawActions } from './drishti_views-forms.js';
export { Historical, WRITING_TRIGGERS } from './drishti_views-historical.js';
export { inlineNodes, markupNodes, LINK_STATUS } from './drishti_views-words.js';
export { hiddenToken, inertText, inertLink } from './drishti_views-inert-text.js';
export { INERT_ELEMENT, INERT_MAX, inertContent, defineInert } from './drishti_views-inert.js';
import { defineInert as defineInertElement } from './drishti_views-inert.js';
export { AGGS, engineAgg, aggregate, DATASET_FORMS, READ_LIMIT, valueText, rowKey, rowKeyField, keysInPage, inferFields, derive, allowedAddress, Dataset, datasetsOf } from './drishti_views-data.js';
export { isMasked } from '../../drishti-values/src/drishti_index.js';
export { LIVE_KINDS, LiveLink } from './drishti_views-live.js';
export { tbtn } from './drishti_views-buttons.js';
export { CONTROL_KINDS, TYPING_PAUSE_MS, handed, Controls, controlValues, controlQuery, controlText } from './drishti_views-controls.js';

/**
 * Registers a panel kind's painter: a host's own kind, drawn in the frame, with the states, the layout and the patches of every kind.
 * @param {string} name a lower-case word ("seat-map")
 * @param {import('./drishti_views-kinds.js').KindPainter} def paint(body, panel, ctx) answers {update(panel), dispose()} or nothing
 * @returns {void}
 * @example registerKind('note', { paint(body, panel, ctx) { body.textContent = panel.data.text; } });
 */
export function registerKind(name, def) { defineKind(name, def); }
export { VIEW_ELEMENT, VIEW_ATTRIBUTES, define } from './drishti_views-element.js';
import { define as defineElement } from './drishti_views-element.js';

/**
 * Registers <elements-view> in a page (the bundle calls it when it loads); nothing under Node.
 * @param {Object} root the page's window
 * @returns {void}
 */
export function install(root) { if (root && root.customElements && root.HTMLElement) { defineElement({ window: root }); defineInertElement({ window: root }); } }
