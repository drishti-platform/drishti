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
/* drishti-grid-detail: the grid's master-detail panels (a lazy part a grid loads when a row's detail is first opened): render, load and nested-grid
   content, a fixed or automatic height, a panel kept while its row is open. */
import { provide } from '../../drishti-kernel/src/drishti_index.js';
import { detailPanel, dropDetail, detailHeight } from './drishti_grid-detail.js';

export { detailPanel, dropDetail, detailHeight } from './drishti_grid-detail.js';

provide('grid.detail', 'detail', Object.freeze({ detailPanel: detailPanel, dropDetail: dropDetail, detailHeight: detailHeight }));
