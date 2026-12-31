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
/* The data worker with the pivot operation (E11): the same worker as drishti-data-core's, with the operation "pivot" registered first, so the grid's
   columnar model pivots a large table off the page's thread. A module worker started by DataWorker (src/drishti_columnar-rows.js). */
import './src/drishti_columnar-pivot.js';
import '../drishti-data-core/drishti_data-worker.js';
