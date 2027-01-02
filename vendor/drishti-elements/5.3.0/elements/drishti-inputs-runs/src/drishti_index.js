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
/* drishti-inputs-runs: work that is running or waiting, and what it reports (Elements 5.3; Rachana level 1.13): the runs of a job as a bar
   or steps (Progress), the Save bar of changes made in a table or grid and of a selection (BulkBar), and the file list of an upload
   (UploadList: a large drop area and one card per file). Each holds no address and sends nothing: the host sends, and reports back. The
   rules they share need no page (the three models). */
export { RUN_STATES, RUN_ENDS, MAX_STEPS, MAX_RUNS, plainText, normalizeRun, normalizeRuns, stepWords, RunWatch, Pacer, timeText } from './drishti_runs-model.js';
export { BULK_MAX, bulkMax, Pending, bulkProblems } from './drishti_bulk-model.js';
export { replyFacts, refusedWords, maxFiles, endings, sizeText, limitBytes, zoneHint, stateWords } from './drishti_upload-model.js';
export { Progress } from './drishti_progress.js';
export { BulkBar } from './drishti_bulk-bar.js';
export { UploadList } from './drishti_upload-list.js';
import { registerInputElements, installInputElements } from '../../drishti-inputs-core/src/drishti_index.js';
import { Progress } from './drishti_progress.js';
import { BulkBar } from './drishti_bulk-bar.js';
import { UploadList } from './drishti_upload-list.js';

const OWN = registerInputElements({ 'drishti-progress': Progress, 'drishti-bulk-bar': BulkBar, 'drishti-upload-list': UploadList });

/**
 * Starts drishti-inputs-runs in a page (the bundle calls it when it loads; nothing happens without a document): defines its elements.
 * @param {Window} root
 * @returns {void}
 */
export function install(root) { installInputElements(root, OWN); }
