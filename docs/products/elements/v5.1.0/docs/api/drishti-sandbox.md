<!--
  Drishti Elements

  Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
  All rights reserved.

  PROPRIETARY.

  This file is the proprietary property of Ashutosh Sinha.
  Copying, use, modification or distribution of this file, via any medium,
  is not permitted except with the express prior written permission of the
  copyright holder.

  See the LICENSE file in the root of this repository.
-->

# drishti-sandbox

Generated code in a sandboxed frame (contract 1.0): the page side that mounts a panel's frame and checks its messages (DrishtiSandbox), the one node builder the page's painter shares with the frame renderer (DrishtiNodes), and the frame runtime, frame sheet, worker prelude, vocabulary and schemas the server serves inside the frame document, pinned by the manifest's hashes

Bundle `elements/drishti-sandbox/drishti_sandbox.js`, global `Drishti.elements.sandbox`, declarations `elements/drishti-sandbox/drishti-sandbox.d.ts`; layer 1, stability [preview](../POLICY.md#stability-tiers), since 5.1.0, bundle 55,992 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md) |

## drishti_sandbox_host.js

### `DrishtiSandbox`

The host API of contract 1.0 (frozen).

### `messageSize(v, limit)`

The size of a message as the contract measures it (section 5, H rule 2), stopping as soon as it passes the limit.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` | the message |
| `limit` | `number` | the size past which counting stops |

Returns `number`: the size in bytes (more than limit when it passed it).

### `typed(kind, v, isState)`

Whether `v` is a value of the declared type (section 5: text, number, boolean, date, and for state list; null for an unset state).

| Parameter | Type | Meaning |
|---|---|---|
| `kind` | `string` | the declared type: 'text', 'number', 'boolean', 'date' or 'list' |
| `v` | `*` | the value |
| `[isState]` | `boolean` | whether the value is a state's (list and null allowed) |

Returns `boolean`.

### `checkFrameMessage(m)`

A frame message checked against frameToHost (messages-1); null when it is outside the hop.

| Parameter | Type | Meaning |
|---|---|---|
| `m` | `*` | the message as received |

Returns `?Object`: the message rebuilt field by field, or null.

## drishti_nodes.js

### `DrishtiNodes`

The one node builder, page side.

### `HOST`

The host widening of the render vocabulary: what the painter's own chrome may use beyond it (trusted code only; the frame never widens).
