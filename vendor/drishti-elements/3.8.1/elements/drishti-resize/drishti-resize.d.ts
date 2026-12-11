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
/* drishti-resize 3.8.1: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** Starts the resize component in a page (drishti-core's bundle does it on load): binds every data-resize element now and as markup appears, re-applies widths on a mode change and on crossing the phone width, and sets window.Drishti.resize. Idempotent. */
export declare function installResize(window: Window): { scan: ((a0: Element) => void); handle: ((a0: Element, a1: Record<string, any>) => Element); reset: ((a0: string) => void); phone: (() => boolean) };
/** Binds every data-resize element under root (done by itself on load and on DOM changes). */
export declare function scanResize(root?: (Element | Document)): void;
/** The low-level handle the others are built on, for a screen with its own model of sizes. */
export declare function resizeHandle(el: Element, opts: { axis: string; label: string; start: ((...args: any[]) => any); move: ((...args: any[]) => any); end: ((...args: any[]) => any); key: ((...args: any[]) => any); reset: ((...args: any[]) => any); value: ((...args: any[]) => any) }): Element;
/** Forgets a remembered width set (all modes) and re-applies the defaults. */
export declare function resetResize(key: string): void;
/** Starts the resize component in a page (the bundle calls it when it loads; nothing happens without a document): it binds every data-resize element now and as markup arrives. */
export declare function install(root: Window): void;
