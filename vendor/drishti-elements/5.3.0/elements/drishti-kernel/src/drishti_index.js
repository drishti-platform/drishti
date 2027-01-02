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
/* drishti-kernel: what every library stands on and nothing else. The base path, the element maker and escape, accessibility helpers, the event bus and
   topics, selection links, the theme and its tokens, dialogs, drawers and toasts, the pointer tracker, the loader of the other libraries (and the table of every
   library it reads), the registry features add themselves to, the words hook, and the few one-line helpers more than one library needs. It imports no library.
   In a page the bundle registers it as window.Drishti.elements.kernel and runs install(): the console's URL sub-path and Drishti.elements.load. */
import { load } from './drishti_loader.js';
import { pace } from './drishti_pace.js';
import { installBase } from './drishti_base.js';
import { setTheme, chooseTheme, onThemeSaved, startTheme, themes, currentTheme } from './drishti_theme.js';

export { basePath, setBase, url, routePath, installBase } from './drishti_base.js';
export { isObject, clamp, pad, copyText, fetcher, now } from './drishti_util.js';
export { pace } from './drishti_pace.js';
export { h, buttonEl, escapeHtml, placeAt, placeUnder, attrAllowed, safeUrl, foreignAttrs } from './drishti_dom.js';
export { FOCUSABLE, focusable, trapFocus, announce, rovingIndex, rovingTabindex } from './drishti_a11y.js';
export { EventBus, createBus, bus } from './drishti_events.js';
export {
  MAX_TOPIC_SEGMENTS, MAX_TOPIC_LENGTH, isTopic, isPattern, hasWildcard, topicMatches, segment, unsegment, DEFAULT_FILTER_CHANNEL,
  selectionTopic, filterTopic
} from './drishti_topics.js';
export { linkGrid, publishSelection } from './drishti_link.js';
export {
  DEFAULT_THEME, THEME_STORAGE_KEY, TEXT_TOKENS, GROUND_TOKENS, themes, scheme, currentTheme, setTheme, chooseTheme, onThemeSaved, startTheme, token, tokens, parseColor,
  luminance, contrastRatio, readableOn, contrastProblems
} from './drishti_theme.js';
export { TRUSTED_POLICY, useHtmlSanitizer, trustedHtml, trustedScriptUrl } from './drishti_trusted.js';
export { openDialog, closeDialog, openDrawer, ToastTray, toast } from './drishti_overlay.js';
export { trackPointer } from './drishti_pointer.js';
export {
  configure, endpoint, register, manifest, ELEMENTS_VERSION, libraryVersion, requirements, loaded, load, loadPart, refused, staticUrl,
  loadScript, loadStyle, providerLibraries
} from './drishti_loader.js';
export { provide, provided, need, providers } from './drishti_registry.js';
export { deprecated, deprecations, resetDeprecations } from './drishti_deprecated.js';
export { defineWords, language, setLanguage, tg, tx, words } from './drishti_words.js';
export { SVG_NS, LINE_STYLES, LINE_ENDS, asList, asText, isFiniteNumber, asOption, ulid } from './drishti_shared.js';

/**
 * Starts drishti-kernel in a page (the bundle calls it when it loads; nothing happens without a document): the console's URL sub-path
 * (window.drishti_url, Drishti.url) and window.Drishti.elements.load.
 * @param {Window} root
 * @returns {void}
 */
export function install(root) {
  const D = root.Drishti = root.Drishti || {};
  installBase(root);                  // window.drishti_url: the console's URL sub-path (drishti_base.js)
  D.elements = D.elements || {};
  D.elements.load = load;
  D.pace = pace;
  D.theme = { set: setTheme, choose: chooseTheme, onThemeSaved: onThemeSaved, themes: themes, current: currentTheme };   // the ONE theme switch: hosts call this, never write data-theme
  if (root.document) { startTheme(root.document); }
}
