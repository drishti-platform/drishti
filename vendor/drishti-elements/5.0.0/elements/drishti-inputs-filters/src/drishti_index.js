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
/* drishti-inputs-filters: a filter bar whose filter model drishti-grid and charts follow on a bus, the query builder and the what-if controls. */
export { WhatIf } from './drishti_what-if.js';
export { QUERY_OPS, queryText, parseQuery, QueryBuilder } from './drishti_query-builder.js';
export { FilterModelBar, FilterBar } from './drishti_filter-bar.js';
import { registerInputElements, installInputElements } from '../../drishti-inputs-core/src/drishti_index.js';
import { FilterBar } from './drishti_filter-bar.js';

const OWN = registerInputElements({ 'drishti-filter-bar': FilterBar });

/**
 * Starts drishti-inputs-filters in a page (the bundle calls it when it loads; nothing happens without a document): defines its elements.
 * @param {Window} root
 * @returns {void}
 */
export function install(root) { installInputElements(root, OWN); }
