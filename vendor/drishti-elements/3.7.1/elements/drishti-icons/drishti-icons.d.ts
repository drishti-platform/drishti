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
/* drishti-icons 3.7.1: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** The part's name. */
export declare const ICONS_PART: string;
/** Rachana's icon names (the closed set of language level 1.4 and its additions), sorted. */
export declare const ICON_NAMES: any;
/** Every Bootstrap Icons id the part draws, sorted. */
export declare const ICON_IDS: any;
/** Rachana icon name to Bootstrap Icons id: the one table. */
export declare const ICON_TABLE: any;
/** The Bootstrap Icons id a name draws as: a Rachana name's id, else the name itself when it is an id the part has; '' for neither. */
export declare function iconId(name: string): string;
/** Whether the part draws a name. */
export declare function hasIcon(name: string): boolean;
/** An icon: an aria-hidden SVG one em square in the colour of the text beside it (fill: currentColor); null for a name the part does not have. The one API of every caller: the painter, the Shell and a host page. */
export declare function iconEl(name: string, doc?: Document): SVGElement | null;
/** Draws an icon into an (aria-hidden) slot; a name the part does not have removes the slot, so the words beside it stand alone. */
export declare function icon(slot: HTMLElement, name: string): boolean;
