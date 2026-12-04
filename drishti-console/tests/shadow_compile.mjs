// Project Drishti · Any data. Any domain. One grammar.
//
// Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
// All rights reserved.
//
// PROPRIETARY AND CONFIDENTIAL.
//
// This file is the confidential and proprietary property of Ashutosh Sinha.
// Unauthorised copying, use, modification, distribution or disclosure of this
// file, via any medium, is strictly prohibited except with the express prior
// written permission of the copyright holder.
//
// See the LICENSE file in the root of this repository.

// The compile step of the real shadows (i9d lane S1): reads {home, jobs: [{name, sutra, given}]} on standard input, compiles and binds each
// Sutra through the Rachana runtime bundle of the Rachana checkout at `home` (the Java reference compiled by TeaVM: no second reading of the
// language), over `given` (the record, the page's args, the chrome mode), and writes {name: {viewModel} | {error}} on standard output.
import { readFileSync, readdirSync, statSync } from "node:fs";
import { pathToFileURL } from "node:url";
import { join } from "node:path";

const input = JSON.parse(readFileSync(0, "utf8"));
const home = input.home;
const rt = await import(pathToFileURL(join(home, "js/packages/rachana/dist/rachana.runtime.js")).href);
rt.init("core", JSON.stringify([readFileSync(join(home, "spec/1/formats.yaml"), "utf8")]));

const files = {};
(function walk(dir, rel) {
  for (const n of readdirSync(dir)) {
    const p = join(dir, n);
    if (statSync(p).isDirectory()) { walk(p, rel + "/" + n); } else { files[rel + "/" + n] = readFileSync(p, "utf8"); }
  }
})(join(home, "libraries/core"), "rachana_libs/core");

const out = {};
for (const job of input.jobs) {
  const answer = JSON.parse(rt.view(JSON.stringify({ sutra: job.sutra, since: "1.4", profile: "core", file: job.name + ".sutra.yaml", given: job.given || {}, files })));
  out[job.name] = answer.error ? { error: answer.error } : { viewModel: answer.viewModel };
}
process.stdout.write(JSON.stringify(out));
