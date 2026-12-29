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
/* The kernels over column vectors (drishti_vectors.js): pure functions of typed arrays, so the page and a worker run the same code and give the same
/* drishti-grid-window: the window row model (the rows a viewer holds of a set the server keeps current, merged by key and version) and the pager
   (a presenter over any row model). Each registers itself with the grid's row-model registry when this library loads. */
export { mergeWindow, windowIdsOf, WindowRowModel } from './drishti_window-rows.js';
export { PagedRowModel, pagedModel } from './drishti_paged-rows.js';
