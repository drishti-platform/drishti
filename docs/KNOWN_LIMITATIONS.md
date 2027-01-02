<!--
  Project Drishti · Any data. Any domain. One grammar.
  Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved.
  PROPRIETARY AND CONFIDENTIAL. See the LICENSE file in the root of this repository.
-->

# Known limitations: Drishti 2027.1.0

## Availability

- Limited availability: for internal and partner sites. Do not put it on a site open to the internet. The Spring Boot 3.5 line it runs on is past its free security-fix date, and no date is set for a newer one.
- Windows has not been proven for this release.
- The release is proven by two full passes of the release tests, not by a run of nightly passes.

## Generated screens

- Code panels (the GenUI code layer) are a preview and are off as shipped. The browser containment suite for generated code ships with Elements in this release, but it has not yet been run against the product in Chromium, Chrome and Firefox. Do not turn the code layer on for production sites until a release states that the suite has passed.
- The setting `drishti.genui.sandbox.harness` is for the containment suite's own test runs only: keep it off on every site.

## Data and stores

- The PostgreSQL and Aerospike Lake stores were not re-proven in this release.
- A whole lake on plain files cannot be configured; a lake is Delta, Iceberg, PostgreSQL or Aerospike.

## Packages and documents

<!-- spa-bundles: remove this line if the packaged bundles are attached to this release -->
- The packaged Rachana single-page application bundles are not attached to the release; build them from the Rachana repository if you need them.
- Tutorials 30, 31, 32 and 34 have fewer pictures than the other tutorials; the pictures follow in the first patch.
- The opt-in Arrow benchmark is skipped in the second application's proof; it runs only when asked for.
