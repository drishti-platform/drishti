<!--
  Project Drishti · Any data. Any domain. One grammar.

  Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
  All rights reserved.

  PROPRIETARY AND CONFIDENTIAL.

  This file is the confidential and proprietary property of Ashutosh Sinha.
  Unauthorised copying, use, modification, distribution or disclosure of this
  file, via any medium, is strictly prohibited except with the express prior
  written permission of the copyright holder.

  See the LICENSE file in the root of this repository for the full terms.
-->

# The console on Spring Boot (plan)

This is a plan: nothing here is built, and it is not a description of the product. The console is today a Python (FastAPI) tier in front of one or many kernels
(ARCHITECTURE section 17); the owner has decided that it will move to a Spring Boot web application eventually, not now. The kernel and
modules document links here from its section  Where the text below says "today's console" it means the Python console.

## Decisions

| # | Question | Decision |
|---|---|---|
| 1 | The console: keep Python, fold it into the kernel, or a separate Java application | **A separate Spring Boot web application** (owner, 2026-11-08): WebMVC on virtual threads, Jinjava, Spring Session and Security; **separate from the kernel** for isolation, independent scaling and restart, a smaller kernel attack surface and **one console in front of many kernels**; one module runtime shared with the kernel; Python only on kernel-managed workers (this plan) |
| 2 | When does the console move | **Eventually, not now** (owner, 2026-12-01): its own release after the Python console is thin ([THIN_CONSOLE_DESIGN.md](../architecture/THIN_CONSOLE_DESIGN.md)): the Spring Boot console, the console host of the runtime, Elements served from Java, the strangler migration of every route group (domain's pages first), one console in front of many kernels, consoles as placement nodes, Python only on kernel workers, the Python console deleted at the end |
| 3 | Where enterprise single sign-on is built | **In the console release**, in the Spring Boot console's security chain: OIDC and SAML 2.0 with optional LDAP and Kerberos, the identity map with four eyes, a token per kernel, device code and client credentials, single logout, the SSO guide and tutorial (section 11). j keeps roles, licensing, module signing, audit and hardening; if i5 is skipped, SSO falls back to j on the Python console |

## Open questions (with recommendations)

| # | Question | Recommendation |
|---|---|---|
| O1 | Template engine: Jinjava or Pebble | **Jinjava** (Jinja-compatible: the 148 templates port mostly mechanically; Apache 2.0). Gate in the week-1 spike: a page render more than 20% slower than Jinja2, or a gap that cannot be rewritten, switches to **Pebble** before G2 starts (section 3.1) |
| O2 | How many kernels per console | **Up to 4 supported, a hard cap of 8** (`kernels:` refuses more): menus, search and Home stay readable and the fan-out per page stays bounded; one is the default and keeps today's addresses |
| O3 | Session store | **Spring Session JDBC**: SQLite for one console, the site's PostgreSQL for several; the tables in the two complete schema files, no migrations; **not Redis** (one more server to run, against the database rules) |
| O4 | i5's start | **After i3's tag**, with the Jinjava spike (the 10 hardest templates, render equality and timing) front-loaded during i3 when a builder slot is free; the O1 engine choice is made before i5 starts |
| O5 | Where the Python console runs during the migration | **On the same machine as the Java console, loopback only**, in front mode (identity only from the Java console's header); never reachable from the network; gone at the end of i5 |
| O6 | Should the same module run on two kernels behind one console (production and UAT) | **Refused by default; allowed with a `prefix:` on the second kernel** (`/k/uat/m/domain/…`), labelled everywhere; a UAT console of its own is the cleaner setup and is what the deployment guide recommends |
| O7 | Which protocols first | **OIDC first** (every listed provider speaks it, and it is built today), **SAML 2.0 second** in the same release for sites that require it; LDAP bind and Kerberos as options, off by default |
| O8 | Token to the kernels: OAuth token exchange (RFC 8693) or a console-signed JWT | **A console-signed JWT** (ES256, audience per kernel, 2 minutes, the console's JWKS): it works with every IdP, adds no IdP round trip per kernel and removes today's shared HS256 secret. **Token exchange as an option** for sites whose policy requires IdP-issued tokens at every hop |
| O9 | SCIM provisioning | **Later** (after i5): JIT creation and the per-request session check cover joiners and leavers within seconds; SCIM is added when a site asks for pushed de-provisioning or group sync |




**Decided by the owner on 2026-11-08:** the console moves from Python (FastAPI and Jinja) to a **Spring Boot web application**, to gain
Java's multi-threading, and it **stays separate from the kernel**: UX work must never make the BI kernel unstable, and one UI must be able
to stand in front of several kernels. The move is **its own release** (owner, 2026-12-01: eventually, not now). Until then today's Python
console serves modules' declarative console parts (KERNEL_AND_MODULES section 4.7), so that no module changes when i5 re-hosts them in Java. This section is the design; KERNEL_AND_MODULES sections 9 (module UI) and 12
(unload) are written for the Java console.

**Decided by the owner on 2026-11-15:** i5 first makes the Python console **thin**: it asks the server for everything the server also
decides and reads no folder but its own ([THIN_CONSOLE_DESIGN.md](../architecture/THIN_CONSOLE_DESIGN.md)). The move to Spring Boot described in this
section is decided after that, for i7, with i5's measurements; where this section says i5 for the Java console, read i7. The server
answers the thin console adds are the ones a Java console would ask too.

## 1. Why

**Why Java:**

- **One language for modules.** A module's console part becomes declarations, templates, static files and, when needed, small Java
  context builders. There is no Python in a module's console part, so one toolchain builds the module (section 8.2), and one conformance
  suite checks it.
- **Virtual threads for fan-out.** A page that asks the kernel five questions (a KPI strip, a grid, a chart, the menus and the person's
  stamps) asks them **at once** on Java 21 virtual threads, with no event loop to keep free of blocking calls. Today the Python console
  depends on `async` discipline: one blocking call in a handler stalls every person served by that worker.
- **One plugin model.** The kernel and the console load modules with the same library (`drishti-module-runtime`, 10.4) instead of a
  Java loader and a Python loader that must agree.
- **Fewer cross-person leak risks.** A drill found engine state in a module-level Python global shared by every person (the
  session-isolation rule). In the Java console, per-person state lives only in the request and the session. Singletons are stateless
  services checked by an architecture test, and the conformance suite runs two people at once (C9).
- **One security stack.** Spring Security handles sign-in, enterprise SSO (section 11), CSRF, headers and per-kernel tokens in the
  console, and the kernel already uses it. i5 brings SSO on it; trust and security (j) builds roles, licensing and hardening on the same
  stack, not on two.

**Why separate from the kernel:**

| Concern | In the kernel | Separate console (decided) |
|---|---|---|
| Isolation | a heavy page render, a template bug or the console's garbage collection shares the heap and CPU with risk measure and pivot compute | UI load, GC pauses and crashes **never touch compute**; a console restart drops no computation |
| Scaling and restart | one unit: scaling the UI scales the compute, and restarting for a template change restarts the engines | consoles scale out on cheap machines and restart (rolling) on their own; kernels keep their caches warm |
| Attack surface | sign-in pages, uploads, templates and the static file server would live inside the data and compute process | the kernel exposes only its REST API to consoles and clients; the browser-facing surface lives in the console |
| Many kernels | a kernel's UI shows only that kernel | **one console in front of many kernels** (10.6): finance production and a sample cluster side by side |

## 2. The tiers

![The tiers: browsers, the Drishti Console (one or more Spring Boot apps on virtual threads, Jinjava, Elements, Spring Session and Security), the Drishti Kernel clusters behind them, and kernel-managed Python workers on compute nodes; the Python console behind the Java console during the migration only](../architecture/kernel-and-modules/diagrams/console-tiers.svg)

- **Browser**: Drishti Elements, the Sutra renderer, Calc's Pyodide worker (Python in the browser, 10.7). It talks to its console's origin
  only (CSP `connect-src 'self'`).
- **Drishti Console**: one or more `drishti-console-web` processes. They hold no data and run no compute. They render pages, serve
  Elements and module static files, keep sessions, and proxy API calls to the right kernel as the person.
- **Drishti Kernel**: one or more kernels or clusters, each with its own modules, data and registry. Consoles reach them over HTTPS (later
  also Arrow Flight).
- **Python workers**: managed by the kernel on its compute nodes, sandboxed. They serve notebook cells, Python compute packs, BI Python
  items, transforms and feeds. **No Python runs in the console.**

## 3. The console application

| Part | Design |
|---|---|
| **Application** | `drishti-console-web`: Spring Boot 3, **Spring WebMVC** (servlet, not WebFlux) with `spring.threads.virtual.enabled: true`, so every request runs on a virtual thread and blocking code is the simple, correct style. A Maven module of its own, shipped as `drishti-console-<version>.jar` beside the kernel's jar, built on Java 21 (no JDK 25 feature). |
| **Templates** | **Jinjava** (HubSpot, Apache 2.0), a Jinja-compatible engine for Java, so the 148 templates (10,856 lines) and the 6 macro files port mostly mechanically. One Jinjava instance for the console's own templates and **one per module** (the namespaces of section 9.2). Autoescape is forced on, the sandbox restricts methods and properties, and the context holds only plain maps and records (10.3.1). |
| **Static files and Elements** | **unchanged**: the files under `web/static` (Elements libraries, the vendored libraries with `VENDOR.md`, CSS on tokens, images, Calc, the gallery) move as they are and are served by the console with immutable caching, SRI and CSP. Elements is governed as the one controlled set of UI statics (section 11). |
| **Sessions** | **Spring Session JDBC**. A single console uses **SQLite** (a file under its data folder). Several consoles use **PostgreSQL**, the site's one database. **No migrations**: the session tables are written into the two complete schema files (`schema-sqlite.sql`, `schema-postgres.sql`), `initialize-schema: never`, and the connection settings sit in `config/db/database.yaml`, not in `application.yaml` (the database rules). The session holds the console's state only: the person, their per-kernel server sessions and tokens (encrypted attributes), CSRF, the current kernel and lens. The kernel's session (`/api/v1/auth/sessions`) stays the authority on who the person is. |
| **Security** | **Spring Security**: today's sign-in (the console verifies a password through the identity kernel's `POST /api/v1/auth/login` with its service token and never sees a hash), the session cookie (`HttpOnly`, `Secure`, `SameSite=Lax`), CSRF on every non-GET, the same-origin check, the security headers and CSP from one filter chain. Per-request kernel tokens are minted per kernel (10.6). **Enterprise SSO** (OIDC first, SAML 2.0, optional LDAP and Kerberos) in the same chain: section 11. |
| **Talking to kernels** | `KernelClient`: one per kernel connection, on the JDK `HttpClient` (HTTP/2, a pool per kernel), with Spring's `RestClient` on top. Page handlers fan out on virtual threads (`Executors.newVirtualThreadPerTaskExecutor()`, structured as one task per question, with a deadline per page). Server answers stream through unchanged (JSON, JSON Lines, Arrow IPC, xlsx), and the console never converts JSON to Arrow (today's rule in `core/arrow_answer.py`). Sticky routing by selection token and the entry-node discovery of `backend.urls` move as they are (`core/backend.py`, `core/cluster.py`). **Later, Arrow Flight** for bulk reads ([INTEGRATION_GUIDE.md](../guides/INTEGRATION_GUIDE.md)): the client gains a Flight path behind the same interface. |
| **Live channel** | today's `/api/channel` (server-sent events relayed from the kernels) is served by the console on a virtual thread per connection, so thousands of open tabs cost no platform threads. A tab receives only events for its person, kernel and modules (session isolation). |
| **Configuration** | `config/console/application.yaml` (the console's own settings: listen address, the `kernels:` list, distribution, limits); database settings in `config/db/database.yaml`; secrets as `${secret:…}` references. Example: [examples/console/application.yaml](../architecture/kernel-and-modules/examples/console/application.yaml). Every key goes into [CONFIGURATION.md](../admin/CONFIGURATION.md) (the one-config-document rule). |

### 3.1 What does not port mechanically, and how it is replaced

| Today (Python, Jinja2) | Count in templates | In the Java console |
|---|---|---|
| Standard filters (`urlencode`, `length`, `join`, `replace`, `tojson`, `forceescape`, `round`, `lower`, `map`, `format`, `selectattr`, `default`, `sort`, `first`, `last`, …) | about 750 uses | Jinjava's built-in filters of the same names. A **render-equality test** renders every template with recorded contexts in both engines and diffs the HTML, so each difference is found by a test, not by a person. |
| Drishti's own filters (`product`, `half_up`, `the`, `live`, `connector`, `both`, `bi`) | about 20 uses | Jinjava `Filter` classes in Java with the same names and the same unit tests. |
| Python callables as globals (`admin_form`, `when_local`, `known_local`, `edition_of(request)`, `design_on`, `matrix_on`, settings values) | per page | `ELFunctionDefinition`s or values in the template context. Nothing receives the raw request: `edition_of(request)` becomes a `lens` value in the context (section 9.4). |
| Python methods called on values (`.items()`, `.get(…)`, `.startswith(…)`, `.split(…)`, `%`-formatting) | a few hundred | Jinjava supports `.items()` and dictionary access. Python string methods become filters (`startswith`, `split`), found by a scan and rewritten by a script during the port. |
| `{% set ns = namespace(…) %}`, loop scoping, `{% call %}` with arguments, `{% filter %}` blocks | a few | checked one by one in the week-1 spike. Where Jinjava differs, the template is rewritten to the plain form that both engines read the same way. |
| `safe` and `Markup` (7 uses) | 7 | allowed only in the console's own templates for markup that Elements macros build; module namespaces have no `safe` (section 9.6) |
| Route handlers that assemble context in Python (`routes/*.py`, 13,357 lines; `core/*.py`, 20,140 lines) | — | Java controllers per route group (10.8), and ports of `core/` helpers (menus, search, facts, designer forms, lakes, guides) as services. This is the bulk of the work. |

**Engine choice:** Jinjava is recommended over **Pebble** (faster and compiled, but Twig-like syntax, so every template is rewritten by
hand) and over **Thymeleaf** (a full rewrite in another model). Decision gate: if the week-1 spike measures a page render more than 20%
slower than today's Jinja2, or finds a gap that cannot be rewritten, Pebble is the fallback (open question O1).

## 4. One module runtime library, two hosts

The runtime is the glue drawn in section 1.1's picture.

- **`drishti-module-runtime`** (a Java library, a Maven module of the kernel's build, published with the SDK) is the **one
  implementation** of: reading `module.yaml` and `plugin.yaml`; the verification checks V1–V9 (signature, hashes, kernel and Elements
  ranges, claims, reserved names); the **class loader per module** with its export list; the **live route table** (immutable snapshots
  swapped on events, section 9.8); the **unload sequence's** generic steps and the inventory that the **absence suite** records
  (KERNEL_AND_MODULES section 12).
- **Built** in `drishti-module-runtime` (package `com.ash.drishtiplatform.framework.module.runtime`; [DEVELOPER_GUIDE.md section 1.5](../guides/DEVELOPER_GUIDE.md#15-the-module-runtime)):
  the `.dmod` packer, unpacker and hash list (`Dmod`; V2 verifies the hashes, an absent signature is a Health note until j), the manifest
  with every field of section 3.3 (`DmodManifest`), discovery (`ModuleDiscovery`), V1–V3 and V5–V8 (`ModuleVerifier`, `Claims`), V4 and the
  load order (`DependencyResolver`), the class loader per module (`ModuleClassLoader`, a Spring `SmartClassLoader` so no Spring cache keeps a
  module's classes), the child Spring context, the live route table (`RouteTable`), the registry of contributions with the unload order of
  KERNEL_AND_MODULES section 12.2 (`Contributions`) and the leak check (`LeakCheck`), behind one facade (`ModuleRuntime`) and the host's hooks (`ModuleHost`).
  Its tests build a module at test time and load, route and unload it leak-free. The kernel's start calls it once domain is a module.
- **Two hosts.** The **kernel** uses it for a module's server parts: Java and its child Spring context, Python items, packs, REST. The
  **console** uses it for the `console/` part: declared routes, the per-module Jinjava namespace, static files and the domain Elements
  library, Help pages and **context builders**. Each host adds only its own kind of contribution. No check, loader or route table exists
  twice (no dual machinery).
- **Which part goes where.** A `.dmod` is one file. The kernel unpacks it and loads everything except `console/` and `elements/`. A
  console receives **only the console part**: `console/`, `elements/` and `docs/`, with `DMOD.MF` and `DMOD.SIG`, streamed by the kernel
  (`GET /api/v1/modules/<id>/bundle/<version>`). The console verifies the bundle against the signed hash list itself (V2 on every host) and
  loads it only when the kernel reports the module active.
- **Context builders are Java** (from i5). A composed page's optional handler is a small class implementing
  `PageContext.Builder` from **`drishti-console-api`** (the console's half of the SDK, scope `provided`). It is given the person, the
  route's typed parameters and a `ModuleApi` client bound to the module's endpoints *as that person*, and it returns a map of plain
  values. It cannot register routes, read the raw request, set cookies or keep state (the architecture test fails a static or instance
  field that is not final and immutable). It lives in `console/java/<module>-console.jar`, loaded in the console's class loader for the
  module. **This supersedes the Python handlers** of decision Q14 (section 15).
- **The API proxy is console → kernel.** `/m/<id>/api/<path>` on the console forwards to `/api/v1/<prefix>/<path>` on the kernel that owns
  the module, as the person, with that kernel's token (section 9.5).
- **Unload in the console** (section 12.2, step 6): the module's route-table entries become off, its Jinjava environment and
  template cache are dropped, its static and Elements mounts are withdrawn, and its context-builder class loader is released. At the
  console's next rolling restart in P2 the loader goes; in P5 it goes at once, under the same leak check as the kernel's.

## 5. The console as a placement role (i5)

- In the cluster design (section 4.11), **a console is a node with the role `console`**. It registers with the cluster as a light
  member: no data, no compute, no vote in leader elections, no lake. It receives the cluster configuration version, the registry's
  module events and the console bundles placed on it.
- A module's **`console` part** (class `light`) is placed **on console nodes** like any other part: `console: { roles: [console] }` for every
  console, or named consoles (`consoles: [console-research]`) for a module that only some consoles show. **No compute node holds or
  serves a console part**, and no console holds server parts.
- Placement (section 4.11.2) places console nodes like the others: the node × part matrix has a column per console, and each placed
  console takes the module's console part from its server (`GET /public/modules/console/<id>/<version>`).
- A console with a missing or other-version bundle serves the module's pages as *unavailable* until it has the server's.
- The example: [examples/site/placement.yaml](../architecture/kernel-and-modules/examples/site/placement.yaml) (two consoles, one of them for
  research only).

## 6. One console, many kernels (i5)

![One console in front of two kernels: the finance production cluster and the sample cluster, each with its own modules, token and health; menus, pages and Help are the union, labelled per kernel; one kernel down greys only its pages](../architecture/kernel-and-modules/diagrams/console-multi-kernel.svg)

- **Configuration.** A console lists its kernels in `kernels:` (example:
  [examples/console/application.yaml](../architecture/kernel-and-modules/examples/console/application.yaml)). Each entry has an id (`finance`, `sample`), a
  label and colour for the header, the entry URLs (`backend.urls` with discovery, as today), its own token secret or OIDC audience, and
  limits (connections, timeouts). One kernel is the **identity kernel**, which verifies sign-in and maps identity to access (section 11).
- **Each connection has its own module set.** The console keeps a **route table per kernel** (from that kernel's registry). Menus, Home
  cards, Help, search and command words are the **union**, and each entry is **labelled with its kernel** when the console has more than
  one (*risk measure · Finance*, *Sample explorer · Sample*). A module id must be unique across the console's kernels. The same module on two
  kernels (production and UAT) is refused unless the second kernel's entry sets `prefix: uat`, which serves it at `/k/uat/m/<id>/…`.
- **The kernel switcher** in the header chooses the **current kernel** for kernel pages (Pivot, BI, Build, Data, Admin). With one kernel
  there is no switcher and today's addresses are unchanged. With several, kernel pages carry the kernel in the address (`/k/sample/pivot`),
  so a link always opens on the right kernel. Module pages need no prefix, because their module belongs to exactly one kernel. Mock-ups:
  section 17 (f).
- **Routing per kernel.** Every request to a kernel names the kernel: module pages by the module's owner, kernel pages by the address,
  search and Home by fan-out to all kernels (virtual threads, a deadline per kernel), with the results merged and labelled.
- **Failure isolation per kernel.** Each kernel connection has its own HTTP pool, a concurrency limit (a semaphore on virtual threads) and a
  circuit breaker. A slow or down kernel **greys only its own pages**: its menus show *unavailable*, its pages show the kernel's notice
  (*Sample is not answering; other areas work*), and its Home cards turn into notices. The other kernels' pages, and the console itself,
  are unaffected. Health shows one row per kernel.
- **Security: per-kernel tokens, never shared.** A person's call to kernel A carries a token minted for A only (a console-signed JWT with
  audience A, or an OAuth token exchanged for A's audience: section 11). The console never sends one kernel's token or data to another kernel. Roles are **per kernel**:
  the console asks each kernel `/api/v1/me` and shows only what that kernel allows. A page never mixes two kernels' data, except Home and
  search, where each card or hit is fetched from its own kernel as the person and labelled. Session isolation applies per person and per
  kernel.
- **White label per console.** The console's `distribution:` decides the **presentation**: brand, theme, the lenses offered, Home, which
  modules are shown and the docs. Each kernel's distribution decides **what is loaded** there. What a person sees is the intersection of
  the console's distribution and the modules active on its kernels, filtered by the person's roles on each kernel. So one estate can run
  a *Drishti Finance* console for the bank's desks in front of the finance kernel, and a *Drishti Research* console in front of finance
  and sample, with different brands and the same kernels.

## 7. Python's future

Python stays **only where it is genuinely needed**: notebooks, the transform editor, Python compute packs and feeds scripts. These run as
**kernel-managed Python workers** (the kernel's sandboxed Python pool on compute nodes: strict sandbox, per-run import path, audit line,
the person's row rules), **never in the console**.

| Today | What it does (checked in the code) | Where it goes |
|---|---|---|
| `core/notebook.py` (304 lines), `routes/notebook_routes.py` (317) | the notebook's document (YAML cells), the masked extract and the SQL cell. The console already runs no code: SQL and Python cells run on the kernel | the document handling and pages move to the Java console (group G10). **Python cells stay on the kernel's Python workers.** SQL cells stay on the kernel. |
| `core/transform_editor.py` (202), `routes/transform_routes.py` (140) | turns a Transform spec into a Python item and a dataset, and **parses Python source back into steps with `ast`** | the page moves to the console. **The parse and generate steps move to a kernel Python worker** as a tooling call (`POST /api/v1/python/transform/parse` and `/render`), because they need a Python parser and the console has none. |
| `routes/python_routes.py` (72) | pages and proxies for Python items | Java controllers (G10). The items run where they run today, on the kernel. |
| `core/arrow_answer.py` | passes the kernel's Arrow bytes through unchanged; `decode` for tests and scripts | the Java console passes the bytes through the same way. `decode` stays only in the test helpers and the Python client. Arrow Flight later retires the hand-written writers ([INTEGRATION_GUIDE.md](../guides/INTEGRATION_GUIDE.md)). |
| `web/static/calc/*.py` with `drishti_calc-worker.js` | **Calc: Pyodide (CPython on WebAssembly) in a Web Worker of the person's browser**, reading data through the page with the person's session | **kept as it is**: it is client-side. The Java console serves `/pyodide/<version>/` and `/static/calc/` as vendored static files, and `routes/calc_routes.py` (109 lines, the reads as the person) becomes a Java controller. |
| Python compute packs, BI Python visuals and measures | already in the kernel's Python pool | unchanged (section 4.6) |
| Feeds and their refresh scripts | feed runs scheduled by the kernel; standalone `.py` scripts with `.sh` and `.ps1` launchers | feed runs on kernel Python workers placed with the module's `feeds` part; the standalone scripts stay tools for administrators |
| `tools/drishti.py` and the other command-line tools | clients of the kernel's API | unchanged: they are clients, not the console |

## 8. Migration: the strangler

![The strangler migration: the Java console fronts every request from the first day, serves the migrated route groups itself, and proxies the rest to the Python console on loopback; the Python console shrinks group by group to zero and is deleted](../architecture/kernel-and-modules/diagrams/console-strangler.svg)

1. **The Java console fronts everything from the first day.** It takes the public port, owns sign-in and sessions, serves the static
   files and Elements, and serves every **migrated route group** itself. Every other path is **proxied to the Python console**, which then
   listens on loopback only (`127.0.0.1`).
2. **Identity for the proxied groups.** The Java console mints the per-request identity token that the Python console already accepts
   (today's HS256 token, which carries the user and their current roles) and sends it in a front header. The Python console runs in
   *front mode*: it accepts identity only from that header, refuses direct connections and runs no sign-in of its own. A person signs in
   once, on the Java console.
3. **One group at a time.** A group moves when **its Playwright browser tests pass against the Java console** with the rest still proxied.
   The group's entry in `config/console/legacy-routes.yaml` is deleted in the same merge (one owner per path at every moment).
4. **The Playwright browser tests stay unchanged.** About 32,000 lines in 148 files test over HTTP, so they cannot tell which process
   answered. They run against the Java front from the first merge, which proves the whole product at every step. This is the main
   safeguard against regressions.
5. **Unit tests are replaced per group.** The pytest unit tests that call Python routes or `core/` helpers (68 files) are replaced by
   **JUnit and MockMvc** tests for that group's controllers and services, and deleted with the Python code they tested.
6. **The Python console is deleted** when the last group moves: `drishti-console/` Python sources, `run_drishti_web.py`, the console's
   `requirements.txt` and its virtual environment for serving. The browser tests then move to the console's own test tree (still
   Playwright, the test runner's Python stays a test tool). No dual machinery remains.

**The route groups, in order** (sizes from the code on `970160f9f`: route-file lines and route count, templates; `core/` helpers, 20,140
lines, move with the groups that use them). The full table with the files of each group is
the route-group migration order (this plan).

| # | Group | Route files (lines · routes) | Templates | Why this place |
|---|---|---|---|---|
| G0 | **Shell and serving**: sign-in, sessions, static, Elements, live channel, the proxy, module page hosting | 4 files (521 · 15) + `core/app.py`, `auth.py`, `channel*.py`, `backend.py`, `cluster.py` | `base.html`, `_macros/` (6), `auth/` (2) | the front itself; nothing works without it |
| G1 | **Domain and economy pages**: the proving ground | `plugins/<domain>` (3,548 lines of Python, 65 routes) | 20 | the first module pages on the Java host, through the shared runtime, declared routes and the API proxy |
| G2 | **Admin** | 18 files (3,868 · 200) | `admin/` (44), `monitor/` (2), `servers.html` | large but plain forms over kernel APIs; administrators test it first |
| G3 | **Terminal, Home, data and search** | 8 files (1,750 · 50) | `terminal/` (26), `landing.html` | the daily screens; moves after the Admin group has proved the patterns |
| G4 | **Pivot and BI** | 9 files (1,715 · 98) | `bi/` (20), `workspace/` (2), reports (2) | heavy fan-out; the virtual-thread gain shows here |
| G5 | **Explain, approvals, alerts, collaboration** | 8 files (1,244 · 59) | 8 (`explain`, `approvals`, `alerts`, `inbox`, `subscribe`) | live-channel users |
| G6 | **Embed** | 4 files (1,185 · 44) | `embed/` (1) | token sign-in for embeds; after the security patterns are settled |
| G7 | **Designers, Build, Studio, forms** | 5 files (1,844 · 72) | `designer/` (4), `build/` (10), `studio/` (2), `_designer_kit.html` | the largest JavaScript-facing contracts |
| G8 | **Help** | 1 file (364 · 13) | `help/` (9) | the Help merge of modules (section 4.7) |
| G9 | **AI assistant** | 1 file (213 · 5) | — | small |
| G10 | **Notebooks, Python, transforms, Calc** | 4 files (638 · 24) | `rupaka/notebook.html` (counted in G4) | last: the transform parse moves to kernel Python workers first (10.7) |

## 9. Tests and the performance proof

| Test | Proves |
|---|---|
| **Browser suite, unchanged** | the full Playwright suite passes against the Java front at every merge, and at the end against the Java console alone |
| **Render equality** | each template rendered by Jinja2 and by Jinjava from recorded contexts gives the same HTML (whitespace normalised), until the group moves |
| **Latency per page** | for the 30 most used pages, p50 and p95 server time and time to first byte, Python console against Java console, on the benchmark machine with the demo lake. The budget is **no page slower**, and the fan-out pages (Home, Pivot, BI report, risk measure explorer) **at least 30% faster** at 50 concurrent people. Recorded in [BENCHMARK.md](../admin/BENCHMARK.md). |
| **Two people at once** | every group's MockMvc tests run two people concurrently and fail on any shared per-person state (the session-isolation rule; architecture test on singletons) |
| **Kernel isolation** | with two kernels, stop one: its pages show the notice and the other kernel's pages and Home answer within budget; no token for one kernel ever reaches the other (a recording kernel stub) |
| **Windows** | the console runs on the Windows QA machine as a jar with Java only: no Python and no native binary for the UI |

## 10. Risks and mitigations

| Risk | Mitigation |
|---|---|
| **Jinjava compatibility gaps** (filters, scoping, `namespace`, `call` blocks) | a week-1 spike ports the 10 most complex templates. The render-equality test covers every template, and differences are rewritten to the common form. Pebble is the fallback (O1). |
| **Session migration** | sessions are not migrated: on the switch, people **sign in again once** (announced in the release notes). Saved work, tokens and preferences live on the kernel and are untouched. |
| **Performance not proved** | the latency-per-page benchmark (10.9) is a gate for every group, not only at the end. A group that is slower does not move until it is fixed. |
| **Windows QA** | a plus: the UI becomes a jar on Java, with no Python environment to install for the console. Native-binary rules are unchanged. |
| **Test-suite runtime** | the browser suite already runs on all 24 threads with per-worker fixtures. The Java console starts faster than the Python console with its plugins, and MockMvc unit tests run in seconds. The proxy hop during the migration is measured, and its cost is gone at the end. |
| **Two consoles during the migration** | it is a strangler, not dual machinery: each path has exactly one owner at every moment (`legacy-routes.yaml`), the Python console is loopback-only behind the Java front, and it is deleted at the end of i5. |
| **The bulk of `core/` logic** (menus, search, facts, designer forms) | ported service by service with its existing unit tests turned into JUnit tests first. Logic that belongs on the kernel (anything that computes a number) moves to the kernel instead (the server-computes-risk rule). |

## 11. Enterprise single sign-on (i5)

**Decided by the owner on 2026-11-08: i5 includes how Drishti integrates with enterprise single sign-on.** Authentication and SSO move from
j to i5, because the Spring Boot console's security chain is where they belong. j keeps roles, licensing, module signing, audit and
hardening (section 14.2). Roles, row rules and the access chain are [the access model](../architecture/KERNEL_AND_MODULES.md#19-the-access-model-licence-module-lens-function-permission); this section does not repeat them.

**What exists today, and stays true.** OpenID Connect sign-in is built: the Python console runs the browser redirect and the **server verifies
every ID token itself**, maps the provider's groups to roles (`drishti.security.oidc.role-map`), creates the user on first sign-in, and
re-checks the session every `auth.recheck_seconds`. A user disabled in Drishti stays out whatever the provider says, and one break-glass
administrator keeps a password ([ADMIN_GUIDE.md section 5](../guides/ADMIN_GUIDE.md#5-single-sign-on-openid-connect)). i5 keeps every one of
these rules and moves the browser side into Spring Security.

![Enterprise single sign-on: the browser goes to the console, the console runs authorization code with PKCE at the identity provider, the identity kernel maps the verified claims to roles, lenses and modules, the console keeps the session, and each call carries a token for that kernel only](../architecture/kernel-and-modules/diagrams/sso-flow.svg)

**Protocols**, all through Spring Security in the console:

| Protocol | Use | Spring Security |
|---|---|---|
| **OpenID Connect** (preferred) | every modern IdP: authorization code with **PKCE**, `state` and `nonce`; the client authenticates with `private_key_jwt` where the IdP supports it, else a client secret | `oauth2Login` with one `ClientRegistration` per provider |
| **SAML 2.0** (second) | IdPs or sites that only offer SAML (older ADFS farms, some Ping set-ups): SP-initiated, signed assertions, encrypted where the IdP supports it | `saml2Login` with a `RelyingPartyRegistration` from the IdP's metadata |
| LDAP / Active Directory bind (optional) | sites without an IdP: the person's password checked by a bind over LDAPS, never stored | `ldapAuthentication` (bind only, no password comparison) |
| Kerberos / SPNEGO (optional) | desktop SSO inside a Windows domain, no prompt at all | the Spring Security Kerberos extension, falling back to OIDC or SAML |

**Providers.** One block per provider in the console's configuration; full examples in
[examples/console/application.yaml](../architecture/kernel-and-modules/examples/console/application.yaml):

| Provider | Protocol | Issuer or metadata | Groups claim |
|---|---|---|---|
| Microsoft Entra ID (Azure AD) | OIDC | `https://login.microsoftonline.com/<tenant>/v2.0` | `groups` (object ids) or app `roles`; more than 200 groups arrive as an overage claim, so **app roles are recommended** |
| Okta | OIDC | `https://<org>.okta.com/oauth2/<server>` | `groups` (a claim added on the authorization server) |
| Ping (PingFederate, PingOne) | OIDC or SAML | `https://<ping>/as` or the SAML metadata URL | `memberOf` or a mapped `groups` attribute |
| ADFS | OIDC (ADFS 2016+) or SAML | `https://<adfs>/adfs` | `group` or `role` claims from the claim rules |
| Keycloak | OIDC | `https://<host>/realms/<realm>` | `groups` mapper, or realm roles at `realm_access.roles` |
| Google Workspace | OIDC | `https://accounts.google.com` | none in the ID token: groups come from the Directory API by a service account, or the site maps by the `hd` domain and e-mail lists |

**Identity to Drishti access.** The identity kernel stays the authority (one registry, ACCESS_MODEL section 2):

- After the console has verified the ID token (or SAML assertion), it sends it to the **identity kernel**, which **verifies it again
  itself** (issuer, audience, signature from the IdP's JWKS, expiry, nonce), as it does today. The console is never the only check.
- The mapping from IdP groups and claims to **roles, lenses and module access** lives in **one file**, `config/security/identity-map.yaml`
  (it grows from today's `drishti.security.oidc.role-map` and replaces it, one way): claim names, `groups → roles`, `groups → lenses`,
  `groups → modules` (within what the licence allows), the default when nothing maps (refuse), and per-provider overrides. A change is a
  **four-eyes proposal** in the Approvals inbox, and it is audited. Example:
  [examples/site/identity-map.yaml](../architecture/kernel-and-modules/examples/site/identity-map.yaml).
- **Just-in-time users**: the first sign-in creates the user, with no password. Later sign-ins update the name, e-mail and roles (when
  `roles-from-provider: true`). Every creation and refusal is audited (`user-provisioned`, `login-sso-refused`), as today.
- **SCIM 2.0** provisioning and de-provisioning (users and groups pushed by the IdP, so a leaver is disabled before they try to sign
  in) comes **later**, as an optional endpoint on the identity kernel (open question O9).

**Token propagation, console to kernels:**

- **The console never forwards the browser's IdP token.** Each call to a kernel carries a token **made for that kernel only**: audience =
  the kernel's id, a life of 2 minutes, the person's subject, their identity kernel's session id and the request id.
- **Recommended: a console-signed JWT** (ES256, the console's key pair, its public keys at `/.well-known/jwks.json`; each kernel lists the
  consoles it trusts by issuer and JWKS URL). This replaces today's shared HS256 secret, so no kernel holds a key that could mint tokens.
  **Option for sites that require IdP-issued tokens: OAuth 2.0 token exchange** (RFC 8693; Entra ID's on-behalf-of flow), one exchange
  per kernel audience, cached for the token's life (open question O8).
- **One console, many kernels**: one token per kernel, never shared (section 6). Roles are resolved by each kernel for itself.
- **The kernel validates** issuer, audience, expiry, signature (JWKS, with the key id), then applies the person's roles and row rules
  (ACCESS_MODEL), exactly as for any other caller.
- **Identity flows on**: the person's id is on every audit line, and on every Python worker run (the run's audit line and the row rules
  applied to its frames), so a notebook cell or a transform is attributed to the person who ran it.

**Non-browser access:**

| Who | How |
|---|---|
| People on the command line (`drishti.py`, deploy, `.ready` loaders run by hand) | **OAuth 2.0 device code**: a login command of the CLI would print a code and a URL, the person signs in at the IdP (MFA included), and the CLI keeps a short-lived token in the OS keyring |
| Schedulers, CI, ETL jobs, deploy pipelines | **OAuth 2.0 client credentials** (a service principal per job, mapped to a service account in `identity-map.yaml`), or today's **API tokens with scopes** for service accounts ([ADMIN_GUIDE.md section 6](../guides/ADMIN_GUIDE.md#6-api-tokens), a module's `tokens/token-scopes.yaml`) |
| Everyone | **no passwords on command lines** or in scripts: tokens from the environment (`DRISHTI_TOKEN`) or the keyring only |

**Sessions:**

- **Timeouts**: idle (30 minutes) and absolute (12 hours) on the console session, both configurable. Refresh tokens are used only to
  check that the person is still allowed, never handed to the browser.
- **MFA is delegated to the IdP**. The console can require it (`acr_values`, or an `amr` claim it checks) for Admin and for four-eyes
  approvals (step-up).
- **Single logout**: OIDC **back-channel logout** (the IdP calls the console, which ends every session of that IdP session) and
  front-channel logout as a fallback; **SAML SLO**. Sign-out in Drishti calls the IdP's end-session endpoint.
- **Revocation**: a person disabled in Drishti, or removed at the IdP, loses access **within `auth.recheck_seconds`** (10 s by default; the
  identity kernel's session check on every request, as today) or at once on a back-channel logout or a SCIM de-provision.

**Several consoles and key rotation:**

- Consoles behind a load balancer share the **session store** (Spring Session JDBC on the site's PostgreSQL, the database rules), so any
  console serves any person and a logout ends the session everywhere. No sticky sessions are needed.
- **IdP keys rotate** without a restart: JWKS and SAML metadata are fetched and cached, refreshed on an unknown key id and every
  `security.sso.metadata-refresh-minutes` (60). The console's own signing key rotates the same way (two keys in its JWKS during the
  overlap).

**Local development and demos:** today's built-in sign-in (users and passwords in the identity kernel) stays for laptops, demos and the
break-glass administrator. On a console where it is the only method, every page shows a **not for production** banner, and Health warns.

**Testing (Windows-safe, no containers):** the integration tests use an **in-process mock IdP**, a Java OIDC mock server started by the
test (for example `mock-oauth2-server` as a test dependency) and a SAML test IdP that signs fixed assertions with a test key, so the suite
runs on the Windows QA machine with Java only (no Keycloak container, no native binary). The tests cover code + PKCE, a bad `nonce`,
a wrong audience, an expired token, a rotated key, the group mapping, JIT creation, back-channel logout, and **a token for kernel A
refused by kernel B**. Real providers are checked at **site acceptance** with a checklist per provider in the SSO guide.

**Where secrets live:** client secrets, private keys for `private_key_jwt`, SAML signing keys and the console's JWT signing key are in the
site's **secret store** or the environment (`${secret:…}` references, `DRISHTI_*` variables), **never** in configuration committed to git and
**never in a module** (section 5.10).

**Documentation (an i5 deliverable).** The **SSO integration guide** is a rewrite of [ADMIN_GUIDE.md section 5](../guides/ADMIN_GUIDE.md#5-single-sign-on-openid-connect),
the existing home of sign-in for administrators (not a new document): step-by-step set-up for **Entra ID, Okta, Ping and ADFS, and
Keycloak**, claim-mapping examples, logout, the CLI's device code, and troubleshooting (clock skew, wrong audience, the groups overage,
the redirect URI). It is paired with one **SSO tutorial** (the two-docs rule) and with the per-provider site-acceptance checklists.
DEPLOYMENT_AND_QA_GUIDE links to it from its configuration step.

**If i5 were skipped**, SSO would fall back to j on the Python console: the same identity map, token per kernel and logout rules, built
on the Python console's OIDC code instead of Spring Security.

