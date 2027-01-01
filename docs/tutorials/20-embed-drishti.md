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
<!-- help
kind: tutorial
track: build-apps
minutes: 25
level: intermediate
-->
# Tutorial 20 · Embed Drishti

Your own web application can show a live Drishti view **inside its own page**, with no iframe: `<drishti-view>` (Drishti Elements). The user is **your** user, signed in to **your** application; Drishti never sees their password, and your page never sees Drishti's secrets. In this tutorial you register a host application in **Admin → Embedding**, write a host page on its own origin under a strict content-security policy, watch a view appear in it, and meet the token and the limits. The pieces and every attribute are in the [integration guide](../guides/INTEGRATION_GUIDE.md#1-embed-drishti-in-your-pages); this page is the one task.

## Time to complete

About 30 minutes.

## Before you start

- The quick-start environment ([tutorial 1, Part A](01-first-15-minutes.md#step-2--start-the-server-and-the-console-with-sign-in-on)): the demo lakes, the server and the console with sign-in on. The host page shows one entity of the `economy` kind of the `world-economy` pack (on by default), such as `ECON-ABW`.
- Embedding is **off by default**; step 1 turns it on. You need a third port for the host application (the commands below use 17944), and the two users `viewer` and `author` in Drishti (step 2).
- The sample host [tools/elements-demo](../../tools/elements-demo/README.md) is a small Python program with its own sign-in and backend that does the token exchange of step 4; its page is written for its own kinds, so this tutorial uses it for its backend and the page of step 5 for the view. It signs with a **demo key** that ships in the repository: never use it for anything real.

## What you will learn

- how to **register** a host: exact origins, how it signs in, scopes and the kinds it may show;
- what the **embed token** is, and why it is short-lived, read-only and always masked;
- what the host page needs: one script line, a token provider and a CSP that names the console and nothing else;
- the **limits** and the codes you will meet.

## Step 1 · Switch embedding on

**From the command line**, on the server and on the console, before they start (the same two addresses in both). This tutorial runs the host on the same machine as Drishti, so the addresses are loopback here; a real host names the machine's real address:

```bash
export DRISHTI_EMBED_ENABLED=true
export DRISHTI_PUBLIC_URL=http://127.0.0.1:18480        # the server's address as the host's backend reaches it
export DRISHTI_CONSOLE_URL=http://127.0.0.1:17480       # the console's address as the browser reaches it (the token's audience)
```

**The YAML** is the server's `drishti.embed` block (your site settings file; every key is in [CONFIGURATION.md](../admin/CONFIGURATION.md), the `drishti.embed.*` rows):

```yaml
drishti:
  embed:
    enabled: true                              # DRISHTI_EMBED_ENABLED
    issuer: http://127.0.0.1:18480             # DRISHTI_PUBLIC_URL: the iss of embed tokens
    audiences: [http://127.0.0.1:17480]        # DRISHTI_CONSOLE_URL: the consoles that may accept them
```

The console has its own `embed.enabled` (`DRISHTI_EMBED_ENABLED`) and `embed.max_streams`. **In the UI** nothing changes until Admin → Embedding opens, in step 3.

(Sign-in must already be on: embedding needs `DRISHTI_SECURITY_ENABLED=true` on the server, which the run configuration sets. In the IDE, add the three
variables to the run configurations **Drishti: run server (demo)** and **Drishti: run console** under *Environment variables*. The pictures were made on ports 18943 and 17943; yours are 18480 and 17480.) Restart both. Without the setting the embed calls are refused. You should see **Admin → Embedding** open once both are back (step 3).

## Step 2 · Two users the host will sign in

The sample host has two users, `viewer` and `author`. A host application tells Drishti **who** its user is; Drishti refuses a stranger, so both must exist in Drishti too. As the administrator make them under **Admin → Users → New user**: `viewer` with the role `viewer` and `author` with the role `author`, any password (the host never asks for it; Drishti never sees it), *Must change at first sign-in* unticked. You should see both in the **Users** list. **From the command line:** there is no `drishti.py` command that creates a user; **the YAML:** none, users are kept by the server.

## Step 3 · Register the host application

**In the UI.** Open **Admin → Embedding**.

![Admin, Embedding: "No host application is registered" and a New application button](img/t16/01-embedding-empty.jpg)

You should see the empty list and **New application**. Press it.

Fill it in:

| Field | Value | Why |
|---|---|---|
| Name, Id | `Harbour CRM`, `harbour-crm` | the id is what the host's backend names itself with |
| Origins | `http://127.0.0.1:17944` | the **exact** origin of the host's pages (scheme, host, port, no path). A page on any other origin is refused (`DRS-8002`); `null` and wildcards are refused |
| How it signs in | **Both** | a **client secret** (shown once) and a **public key** (a JWK set): the host's backend authenticates with the secret and signs a short assertion about its user with its private key. For the sample host paste the JWK set made from `tools/elements-demo/demo-host-key.json` (its public half: `n`, `e`, `kid`) |
| Scopes | `embed:view`, `embed:about` | what the host may ask a token for: views and the About text |
| Kinds | `economy` | an allow-list of the kinds the host may show; a report is `report:<name>` (every report: `report:*`); empty means everything the user's roles open |
| Calls per minute, per user per minute | `6000`, `600` | the defaults (600 and 60) are for a quiet page; a live view asks again at every tick |
| Token life | `300` seconds | the lifetime of a token; never more than the server's `drishti.embed.token-max-seconds` |

Press **Register**.

![Client secret for Harbour CRM: "Copy it now. This is the only time it is shown; Drishti keeps only a hash."](img/t16/03-secret-once.jpg)

You should see the client secret, shown **once** (Drishti keeps only a hash of it). Copy it; you give it to the host application's backend (an environment variable or a secret store, never a web page). Press **I have stored it**.

You should see the application: its origin, the two ways it signs in, the scopes and kinds, `enabled`, and a usage column (`0 tokens · 0 calls`). **From the command line** there is no `drishti.py` command for embedding; the registration is the call `POST /api/v1/admin/embed/apps` (the body is in [API_REFERENCE.md](../guides/API_REFERENCE.md), the same fields as the table) made as the signed-in administrator, as the page does. **The YAML:** each registered application is kept as one file under `admin/embed-apps/` of the content store (`drishti.embed.store: content`); the page writes it, you do not edit it. A a **rotate** (new secret, with a grace period during which the old one still works), **disable** and **delete** are buttons on the row.

## Step 4 · The host application

**In the UI** this step is outside Drishti: the host's own page and backend. **The YAML:** none. **From the command line:**

The host is a few files: a page, a script, and a **backend** that asks Drishti for a token for the signed-in user. Start it with the secret you copied:

Run these from the Drishti folder (the repository root, or the install folder of a release).

```bash
python3 tools/elements-demo/server.py --port 17944 --app harbour-crm \
    --console http://127.0.0.1:17480 --server http://127.0.0.1:18480 --secret="<the secret>"
```

You should see the host's backend start on port 17944. A host page has **one Drishti line**, an element, and a token provider:

```html
<script type="module" src="http://127.0.0.1:17480/embed/v2/elements/2/drishti-elements.js" crossorigin="anonymous"></script>
...
<drishti-view id="main" kind="economy" entity="ECON-ABW" theme="light"></drishti-view>
```

```javascript
DrishtiElements.configure({
  tokenProvider: async () => {                     // YOUR backend, not Drishti: it holds the client secret
    const r = await fetch('/api/drishti-token', { cache: 'no-store' });
    const b = await r.json();
    return { token: b.token, expiresAt: Date.now() + b.expiresIn * 1000 };
  }
});
```

The backend's route does the **token exchange** (RFC 8693) with Drishti, server to server: it signs an assertion about its user with its private key and sends it with the client secret.

```text
POST /api/v1/embed/token            (from the host's backend to the Drishti server)
Authorization: Basic base64("harbour-crm:<the secret>")
grant_type=urn:ietf:params:oauth:grant-type:token-exchange
subject_token=<a JWT the host signs: iss harbour-crm, sub author, aud <the token endpoint>, exp in 60 s>
subject_token_type=urn:ietf:params:oauth:token-type:jwt
audience=http://127.0.0.1:17480            (the console)
scope=embed:view embed:about
-> {"access_token": "<JWT>", "issued_token_type": "urn:ietf:params:oauth:token-type:access_token", "token_type": "Bearer", "expires_in": 300,
    "scope": "embed:view embed:about"}
```

The token the page receives is a short **ES256** JWT; its header and claims are plain to read (here decoded from a real one):

```text
header   {"alg": "ES256", "typ": "drishti-embed+jwt", "kid": "emb-1602301c91fc"}
claims   {"iss": "http://127.0.0.1:19590", "aud": "http://127.0.0.1:19591", "sub": "author", "azp": "harbour-crm",
          "scope": "embed:view embed:about", "origins": ["http://127.0.0.1:17944"], "iat": 1792278895, "exp": 1792279195,
          "jti": "emb_ikzuTg317DGVdoqv", "typ": "drishti-embed+jwt"}
```

Notice **five minutes** (`exp - iat = 300`), the application (`azp`), the **origin** it is good for and its **scope**. On every call the server checks all of them and acts as that user, read-only, with every field mask applied ([INTEGRATION_GUIDE.md](../guides/INTEGRATION_GUIDE.md#141-the-token-exchange) lists the checks). The library asks the provider for a new token a minute before the old one ends, so nothing redraws.

## Step 5 · A live view in someone else's page

**From the command line:** none (a browser step); `python3 tools/drishti.py view get economy/ECON-ABW` prints the same entity as the console shows it, for comparison with the masks. **The YAML:** none.

Serve a page of your own from the host's origin (`http://127.0.0.1:17944`) with the script line, the token provider and the element above, and open it signed in as `author`.

You should see **your** page's chrome around **Drishti's** view of `ECON-ABW`: its title, key figures and panels. The element draws what the server sends for the entity; your page decides which entity it shows (step 8). A click on a link inside the view raises the element's `drishti:navigate` event and your page decides what to do with it.

Embedded views **always mask**: the `author` role holds the `raw` power in the console, but through an embed token every masked field reads `•••`. Open the same entity in the console beside it to compare.

## Step 6 · The strict policy the page keeps

**From the command line:** `curl -sI http://127.0.0.1:17944/ | grep -i content-security-policy` shows what your host really sends. **The YAML:** none in Drishti; the policy is the host's header.

Serve the host page with the policy a careful host would have: no inline script or style, no frames, and **only the Drishti console beyond itself**:

```text
Content-Security-Policy: default-src 'self'; script-src 'self' http://127.0.0.1:17480; style-src 'self'; font-src http://127.0.0.1:17480; connect-src 'self' http://127.0.0.1:17480; img-src 'self' data:; object-src 'none'; base-uri 'none'; form-action 'self'
```

You should see the console's address in exactly three directives (`script-src`, `font-src`, `connect-src`) and **no violations** in the browser's console: the elements adopt their style sheets, add the icon font through the `FontFace` API, draw charts on a canvas and build a report's DOM with `textContent`, so a page that blocks inline code still works. A host that enforces **Trusted Types** adds `require-trusted-types-for 'script'; trusted-types drishti-elements` and nothing else.

## Step 7 · Usage, limits and what to do when it says no

**From the command line:** `GET /api/v1/admin/embed/apps` lists the applications with their usage. **The YAML:** `drishti.embed.token-max-seconds` (900) caps a token's life; an application's own rates and token life are fields of its registration (step 3).

**In the UI.** Back in **Admin → Embedding**:

![The Embedding list after the host ran, scrolled to its Usage column: 7 tokens, 100 calls, 0 live, 0 refused, last used](img/t16/09-usage.jpg)

You should see the usage of the application: **tokens** issued, **calls** made, how many are **live** (open streams), and **refused** calls counted by code. (Each number counts since the console started.) The limits are the application's: `callsPerMinute` for the whole application and `userCallsPerMinute` for each user. A live view asks again at every tick, so a low limit shows quickly.

You should see `DRS-8004 over the embed call rate; retry in 51 s` in the visuals that were refused, and a **Retry** button: the element retries by itself when the time is up, and tells the host with a `drishti:error` event (`fatal: false`). The ones you will meet:

| Code | Meaning | What to do |
|---|---|---|
| `DRS-8001` (401) | the token is missing, forged, expired or for another audience | check your provider returns a fresh token and that `audience` is the console's public address |
| `DRS-8002` (403) | this origin is not one of the application's | register the **exact** origin in Admin → Embedding |
| `DRS-8003` (403) | the application is unknown or disabled | it was disabled or deleted |
| `DRS-8004` (429) | over the call rate, or too many open streams | raise the application's rates, or `embed.max_streams` |
| `DRS-8005` | the application may not show this kind | add the kind to its list |
| `DRS-8006` (410) | a library version this console no longer serves | pin the version the answer names |
| `DRS-5002` (403) | a path or scope the embed token does not open (an embed token never writes) | give the application the scope it needs |

If an element stays in `loading` with no event at all, the token provider never answered: open the browser's network tab; the first request is to **your** backend.

## Step 8 · Your page picks the entity

**In the UI** the host's input drives the element. **From the command line and the YAML:** none; it is the host's HTML.

An embedded view is responsive like the console's own pages: at a phone width (390 px) its panels stack in one column.

The element draws what the server sends for one entity; **what picks the entity is the host's own page**. Set `kind` and `entity` and the element reloads in place and cancels the request it was making:

```html
<input id="pick" type="search" placeholder="An economy id, such as ECON-AFG">
<drishti-view id="v" kind="economy" entity="ECON-ABW"></drishti-view>
<script type="module">
  document.getElementById('pick').addEventListener('keydown', (e) => {
    if (e.key === 'Enter') { document.getElementById('v').setAttribute('entity', e.target.value.trim()); }
  });
</script>
```

You should see the view follow the id you type. Pinning the library version with its integrity hash, the React, Vue and Angular samples and the rest are in [INTEGRATION_GUIDE.md](../guides/INTEGRATION_GUIDE.md#110-versions-integrity-and-lifecycle).

## Next steps

- [INTEGRATION_GUIDE.md](../guides/INTEGRATION_GUIDE.md): every attribute, property, method and event of the elements ([1.5](../guides/INTEGRATION_GUIDE.md#15-the-elements-one-by-one)), pinning a version and the integrity file ([1.10](../guides/INTEGRATION_GUIDE.md#110-versions-integrity-and-lifecycle)), the React, Vue and Angular samples ([1.7](../guides/INTEGRATION_GUIDE.md#17-react-angular-and-vue)), the cookbook and the Content-Security-Policy.
- [The distribution guide](../guides/rupaka/DISTRIBUTION_AND_ALERTS.md#1-distribution-the-reports-page-export-and-subscriptions): the reports a host application's users receive.
- [Tutorial 17](17-data-out-with-arrow-flight.md): the same data to a program instead of a page; the API 1.0 Python SDK is the third way out.
- [Tutorial 24](24-customize-a-live-page.md): change a live page, not only embed it.

## If something goes wrong

| You see | Meaning |
|---|---|
| the element says `DRS-8002` | the page's origin is not registered **exactly** (scheme, host and port): `http://localhost:17944` and `http://127.0.0.1:17944` are different origins |
| `Drishti refused the token request` from the host | the backend's secret is wrong, the user does not exist in Drishti, or the scope asked for is not one the application was given (the sample host asks for `embed:view embed:about`) |
| the page is blank and the browser console shows a CSP violation | the host's policy does not name the console in `script-src`, `font-src` and `connect-src` |
| the view shows `•••` where the console shows figures | by design: an embed token always masks |
| the user is signed in to Drishti but the host says "not signed in" | the host and Drishti sign users in separately; the host's own sign-in decides who its user is |
