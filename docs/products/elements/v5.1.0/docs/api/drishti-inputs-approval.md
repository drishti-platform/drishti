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

# drishti-inputs-approval

The approval panel for a proposed change

Bundle `elements/drishti-inputs-approval/drishti_inputs_approval.js`, global `Drishti.elements.inputs_approval`, declarations `elements/drishti-inputs-approval/drishti-inputs-approval.d.ts`; layer 5, stability [stable](../POLICY.md#stability-tiers), since 3.7.0, bundle 25,838 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-keys`](drishti-keys.md), [`drishti-values`](drishti-values.md), [`drishti-inputs-core`](drishti-inputs-core.md), [`drishti-inputs-code`](drishti-inputs-code.md), [`drishti-inputs-forms`](drishti-inputs-forms.md) |

## drishti_approval-model.js

### `APPROVAL_STATES`

The states an earlier approval may be in.

### `riskyFields(payload, paths)`

Each risky path with its value, or "not in the request" when the payload has nothing there.

| Parameter | Type | Meaning |
|---|---|---|
| `payload` | `*` |  |
| `paths` | `string[]` |  |

Returns `Array&lt;{path: string, present: boolean, value: *}&gt;`.

### `payloadRows(payload, risky)`

The payload as rows of a tree (every object and array a row with its children after it), each marked when its path is risky.

| Parameter | Type | Meaning |
|---|---|---|
| `payload` | `*` |  |
| `[risky]` | `string[]` |  |

Returns `Array&lt;{path: string, key: string, depth: number, value: *, branch: boolean, risky: boolean, size: number}&gt;`.

### `approvalRows(list, amended)`

The approvals as the panel lists them: a void one says "void: &lt;reason&gt;", an amended request voids every earlier one on screen only.

| Parameter | Type | Meaning |
|---|---|---|
| `list` | `ApprovalEntry[]` |  |
| `[amended]` | `boolean` | the person edited the request here: every earlier approval is void: amended |

Returns `Array&lt;{who: string, at: *, state: string, text: string, void: boolean}&gt;`.

### `actionKeys(actions, taken)`

The letter that triggers each action (the first letter of its label when unique among the actions and not one of the panel's own keys).

| Parameter | Type | Meaning |
|---|---|---|
| `actions` | `Array&lt;{id: string, label: string}&gt;` |  |
| `[taken]` | `string[]` | letters the panel uses (E, J, K) |

Returns `Object&lt;string, string&gt;`: action id to a lower-case letter.

### `amendment(before, after)`

What an amendment changed: the leaf changes and the two JSON texts (for a diff).

| Parameter | Type | Meaning |
|---|---|---|
| `before` | `*` |  |
| `after` | `*` |  |

Returns `{rows: Array&lt;{path: string, old: *, value: *}&gt;, before: string, after: string}`.

### `deadlineMs(v)`

A time as milliseconds, or null.

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `?number`.

## drishti_approval.js

### `APPROVAL_PART`

The part's name.

## Types of drishti-inputs-approval

### `ApprovalEntry` : `Object`

One earlier decision on the request.

| Name | Type | Meaning |
|---|---|---|
| `who` | `string` |  |
| `[at]` | `(number\|string)` |  |
| `state` | `('approved'\|'void'\|'rejected')` |  |
| `[reason]` | `string` |  |

### `ApprovalRequest` : `Object`

A request put to someone to decide.

| Name | Type | Meaning |
|---|---|---|
| `subject` | `string` | what is being decided, in words |
| `payload` | `*` | the whole proposal (JSON) |
| `[schema]` | `import('./drishti_schema.js').FieldSchema` | when given (and the panel has `check`), the person may edit the payload |
| `hash` | `string` | an opaque string given by the host (a digest of what is shown), sent back unchanged with the decision |
| `[risky]` | `string[]` | paths into the payload to check first ("legs[1].notional") |
| `[context]` | `Array&lt;{label: string, text: string, tone?: string}&gt;` | further cells |
| `[deadline]` | `(number\|string)` | ISO text or milliseconds since the epoch |
| `[approvals]` | `ApprovalEntry[]` |  |
| `[mayApproveOwnEdit]` | `boolean` | true: the person who edited may also take the main action (default false) |

### `ApprovalOptions` : `Object`

The options of the approval panel.

| Name | Type | Meaning |
|---|---|---|
| `request` | `import('./drishti_approval-model.js').ApprovalRequest` |  |
| `decide` | `function({decision: string, hash: string, reason: string, amended: (Object\|undefined)}): (Promise&lt;*&gt;\|*)` | the host's hook; a rejection that is stale (see staleCode) makes the panel ask for a reload |
| `[check]` | `function(*): Promise&lt;{hash: string, problems: (Array&lt;{path: string, message: string}&gt;\|undefined)}&gt;` | the host re-hashes an amendment (Edit is offered only when this and request.schema are both given) |
| `[actions]` | `Array&lt;{id: string, label: string, tone: string, needsReason: boolean}&gt;` | the decisions, the first the main one (default Approve and Reject) |
| `[reason='optional']` | `('required'\|'optional'\|'none')` |  |
| `[keys=true]` | `(boolean\|{register: function(Object): function(): void})` | true: the panel's own key registry; a host's registry (its KeysSheet lists them); false: none |
| `[now]` | `function(): number` | the clock in ms (default Date.now), for a test |
| `[staleCode]` | `string` | the error code that means the request changed (default: any error with stale: true) |
