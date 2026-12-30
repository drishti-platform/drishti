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
/* drishti-linked-chips: the chip strip and what a panel says about the brushes that reach it (the Filtered-by badge, the re-asking state), loaded only by a
   page that says `interact`. It reaches drishti-linked only through its entry. */
import { provide } from '../../drishti-kernel/src/drishti_index.js';
export { ChipStrip, describeContext } from './drishti_chips.js';
export { PanelState } from './drishti_panel-state.js';

provide('linked.part', 'chips', 'drishti-linked-chips');
