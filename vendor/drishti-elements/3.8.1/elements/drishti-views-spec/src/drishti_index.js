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
/* drishti-views-spec: the open specification of views (contract 1.x, drishti-rachana's spec/1/viewmodel.schema.json, shipped as a pinned copy), its validator
   (normal and strict, the bounds, the refused keys) and the fluent builders of views and frames. No DOM and no other library: it runs under Node and on a server as it
   does in a page. The painter is drishti-views-core, the standard kinds drishti-views-kinds. */
export { CONTRACT, SCHEMA_SHA256 } from './drishti_views-schema.js';
export { LIMITS, FORBIDDEN_KEYS, validate, formatIssue } from './drishti_views-validate.js';
export { KIND_DATA, stampOf, ViewError, complete, ViewBuilder, view, FrameBuilder, frame, sse } from './drishti_views-build.js';
export { STREAM_OPS, STREAM_LIMITS, streamProblems } from './drishti_views-stream.js';
