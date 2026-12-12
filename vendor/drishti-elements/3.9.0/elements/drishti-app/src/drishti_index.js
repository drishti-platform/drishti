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
/* drishti-app: the application workbench. The API client, the route state, the command line, the as-of control, the application shell, the command palette,
   the dock, the selection chip and the tour. */
export { AS_OF_HEADER, ApiError, errorWords, ApiClient, createClient, api, call } from './drishti_api.js';
export { ROUTE_MAX, serializeRoute, restoreRoute, RouteState, routeState } from './drishti_route-state.js';
export { parseCommandLine, CommandLine, commandLine } from './drishti_command-line.js';
export { AsOf, asOfControl } from './drishti_asof.js';
export { AppShell, appShell } from './drishti_app-shell.js';
export { fuzzyScore, rankCommands, keymapCommands, CommandPalette, bindPaletteKey } from './drishti_command-palette.js';
export { DockModel, Dock, workspaceStore } from './drishti_dock.js';
export { SelectionHistory, SelectionChip } from './drishti_selection-chip.js';
export { Tour } from './drishti_tour.js';
