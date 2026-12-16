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
/* drishti-chart-map-zoom 4.1.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** The crumb of a map that drills (Rachana 1.8, SPEC 2.16.2): "World > Australia" with the world a button, only while the map is zoomed to a country. */
export declare function mapCrumb(el: HTMLElement, zoom: { name: string; back: (() => void) } | null): void;
/** The shade of a map zoomed to a country: the items whose ISO 3166-2 code is a region of it (SPEC 2.16.2), or null when there is none (zoomed means unshaded, as before). */
export declare function regionShade(shade: Record<string, any> | null, geo: Record<string, any>): Record<string, any> | null;
/** A click on a place: when the panel's interact names a field to filter by (as other than none) and the place is shaded, the painter's point event is given ({field: by[0], value: the place's code, label: its name}) before any drill. */
export declare function pickPlace(pl: Record<string, any>, code: string | null): void;
