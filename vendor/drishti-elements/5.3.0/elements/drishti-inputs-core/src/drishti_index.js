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
/* drishti-inputs-core: the everyday controls every screen asks for, with no server needed: buttons and button groups, the on/off switch, a single-choice select
   (keyboard, type-ahead, search, ARIA), a multi-select with search, chips and select-all, a combobox with server type-ahead, a tree picker for hierarchies
   (search, partial selection, children from a server), a field picker, a file drop, tabs, a resizable split pane and a searchable grouped list and tree; the
   bases they draw on (InputBase, Popover, Listbox); and the table of the web components of every inputs library (INPUT_ELEMENTS). */
export { uid, debounce, InputBase, Popover, Listbox, normalizeOptions, searchOptions } from './drishti_inputs-dom.js';
export { TreeModel } from './drishti_tree.js';
export { TreePicker } from './drishti_tree-picker.js';
export { FieldPicker } from './drishti_field-picker.js';
export { MultiSelect } from './drishti_multiselect.js';
export { TypeAhead, Combobox } from './drishti_combobox.js';
export { Select, selectElement, selectProperties } from './drishti_select.js';
export { SplitPane } from './drishti_split-pane.js';
export { Tabs } from './drishti_tabs.js';
export { NavList } from './drishti_nav-list.js';
export { FileDrop, acceptedName } from './drishti_file-drop.js';
export { Switch } from './drishti_switch.js';
export { Button, ButtonGroup, button } from './drishti_button.js';
export { INPUT_ELEMENTS, registerInputElements, installInputElements, defineInputElements, formEntry } from './drishti_inputs-element.js';
import { TreePicker } from './drishti_tree-picker.js';
import { MultiSelect } from './drishti_multiselect.js';
import { Combobox } from './drishti_combobox.js';
import { Select } from './drishti_select.js';
import { FileDrop } from './drishti_file-drop.js';
import { Switch } from './drishti_switch.js';
import { Button, ButtonGroup } from './drishti_button.js';
import { SplitPane } from './drishti_split-pane.js';
import { Tabs } from './drishti_tabs.js';
import { NavList } from './drishti_nav-list.js';
import { registerInputElements, installInputElements } from './drishti_inputs-element.js';

const OWN = registerInputElements({ 'drishti-tree-picker': TreePicker, 'drishti-multiselect': MultiSelect, 'drishti-combobox': Combobox, 'drishti-select': Select,
  'drishti-file-drop': FileDrop, 'drishti-switch': Switch, 'drishti-button': Button, 'drishti-button-group': ButtonGroup, 'drishti-split': SplitPane,
  'drishti-tabs': Tabs, 'drishti-nav-list': NavList }, { always: ['drishti-select', 'drishti-switch', 'drishti-button'], native: ['drishti-select'],
    form: ['drishti-select', 'drishti-multiselect', 'drishti-combobox', 'drishti-switch', 'drishti-tree-picker'] });

/**
 * Starts drishti-inputs-core in a page (the bundle calls it when it loads; nothing happens without a document): defines its elements.
 * @param {Window} root
 * @returns {void}
 */
export function install(root) { installInputElements(root, OWN); }
