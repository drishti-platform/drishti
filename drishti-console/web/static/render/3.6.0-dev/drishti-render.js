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
/* Drishti Render 3.5.1, the client renderer (docs/architecture/CLIENT_RENDERER.md): the same API as 1.x, every panel drawn by Drishti Elements'
   painter (drishti-views), the host part Drishti's (m/). One import, one call:

     <script type="module">
       import { render } from 'https://drishti.bank.example/static/render/3.6.0-dev/drishti-render.js';
       render(document.getElementById('risk'), { kind: 'trade', id: 'IRS-48213' });
     </script>

   This file says where everything is, from its own address: Drishti Elements vendored under the console's static root (../../vendor/drishti-elements/<version>/), the
   host part (m/), the console's static files (../../), the sheet beside it; it works the same under /embed/v2/render/3.6.0-dev/ for other origins. Types:
   drishti-render.d.ts beside this file. */
import { configure } from '../../vendor/drishti-elements/3.6.0-dev/elements/drishti-core/src/drishti_index.js';
import { setAssetBase, installRender } from './m/drishti_index.js';

configure({ base: new URL('../../vendor/drishti-elements/3.6.0-dev/elements/', import.meta.url).href, staticBase: new URL('../../vendor/drishti-elements/3.6.0-dev/', import.meta.url).href });   // Drishti Elements: vendored
setAssetBase({ statics: new URL('../../', import.meta.url).href, sheet: new URL('drishti-render.css', import.meta.url).href });
if (typeof window !== 'undefined') { installRender(window); }

export { VERSION, CONTRACTS, render, patch, subscribe, KINDS } from './m/drishti_index.js';
