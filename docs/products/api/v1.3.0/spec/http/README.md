<!-- Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. Drishti API. Proprietary: see LICENSE. -->
# The published HTTP surface (API 1.0)

`surface-1.0.txt` lists every route the Drishti server serves under `/api/v1`, one line each: `METHOD /api/v1/path  stability`.
- **stable**: the 1.0 promise. The route keeps its method, its path and its meaning until 2.0; a minor release only adds routes, fields and parameters.
- **preview**: served and documented, outside the promise: it may change in a minor release (the HTTP side of the Java `…preview` packages).
- **console**: serves the Drishti console only; it changes with the console in any release. Do not call it from a script.
The file is written from the server's own OpenAPI document by the framework's `python tools/api_surface.py --write`; its `HttpSurfaceGuardTest` fails a build whose server drops a stable route or serves a route this file does not list. The `drishti-plugin-api` artefact carries the file as `com/ash/drishtiplatform/api/http/surface-1.0.txt`.
