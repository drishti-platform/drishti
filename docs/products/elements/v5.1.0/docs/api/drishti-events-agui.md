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

# drishti-events-agui

The AG-UI codec for drishti-events and a turn view: AG-UI's events (run, step, text message, tool call, state snapshot and delta, custom, error) decoded from JSON or a server-sent-events stream, encoded again, and mapped to messages on a topic with no replay; a reducer that keeps one turn (text per message, tool calls, the state object with JSON Patch applied only to it, provisional until the host commits the journal step, resumed from the last committed step after a reconnect); a feed for the threads component's streaming API; and the turn view (a part of the events family, loaded when a page shows an agent's turn)

Bundle `elements/drishti-events-agui/drishti_events_agui.js`, global `Drishti.elements.events_agui`, declarations `elements/drishti-events-agui/drishti-events-agui.d.ts`; layer 3, stability [preview](../POLICY.md#stability-tiers), since 4.0.0, bundle 42,510 bytes. All libraries and what a page pays for each are in [LIBRARIES.md](../LIBRARIES.md).

| | |
|---|---|
| Requires | [`drishti-kernel`](drishti-kernel.md), [`drishti-events-core`](drishti-events-core.md) |
| Provides | `events.part`: `agui` |
| Custom elements | `<drishti-turn>` |

## drishti_agui-codec.js

### `AGUI_TYPES`

The AG-UI event types the codec reads. Any other type is kept as {type, unknown: true} and counted, not an error.

### `AGUI_TOPIC`

The topic's prefix: a turn's events are on agui.&lt;thread&gt;.

### `AGUI_MAX_BYTES`

The most a transport message may be (bytes of text); a longer one is dropped.

### `checkEvent(e)`

Checks an event: true, or what is wrong in words.

| Parameter | Type | Meaning |
|---|---|---|
| `e` | `*` |  |

Returns `(true\|string)`.

### `decodeEvent(input)`

Reads one event from a JSON text or an object.

| Parameter | Type | Meaning |
|---|---|---|
| `input` | `(string\|Object)` |  |

Returns `{event: ?Object, error: ?string}} an event ({type, ..., unknown: true for a type the codec does not read`: ) or why not.

### `encodeEvent(event, o)`

An event as the text a transport sends: JSON, or one server-sent-events record.

| Parameter | Type | Meaning |
|---|---|---|
| `event` | `Object` |  |
| `[o]` | `{as: ('json'\|'sse')}` | default json |

Returns `string`.

### class `AguiDecoder`

A server-sent-events stream's decoder: push the chunks as they arrive (a record may be split between two), get the events each completes.

#### `new AguiDecoder()`

Makes a decoder with nothing buffered.

#### `AguiDecoder.push(chunk)`

Adds the text that arrived and reads every record it completes.

| Parameter | Type | Meaning |
|---|---|---|
| `chunk` | `string` | text as it arrived |

Returns `Object[]`: the events this chunk completed (unknown types and bad records are counted, not returned).

#### `AguiDecoder.flush()`

The stream ended: a last record without its blank line is read.

Returns `Object[]`.

### `topicOf(threadId, prefix)`

The topic of a thread's events: agui.&lt;thread&gt; (the thread id as one topic segment).

| Parameter | Type | Meaning |
|---|---|---|
| `threadId` | `string` |  |
| `[prefix='agui']` | `string` |  |

Returns `string`.

### `toMessage(event, o)`

An event as a drishti-events message on its thread's topic (kind 'agui'; data is the event; no seq and no stream: nothing to replay).

| Parameter | Type | Meaning |
|---|---|---|
| `event` | `Object` | a checked event |
| `o` | `{thread: string, id: string, time: number, source: string, prefix: string}` | thread: the thread id (default: the event's threadId); id: a message id |

Returns `Object`: a message.

### `fromMessage(message)`

The event a message carries, or null when it is not one (another kind, or data that fails checkEvent).

| Parameter | Type | Meaning |
|---|---|---|
| `message` | `Object` |  |

Returns `?Object`.

## drishti_agui-patch.js

### class `PatchError`

Why a patch was refused.

#### `new PatchError(message, index)`

| Parameter | Type | Meaning |
|---|---|---|
| `message` | `string` |  |
| `[index]` | `number` | the operation's position |

### `PATCH_MAX_OPS`

The most operations one patch may carry.

### `applyPatch(state, ops)`

Applies a patch to a copy of a state and returns the new state; the given state is not changed, and nothing changes at all when an operation fails.

| Parameter | Type | Meaning |
|---|---|---|
| `state` | `Object` | the turn's state object |
| `ops` | `Array&lt;{op: string, path: string, value: *, from: string}&gt;` | add, remove, replace, move, copy, test |

Returns `*`: the new state (a root replace may return any JSON value).

### `plainCopy(v)`

A plain JSON copy of a value (what the state is made of).

| Parameter | Type | Meaning |
|---|---|---|
| `v` | `*` |  |

Returns `*`.

## drishti_agui-turn.js

### `TURN_LIMITS`

The limits of one turn (a stream that goes past one is cut and marked, never trusted).

### class `TurnReducer`

The reducer.

#### `new TurnReducer(o)`

| Parameter | Type | Meaning |
|---|---|---|
| `[o]` | `{limits: Object}` | limits: any of TURN_LIMITS to lower or raise |

#### `TurnReducer.on(fn)`

Listens to every change.

| Parameter | Type | Meaning |
|---|---|---|
| `fn` | `function(Object): void` | gets {kind, id?, ...} |

Returns `function(): void`: stops it.

#### `TurnReducer.message(id)`

One message, or null.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `?TurnMessage`.

#### `TurnReducer.toolCall(id)`

One tool call, or null.

| Parameter | Type | Meaning |
|---|---|---|
| `id` | `string` |  |

Returns `?TurnToolCall`.

#### `TurnReducer.apply(e)`

Applies one event. An event that fails its check, names something already committed, or is of a type the reducer does not read is counted, not applied.

| Parameter | Type | Meaning |
|---|---|---|
| `e` | `Object` | an AG-UI event |

Returns `boolean`: whether it changed the turn.

#### `TurnReducer.commit(stepRef, o)`

The host's journal step landed: every message and tool call that is complete and still provisional becomes committed and keeps the step's reference. What is still being written stays provisional. The host may give the journal's own text for a message (a resumed one that lacks its beginning).

| Parameter | Type | Meaning |
|---|---|---|
| `stepRef` | `string` | the journal's reference of the step |
| `[o]` | `{text: Object&lt;string, string&gt;}` | text: {messageId: the committed text} |

Returns `{messages: string[], toolCalls: string[]}`: the ids committed.

#### `TurnReducer.resume(committed)`

After a reconnect: the last committed step first. The turn becomes what the journal holds (messages, tool calls, state), every draft is dropped, and the events that follow continue from there (an event for something committed is ignored; text whose start was missed is marked partial until the host commits it).

| Parameter | Type | Meaning |
|---|---|---|
| `committed` | `{messages: Array, toolCalls: Array, state: Object, stepRef: string, threadId: string, runId: string}` |  |

Returns `void`.

#### `TurnReducer.discard()`

Drops every draft (what is provisional); what is committed stays.

Returns `string[]`: the ids dropped.

### `feedReducer(events, pattern, reducer, fromMessage)`

Feeds a reducer from drishti-events: every AG-UI message on the pattern is applied (messages of another kind are left alone).

| Parameter | Type | Meaning |
|---|---|---|
| `events` | `Object` | an Events (or ScopedEvents) |
| `pattern` | `string` | a topic pattern ('agui.&gt;' or one thread's topic) |
| `reducer` | `TurnReducer` |  |
| `fromMessage` | `function(Object): ?Object` | the codec's fromMessage |

Returns `function(): void`: stops listening.

### `bindThreads(reducer, threads, o)`

Feeds the threads component's streaming API (ELM-015) from a reducer: a message that starts opens a stream, its words are appended, the commit of its step commits the stream, a draft that is discarded aborts it, and after a resume the committed messages the component lacks are added.

| Parameter | Type | Meaning |
|---|---|---|
| `reducer` | `TurnReducer` |  |
| `threads` | `Object` | a Threads (stream(), applyTransaction()) |
| `o` | `{thread: string, author: (string\|function(Object): string)}` | thread: the thread the messages belong to; author: the name shown (default: the role) |

Returns `function(): void`: stops.

## drishti_agui-view.js

### `TURN_EVENTS`

Every event the turn view emits (on view.events, and as drishti:turn-&lt;kebab-name&gt; on its host).

### `TURN_WORDS`

The words the view says; a host passes `words` to say them its own way.

### class `TurnView`

One agent turn, drawn.

#### `new TurnView(host, options)`

| Parameter | Type | Meaning |
|---|---|---|
| `host` | `HTMLElement` |  |
| `[options]` | `TurnOptions` |  |

#### `TurnView.flush()`

Draws what changed now (the view does it once per frame; call it to settle a test).

Returns `void`.

#### `TurnView.destroy()`

Stops listening and empties the host.

Returns `void`.

## drishti_agui-element.js

### `TURN_ELEMENT`

The element's tag name.

### `defineTurnElement(registry, win)`

Defines &lt;drishti-turn&gt; in a registry (once; the bundle does it when it loads in a page).

| Parameter | Type | Meaning |
|---|---|---|
| `[registry]` | `CustomElementRegistry` | default: the window's |
| `[win]` | `Window` | the window whose HTMLElement the element extends |

Returns `boolean`: whether it was defined now.

## drishti_index.js

### `AGUI_PART`

The part's name.

### `install(root)`

Starts drishti-events-agui in a page (the bundle calls it when it loads): defines &lt;drishti-turn&gt;.

| Parameter | Type | Meaning |
|---|---|---|
| `root` | `Window` |  |

Returns `void`.

## Types of drishti-events-agui

### `TurnMessage` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` | the message's id |
| `role` | `string` | assistant, user, system, tool (the agent's word) |
| `text` | `string` | the words that have arrived |
| `complete` | `boolean` | TEXT_MESSAGE_END arrived |
| `state` | `('provisional'\|'committed')` | provisional while it streams, committed once the journal holds it |
| `stepRef` | `?string` | the journal step that committed it |
| `[partial]` | `boolean` | the start was missed (a resume): the text lacks its beginning until the host commits the whole |
| `[interrupted]` | `boolean` | the run ended in an error before the message was complete |
| `[truncated]` | `boolean` | the text was cut at the limit |

### `TurnToolCall` : `Object`

| Name | Type | Meaning |
|---|---|---|
| `id` | `string` | the tool call's id |
| `name` | `string` | the tool's name |
| `messageId` | `?string` | the message it belongs to |
| `args` | `string` | the arguments as text (what arrived so far) |
| `[argsValue]` | `*` | the arguments read as JSON, when complete and valid |
| `complete` | `boolean` | TOOL_CALL_END arrived |
| `[result]` | `*` | the result text |
| `state` | `('provisional'\|'committed')` | provisional while it streams, committed once the journal holds it |
| `stepRef` | `?string` | the journal step that committed it, or null |

### `TurnOptions` : `Object`

The options of the turn view.

| Name | Type | Meaning |
|---|---|---|
| `[reducer]` | `TurnReducer` | the turn to draw (default: a new one, view.reducer) |
| `[label]` | `string` | the name for a screen reader (default "Agent turn") |
| `[words]` | `Object&lt;string, string&gt;` | words to say differently |
| `[maxState=200]` | `number` | the most state values drawn |
| `[schedule]` | `function(function(): void): *` | how a redraw is deferred (default requestAnimationFrame, else a timer; tests pass a function) |
