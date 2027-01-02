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
// The minifier of the build: node minify.cjs <folder of the vendored terser> <file.js>. Writes <file>.min.js and <file>.min.js.map beside the
// file, with the vendored terser (tools/vendor/terser) and nothing from the machine but Node, so the same sources make the same bytes.
'use strict';
const fs = require('node:fs'), path = require('node:path'), Module = require('node:module');
const [vendor, file] = process.argv.slice(2);
const home = path.resolve(vendor), resolve = Module._resolveFilename;
// terser and its libraries name each other by package name: each is one vendored file, kept under its own name
Module._resolveFilename = function (request, ...rest) {
  const m = /^@jridgewell\/([a-z-]+)$/.exec(request);
  return m ? path.join(home, 'jridgewell', m[1] + '.umd.js') : resolve.call(this, request, ...rest);
};
const terser = require(path.join(home, 'terser.cjs'));
const name = path.basename(file), out = name.replace(/\.js$/, '.min.js');
// class and function names are kept (messages and stacks name them); property names are never changed by terser without being asked
terser.minify({ [name]: fs.readFileSync(file, 'utf8') }, {
  ecma: 2020, compress: true, mangle: true, keep_classnames: true, keep_fnames: true,
  format: { comments: /PROPRIETARY/ }, sourceMap: { filename: out, url: out + '.map' },
}).then((made) => {
  fs.writeFileSync(path.join(path.dirname(file), out), made.code);
  fs.writeFileSync(path.join(path.dirname(file), out + '.map'), typeof made.map === 'string' ? made.map : JSON.stringify(made.map));
}).catch((e) => { console.error(e.message || String(e)); process.exitCode = 1; });
