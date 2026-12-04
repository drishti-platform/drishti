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
/* drishti-core: what every other library and every page builds on. Formats (the server's rules), business dates, theme tokens, the API
   client, the event bus, accessibility helpers, resize handles, keys, dialogs, drawers and toasts, the element maker, Explain as every
   component draws it, and the loader of the other libraries. In a page the bundle (drishti_core.js) registers it as window.Drishti.elements.core and runs install(): the resize
   component starts, and the console's older names (Drishti.resize, Drishti.GridKeys) point here. */
import { installResize } from './drishti_resize.js';
import { GridKeys } from './drishti_keys.js';
import { load } from './drishti_loader.js';
import { installBase } from './drishti_base.js';

export { MINUS, EMPTY, MASK, COMPACT_UNITS, plainDigits, roundHalfUp, group, formatNumber, formatCount, formatPercent, formatBasisPoints, formatCurrency,
  formatCompact, defineFormats, hasFormat, namedFormat, formatNames, formatSpec, formatNamed, formatter, formatPythonFloat, BYTE_UNITS,
  formatBytes, formatDuration, columnScale, formatScaled } from './drishti_format.js';
export { parseDate, daysInMonth, isoDate, today, formatDate, formatDateRange, isBusinessDay, addBusinessDays, previousBusinessDay,
  businessDaysBetween } from './drishti_dates.js';
export { DEFAULT_THEME, THEME_STORAGE_KEY, TEXT_TOKENS, GROUND_TOKENS, themes, scheme, currentTheme, setTheme, token, tokens, parseColor,
  luminance, contrastRatio, readableOn, contrastProblems } from './drishti_theme.js';
export { basePath, setBase, url, routePath, installBase } from './drishti_base.js';
export { AS_OF_HEADER, ApiError, errorWords, ApiClient, createClient, api, call } from './drishti_api.js';
export { EventBus, createBus, bus } from './drishti_events.js';
export { MAX_TOPIC_SEGMENTS, MAX_TOPIC_LENGTH, isTopic, isPattern, hasWildcard, topicMatches, segment, unsegment, DEFAULT_FILTER_CHANNEL,
  selectionTopic, filterTopic } from './drishti_topics.js';
export { linkGrid, publishSelection } from './drishti_link.js';
export { FOCUSABLE, focusable, trapFocus, announce, rovingIndex, rovingTabindex } from './drishti_a11y.js';
export { installResize, scanResize, resizeHandle, resetResize } from './drishti_resize.js';
export { trackPointer } from './drishti_pointer.js';
export { Chips, chipList, listValues, isListValue, upgradeChips } from './drishti_chips.js';
export { WORKBENCH, LAYOUT, interpretPanelKey, GridKeys, keyName, normalizeKey, keymap, KEY_SCOPES, Keys, createKeys } from './drishti_keys.js';
export { STATES, skeleton, showState, stateBlock, clearState } from './drishti_states.js';
export { ROUTE_MAX, serializeRoute, restoreRoute, RouteState, routeState } from './drishti_route-state.js';
export { parseCommandLine, CommandLine, commandLine } from './drishti_command-line.js';
export { ASOF_TOPIC, LIVE, normalizeAsOf, isHistorical, asOfEquals, asOfLabel, asOfHeaders, AsOf, asOfControl } from './drishti_asof.js';
export { deltaTone, figure } from './drishti_figure.js';
export { AppShell, appShell } from './drishti_app-shell.js';
export { fuzzyScore, rankCommands, keymapCommands, CommandPalette, bindPaletteKey } from './drishti_command-palette.js';
export { DockModel, Dock, workspaceStore } from './drishti_dock.js';
export { SelectionHistory, SelectionChip } from './drishti_selection-chip.js';
export { openDialog, closeDialog, openDrawer, ToastTray, toast } from './drishti_overlay.js';
export { configure, endpoint, register, manifest, ELEMENTS_VERSION, libraryVersion, requirements, loaded, load, loadPart, refused, staticUrl, loadScript, loadStyle } from './drishti_loader.js';
export { isBlank, searchWords, hasWords, compareValues, compareRows, cycleSort, passes, rowFilter, filterWords, filterRows, textSortKey,
  compareTextKeys } from './drishti_filters.js';
export { AGG_FUNCS, aggFunc, registerAggFunc, unregisterAggFunc, aggregate, isMasked, mergeMasks } from './drishti_aggregate.js';
export { registerMaskReasons, maskReasons, clearMaskReasons, restrictedValue, maskReason, maskWords, maskLabel, maskText, maskChip, NOTICE_TONES,
  normalizeNotices, noticeLine, NoticeSlot, noticeSlot } from './drishti_restricted.js';
export { isObject, clamp, pad, copyText, fetcher, now } from './drishti_util.js';
export { h, buttonEl, escapeHtml, placeAt, placeUnder, attrAllowed, safeUrl, foreignAttrs } from './drishti_dom.js';
export { parseNumberText, numberEditText } from './drishti_parse.js';
export { toCsv, download } from './drishti_files.js';
export { sparkline, renderExplain } from './drishti_explain.js';
export { Tour } from './drishti_tour.js';
export { DENSITIES, blend, alpha, visualTheme, toneColour, rampColour, formatterFor } from './drishti_visual.js';

/**
 * Starts drishti-core in a page (the bundle calls it when it loads; nothing happens without a document): the resize component, and
 * the older global names for what lives here (window.Drishti.resize, window.Drishti.GridKeys) and window.Drishti.elements.load.
 * @param {Window} root
 * @returns {void}
 */
export function install(root) {
  const D = root.Drishti = root.Drishti || {};
  installBase(root);                  // window.drishti_url: the console's URL sub-path (drishti_base.js)
  D.GridKeys = GridKeys;
  D.elements = D.elements || {};
  D.elements.load = load;
  if (root.document && root.requestAnimationFrame) { installResize(root); }
}
