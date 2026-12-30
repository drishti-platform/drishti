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
/* drishti-inputs-code: the code editor over the vendored CodeMirror (Rachana, YAML, Python, JSON; completion from the function catalogue; lint; read-only; diff),
   and a page's code areas made code editors. */
export { rachanaMode, yamlMode, MODES, registerMode, modes, defineModes, MiniStream, tokens } from './drishti_code-modes.js';
export { jsonMode, jsonContext, jsonComplete, jsonLint } from './drishti_code-json.js';
export { wordAt, completions, insertText, lineDiff, sideBySide, diffStats } from './drishti_code-text.js';
export { ensureCodeMirror, yamlIndentAfter, CodeEditor, CodeDiff } from './drishti_code-editor.js';
export { upgradeCodeArea, upgradeCodeAreas, CODE_AREA_SELECTOR } from './drishti_code-upgrade.js';
import { upgradeCodeAreas, CODE_AREA_SELECTOR } from './drishti_code-upgrade.js';
import { registerInputElements, installInputElements } from '../../drishti-inputs-core/src/drishti_index.js';
import { CodeEditor, CodeDiff } from './drishti_code-editor.js';

const OWN = registerInputElements({ 'drishti-code': CodeEditor, 'drishti-code-diff': CodeDiff }, { always: ['drishti-code'] });
const watched = new WeakSet();       // the documents whose code areas this library already watches (a pack runs install again for the libraries it holds)

/**
 * Starts drishti-inputs-code in a page (the bundle calls it when it loads; nothing happens without a document): defines its elements and
 * makes the page's code areas (<textarea data-di-code>) code editors.
 * @param {Window} root
 * @returns {void}
 */
export function install(root) {
  installInputElements(root, OWN);
  if (!root || !root.document) { return; }
  const doc = root.document;
  if (watched.has(doc)) { return; }
  watched.add(doc);
  const go = () => upgradeCodeAreas(doc);          // the page's code areas (<textarea data-di-code>, <input data-di-code>), now and as they appear
  if (doc.readyState === 'loading') { doc.addEventListener('DOMContentLoaded', go); } else { go(); }
  if (root.MutationObserver) { new root.MutationObserver(() => { if (doc.querySelector(CODE_AREA_SELECTOR)) { go(); } }).observe(doc.documentElement, { childList: true, subtree: true }); }
}
