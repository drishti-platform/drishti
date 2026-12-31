<!-- Copyright (c) 2026 Ashutosh Sinha. Specification licence: ../../LICENSE-SPEC.md. -->
# The Rachana specification, `rachana: 1`: language level 1.5

**Normative.** This file is part of [the Rachana specification](SPEC.md): section 2.13 of its document model, kept in a file of its own
so that each file stays readable. Every convention, section number and code of SPEC.md holds here. What each construct writes is
ViewModel contract 1.6 ([SPEC.md, Contract 1.6](SPEC.md#contract-16)).

### 2.13 Level 1.5: how a live entry is shown and how a grid holds its rows [since 1.5]

Level 1.5 adds two things to a Sutra: how a live `data:` entry is **shown**, for every live table whatever feeds it (2.13.1, 2.13.2), and how a `grid` panel **holds its rows** (2.13.3). Every name of
this section has `since: 1.5`: in a Sutra that declares a lower level it is `RCH-2008` with the usual words ("a live mapping on data
'orders' needs Rachana 1.5; this Sutra is written for 1.4 (declare rachana: 1.5 or later at its top)", 2.1 rule 4). **Nothing here
changes a Sutra of level 1.0 to 1.4**: the same text gives the same ViewModel, byte for byte (7.2 rule 2).

**A stream is a host matter. A Sutra never names one.** A Sutra names a live table and nothing else: no tool, no topic, no address, no
arguments, no cursor. Which source feeds the table is the host's declaration (DESIGN.md, live tables), reviewed like any host
configuration, and never written by a model. This section only says how an entry that is live already is painted.

#### 2.13.1 `live:` as a mapping [since 1.5]

**Grammar.** In an entry of `data:` with `table` (2.4), `live` is `true`, `false`, or (level 1.5) a mapping of at most these keys:

| Key | Type | Default | Allowed values | Meaning |
|---|---|---|---|---|
| `every` | duration | one animation frame | a whole number and a unit: `500ms`, `30s`, `5m`, `1h`; above 0 | the least time between paints of this entry's changes. The host is asked for it as `conflate.everyMs` (PROTOCOL 8.4); the view carries it as `LiveRef.everyMs` |
| `flash` | word | `none` | `changes`, `none` | `changes`: a changed cell flashes once; a reader who asks for reduced motion sees no flash. Carried as `LiveRef.flash` (written only for `changes`) |
| `tail` | integer | the table's `append.window` | 1 to 1,000,000 | for an appending table (PROTOCOL 8.6): the rows kept, newest last. Carried as `LiveRef.tail` |
| `stale-after` | duration | the host's | as `every` | after this long with no message and no heartbeat, the panels that read the entry say "stale since hh:mm:ss". It is the host's to act on: it is in the plan (below), not in the view |

`live: {}` is `live: true`. A mapping makes the entry live as `true` does: the entry needs a `key` (`RCH-2072`), and only a `table`
entry can be live (`RCH-2073`). The mapping is the same whatever panels read the entry; a live panel reads it through its `rows:
$.<entry>` (2.3).

**Compile result.** The view's dataset of each live panel carries `live` (contract 1.2) with `everyMs`, `tail` and `flash` added
(contract 1.6) for the keys the entry gives; a key left out is left out of the view. The data plan (`rachana explain --format json`,
SPEC 2.4) of the entry carries `liveOptions: {everyMs?, staleAfterMs?, tail?, flash?}` beside `live: true`, in milliseconds as
the host reads them; an entry with `live: true` or no mapping has none.

**Errors.** `RCH-2008`: a mapping below level 1.5. `RCH-2011`: a key that is not one of the four (the message names them).
`RCH-2012`: an `every` or `stale-after` that is not a duration above 0, a `flash` that is neither `changes` nor `none`, a `tail`
that is not a whole number from 1 to 1,000,000, a `live` that is neither a boolean nor a mapping. `RCH-2072`: no key, as for
`live: true`.

```yaml
rachana: 1.5
sutra: fx-quotes
data:
  quotes: { table: fx_quotes, key: [symbol], live: { every: 500ms, flash: changes, stale-after: 30s } }
  fills:  { table: fills_tail, key: [id], live: { tail: 200 } }   # an appending table: the newest 200 rows are kept
panels:
  - { id: quotes, kind: live, rows: $.quotes, columns: [ { label: Pair, bind: "@.symbol" }, { label: Bid, bind: "@.bid", fmt: number } ] }
```

#### 2.13.2 The state of the feed [since 1.5]

A live table is fed by a host that may be waiting for its source, stale or switched off. The view says so through the dataset's
`feed` (contract 1.6): `{state, since?, reason?}` with `state` one of `live`, `waiting`, `stale`, `off`, **set by the host** when it
answers the request, and kept current by the stream's `status` messages (PROTOCOL 8.7). A Sutra writes nothing for it: no key
of the language sets `feed`. A painter shows the state as a calm chip on every panel that reads the entry ("waiting: source not
reachable", "stale since 09:31:07", "off: not configured"), announced once in a live region, and keeps the last rows it has.
Nothing in `feed` names a source, a tool or a cursor.

#### 2.13.3 A grid's `row-model` [since 1.5]

**Grammar.** A panel of kind `grid` takes `row-model`, a word:

| Word | Meaning | Elements option `rowModel` |
|---|---|---|
| (not written) | the default: columnar | not set: the painter's default (columnar for rows in the page) |
| `columnar` | rows held by column: large or repetitive data, groups, a pivot | `columnar` |
| `client` | plain rows: few rows, or rows that are mostly unique | `client` |
| `auto` | decided from the data (the painter's `autoRows` threshold, 5,000, is its option, not a key) and shown in the grid's about | `auto` |

`rows:` stays the rows expression and is not touched. Rows **held by the server** are the data entry's to say (`mode: server`, 2.4) and a live
table's window is `live:`'s: the painter picks `server` or `window` itself from the dataset, so neither is a word of this key.

**Compile result.** The grid's data (contract 1.6) carries `rowModel` with the word written; a Sutra that does not write the key gives the
same view as before, byte for byte. A view that carries it is stamped contract 1.6; a painter of contract 1.5 is given the view with it cut,
never refused.

**Errors.** `RCH-2008`: the key in a Sutra below 1.5 ("row-model on panel 'trades' needs Rachana 1.5; this Sutra is written for 1.4 (declare
rachana: 1.5 or later at its top)"). `RCH-2011`: the key on a panel that is not a grid: a `tree`, a `table` with `children` ("a tree keeps
plain rows; row-model is a key of grid panels only"), a `live` panel ("a live panel keeps a window of its table"), or any other kind.
`RCH-2012`: a word other than `columnar`, `client` and `auto` (`server` and `window` are named, with where they are said), and a grid whose
`rows` is a plain read of an entry held by the server (`mode: server`), where there are no rows in the page to store.

```yaml
rachana: 1.5
sutra: trades-grid
data:
  trades: { rows: [ { id: T-1, qty: 5 }, { id: T-2, qty: 7 } ] }
panels:
  - { id: trades, kind: grid, rows: $.trades, row-model: client, columns: [ { label: Trade, bind: "@.id" }, { label: Qty, bind: "@.qty" } ] }
```
