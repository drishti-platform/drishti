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
/* drishti-linked-brush: the brush of a panel, loaded only by a page that says `interact`: the model (specOf, BrushModel) and the built UI (PanelBrush). It
   reaches drishti-linked only through its entry. */
import { provide } from '../../drishti-kernel/src/drishti_index.js';
export { specOf, BrushModel, CANVAS_KINDS } from './drishti_brush.js';
export { PanelBrush } from './drishti_brush-ui.js';

provide('linked.part', 'brush', 'drishti-linked-brush');
