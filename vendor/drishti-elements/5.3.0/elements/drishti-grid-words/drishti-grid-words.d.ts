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
/* drishti-grid-words 5.3.0: TypeScript declarations, generated from the typed JSDoc by tools/elements/dts.py. */
/** The English text of every fixed label the grid says (the word table). */
export declare const WORD_TABLE: readonly string[];
/** The keys of the table as the words hook takes them. */
export declare const WORD_KEYS: any;
/** A text in the pseudo-language: [!! ... !!] around accented letters, a third longer; {names} are kept. */
export declare function pseudo(text: string): string;
/** The pseudo-language's table for the grid's word table (language "pseudo"). */
export declare function pseudoTable(table: readonly string[]): Record<string, string>;
/** French: "grid:" + English text to French. */
export declare const FR: any;
/** Arabic (right to left): "grid:" + English text to Arabic. */
export declare const AR: any;
/** The languages this part can say: pseudo, fr, ar. */
export declare const LANGUAGES: readonly string[];
/** Defines a language of this part and makes it the language of the words said from now on (a grid draws its menus in it the next time it opens them). */
export declare function use(lang: ('pseudo' | 'fr' | 'ar' | 'en')): string;
