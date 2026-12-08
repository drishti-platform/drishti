/*
 * Project Drishti · Any data. Any domain. One grammar.
 *
 * Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
 * All rights reserved.
 *
 * PROPRIETARY AND CONFIDENTIAL.
 *
 * This file is the confidential and proprietary property of Ashutosh Sinha.
 * Unauthorised copying, use, modification, distribution or disclosure of this
 * file, via any medium, is strictly prohibited except with the express prior
 * written permission of the copyright holder.
 *
 * See the LICENSE file in the root of this repository for the full terms.
 */
/* The pinned Drishti Elements for the Node tests: the one folder under <repository>/vendor/drishti-elements/ (core/elements_pin.py's rule), never a
   version typed in a test. */
import { existsSync, readdirSync } from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

export const VENDOR = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..', '..', '..', 'vendor', 'drishti-elements');
const folders = existsSync(VENDOR) ? readdirSync(VENDOR, { withFileTypes: true }).filter((d) => d.isDirectory()).map((d) => d.name) : [];
if (folders.length !== 1) throw new Error(`exactly one Drishti Elements folder is expected under ${VENDOR}, found ${folders.join(', ') || 'none'}`);
export const VERSION = folders[0];
export const ROOT = path.join(VENDOR, VERSION);
