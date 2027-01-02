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
# Administration guide: people, access and lenses

This guide is for the people who run Drishti for others. It covers who may sign in and how (users, passwords, single sign-on, API
tokens, embedding), what each person may open (roles, powers, packs), where all of that is stored, what each person is shown (lenses and
editions, Home, branding), and the switches that turn a command, a compute engine or a module off. You need the **admin** role for
almost everything here; it is all under **Admin** in the top bar. Every setting named here is described in full in
[CONFIGURATION.md](../admin/CONFIGURATION.md); the endpoints are in [API_REFERENCE.md](API_REFERENCE.md).

## Contents

1. [Signing in and out](#1-signing-in-and-out)
2. [Your first ten minutes: add a person](#2-your-first-ten-minutes-add-a-person), with [the demo user](#27-the-demo-users)
3. [Roles](#3-roles)
4. [Packs per user](#4-packs-per-user)
5. [Single sign-on (OpenID Connect)](#5-single-sign-on-openid-connect)
6. [API tokens](#6-api-tokens)
7. [Embedding host applications](#7-embedding-host-applications)
8. [Who looked at what: the access log](#8-who-looked-at-what-the-access-log)
9. [The identity database](#9-the-identity-database)
10. [Rules Drishti enforces](#10-rules-drishti-enforces)
11. [The users and roles API](#11-the-users-and-roles-api)
12. [What a lens is](#12-what-a-lens-is)
13. [Run a whole instance as Drishti Finance or another distribution](#13-run-a-whole-instance-as-drishti-finance-or-another-distribution)
14. [Offer lenses to people](#14-offer-lenses-to-people)
15. [Home: the lens's Home, cards and chips](#15-home-the-lenss-home-cards-and-chips) ([15.1 Configuring role Homes](#151-configuring-role-homes))
16. [The shipped lenses](#16-the-shipped-lenses)
17. [Customise a lens without forking it, and white-label it](#17-customise-a-lens-without-forking-it-and-white-label-it)
18. [Make your own lens](#18-make-your-own-lens)
19. [Lenses in a cluster](#19-lenses-in-a-cluster)
20. [Functions (FUNC): every command, and turning one on or off](#20-functions-func-every-command-and-turning-one-on-or-off)
21. [Compute engines on or off](#21-compute-engines-on-or-off)
22. [Modules on or off](#22-modules-on-or-off)
23. [Data bindings](#23-data-bindings)
24. [White label: distributions](#24-white-label-distributions)
25. [Modules](#25-modules)
26. [Troubleshooting](#26-troubleshooting)
27. [AI: model providers and MCP servers](#27-ai-model-providers-and-mcp-servers)
28. [Write-back and approvals](#28-write-back-and-approvals-switch-on-and-run)
29. [The Admin pages at a glance](#29-the-admin-pages-at-a-glance)
30. [Drishti Events: join, or stay out](#30-drishti-events-join-or-stay-out)

## 1. Signing in and out

Where the links are, when sign-in is **on** (`DRISHTI_AUTH_ENABLED=true` with the session and token secrets on both the server and the
console: [CONFIGURATION.md, Turn security on](../admin/CONFIGURATION.md#turn-security-on-production)):

- The landing page (when you are not signed in) has a **Sign in** button in the top navigation. It returns you to the page you were on.
  Any protected page (the terminal, Search, Admin) sends you to the sign-in page first. The sign-in page links back to the home page.
- Signed in, your initial and name at the right of the top bar (or of the landing page's navigation) open a menu with **My account** and
  **Sign out**. Signing out ends the session on the server and lands on the landing page with a "Signed out" notice. It is a POST from the
  console's own pages only. The live views and alerts of that session stop at once on that console; on another console, or after an
  administrator disables or deletes the user, they stop within `auth.recheck_seconds` (10 s by default), when the console asks the server
  again whether the session stands.
- With several servers on one console, each server's session is its own: live views, pack jobs and AI limits belong to the person on
  that server, never to the same name on another server.

When sign-in is **off** (the local default), everyone who reaches the console acts as the development user, so there is nothing to sign
in to and no **Sign out**. The top bar's user menu says **Sign-in is off on this server** and links here, and `/login` says so and offers
to open the terminal.

Every user can see their own profile and roles on **My account** (`/account`), change their password (giving the current one), make
personal API tokens ([section 6](#6-api-tokens)), and choose their theme, clock zone, density and landing page.

## 2. Your first ten minutes: add a person

The example: Priya joins the economics team. She should see economies and their indicators, nothing else, and she works with the *core*
and *world-economy* packs.

### 2.1 Sign in as the development admin

On a fresh installation the server creates one account the first time it starts:

| User | Password | Roles |
|---|---|---|
| `drishti-dev-admin` | `drishti-dev-admin123` | `admin` |

The demo profile (`drishti.profile=demo`, which `start all --demo` uses) also creates two demo users on that first start
([section 2.7](#27-the-demo-users)):

| User | Password | Role |
|---|---|---|
| `drishti-dev-analyst` | `drishti-dev-analyst123` | `data-analyst` |
| `drishti-dev-market` | `drishti-dev-market123` | `market-data-reader` |

Open the console (for example `http://localhost:17480`), click **Sign in** and use those details. Until you change the password, every
admin page shows a red warning naming every account that still has a published password (the development admin, the demo users). Under
the production profile (`drishti.profile=production`) none of them is ever created and a start that would create them is refused
([the production standard](../admin/PRODUCTION_STANDARD.md#1-the-production-profile), [section 10](#10-rules-drishti-enforces)).

### 2.2 Change that password

Click your name in the top bar, then **My account → Change password**. Type the current password and the new one twice. The new one needs
at least 10 characters, with letters and digits, and must not be your user name. You should see *Password changed.* The warning
disappears.

### 2.3 Make a role for the economics team

Go to **Admin → Roles** and click **New role**. Fill in:

| Field | Value |
|---|---|
| Name | `econ-reader` |
| Description | `Reads economies and macro indicators` |
| Kinds it opens | `economy` and `macro-indicator` ([contract](../contracts/packs/world-economy.md)) (one per line) |
| Powers | leave them unticked |

Click **Save**. You should see *Created econ-reader.* The row shows the two kinds, *0* users, and who changed it and when. Instead of
typing kinds, you can click a pack's button under *Add every kind of a pack*; tick **Opens every kind** for a role that may open
everything.

### 2.4 Create the user

Go to **Admin → Users** and click **New user**:

| Field | Value |
|---|---|
| User name | `priya` (3–64 of `a-z 0-9 . _ -`; it never changes) |
| Display name | `Priya Raman` |
| Desk | `Economics` |
| Email | `priya@example.org` |
| Roles | tick `econ-reader` |
| Packs | untick all but `core` and `world-economy` |
| Initial password | at least 10 characters; tell Priya it, privately |
| Must change at first sign-in | tick it if Priya should choose her own |

Click **Save**. Priya appears in the list as *active*.

### 2.5 Check what Priya sees

Sign out and sign in as `priya`. Then:

- `ECON CAN <GO>` opens the economy of Canada.
- `USEQ AAPL <GO>` is refused: *priya may not open us-company entities*. Links to companies on her pages are still shown, but greyed out with
  the reason. Drishti shows that something exists without showing its content.
- The pack switcher in the top bar lists only her two packs.

### 2.6 Read the audit log

Back as the admin, open **Admin → Audit log**. You should see, newest first, `login` (priya), `user-created` (priya) and `role-created`
(econ-reader), each with who did it and when. Type `priya` in the filter to see only what concerns her.

### 2.7 The demo users

The demo profile creates these two users for you; on any other installation make them by hand with the steps below. `drishti-dev-market` sees one slice of the
product, market data; `drishti-dev-analyst` (role `data-analyst`: reference data, market data and news; packs `core`, `gleif`, `market_data`, `news-and-markets`, and BI) sees those three domains. Access has two parts and a user needs both: a **role** says which kinds of data they may open, and **packs** say
which domains appear for them at all. Opening a kind needs a role that allows it **and** the pack that holds it.

| User | Sees | Role | Packs |
|---|---|---|---|
| `drishti-dev-analyst` | reference data, market data and news | `data-analyst` | `core`, `gleif`, `market_data`, `news-and-markets` |
| `drishti-dev-market` | market data only | `market-data-reader` | `market_data` |

**By hand.** Sign in as an administrator. **Admin → Roles → New role**: fill in the name and description, click the pack button of the
table under **Add every kind of a pack** (this fills *Kinds it opens*), leave the powers unticked and click **Save**; you should see
*Created <name>*. Never tick *Opens every kind*. Then **Admin → Users → New user**: the user name, the display name, tick the role, tick
exactly the packs of the table (an empty list means *no* packs; a user never given a list sees the default packs), an initial password of
at least 10 characters with letters and digits, and **Save**. The demo profile does the same on the first start and gives the user the
password in the table of [section 2.1](#21-sign-in-as-the-development-admin); until a password is changed, Admin shows the red
default-password warning, so never run the demo profile in production.

**Home of the demo users.** `drishti-dev-market` holds a role that is tied to a Home of its own (`market_data`; [section 15.1](#151-configuring-role-homes) shows how to change it in **Admin → Roles**). The development administrator is offered every Home.

**Check it.** Sign out and sign in as the user (a private window is quickest):

| As | Try | Expect |
|---|---|---|
| `drishti-dev-market` | a curve or an FX rate | opens |
| `drishti-dev-market` | `USEQ AAPL <GO>`, `ECON CAN <GO>` | refused; links to those kinds show greyed out with the reason |

A refusal shows that something exists without showing its content, by design. Back as the administrator, **Admin → Audit log** lists
`role-created` and `user-created`, then the user's `login`; filter by `demo-` to see only these. To remove access later,
untick a role or pack on the user or **Disable** the user (nothing is deleted). With single sign-on, map your identity provider's groups
to roles instead ([section 5](#5-single-sign-on-openid-connect)).

The same steps from a script are in [section 11](#11-the-users-and-roles-api).

## 3. Roles

A role says two things: **which kinds of entity** its holders may open (`economy`, `fund`, … or `*` for every kind), and **which
powers** they hold. A person may hold several roles: they may open a kind if **any** of their roles allows it, and they have a power if
**any** of their roles grants it.

### 3.1 The powers

| Power | Lets the holder |
|---|---|
| `raw` | see every field, in raw JSON (F9) and everywhere else. Others see the fields in `drishti.security.redact` as `•••` wherever their value could be seen or inferred: views, search, Impact, type-ahead, alerts ([CONFIGURATION.md, Field masks](../admin/CONFIGURATION.md#field-masks)). Masks work on fields: a masked value copied into another text field (a timeline note) stays visible unless that field is masked too or `drishti.security.mask-copies` is on (best effort, exact match); fix the source so free text does not carry sensitive values |
| `author` | save Sutras from Studio and propose them (where Studio saving is on). **Designing is open to everyone**: any signed-in user may use Studio and the Screen Builder and preview against a pasted document; saving, proposing, approving and deleting need the power, and previewing a stored entity needs the right to its kind |
| `approve` | approve or reject proposed Sutras, but never their own (four eyes) |
| `admin` | everything in this guide: users, roles, caches, health, audit |
| `calc` | use Calc (`Alt+C`): Python run in their own browser on the views a pack offers it, reading only what their roles open ([section 3.5](#35-calc)) |
| `layout` | use layout mode (`Alt+L`): arrange a view's panels for themselves and keep that personal layout. **On unless a role says `layout: false`** ([section 3.6](#36-layouts)) |
| `collaborate` | comment on entities and send views to colleagues; **on unless a role says `collaborate: false`** ([section 3.8](#38-discussion-sharing-and-shared-workspaces)) |
| `compliance` | read any share and the full record of any thread, place legal holds, run the compliance export; an administrator does not have it unless a role grants it ([section 3.8](#38-discussion-sharing-and-shared-workspaces)) |
| `bi`, `bi-author`, `bi-steward`, `bi-admin` | business intelligence, granted as a list on the role ([section 3.4](#34-bi-powers-rupaka)) |

### 3.2 Built-in roles and your own roles

| | Built-in roles | Roles you define |
|---|---|---|
| Come from | `drishti.security.roles` in configuration, and the `roles:` section of each pack | **Admin → Roles** |
| Stored in | configuration files | the identity database |
| Changed by | editing configuration, then a restart | an admin, at once, from the browser |
| Shown as | *built-in*, without Edit or Delete | normal rows, with Edit and Delete |

Configuration ships with these:

| Role | Opens | Raw JSON | Author | Approve | Admin | Calc | Layout |
|---|---|---|---|---|---|---|---|
| `viewer` | everything | masked | — | — | — | — | — (`layout: false`) |
| `author` | everything | yes | yes | — | — | yes | yes |
| `approver` | everything | yes | yes | yes | — | yes | yes |
| `pivot-approver` | everything | masked | — | — | — | — | yes |
| `admin` | everything | yes | yes | — | yes (and admins may approve) | yes | yes |

`pivot-approver` approves custom pivot functions someone else wrote (four eyes: never one's own; administrators may too); it is the role
`drishti.pivot.functions.approver-role` names as shipped ([PIVOT.md](rupaka/PIVOT.md)). Its `approve` is not the Sutra review's: a
pivot approver does not make Sutras live.

Packs add their own. The shipped packs add `economist` and `analyst` (world-economy), `news-analyst` and `market-analyst`
(news-and-markets), `fund-analyst` (funds), `equity-analyst` (us-equities) and `entity-analyst` (gleif); core and market_data add none. No
shipped pack role holds `calc`. Every pack role has `layout`, and so has every role you define in Admin → Roles unless you untick *Customise layouts*. A pack declares one like this:

```yaml
# modules/external_data/packs/world-economy/pack.yaml
roles:
  economist:
    kinds: [economy, macro-indicator, economic-forecast, labour-market, fiscal-position, country-group, ...]
```

Rules for your own roles:

- Names are 2–64 of `a-z 0-9 -` and start with a letter (`econ-reader`, `ops-l2`).
- A built-in name always means the built-in role, so you cannot create a role called `admin` or `author`.
- A role opens at least one kind.
- A role that someone holds cannot be deleted. The Delete button says how many hold it. Take the role away from them on the Users page
  first; the server refuses (`DRS-6009`) if you try anyway.
- A change applies at each holder's next click: no restart and no new sign-in.
- Every create, change and delete is audited (`role-created`, `role-updated`, `role-deleted`), with what the role allows.

### 3.3 How Drishti decides whether someone may open an entity

Two checks, and both must pass:

```
may open economy CAN  =  one of my roles opens "economy"            (roles: this section)
              AND the pack that defines "economy" is mine   (packs: section 4)
```

A lens ([section 12](#12-what-a-lens-is)) never widens or narrows this: it changes only what a person is shown.

### 3.4 BI powers (Rupaka)

Business intelligence ([README.md](rupaka/README.md)) has four powers of its own. They are a list, `bi`, on a role:
`drishti.security.roles.<role>.bi: [bi, bi-author]` in configuration or a pack, or, for a role you define, **Admin → BI settings** (a
table of roles with four tick boxes each; built-in roles are read-only there) or the `bi` list of `PUT /api/v1/admin/role-definitions/{name}`.
Saving a role in **Admin → Roles** keeps the BI powers it has.

| Power | Lets the holder |
|---|---|
| `bi` | open BI (the **BI** top-bar menu, `RUPAKA <GO>`, `/bi`), the catalogue and the published items their audience allows; favourites and recents |
| `bi-author` | create, edit, move, propose and publish items in the workspaces they are a contributor or member of, and create shared workspaces (when the policy is `authors`, the default) |
| `bi-steward` | **certify** published items (owners only *promote*); **review** proposals in any workspace; **import bundles**; create shared workspaces when the policy is `stewards` |
| `bi-admin` | Admin → BI settings (the workspace policy, powers per role); admin of every shared workspace; always allowed to create workspaces |

A higher power also opens BI, so a role with only `bi-author` sees the catalogue. An administrator holds all four; with security off
everyone does. The built-in `viewer` holds `bi`; `author` and `approver` hold `bi` and `bi-author`; the roles packs add hold **none** until
you grant them. A power opens the door; what a person may do in a given workspace is then decided by their **workspace role** (viewer,
contributor, member, admin) there. Approving a proposal needs the `approve` power as well, and with four eyes on never your own proposal.
Changes to roles, settings, workspaces, members and items are in the audit log (`role-updated` with `bi=[...]`, `bi-settings-changed`,
`bi-workspace-*`, `bi-member-*`, `bi-item-*`).

### 3.5 Calc

Calc ([CALC.md](rupaka/CALC.md)) runs Python in the user's browser on the view they are looking at.

- **Who:** holders of a role with `calc`. Tick *Use Calc* in the role's dialog (Admin → Roles), or `calc: true` in configuration or a pack.
- **What it reads:** only what the user could open by clicking. Every read goes through the console with the user's session; roles, packs
  and masking apply call by call. Nothing runs on the server.
- **Where:** on views of kinds whose pack enables Calc (`python.enabled` in `pack.yaml`).
- **What is kept:** each user's own snippets (`drishti_preference`, namespace `calc-snippets`, at most 50), deleted with the user. Reads
  are in the access log like any read (`drishti.columns()` as a `search`).
- **For everyone:** Calc is a Labs feature, off as shipped; `DRISHTI_LABS_CALC=true` (server and console) switches it on.

### 3.6 Layouts

Layout mode ([USER_GUIDE.md](USER_GUIDE.md#layout-mode-arrange-a-view-your-way)) lets a user drag, resize and hide a view's panels for
themselves.

- **Who:** holders of a role with `layout`, which is **every role unless it says otherwise**: `viewer` without it; `author`, `approver`,
  `admin` and every pack role with it; roles defined in Admin → Roles with it unless *Customise layouts* is unticked (stored as a
  `no-layout` row in `drishti_role_power`). To take it away from a role in configuration or a pack, write `layout: false`. Without it the
  footer's **Layout** key is greyed with the reason and `/api/v1/me/layouts/**` answers `403 DRS-5002`.
- **What is kept:** each user's layout per Sutra (`drishti_preference`, namespace `layouts`, one document per Sutra: panel order, column,
  `span`, `height`, `hidden`; at most 50), deleted with the user. A layout never changes the Sutra.
- **Promoting a layout** needs `author` as well (and `drishti.rachana.studio-save`): it is a Sutra proposal like any Studio save, reviewed
  by an approver (four eyes) and audited as `sutra-proposed`.
- **For everyone:** `DRISHTI_LAYOUTS_ENABLED=false` (server and console) switches layouts off; saved layouts are then not applied either.

### 3.7 Pivots

The Pivot ([USER_GUIDE.md](USER_GUIDE.md#pivot-slice-a-table-your-way)), offered where a Sutra or a pack opts in, has **no power of its
own**:

- **Who:** anyone who may open the kind may pivot its tables and search results and save their arrangement; it changes nothing for anyone
  else. The pivot reads only what the view or search would show them: a masked field groups under `•••` and is never added up.
- **What is kept:** each user's arrangement per Sutra and panel, and per kind for searches (`drishti_preference`, namespace `pivots`),
  deleted with the user.
- **Promoting a pivot** to a Sutra needs `author` (and `drishti.rachana.studio-save`), as for layouts.
- **Reads** are in the access log: a panel's rows for its pivot as a `view`, a search pivot and its drill-downs as a `search`.
- **For everyone:** `DRISHTI_PIVOT_ENABLED=false` (server) switches the Pivot tab off; the pivot engine itself is a compute engine
  ([section 21](#21-compute-engines-on-or-off)).

### 3.8 Discussion, sharing and shared workspaces

- **Discussion:** anyone who may open a kind reads and writes comments on its entities, and sends a view to colleagues with a note, if their
  role has the `collaborate` power (`roles.<role>.collaborate: false` takes it away). Only the author edits, and only within
  `drishti.collab.threads.edit-window`; nobody erases: a retracted comment reads "Retracted by the author" and its text stays in the
  revisions. Comments, edits, retractions and moderation are in the audit log (`collab.comment.*`, `collab.thread.*`); a share is in the
  access log as `share`.
- **What people can learn about each other.** The people picker lists only users who share a pack with the person searching
  (`drishti.collab.directory.scope`), needs two letters, is rate limited, and shows a role's size, never its members. A notice is never sent
  to, and a mention never reaches, someone who may not open that kind of view; the sender is told who was left out and why (never what the
  view holds) under `share.undeliverable: tell`.
- **Moderation** (`admin`): **Hide** a comment with a reason (readers see "Hidden by a moderator: <reason>"; the text stays in the record),
  **Lock** a thread, and remove a whole thread for good with `DELETE /admin/collab/threads/{id}` (audited; refused with `423 DRS-7010`
  under a legal hold). The API is in [API_REFERENCE.md](API_REFERENCE.md#32-comment-threads).
- **Compliance** (`roles.<role>.compliance`): a compliance officer reads any share and the full record of any thread (hidden and retracted
  comments, every revision, unscrubbed), places and releases **legal holds**, runs the **export** and **verifies** the hash chains. The
  runbooks are in [OPERATIONS_GUIDE.md](OPERATIONS_GUIDE.md#123-retention-legal-holds-and-the-compliance-export).
- **Admin → Collaboration** (`/admin/collab`) shows what the signed-in roles may use, and the server decides every call: *Threads and
  moderation* (search by user, kind, id and dates; read a thread with its hidden comments; **Hide**, **Unhide**, **Lock**, **Unlock**;
  `admin`), *Legal holds* (list, place by scope, release; `compliance`), *Compliance export* (start, wait, download once; `compliance`),
  *Verify the chains* (one thread or everything; `compliance`), *Retention* (a dry run that counts what would go and what a hold keeps,
  never deletes; `admin`) and *Bridges* (the configured chat bridges with their queue, and a **Test** that posts one message; `admin`). A
  role that holds only `compliance` sees the compliance sections; an administrator without the power sees the others.
- **Shared workspaces:** a workspace's owner shares it with everyone, roles or named people. Readers see it read-only; panes on kinds a
  reader's roles may not open stay hidden. Share records are kept with the preferences (`drishti_preference`, namespace
  `workspace-shares`).

## 4. Packs per user

A pack is a domain's worth of kinds, mnemonics, layouts and roles ([BUILD_GUIDE.md](BUILD_GUIDE.md)). The server may
have many installed; each person sees the ones assigned to them.

- **Default packs.** A user who was never given a list of packs (the field left out, not an empty list) sees the packs in
  `drishti.packs.default-for-users`, or every installed pack when that is empty. In the Users list this shows as *default packs*.
- **Assigned packs.** Tick packs in the user dialog to give exactly those. Untick all of them (an empty list, `"packs": []`) and the user
  sees none: every kind answers `DRS-5002`. This is not the same as the default.
- **Choosing among them.** Someone with several packs picks which to see from the pack switcher in the top bar. That choice is theirs, and
  it is saved with their settings.

A pack's role is still needed to open its kinds. Giving Priya the *us-equities* pack without a role that opens `us-company` shows her company links
greyed out.

## 5. Single sign-on (OpenID Connect)

Staff can sign in through your organisation's identity provider (Keycloak, Microsoft Entra ID, Okta, Ping, …). The login page then offers **Sign in
with single sign-on** beside the password form. The server verifies every ID token itself; the console only runs the browser redirect.

Register Drishti at the provider as a web application:

- redirect URI `https://<console>/auth/oidc/callback`;
- scopes `openid profile email`;
- a groups claim in the ID token.

Then set, for both console and server:

```bash
DRISHTI_OIDC_ENABLED=true
DRISHTI_OIDC_ISSUER=https://login.example.org/realms/staff
DRISHTI_OIDC_CLIENT_ID=drishti
DRISHTI_OIDC_CLIENT_SECRET=…          # console only; omit for a public client (PKCE alone)
```

Map the provider's groups to Drishti roles, built-in ones or your own, in the server's configuration
([CONFIGURATION.md, single sign-on](../admin/CONFIGURATION.md#drishtisecurityoidc--single-sign-on)):

```yaml
drishti:
  security:
    oidc:
      groups-claim: groups                 # Keycloak realm roles: realm_access.roles; Entra ID: groups or roles
      username-claim: preferred_username   # or email, upn
      role-map:
        economics-team: [economist]
        research-desk: [econ-reader]       # a role defined in Admin → Roles works too
        sutra-authors: [author]
        sutra-approvers: [approver]
        drishti-admins: [admin]
      default-roles: []                    # empty: users whose groups map to nothing are refused
      roles-from-provider: true            # groups replace roles at each sign-in
```

- The first sign-in creates the user, with no password. Later sign-ins update the name, email and roles.
- Disabling a user in Drishti keeps them out, whatever the provider says. The last enabled admin is never demoted by the provider.
- A mapped role that does not exist is dropped, and the server log says so.
- Every sign-in, first-time creation and refusal is in the audit log (`login-sso`, `user-provisioned`, `login-sso-refused`). Refusals tell
  the user only that sign-on was refused; the reason is in the server log.
- Password sign-in stays for accounts created in Drishti, so keep one break-glass admin.

### 5.1 The sign-in window for pages that embed views

A page that shows Drishti views but has **no backend of its own** (a static intranet page, a SharePoint page) cannot run the token exchange
of [section 7](#7-embedding-host-applications). With single sign-on on, it can use the renderer's **sign-in window** (`auth: 'popup'`;
[INTEGRATION_GUIDE.md](INTEGRATION_GUIDE.md#113-drishti-elements-libraries-in-your-own-app)): the page shows *Sign in to see this*; on the click, one small window runs this same
single sign-on and the page gets a short-lived, read-only, masked embed token, as from the exchange.

What to set, once:

- At the provider, add the redirect URI `https://<console>/embed/v2/sign-in/callback` to Drishti's client (beside `/auth/oidc/callback`),
  or set `embed.sign_in.redirect_uri` to the one you registered. For silent renewal the provider must issue refresh tokens (Keycloak does by
  default; Entra ID and Okta with `offline_access` in `auth.oidc.scopes`); without them the person clicks again when the token ends.
- Register the page's origin as a **host application** (Admin → Embedding, [section 7](#7-embedding-host-applications)): its origins,
  scopes and kinds apply. A page whose origin is not registered gets the button disabled with `DRS-8002` naming its origin, and no window.
- The window is on by default; `embed.sign_in.enabled: false` (console) or `drishti.embed.sign-in-window: false` (server) turns it off, and
  pages then need the exchange. `embed.sign_in.max_hours` (default the console's `auth.session_hours`) bounds how long it is renewed.

What is recorded: the sign-in itself as any single sign-on (`login-sso`, the user created or updated from the provider's groups), then
`embed-sign-in-window` with the page's origin, the user, the host application and the time (renewals say `(renewed)`), or
`embed-sign-in-window-refused` with the reason (an origin nobody registered, an ID token refused, a disabled user). The token never reaches
storage or a cookie in the page; the provider's refresh token is sealed by the console (AES-GCM) so the page holds it without reading it.

## 6. API tokens

People read Drishti from scripts, notebooks and Excel with personal API tokens they make on **My account → API tokens**
([INTEGRATION_GUIDE.md, clients](INTEGRATION_GUIDE.md#33-clients-scripts-notebooks-and-excel)). What an administrator needs to know:

- **A token acts as its owner**, with the owner's roles and packs at the time of each call, and, unless it was made with a **write scope**,
  **only reads**: every `GET`, and the `POST`s that carry a query and change nothing, listed in `drishti.security.token-read-posts` (the
  search pivot, `/api/v1/command`, the search-form compile, and the BI query, validate and format calls). Any other `POST`, `PUT`, `PATCH`
  or `DELETE` is refused with `403 DRS-5002 API tokens only read`; add a path to the list only if it writes nothing.
- **Write scopes (for tools, CI and GitOps).** When making a token a person may tick `design:write`, `design:approve`, `packs:admin`,
  `bi:write`, `bi:approve`, `bi:admin`, `ai:use`, `ai:admin`, `loads:write` (an ETL job announcing that a batch landed:
  [DATA_GUIDE.md](DATA_GUIDE.md#10-permissions)), `pivot:write` (end live
  pivots, save and submit custom functions), `pivot:comment` (cell comments on saved pivot views), `pivot:approve` or `pivot:admin` (pivot
  rollups), `jobs:admin` (run now, pause, resume, skip and cancel scheduled jobs), `lookup:use` (the live lookup) (`drishti.security.token-scopes`; the account page lists them in words). What a token may do is the scope **and** the roles its
  user holds at the time of each call: `design:approve` is useless to someone who is not an approver, `packs:admin` to someone who is not an
  admin. `packs:admin` covers loading and deploying packs, the registry, Retry now and writes to `/api/v1/admin/connectors/**`; the `bi:*`
  scopes cover the write calls of business intelligence and still need the BI power and the workspace role each call needs; `ai:use` opens
  `POST /api/v1/ai/chat` and the MCP tool calls. So demoting or disabling a user cuts their tokens at once.
- A token with a write scope must expire (`drishti.security.token-write-max-days`, 90). Every write done with a token is in the audit log as
  `token-write` (token id, method, path, status; never the secret) and each refusal as `token-denied`.
- Users, roles, tokens, sign-in, caches, engine and command switches, and personal or collaboration state are never open to a token
  (`token-never`); there is no `admin` scope.
- Disabling a user stops their tokens at once (and they cannot make new ones); deleting a user deletes them.
- **Admin → API tokens** lists every token (owner, name, scopes: *read only* or the write scopes it holds, created, expires, last used in the
  console's time zone) and revokes any of them.
- Secrets are never stored, only their SHA-256; nobody, administrators included, can see a secret after it is made.
- `token-created` and `token-revoked` are in the audit log; so are `signed-out` (a console sign-out) and `sessions-ended` (an
  administrator's disable, delete or password reset ended the user's console sessions).

## 7. Embedding host applications

Another web application (a portal, an intranet) can show live Drishti views in its own pages with `<drishti-view>`
([INTEGRATION_GUIDE.md](INTEGRATION_GUIDE.md#113-drishti-elements-libraries-in-your-own-app)), without an iframe. An administrator allows it, one **host application** at a time.
Embedding is off until `drishti.embed.enabled` is on ([CONFIGURATION.md](../admin/CONFIGURATION.md#drishtiembed--embedded-views-for-other-web-applications));
register applications on **Admin → Embedding** (`/admin/embedding`), or with the API
([API_REFERENCE.md](API_REFERENCE.md#24-embedding-views-in-another-web-application)), for example:

```bash
curl -s -X POST $SERVER/api/v1/admin/embed/apps -H "Authorization: Bearer $ADMIN_TOKEN" -H 'Content-Type: application/json' -d '{
  "id": "portal", "name": "Research portal", "contact": "portal-team@example.org",
  "origins": ["https://portal.example.org"], "kinds": ["economy", "macro-indicator"], "scopes": ["embed:view"],
  "jwks": "{\"keys\": [ ... the host backend public key ... ]}"}'      # the answer shows the client secret once
```

- The host's **backend** keeps the client secret (or signs with its key) and tells Drishti who its signed-in user is with that user's ID
  token or a JWT it signs itself; it can never name a user with the secret alone. The browser only ever holds a five-minute, read-only
  embed token.
- Embedded views **always mask** the fields in `drishti.security.redact`, even for users whose roles have `raw`, and show only the kinds the
  application was registered for (`kinds`) that the user's roles open now.
- `enabled: false` (a `PUT`) stops the application at once: its tokens are refused at the next call. Disabling a user does the same for
  that user. **Rotate** the secret with a grace period (`rotate-secret`) so the host can switch over.
- A page with no backend may instead sign its user in through single sign-on in a window it opens on a click ([section 5.1](#51-the-sign-in-window-for-pages-that-embed-views)).
- The audit log has `embed-app-created`, `-changed`, `-enabled`, `-disabled`, `-secret-rotated`, `-deleted`, for every token request
  `embed-token` or `embed-token-refused`, and for the sign-in window `embed-sign-in-window` (with the page's origin) or
  `embed-sign-in-window-refused`. The access log shows each embedded view as the user's own with the detail `embed:<application>`, so
  "which application showed what to whom" is Admin → Access.
- Rates (`callsPerMinute` per application, `userCallsPerMinute` per user) answer `429 DRS-8004` with `Retry-After`.

### 7.1 The Admin → Embedding page

Admin menu → **Embedding** (`/admin/embedding`, administrators only) lists every host application: name and id, its origins, how it signs
in (client secret, public key, or both), scopes and kinds, whether it is enabled, and what it did **since the server started**: tokens
issued, embed calls, live streams open now, refusals by code (`DRS-8002` wrong origin, `DRS-8003` unknown or disabled, `DRS-8004` rate
limit, and so on), and when it was last used. Refusals that name no registered application are counted together in a line above the table.
The counters are in memory (they start again at a restart) and are also Prometheus metrics (`drishti_embed_tokens_total`, `_calls_total`,
`_refusals_total{code}`, `drishti_embed_streams`, each with an `app` label).

- **New application** (key `n`): name, id (made from the name; lower-case letters, digits and hyphens), origins one per line, how it signs
  in, scopes (the ones this server defines), the kinds it may show (empty: every kind its users' roles open), rates and token life. With a
  client secret, the secret is **shown once** in its own dialog, with a Copy button; closing the dialog forgets it, and a reload does not
  bring it back. With a public key, paste a JWK set (public keys only).
- **Rotate secret** asks for a grace period (seconds; the old secret keeps working that long, `0` ends it at once) and shows the new secret
  once.
- **Disable** stops the application at once (no new tokens; its tokens fail at the next call) but keeps its registration; **Enable** brings
  it back. **Delete** asks first and removes it for good. All of them are audited.
- Applications **declared in configuration** (`drishti.embed.apps`, for GitOps) are marked *from config* and read-only: change them in the
  file and restart. A configured id cannot be registered again here.
- Keys: `n` opens *New application*, `/` focuses the filter, `Esc` closes a dialog. The page works at phone width and in both themes.

## 8. Who looked at what: the access log

Every read that was answered is recorded: a view, a raw document (F9), a history or compare read, a search and a CSV or JSON Lines export, with the
person, the time, the entity (or the search text) and the business date asked for (blank for live). Refused reads are not recorded (they
returned nothing). Administrators see it in **Admin → Access**, filtered by person, action, kind, id and dates; a view's **Viewed by**
(administrators only) opens the list for that entity. Worked example: "who looked at CAN last week" is Access with kind `economy`,
id `CAN`, from and until.

It is in the identity database (`drishti_access`), kept `drishti.access-log.keep-days` (90) days. Recording is asynchronous and never slows a
read; if the database cannot keep up, events are dropped and the page says how many. The console's own service identity is not recorded.
Through the API: `GET /api/v1/admin/access?user=&action=&kind=&id=&from=&to=&limit=`.

**Kinds whose every view is audited.** The access log can drop events under load and keeps 90 days. Some data needs more: a module's
data contract that says `audit: every-view` (customers, accounts, alerts and cases of AML, fraud events and losses, payments, watch-list
entries, investigations) makes every read of that kind a line in the **audit log** as well, which is sealed and kept apart
from the access log (the 90 days above do not apply to it; there is no setting for a retention of its own). The lines are written in the background, each with the time of its read; when the audit store falls far behind,
reads wait for it instead of skipping the line. Only a crash, or a shutdown that cannot write the last lines within 10 seconds, can lose
lines still queued; a shutdown logs how many (`view audit: N line(s) not written at shutdown`).
Nothing is configured: the line appears as soon as the module is on, and turning the access log off does not turn it off. Open **Admin → Audit log** and type the kind (`aml-alert`) or the person in the filter; each read is one line, action `data.view`:

```text
2026-12-19 14:02:11  priya  data.view  aml-alert  surface=record; id=AAL-000004; rows=1; date=current; through=session
2026-12-19 14:02:40  priya  data.view  aml-alert  surface=search; query=AMLAL where SEVERITY = CRITICAL; rows=12; date=2026-12-18; through=session
2026-12-19 14:05:03  etl-bot data.view aml-alert  surface=raw; id=AAL-000017; rows=1; date=current; through=token tok_01J…
```

| Part | Says |
|---|---|
| `surface` | where it was read: `record` (a record page, a click or panel on it), `live` (its live stream), `raw` (the raw document, F9), `history`, `search`, `export` (CSV or JSON Lines of a search), `grid` (a page of a table or a search's results), `pivot` (a node opened, a cell by reference), `bi` (a BI query of a dataset or model built on the kind; the dataset is named in `query`), `genui` (a generated board drawn; the board is the `id`), `explain`, `ask` (the page sent to the AI model) |
| `id` or `query` | the record, or what a list asked for (the search or filter text); never a value of the data |
| `rows` | how many records (cells for a pivot, result rows for `bi`) the answer held; a `genui` line says how many fragments the board drew instead |
| `date` | the business date asked for; `current` for the latest |
| `through` | `session` (the console), `token <id>` (a personal API token: scripts, notebooks and AI tools reach data this way), `embed <app>`, `share <id>`, `net from <node>` (a read another node forwarded), `module` (a module's own read for the person), `board <id> (…)` (a generated board, with how the person reached it) |

A pivot run, a download, an Arrow Flight read and an export already write their own audit line for every kind
(`pivot.query`, `data.download`, `data.flight`, `export`); for an audited kind they are not written a second time. A BI query keeps its
own `bi-query` line, which names the dataset; when the question reads a table built on an audited kind it also writes one `data.view` line
for each such kind, so a filter on the kind finds it. A record page
with a live stream writes two lines, one for the page and one for the stream. A read that was refused writes none (it returned nothing).
Through the API: `GET /api/v1/admin/audit?subject=aml-alert`.

## 9. The identity database

Everything in sections 1 to 8 is in **one database**: users with their roles and packs; the roles you define; each person's saved
workspaces, monitors, alert rules and settings; the audit and access logs; the command and pack switches ([section 20](#20-functions-func-every-command-and-turning-one-on-or-off)).
The server reaches it through JPA (Hibernate and Spring Data repositories), with no hand-written SQL in the code.

| Database | When | URL |
|---|---|---|
| **SQLite** (default) | one server; nothing to install | `jdbc:sqlite:./data/identity/drishti.db` |
| **PostgreSQL** | several servers sharing users, or your database team's backups | `jdbc:postgresql://host:5432/drishti` |

### 9.1 The schema: two files, no migrations

The tables are written out in full, once per database, in `kernel/drishti-identity/src/main/resources/db/`: `schema-sqlite.sql` and
`schema-postgres.sql`. There is no migration tool and no migration history: the file *is* the schema. Flags are `INTEGER` 0 or 1 in both
databases. What the server does with the file at start depends on `drishti.identity.schema-verify-only`:

- **Verify only (production; the default there, and `false` is refused).** The server runs nothing against the database. It reads the
  database's tables, columns and indexes, compares them with the release's file and, on any difference, refuses to start. The refusal names
  each difference (`column drishti_share.view_state is missing`) and then the statements your database administrator runs
  (`ALTER TABLE drishti_share ADD COLUMN view_state TEXT;`); run them, then start again. On PostgreSQL a column of another type or NOT NULL is
  compared as well. Extra tables or columns your site added are left alone.
- **Otherwise (a developer's machine, a demonstration).** The server runs the file (each statement is `CREATE ... IF NOT EXISTS`, so an existing
  database is unchanged), adds a column an earlier release's table still lacks, and logs a warning for a difference it never fixes itself (a
  column's type or NOT NULL on PostgreSQL). On PostgreSQL it also checks that its entities match the tables, and refuses to start, naming the
  column, if they do not.

To prepare an upgrade, start the new release against a copy of the database in verify-only mode: the refusal lists the exact statements the
new release needs, to be run by the database administrator before the real switch.

| Table | Holds |
|---|---|
| `drishti_user` | one row per person: name, email, desk, password hash, enabled, lockout, timestamps |
| `drishti_user_role` | (user, role) pairs |
| `drishti_user_pack` | (user, pack) pairs; `drishti_user.packs_assigned` says whether they apply or the defaults do |
| `drishti_role` · `drishti_role_kind` · `drishti_role_power` | roles defined in Admin → Roles, the kinds each opens, and their extra powers (`calc`; `no-layout` for a role that may not customise layouts), one row each |
| `drishti_preference` | (user, namespace, name) → a JSON document: workspaces (with their divider sizes), monitors, alert rules, settings, Calc snippets (`calc-snippets`), personal layouts (`layouts`), pivots (`pivots`), shares (`workspace-shares`) |
| `drishti_audit` | one row per audited action, numbered in order |
| `drishti_api_token` | personal API tokens: owner, name, a SHA-256 of the secret (never the secret), scopes, created, expires, last used, revoked |
| `drishti_session` | console sign-in sessions: a SHA-256 of the session id (never the id), user, created, expires. A row is removed at sign-out, when the user is disabled, deleted or has their password reset, and (hourly) once expired |
| `drishti_access` | the access log: when, who, action (view, raw, history, search, export), kind, id, search text or field, business date |
| `drishti_switch` · `drishti_switch_log` | the switches and every change to them ([section 20.6](#206-where-it-is-kept)) |
| `drishti_override` · `drishti_override_log` | the Admin edits of connectors (what differs from the template and the site file) and every earlier text of them (newest 50 a name); [SWITCHES.md](../architecture/SWITCHES.md) |

Deleting a user removes their role and pack rows with them (`ON DELETE CASCADE`), and their saved documents too.

### 9.2 Use PostgreSQL

1. Create a database and a user (as a PostgreSQL superuser):

   ```sql
   CREATE USER drishti WITH PASSWORD 'choose-a-long-one';
   CREATE DATABASE drishti OWNER drishti;
   ```

2. Point the server at it, through environment variables or `application.local.yaml`
   ([CONFIGURATION.md, identity](../admin/CONFIGURATION.md#drishtiidentity--users-passwords-and-the-identity-database)):

   ```bash
   export DRISHTI_IDENTITY_DB_URL=jdbc:postgresql://db.example.org:5432/drishti
   export DRISHTI_IDENTITY_DB_USER=drishti
   export DRISHTI_IDENTITY_DB_PASSWORD='choose-a-long-one'
   ```

   ```yaml
   # application.local.yaml
   drishti:
     identity:
       database-url: jdbc:postgresql://db.example.org:5432/drishti
       database-user: drishti
       database-password: ${DRISHTI_IDENTITY_DB_PASSWORD}
       # database-pool-size: unset = drishti.db.pool.size (20) on PostgreSQL
   ```

3. Start the server. The log says:

   ```
   identity database ready: jdbc:postgresql://db.example.org:5432/drishti (db/schema-postgres.sql)
   ```

   If PostgreSQL is not up yet, the server waits for it, retrying with growing pauses for up to about four minutes:
   *identity database not reachable yet (…); retrying in 2000 ms*.

To try it locally with Docker (the repository's compose file runs PostgreSQL 18 on port 5432, or `DRISHTI_PG_PORT`):

Run these from the Drishti folder (the repository root, or the install folder of a release).

```bash
docker compose -f deploy/docker/compose.data.yaml up -d postgres
docker compose -f deploy/docker/compose.data.yaml exec postgres psql -U drishti -c 'CREATE DATABASE drishti_identity'
DRISHTI_IDENTITY_DB_URL=jdbc:postgresql://localhost:5432/drishti_identity DRISHTI_IDENTITY_DB_USER=drishti \
DRISHTI_IDENTITY_DB_PASSWORD=drishti java -jar lib/drishti-server-*.jar
```

### 9.3 SQLite: what to know

- The database is one file, plus `-wal` and `-shm` files beside it while the server runs. Keep the folder on local disk, not a network
  share.
- Readers never wait. Writers take turns: SQLite allows one writer at a time, and Drishti's writes (a sign-in, a saved workspace) take
  milliseconds.
- For more than one server sharing the same users, use PostgreSQL.

### 9.4 Back it up

| Database | Command |
|---|---|
| SQLite (safe while running) | `sqlite3 data/identity/drishti.db ".backup 'backup/drishti-$(date +%F).db'"` |
| PostgreSQL | `pg_dump -Fc -h db.example.org -U drishti drishti > drishti-$(date +%F).dump` |

To restore SQLite, stop the server and copy the backup over `drishti.db`. For PostgreSQL, use `pg_restore -d drishti --clean
drishti-….dump`. Keep `data/` out of version control (it is git-ignored). Drishti has no back door: if every admin's password is forgotten,
restore the database from a backup.

## 10. Rules Drishti enforces

| Rule | Default | Setting (`drishti.identity.*`) |
|---|---|---|
| Hashing | PBKDF2-HMAC-SHA256, 240,000 iterations, 16-byte salt, constant-time check | `iterations` |
| Password policy | at least 10 characters, letters and digits, not the user name | `min-password-length` |
| Lockout | 5 failed sign-ins lock the account for 15 minutes; an admin's password reset unlocks it | `max-failed-attempts`, `lockout` |
| Unknown users | answered like a wrong password, in the same time | — |
| Forced password change | off; an admin can tick it per user. Until it is done the console answers only the account page, the change and sign-out (other pages lead back to *My account*; console API calls `403 DRS-6010`) | `force-password-change-on-create`, `force-password-change-on-reset` |
| Sessions follow the user | each console sign-in is a session the server keeps; the console checks it, the user's roles and enabled flag per request (reusing an answer for the console's `auth.recheck_seconds`, 10). Disabling, deleting or resetting the password of a user signs them out everywhere (enabling them again does not bring a session back); a role change applies within those seconds, at once on every worker process of the console you used. Sign-out ends the session on the server | console `auth.recheck_seconds` |
| Development admin | created when the database has no users; never under the production profile, which refuses the built-in name and password | `seed-admin` (off by default in production), `seed-username`, `seed-password`, `seed-roles` |
| Demo users | `drishti-dev-analyst` and `drishti-dev-market`, created beside the development admin under the demo profile only | `seed-demo-users` |
| Deleting a user | removes the account with what belongs to it: preferences, Build designs and their samples, inbox and personal API tokens; ends every session. Shares the user sent stay, as the record. Disabling, resetting a password and deleting all end the sessions | — |
| Last admin | there is always one enabled admin: it cannot be disabled, demoted or deleted | — |
| Self-protection | nobody can disable or delete their own account | — |
| Database | SQLite file | `database-url` (`DRISHTI_IDENTITY_DB_URL`), `database-user`, `database-password`, `database-pool-size` (unset: `drishti.db.pool.size`, 20, on PostgreSQL; 8 on SQLite) |

### 10.1 What the console keeps of each person

The console keeps a few answers for a moment so pages draw quickly. Nothing it keeps for one person is served to another:

- **One key for everything read as a person**: the server of the request, the user, their roles (sorted), the as-of date and its known-at,
  and the lens the page is seen through. The same person on two servers, or with a role changed, is someone else to every cache. Each store
  is bounded and drops the least recently used entry, never everyone's.
- **Calc's permission, BI's powers and the sign-in check** follow the person's change stamp, so a role change made through one worker
  process is seen at once by the others.
- **Responses**: every page and answer is sent `Cache-Control: private, no-store` (the static files excepted), so neither a shared proxy nor
  the browser's back button shows a person's page after they sign out.
- **The browser**: what pages keep in this browser (Calc's drafts and history, column filters, table sizes, the capacity
  plan, BI Studio's tabs and drafts, the controls' choices) is named per person, and **Sign out** clears it (`Clear-Site-Data: "storage"`).
- **Links that change something** (open or leave a lens) are posted; opening their address shows a form, so a
  crawler, a prefetch or another site's link changes nothing.
- **The server connection** keeps no cookie a server sets: who calls is said by each call's own headers.
- **SQL over a BI extract** runs in four shared worker threads, at most two of them one person's at a time.

### 10.2 The other Admin pages

The pages for running the server (Admin → Connectors, Health, Caches, Capacity, Loads, Lakes, Cluster, Packs) are in
[OPERATIONS_GUIDE.md](OPERATIONS_GUIDE.md); for example Admin → Capacity in
[section 14.6](OPERATIONS_GUIDE.md#146-admin--capacity-today-against-the-plan). Admin → Functions and Admin → Engines are sections 20 and 21 below; modules (no page: a file, a setting or the API) are section 22.

## 11. The users and roles API

Every call is under `/api/v1`. Anything under `/admin` needs a signed-in administrator (the console) and is never open to a personal API
token. With security off (local development) the examples work as they are; with security on, add `-H "Authorization: Bearer <token>"`.

```bash
# Define a role
curl -s -X PUT localhost:18480/api/v1/admin/role-definitions/econ-reader \
  -H 'Content-Type: application/json' \
  -d '{"description":"Reads economies and macro indicators","kinds":["economy","macro-indicator"]}'
# → {"name":"econ-reader","kinds":["economy","macro-indicator"],"raw":false,…,"builtIn":false,"updatedBy":"…"}

# Create a user holding it, with two packs
curl -s -X POST localhost:18480/api/v1/admin/users -H 'Content-Type: application/json' \
  -d '{"username":"priya","displayName":"Priya Raman","desk":"Economics","roles":["econ-reader"],
       "packs":["core","world-economy"],"password":"economics-team-2026"}'

# Every role, with how many people hold it
curl -s localhost:18480/api/v1/admin/role-definitions
# → [{"name":"admin","kinds":["*"],"builtIn":true,"users":1,…},{"name":"econ-reader",…,"users":1}]

# What happened to priya
curl -s 'localhost:18480/api/v1/admin/audit?subject=priya&limit=20'
```

| Method | Path | Does |
|---|---|---|
| `POST` | `/auth/login` | verify a sign-in (the console's service token only) |
| `POST` · `GET` · `DELETE` | `/auth/sessions[/{id}]` | open, check and end console sign-in sessions (the console's service token only) |
| `GET` | `/auth/me` | the caller's profile |
| `POST` | `/auth/password` `{current, next}` | change your own password |
| `GET` / `POST` | `/admin/users[?q=]` | list or search / create |
| `GET` / `PUT` / `DELETE` | `/admin/users/{u}` | read / update profile, roles and packs / delete |
| `POST` | `/admin/users/{u}/enabled` `{enabled}` | enable or disable |
| `POST` | `/admin/users/{u}/password` `{password}` | reset a password (also clears a lockout) |
| `GET` | `/admin/roles` | every role name a user may be given |
| `GET` | `/admin/role-definitions` | every role: kinds, powers (`raw`, `author`, `approve`, `admin`, `calc`, `layout`, `collaborate`, `compliance`, and the `bi` list), built-in or not, holders |
| `GET` / `PUT` / `DELETE` | `/admin/role-definitions/{name}` | read / create or replace / delete a role you defined (the body: `description`, `kinds`, the powers as booleans, `bi` as a list; a `bi` entry that is not one of the four powers is `422 DRS-9003`; leave `bi` out to keep the role's) |
| `GET` | `/admin/audit?limit=&subject=` | audit events, newest first; `subject` matches who did it or to whom |
| `GET` | `/admin/status` | the default-password warning, user count, installed packs |
| `GET` | `/admin/access?user=&action=&kind=&id=&from=&to=&limit=` | the access log ([section 8](#8-who-looked-at-what-the-access-log)) |

| Code | HTTP | Meaning |
|---|---|---|
| `DRS-5001` | 400 | bad request (for example a role name with capitals, or no kinds) |
| `DRS-5002` | 403 | not allowed (not an admin, or a kind none of your roles opens) |
| `DRS-6001` | 404 | no such user |
| `DRS-6002` | 409 | the user already exists |
| `DRS-6003` | 422 | weak password |
| `DRS-6004` | 401 | bad credentials |
| `DRS-6005` | 423 | locked after repeated failures |
| `DRS-6006` | 409 | that would leave no enabled admin |
| `DRS-6007` | 422 | invalid user data (name, email, or a role that does not exist) |
| `DRS-6008` | 404 | no such role |
| `DRS-6009` | 409 | the role is held by someone; take it away from them first |
| `DRS-6010` | 403 | (console) the user must choose a new password on *My account* first |

## 12. What a lens is

A **lens** is a **workspace**: Drishti arranged for one kind of person. It names the Home it opens and sets the cards and chips, which menus
and menu items come first, the command line's placeholder and the default screens. It **never hides anything**: every command, page,
menu item, Help page, Admin page and BI dataset the running distribution has stays there, inside a lens or not. A person opens one for
their own session (*Open Drishti World*, [section 14](#14-offer-lenses-to-people)); the distribution may name one as everyone's starting
workspace (`lenses.default`).

What exists is not a lens's to say. Three layers of switches, each with one job ([section 12.3](#123-the-three-layers-of-switches)):
the **distribution** says what exists, the **module switch** whether a module is on at this site, the **engine switch** whether a compute
engine runs on this server. What a person may read is decided by their roles, packs and masks (sections 3 and 4).

### 12.1 Modules, functions and lenses

Every lens belongs to a **module** and bundles **functions**:

```
licence  →  modules on  →  lenses offered  →  functions this person may use  →  rows and columns inside
```

- **The module** decides whether the lens exists here. A lens names the modules it needs and is offered only while they are all on
  (installed, licensed and enabled: [section 22](#22-modules-on-or-off)). A module that is off offers none of its lenses
  and none of its packs.
- **The functions** are the command words the lens bundles (`CRV`, `ECON`, `USEQ` ...). A card, chip, menu item or command whose
  function is off for the person (its module off, or an administrator's switch on Functions: [section 20](#20-functions-func-every-command-and-turning-one-on-or-off))
  is not shown.
- **The lens** arranges the experience: the top menus it puts first and their items' order, its Home (the one it opens, cards, chips), the
  placeholder, the phone display. It loads no pack, presets no feature and hides nothing.

### 12.2 Where a lens is defined

| Where | What it holds |
|---|---|
| **The registry** (`META-INF/drishti/lenses.yaml` in each module's jar, and [the core server's](../../kernel/drishti-server/src/main/resources/META-INF/drishti/lenses.yaml)) | the lens's id and title, the modules it needs, the functions it bundles, its Home template, its Home **cards** (`cards:`) and **chips** (`chips:`), and for a lens with no file its menus and Help pages; a site's `config/access/lenses.yaml` adds a lens or replaces one by its id |
| **The lens file** (`config/lenses/<module>/<lens>.yaml`) | the arrangement: its title and description, the menus it puts first (`menus:`), the Home it opens (`home:`) and the phone display (`phone:`) |

The shipped lenses:

| Lens | Id | Module | File | Modules it needs | Packs, by module |
|---|---|---|---|---|---|
| **Drishti Market** | `market` | market_data | [`modules/market_data/lenses/market.yaml`](../../modules/market_data/lenses/market.yaml) | market_data | market_data: market_data · reference_data: core |
| **Drishti Markets** | `markets` | external_data | [`config/lenses/external_data/markets.yaml`](../../config/lenses/external_data/markets.yaml) | external_data | external_data: us-equities, funds · reference_data: gleif · market_data: market_data |
| **Drishti World** | `world` | external_data | [`config/lenses/external_data/world.yaml`](../../config/lenses/external_data/world.yaml) | external_data | external_data: world-economy, us-equities, funds, official-news, gdelt-events · news_and_events: news-and-markets · core: gleif |
| **Public sector** | `publicsector` | external_data | none: the registry entry | external_data | the public sector's six packs ([section 16.4](#164-public-sector)) |

The registry also lists lenses that have no lens file or Home yet (CIO, Oversight); they are not offered to people.

**One folder.** The lens files are under `config/lenses` (the server's `drishti.lenses-dir`, default `<config>/lenses`; the console reads none: the server sends each lens in its installation answer): a file sits in its module's
folder (`config/lenses/<module>/<lens>.yaml`), or in the folder itself for a lens of no module; only the console reads them. The feature
presets a distribution may name are in [`config/distributions/kernel.yaml`](../../config/distributions/kernel.yaml) (`features:`). The
full product's packs are the kernel's (`kernel.yaml` `kernel.packs`) and every module's that is on: every shipped pack is on by default (an
administrator switches a pack off, never on); a distribution's are its modules'. The
lenses offered follow the modules the same way (`drishti.lenses=default`).

### 12.3 The three layers of switches

Each switch has one job and one home:

| Layer | Its one job | Where | Who changes it |
|---|---|---|---|
| **Distribution** | what exists: the modules (their packs, commands, menus, Help, engines), the brand, the feature presets | `config/distributions/drishti.<name>.yaml` (`features:` presets through `kernel.yaml`), chosen at start ([section 24](#24-white-label-distributions)) | the publisher or licensee; a restart |
| **Module switch** | whether a module the distribution has is on at this site | Admin → Modules (the switch ledger, for the whole cluster), `DRISHTI_MODULES_<MODULE>_ENABLED`, the default in `config/modules/<module>.yaml` ([section 22](#22-modules-on-or-off)) | an administrator |
| **Engine switch** | whether a compute engine (the pivot engine, the query engine, the indicators engine ...) runs on this server | `config/engines/<id>.yaml`, Admin → Engines ([section 21](#21-compute-engines-on-or-off)) | an administrator, per server |

An engine whose module the distribution leaves out does not exist there: it shows *not installed* (Admin → Engines, Health), never
**off** or **on**, and its switch is not read. Where an engine of a module the distribution holds runs is its own switch. On top, an administrator's function switch (Functions, [section 20](#20-functions-func-every-command-and-turning-one-on-or-off))
turns one command off for everyone. A command word is shown when its module exists and is on, its engine runs somewhere in the cluster
and its function is on. A module's menus (its manifest's `console.menus`) are in the top bar only while the module is in the distribution,
installed, loaded and on; they go and come back at the next page when that changes. A lens changes none of this.

## 13. Run a whole instance as Drishti Finance or another distribution

Name a **distribution** ([section 24](#24-white-label-distributions)): `python tools/drishti.py start all --distribution finance`, `DRISHTI_DISTRIBUTION=finance` or
`drishti.distribution: finance`; the console follows the server. Drishti Finance has the external_data, news_and_events, market_data and reference_data modules and starts in the Markets lens; `public-sector` has the external_data and news_and_events modules and starts in World; `kernel` has no module; `kalpana-studio` is Drishti Kalpana Studio (GenUI on, the reference_data module, AI optional: Ask also needs `drishti.ai.enabled`). A lens file is never an instance's
filter.

## 14. Offer lenses to people

`drishti.lenses` (`DRISHTI_LENSES`) lists the lenses a person may open (a distribution offers its own: `lenses.offered`). Set it in the server's
configuration and restart the server:

```yaml
drishti:
  lenses: default                      # every lens of the modules that are on; DRISHTI_LENSES= (empty): no lens link, the full product only
  # lenses: world                      # one: "Open Drishti World"
  # lenses: world,market               # two: "Open Drishti World" and "Open Drishti Market"
```

Each person then sees **Open Drishti World** (and the others listed) in the Views menu and on Home, each with its lens's description.
Opening one arranges, on every page and every server of the cluster, their Home (the Home the lens names, its cards and chips) and the menus
(the lens's first, then the rest); every command, page and dataset stays where it was. **Leave Drishti World** comes back (to the
distribution's starting workspace, which has no Leave link of its own). Inside one lens the menu shows
**Leave …** first, then **Switch to …** each of the others: switching needs no leaving first. The default, `default`,
offers every lens of the modules that are on: a module switched off takes its lenses with it, and a lens
file may say `offered-by-default: false` (Drishti Finance's Markets lens, which its distribution names). A lens you name that cannot be
offered (its module off, or no lens of that name) never stops the start: it is left out, the log has an ERROR naming it, why and the
fix, and **Admin → Health** shows it in red. The 3-node stack uses the default too.

- **Kept per person.** The lens is the person's `lens` setting (the server's user store), so a refresh, another browser or another server
  keeps it. Other people are unaffected. The server's answers are the same inside a lens or not.
- **Only lenses the registry offers.** A name in `drishti.lenses` whose registry lens is not offered (a module it needs is off) is dropped:
  no link, and `/lens/<name>` answers `DRS-4023`.
- **Build and Studio are off inside a lens.** A page names the Sutra that drew it ("How this view was built", About this page, a pack's
  page) **without** a link to the designer; in the full product the link opens it.
- **Who sees the link.** `lens.roles` in the console's configuration (who sees the link, which roles start in the lens) is read and is the
  hook for granting lenses per role.

To turn lenses off, set `DRISHTI_LENSES=` (empty) and restart: people inside one see the full product at their next page.

## 15. Home: the lens's Home, cards and chips

**The lens's Home.** A lens opens a Home: the lens file names it with `home.home`, and `/home` shows it to a person who has no start Home of their own.
The shipped lenses open Drishti Market the `market_data` Home and Drishti World the `economist`
Home. A Home is on when `drishti.homes.enabled` is true (the default). It stays reachable from the person menu (**Your Home (by role)**) and at `/home`; a signed-in
person reaches it from there, or chooses `/home` as their landing page. The lens file sets the Home and the sections of the product's own Home page:

```yaml
home:
  home: economist                  # the Home this lens opens (a Home of config/homes/)
  sections: { stats: off, grammar: off, pipeline: off, capabilities: off, views: off }   # the product's public Home sections
```

**Cards and chips** come from the lens's registry entry (`cards:`, each `{title, cmd, icon}`; `chips:`, command lines). A card or chip is
shown only while its function is on for the person, so a lens whose markets functions are off loses `USEQ AAPL` and `FUND SPY`
without a change to any file. A site replaces them in the console's `edition:` block (`home.cards`, `home.chips`:
[section 17](#17-customise-a-lens-without-forking-it-and-white-label-it)).

### 15.1 Configuring role Homes

**Your Home** (`/home`) is the one Home page: signing in lands on the page the person asked for or the landing page they chose in their settings (`landing`, default the terminal);
they open their Home from the person menu, or choose `/home` as their landing page. A Home is built from the **Home template** over the **home tables** the server serves for
the person ([ROLE_HOME_SUTRAS.md](../architecture/ROLE_HOME_SUTRAS.md) holds the template, the panels and the Homes). What it holds is configured in files, none of it code:

| What | Where | Says |
|---|---|---|
| Which Home a role has | `drishti.homes.roles` (or the role's `home` field in Admin, Roles), preset by the distribution | the Home name (`operations`, `administrator`, `economist`, `market_data`); the Home files are `config/homes/<module>/` |
| A Home | `<home>.home.yaml` | `home`, `title`, `modules:` (every module it needs must exist and be on: a test fails on a name no module has), `template: home@1`, `arrange: allow` or `locked`, `measures:`, and its `layout` variants (`columns`, `areas`, `panels`) |
| Its panels | `<module>.panels.yaml` panel libraries beside the Homes | the panels a Home's layout names |
| What it follows | `<home>.measures.yaml` | the figures (`kpis:`), the measures compared with the cut-off (`follow:`), the event kinds of "Since you were here" (`events:`), the exceptions' rules and the quick mnemonics |

The layout of a Home is its `layouts:` entry (`columns`, `areas`, `panels`); the person may pick another variant, which the Home remembers. Nothing else configures a layout.

The server reads each home table **as the person** (their roles, row rules and masks), hands the rows to the Rachana binder as a document such as `{kpis: [...]}`, and the panels bind them (`$.kpis`). The built-in tables are `home_meta`,
`home_kpis`, `home_kpi_history`, `home_exceptions`, `home_changes`, `home_loads`, `home_needs`, `home_pinned`, `home_digest`, `home_mnemonics`
and the ones a module serves only while it is on (`home_calendar`, `home_news`, `home_indicators`, ...; with none served the table is empty and the panel says so in its own words).
The server computes every figure; the console only draws.

**Needs you and Pinned (the person's own).** Every shipped Home binds `home_needs` (panel `needs`, the `core/exceptions-list` part) and `home_pinned` (panel `pinned`, a
`core/data-table`). `home_needs` is SEVERITY, MESSAGE, SUBJECT, COMMAND, KIND: the alerts raised for the person (not
resolved, not snoozed; the platform alerts too for an administrator) and the approvals in their inbox that they may decide (four eyes: never their own request), worst first,
at most eight; the person's **Snooze for 4 hours** puts the panel to sleep. `home_pinned` is KIND, ID: the entities the person pinned (setting `pinned`, up to 20). Both are read
as the person, so two people never see each other's rows; add either to a Home's panels to put it where it belongs.

**Who is offered a Home.** A person is offered the Homes their roles name (`drishti.homes.roles`, or the role's `home` field edited in Admin → Roles) while
every module the Home needs is on; an **administrator** is offered every such Home, and only an administrator may **View as** another Home (the Homes API
refuses it to anyone else, and ignores a stored choice of a person who is no longer an administrator). The figures are still the signed-in person's own
(row rules and masks), and a Home of a module that is switched off is offered to nobody. The person's own start Home is the setting `home`
(`PUT /api/v1/homes/me`, which refuses a Home they are not offered).

**Per person.** Pins, hidden panels, order, snoozes, the last visit (and the visit before it, which "Since you were here" reads against) and the
administrator's **View as** are the person's own Home state, kept by the server (`GET /api/v1/homes/view` composes the Home with it applied;
`POST /api/v1/homes/state` takes one action: `pin`, `unpin`, `hide`, `show`, `up`, `down`, `snooze`, `reset`, `visited`, `viewas`, `layout`). The server
checks every name (a panel id or a Home name only), caps the lists and refuses what is not the person's to do; a panel an administrator removes from a
Home simply stops being drawn. A locked Home (`arrange: locked`) keeps the Home's order and offers no arrange buttons, only Snooze. Nothing per person
is held in the console. The person's arrangement of the grid itself (width, place, fold) is `/me/arrange/home-<home>`.

**Since you were here.** The panel reads the home table `home_digest` from the person's last visit (`GET /api/v1/homes/{home}/tables/home_digest?since=<UTC time>`;
with no `since` the Home's reference cut-off): the change events of the kinds the Home's measures file lists (`events:`), and each followed
measure (`follow:`) that moved since the stored snapshot of that day, for the subjects the person may see.

**A module's own Home (market data).** A module brings figures and tables to a Home with no kernel code: a `MeasureSource` bean (whose measures the Home's `follow:` compares with the cut-off snapshot) and `HomeTable` beans (a table names the Homes it
is served to by `homes()`, so a person who is not offered that Home never reads it). Its Home's panels name the tables and draw them with
library parts, like every other panel.

| Module | Home | Tables it serves to that Home |
|---|---|---|
| market_data | `market_data` (role `market-data-reader`) | `market_tiles` (the desk tiles), `market_curve` (the USD OIS curve), `market_moves` (the biggest moves), `market_freshness` (the data checks: stale, gaps, broken) |
| external_data | `economist` | `home_indicators` and the calendar and headline tables (the module that replaced `economy`) |

The lake tables are read by their symbolic names, never by a path (the site's bindings say where they live); a table that is not loaded shows as
*not loaded* and its panel says so. A role opens a Home through `drishti.homes.roles`
(`market-data-reader` opens `market_data`; add your own roles there, or in Admin, Roles).

## 16. The shipped lenses

### 16.1 Drishti Market

**Drishti Market** (`market`, market_data module) is market data in one place: curves, repo, fixings, FX spot, forwards and vols,
swaption and cap vols, credit curves, bonds, equities, indexes, dividends, inflation, commodities and correlations (the market_data pack,
with the core pack it extends). The market-data lake must be built (`lake demo` builds it).

| Area | Put first | Left to the other menus (still there) |
|---|---|---|
| **Commands** | the pack's: `CRV`, `REPO`, `IRV`, `CPV`, `FIX`, `INF`, `INFC`; `FX`, `FXF`, `FXV`; `CDS`, `BND`; `EQ`, `EQX`, `DIV`, `EQV`, `CMD`, `CMDC`, `CMDV`; `CORR`; the words `BI`, `FORM`, `FUNC`, `WHAT`, `DATAMAP`, `DATA` | core's own (`CAL`, `ISS` …); `RUPAKA` |
| **Menus** | Views (Terminal, Search, Forms, Functions, Data map, Export data, Reports, Workspaces, Monitors, Alerts), Markets, BI, Admin, Help | Build |

**Its Home** is the market-data Home (`market_data`, `config/homes/market_data/`, role `market-data-reader`): the lens file names it with `home: { home: market_data }`.
Its panels (the desk tiles, the USD OIS curve, the biggest moves, the data checks) read the tables `market_tiles`, `market_curve`, `market_moves` and `market_freshness`, which
the market_data module serves for the person ([section 15.1](#151-configuring-role-homes)). A day-over-day change appears only when the history holds both days. The
module's checks are **stale** (a document older than the business date by more than 2 business days, weekends and holidays skipped), **gaps** (a curve missing a tenor that
every other curve of its type has), **discount factors and forwards** and **vol surfaces**, worst first. The chips are configuration (`edition: { home: { chips: [...] } }`).

### 16.2 Drishti World

**Drishti World** (`world`, external_data module) is the public-data packs in one product: economies and regions (world-economy), news and quotes
(news-and-markets), official news (official-news: `PRESS`, `PREL`; gdelt-events: `GDELT`), legal entities (gleif), US companies and filings (us-equities) and funds and ETFs (funds). The public-data lakes must be built
(`lake demo` builds them; [WORLD_DATA_GUIDE.md](WORLD_DATA_GUIDE.md) says how each source is refreshed). The IMF figures and Yahoo prices in these
packs are internal use only; showing Drishti World outside the organisation needs a decision first. While the external_data module is
off, World is not offered.

| Area | Put first | Left to the other menus (still there) |
|---|---|---|
| **Commands** | the packs' own: `ECON`, `MACRO`, `FCST`, `LABR`, `FISC`, `ECG`, `REGE`, `JUR`, `PARTY`, `OFFC`, `ELEC`, `REGN`, `SOCI`; `TOPIC`, `NEWS`, `CO`, `QUOTE`; `USEQ`, `IDX`, `SIC`, `EDGAR`, `FILING`, `FACT`, `PXH`; `LEI`, `LEIG`, `LEIR`, `LEIC`, `LEIM`; `FUND`, `HELD`, `TRACK`; `PRESS`, `PREL`, `GDELT`; the words `BI`, `FORM`, `FUNC`, `WHAT`, `DATAMAP`, `DATA` | `RUPAKA` |
| **Menus** | Views (Terminal, Search, Forms, Functions, Data map, Export data, Reports, Workspaces, Monitors, Alerts), Economies, Markets (news and quotes), Companies, BI, Admin, Help | Build |

**Its Home** is the economist's Home (`economist`, `config/homes/external_data/`): the lens file names it with `home: { home: economist }`. The indicators, the release
calendar and the headlines are panels of that Home over `home_indicators`, `home_calendar` and `home_news`. The chips and cards are the lens's registry entry.

### 16.3 Drishti Markets

**Drishti Markets** (`markets`, external_data module) is Drishti Finance's markets desk: companies, funds and ETFs, indices and the market
data around them, in one place. It is offered by a distribution that names it (`drishti.finance` does) and not by default
(`offered-by-default: false` in its file, [`config/lenses/external_data/markets.yaml`](../../config/lenses/external_data/markets.yaml)); the full product offers the Market lens of the same data. Its
registry entry bundles `USEQ`, `USEQS`, `IDX`, `SIC`, `EDGAR`, `FILING`, `FACT`, `PXH`, `LEI`, `LEIG`, `LEIR`, `LEIC`, `LEIM`, `FUND`, `FUNDS`, `HELD`, `TRACK` and the market_data
commands.

### 16.4 Public sector

**Public sector** (`publicsector`, external_data module) is development indicators, central banks, national statistics, the OECD, official news
and world events: the packs world-development, central-banks, national-statistics, oecd, official-news and gdelt-events
([WORLD_DATA_GUIDE.md](WORLD_DATA_GUIDE.md), section 2 to turn it on). It is defined by its registry entry alone
([the core server's lenses](../../kernel/drishti-server/src/main/resources/META-INF/drishti/lenses.yaml)):

| Part | As shipped |
|---|---|
| **Modules** | external_data |
| **Functions** | `WDI`, `WDIS`, `CBANK`, `CBSER`, `NSTAT`, `OECD`, `OECDS`, `PRESS`, `PREL`, `GDELT` |
| **Menus** | Views, BI, Admin, Help |
| **Cards** | a country's development (`WDI WDI-CAN`), one indicator's history, a central bank, a rate series, Statistics Canada, OECD members by inflation, official press releases, the world's news by tone (GDELT) |
| **Chips** | `WDI WDI-USA`, `CBANK CBANK-FED`, `OECD OECD-USA`, `PRESS PRESS-ECB` |

With the external_data module off, all its packs and functions are gone and neither World nor Public sector is offered. It ships no lens file and
no Home of its own, so it is not run as a whole instance's lens; to do that, or to give it a Home, write a lens file for it
in `config/lenses/external_data/` ([section 18](#18-make-your-own-lens)).

## 17. Customise a lens without forking it, and white-label it

A lens only arranges, so customising one is editing its file (or a copy: [section 18](#18-make-your-own-lens)): the menus it puts
first, the Home it opens, cards and chips, the placeholder. What exists, the brand and the feature presets are the distribution file's
([section 24](#24-white-label-distributions)); a site changes them in its own distribution file, and any feature preset can be overridden by its own
setting (for example `DRISHTI_LABS_CALC=true` turns Calc, a Labs feature, on). A site's `config/access/lenses.yaml` adds a lens to the
registry or replaces a shipped one by its id (its modules, functions, cards and chips).

### 17.1 On a phone

A lens's `phone:` block sets and caps the phone tier of panels over every Sutra, after the site's `ui.phone`
([BUILD_GUIDE.md](BUILD_GUIDE.md#32-designing-for-phones), [USER_GUIDE.md, On a phone](USER_GUIDE.md#on-a-phone));
`max:` is a cap no Sutra can exceed. `pages:` does the same for the parts of a module's own pages.

```yaml
phone:
  rules:
    - { title: "*history*", tier: more }            # keys: panel, kind, title, sutra, entity (globs); tier or max
    - { kind: pivot, max: desk }
  pages:
    <page>: { <part>: glance }                       # the parts a module's page names
home:
  phone: { table: more }                             # parts: hero, tiles, quick, card-1, table, chart, map, feed
```

On a phone the lens's subject menus fold into one menu named after it (its title without the product's name: **World**).

### 17.2 White-labelling checklist

**The distribution file's `brand:` is the one home of the product's name, tagline, owner, copyright and notice (section 24), on the server and the
console alike.** A site that keeps its own `drishti.branding.*`, `DRISHTI_PRODUCT`, `ui.product`, `ui.tagline`, `ui.owner`, `ui.copyright` or `ui.notice` is
not read: Health names each one as not read. A lens keeps Drishti's name and eye by default. A licensee who wants its own name writes its own
distribution file (`--distribution=<path>`); the rest of the look is set on the console:

| What | Server | Console |
|---|---|---|
| Product name, tagline, owner, copyright, notice | the distribution file's `brand:` | the same file |
| Logo (instead of the eye) | | `ui.logo`: an image under `/static/` (a site file in `web/static/`) or a `data:` URL |
| Browser icon, home-screen icon | | `ui.favicon`, `ui.apple_touch_icon`; the web manifest (`/manifest.webmanifest`) follows them and the product name |
| Colours | | a theme (`ui.default_theme`) or the UI kit's `brand.yaml` (`drishti.ui-kit.site-dir`) |
| CLI name | | `drishti.py` keeps its name; wrap it in a script of yours if needed |
| Mail | `drishti.collab.email.*` sender and subject prefix | |

`{product}` in Help titles and summaries follows the product name. Check with `drishti-console/tests/test_branding_guard.py`: it renders the
console with another product name and fails on any visible "Drishti" left.

## 18. Make your own lens

Copy a shipped file into the folder of the module it belongs to (or into `config/lenses/` itself for a lens of no module) and edit it:

```bash
cp modules/market_data/lenses/market.yaml config/lenses/market_data/my-team.yaml
```

| Key | What it does |
|---|---|
| `edition`, `title`, `description` | the lens's name (the file's), the product title shown in About, the top bar and the Domains menu, and its one line; the Domains menu is named as the distribution's `menus: domain:` names it, in every lens of that distribution |
| `menus.top` | the top menus it puts first, by id, in order; the others follow (a subject menu it names is drawn too where the distribution names no list) |
| `menus.<menu>` | the items it puts first per menu (`views`, `bi`, `build`, `admin`, `help`, `footer`, or a module's menu), by the ids in `drishti-console/config/sitemap.yaml` and the modules' manifests (`console.menus`); nothing is left out |
| `menus.placeholder` | the command line's placeholder |
| `home.home`, `home.sections` | Home ([section 15](#15-home-the-lenss-home-cards-and-chips)); `home` names the Home `/home` opens in the lens (a Home of `config/homes/`); `sections` switches off `house`, `stats`, `grammar`, `pipeline`, `capabilities`, `views`, `close` |
| `phone` | the phone display ([section 17.1](#171-on-a-phone)) |

Then add `my-team` to `drishti.lenses` (or a distribution's `lenses.offered`) and restart. A lens a person opens also needs a registry
entry (the modules it needs and its functions, cards and chips): add it to the site's `config/access/lenses.yaml` with the same id.
**Adding a subject later** is a module: its packs, commands and menus come with it, and a lens names its page in
`menus.views` to put it first.

## 19. Lenses in a cluster

A person's lens is kept in their settings (the server's user store), so every member and every console worker sees it. A lens changes
nothing a server answers, so sharding and every other cluster service work the same inside one. Every member
runs the same distribution ([section 24](#24-white-label-distributions)); compute engines are per node ([section 21.7](#217-in-a-cluster)).

## 20. Functions (FUNC): every command, and turning one on or off

**Functions** is the command directory, for everyone: Views → **Functions**, or type `FUNC <GO>`. It lists every command you can use,
grouped by pack, with what each does and an example; click one to open it. An administrator sees the same page with the switches: any
command of the packs can be turned off for everyone (`EQV`, `CDS` and every other mnemonic). The code stays; a command that is off
is **not active** everywhere, and nothing about it leaks. Turn it back on at any time. Packs are switched on the same page and in the same
record, so a cluster of servers always agrees on both. **Admin → Functions** is that page (`/func`).

### 20.1 The page, for everyone

Views → **Functions** (`/func`), or `FUNC <GO>` on the command line, lists every command **you can use**: the commands that are on, of the
packs switched on for you, of the kinds your roles open. They are grouped by pack; each row says what the command opens, **what it does**
(the one-line description of its data contract, the same text as the [command catalog](COMMAND_CATALOG.md)) and an example. A command an
administrator turned off is not listed at all. The count reads *N commands you can use*.

- **The command** (`ECON`) opens it with the pack's example (`ECON CAN <GO>`): the pack's own example command for it, else the mnemonic
  with the example id its contract records. A command with no example opens its kind's search form instead (`FORM <pack> <kind>`), and the
  Example column says *search form*.
- **The pack's name** opens the pack's search form, exactly what `FORM <pack>` opens.
- **Find** (or `/`) narrows the list: every word you type must appear in the command's code, title, description, kind, or its pack's name
  or title. `FUNC <words>` opens the page with them typed: `FUNC curve` (every command about curves), `FUNC ECON`, `FUNC world-economy` (one
  pack's commands). The filter is kept in the address (`/func?q=curve`), so a reload or a shared link shows the same list. **Pack** keeps
  one pack's commands.

`FUNC` is a reserved command word, like `BI`, `RUPAKA`, `FORM`, `WHAT` and `DATAMAP`: no pack may define a mnemonic named `FUNC`, in any
case. F1 or the `?` beside the title opens this page of help.

### 20.2 The administrator's view

An administrator (someone with the `admin` role, the same rule that shows the Admin menu) sees everything above and more:

- The commands that are **off** too, greyed, struck through, with an *off* chip, and never a link. **Show** keeps only the commands that are
  on or off. The count reads *N commands · X on · Y off*.
- The **Everyone** column turns a command on or off for everyone; a pack's row has a **Pack** switch that turns the whole pack on or off, as
  Admin → Packs does. Each switch records its grantee (`*` for everyone).
- **Undo** and **Review changes**, with the side panel and its reason ([section 20.4](#204-review-reason-and-history)).
- **Cluster** (a section that opens): the version of the switches each server of the cluster holds (*in step*, or *catching up* for a few
  seconds after a change) and the **History** of changes.

The server alone decides who may change a switch: the switches' API refuses anyone who is not an administrator (`403`), whatever page or
script asks.

### 20.3 What "not active" means

A command that is off answers the same way whatever asks for it:

| Where | What happens |
|---|---|
| The command line (`EQV <id> <GO>`) and its page | The **not active** page: "EQV is not active on this server", since when, and "ask an administrator if you need it" |
| The API (views, search, history, raw, exports), the command line tool, subscriptions, the compute ask | `403 DRS-1016` with `command`, `kind` and `since`; no data |
| Search, type-ahead and pick lists, the packs' menus, example commands on the landing page | Left out: it is not suggested |
| A link to it on another page (a linked-entity row, a table cell, a link key) | Struck through, *not active*, not clickable |
| A panel of another page that reads it | *Not active (turned off by an administrator)*, with nothing of its data |
| BI datasets and models that read its kind, BI SQL, AI answers about a page | Refused, or the tables of the kind left out, exactly as for a kind the person may not open |

An open page follows a change at once: the server tells every console on its live channel, a page of a command just turned off is drawn
again (as the not active page), and links to it stop being links.

### 20.4 Review, reason and history

Ticking a box only records a change: the page counts the changes not saved, **Undo** takes back the last one, and **Review N changes** (or
**Turn EQV off** for a single one) opens the side panel. It lists everything each change blocks: the typed command, its page and API, the
command line tool, exports and AI tools, search and type-ahead, links and panels on other pages, and what is saved that reads its kind (BI
datasets and what is built on them, saved searches, monitors, alerts, subscriptions, workspaces, shares, embed hosts). Write the
**reason**: it is kept with the change. **Apply** sends the whole batch; a pack another switched-on pack builds on cannot be switched off
(switch that one off first).

**History** (in **Cluster**) lists every change, newest first: when, what, on or off, who, why and the server it was made on. Each change is
also in the audit log (`command-disabled`, `command-enabled`, `pack-disabled`, `pack-enabled`).

### 20.5 Several servers

On a cluster ([OPERATIONS_GUIDE.md](CLUSTER_GUIDE.md#1-several-servers-as-one-drishtinet)) a change made on any server reaches
every other within a gossip round or two, and is written to each server's own database before it takes effect there:

- Every change carries a **stamp** (a hybrid logical clock: the wall time in milliseconds and a counter, never behind a stamp the server has
  seen) and the **node** it was made on. When two changes of one switch meet, the newer by (stamp, node) wins, so every server reaches the
  same state whatever order it hears them in.
- Each member's gossip entry carries the hash of its switches (`switchesHash`, beside `digestHash`). A server whose hash differs from a
  peer's pulls the peer's switches (`GET /api/v1/net/switches`, signed with the cluster key, on the gossip port too) and merges them. Both
  sides of a difference pull, so a server that was down or cut off while changes were made catches up when it comes back, and a change it
  made meanwhile reaches the others.
- A server starts from what its own database holds, then reconciles with its peers.

### 20.6 Where it is kept

The switches are rows of the identity database ([section 9](#9-the-identity-database)): the newest state of each switch, and a log of every change made here
or learned from a peer. [SWITCHES.md](../architecture/SWITCHES.md) holds the scopes, the precedence, the tables and how a cluster agrees.

### 20.7 From a script

What a user sees on Functions is `GET /api/v1/functions` ([API_REFERENCE.md](API_REFERENCE.md)): the commands the caller can use, by pack, with
nothing of the switches; a personal API token reads it too.

The admin API is `/api/v1/admin/commands`: `GET` the list, `POST` a batch
`{"reason": "...", "changes": [{"scope": "command", "name": "EQV", "on": false}]}`, `GET /history`, `GET /{code}/impact`. Like every
admin endpoint that changes access, it is never for a personal API token: use the console, or `drishti.py server commands` where sign-in
is off:

```
$ python3 tools/drishti.py server commands off EQV CDS --reason "feed under review" --user ash
EQV, CDS off; every server of the cluster follows within seconds
$ python3 tools/drishti.py server commands list --off --user ash
$ python3 tools/drishti.py server commands history --user ash
```

## 21. Compute engines on or off

A **compute engine** is the part of the server that computes figures when asked: the pivot engine, the in-memory lake, the data inbox, Arrow Flight and the OpenBLAS kernels. Not
every server runs every engine: a node that serves no live tables has no use for the in-memory lake, a small console node needs none. Each engine has **its own
file**, `config/engines/<engine>.yaml`, with its switch and every one of its settings, and **one switch with one meaning**: off, the engine
does not exist on that server. Every key of every file is in [CONFIGURATION.md, Compute engines](../admin/CONFIGURATION.md#compute-engines-configenginesyaml).
How the engines are built is in [ARCHITECTURE.md section 27](../architecture/ARCHITECTURE.md#27-compute-engines).

### 21.1 The engines

| Id | Engine | Switch (environment variable) | As shipped | Brings to the screen |
|---|---|---|---|---|
| `pivot` | the pivot engine ([PIVOT.md](rupaka/PIVOT.md)) | `DRISHTI_PIVOT_ENGINE_ENABLED` | on | `PIVOT`, Views → Pivot, Pivot on an Export data table, `drishti.py pivot` |
| `capacity` | the capacity planner's evaluator (a hosted engine, `<home>/lib/engines`) | `drishti.engines.capacity.enabled` | on | the engine's route; Admin → Capacity still evaluates in the browser |
| `indicators` | series and ranks over the `macro-indicator` kind's history (a hosted engine) | `drishti.engines.indicators.enabled` | on | the engine's route and its output tables |
| `query` | the query engine (a hosted engine) | `drishti.engines.query.enabled` | off | the engine's route, for a trial |
| `python` | Python work asked of the compute workers (a hosted engine) | `DRISHTI_COMPUTE_ENABLED` | off (it follows `compute.enabled`) | the engine's route |
| `memory-lake` | Delta tables held in memory only, with their replenish jobs ([DATA_LAKE_GUIDE.md](DATA_LAKE_GUIDE.md)) | `DRISHTI_MEMORY_LAKE_ENABLED` | off (it needs stores configured) | Admin → Lakes' Memory tab, `drishti.py lake memory`, `mem://` stores |
| `dataload` | the data inbox: files dropped in its inbox with a `.ready` marker are loaded into the lake ([DATA_GUIDE.md](DATA_GUIDE.md)) | `DRISHTI_DATALOAD_ENABLED` | off | the inbox and its loads |
| `flight` | Arrow Flight, data out to any client ([INTEGRATION_GUIDE.md](INTEGRATION_GUIDE.md)) | `DRISHTI_FLIGHT_ENABLED` | off | the Flight port |
| `openblas` | linear algebra on the bundled OpenBLAS; off: the pure-Java kernels, the same figures | `DRISHTI_OPENBLAS_ENABLED` | off | nothing hidden: on switches the many-scope sums to OpenBLAS live, after a self-test; `drishti.py server blas` |

The hosted engines (`capacity`, `indicators`, `query`, `python`) come from `engine-<id>-<version>.jar` files in `<home>/lib/engines`; without the jar the engine reads *not installed*. A module that brings its own engines installs them beside these: see that application's guide.

The compute workers are not an engine: they keep their own file, `config/compute/compute.yaml`, and switch, `compute.enabled`. Neither are
BI, Export data and the other platform features: their switches stay in `application.yaml` and the lenses' `features:`.

### 21.2 The files

```
config/engines/                 DRISHTI_ENGINES_DIR (default ./config/engines), shipped with every distribution
├── pivot.yaml                  drishti.engines.pivot.enabled, drishti.pivot.*
├── capacity.yaml, indicators.yaml, python.yaml   the hosted engines: switch, triggers, limits, access
├── dataload.yaml, flight.yaml, openblas.yaml                  each engine's switch and settings
└── memory-lake.yaml            drishti.engines.memory-lake.enabled, drishti.lake.memory.*
```

Every file has the same first block, `drishti.engines.<id>`, then the engine's own settings under the prefix they always had:

```yaml
# config/engines/openblas.yaml: the OpenBLAS kernels. Read at start, imported by application.yaml.
# The server never writes this file: a switch made in Admin -> Engines is an entry of the switch ledger. Every key is edited here by hand.
drishti:
  engines:
    openblas:
      enabled: ${DRISHTI_OPENBLAS_ENABLED:false}   # live: on and off without a restart
```

**What wins, from strongest to weakest:** `--key=value` on the command line, then environment variables; `application.local.yaml`; the
site's `config/engines/<id>.yaml`; the copy of the same file inside the server jar; `application.yaml` (which holds no engine keys). A setting an administrator changed in **Admin → Configuration** is an override row of the database that sits between `application.local.yaml` and the environment variables ([OPERATIONS_GUIDE.md 6.2](OPERATIONS_GUIDE.md#62-admin--configuration-the-configuration-editor)): Reset (a proposal a second administrator approves, like any change) puts the file's value back. A site
that deletes a file gets the shipped values. A lens's feature presets sit above the engine files.

**Old switch names stop the start.** `drishti.pivot.enabled` and every other switch outside `drishti.engines.<id>.enabled` are not read: a site that still sets one gets a refusal naming the key to use instead
(`drishti.engines.<id>.enabled`, in `config/engines/<id>.yaml`).

`drishti.py server engines show pivot --sources` says where each key comes from.

### 21.3 What "off" means

Off, the engine is not started: no date is opened or loaded, no cache, no thread of its own, no warm-up, no pinned date, no memory reserved for it; its own connectors and the kinds it computes are not registered; the engine-input kinds it reads are not read ahead on a node where no running engine reads them (reference kinds are never affected). Its API answers `404` in words, never `403` (nothing is forbidden; the engine is not here):

```json
{"status": 404, "code": "DRS-1020", "engine": "capacity",
 "detail": "DRS-1020 capacity is not running on this server, and no other server of this cluster runs it. An administrator can turn it on in Admin → Engines."}
```

When no server of the cluster runs it, it disappears from the console everywhere: its command words (typed, they answer the same words),
type-ahead, FUNC and examples; its pages in the menus; its Help pages (a direct link opens a short page saying
the engine is not running here); its Home tiles, cards and chips, its pages (404); its BI datasets and the reports on them; its `drishti.py` commands (exit code 3 with the same words).
`/actuator/health` lists each engine's state under `engines`; an engine that is off is `off`, never down.

**Who opens a running engine.** The engine's catalogue entry names the roles that see its pages (`opens:` in
a module's `META-INF/drishti/engines.yaml`, which the server sends to the console in its installation answer: `role:<name>`,
`pack:<name>`; administrators always;
none: everyone). A role it does not open does not see its pages, is not offered its words in the
type-ahead and is told "<title> is not opened for your role; ask an administrator." when it types one. Help is documentation and stays
listed. The server's own entitlements still decide the data.

### 21.4 Dependencies

An engine may **need** another on the same server (the needing engine calls the needed one in process) and may **use** another (its parts
are hidden without it). None of the engines of the table in [21.1](#211-the-engines) needs another; an engine a module brings may, and its
catalogue entry says so. Turning on an engine whose need is off, or off an engine another running one needs, is refused with words
(`409 DRS-1021`). Admin → Engines offers **Turn on both** or **Turn off all of them**; the command line takes `--with-needs` and
`--with-dependents`. A server started with an engine on and its need off in the files starts; the engine is `blocked` with the reason, the
start log says it in one line (`DRS-1022`), and nothing else fails.

### 21.5 Turning an engine on or off while the server runs

| Change | Effect | When |
|---|---|---|
| **Off** (any engine) | new requests answer `404` at once (or go to another node in a cluster); requests in flight finish within `drishti.engines.drain` (30 s), then are cancelled with a clear message (a hosted engine's drain: [ENGINES_IN_DRISHTI.md section 7](../architecture/ENGINES_IN_DRISHTI.md#7-lifecycle-health-stats-metrics)); its open dates, caches and buffers are released, its threads end, its connectors and computed kinds are unregistered; open pages are told on the live channel and redraw without it | live |
| **On** (every engine but `memory-lake` and `flight`) | parameter files read and checked, connectors registered, threads created; the newest business date loads on first use (or ahead, per the engine's own warm-up settings); the console is told and shows the words | live |
| **On** `memory-lake` | recorded in the switch ledger; **restart needed** (the launchers add the stores' caps to the direct-memory limit at start, reading the engine's file) | restart |
| **On** `flight` | recorded in the switch ledger; **restart needed** (the port opens at start) | restart |
| A setting other than `enabled` | each key says `live` or `restart` in CONFIGURATION.md; Admin → Engines edits only the switch and names the file for the rest | as the key says |

**Restart needed** is a pill on the engine's row, kept until the server restarts, with the time of the change and who made it. The files are
also **watched** (`drishti.engines.watch-seconds`, 5): an edit by hand takes effect as a change from the page does and shows in History as
"edited in the file", with no name and no reason, while the switch ledger has no entry for that engine. Under an entry the edit is listed
in History as "not applied" (with the ledger's value, who and when) and the ledger's entry stays in force.

### 21.6 Admin → Engines

**Admin → Engines** (`/admin/engines`, administrators only; admin page id `engines`, so a lens can list or hide it as any Admin page) lists
every engine with its switch, its **state** (running, off, starting, stopping, blocked with the reason, restart needed, not installed), the
**memory** it holds now, its threads, what it **needs** and what **uses** it, and **where its switch is set** (the switch ledger; the shipped copy, the server's or its module's, *shipped copy*; the engine
file, the local file, the environment, the lens, another name), with the ledger's entry for this node (who, when, why) when it has one.

1. Flip a switch. This only **stages** the change; the panel on the right opens.
2. Read the panel: the dependency check (a refusal in words, before anything is sent), **what disappears for people** (its words, menus,
   Help pages, tiles, BI datasets, CLI commands, and the engines that need or use it), what happens on the server, and whether
   it is live or needs a restart.
3. Write the **reason** (required) and **Apply**. The change is recorded in the switch ledger for that node; no file is written.

![Admin → Engines: a refused change, said before it is sent](../img/engines/refused.png)

**The switch ledger.** The engine's file holds its settings; its switch is an entry of the switch ledger, written by Admin or by
`drishti.py server engines on|off` with who, when and why. The server never writes `config/engines/<id>.yaml`. A launch setting
(command line, system property, environment variable) outranks the ledger, and the page says so: the change is recorded and waits for that
setting to be removed. A database that cannot be read stops the start, in words. Scopes, precedence, the boot read and how Drishti*net spreads the
entries: [SWITCHES.md](../architecture/SWITCHES.md).

**A hosted engine's card** (an engine from the engine folder, [ENGINES_IN_DRISHTI.md](../architecture/ENGINES_IN_DRISHTI.md)) shows its state
(`starting` and `failed` among them), the `code` of a failure, `stuckStarts` (start or stop calls past their bound whose threads still run), and
`pinnedCalls` and `pinnedBytes` (calls still running from before a switch-off, and what they keep mapped until they end). After a failure or a
quarantine, start the engine again with the `start` transition (`POST /api/v1/admin/engines/{id}/lifecycle/start`).
The **budget pill** on the card reads "used of floor" and adds "+ borrowed" in amber when the engine holds more than its floor; its tooltip
gives the ceiling, how the floor was set, the yields and refusals so far and the dates pinned. The engines pool and every engine's slice are
also on Admin → Caches. What they mean and how the pool is divided: [MEMORY_AND_STATE.md](../architecture/MEMORY_AND_STATE.md) section 3.1.

![Admin → Engines: restart needed after turning on the in-memory lake](../img/engines/restart.png)

**History** (below the table, and its own tab) lists every change, newest first: when, the engine, on or off, who, why, the node and the
outcome (live, restart needed, recorded, not applied, refused with the words). The audit log holds the same (`engine-enabled`, `engine-disabled`,
`engine-refused`). Only an administrator may change an engine (the API refuses anyone else
with `403`); a personal API token never may.

![Admin → Engines: the History tab](../img/engines/history.png)

### 21.7 In a cluster

Each node reads its own `config/engines/` folder, so nodes differ by design (a node that serves no live tables needs no in-memory lake; a console node runs none). Each node publishes its engines in its capability digest (the service `engines`), so a change reaches
the peers within a gossip round. A request for an engine's API arriving at a node that does not run it is **forwarded** to a node that
does (the least loaded, signed with the cluster key, for the caller; the answer names the node in `X-Drishti-Engine-Node`); an engine that
is starting or stopping on a node is not routed to; no node runs it: `404 DRS-1020`. People are offered an engine when any reachable node
runs it; a node going down that was the only one running an engine makes its words disappear within the failure detector's time, and come
back when it returns.

The **Cluster** tab of Admin → Engines is the matrix of nodes and engines with an "available to people" column; an administrator may change
another node's engine from there (the change goes to that node, signed, which writes its own file; both nodes audit it).

![Admin → Engines: every engine with its state, memory and file](../img/engines/list.png)

### 21.8 The command line

```
$ python3 tools/drishti.py server engines list
ENGINE         STATE           MEMORY    NEEDS                 FILE
pivot          running         210 MB    -                     config/engines/pivot.yaml
indicators     running         8 MB      -                     config/engines/indicators.yaml
memory-lake    off             -         -                     config/engines/memory-lake.yaml (restart to turn on)

$ python3 tools/drishti.py server engines off pivot --reason "a console node"
pivot off (live).

$ python3 tools/drishti.py server engines on openblas --reason "faster sums"
openblas on (live).
```

`list` (`--cluster`: every node side by side; `--json`), `show <id>` (state, memory, needs, used by, what it hides; `--sources`: where each
key comes from), `on <id>... [--with-needs]`, `off <id>... [--with-dependents]` (both need `--reason` and an administrator; `--node` changes
another node), `history`. `drishti.py admin engines` is the same command. Exit codes: 0 done, 2 refused, 3 not running anywhere.

The API behind them ([API_REFERENCE.md](API_REFERENCE.md)): `GET /api/v1/admin/engines` (every engine: state, memory, threads, needs, used by,
where the switch comes from, restart needed), `GET /api/v1/admin/engines/{id}/impact` (what turning it off hides), `POST /api/v1/admin/engines`
(a batch `{"reason": "...", "node": "<id or blank>", "changes": [{"engine": "openblas", "on": false}]}`, checked as a whole for dependencies,
answering each change's outcome), `GET /api/v1/admin/engines/history`; `GET /api/v1/about` carries `engines: [{id, title, here, cluster}]`,
what the console needs to show or hide. The codes: `DRS-1020` (not running here or anywhere, 404), `DRS-1021` (a dependency refuses the
change, 409), `DRS-1022` (an engine blocked at start by a missing need, logged).

## 22. Modules on or off

Drishti runs as a core plus **modules**. Four ship in `modules/`: **market_data** (the market_data pack), **reference_data** (the core pack of shared reference kinds, and the GLEIF legal entities), **external_data** (the world-economy, world-development, national-statistics, oecd, central-banks, funds and us-equities
packs, and the World and Markets lenses) and **news_and_events** (the news-and-markets, official-news and gdelt-events packs). An application built on the framework brings modules of its own (see that application's guide). A pack is the switch, a module the unit
you license and install (KERNEL_AND_MODULES.md section 21.9).
A switch file or a setting that names a module id no module has **stops the server from starting**, with one
line naming the file or key; correct it and the start succeeds. Nothing in your own files is translated for you. A module id is lower-case letters, digits and underscores
(`[a-z0-9][a-z0-9_]{0,63}`, at least one letter); an id with a hyphen is refused; the renaming of an id kept in a store or file is described in
[KERNEL_AND_MODULES.md section 7.4](../architecture/KERNEL_AND_MODULES.md#74-upgrade-and-rollback). A
module is **on** when it is installed, licensed and enabled, and every module it needs is on; the core is always on. A module that is off
offers none of its lenses, functions, packs or engines (its engines show *not installed* on Admin → Engines), and its API answers
`404 DRS-1025`; a function that is off answers `404 DRS-1026`. The switch is an entry of the switch ledger for the whole cluster (Admin → Modules, `POST /api/v1/admin/modules`, with a reason,
audited; the server never writes a module's file), above the default in `config/modules/<module>.yaml`; `DRISHTI_MODULES_<MODULE>_ENABLED`
given at launch wins over both. A hand edit of the file under a ledger entry that says otherwise is not applied (audited as
`module-file-edited`). A module's lenses, functions and packs follow the switch at once; its code loads or leaves at the next start, and the module's row says `restartNeeded` until it does ([SWITCHES.md](../architecture/SWITCHES.md)). The how-to, the licence file and what each module brings
to the console are in [OPERATIONS_GUIDE.md, Modules on or off](OPERATIONS_GUIDE.md#65-engines-modules-and-editions).

### 22.1 Module packages and the shared lib folder

Besides the modules built into the server, the kernel loads **module packages** (`.dmod`), each in its own class loader. Two folders,
as in Tomcat: the modules folder beside the server's jar, the shared lib folder under the install folder (every jar sits under the install
folder, every piece of data under the data folder):

| Folder | Setting | What it holds | When a change counts |
|---|---|---|---|
| `<home>/modules/` | `drishti.modules.home` (`DRISHTI_MODULES_HOME`) | the `.dmod` packages of the server: one file per module, named `<id>-<version>.dmod` | at the next restart |
| `<home>/lib/ext/` | `drishti.lib.path` (`DRISHTI_LIB_PATH`) | the site's jars every connector and module may use: JDBC drivers, connector plugins, a company's own libraries; kept on an upgrade | at the next restart |
| `<home>/lib/` | none | Drishti's own server jar, shipped with a release | replaced on an upgrade |

**A module is a file.** At start the server reads the `.dmod` files of the modules folder: each is verified (its hash list,
the kernel's API ranges, the allowance and licence checks), unpacked once into `<data folder>/cache/modules/<id>/<version>-<hash>/` and
loaded; a file that fails a check is refused in words (Health says which and why) and the rest start. Install a module by copying its
file into the folder and restarting, or, on a **single server**, by copying it in and adding it to the running server (section 22.4: no restart);
upgrade by replacing the file (one package per module id: two versions of one module are refused) and restarting; remove it with `module remove`
(section 22.4) or by taking the file out and restarting. On a cluster nothing is added or removed while the servers run, and nothing is
copied from one node to another: the same file goes into every node's folder, one node restarted after the other ([CLUSTER_GUIDE.md section 1.10](CLUSTER_GUIDE.md#110-installing-a-module-on-a-cluster)).
A module is placed like any other (`config/placement.yaml`; on a single node, its parts on `local`). **Production loads only verified
`.dmod` packages**; the development switch (`drishti.modules.dev`) reads the module source folders of the modules folder instead, loads
them unverified, and is for a developer's own server: it is refused in a cluster and under the `prod` or `production` profile, and Health
marks each such module *development (unverified)* ([DEVELOPER_GUIDE.md section 1.6](DEVELOPER_GUIDE.md#16-the-module-sdk)).

**The shared lib folder.** Every jar in `<home>/lib/ext/` (`drishti.lib.path`) is read once, at start, into one *lib* class loader under the kernel's.
Connectors and modules see its classes, a JDBC driver in it is registered (a connector's `jdbc:` URL finds it), and a connector plugin
in it (its `META-INF/services` entry) is offered like a built-in one. It never replaces a kernel class: the kernel is asked first. Health
(`lib`) and Admin → Modules list each jar with its size and SHA-256, marked **lib**: code the site added beside the product. A module's own
third-party jars belong in its package (`java.lib`), not here. A Drishti server jar (`drishti-server-*-exec.jar`) found there is skipped
with a warning: it belongs in `<home>/lib`. A hosted engine's jar belongs in `<home>/lib/engines` ([ENGINES_IN_DRISHTI.md](../architecture/ENGINES_IN_DRISHTI.md)).

**Upgrades.** An upgrade replaces the Drishti jar in `<home>/lib` only and keeps `<home>/lib/ext`; the start refuses when `<home>/lib`
holds more than one Drishti server jar.


### 22.2 Who may use a module: grant, deny, the default

A module that is on is open to everyone unless you say otherwise. To limit it, grant roles with `POST /api/v1/admin/modules` and a `grantee`: `{"module": "geography",
"enabled": true, "grantee": "role:analyst", "reason": "the desk needs it"}` grants the role `analyst` (and the modules it requires); `"enabled": false` **denies** the role, and a
deny wins over the person's other roles; `"grantee": "role:*"` grants everyone (or, off, withdraws that grant). **Administrators are exempt from a deny**: they have every module that is on. A role cannot go back to "not
set": grant it again to flip the row. The role must exist (Admin → Roles). A module with no role row follows `drishti.modules.entitlement.default` (`open`, or `closed` for administrators only); a module added
while the server runs starts as administrators only. Each change is audited (`module-grant`, `module-deny`) with its reason and reaches the other nodes at the next gossip. A module the application marks `required: true` is entitled for everyone and cannot be denied. A person who is not entitled is
refused with `403 DRS-1027` and is shown nothing of the module. See [KERNEL_AND_MODULES.md section 19.3.1](../architecture/KERNEL_AND_MODULES.md#1931-who-is-entitled-to-a-module).

### 22.3 What people see: the activation policy

Entitlement (section 22.2) decides what a person **may** open; activation decides what is **listed** for them. A person's modules are those they are
entitled to that are also *active* for them: in the menus, the type-ahead, search, the switcher, Home, Help's index and the GenUI tool lists. Nothing
about activation blocks anything: an API, a typed word, a direct address, a token, a schedule or a shared link of an entitled module answers whether
or not the person has it active (a person who tidies their menu never breaks a saved dashboard). A module the person is not entitled to is never
listed and always refused.

| Setting | Meaning |
|---|---|
| `drishti.modules.<id>.activation` | `always`: active for everyone entitled, nobody can turn it off (a module the application marks `required: true` is always `always`; a different setting for it is ignored and the log says so once); `on`: active unless the person turns it off; `off`: inactive until the person turns it on |
| `drishti.modules.activation.default` | the policy of a module with no setting of its own: `on` (default, a concrete application) or `off` (the Shell, where people compose their own Drishti) |
| `drishti.modules.user-activation` | `false` turns self-service off: everything a person is entitled to is active, and *My modules* shows no switches |

The settings are read when asked, so a change reaches everyone at once, including people who never touched a switch. A person's own choices are one
preference document (`modules/activation`: the modules they turned `on` and `off`), kept only where it differs from the policy and replicated with the
other preferences between the cluster's nodes. What a person has active is closed under requires: turning a module on turns on what it needs, and a
module another active module needs cannot be turned off. A person changes their own set in the switcher or *My modules*, with `MODULE <id> ON|OFF` or with `PUT /api/v1/modules/mine/{id}`. To give one person's choices back to the policy, an administrator calls
`DELETE /api/v1/admin/modules/activation/{user}`. Each change is audited (`module-activate`, `module-deactivate` by the person; `module-activation-reset`
by the administrator) and the other workers drop that person's cached answer.

### 22.4 Adding and removing a module

A module is a package (`<id>-<version>.dmod`) in a module folder. The **module set** names the packages that are part of this installation;
a package in a folder that the set does not name is *available*. Admin → Modules lists what is available and offers *Add*; every row
offers *Remove*. The same four actions are commands:

```bash
python3 tools/drishti.py module list --available
python3 tools/drishti.py module add acme --reason "the desk opens in March" --entitle risk,ops
python3 tools/drishti.py module remove acme --reason "the desk closed"
python3 tools/drishti.py module status acme
```

- **Who.** An administrator who holds the permission **`modules:install`** (Admin → Roles → Permissions). Every administrator holds it; a
  site that wants fewer people to change the module set gives the permission to a named role and takes it from ordinary administrators.
  A personal API token never adds or removes a module.
- **Reason.** Every add and remove needs one; it is kept in the audit log with who asked and who approved.
- **What may be added.** A package in a module folder (by its id), or a `.dmod` that an operator placed on the machine the server runs on (by
  its path). Nothing is uploaded through the browser or the API. A package that does not read, one already installed, or one whose
  `requires` are not installed is refused in words; add what it requires first.
- **The first time, restart.** After a module is added to a running server for the first time, restart the server: the connectors its packs bring start with the server.
  A module that ran before, was removed and is added again needs no restart.
- **Who sees it.** A module added to a running installation is visible to administrators only until they grant roles
  (`--entitle admins`, the default); `--entitle everyone` or `--entitle risk,ops` says otherwise at the add.
- **What may be removed.** Not the core, and not a module that another installed module requires (the words name them: remove those
  first). A removed module's data, bindings, saved work and state folder stay for a later add.
- **Four eyes on production.** With `drishti.profile: production` (or `drishti.modules.four-eyes: on`) an add or a remove is a proposal in
  the Approvals inbox (kind **module**). A second administrator holding `modules:install` approves or rejects it (a rejection needs a
  reason); the person who proposed it can only withdraw it (`DRS-2007`). Approving is what runs it. `four-eyes: off` turns this off
  (development); `auto` (the default) follows the profile.
- **On a cluster.** A server that is one of several members refuses every add, remove and approval with `409 DRS-1033` in words and changes nothing; the CLI
  prints them and Admin → Modules shows them in its Install card. Put the file in every node's module folder (or take it out) and restart the nodes one at a
  time ([CLUSTER_GUIDE.md section 1.10](CLUSTER_GUIDE.md#110-installing-a-module-on-a-cluster)). A single server is not affected. `--go-without NODE` of `module add` is
  accepted and has no effect.
- **What an add and a remove do.** An add verifies the package against the modules already loaded and loads it (class loader, routes, packs, engines, console part) with
  no restart. A remove closes the module's gate, lets the work already inside finish (30 s), then unloads it; a remove that cannot complete is taken back and the module keeps
  serving. The order and the bounds are [KERNEL_AND_MODULES.md section 4.10](../architecture/KERNEL_AND_MODULES.md#410-adding-and-removing-a-module-while-the-server-runs).
- **When the server cannot do it while it runs.** Adding and removing on a running server needs the module runtime of the node (and, in a
  cluster, its rollout). A server without it answers `503 DRS-1032`, *not available on this server (it has no module set service: no override store or no module node)*: nothing is changed, no
  proposal is queued, the audit log records nothing as done. Then a module is installed as a file in the module folder of every node and a
  restart, as in section 22.1; `module list --available`, `module status` and the page's lists work on every server.

The data behind the page and the commands is `admin-modules/2` ([API_REFERENCE.md](API_REFERENCE.md#admin--modules-admin-modules2)).

## 23. Data bindings

A module says which **kinds** it needs (external_data: `economy`, `macro-indicator`, … in its `data/needs.yaml`); the site decides
which connector or lake table serves each one. That decision is the **binding**, one per kind, shared by every module that needs the kind,
kept in `config/bindings.yaml` (`drishti.bindings.file` names another place). A binding names connectors and lakes only; hosts, URLs and
credentials stay in the connector files and the secret store, and no module ever sees them. The file's format and examples:
[DATA_LAKE_GUIDE.md, Data bindings](DATA_LAKE_GUIDE.md#61-data-bindings); the design: [KERNEL_AND_MODULES.md section 5](../architecture/KERNEL_AND_MODULES.md#5-data-needs-and-connector-binding).

**Admin → Data bindings** shows one row per kind: the modules that need it, the functions that use it, what serves it in read order (with
*union* and the live connector), where the answer came from, the last load and the **state**:

| State | Meaning | Effect |
|---|---|---|
| `BOUND` | the site's binding, or the distribution's default (a pack's route), serves it | normal |
| `AUTO` | nobody bound it, but a lake holds it (found by convention) | normal; bind it to confirm |
| `DEMO` | the demo lake's samples serve it (only while demo is on) | works; demo data |
| `STALE` | bound, but nothing loaded within its contract's cadence | works; amber |
| `MISMATCH` | the source breaks the contract | treated as unbound for the needs |
| `UNBOUND` | nothing serves it | a **required** need switches off exactly the functions that use it, and they explain themselves: the page is the needs-data page (*Economy needs data: economy is not bound*, with links to Admin → Data bindings and Help), the command line says the same and the API answers `409 DRS-1035`; an optional one hides its features |
| `COMPUTED` | a module computes it | never bound |

**Tables read** (on the same page; `GET /api/v1/admin/bindings/map`) is the binding map: for every kind, each connector a read asks in
order, its layer (`template`, `override` or `site`), its plugin and lake, the table it reads resolved to its full location
(`<root>/<domain-folder>/<folder>`) and whether that table exists. A connector of a Delta or Iceberg lake that points at a missing table shows
**missing**: the place to look first when a page says a kind has no rows. The release's upgrade test reads the same map and fails when a
connector reads a missing or empty table where the release before held data.

A kind finds its data in this order, first hit wins: the site's binding, the distribution's default, a lake by convention, the demo lake,
else unbound. The red banner names every required need that is unbound and the functions it switched off (they answer `404 DRS-1026` with
that reason until the kind is bound).

**Changing a binding takes two administrators.** *Bind…* on a row opens the form (connectors in read order, union, live, the demo lake,
why); *Propose* records it; a second administrator approves or rejects it under *Waiting for a decision*, and the proposer may withdraw it.
An approval writes `config/bindings.yaml` (the previous file kept as `bindings.yaml.bak`) and applies it **without a restart**: the
connectors whose kinds change are applied again and the read order is swapped. Every step is in the audit log (`binding-proposed`,
`binding-approved`, `binding-rejected`, `binding-withdrawn`). A refusal says why (`422 DRS-1029`): a computed kind, a connector no file
defines, a host or credential in the binding, demo and real together; deciding your own proposal is `403 DRS-2007`. An edit of the file
by hand is picked up within `drishti.bindings.refresh-seconds` (30), or at once with `POST /api/v1/admin/bindings/reload`.

**Connector files name no kinds.** `config/bindings.yaml` is the one home of which connectors serve each kind; a connector file keeps its plugin, settings and `lake:`, and serves what its plugin and lake hold . Health's `bindings` line gives the count of bound kinds and of required needs that nothing serves; Admin → Data bindings has the detail. The API: `GET /api/v1/admin/bindings`, `POST /api/v1/admin/bindings/proposals` and `…/proposals/{id}/approve|reject|withdraw`.

### 23.0 The connector and binding designer (Create → New connector)

**Create → New connector** (`/build/connector/designer`) is the one way to make a connector and bind it. It has the same left-rail workspace as the
Pack designer, six steps, and **nothing is saved until step 6**. It replaces hand-editing `config/connectors/<name>.yaml` and `config/bindings.yaml`;
**Admin → Connectors → New connector** (and a pack's *Create* link, `?new=<name>`) opens it, pre-filled from the pack's suggestion. Editing a connector that
exists stays on Admin → Connectors (its editor, test, history and restore). Administrators only.

1. **Connector type.** One row per type installed on this server (file, jdbc, kafka, delta, iceberg, s3, …) with what it reads; the settings of the one you pick
   are generated from its own description.
2. **Settings.** The connector's name (the file's name), what it is, the **kinds to try** (the kinds this source holds) and a form of the type's settings,
   a group each. **A secret is only a reference** to the site's secret store: `${ENV_VAR}` or `file:/path` (the file's first line is read when the connector
   starts); a typed value is refused in the page and again by the server, and the connector file holds only the reference.
3. **Test connection.** A throwaway instance is started on the draft (through a proxy when one is configured), asked what it holds, and closed: connected or
   not (with the reason and a hint in words), the time it took, notes (for example TLS off) and **what it can see**: each kind's business dates and row counts.
4. **Preview data.** The first real rows of a kind (and date) read from the source, in a grid, and the **type detected for each field** (integer, decimal, date,
   timestamp, boolean, text, list, object) with an example and how many are empty. The server reads them (`POST /admin/connectors/api/<name>/preview`, a
   throwaway instance like the test; at most 200 rows); nothing is kept.
5. **Bind to kinds.** Per kind, the mode: **read** (this connector is the source), **union** (read together with the sources already bound), **live** (its live
   feed) or **write** (where written records go: a lake and a table). The grid shows the resolution **now** and **after**; **Functions that come on** lists the
   functions an unserved need switched off that these kinds bring back.
6. **Review and apply.** The diff of the new connector file and of `bindings.yaml` (the proposed lines among the current ones), and *why* (kept in the audit
   log). **Save the connector and propose the bindings** saves the connector file through Admin → Connectors' API and proposes each kind's binding to the
   bindings service. From there it is the one path of section 23: a second administrator approves it in **Admin → Data bindings** (four eyes: the proposer's own
   approval is `403 DRS-2007`), it is audited with both names and applies **without a restart**. The page shows the two eyes (*proposed*, then *approved and
   applied*) and the health of each kind after the apply.

The designer adds no second path: it calls the connector API and the bindings service, so everything those enforce (a literal credential is refused, a connector
no file defines is refused, a computed kind is not bound) holds here. The connector is saved when you propose and stays until you remove it in Admin → Connectors;
the bindings change only when the second administrator approves. A connector that already exists cannot be created again (the name is refused).

### 23.1 Module placement (Admin → Cluster → Modules)

**Admin → Cluster → Modules** shows where every module part runs: one row per part (its resource class, max-nodes, memory), one column per
node (its labels, up or down), each cell **active**, **standby**, **down**, **not placed** or **in process**, the owner of a feed or
singleton starred. A part with no placement runs nowhere, and the page says so. To change it, **Plan a placement** (the whole
`config/placement.yaml` and why): the server refuses heavy work on every node without `allow-all: true` or over `max-nodes` (`DRS-1030`);
another administrator **Applies** it (four eyes, `DRS-2007` for the proposer; `DRS-1031` when the cluster changed since the plan). It takes
effect at once on every member, with no restart. A module still built into the server runs on every node. The rules: [CLUSTER_GUIDE.md section 1.9](CLUSTER_GUIDE.md#19-module-placement).

### 23.2 Source roots: folders users may read external tables from

A **source root** is an unmanaged lake: a lake file (`config/lakes/<root>.yaml`) with `managed: false`. It names one absolute folder of the server;
Drishti never writes into it, and a user declares external tables *under* it (the Add data flow of Rūpaka). Only an administrator makes a root;
users cannot enter folders, buckets or keys of their own.

```yaml
lake: reports
managed: false
description: month-end reports from finance
root: /data/shared/reports          # absolute; a relative folder is refused
storage:
  access-key: ${REPORTS_KEY}          # a credential is ${ENV} or file:/run/secrets/name, never the value
```

* **Permission per root.** A role may use a root only with the permission `sources:declare:<root>` (Admin, Roles). Administrators hold every one.
  Without it a request is refused in words naming the permission, before the path is looked at. `sources:declare:` is a *permission family*: the
  part after it is a root's name, and a role can be saved only with the name of a root that is configured now. Admin, Roles lists each root as
  a tick box in the Permissions group; the API offers the same choices at `GET /api/v1/admin/role-definitions/permissions` (`fixed`, `families`,
  `grantable`), and `PUT /api/v1/admin/role-definitions/<name>` with an unknown root is refused naming the roots there are (nothing is
  stored). A person whose role holds `sources:declare:files` declares on `files` and is refused on every other root. If a root is later removed,
  the permission names nothing and grants nothing.
* **Path guard.** A path is always given *under* the root. `..`, an absolute path, a drive, a scheme (`file:`, `s3:`), `~`, a backslash,
  percent-coded dots and look-alikes of `..` (full-width dots, a trailing dot or blank) are refused. What remains is resolved with links
  followed, and the real path must still be under the root's real path, so a link planted inside the root that leads out is refused.
* **Folders the server keeps.** A root is refused, when it is added and when its file is read, if its folder is, contains or lies inside the data
  folder, the lake folder, the content store's folder, the root of a managed lake (raw files lie past the row rules and masks), another root, or any
  `personal/` folder; the name `personal` is reserved. The refusal names what the folder overlaps; choose a folder of its own.
* **Secrets by reference.** A key whose name says credential (password, token, secret, access-key and the like) must be a reference; a literal value
  refuses the file and names only the key. Values are never shown in Admin, the API, the audit or the log.
* **Health.** Each root answers one health (UP, DEGRADED, DOWN, with reasons): DOWN when the folder is missing, is not a folder or cannot be read;
  DEGRADED when a secret reference cannot be resolved (variable not set, file unreadable). The start log lists each root's resolved folder and health.
* **Admin view (API).** `GET /api/v1/admin/sources/roots` lists every root with its resolved folder, permission, the names of its secrets and its health,
  and the lake files that look like roots but were refused, with the words. `POST` to the same address (name, root, description, storage) adds a root;
  an administrator only, it never overwrites a file and refuses before writing. `GET /api/v1/sources/roots` lists the roots the caller may use (name and
  description only, no folder).
* **Declared tables.** A declaration is a row in the content store (`declared/personal/<user>/<name>`, `declared/shared/<name>`), so every node sees it.
  A person with the permission declares a **personal** table (`personal:<name>`) over one file under the root: Parquet, CSV, JSON Lines, each
  optionally `.gz`. Drishti reads a sample, proposes a type per column and shows a typed preview; the types the person keeps are stored and nothing is
  inferred at query time. A shared table is published by an administrator only. A personal table is in its owner's catalogue and nobody else's.
  Limits: `drishti.sources.max-file-mb` (200) per file, `drishti.sources.max-user-mb` (2048) per person.
* **Fingerprint, refresh and drift.** A declaration keeps the file's size, its modification time and a hash of its columns. A refresh reads the file
  again: a **new** column is offered and never added silently; a **removed** or **retyped** column marks the table drifted, the column leaves the
  table's definition (a query that uses it is refused as unknown) and the words name the column and the file; the other columns still run. The owner
  accepts the change, or restores the file.
* **What a declaration points at.** One file; a folder (every Parquet, CSV or JSON Lines file under it, `name=value` folders such as `day=2026-12-01/`
  read as columns); a glob (`trades/*.csv`, `sales/**`); or a Delta or Iceberg table folder, whose current data files come from its log or metadata
  through Drishti Lake (Delta Kernel, iceberg-core). Names starting with `.` or `_` are never table files. A Delta or Iceberg table with deleted rows
  (deletion vectors, delete files) is not read in place.
* **Read in place.** The query engine (pivot, BI, Flight's `pivot` form) reads a declared table's files where they are: Parquet directly; CSV and JSON
  Lines through a Parquet layer under `<data>/columnar-cache` (`drishti.sources.columnar-cache`), one Parquet file per source file with the declared
  types cast once, rebuilt when the file or the declaration changes. The root and the path come from the declaration only, and every file is checked
  again (the root's permission, then the path guard) at every query. A row-by-row read (Sutra table rows) refuses a declared table and says so.
* **Drift at query time.** Every query compares the files with the declared columns. A query that uses a column a file no longer has (or now holds
  as a type that does not read as the declared one) is refused in words that name the column and the file (`column 'qty' was removed from
  trades:2026/q1.csv`); the other columns still run. Words name a file by `<root>:<path>`, never by its folder on the server.
* **Limits.** A root is a local folder; a root has no `tables:` (declarations are rows, above); a personal table is not shared with
  others. An administrator holds every root's permission.

### 23.3 Upload space: a person's own files

The **upload space** is the one way a file from a person's computer reaches their own tables. It is a special source root, `personal`, that needs no lake
file: each signed-in person has the folder `<data>/personal/<person>/files/` (the person's name made safe, plus a short hash so two names never share
a folder). Only that person reads it: the root resolves under the caller's own folder and no route names another person; an administrator has no
view into it either. The name `personal` is reserved (no root may take it, and no root may lie over a `personal/` folder).

* **Upload.** `POST /api/v1/uploads?file=<name>` with the file as the raw body ([API_REFERENCE.md](API_REFERENCE.md#230-declared-tables-over-files-preview)); the
  browser's **Add data** drawer does it when a file is dropped on My data or chosen in step 1, then reads it as the file under the root `personal`. The body is
  streamed to a hidden part file and never held in memory; the console passes it on chunk by chunk. A name is one plain table file name (letters, digits,
  spaces and `. _ ( ) -`, up to 120, ending in `.parquet`, `.csv`, `.tsv`, `.json`, `.jsonl` or `.ndjson`, each optionally `.gz`); a path, `..`, a look-alike
  of one or a hidden name is refused in words. The type is checked from the first bytes (Parquet starts `PAR1`, gzip `1f 8b`, text has no NUL byte and is
  not a program or an archive), not from the extension. A name already in the space is refused; delete it first.
* **Who may upload.** The grantable permission **`sources:upload`** (Admin, Roles, Permissions): a role without it is refused (`403`, naming the permission) and the Add data drawer shows why; every administrator holds it. Listing and deleting one's own files need no permission, so a person whose role loses it can still tidy up.
* **Limits.** `drishti.sources.max-file-mb` (200) caps one file and `drishti.sources.max-user-mb` (2048) caps a person's space; 0 is no limit. A file past
  either is refused in words (`413`) and nothing of it stays. `drishti.sources.uploads-enabled: false` switches the upload space off site-wide.
* **Retention.** A file that no table of its owner reads for `drishti.sources.retention-unused-days` (90) gets a **notice**: the person's list shows
  `Not used for 90 days: this file will be deleted on <date> unless a table uses it`, and the date is `drishti.sources.retention-grace-days` (30) later.
  Declaring a table on the file (or any table reading it by name or glob) clears the notice; the daily pass otherwise deletes the file when the date
  comes. `POST /api/v1/admin/uploads/sweep` runs the pass at once. Setting `retention-unused-days` to 0 turns retention off.
* **Delete.** `DELETE /api/v1/uploads/{name}` removes the file and its record. While a table of the person reads the file the call is refused in words
  naming the tables; `force=true` deletes anyway and those tables then say their file is missing. Space is given back at once.
* **Cluster.** On a Drishti*net cluster the space must be on storage every node reads (the data folder at the same path on each node, a shared mount).
  An administrator says so with `drishti.sources.personal-shared: true`; until then a node that is part of a cluster refuses an upload in words
  (`503`, naming the setting) rather than keep a file where the person's next request may not find it. The list shows `canUpload: false` with the same words.
* **Admin's own BI files.** The folder Drishti keeps for BI files an administrator uploads in Admin, Artifacts (`drishti.admin.bi-uploads-dir`, default
  `<data>/admin/bi-uploads`) is named in the same place in the code (`UploadSpace.adminDir`); it is not the people's space and holds YAML artifacts only.

## 24. White label: distributions

A **distribution** makes the product: its name, tagline, copyright, logo and theme, its modules, lenses, menus, Home cards and Help.
It is one file, `config/distributions/drishti.<name>.yaml`, and the one way to brand Drishti
([KERNEL_AND_MODULES.md section 6](../architecture/KERNEL_AND_MODULES.md#6-the-distribution-file-white-label)).
Shipped: **Drishti All** (every module, the default), **Drishti Finance** (external_data, news_and_events, market_data and reference_data; the Markets and World lenses; light), **Drishti Public Sector** (external data and news and events; the World and Public sector lenses) and **Drishti Kernel** (no module). What a distribution leaves out does not exist in it: its commands, words, menus, Home cards, Help pages and the catalogue the
AI reads; a command typed anyway answers *DRS-4023 ECON is not in Drishti Kernel*.

**Choose one** at start: `python tools/drishti.py start all --distribution finance` (Windows `py -3.13 tools\drishti.py start all --distribution finance`), or
`DRISHTI_DISTRIBUTION=finance`, or `drishti.distribution: finance` (server) and `distribution: finance` (console). A path instead of a
name loads a site's own file. A console started with its own `--distribution` keeps it whatever the server runs, so one cluster can serve
a Drishti Public Sector console and a Drishti Finance console ([DEPLOYMENT_AND_QA_GUIDE.md 7.7](../DEPLOYMENT_AND_QA_GUIDE.md#77-starting-a-white-labelled-instance)).

**Your own brand.** Copy a shipped file to a new `drishti.acme.yaml` beside it in config/distributions, change `distribution: drishti.acme` and its
`brand:` (`product`, `product_short` (the short name the top bar shows when the full name does not fit; blank: the product's first word), `tagline`, `headline`, `headline_second` and `headline_second_accent` (the landing page's second line, blank for none), `owner`, `copyright`, `notice`, `logo`, `favicon`, `about`, `support`), `theme:` (`tokens`: one of the
console's themes, `mode`, `density`), `modules:` (module ids: each module's own manifest under `modules/<id>/`), `lenses:`, `menus:`, `home:` and
`docs: { title }`; start with `--distribution acme`. A distribution names modules; it never contains code, connectors or credentials,
and it cannot widen the licence. Its `commands: words:` map switches single command words on or off, and `commands: plugin-words: "off"` switches off every word an application plugin adds to a console beside it unless the map names it (`X: "on"`); `drishti.finance` uses the second, so a Finance server shows no word it does not own, whatever a console installs.

**Admin → White label** (side by side): every distribution file as a card, the running one first, each with its brand, theme,
modules (and whether each is loaded on this server), lenses, menus, Home cards, Help title and the command that starts it. Read only:
change the file and restart. **Admin → Health** summarises: the console's and the server's distribution, how many modules loaded, how many kinds are bound (and how many required needs are unbound) and the placement version, one line each with a link to the page that holds the detail (White label, Modules, Data bindings).

**Keys that are not read.** `drishti.branding.*`, `DRISHTI_PRODUCT`, `ui.product`, `ui.tagline`, `ui.copyright`, `ui.owner` and `ui.notice` are not read (the
distribution file's `brand:` decides), nor is `drishti.edition` (`DRISHTI_EDITION`: a lens file is never an instance's filter); Health names any a
site still sets.

## 25. Modules

**A module's settings.** A module describes its own settings in its manifest (`settings:`), and a site sets them as `drishti.module.<id>.<key>`.
`GET /api/v1/admin/modules/<id>/settings` gives each setting, its value and where the value comes from (the module's key or the default). A module
may also declare its parts (`api` light, `compute` heavy, `feeds`), so Placement can put heavy parts on their own nodes.

**Admin → Modules** answers one question first: did every node boot the same modules, and is anything stale or refused? From the top: six
tiles (modules, nodes that agree, the cluster fingerprint, problems, stale, not loaded); a red *Nodes disagree* banner when a module's content differs
between nodes, with a **Copy fix command** button (the install commands with that module's file named); then the **nodes × modules matrix**, one row per
module and one column per node, each cell the short content hash that node booted, red when it differs from the majority (or *stale* or *refused*). The filter
box and the chips (all, problems, off, development) narrow the rows; the table sorts and pages like every console table, and on a phone it scrolls inside
its card. A click on a module shows its detail below: version, origin, content hash, file, the switch (section 22) and where it was set, the parts placed on
each node, and its problems. A module whose code the server took out after repeated faults of the Java runtime shows a red cell and a problem of kind `failed` with the time of the next trial; the other modules are untouched, and the surface comes back after the cool-down ([OPERATIONS_GUIDE.md section 6.5](OPERATIONS_GUIDE.md#65-engines-modules-and-editions), codes `DRS-1039` and `DRS-1050`). **Install or upgrade** lists the commands and the modules folder; nothing is uploaded through the browser: a module is a file you place in the modules folder, then add (section 22.4) on a single server,
or restart on, node by node, on a cluster (section 22.1; [CLUSTER_GUIDE.md section 1.10](CLUSTER_GUIDE.md#110-installing-a-module-on-a-cluster)). **Saved work that needs a
module that is not installed** lists the saved items (Build's kinds) kept while the module they use is off or gone. The page is for administrators; the
data is `GET /api/v1/admin/modules` (contract `admin-modules/2`, [API_REFERENCE.md](API_REFERENCE.md#admin--modules-admin-modules2), [KERNEL_AND_MODULES.md section 4.2.2](../architecture/KERNEL_AND_MODULES.md)).

**Admin → Modules in four tabs.** The page is a tab strip over four panels, with a strip of the cluster's nodes above the tiles.

| Tab | What it holds |
|---|---|
| **Installed** | the tiles, the *Nodes disagree* banner, the nodes × modules matrix, the install commands and the saved work that needs a module |
| **Available** | packages found in the module folders that are not part of the set (title, version, file, needs, and whether each can be added or why not), each row with **Add**. It reads `GET /api/v1/admin/modules/available`; **Add** and each module's **Remove from the set** are the actions of section 22.4. On a cluster they answer `409 DRS-1033` in words |
| **Access** | modules × roles: the role each module is granted or denied to, Everyone on or off, and each module's activation policy. It reads `GET /api/v1/admin/modules/access` |
| **Activity** | the module events of the audit log, newest first: who switched what and why |

**Access.** Each module is a row; the columns are its activation policy (section 22.3), **Everyone**, and one per role. A cell says `granted`, `denied` or `-` (no row for that
role); a module with no row at all says *no rows: the default decides* (`drishti.modules.entitlement.default`, section 22.2). Click a cell to open the small form under the table: **Grant**
or **Deny** for a role, **Everyone on** or **Everyone off** for the last column, and a **reason**, which is required. *Apply* sends it to the same Admin API as section 22.2
(`POST /api/v1/admin/modules` with a `grantee`; the page has no second one). A grant also grants the modules the module requires, and those rows turn to `granted` too. A deny names the
modules that require this one once it is applied (they keep their own entitlement; this one stops for that role). Administrators are not affected by a deny. Every change appears at once in
**Activity** as `module-grant` or `module-deny` with its reason. Open consoles learn of it through the live feed (the `modules` event, below), so a person's menus and lists follow at once.

**Live lists.** The server tells every signed-in person's live feed (`GET /api/v1/alerts/stream`) a `modules` event when what they may list changes: a grant or a deny (every person, on every node:
each node tells its own feeds when its ledger learns the row) or a person's own activation (only that person). The console then forgets that person's cached answer on every worker and draws the
page again, instead of waiting for `ui.user_cache_seconds` (10 s). The event carries module ids at most, never anything of a person. On the Access page itself the page is not redrawn under the
administrator's hands. A person's own activation made on another node reaches this node's feeds when that node sees the change; until then the cache window applies.

The **node strip** shows each node with the first characters of its module fingerprint and whether it agrees with the others. A click on a module opens
its **drawer** beside the page: version, origin, content hash, file, where the switch comes from, the parts placed and the problems, and a form to
switch the module on or off **for everyone** with a required reason (kept in the audit log; the switch is an entry of the switch ledger, as in section 22).
The address `?tab=activity` and `?module=external_data` open a tab or a drawer directly. `Admin → Modules → setup` (`/admin/modules/setup`) is the first-run page of an installation with no module: *Place* (copy the
`.dmod` files into the modules folder; the commands are shown), *Add* (the packages the folders hold beyond the set), *Grant* (the Access tab) and *Check* (what each role is given).

**The Shell's first run.** An installation with no module placed or loaded (the framework as shipped) opens an empty Home. An administrator sees *No module
is installed yet*, a button to the setup page and a checklist (Place, Add, Grant, Check); a person sees *Nothing is available to you yet* and a link to My modules.
A step whose server side the server does not answer is marked *Not available on this server yet* and is not a link.

A module that is switched off answers `404` on its pages and API (*Not available*); a module whose file was taken out is unknown (`404`).
Alert rules that use either show *paused · needs module X*; nothing saved is deleted, and the module back, it works again.

**What the console shows of a module.** Its console part (its pages under `/m/<id>/`, menu entries, Home cards, command words, Help
section, AI tools; [DEVELOPER_GUIDE.md section 1.7](DEVELOPER_GUIDE.md#17a-a-modules-console-part)) appears on every console within
`modules.parts_refresh_seconds` (5) of the server's start, and goes when the module is
switched off, removed with `module remove` (section 22.4) or its file taken out and the server restarted: an open page of it is frozen under the notice, Build's lists and Forms' saved searches keep saved Sutras, reports, dashboards, baskets and searches
that use it with a *needs module X* chip (not openable until it is back). A part that carries its own copy of Drishti Elements or of a
vendored library, code, or a template that reaches past the kernel's layouts is refused (not shown anywhere); `GET /api/modules/hosted`
lists what the console hosts, what is gone and what it refused, with the reasons.

## 26. Troubleshooting

**Users, roles and sign-in**

| You see | Why | Do |
|---|---|---|
| *unknown role 'x'* when saving a user | the role does not exist (a typo, or it was deleted) | check Admin → Roles |
| *'author' is a built-in role* | you tried to define a role with a built-in name | pick another name |
| *… is held by [priya]* when deleting a role | someone still has it | remove it from them on the Users page |
| a user cannot open a kind their role lists | the kind's pack is not one of theirs | tick the pack in their user dialog |
| the server does not start: *Schema-validation: missing column …* (PostgreSQL) | the database was changed by hand, or is another application's | point it at Drishti's own database |
| *identity database not reachable yet* in the log | PostgreSQL is down, or the URL, user or password is wrong | check with `psql "postgresql://drishti@host:5432/drishti"` |
| every admin is locked after failed sign-ins | the lockout (15 minutes) | wait, or clear it in the database: `sqlite3 data/identity/drishti.db "UPDATE drishti_user SET failed_attempts=0, locked_until=NULL WHERE username='drishti-dev-admin'"` |
| a user is sent to the sign-in page every few seconds | their account was disabled, deleted or had its password reset (audit: `sessions-ended`), or the console cannot keep a session the server opened (`auth.recheck_seconds`) | check the audit log for the user |
| every admin's password is forgotten | — | restore the identity database from a backup ([section 9.4](#94-back-it-up)) |
| a script's write answers `403 DRS-5002 API tokens only read` | the token has no write scope for that call | make a token with the scope ([section 6](#6-api-tokens)) |

**Lenses**

| You see | Why | Do |
|---|---|---|
| No "Open …" link for a lens named in `drishti.lenses` | its registry lens is not offered (a module it needs is off), it has no file, or the instance runs a lens itself | switch the module on (`config/modules/<module>.yaml`, `DRISHTI_MODULES_<MODULE>_ENABLED` or `POST /api/v1/admin/modules`; restart); the server's log says "lens … is not offered" with the reason |
| A command answers `DRS-1026` or "not available to you" | its function is off (its module off, or Functions) | switch the module or the function on |
| A Home card or chip is missing | its function is off for the person | switch the function or its module on |
| World shows no companies, filings or funds | the external_data module is off | switch it on (`config/modules/<module>.yaml`, `DRISHTI_MODULES_<MODULE>_ENABLED` or `POST /api/v1/admin/modules`; restart) |
| The console still shows the full product | it has not reached the server yet, or the server runs no lens | check `/public/about`; the console follows within `backend.check_seconds` |
| A BI report is missing | its dataset or model is not in `bi.datasets` / `bi.models` | add it there |

**Commands and engines**

| You see | Why | Do |
|---|---|---|
| A command shows the **not active** page, or the API answers `403 DRS-1016` | an administrator turned it off on Functions | turn it on in Functions ([section 20](#20-functions-func-every-command-and-turning-one-on-or-off)) |
| A word answers "… is not running on this server" (`DRS-1020`) | its engine is off on every node | turn it on in Admin → Engines ([section 21.6](#216-admin--engines)) |
| Turning an engine on or off is refused (`DRS-1021`) | another engine needs it, or it needs one that is off | turn both on or off together (**Turn on both**, `--with-needs`, `--with-dependents`) |
| An engine shows `blocked` after a start (`DRS-1022` in the log) | its file turns it on but a need is off | turn the need on |
| The page says a change is recorded but another setting still decides | the switch is set on the command line, as a system property or in the environment (a launch setting, above the switch ledger) | remove that setting, or change it there |
| An edit of an engine file shows "not applied" in History | the switch ledger has an entry for that engine, which decides above the files | switch it in Admin → Engines |
| An engine stays *restart needed* | `memory-lake` and `flight` start only at a server start | restart the server |
| An engine shows *not installed* | its module is off | switch the module on ([section 22](#22-modules-on-or-off)) |
| An engine's pages are missing from the menus for some people | the engine's `opens:` does not name their role | add the role to its `opens:` in the module's `META-INF/drishti/engines.yaml` (the console keeps no copy) |

## 27. AI: model providers and MCP servers

> **Off by default.** The console shows no AI page, menu item or button (no assistant, no
> *Ask about this page*, no AI in BI), and the server's AI layer is **off**: one switch, `drishti.ai.enabled` (`false` as shipped),
> turns all of it on together (the model providers, the MCP client, *Ask about this page* and the BI hooks each also need it). While it
> is off no provider or MCP file is read, no key is asked for and no model is called; Admin → Health says **AI: off**.

The server's AI layer has two parts, both built and both off by default: the **model providers** (27.1: one interface, one file per
provider, seventeen vendor types beside `openai`, `anthropic`, `server` and `mock`) and the **MCP client** (27.2: other servers' tools,
resources and prompts behind Drishti's policy; off until `drishti.mcp.enabled=true`). The pages that use the layer are
[*Ask about this page*](USER_GUIDE.md#about-this-page) and BI's AI hooks
([GOVERNANCE_AND_AI.md](rupaka/GOVERNANCE_AND_AI.md#1-ai-in-bi-report-from-words-ask-the-data-explain-this-number)); the settings are in
[CONFIGURATION.md](../admin/CONFIGURATION.md).

### 27.1 Model providers

Drishti talks to language models through its **own** interfaces. Which vendor, library or endpoint answers is a file in
`config/ai/`, not a decision in a feature. Spring AI (`spring-ai-starter-model-openai`) is an implementation detail behind the
`openai` provider type; no feature sees it. The layer is **off by default** (`drishti.ai.enabled=false`): while off, no
provider file is read and no model is called. The console calls this layer only (section 27.1.8).
MCP servers (tools a model or a feature can call) have a sibling layer: [27.2](#272-the-mcp-client-other-servers-tools-behind-drishtis-policy). Beyond `openai`, `anthropic` and `mock`, seventeen more provider types (Groq, Together, Fireworks, DeepSeek, xAI, OpenRouter, Perplexity, Hugging Face, vLLM, LM Studio, Mistral, any OpenAI-compatible server, Azure OpenAI, Gemini, Cohere, Ollama, AWS Bedrock) come from sajhamcpserver: [section 11](#27111-more-providers-the-way-sajhamcpserver-has-them).

#### 27.1.1 The pieces (Drishti AI, an optional add-on)

The AI layer is its own product, Drishti AI (the `drishti-ai` repository, group `com.ash.drishtiplatform.ai`). The server compiles against its
types-only jar `drishti-ai-api` (package `com.ash.drishtiplatform.ai.api`: the gateway, the two registries, the model factory and the canonical
types) and reaches the implementation through `AiRuntime`, found by ServiceLoader. The implementation jar `drishti-ai` (providers, guards, MCP
client; no controllers) is an add-on: the exec jar carries it by default, `-Ddrishti.ai.skip=true` builds the server without it, and a server
without it starts and answers "AI is not configured". The provider and MCP example files (`*.yaml.example`) ship with the add-on; the folders
`config/ai/` and `config/mcp/` of an install hold the files you copy them to. REST lives in `drishti-server`.

| Type | Role |
|---|---|
| `LlmProvider` | One configured provider: `id()`, `type()`, `capabilities()`, `models()`, `chatModel(name)`, `embeddingModel(name)`. |
| `LlmModel` / `EmbeddingModel` | A model by its logical name: `chat(ChatRequest)` returns a `ChatResponse`; `embed(texts)`. |
| `ChatRequest` / `ChatResponse` | Provider-independent: model reference, system text, messages, tools, temperature, max tokens, JSON mode, timeout; text, tool calls, finish reason, `Usage` (tokens and cost). |
| `Capability` | `chat`, `streaming`, `tool-calls`, `embeddings`, `json-mode`. A model lists what it can do; the gateway refuses a request that needs more (`UNSUPPORTED`). |
| `ProviderFactory` | The extension point: `type()` and `create(ProviderConfig)`. |
| `LlmRegistry` | Providers and models by logical name (`provider/model`, or a bare name only one provider has), health, `reload()`. |
| `LlmPolicy` / `DefaultLlmPolicy` | Hooks before and after every call (section 27.1.4). |
| `LlmGateway` | **The one door features use**: resolve the model, run the policy, apply the timeout, record health. |

A feature calls it like this:

```java
ChatResponse r = gateway.chat(new CallContext(user, roles, "ask"),
        ChatRequest.of("provider/model", systemText, userText, maxTokens, Duration.ofSeconds(15)));
```

Failures are `LlmException` with a kind (`CONFIG`, `NOT_FOUND`, `UNSUPPORTED`, `POLICY`, `RATE_LIMITED`, `TIMEOUT`, `FAILED`); the
message never carries a key, a prompt or an upstream response body.

#### 27.1.2 Provider files

One YAML per provider in `drishti.ai.dir` (`DRISHTI_AI_DIR`, default `./config/ai`), watched and reloaded live like connectors
(`drishti.ai.watch`: `auto` / `poll` / `off`). A bad file is listed with its reason (`GET /api/v1/admin/ai`) and the others still load.
Files ending `.example` are ignored; copy one and drop the suffix. Ready-made: `drishti-ai/config/ai/openai.yaml.example`,
`anthropic.yaml.example`, `mock.yaml.example` (and `server.yaml.example` for the console).

```yaml
type: openai                         # the provider type (the factory); required
enabled: true
base-url: https://api.openai.com
completions-path: /v1/chat/completions
api-key: ${OPENAI_API_KEY}           # an ${ENV_NAME} placeholder ONLY; a literal key is refused and the file does not load
timeout: 60s
retries: 0
default-model: fast                  # used when a call names no model and this is the provider the registry falls to
header: {X-Team: red}                # extra headers; credential-looking ones (auth, key, token, secret) must be ${ENV}
tls: {ca-file: /etc/drishti/ca.pem}  # the shared tls.* keys; https:// trusts the JVM's authorities unless told otherwise
proxy:                               # optional outbound HTTP proxy (see "Outbound proxy" below); `proxy: none` goes direct
  url: http://proxy.corp.example:3128
  username: svc-drishti
  password: ${PROXY_PASSWORD}   # ${ENV} only; a literal is refused and the file does not load
  no-proxy: [localhost, .corp.example]
models:
  - name: fast                       # logical name: what features and policy refer to
    id: gpt-4o-mini                  # the provider's own id
    max-tokens: 400
    temperature: 0.2
    capabilities: [chat, tool-calls, json-mode]
    cost-per-1k-input: 0.00015       # drives Usage.cost, audit and the daily cost limit
    cost-per-1k-output: 0.0006
```

The provider name is the file name without its extension (or `name:`). A model is referred to as `provider/model` (for example
`openai/fast`); a bare name works when only one provider has it. The registry default is `drishti.ai.default-model`
(`DRISHTI_AI_DEFAULT_MODEL`), else the only chat model there is.

##### 27.1.2.1 Outbound proxy

A site that reaches the model endpoint only through a forward proxy puts a `proxy:` block in the provider file (`url`, `username`, `password` as `${ENV}`, `no-proxy`, `enabled`), or
sets the site default once: `drishti.http.proxy.*` on the server, `DRISHTI_HTTP_PROXY_URL` and friends in the console. `proxy: none` in a file goes direct whatever the site says.
`http://` and `https://` endpoints both go through an `http://` proxy; an https endpoint is tunnelled with `CONNECT`, so `tls.*` (a private CA, a client certificate) still applies to the
endpoint itself. OpenAI-compatible and Anthropic providers use it on the server (the JDK HTTP client) and in the console (`httpx`). A literal `proxy.password` refuses the file without
repeating it; a wrong proxy login is reported as a failure of the call without the password. Everything is in [DATA_GUIDE.md, the outbound proxy](DATA_GUIDE.md#proxy-9-the-console-ai-and-mcp-clients). Tested in
`AiProxyTest` against a fake proxy on loopback. The status call does not show the proxy.

##### 27.1.2.2 A provider that cannot be set up is retried

A file that is well formed can still give a provider that cannot be built (its type is not installed, a setting the type needs is
wrong, an `${ENV}` key is not set). It is listed by `GET /api/v1/admin/ai` as **ERROR** and **tried again by itself**: after `drishti.retry.ai.initial`
(5 s), then twice as long each time, never longer than `drishti.retry.ai.max` (5 min), with jitter. The row says
*failed - next retry in 20 s (attempt 3)* and the last error; an error that retrying cannot fix (a missing key, an unknown type, three
refusals in a row) is retried only every `max`. A provider that was built is not tested until a call is made: if a call fails it
shows **DOWN** until the next call goes through (every call is attempted afresh; there is no circuit breaker that holds calls back).
A file that cannot be read (bad YAML, a literal key) is read again at every look at the folder (`drishti.ai.poll-ms`), so it clears the moment it is fixed.
**Retry now** (`POST /api/v1/admin/retry/ai`, admin, audited as `ai-retry-now`; an API token needs the `packs:admin` scope) builds
every failing provider at once. Failures are logged and audited on attempts 1, 2, 4, 8, ... (`ai-retry-failed`) and a recovery always
(`ai-recovered`). Settings: [CONFIGURATION.md](../admin/CONFIGURATION.md#retry-settings), `drishti.retry.*` and `drishti.retry.ai.*`.

##### 27.1.2.3 Types shipped

| `type` | Backed by | Settings beyond the common ones |
|---|---|---|
| `openai` | Spring AI 1.0.3 (`OpenAiApi`, `OpenAiChatModel`, `OpenAiEmbeddingModel`) over the JDK HTTP client | `base-url`, `completions-path`, `embeddings-path`, `header.*`, `retries`. Works with Azure OpenAI, vLLM, Ollama's OpenAI endpoint, LiteLLM, company gateways. Chat, tool calls, JSON mode, embeddings. |
| `anthropic` | the JDK HTTP client (the former Ask provider, ported) | `base-url`, `messages-path`, `anthropic-version`, `header.*`. Spring AI's Anthropic starter is **not** used: one HTTP stack, one TLS module. |
| `mock` | nothing | section 27.1.6 |

Spring AI's own auto-configuration is switched off in `application.yaml` (`spring.ai.model.chat: none`, ...): Drishti builds
the clients from the provider files, and nothing starts without a key. Spring AI 1.0.x is compiled for Java 17, so the
enforcer rule `enforce-bytecode` (`maxJdkVersion 25`) passes.

#### 27.1.3 Add a provider in 30 minutes

1. **Write the class** (10 minutes). Extend `BaseProvider` (it reads the model list from the file) and implement `chatModel`
   (and `embeddingModel` if you can):

   ```java
   public final class AcmeProvider extends BaseProvider {
       AcmeProvider(ProviderConfig c) { super(c, Set.of(Capability.JSON_MODE)); }

       @Override public Optional<LlmModel> chatModel(String name) {
           return find(name, false).map(info -> new LlmModel() {
               public ModelInfo info() { return info; }
               public ChatResponse chat(ChatRequest r) {
                   // call Acme with config.baseUrl(), config.apiKey(), info.id(), maxTokens(r, info, 1024), systemText(r), r.messages()
                   // map failures to LlmException(Kind.FAILED / TIMEOUT, "message without keys or prompts")
                   return new ChatResponse(text, List.of(), info.id(), "stop", new Usage(in, out, info.cost(in, out)));
               }
           });
       }

       public static final class Factory implements ProviderFactory {
           public String type() { return "acme"; }
           public LlmProvider create(ProviderConfig c) { return new AcmeProvider(c); }
       }
   }
   ```
2. **Register it** (1 minute): either list `com.example.AcmeProvider$Factory` in
   `META-INF/services/com.ash.drishtiplatform.ai.ProviderFactory` (a jar on the server's class path is enough), or declare the factory as a
   Spring `@Bean`.
3. **Write the file** (2 minutes): `config/ai/<name>.yaml` (here `acme.yaml`; the shipped providers are `config/ai/*.yaml.example`) with `type: acme`, `base-url`, `api-key: ${ACME_KEY}` and the models.
   Anything extra you need goes in the file under your own keys; read it with `config.setting("key", default)` (nested maps are
   flat: `a.b.c`, lists `a.0.b`).
4. **Test it** (15 minutes) with the `StubServer` pattern from `drishti-ai/java/drishti-ai/src/test/.../StubServer.java` (a loopback HTTP server, no
   network) and the `mock` provider for everything that sits above you. Then `GET /api/v1/admin/ai` shows your provider and
   `POST /api/v1/admin/ai/test` sends one real call.

The console needs nothing: it calls the server's layer only.

#### 27.1.4 Policy

`drishti.ai.policy.*` (Admin does not edit these; they are configuration):

| Setting | Meaning |
|---|---|
| `mask-redacted` (true) | Fields named in `drishti.security.redact` are masked in every prompt: `salary: 90000` becomes `salary: •••` (also `name=value` and `"name":"value"`). This is in addition to the masking a page already applied. |
| `mask-patterns` | Extra regular expressions replaced by `•••` in every prompt (card numbers, ...). |
| `audit` (true) | One access-log row per call, action `ai`: user, feature, `provider/model`, prompt and answer sizes, tokens, outcome, milliseconds. **Never the prompt or the answer.** |
| `per-user-per-minute`, `per-user-per-day` | Call limits (0 = none); `features.<feature>.per-user-per-minute` overrides per feature. `RATE_LIMITED` (HTTP 429, DRS-4017). |
| `cost-per-user-per-day` | Stops further calls once a user's cost (from the models' `cost-per-1k-*` prices) reaches it; the refusal says the limit, what the user spent and what to change. The call that crosses the limit completes; the next one is refused. |
| `features.<feature>.roles` | Roles allowed to use a feature; empty or absent = every signed-in user. `POLICY` (HTTP 403, DRS-4018). |

Feature names: `ask`, `admin-test`, and `api:<name>` for callers of `POST /api/v1/ai/chat` (the prefix stops an API caller posing as a
built-in feature). Replace the whole policy by providing your own `LlmPolicy` bean.

#### 27.1.4.1 The model for Ask (GenUI)

Ask in the command bar uses one OpenAI-compatible provider file (`drishti-ai/config/ai/ask_model.yaml.example`) and the policy feature `genui`. Turning it on,
connecting the model, the limits, the cost cap, the audit and the prompt card are in [GENUI_GUIDE.md](GENUI_GUIDE.md#3-connecting-a-model).

#### 27.1.5 REST

| Call | Who | What |
|---|---|---|
| `GET /api/v1/admin/ai` | admin | on/off, folder, provider types, providers with health, models, file errors, MCP servers. |
| `GET /api/v1/admin/mcp/{server}/tools` | admin | an MCP server's tools ([27.2](#272-the-mcp-client-other-servers-tools-behind-drishtis-policy)). |
| `POST /api/v1/admin/ai/test` `{model?, prompt?}` | admin | a real call through the policy; audited (`ai-test`); token scope `ai:admin`. |
| `GET /api/v1/ai/models` | signed in | the models features may name. |
| `POST /api/v1/ai/chat` `{model?, system?, messages? \| prompt?, temperature?, maxTokens?, jsonMode?, timeoutSeconds?, feature?}` | signed in | the feature-facing API (used by the console's `server` provider); token scope `ai:use`. |

Errors: DRS-4015 off (404), DRS-4016 failed (502) or slow (504), DRS-4017 over a limit (429), DRS-4018 policy (403), DRS-4019 unknown
model, provider or server (404). Health in that answer comes from configuration and from the calls seen: `OFF`, `ERROR` (the file
or its type failed), `UNKNOWN` (no call yet), `UP`, `DOWN` (the last call failed). No probe is sent on its own; **Test** sends one.

#### 27.1.6 The mock provider

`type: mock` (server and console): deterministic, no network, so features and tests run end to end without a real model. Settings
under `mock:`: `reply` (fixed text; omit to echo `echo: <last user message>`), `latency-ms`, `fail` (every call fails), `fail-every`
(every Nth), `dimensions` (embedding size), and `rules` (the first whose regex is found in the last user message applies:
`reply`, `tool` + `tool-args` for a tool-call script, `error`, `latency-ms`). Usage is characters / 4, priced by the model's
`cost-per-1k-*`, so limits and audit can be exercised. `drishti-ai/config/ai/mock.yaml.example` is a complete file.

#### 27.1.7 Ask on the AI layer

Ask about this page ([RACHANA_REFERENCE.md](RACHANA_REFERENCE.md#about-this-page-the-design-of-context-help)) builds its prompt and calls the gateway with feature `ask`.
Point it at a model with `drishti.explain.ask.model: <provider>/<model>`. The original settings (`endpoint`, `api`, `api-key`) are
**deprecated but unchanged in behaviour**: they become provider `ask` (with the endpoint split into `base-url` and path), work even
when `drishti.ai.enabled` is false, and log a warning at start. A provider file may not be named `ask` while they are set.

##### 27.1.7.1 BI uses (stage 2 of Rūpaka)

Seven features use the layer through `LLMFactory.model(...)` ([27.1.10](#27110-one-design-in-two-languages-the-sajhamcpserver-abstractions)): **`bi-draft`** (report from words), **`bi-ask`**
(ask the data), **`bi-explain`** (the narrative of "explain this number", only when `drishti.rupaka.ai.values` is `aggregates`), **`bi-suggest`** (the designer copilot's visuals, wells and filters),
**`bi-explain-checks`** (the Check panel's problems in plain words), **`bi-helper`** (the dataset helper's relationships, measures and column descriptions) and **`subscription-narrative`** (the written
summary at the top of a subscription's email, made **as the recipient** from their own unmasked figures, only in `aggregates` mode). Each is a feature name for the policy (section 27.1.4), so masks,
per-feature roles and limits, the cost limit and the audit row apply; each runs under the caller's identity and sends the dataset **model** (names, types, descriptions) and the person's words,
never a row. Point them at a model with `drishti.rupaka.ai.model`. Details, settings, errors (`DRS-4020`: an answer that cannot be used) and tests: [GOVERNANCE_AND_AI.md section 29](rupaka/GOVERNANCE_AND_AI.md#1-ai-in-bi-report-from-words-ask-the-data-explain-this-number).

#### 27.1.8 The console

The console calls no model and no MCP server itself ([THIN_CONSOLE_DESIGN.md](../architecture/THIN_CONSOLE_DESIGN.md)): keys,
policy, masking, limits and audit have one home, the server. Console features call the console's `POST /api/ai/chat` (JSON only, signed
in, feature `console:<name>`), which passes the call to the server's `POST /api/v1/ai/chat` as the person. `GET /api/v1/admin/ai` answers for the server's layer: on or off, providers with health and models, MCP servers (their tools one server at a time) and the AI tools the hosted modules describe. `POST /api/v1/admin/ai/test` makes one live call to a provider's model on the server (audited there), and `POST /api/v1/admin/retry/ai` asks the server to try again what failed. A site that configured a provider
only on the console moves the file to the server's `config/ai` (the same format).

#### 27.1.9 Tests

`drishti-ai`: `AskModelContractTest` (the Ask model: a provider file through the registry, the policy and `LLMFactory` against a fake OpenAI-compatible server: request, key, usage and cost, tool call, 401/429/500, timeout, the cost cap refusing in words, feature limit and roles, prompt mask, no provider = no model), `AiProxyTest` (the proxy: credentials from the environment, the site default, `proxy: none`, no-proxy, a literal password refused), `LlmLayerTest` (mock, files, registry and reload, a stub OpenAI-compatible server incl. headers, cost and error
handling, a stub Anthropic server, policy), `McpLayerTest`. `drishti-server`: `AiApiTest` (REST end to end with the mock),
`AskEndToEndTest` and friends (Ask on the layer, incl. the legacy settings), `AskOffByDefaultTest`. None touches a network beyond
loopback. The providers of section 27.1.11 have their own tests ([27.1.11.10](#2711110-tests)).

#### 27.1.10 One design in two languages: the sajhamcpserver abstractions

The AI layer exposes the **same abstractions as the user's other project, sajhamcpserver** (`sajha/ai/llm/`), in Java (`drishti-ai`, package
`com.ash.drishtiplatform.ai.llm`), so that code written against one reads like code written against the other. sajhamcpserver is the model; nothing is imported from it. Two things differ on purpose: the
extension field of a request and a response is **`drishti`** (sajhamcpserver's is `sajha`), and the Java names are the Python names in camelCase.

**Layers.** Under the abstractions the *wire* providers are unchanged (`openai` through Spring AI, `anthropic`, `mock`, and in the console `server`): they speak the small request and response types of the
earlier layers (`ChatRequest`, `ChatResponse`) and carry the HTTP, TLS and proxy code. `ProviderBase` implements `LLMProvider` over a wire provider and translates in one place
(`Convert`). The provider file format (`config/ai/<name>.yaml`) is **unchanged**; `from_settings` takes the same block as a map.
The policy (masks, audit, limits, feature roles: section 27.1.4) is applied by `GovernedModel`, which `LLMFactory.model()` hands out; so both the old `LlmGateway.chat` and the new `LLMModel`
calls pass the same policy and count in the same health.

| sajhamcpserver (Python) | Java (`com.ash.drishtiplatform.ai.llm`) | Role |
|---|---|---|
| `LLMModel` | `LLMModel` | one model: `info`, `chat_completions_create` / `chatCompletionsCreate`, `achat_completions_create` / `achatCompletionsCreate`, `chat_completions_stream` / `chatCompletionsStream`, `achat_completions_stream` / `achatCompletionsStream`, `embeddings_create` / `embeddingsCreate`, `aembeddings_create` / `aembeddingsCreate` |
| `LLMProvider` | `LLMProvider` | `from_settings`, `active`, `models`, `model(name, kind)`, `chat_model(model_id, **options)`, `embedding_model`, `health`, `describe_config`, `close` (camelCase in Java; `from_settings` is `LLMProviderFactory.fromSettings`, found by type in `LLMProviders.fromSettings`, because a Java interface cannot require a static) |
| `ChatModel`, `EmbeddingModel` | `ChatModel`, `EmbeddingModel` | base classes: implement `_create` / `_acreate` (Java `create`) or `_embed` / `_aembed` (Java `embed`); streaming is emulated from one completion |
| `ProviderBase` | `ProviderBase` | `LLMProvider` over a wire provider |
| `ChatCompletionRequest`, `ChatCompletion`, `ChatCompletionChunk` | same | OpenAI Chat Completions, typed (`coerce` builds a request from keyword fields; Java: `ChatCompletionRequest.coerce(map)`) |
| `EmbeddingsRequest`, `EmbeddingsResponse`, `EmbeddingData`, `EmbeddingsUsage` | same | OpenAI Embeddings |
| `ChatMessage`, `ToolCall`, `FunctionCall`, `ToolDefinition`, `FunctionDefinition`, `ResponseFormat`, `CompletionUsage`, `Choice`, `ChoiceDelta`, `ChunkChoice` | nested in `Canonical` | the parts |
| `DrishtiRequest` (`context`, `trace_id`, `input_purpose`), `ResponseDrishti` (`provider`, `qualified_model`, `cost_usd`, `cached`, `latency_ms`, `trace_id`) | `DrishtiRequest`, `ResponseDrishti` | the extension fields; `context` is the caller (`CallContext`) the policy decides on |
| `ModelInfo` (`id`, `provider`, `kind`, `capabilities`, `display_name`, `source`, `qualified_id`), `ModelCapabilities`, `HealthStatus` | same | catalogue entry; capability costs are per million tokens |
| `register_provider`, `registered_providers`, `provider_class`, `load_class` | `LLMProviders.register`, `.registered`, `.fromSettings` | the provider-type registry (the shipped types are registered at start) |
| `LLMFactory.model(name, *, kind, context)` -> `GovernedModel`, `.provider(name)`, `.provider_names()`, `.provider_types()` and the six passthrough calls | `LLMFactory.model(name, kind, context)`, `.provider`, `.providerNames`, `.providerTypes` and the passthroughs | the one door application code uses; policy applied |
| `LLMError` and `RateLimited`, `ProviderUnavailable`, `AuthenticationFailed`, `ContextTooLong`, `ContentFiltered`, `UnsupportedFeature`, `ModelFailed`, `InvalidRequest`, `PolicyDenied`, `BudgetExceeded`, `NoModelAvailable`, `ConfigurationError` | `LlmException` with `Kind` | each Python class has a `kind` equal to the Java `Kind`: `FAILED`, `UNSUPPORTED`, `NOT_FOUND`, `POLICY`, `RATE_LIMITED`, `TIMEOUT`, `CONFIG` |
| `BaseMCPTool` | `BaseMcpTool` | the tool base class: `execute`, `get_input_schema`, `get_output_schema` (abstract), `validate_arguments`, `execute_with_tracking`, `get_metrics`, `to_mcp_format`, `load_from_config`, `enable` / `disable` ([27.2](#272-the-mcp-client-other-servers-tools-behind-drishtis-policy) section 27.1.7) |

```python
factory = request.app.state.ai.llm                                   # an LLMFactory over the console's gateway and policy
model = factory.model("default", context=CallContext(user, roles, "my-feature", ident))
completion = await model.achat_completions_create(messages=[{"role": "user", "content": "hello"}])
completion.text, completion.usage.total_tokens, completion.drishti.cost_usd
```

```java
LLMModel model = factory.model("default", "chat", new CallContext(user, roles, "my-feature"));
ChatCompletion c = model.chatCompletionsCreate(ChatCompletionRequest.of("default", "be brief", "hello"));
c.text(); c.usage().totalTokens(); c.drishti().costUsd();
```

**What differs from sajhamcpserver, honestly.** Streaming is **emulated** (a completion cut into role, text and finish chunks; the signatures are final, the wire providers do not stream); the
canonical request fields beyond those in `ChatCompletionRequest` (images, logprobs, ...) are not carried to the wire providers; Python's `**options` of `chat_model` and Java's options map are accepted
and ignored; the fallback, cache, budget and breaker layers of sajhamcpserver's `Governor` are not built (Drishti's policy is section 27.1.4). The registry, factory and settings are the same shape; the layered
environment overrides (`SAJHA_AI_*`) are Drishti's own `DRISHTI_AI_*` and the provider files.

**Tests.** One shared scenario file, `drishti-ai/java/drishti-ai/src/test/resources/contract/llm_contract.json` (catalogue, chat, tool call, a scripted failure, a stream, embeddings, refusals), is run against the mock
by `LLMContractTest`; `BaseMcpToolTest` covers the tool base.

#### 27.1.11 More providers, the way sajhamcpserver has them

Seventeen provider types sit beside `openai`, `anthropic`, `server` and `mock`, mirroring `sajha/ai/llm/providers/*.py` of sajhamcpserver: the type names, the settings (sajha's `snake_case` fields are
`kebab-case` keys of the provider file), the model catalogue and the presets. They sit on the same abstractions (section 27.1.10), in **both** languages, behind the same policy (masks, audit,
limits, roles, labels-only: section 27.1.4). **Every one is off until you copy its example from `config/ai/<type>.yaml.example` to `config/ai/<name>.yaml`, set `enabled: true`** and
`drishti.ai.enabled=true`.

| `type:` | Vendor and API | Server (Java, `com.ash.drishtiplatform.ai`) |
|---|---|---|
| `groq`, `together`, `fireworks`, `deepseek`, `xai`, `openrouter`, `perplexity`, `huggingface`, `vllm`, `lmstudio`, `mistral`, `openai_compatible` | OpenAI Chat Completions | `OpenAiCompatProvider` | `openai_compat.py` |
| `azure_openai` | Azure OpenAI: api key, bearer or Microsoft Entra ID | `AzureOpenAiProvider`, `EntraTokenSource` |
| `gemini` | Google Gemini API (AI Studio) | `GeminiProvider` |
| `cohere` | Cohere v2 | `CohereProvider` |
| `ollama` | a local Ollama server, no key | `OllamaProvider` |
| `bedrock` | Amazon Bedrock: Converse, InvokeModel, ListFoundationModels | `BedrockProvider` (AWS SDK v2) |

**What every one of them does.**

* **Chat** with text turns, a system text, tools (OpenAI-style `tool_calls` mapped to and from the vendor's shape), JSON mode, temperature and the max-token limit; **embeddings** where the API has them
  (OpenAI-compatible, Azure, Gemini, Cohere, Ollama, Bedrock); the cost of a call from the catalogue prices.
* **Streaming** is the layer's emulation (section 27.1.10): the signature is final, the wire call is one request.
* **Model listing.** `models()` is the catalogue (`ai/llm_catalog.json`, mirrored from sajha's `catalog.py`, prices per million tokens) plus the file's `models:`; a file model with the same name wins, and
  `catalogue: false` keeps only the file's. `liveModels()` asks the endpoint what it serves now and returns the ones not already listed, with source `live`: `GET /models`
  for the keyless OpenAI-compatible servers (`vllm`, `lmstudio`, `openai_compatible`; `live-models: true` turns it on for others), `/api/tags` for Ollama, `/v1beta/models` for Gemini, `/v1/models` for Cohere,
  `ListFoundationModels` for Bedrock. A vendor's new model id is a line in `models:`, never a code change. A logical name is the id with characters outside `A-Za-z0-9._-` replaced by `_`
  (`openai/gpt-oss-20b` is `openai_gpt-oss-20b`); `groq/llama-3.3-70b-versatile` addresses a model as `<provider>/<logical name>`.
* **Health.** `health()` never calls the network: it is *down* for `enabled: false` and for a missing key, credential or region (with the variable to set), else *ok*; once a certificate given by `tls.*` is
  less than 30 days from expiry the text carries the sentence of [DATA_GUIDE.md section 10](DATA_GUIDE.md#109-certificate-expiry). `probe()` (Python also `aprobe()`) makes one cheap live call (the model list; Ollama
  `/api/tags`) and answers the same shape; Admin shows both.
* **`describe_config()`** shows the file with every secret as `********` (the key, `header.*` credentials, `proxy.password`, `aws-*`, `client-secret`, `tls.*` passwords); the file's other settings are shown as written.
* **Keys only as `${ENV}`.** `api-key`, `aws-access-key-id`, `aws-secret-access-key`, `aws-session-token`, `client-secret` and the `tls.*` passwords accept an `${ENV_NAME}` placeholder or nothing; a literal is
  refused at load, naming the setting. When `api-key` is left out, a preset reads the vendor's own variable (the table below).
* **Proxy.** The shared `proxy.*` block (or the site default) applies to every call, an `https://` target tunnelled with CONNECT: [DATA_GUIDE.md, the outbound proxy](DATA_GUIDE.md#outbound-http-proxy-for-connectors-ai-providers-and-mcp-servers).
* **TLS.** The shared `tls.*` block of the connectors applies to every provider type (section 27.1.11.9).
* **Errors** name the cause and never carry the response body: HTTP 401/403 `(authentication failed ...)`, 404 `(not found: check base-url, the path and the model id)`, 429 kind `RATE_LIMITED`, a slow
  endpoint kind `TIMEOUT`, anything else `FAILED`. `retries: n` tries again after a 5xx, a 429 or a connection failure.

##### 27.1.11.1 OpenAI-compatible presets

A preset is a base URL, a key variable and a catalogue; the code is the same. `openai_compatible` has none of them: give `base-url`.

| `type:` | Default `base-url` | Key read from (when `api-key` is left out) | Needs a key | Embeddings |
|---|---|---|---|---|
| `groq` | `https://api.groq.com/openai/v1` | `GROQ_API_KEY` | yes | no |
| `together` | `https://api.together.xyz/v1` | `TOGETHER_API_KEY` | yes | yes |
| `fireworks` | `https://api.fireworks.ai/inference/v1` | `FIREWORKS_API_KEY` | yes | yes |
| `deepseek` | `https://api.deepseek.com/v1` | `DEEPSEEK_API_KEY` | yes | no |
| `xai` | `https://api.x.ai/v1` | `XAI_API_KEY` | yes | no |
| `openrouter` | `https://openrouter.ai/api/v1` | `OPENROUTER_API_KEY` | yes | no |
| `perplexity` | `https://api.perplexity.ai` | `PERPLEXITY_API_KEY`, `PPLX_API_KEY` | yes | no |
| `huggingface` | `https://router.huggingface.co/v1` | `HF_TOKEN`, `HUGGING_FACE_HUB_TOKEN` | yes | no |
| `vllm` | `http://localhost:8000/v1` | `VLLM_API_KEY` | no | yes |
| `lmstudio` | `http://localhost:1234/v1` | `LMSTUDIO_API_KEY` | no | yes |
| `mistral` | `https://api.mistral.ai/v1` | `MISTRAL_API_KEY` | yes | yes (`mistral-embed`) |
| `openai_compatible` | none (required) | `api-key` only | no | yes |

```yaml
# config/ai/fast.yaml
type: groq
enabled: true
api-key: ${GROQ_API_KEY}
timeout: 60s
default-model: llama-3.3-70b-versatile
models:                                  # optional: add to or override the catalogue
  - {name: gpt-oss, id: openai/gpt-oss-20b, capabilities: [chat, tool-calls, json-mode], cost-per-1k-input: 0.000075, cost-per-1k-output: 0.0003}
```

Settings: `base-url`, `completions-path` / `chat-path` (`/chat/completions`), `embeddings-path` (`/embeddings`), `max-tokens-param` (`max_tokens`; `max_completion_tokens` for a server that wants it; Mistral
declares `max_tokens`), `live-models`, `models-path` (`/models`), `header.<Name>` (extra headers; a credential as `${ENV}`), `retries`, `proxy.*`, `tls.*`. A request goes to
`POST {base-url}/chat/completions` with `Authorization: Bearer <key>`:

```json
{"model": "llama-3.3-70b-versatile", "messages": [{"role": "user", "content": "ping"}], "max_tokens": 1024, "stream": false}
```

Built: chat, tools, JSON object mode, embeddings, model list. Not built (the layer's request type does not carry them): `tool_choice` and the vendor spellings of it (`tool-choice-required`),
`seed`, `parallel_tool_calls`, `reasoning_effort`, `strict` JSON schemas, images.

##### 27.1.11.2 Azure OpenAI

```yaml
# config/ai/azure.yaml
type: azure_openai
enabled: true
base-url: https://my-resource.openai.azure.com        # also AZURE_OPENAI_ENDPOINT
api-style: v1                                          # v1: /openai/v1/chat/completions, the deployment as "model"
auth: api_key                                          # api_key: the api-key header | bearer | entra
api-key: ${AZURE_OPENAI_API_KEY}
deployments:                                           # model id: deployment name; each is also a model of this provider
  gpt-4o: my-gpt4o-deployment
  text-embedding-3-small: my-embedding-deployment
```

`api-style: deployments` addresses `/openai/deployments/<deployment>/chat/completions?api-version=<api-version>` (`api-version` defaults to 2024-10-21). The limit is sent as
`max_completion_tokens`. **Microsoft Entra ID** (`auth: entra`): `tenant-id`, `client-id`, `client-secret: ${AZURE_CLIENT_SECRET}` (the client-credentials grant) or `federated-token-file` (workload identity, the
grant with a client assertion); `entra-mode: auto | client_secret | workload_identity`, `entra-scope` (`https://cognitiveservices.azure.com/.default`), `entra-authority`
(`https://login.microsoftonline.com`). The token is cached until a minute before it expires and is fetched through the provider's own proxy and TLS settings. **Built in both languages without an SDK; managed identity
(the instance metadata endpoint) is not built**, and a file that asks for it (`entra` with no secret and no federated file) is *down* with that sentence. Azure has no model-list call every key may make: the models
are the `deployments` (and `models:`).

##### 27.1.11.3 Gemini

```yaml
# config/ai/gemini.yaml
type: gemini
enabled: true
api-key: ${GEMINI_API_KEY}              # GEMINI_API_KEY or GOOGLE_API_KEY is also read when this line is left out
```

`POST {base-url}/v1beta/models/<id>:generateContent` with `x-goog-api-key`; embeddings by `:batchEmbedContents` (`embedding-task-type`, default `RETRIEVAL_DOCUMENT`). `schema-mode: json_schema`
sends tool schemas as `parametersJsonSchema`; `openapi` sends the OpenAPI subset as `parameters`. `api-version` (v1beta), `base-url` (also `GEMINI_BASE_URL`). **Vertex AI (`platform: vertex`) is not built**
and is refused at load.

##### 27.1.11.4 Mistral

`type: mistral` is the OpenAI-compatible provider with Mistral's declarations (`max_tokens`, key `MISTRAL_API_KEY`, `mistral-embed`). Copy `drishti-ai/config/ai/mistral.yaml.example`; the settings are those of 11.1.

##### 27.1.11.5 Cohere

```yaml
type: cohere
enabled: true
api-key: ${COHERE_API_KEY}              # COHERE_API_KEY or CO_API_KEY is also read when this line is left out
```

`POST /v2/chat` and `/v2/embed` with a bearer key (`chat-path`, `embed-path`, `embedding-input-type` default `search_document`); the model list is `GET /v1/models`. The `document` tool-result format is not built.

##### 27.1.11.6 Ollama

```yaml
type: ollama
enabled: true
base-url: http://localhost:11434         # also OLLAMA_HOST; a bare host:port gets http://
timeout: 300s                            # a model that is not loaded yet is slow to answer
options: {top_k: 40}
```

No key. `POST /api/chat` (`stream: false`; tool-call ids are made up as `call_<n>`), `/api/embed`; `options.<name>` (any runtime option), `num-ctx`, `keep-alive`, `think`. An optional `api-key` is sent as a bearer
token, for a proxy in front of Ollama. `live_models()` lists what is pulled (`/api/tags`); `probe()` says `http://host:11434: 2 model(s) pulled`, or that it is not answering, without raising. `/api/show` capability
detection is not built: declare `capabilities` in `models:`.

##### 27.1.11.7 AWS Bedrock

Built in **both** languages on the AWS SDKs, so the whole AWS credential chain works: environment keys, a shared-credentials `profile`, SSO, container and instance roles, web identity (IRSA). Java uses the
SDK v2 modules `bedrockruntime` and `bedrock` (with the JDK's HTTP clients only, as the S3 connector does: no Netty); Python uses `boto3` (in `requirements.txt`).

```yaml
# config/ai/bedrock.yaml
type: bedrock
enabled: true
region: us-east-1                        # also AWS_REGION / AWS_DEFAULT_REGION
# profile: my-profile                    # else the default chain
# aws-access-key-id: ${AWS_ACCESS_KEY_ID}
# aws-secret-access-key: ${AWS_SECRET_ACCESS_KEY}
# aws-session-token: ${AWS_SESSION_TOKEN}
default-model: anthropic.claude-sonnet-5-5
```

Chat is the **Converse** API (`POST /model/<id>/converse`, system, messages, `inferenceConfig`, `toolConfig`); embeddings are **InvokeModel** (`/model/<id>/invoke`: Titan `inputText`, one call per text; Cohere Embed
`texts`); the live list is `ListFoundationModels`. Settings: `region`, `profile`, the three `aws-*` keys as `${ENV}`, `base-url` (an endpoint override: a VPC endpoint, or a fake in a test), `control-url` (the
same for the model list), `embedding-input-type`, `timeout`, `retries` (SDK standard retries), `proxy.*`, `tls.*`. Every request is signed with SigV4 by the SDK (the tests check the `Authorization` header's
`AWS4-HMAC-SHA256 Credential=<key>/<date>/<region>/bedrock/aws4_request`, the date and the session token). Not built: guardrails, `additional-model-request-fields`, the `document` and image content blocks,
and `tls.verify-hostname: false` (both AWS clients always check the name; the file is refused with that reason).

##### 27.1.11.8 Keys, environment variables and what `describe_config()` shows

```json
{
  "name": "fast",
  "type": "groq",
  "enabled": true,
  "baseUrl": "https://api.groq.com/openai/v1",
  "apiKey": "********",
  "timeoutSeconds": 60.0,
  "defaultModel": "llama-3.3-70b-versatile",
  "models": ["llama-3.3-70b-versatile", "llama-3.1-8b-instant", "..."],
  "settings": {"catalogue": "true", "header.Authorization": "********", "header.X-Team": "red",
               "proxy.password": "********", "proxy.url": "http://proxy.corp:3128", "proxy.username": "svc"},
  "tls": []
}
```

With the key variable unset, `health()` says `down` and what to set (captured): `{'status': 'down', 'detail': 'no api key: set GROQ_API_KEY (or api-key: ${ENV_NAME})'}`.

##### 27.1.11.9 TLS: the same block as the connectors

Every provider type (and the console's MCP client) reads the connectors' `tls:` block ([DATA_GUIDE.md section 10](DATA_GUIDE.md#10-tls-and-the-outbound-proxy) is the reference; in a provider file `tls:` is flattened to `tls.*` as everywhere):
trust (`ca-file` as a PEM file or the PEM text, `truststore`, `trust-jvm-default`), a client identity for mutual TLS (`cert-file` + `key-file` + `key-password`, or `keystore`), `protocols`, `cipher-suites`,
`verify-hostname` (on by default), `insecure-trust-all` (refused unless `DRISHTI_ALLOW_INSECURE_TLS=true`). Passwords are `${ENV}` placeholders or `...-password-file`, never literals. A `tls.*` key against an
`http://` address is an error at load, never a silent downgrade. Through an HTTP proxy the same settings hold (CONNECT tunnel, TLS end to end). The expiry of every certificate given is read at start and shown in
`health()` and `describe_config()["tls"]` (`GET /api/v1/admin/ai`) as the connectors show it.

```yaml
type: vllm
base-url: https://llm.example.org:8443/v1
tls:
  ca-file: /etc/drishti/tls/ca.pem
  cert-file: /etc/drishti/tls/drishti.pem        # mutual TLS
  key-file: /etc/drishti/tls/drishti.key
  key-password-file: /run/secrets/drishti-key-password
```

Differences by language and type, honestly: the **server** reads the full set (PEM, PKCS12, JKS, all keys). The **console** reads PEM and **PKCS12** (a JKS store is refused with the `keytool -importkeystore` command that
converts it), `protocols` as `TLSv1.2` / `TLSv1.3`, `cipher-suites` in OpenSSL names, and `trust-jvm-default` means the system's authorities. **Bedrock** takes the CA, the truststore and the client identity (both
SDKs accept a trust and key manager or a bundle) but not `verify-hostname: false` or `protocols`. Hostname verification uses the address you connect to, so a private-CA certificate needs it as a SAN.

##### 27.1.11.10 Tests

No test touches a network beyond loopback.

* Per provider, in both languages, against a fake server that speaks that API (`drishti-ai/java/drishti-ai/src/test/java/com/ash/drishtiplatform/ai/FakeLlmServer.java`, `drishti-console/tests/llm_fakes.py`; the same rules: the last user text is
  echoed, `weather` asks for the tool, `boom` is 500, `limit` is 429, `slow` sleeps): the request (path, auth header, body fields), a reply with usage and cost, a tool call, embeddings, the model list, 401, 429,
  500 (the body never appears in the message), a timeout, retries, health, masking, the proxy, Azure's three auth modes and both address styles, Bedrock's SigV4 header and session token. `HttpProvidersTest`.
* The **shared contract** `llm_contract_http.json` (catalogue, chat, tool call, system turn, 500, 429, stream, embeddings, refusals) runs against an OpenAI-compatible preset, Ollama, Gemini, Cohere and Bedrock in
  `HttpProvidersContractTest`; the older `llm_contract.json` still runs against the mock.
* **TLS** with a test CA (`TestPki`): the private CA is trusted only when configured, mutual TLS is refused without the client certificate and accepted with it (PEM, encrypted
  key, PKCS12, JKS), the expiry note, the plain-address error, a CONNECT proxy tunnel, every provider type and Bedrock: `ProviderTlsTest`.
* The catalogue file is `drishti-ai/java/drishti-ai/src/main/resources/ai/llm_catalog.json` (one copy).

### 27.2 The MCP client: other servers' tools, behind Drishti's policy

Drishti can act as a client of **MCP (Model Context Protocol)** servers: list their tools, resources and prompts, call a tool, read a
resource. Like the LLM layer ([27.1](#271-model-providers)) it is interface-driven, configured by one file per server,
**off by default** (`drishti.mcp.enabled=false`), and lives on the server (`drishti-ai`, package `com.ash.drishtiplatform.ai`); the console calls
no MCP server itself.

#### 27.2.1 Interfaces

| Type | Role |
|---|---|
| `McpClient` | One server connection: `connect()`, `tools()`, `resources()`, `prompts()`, `callTool(name, args)`, `readResource(uri)`, `close()`. |
| `McpClientFactory` | The extension point per `transport:` value (ServiceLoader `META-INF/services/com.ash.drishtiplatform.ai.McpClientFactory`, or a Spring bean). |
| `McpRegistry` | Servers by logical name, health, `reload()` (watched like connectors). Connections open on first use. |
| `McpGateway` | The one door: policy, masking, audit, health around every call. |

**Implementation choice.** Spring AI has MCP client starters, but they bring their own transports and sessions and an
auto-configuration per server; the protocol part Drishti needs is small (JSON-RPC over HTTP), so `StreamableHttpMcpClient` is a
~250-line client over the JDK HTTP client (httpx in the console) that shares the `tls.*` module and the policy. A heavier SDK can
be added as another `McpClientFactory` without touching callers.

Transports: `streamable-http` (the MCP Streamable HTTP transport: one POST endpoint, JSON or Server-Sent-Events answers, the
`Mcp-Session-Id` kept and sent back, `MCP-Protocol-Version` negotiated at `initialize`, session closed with DELETE), `mock` (in-process,
scripted), and in the console `server` (delegates to the Drishti server). The legacy HTTP+SSE transport and stdio are not
implemented (stdio would run a local process; not wanted on a server by default).

#### 27.2.2 Server files

One YAML per server in `drishti.mcp.dir` (`DRISHTI_MCP_DIR`, default `./config/mcp`), reloaded live:

```yaml
transport: streamable-http
url: https://tools.example/mcp
timeout: 30s
headers:
  Authorization: Bearer ${TOOLS_TOKEN}     # ${ENV} placeholders only; a credential header without one is refused
allowed-tools: [calc_percentage_change]    # empty = all the server lists; others can be neither listed nor called
tls: {ca-file: /etc/drishti/ca.pem}        # the shared tls.* keys
proxy: {url: http://proxy.corp.example:3128, username: svc-drishti, password: ${PROXY_PASSWORD}}   # optional; `proxy: none` goes direct
```

##### 27.2.2.1 Outbound proxy

A Streamable HTTP server is reached through the file's `proxy:` block, the site default (`drishti.http.proxy.*`; in the console the `DRISHTI_HTTP_PROXY_*` environment
variables) or directly, exactly as an AI provider and a connector are: `http://` proxy, https servers tunnelled with `CONNECT` and keeping `tls.*`, the password an `${ENV}` placeholder
(a literal refuses the file), a wrong login reported without the password. The initialize handshake, `tools/list`, calls and the closing DELETE all use it. Reference:
[DATA_GUIDE.md, the outbound proxy](DATA_GUIDE.md#proxy-9-the-console-ai-and-mcp-clients). The `mock` transport has no network and ignores it.

A server is **connected on first use**. Two things can go wrong, and both are retried by themselves (`drishti.retry.mcp.*`, defaults: 5 s,
doubling, up to 5 min, jitter; the console has `retry.mcp.*`):

- the file is fine but the server cannot be set up (its transport is not installed, a header's `${ENV}` is not set): `GET /api/v1/admin/ai` lists it **ERROR**
  with *failed - next retry in Ns (attempt k)* and builds it again on the schedule;
- the connection was lost (the last call failed, so the server shows **DOWN**): it is listed the same way, and when its retry is due the
  client is closed and connected afresh (a new handshake). When that works the server is **UP** again and the line disappears; open
  tool lists simply work on the next call. Calls made while it is down are still attempted (they are not held back).

**Retry now** (`POST /api/v1/admin/retry/mcp`, admin, audited as `mcp-retry-now`) reconnects at once. Failures are logged and
audited on attempts 1, 2, 4, 8, ... (`mcp-retry-failed`) and recoveries always (`mcp-recovered`). The console's MCP client does the same with `retry.mcp.*`.

#### 27.2.3 Policy (`drishti.mcp.*`)

| Setting | Meaning |
|---|---|
| `server-roles.[server]` | Roles allowed to use a server (absent = every signed-in user). |
| `tool-roles.[server/tool]` | Roles allowed to see and call one tool. |
| `server-features.[server]` | Features allowed to use a server. |
| `audit` (true) | Access-log row per call, action `mcp`: user, feature, `server/tool`, sizes, outcome, ms. Never arguments or results. |
| masking | Arguments named in `drishti.security.redact` are replaced by `•••`; string arguments and every result pass through the same masker (`drishti.ai.policy.mask-patterns`). |
| timeouts | the file's `timeout`. |

REST: `GET /api/v1/admin/mcp/{server}/tools` (admin), `POST /api/v1/ai/mcp/{server}/tools/{tool}` `{arguments, feature}` (signed in; token
scope `ai:use`). Errors as the LLM layer (DRS-4015 to DRS-4019). `GET /api/v1/admin/ai` lists the servers and `GET /api/v1/admin/mcp/{server}/tools` their tools.

#### 27.2.4 The mock server

`transport: mock`: scripted tools (`mock.tools.N.{name, description, reply, error}`; `${arg}` in `reply` is replaced), resources
(`uri`, `text`) and prompts, no network. `drishti-ai/config/mcp/mock.yaml.example`.

#### 27.2.5 Connecting to SAJHA (the user's MCP server)

SAJHA (`sajhamcpserver`) serves one `/mcp` endpoint (Streamable HTTP, also SSE, WebSocket and stdio) for both spec eras, chosen per
request; Drishti speaks the session-based 2025-11-25 one. Default `http://localhost:3002/mcp`. Anonymous callers see **no tools**
by default, so Drishti needs a credential: an `X-API-Key` (Admin -> API keys in SAJHA) or `Authorization: Bearer <JWT>`. Copy
`drishti-ai/config/mcp/sajha.yaml.example` to `sajha.yaml` in the same folder, export `SAJHA_API_KEY`, set `drishti.mcp.enabled=true`.

Verified live (a scratch copy of SAJHA on a spare port, its own virtualenv; the project itself untouched), with
`drishti-ai/java/drishti-ai/src/test/java/com/ash/drishtiplatform/ai/SajhaMcpLiveTest.java` (skipped unless `DRISHTI_SAJHA_MCP_URL` and `DRISHTI_SAJHA_MCP_KEY`
are set) and the console client:

```
$ DRISHTI_SAJHA_MCP_URL=http://127.0.0.1:18991/mcp DRISHTI_SAJHA_MCP_KEY=<test key> ./mvnw -o -pl :drishti-ai test -Dtest=SajhaMcpLiveTest
SAJHA tools: 501, e.g. [av_ad_line, av_adx, av_aroon, av_atr, av_balance_sheet]
calc_percentage_change -> { "old_value": 80, "new_value": 100, "percentage_change": 25.0 }
[INFO] Tests run: 1, Failures: 0, Errors: 0, Skipped: 0
```

To repeat it by hand: copy the SAJHA project to a scratch folder (it writes `data/` and `logs/` next to itself), create a virtualenv,
`pip install -r requirements.txt`, seed SAJHA's own config/apikeys.json from its config/apikeys.json.example (files of the SAJHA project, not of this repository), then
`SERVER_HOST=127.0.0.1 SERVER_PORT=18991 python run_sajha_web.py`, run the test above, and stop the process by its PID.

#### 27.2.6 Tests

`AiProxyTest` (the MCP client through a fake proxy, plain and `CONNECT` to a TLS server with its own CA), `McpLayerTest` (mock under policy: roles, masking, `allowed-tools`, credential headers; the Streamable HTTP client against a loopback
stub: handshake, session id, JSON and event-stream answers, DELETE on close), `AiApiTest` (REST).

#### 27.2.7 The tool base class

A tool (something an MCP server serves, or a locally defined one) is written against `BaseMcpTool` (Java, `com.ash.drishtiplatform.ai.llm`), whose abstract methods and signatures
are those of sajhamcpserver's `sajha/tools/base_mcp_tool.py`: `execute(arguments)`, `get_input_schema()` and `get_output_schema()` (Java: `execute`, `getInputSchema`, `getOutputSchema`). A tool is configured by a map
(`name`, `description`, `version`, `enabled`), or `load_from_config(path)`; `validate_arguments` checks the required and (with `additionalProperties: false`) the known names; `execute_with_tracking` validates, runs
and counts (`get_metrics`: calls, errors, last call, last error); `to_mcp_format()` is the `tools/list` entry. The client side (calling a remote server's tools, section 27.2.1) is unchanged. The mapping table of the whole
layer is in [27.1](#271-model-providers), its 27.1.10.

#### 27.2.8 Live tables from MCP streaming tools

A SAJHA streaming tool (SAJHA 8.22) is not push: a call opens a subscription and returns a cursor and a first bounded result, `sajha_stream_read` gives the next one and
`sajha_stream_close` ends it. Drishti follows such a tool as **a live table**, the third source behind the one live-table SPI (the kinds and Kafka are the other two): the
page reads the table from the live-table routes, the state view first, then keyed changes. The host holds the subscription, never the browser, and the cursor never leaves the
server. One upstream subscription per table is shared by every reader (opened when the first reader arrives, closed `linger` after the last); the readers' views, row rules and
masks are the live table's own (nothing per person is held by the feed).

The binding is the host's configuration, never a Sutra: a `streams:` mapping **inside the server file** of 27.2.2, and a live-table declaration that names the feed.

```yaml
# config/mcp/sajha.yaml (beside url, headers, allowed-tools)
allowed-tools: [fx_quotes_stream, sajha_stream_read, sajha_stream_close]   # when this is not empty it lists the two shared tools too
streams:
  enabled: false          # default; while false no stream tool is called
  allowed-tools: []       # exact tool names the host may follow; empty = none
  max-feeds: 8            # live tables opened from this server since the start (an upper bound of its subscriptions)
  poll: 2s                # read interval (a timed read; long polls are used while the server allows them)
  linger: 60s             # a feed with no reader closes after this
  tables:                 # feed name -> tool and fixed arguments (argument values are text)
    fx-quotes: { tool: fx_quotes_stream, arguments: { book: G10 } }
```

```yaml
# blotters/fx-quotes.live.yaml: the table, its key and its columns; snapshot and stream name the feed
rachana: 1
live-table: fx-quotes
snapshot: mcp:fx-quotes
stream: mcp:fx-quotes
key: [symbol]
columns: [{ name: symbol, type: string }, { name: last, type: number }]
```

The mapping from SAJHA to the table is Rachana's (DESIGN, "Live tables from MCP streams"), proved by the nine shared vectors: the state view is the snapshot; an event is a whole row by the
key; a `tombstone` is a deletion; a second copy of an event is dropped; a gap (retention, a log reset) or an expired subscription reads the state view again and the readers resync; a state
view over SAJHA's 200 rows or 32 KB is refused in words (never shown partial: narrow the feed or raise `streams.limits.max_state_rows` in SAJHA).

**Off is a state, not an error.** MCP off (`drishti.mcp.enabled=false`, the shipped default), a server that is not available, `streams.enabled` false, a tool that is not on
`streams.allowed-tools`, more feeds than `max-feeds`, or a refusal of the gateway's policy each leave the table declared and empty with its words as the paused reason (`off: ...`);
an unreachable source is `waiting`, no answer from the server for 30 s is `stale`, a feed closed after the linger is `waiting` ("no reader") until a page reads the table again. A page shows the state as one chip (Feed waiting, Feed stale, Feed off) and `describe_data` of GenUI says it as `feed`.

**Who may read.** A feed table is a live table like any other: a person opens it when a role of theirs may open the table's kind (the declaration's `kind:`, else its name; grant it in the role like any kind), and the kind's row rules and masks apply to its rows.

**Who calls.** The host, as the user `mcp-feeds` with the role `mcp-feeds` and the feature `mcp-feeds`, through the same gateway as every MCP call: the policy of 27.2.3 and the audit see exactly
that. A server that restricts roles, tools or features (`server-roles`, `tool-roles`, `server-features`) must name `mcp-feeds` where it should be allowed. The credential is the server file's
(an `${ENV}` header); SAJHA decides what it may read. A long poll waits 15 s, and always 5 s less than the server file's `timeout` (with under 1 s of room the reads are timed ones, never a held read that the timeout would cut). The access log (`mcp` events) records a feed's opens, closes and failures, not each successful read: a feed reads every few seconds and would bury the calls of people. A feed's reason words carry up to 160 characters of SAJHA's own error text, shown to readers of the table (not to GenUI, which gets the state only): keep secrets out of a tool's error text. Drishti kinds are never served through an MCP server: a feed named like a kind is refused by a guard test.

**Health.** The figure `mcp-feeds` of `GET /api/v1/admin/health` (`McpFeedHealth`; the Health page does not draw it) is up while every feed that is on is live, degraded (one reason per feed) while one is waiting or stale; a feed that is off by configuration or closed with no reader is no fault.

**Declaration checks.** A live-table declaration whose `snapshot:` or `stream:` names `mcp:<feed>` must name the same feed in both; one that names it in only one, or two different feeds, is set aside at load with these words (Admin lists it).

## 28. Write-back and approvals: switch on and run

Write-back is the part of Drishti that lets people change records from forms, the command line and the API. Using it (correcting a record,
drafts, submitting, the Approvals queue) is in the [User guide](USER_GUIDE.md#approvals); this section is for the administrator who switches it on
and runs it.

### 28.1 Switching write-back on

#### 28.1.1 Off at three levels

Write-back is **off as shipped**, at three levels, and the ones a change needs must all be on before anything is written:

| Level | Off because | Turned on by |
|---|---|---|
| the site | `edit.enabled: false` in `config/edit/edit.yaml`: no change is accepted anywhere and no Submit is drawn | an administrator: `edit.enabled: true` (or `DRISHTI_EDIT_ENABLED=true`) and a restart |
| the field | a field is editable only when a Sutra's `form:` has `save:` | a Sutra author, through review like any Sutra change ([BUILD_GUIDE.md](BUILD_GUIDE.md)) |
| the source | a connector writes to its source only when its file declares `writes:` and its writes are switched on | an administrator: the connector file's `writes:`, then **Switch on** in Admin → Edits (audited) ([28.4](#284-writing-to-a-source-writes)) |

Corrections and owned records need the first two; an amendment sent to a source needs all three. A fresh install or an upgrade is
read-only. With the site switch off, corrections applied earlier are still shown.

#### 28.1.2 Switch it on

```yaml
# config/edit/edit.yaml
edit:
  enabled: true          # or leave ${DRISHTI_EDIT_ENABLED:false} and set the variable
  log: auto
```

Restart the server. The start logs:

```text
write-back: on; edit log sqlite (auto: this node is alone), 64 lanes, node local
```

Then give the people who edit a role with the edit power (Admin → Roles → *Submit edits*; the shipped `admin` role has it), and the
people who approve a role with the approve power, or name them in `policy.approver-roles`. Check it from the command line:

```bash
drishti.py edits status
# {"enabled": true, "mode": "single", "store": "sqlite", "why": "auto: this node is alone", ...}
```

#### 28.1.3 The approval policy

`config/edit/policy.yaml` decides:

| Key | Says |
|---|---|
| `policy.approval.overlay` / `owned` / `source` | approvals a change needs per target: `none`, `one` or `two`. Shipped: `none`, `none`, `one` |
| `policy.kinds.<kind>.approval.<target>` | a stricter rule for one kind |
| `policy.approver-roles` | who approves; empty means holders of the approve power and administrators |
| `policy.self-approval` | `false`: nobody approves their own change (four eyes) |
| `policy.restate-role` | the role a change to a past business date (a restatement) needs |
| `policy.override-role` | the role *Apply mine anyway* over a newer value needs |

A form's `save.approval` may ask for more approvals than the policy, never fewer. Who may do what, in one place:

| To | You need |
|---|---|
| submit any change | the **edit** power on one of your roles; a token also needs the **edit** scope |
| edit a given field | a role the field allows (`editable-by` on the form's field) |
| approve a change | an approver role or the approve power, and **never your own change** |
| *Apply mine anyway* on a conflict | the override role; audited with the overwritten value |
| change a past business date | the restate role |
| switch a connector's writes on | administrator; audited, shown on Admin → Edits |

Everything is checked again when the change is applied, not only when it is submitted: the switch, the edit power, the kind, the masks,
the form's roles and read-only fields. A field hidden from a person can never be edited by them, and a change never reveals a hidden value
(the difference shows the mask for fields the reader cannot see).

### 28.2 The edit log, lanes and the cluster

Every change is a row of the **edit log** (`drishti_edit_log`) in the Drishti database, acknowledged only after it is committed. Changes
run in **lanes** (`lanes.lanes`, 64): a record always maps to the same lane, a lane applies one change at a time in its order, and lanes
apply in parallel. So two changes to one record never happen at once, and a change is never lost once you are told it was received.

Each lane has one owner node, taken in the database with a lease (`lanes.lane-lease`, 10 s). A node that lost its lane (cut off from the
others, or paused) can no longer write anything for it. Where the edit log lives is set by `edit.log: auto`:

| Setup | The edit log | When a node stops |
|---|---|---|
| one node | its SQLite Drishti database | it owns every lane; after a restart it takes its lanes back and applies what was acknowledged |
| a cluster on PostgreSQL | the shared database; lanes spread over the members | another node takes the lanes after the lease, carries on from the last applied change and resends unconfirmed commands |
| a cluster with `edit.primary` | the primary's SQLite; every other node forwards edits to it and copies its corrections | no failover: edits pause with a message while the primary is down; reading carries on |
| a cluster with neither | none | edits are refused in the cluster (`DRS-9306`); reading carries on |

A change can be submitted on any node; it is forwarded to its lane's owner. An explicit `edit.log` (`sqlite`, `postgres`) is checked at
start: `postgres` needs a PostgreSQL Drishti database, `sqlite` in a cluster needs `edit.primary`; otherwise the server starts with
editing off and says why. On AWS, use PostgreSQL (RDS, Aurora) for the Drishti database. Moving the edit primary is a configuration change
made with the old one stopped.

A lane deeper than `lanes.max-lane-depth` (1,000) refuses new changes with *busy, try again* (`503 DRS-9304`); the draft is kept.

### 28.3 Admin → Edits

**Admin → Edits** shows:

- the store in use, and why (the auto rule), and this node;
- each lane that has an owner or waiting changes: owner, epoch, lease, depth, oldest wait;
- the warnings: an edit primary without failover, a lane whose oldest change waited past `lanes.lane-warn` (2 s), a lane with waiting
  changes and no live owner, source commands not confirmed past `lanes.command-timeout` (30 s);
- each connector that declares `writes:`: its commands, their problems, and the **Switch on** / **Switch off** for its writes;
- the **open overlays**: every correction with the source's value beside it. An administrator may withdraw one; the views and the other
  nodes are told at once.

`drishti.py edits status` prints the same as JSON.

### 28.4 Writing to a source: `writes:`

A connector says **how** to change a record in its system; the Sutra's form (or a blotter's `edit:`) says **what** may change; the lane
owner says **when** and in what order. The JDBC and Kafka plugins write (Kafka's `kafka:` commands: [Live results and blotters, writing back to the record's own source](USER_GUIDE.md#writing-back-to-the-records-own-source)); the file, Delta and Iceberg plugins never do (a lake is not written per change), and
any other plugin is refused with *plugin … cannot write*.

A command needs a **concurrency guard** (it changes the row only if it is still the version the person saw) and an **idempotency clause**
(it recognises its own change id, so a resend is applied at most once):

```yaml
# config/connectors/orders-db.yaml (excerpt)
writes:
  amend-quantity:
    kind: order
    params: [line]
    jdbc:
      sql: >
        UPDATE ORDER_LINE SET QUANTITY = :value, VERSION = VERSION + 1, DRISHTI_CHANGE_ID = :changeId
         WHERE ORDER_ID = :entity AND LINE_NO = :line AND VERSION = :basedOn
      expect-rows: 1
      already-applied: SELECT 1 FROM ORDER_LINE WHERE ORDER_ID = :entity AND LINE_NO = :line AND DRISHTI_CHANGE_ID = :changeId
    confirm: reply           # reply | next-load (ack-topic is read as a reply until a messaging plugin writes)
    timeout: 30s
```

| Key | Means |
|---|---|
| `kind` | the records the command changes |
| `params` | extra parameters the form supplies (read from the row being edited) |
| `jdbc.sql` | the statement, with bound parameters |
| `jdbc.expect-rows` | the guard: any other row count means the record moved, and the change is *conflicted* |
| `jdbc.already-applied` | the idempotency clause: a query that finds the change id already written |
| `confirm` | when the change counts as applied at the source: the statement's `reply`, or the `next-load` showing the value |
| `timeout` | after this, an unconfirmed command is listed on Admin → Edits |

Drishti supplies `:entity`, `:kind`, `:businessDate`, `:value`, `:from`, `:basedOn`, `:changeId`, `:by`, `:reason`, `:at` and `:field`,
plus the names in `params:`. Parameters are always bound, never pasted into the SQL. A command without its guard or idempotency clause, or
naming a parameter that is neither, is refused when the connector loads: Admin → Connectors and Admin → Edits say why, and the connector
stays read-only for it. A new record uses a `create:` command of the same connector, with the guard *the key does not exist yet*. A change
of several fields sends one command per field, each with its own change id (`<id>#1`, `#2`).

Commands go out through an **outbox**: the change is recorded as pending in the same transaction that applies it, then sent in order, one
at a time per record, so a slow source never holds up the lane's other changes. After a failover the new owner resends what was not
confirmed with the **same change id**, so the source applies it at most once. A source that cannot guard or de-duplicate (no version, no
change-id column) is edited through corrections only.

Once the file declares `writes:`, an administrator switches the connector's writes on in Admin → Edits (audited). The connector file's
keys are in [DATA_GUIDE.md section 9](DATA_GUIDE.md#writes-saving-to-the-source) and the JDBC plugin's in
[its README](../../plugins/drishti-plugin-jdbc/README.md#writes-commands-that-change-a-record).

### 28.5 Audit and retention

Every step is in the audit log:

| Event | When |
|---|---|
| `edit-submitted`, `edit-withdrawn` | a change is submitted or withdrawn |
| `edit-approved`, `edit-rejected`, `edit-self-approval-refused` | an approver decides; someone tries to approve their own |
| `edit-applied`, `edit-conflicted`, `edit-refused` | the lane owner applies or refuses it |
| `edit-confirmed`, `edit-refused-at-source` | the source answers a command |
| `form-draft-closed` | a draft is closed with its change id |
| `connector-writes-on`, `connector-writes-off` | an administrator switches a connector's writes |
| `edit-overlay-withdrawn` | an administrator withdraws a correction |
| `edit-log-purged` | finished entries past retention are deleted |

Values of fields hidden from the submitter are written as the mask. Each edit-log row carries a SHA-256 digest over its place and body,
so a changed row is evident. The log is kept `retention.keep` (7 years); finished entries older are deleted. A record's history is
`drishti.py change history <kind> <id>` (or `GET /api/v1/entities/{kind}/{id}/history`).

### 28.6 When something is wrong

| You see | Why | Do |
|---|---|---|
| `403 DRS-9301` | editing is off | `edit.enabled: true`, restart |
| `403 DRS-9302 … no Sutra's form with save: names it` | the field is not editable | a Sutra author adds `save:` to the form ([BUILD_GUIDE.md](BUILD_GUIDE.md)) |
| `403 DRS-9302 … does not hold the edit power` | the person's roles | Admin → Roles: *Submit edits* |
| `403 DRS-9302 … you submitted this change` | four eyes | another approver decides |
| `503 DRS-9304` busy | the lane is deeper than `lanes.max-lane-depth` | try again; the draft is kept |
| `503 DRS-9306 Edits are paused …` | the edit primary is down, or the cluster has no shared edit log | start the primary; for failover use PostgreSQL |
| a change stays *queued* | no node owns its lane (Admin → Edits: a lane with waiting changes and no live owner) | check the server log for `edit lanes:`; a node takes the lane when its lease runs out |
| *unconfirmed* commands | the source did not confirm within `lanes.command-timeout` | check the source; the outbox keeps resending with the same change id |
| *Conflicted: the record moved* | the record changed since you opened it | open it again and edit from what is there now ([4.5](USER_GUIDE.md#when-the-record-moved-conflicted)) |
| no **Submit…** on a form | the form has no `save:`, editing is off, or you lack the edit power | the three switches of [28.1.1](#2811-off-at-three-levels) |

### 28.7 Settings and further reading

- Every setting (`config/edit/edit.yaml`, `lanes.yaml`, `policy.yaml`, `retention.yaml`, and `drishti.approvals`):
  [CONFIGURATION.md](../admin/CONFIGURATION.md#write-back-configedit).
- Designing a form that submits (`form:`, `save:`, cells, the drawer, rules and hints, the designer, `sutra lint`):
  [BUILD_GUIDE.md](BUILD_GUIDE.md); every key is in [RACHANA_REFERENCE.md](RACHANA_REFERENCE.md#forms-form-on-a-panel).
- Recomputing on a change: a computed connector with a `write-back` trigger ([tutorial 25](../tutorials/25-computed-panels.md)).
- The endpoints: [API_REFERENCE.md](API_REFERENCE.md). The commands: [CLI_REFERENCE.md](CLI_REFERENCE.md).
- How it is built (lanes, fencing, the outbox, the applied event, the one queue): [ARCHITECTURE.md, section 31](../architecture/ARCHITECTURE.md).

## 29. The Admin pages at a glance

Admins see the **Admin** menu in the top bar. The admin pages also share a row of tabs, so you can move
between them without the menu.

| Page | Address | What you do there |
|---|---|---|
| Users | `/admin/users` | Create users; set roles and the packs each user may use; enable, disable, reset passwords |
| Roles | `/admin/roles` | Define roles: the kinds each opens, and its powers |
| Packs | `/admin/packs` | Switch a domain pack off or on for everyone; deploy an archive; see which connectors a pack reads through (**Data source**, read only) |
| Artifacts | `/admin/artifacts` | Everything installed in one list (packs, connector files, shipped BI files): see what depends on each, **disable** it, **uninstall** it (switched off and hidden; your own files are never moved), **restore** what Drishti keeps itself, install a BI file ([OPERATIONS_GUIDE.md section 18](OPERATIONS_GUIDE.md#10-admin--artifacts-install-and-uninstall-safely)) |
| Connectors | `/admin/connectors` | Where data comes from: one connector per YAML file in `config/connectors/`; create, edit, test, switch off and see which packs use each ([DATA_GUIDE.md section 9](DATA_GUIDE.md#9-connector-files-and-admin--connectors)) |
| Tokens | `/admin/tokens` | Every personal API token (never its secret): its owner, its scopes (*read only* or what it may write), when it was last used (in the console's time zone, named), and revoking any of them ([API_REFERENCE.md (clients)](INTEGRATION_GUIDE.md#33-clients-scripts-notebooks-and-excel)) |
| Access | `/admin/access` | Who read which entity, filtered by user, action, kind, id and dates ([section 8](#8-who-looked-at-what-the-access-log)) |
| Data loads | `/admin/loads` | What your ETL announced, what is due and what is late ([DATA_GUIDE.md](DATA_GUIDE.md#1-telling-drishti-new-data-has-landed)); its **Inbox** tab (`/admin/loads/inbox`, while the data inbox runs) is the inbox's status board, and **Upload** (`/admin/loads/upload`) the one way to put a file there from the browser ([29.6](#296-admin--data-loads-the-inbox-the-upload-and-the-lakes)); the Inbox board is: files waiting, the run loading table by table, the last cycles, failures with **Retry**, and **Load now** ([DATA_LAKE_GUIDE.md section 3.1](DATA_LAKE_GUIDE.md#31-the-data-inbox)) |
| Lakes | `/admin/lakes` | Every lake file and each table by its symbolic name: where it resolves, its format and contract, **configured** or **fallback**, its figures and business dates; Maintain ([29.6](#296-admin--data-loads-the-inbox-the-upload-and-the-lakes)) |
| Collaboration | `/admin/collab` | Moderation of shares and threads, legal holds, export, the mail outbox and chat bridges ([ARCHITECTURE.md §31](../architecture/ARCHITECTURE.md#31-collaboration-write-back-and-approvals)) |
| Embedding | `/admin/embedding` | Host applications that show Drishti views in their own pages ([ARCHITECTURE.md section 30](../architecture/ARCHITECTURE.md#30-the-client-renderer-and-drishti-elements)) |
| BI | `/admin/bi` | Powers per role and who creates workspaces (needs `bi-admin`; [README.md](rupaka/README.md)) |
| Audit log | `/admin/audit` | Sign-ins, failures, lockouts, user, role and pack changes, Sutra proposals and approvals, cache purges; every read of a kind whose contract says `audit: every-view` ([section 8](#8-who-looked-at-what-the-access-log)) |
| Health | `/admin/health` | Every connector and pack: up or down, reads, timings. Refreshes every 5 seconds |
| Jobs | `/admin/jobs` | Every scheduled job of this server, grouped by module: open one to see its runs and their seconds; run it now, pause, resume or skip its next fire; cancel a run in flight ([29.7](#297-admin--jobs-the-scheduled-jobs)) |
| Caches | `/admin/caches` | Every cache with where it lives and its size against its limit; **Purge** one, **Purge a date**, or **Purge all**, on this server or the whole cluster (safe at any time) |
| Capacity | `/admin/capacity` | Today against the plan: heap, RAM, disk and cores each with a state and a headroom bar, **what breaks first** in words with the fix, this server beside the plan, growth ×1 to ×3; **Edit the plan** for the single-node planner (inputs, every result with its Why?, the settings and the JVM command line with Copy); **Download the working (.xlsx)**, a live formula workbook ([OPERATIONS_GUIDE.md section 14.6](OPERATIONS_GUIDE.md#146-admin--capacity-today-against-the-plan)) |

### 29.1 Admin → Artifacts: install and uninstall safely

*Admin → Artifacts* lists every pack, connector file and shipped BI file, with its status, origin, version and problems, and a filter (name, kind, status,
origin; **/** focuses it). *Uninstall…* (here, and on the Packs, Connectors and BI pages) first asks what depends on the artifact. With nothing depending on it,
it switches an artifact of your own files off and hides it and names the file to remove (Drishti never moves your files); what Drishti keeps itself moves to `data/uninstalled/<time>-<kind>-<name>/`; with dependants it is refused and **Disable instead** (keep it, switch it off) is the
default; taking the dependants along needs the name typed. The **Uninstalled** tab restores an archive (refused if the name exists again, unless you replace it) or
deletes it for good (name typed); archives older than 30 days are removed. *Install* uploads a BI file with a dry run first. Every action is audited, and no API
token can do any of it. Full guide: [OPERATIONS_GUIDE.md section 10](OPERATIONS_GUIDE.md#10-admin--artifacts-install-and-uninstall-safely).

### 29.2 Admin → Roles: what a role may do

A role says which **kinds** of entity its holders may open, and which **powers** they have. The table lists
every role with its kinds (or *every kind*), its powers, how many users hold it, and who changed it last.

| Power | Lets its holders |
|---|---|
| raw JSON | see every field: nothing is masked for them, in the raw JSON (`F9`, **JSON**) or anywhere else ([Masked fields](USER_GUIDE.md#masked-fields)) |
| author Sutras | save and propose Sutras from the workbench (designing and previewing there is open to everyone) |
| approve Sutras | approve proposed Sutras in Reviews |
| administer | use every admin page |
| Calc | use Calc (`Alt+C`): Python in the browser on what the role opens ([section 9](rupaka/CALC.md#9-roles-who-may-use-calc)) |
| BI (`bi`, `bi-author`, `bi-steward`, `bi-admin`) | four powers for Rūpaka, granted on roles ([REPORTS.md](rupaka/REPORTS.md#3-who-may-do-what-the-four-powers), [ADMIN_GUIDE.md](#34-bi-powers-rupaka)); the Roles form above lists only the first six powers |
| layouts | use [layout mode](USER_GUIDE.md#layout-mode-arrange-a-view-your-way) (`Alt+L`) and keep personal layouts. On for every role unless unticked; the built-in `viewer` role does not have it |

There is no power for [Pivot](USER_GUIDE.md#pivot-slice-a-table-your-way): anyone who may open a kind may arrange and save its pivots, as they
may sort a table; promoting one to a Sutra needs **author Sutras** (and goes through review).

Roles marked **built-in** come from the server's configuration and from packs (`viewer`, `author`,
`approver`, `admin`, and pack roles such as `economist` or `fund-analyst`). They are shown read-only.

Worked example: a role for people who read market data.

1. Open *Admin → Roles* and click **New role**.
2. **Name** `rates-reader` (lower case, digits and hyphens); **Description** `Reads curves and FX`.
3. Under *Add every kind of a pack*, click **Market data**: its kinds (`ir-curve`, `repo-curve`, `fx-spot`, …) fill the *Kinds it opens* box,
   one per line.
4. Leave every power unticked, and click **Save**. The role appears in the table with `0` users.
5. Open *Admin → Users*, edit a user, tick `rates-reader` and save. At that user's next click, curves
   open for them; a company does not, and links to companies show disabled with the reason.

Changes apply at the holder's next request and are written to the audit log. **Delete** is greyed while
anyone holds the role (*Held by 1 user(s): take it away from them first*); the server answers `DRS-6009`
if asked anyway. Roles only matter when sign-in is on. More in [section 3](#3-roles).

### 29.3 Admin → Packs: switching a pack off for everyone

*Admin → Packs* lists every pack in the server's packs folder, one row each:

| Column | Example |
|---|---|
| Pack | *Market data* `market_data 1.0.0` |
| What it brings | its description |
| Builds on | `core`, and under it *needed by …* the packs that build on it |
| Kinds | `12 (CRV, REPO, …)`: the number of kinds and the first four mnemonics |
| Connectors | `market-store` |
| Status | **on**, **off**, or **not loaded**; under it, the problem if the pack's files could not be used (the last good version keeps running) |
| Changed | when and by whom it was last switched |

A **Sample** badge beside the title marks a demonstration pack. **Load** and **Unload** take effect at once, with no restart; a pack folder you add,
edit or delete on the server is picked up the same way (see [BUILD_GUIDE.md](BUILD_GUIDE.md#296-live-reload-the-packs-folder-is-watched)). Above the table, the
*Sample packs* section says who sees samples and offers **Hide samples from business users**: only authors and administrators then see sample
packs, everyone else has them filtered out as if switched off. *Hide samples from everyone* unloads them; *Show samples to everyone* brings them back.
The choice is saved, applied at once and recorded in the audit log (`pack-samples`).

Switching a pack **off** takes effect for every user at their next click: its kinds cannot be opened, its
mnemonics and suggestions disappear, and it leaves every pack menu. Switching it **on** brings it all back.
The choice is kept in the database, so it survives restarts, and each switch is in the audit log
(`pack-disabled`, `pack-enabled`).

**What follows the switch.** Switching a pack off does more than hide its screens; everything that belongs to the pack goes quiet with it, and
comes back when it is switched on (nothing is unloaded, so switching on is instant):

| Of the pack | While it is off |
|---|---|
| Kinds, mnemonics, suggestions, forms, menus | not offered (as above) |
| **Connectors** it names | stopped and not read through, except one that another switched-on pack also names |
| **Sutras** | no longer offered for their kind |
| **Inbox rules** (`dataload.yaml` in the pack's folder; a rule there that names no `pack:` belongs to the pack) | not matched: a file they would route waits in the inbox, with the reason in words on the Inbox board, and is loaded after the pack is switched on |
| **Maps** (`mappings/` in the pack's folder) | not applied, with the connector that uses them |
| **Help pages** (a `help.yaml` page that names `pack:`) | leave Help and the Help search |

So a pack is switched off in one place: its screens, its Sutras, its connectors and its inbox rules go
together, and the data already loaded stays in its lake. The pack's own files are described in
[BUILD_GUIDE.md](BUILD_GUIDE.md#48-connectors-the-pack-names-them-the-site-owns-them) (`dataload`, `mappings`).

Two safeguards keep packs consistent:

- **A pack another switched-on pack builds on cannot be switched off.** Its **Switch off** button is greyed
  with the reason (*Needed by market_data: switch that one off first*).
- **Switching a pack on switches on what it builds on.** If you switched off `market_data` and then
  `core`, switching `market_data` on again switches `core` (and anything it needs) on as well.

Worked example: take the news away for everyone.

1. Open *Admin → Packs*. The *News and markets* row says **on**; nothing builds on it.
2. Click **Switch off**. The status turns to **off**, and *Changed* shows the time and your name.
3. Type `TOPIC` in the command line: no suggestions come. In the box menu, the pack is gone.
4. Open *Admin → Audit log*: the newest line is `pack-disabled news-and-markets` by you.
5. Click **Switch on** to bring it back.

**Not loaded** packs are folders on disk that the server did not load at start-up. Press **Load**: the server
first checks the pack together with the loaded ones (a clash, such as two packs defining the same kind, is refused
with the reason and nothing changes), then records it and puts it to use at once: no restart, nobody is signed out, and
open views carry on. The page confirms and refreshes. A pack loaded this way shows **Unload**, which takes it back the
same way (not while another loaded pack builds on it). See
[BUILD_GUIDE.md](BUILD_GUIDE.md#292-loading-a-pack-while-the-server-runs).

#### 29.3.1 One pack: its own page

In the *Pack* column every title is a link (Tab to it, Enter opens it) to `/admin/packs/<name>`; *Builds on*, *needed by* and *Connectors* link to the
packs and connectors they name. The page gathers what the list can only hint at:

- **Summary:** title, version, code, description, the **Sample** badge, who changed it and when, and the status: **on**, **off**, **not loaded**, or **refused**
  (a pack whose files could not be used) with the reason and, when the server is trying again, *failed — next retry in Ns (attempt k)* and **Retry now**.
  **Builds on** and **Needed by** are links to the other packs' pages. **Switch on/off** and **Load/Unload** are the list's buttons, with the same safeguards.
- **Kinds and mnemonics:** each kind with its mnemonic, a link that **opens a record of the kind** (where the pack has one), a link to `FORM <pack>`
  for that kind, and its form fields (declared in the pack's `form:` section, or *inferred*).
- **Sutras:** the pack's Sutras with their versions, each with **Open in Build** (the Build workbench).
- **Connectors it names:** state and kinds for each, a link to its page, and, for a name nothing defines, **missing** with a **Create** button that opens the editor
  pre-filled from the pack's suggestion.
- **Query by form and About:** how many kinds declare a form, how many carry About text and how many glossary terms.
- **Data loads:** today's expectations and their state, the last load, and a link to the full [data loads page](DATA_GUIDE.md#1-telling-drishti-new-data-has-landed).
- **Deploy history:** the pack's deployments and rollbacks with **Roll back to this** for each kept version.

#### 29.3.2 One connector: its own page

In *Admin → Connectors* the connector name is a link to `/admin/connectors/<name>` (the *Used by* column links to the packs):

It shows the plugin, where the connector is defined (file, pack or the deprecated `application.yaml`), whether it is on, its **status** and the plugin's own health,
the time of its last update, and, when it failed, *next retry in Ns (attempt k)* with **Retry now**. **TLS** says whether it is on, which protocols, whether the
host name is checked and, for every certificate the settings name, **when it expires** (a warning under 30 days, *expired* in red). Below: the kinds it serves, the
packs and kinds that use it (links), the **settings in effect** with credentials masked as `***`, the file as read-only text and the kept earlier versions.
**Edit** opens the same editor as the list, **Test connection** opens it on the Test tab and runs the test, **Compare or restore** opens the History tab,
**Disable/Enable** and **Reset to pack default** (or **Delete**, for a file no pack suggests) work as on the list, with the same questions when packs use the connector.
Both pages are for administrators, work in both themes and on a phone, where every link and button is at least 44 px:

### 29.4 Admin → Connectors → Index: reload type-ahead for a past day

Worked example: a curve was corrected in last Friday's data and type-ahead for that date still misses it.

1. Open *Admin → Connectors* and click the connector (for example `market-store`). Under **Index** every kind is listed by
   business day with where it is held (memory or disk), its ids, size and when it was built, and the line above says when the
   automatic check last ran, runs next and last found a change.
2. Click **Reload** on Friday's row (or **Reload kind** for the kind, or **Reload all**). The row changes to
   *rebuilding* with a progress message, then to *fresh* with a new build time. Type-ahead for that date keeps answering from
   the old day until the new one is ready.
3. If a reload of the connector is already running, the message says so; wait for it. If a day cannot be read, its row
   shows *failed* and the reason, and the old day stays in use.

*Admin → Health* has **Reload index** on each connector that keeps several days. Reloads are for administrators only and are
written to the audit log. See [OPERATIONS_GUIDE.md section 14.4](OPERATIONS_GUIDE.md#144-the-multi-day-type-ahead-index).

### 29.5 Admin → Health: is everything up?

Worked example: check that every data source is up.

1. Open *Admin → Health* (`/admin/health`). At the top is the overall state, **UP**, **DEGRADED** or
   **DOWN**, and a summary. The **Components** table lists every engine, connector, pack and module, worst first: its type, name, status, the
   reasons and when it was checked ([LIFECYCLE.md section 7](../architecture/LIFECYCLE.md#7-health-and-stats)). Below it, each connector (for example `market-store`, `demo`)
   shows its state, reads, errors and p50/p99 read times. A Delta Lake connector whose folder is missing
   shows `DOWN: no Delta tables under …`; one with a table or date it cannot read shows **DEGRADED** and names it
   (`DEGRADED: cannot read ir-curve 2026-09-30: …`).
2. The page refreshes itself every 5 seconds. The same figures are at `GET /api/v1/admin/health` for
   external monitoring:

   ```bash
   curl -s localhost:18480/api/v1/admin/health | python3 -c 'import json,sys; d=json.load(sys.stdin); print(d["status"], d["summary"])'
   ```

   You should see:

   ```text
   UP {'packs': 12, 'sources': 18, 'sourcesDown': 0, 'failedToStart': 0, 'packsWithProblems': 0}
   ```

3. A shorter list of sources, with their kinds and health, needs no admin rights:

   ```bash
   curl -s localhost:18480/api/v1/sources
   ```

A connector whose plugin is installed but has no settings (a Kafka connector without `topics`, a feed without
`feed`) stays **idle**: it is not started and is not counted as failed. Anything else that is not **UP** is
explained in [OPERATIONS_GUIDE.md section 20.1](OPERATIONS_GUIDE.md#201-source-down-or-slow). A connector a pack names but that has no file shows as *not configured* (its kinds answer `DRS-1011`);
an administrator creates it in *Admin → Connectors*, and a connector file with a mistake is listed on Health as a bad file while the last good configuration keeps running.

### 29.6 Admin → Data loads: the inbox, the upload and the lakes

The **Data loads** page has four tabs: **Loads** (what each pack expects and what landed), **Inbox** and **Upload** (while the data inbox runs
somewhere in the cluster), **Feeds** (the public-data feeds and their runs) and **Load a file into a lake**, which opens the Lakes page.

**Upload is the one way a file reaches a table from the browser.** It takes the file, builds its `.ready` from a form, checks both against the
kind's contract and pushes the pair to the data inbox; the server loads it, exactly as it loads a file dropped in the inbox folder or sent with
`drishti.py dataload ready`. The console writes into no lake itself and opens no lake folder: it asks the server (the page works the same on a console
on another machine). The steps, the checks, the replace question and the command line are in
[DATA_LAKE_GUIDE.md section 3.5](DATA_LAKE_GUIDE.md#35-upload-a-file-and-build-its-ready-admin--data-loads--upload); a token needs `loads:write`, and the
push is audited with the file's SHA-256 and the `.ready` text.

**Lakes** (`/admin/lakes`) lists every lake file under `config/lakes/` (in production, the site folder's, [OPERATIONS_GUIDE.md](OPERATIONS_GUIDE.md#production-deployment-linux))
and, per lake, a count such as *183 configured* or *5 configured, 3 fallback*. Open a lake to see each of its tables **by its symbolic name**
(`market.ir-curve`, `macro.economy`) with:

| Column | Says |
|---|---|
| Location | where the name resolves: an absolute path or URI |
| Format, Contract | `delta` or `iceberg`; the kind's contract the table is read by |
| **How** | **configured**: the lake file gives the table its own `uri:` (or `${lake.root}/...`). **Fallback**: no entry; the layout puts it at `<root>/<domain>/<table>` |
| Rows, files, bytes, dates | read from the table's own log; no data file is opened |

A fallback works, but it is a guess about a folder layout. The production profile refuses to start while any table the server reads is a fallback
([PRODUCTION_STANDARD.md](../admin/PRODUCTION_STANDARD.md), rule T1); to fix it, run `drishti.py lake entries` (it lists the entries a lake still lacks,
`--write` writes them from where the layout puts the tables today) and review the file. An organisation's own lake is bound the same way, entry by entry:
[TABLE_CATALOGUE.md, Binding an external lake](../admin/TABLE_CATALOGUE.md#binding-a-banks-external-lake). A table's page lists its business
dates, columns and runs; **Maintain** (compaction, vacuum, Iceberg orphan files) runs the lake tools beside the lakes, so it is offered on a console that
has them ([DATA_LAKE_GUIDE.md section 2.2.1](DATA_LAKE_GUIDE.md#221-tables-by-symbolic-name-where-a-name-is)).

**Admin changes go to the site folder.** Everything an administrator saves in these pages (a lake entry, a connector, a switch, a routing rule) is written
to the site folder (`drishti.site.dir`), never into the release; the release folder is read only. Which folder it is, how to give it to the service
user and how the layers combine are in [OPERATIONS_GUIDE.md, Lay out the machine](OPERATIONS_GUIDE.md#production-deployment-linux).


### 29.7 Admin → Jobs: the scheduled jobs

Everything the server does on a clock is a job of its one scheduler ([OPERATIONS_GUIDE.md section 16.6](OPERATIONS_GUIDE.md#166-the-servers-own-clock-drishti-jobs)).
From the command line, as an administrator (`$ADMIN`):

```bash
curl -s -H "Authorization: Bearer $ADMIN" http://localhost:18480/api/v1/admin/jobs                      # this server's jobs
curl -s -H "Authorization: Bearer $ADMIN" http://localhost:18480/api/v1/admin/jobs/host/alerts          # one job and its runs
curl -s -X POST -H "Authorization: Bearer $ADMIN" -H "Content-Type: application/json" \
     -d '{"reason": "checked by hand"}' http://localhost:18480/api/v1/admin/jobs/host/alerts/run         # run, pause, resume, skip-next
curl -s -X POST -H "Authorization: Bearer $ADMIN" http://localhost:18480/api/v1/admin/jobs/runs/<run>/cancel
```

**The page** (*Admin → Jobs*, `/admin/jobs`; GenUI on, `drishti.genui.enabled`) lists the same jobs grouped by module, each module headed by its
jobs in one line (how many, how many paused, off or unhealthy); find a job by a word of its id, title or module, or narrow by state. Click a job:
a drawer shows its schedule in words, its state and why, its next fire, its last run and its health, its last 20 runs (what started each, the
fire it was for, its state, its seconds and its words) and a trend of their seconds. **Act on this job** runs it now, pauses, resumes or skips its
next fire, with an optional reason; the server asks first, in its own words, and a refused Run now (the job is off, or another node runs it) says
why. **Cancel** on a run's row asks a run in flight to stop. Every action is audited as the route audits it. The page lists this server's jobs;
a job that fires more often than every 5 minutes shows few runs (only its changes of state are journalled).

The page is the core's own application `jobs` (`<home>/kernel/apps/jobs`, the setting `drishti.genui.kernel-apps.dir`), served as a promoted
application: if its folder lacks its `app.lock` or `review.json`, or an action it names changed since its review, the server refuses it and
*Applications* says why.

## 30. Drishti Events: join, or stay out

Drishti Events is a separate server that carries **signals** between the applications one person has open: "this instrument was
picked", "this book is in focus". It never carries data: an application that hears a signal loads the figures itself, under its own
rights. Whether this instance joins is **configuration only, and off as shipped**. Off means exactly as before: no Events button, no
script for it, no ticket asked, no connection opened, and the pages' Content-Security-Policy unchanged.

**Joining.** Three steps; each takes effect at the next start.

1. At the Events server, register the console as an application: its public origin (for example `https://drishti.example.org`) under
   `drishti.events.apps`, a realm, and an application key in an environment variable there (the Events server's own guide).
2. The console's `events:` block (`drishti-console/config/application.yaml`, or the site settings):

   ```yaml
   events:
     enabled: true                              # DRISHTI_EVENTS_ENABLED
     url: wss://events.example.org/events       # DRISHTI_EVENTS_URL: the Events server's WebSocket address
     sign_in: auto                              # oidc | ticket | auto
   ```

3. How each person's Events ticket is minted. The page only ever gets that short ticket; the person's ID token and the application key
   never reach the browser, a log or the audit. Both modes need, on the Drishti server, `drishti.events.client.enabled: true`,
   `drishti.events.client.url` (the Events server's public `https://` address, reached directly, not through the browsers' proxy) and the
   application key (at least 32 characters) in the environment variable that `drishti.events.client.key-env` names (default
   `DRISHTI_EVENTS_APP_KEY`); the key is never written in a settings file.
   - **oidc** (`sign_in: oidc`; the default when the console signs people in with single sign-on, `auth.oidc`): at sign-in the console
     keeps the person's ID token in an HttpOnly cookie read only by `POST /api/events-ticket`, sealed with a key derived from
     `auth.session_secret`, so the browser holds bytes it cannot read. On a ticket request the console opens it and the server posts it,
     server to server, to the Events server, which takes the person, roles and groups from it. Server: `drishti.events.client.sign-in:
     id-token`. Events server: the console's application with `require-id-token: true`, `id-token-audience` = the console's client id
     (`auth.oidc.client_id`), its `groups` list, and `oidc.issuer` = the console's provider. Choose `oidc.subject-claim` at the Events
     server so that it gives the same user id the other applications of the console's realm name; otherwise one person becomes two.
     When the kept token has run out, the person is asked to sign in again: a key ticket is **never** used instead.
   - **ticket** (`sign_in: ticket`; a console with its own sign-in, and demonstrations): the server mints a ticket for the signed-in person
     with the application key. Server: `drishti.events.client.sign-in: key`. Events server: `require-id-token: false`.

   The two modes never mix: a server in `id-token` mode refuses a request without an ID token, a server in `key` mode refuses one with an
   ID token, and Admin → Health names the mode and says *misconfigured* when the console and the server disagree.

Every key is in [CONFIGURATION.md](../admin/CONFIGURATION.md) (`events.*` for the console, `drishti.events.client.*` for the server).

**What people get.** An **Events** button in the top bar of every page (and in the phone bar), with a dot and words for screen readers:
connected, off, or unreachable. Its menu holds the person's two switches, **Share** and **Receive**, one pair for all their
applications, kept at the Events server. An administrator's default and locks per role are set at the Events server
(`drishti.events.switches`); a locked switch is drawn locked with its reason.

**Admin → Health** has an **Events** line: *off* while the console has not joined (nothing is asked then); joined, what the server's
Events Java client finds: *connected* (the Events server's `/health` says UP), *unreachable* with the reason, or *off* when the server has
not joined (`drishti.events.client.*`), in which case a console that signs people in with tickets cannot connect its Events button. It
names the sign-in (the person's ID token, or the application key) and says *misconfigured* when the console's `sign_in` and the server's
`drishti.events.client.sign-in` disagree. The server's answer is `GET /api/v1/admin/events` (administrators).

**When the Events server is down.** The console works as before: pages draw without waiting, the button says "cannot be reached" and
tries again with a growing pause, and `POST /api/events-ticket` answers 503 within a few seconds; the server logs it at most once a minute.
When the Events server refuses the sign-in (an expired or foreign ID token, a paused address), the answer is 401 and the button shows
Events off; the console itself is unaffected.

**What it does not do yet.** The console shows and sets the two switches and stays connected while either is on; its own pages do not yet
share or follow picks through Drishti Events (which signals a page publishes and listens to is not configurable yet). With both switches
off the connection is closed, so a switch turned back on in another tab shows in this tab at its next page load or when the menu is opened.

