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

# Switches and the override store

Every on/off an administrator sets at run time is an entry of one ledger in the Drishti database. No switch is written to a file. An
administrator's edit of a connector is a row of a second table, the override store. This page is the one home of the ledger's scopes,
precedence, table, start and cluster behaviour, and of the override store. The click path is [ADMIN_GUIDE.md](../guides/ADMIN_GUIDE.md); the
connector how-to is [DATA_GUIDE.md](../guides/DATA_GUIDE.md).

## 1. What a switch is

A switch is one row of the ledger: a scope, a name, a grantee (`*` is everyone), on or off, a reason, who set it, and a stamp. The ledger is
the system of record; Drishti\*net spreads it between nodes. A switch reset by an administrator has no opinion, so the layer below decides
again. Only Admin controllers write the ledger (guard G10 in [MICROKERNEL.md](MICROKERNEL.md)).

## 2. Scopes

There are six scopes (`SwitchLedger`):

| Scope | What it switches | Reaches | Set in Admin | Route |
|---|---|---|---|---|
| `command` | one command word (a function) | the whole cluster | Admin → Functions | `POST /api/v1/admin/commands` |
| `pack` | one pack | the whole cluster | Admin → Packs | `POST /api/v1/admin/commands` |
| `connector-writes` | a connector's `writes:` (off unless an entry says on) | the whole cluster | Admin → Connectors | `POST /api/v1/admin/edits/connectors/{name}` (`{on, reason}`) |
| `module` | a module, with its lenses, functions and packs | the whole cluster | Admin → Modules | `POST /api/v1/admin/modules` (a reason is required; the core is always on) |
| `engine` | a hosted engine | this node or every node (the grantee is the node key) | Admin → Engines | `POST /api/v1/admin/engines` |
| `connector` | a connector on or off | the whole cluster | Admin → Connectors | `POST /api/v1/admin/connectors/{name}/enabled` (`{enabled, reason}`) |

## 3. Precedence

The effective value of a switch is decided by the first of these that has an opinion:

1. the launch setting: `drishti.modules.<id>.enabled` or `drishti.engines.<id>.enabled` on the command line or in the environment (or the
   engine's own variable);
2. the ledger entry for this node (engines only);
3. the ledger entry for every node;
4. the site's file (`config/modules`, `config/engines`, the connector file's `enabled`);
5. the release's file;
6. the shipped default (the manifest's or the catalogue's).

Admin names the layer that decided: `setting`, `ledger: this node`, `ledger: all nodes`, `site file`, `release file` or `shipped`.

## 4. The table

Two tables of the identity database, in both complete schema files (SQLite and PostgreSQL; there are no migrations):

- `drishti_switch`: `id`, `scope`, `name`, `grantee`, `enabled` (INTEGER 1 or 0), `reason`, `actor`, `stamp`, `node`, `updated_at`. One row per
  scope, name and grantee.
- `drishti_switch_log`: every applied change once (who, when, why), those learned from a peer included.

## 5. Start and cluster

The ledger is read once at start, with plain JDBC, before any configuration file, and published as a property source below the command line,
the system properties and the environment and above every file. It holds `drishti.engines.<id>.enabled` for this node's entries (else the entries
for every node) and `drishti.sources.connectors.<name>.enabled` for the connectors it switches, so every reader of a switch sees the ledger with
no change of its own.

A database that cannot be read stops the start, in words ("... does not start: the switch ledger ... cannot be read ..."); the server never
falls back to switch files. A missing SQLite file or table is an empty ledger. A node does not ask its peers at start: nodes compare a hash on
gossip and pull what differs, and the newer entry by stamp and node wins. A node that was down during a change starts on its own ledger and
reports "restart needed" once gossip brings the change.

## 6. Behaviour per scope

- **Engine.** A switch's outcome is `live`, `restart needed`, `recorded` (another source still decides), `unchanged` or `blocked`. A hand edit of
  an engine file under a ledger entry that says otherwise is listed "edited in the file" with the outcome `not applied`.
- **Module.** A module's lenses, functions, packs and connectors follow at once; its code loads or unloads at the next start (Admin shows
  *restart needed*). A module not loaded on this node answers `404 DRS-1025`. A hand edit of a module's file under a ledger entry that says
  otherwise is not applied and is kept in the audit log.
- **Connector.** See section 7.

## 7. The override store

An Admin edit of a connector is a row of `drishti_override` (scope `connector`; scope, name, document, removed, version, stamp, node, actor,
reason, updated_at). Earlier texts are kept in `drishti_override_log`, the newest `drishti.overrides.keep` (50) a name. The effective connector is
built in memory, key by key: the pack's template, then the operator's site file (read only), then the Admin override, then secrets. Overrides
travel with the ledger (same hash, same pull).

- **Save** stores only what differs from the layers below. **Reset** withdraws the override. **Restore** saves an earlier text as a new edit.
- **Delete** of a connector that a file or template still defines switches it off and hides it, and answers "<name> is switched off and hidden;
  <where> still defines it: remove that <what> ...".
- A literal credential in an edit is refused: secrets come from the secrets layer.
- `drishti.py connector export NAME [--effective] [--out F]` writes a connector's document, or its effective form, to a file.

## 8. What the server never writes

The server never writes, moves or deletes: connector files, engine files, module files, an operator's packs, BI and table files,
`config/bindings.yaml` or `config/placement.yaml`. Admin's own copies live under the data folder: `<data>/admin/bindings.yaml`,
`<data>/placement/placement.yaml` and `<data>/admin/bi-uploads`. One exception, said plainly: an approved Admin → Configuration key is written
to `application.local.yaml`. The guards that keep this true are in [MICROKERNEL.md](MICROKERNEL.md) section 6.
