---
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. Drishti Math. Proprietary: see LICENSE.
title: "Memory: spans, mapped files, the workspace, leases and the Arrow adapter"
covers: math-core 0.1.0 (package memory), math-arrow 0.1.0
---

<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->
# Memory

This page is for integrators: how Drishti Math reads data it does not own, where its results and temporaries live, how data larger than
the heap or larger than 2 GiB is handled, and what a caller must keep true. The first views (`Vec`, `Mat`) are in
[Numerics, part 1](guide/NUMERICS.md); the hands-on version of this page is [Tutorial 2](tutorials/02-larger-than-the-heap.md); the
signatures, with their complexity and accuracy lines, are in the generated [reference](reference/README.md).

## 1. The model in six rules

1. **The host owns the memory.** Inputs are views over heap arrays, direct buffers, mapped files or Arrow buffers. The library copies
   nothing it does not have to, caches nothing, and keeps no view after a call returns.
2. **Views are read-only by default.** Writable types (`MutableVec`, `MutableMat`, `MutableSpan`) are separate types; a read-only view can
   never be turned into a writable one.
3. **Results and scratch come from a `Workspace`** the caller passes: off-heap slabs, pooled and reused, up to a byte cap; above the cap a
   mapped spill file in a folder the host names, or a refusal in words.
4. **Data above 2 GiB, or in several pieces, is a `Span`**: a sequence of chunks addressed by a `long`.
5. **Every access through a span checks a `Lease`.** After the host closes the lease, access throws a `MathException` that names the
   storage, instead of reading released memory.
6. **Algorithms that can be chunked are**: they read a span once, in order, through one block of 128 values, and keep O(1) or O(log n)
   state. Algorithms that need the whole matrix say so up front.

Heap use is bounded and documented per function; off-heap use is bounded by the workspace cap; the operating system pages mapped data in
and out, so resident memory follows what is being read, not the file size.

## 2. Span: one sequence of many chunks

**What.** A `Span` is `chunks[0] ++ chunks[1] ++ ...`, each chunk one `Vec` of at most 2^31 - 1 values (a `ByteBuffer` cannot hold more).
`length()` is a `long`; `get(i)`, `read(from, dst, at, n)`, `slice(from, to)` and `chunk(i)` address it. Empty chunks are dropped when the span
is made. `MutableSpan` is the writable counterpart (`set`, `write`, `fill`); `asSpan()` gives the read-only view of the same chunks.

**Algorithm.** `chunkStart[i]` holds the index of the first value of chunk `i` and `chunkStart[k]` the length. Value `i` is in chunk `c`
where `chunkStart[c] <= i < chunkStart[c+1]`, found by binary search. A bulk `read` finds the first chunk once, then copies from chunk to
chunk without searching again, so a sequential scan costs O(log chunks) once, not per value.

**Complexity.** `get`: O(log chunks). `read` of `n` values: O(log chunks + n). `slice`: O(chunks). No copy of values anywhere except `read`
and `toArray`.

**Edge cases.** An index or range outside the span throws `IndexOutOfBoundsException`; a lease that is closed throws `MathException`.
Chunks may be strided views (a column of a row-major matrix) and may have any lengths, including 1.

## 3. SpanReduce: reductions that cross chunk borders without changing the bits

**The maths.** The library's one summation order cuts the terms `t_0, t_1, ...` into blocks of 128 counted from the first term, sums each
block left to right, and combines the block sums pairwise (see [Numerics, part 1](guide/NUMERICS.md), section 3). The order depends only
on the sequence of terms, not on how the sequence is stored. `SpanReduce.sum`, `asum` and `dot` read the span in blocks of 128 **counted
from the start of the span**, using `read`, which fills a block from the end of one chunk and the start of the next when a block straddles a border.
So each block holds the same 128 terms as in a single array, and each result equals `Reduce.sum`, `Reduce.asum` and `Reduce.dot` of the same
values in one array **bit for bit**, whatever the chunk lengths are and whether or not the two operands of a `dot` have the same chunk borders.

**Accuracy.** The bound of the `Reduce` function: `|sum - exact| <= (log2(n/128) + 127) u sum|x|`, `u = 2^-53`. Tests: chunkings drawn from a seeded
generator (chunks of 1 to 700 values) on `n` of 0, 1, 127, 128, 129, 1,000 and 20,001 compare `==` with `Reduce`; and the value is compared with
Apache Commons Math 3.6.1, which is on the **test** classpath only, as an independent reference, within the sum of the two error bounds.
`min` and `max` are exact; a NaN anywhere gives NaN; ties are irrelevant for values; an empty span is a `MathException`.

**`gemvRows(a, rows, cols, x, y)`.** `y := A x` for a row-major `rows x cols` matrix held in one span, for example a mapped P&L store with
one row per position and one column per scenario. Row `i` is read once into one heap row of `cols` values and `y[i] = Reduce.dot(row_i, x)`:
the same bits as the dot product of that row. Heap: `8 cols` bytes, whatever `rows` is; time O(rows cols); the file is read once, in order, so the
operating system's read-ahead works. (A row-blocked `gemm` over a span is not provided.)

## 4. MappedFile: a file of float64 values as a span

`MappedFile.create(file, values, byteOrder, chunkDoubles)` makes a new file of zeros (never overwriting an existing one) and maps it writable;
`openReadOnly(file, byteOrder, chunkDoubles)` maps an existing file whose size is a multiple of 8 bytes. The file is cut into chunks of at most
`chunkDoubles` values (default 2^27, 1 GiB; a `ByteBuffer` holds under 2 GiB), each mapped separately, so a file of any length is one span.
Arrow and Parquet store little-endian; the byte order is a parameter so that the same code reads big-endian data.

**Lifetime.** `close()` closes the lease and the file channel. A mapped `ByteBuffer` has no explicit unmap: the operating system releases the mapping when the
garbage collector releases the buffers, which is why safety rests on the lease and not on the mapping. On Linux a file can be deleted while mapped;
the workspace closes the channel first and then deletes, and on a platform that refuses it says so in its health reasons and removes the file at exit.

**Complexity and memory.** Opening is O(chunks); no value is read. Heap: a few objects per chunk. Resident memory: whatever the operating system keeps
of the pages that were touched; reading a 41 MB store front to back is one sequential pass.

**Edge cases.** An odd size is refused naming the byte count; a missing file and an existing file for `create` are refused in words; an empty file is an
empty span; a read-only file refuses `mutableSpan()`; `flush()` forces written values to disk (`MappedByteBuffer.force`).

## 5. Workspace: results and scratch with a cap and a spill

**What.** `new Workspace(Options)`; `Options` holds the in-memory cap in bytes, an optional spill folder, a spill cap in bytes and the chunk length.
`allocate(n)` returns a `Scratch`: `n` zero values as a `MutableSpan`, valid until `close()` (which closes its lease, so a stale reference throws).

**Algorithm.**
1. The request is cut into chunks of at most `chunkDoubles` values; the last chunk is rounded up to a power of two (at least 1,024 values) so that closed
   slabs fit later requests of similar size. The visible length is exactly `n`.
2. If `inUse + need <= cap` the chunks come from the pool of closed slabs or from `ByteBuffer.allocateDirect`, and are zero-filled. If the pooled slabs are what
   stands in the way, the pool is dropped first: pooled plus in-use memory never exceeds the cap.
3. Otherwise, if a spill folder is set and `spilled + n * 8 <= spillCap`, the scratch is a new mapped file `drishti_math_scratch_<pid>_<n>.bin` in that
   folder, deleted when the scratch closes.
4. Otherwise the request is refused with a `MathException` that states the cap, what is in use, what was asked and whether a spill folder or spill cap is the limit.

**Why this.** One allocation per call is the cost this design removes: kernels asking for the same sizes reuse the same slabs. The cap makes the
off-heap use a number the host can promise (it also sets `-XX:MaxDirectMemorySize`). Spill keeps a large intermediate result possible without the heap.
The library never chooses a folder: the host names it (for Drishti the data tmp folder, never the system temp folder).

**Health.** `health()` is UP; DEGRADED with the byte count and folder while any scratch is spilled or a spill file could not be removed; DOWN after `close()`.
`peakBytes()`, `usedBytes()`, `spilledBytes()` and `spillCount()` are there for the host's metrics. `close()` closes every open scratch, drops the pool and removes
the spill files; it is safe to call twice.

**Thread safety.** Allocation and release are synchronized. A scratch is for one thread at a time (spans are not synchronized).

## 6. Lease: the host's right to release

A `Lease` is a name, an open flag and a stack of close actions. `Span.of(lease, chunks...)` makes every access check it. A host that owns Arrow batches, a
mapped file or an engine-API lease closes the lease when the batches may be released; any view still held by a consumer then throws instead of reading memory
that is gone. Close actions run newest first, exactly once, and a failing action does not stop the others (the first failure is rethrown, the rest are
suppressed). The library has no dependency on the Drishti engine API: the consumer adapts the engine API's lease with one close action that closes it.

**What a lease does not do.** A `Vec` taken from `span.chunk(i)` is a plain view and does not check the lease; it is valid for the duration of the call that
received the span, which is the rule of section 1. Code that must be safe against late access goes through the span.

## 7. Arrow adapter (`math-arrow`)

`ArrowViews.vec(Float8Vector)` is a `Vec` over the column's data buffer (little-endian, contiguous): no copy, so a later change to the column is visible
through the view (tested). `ArrowViews.span(lease, columns)` makes one span of one chunk per record batch. A column with nulls would expose garbage under the
null slots, so `vec` refuses it in words and `ArrowViews.nullsAsNaN(column)` copies it into a heap array with NaN for each null. `ArrowViews.toArrow(vec, name,
allocator)` copies a view into a new column the caller closes. `math-arrow` is the only module that imports Arrow (a guard checks it). It depends on
`arrow-vector` and `arrow-memory-core` 20.0.0, which bring Jackson and SLF4J as their own dependencies; the host chooses the allocator implementation
(`arrow-memory-netty` or `arrow-memory-unsafe`) and, on Java 17 and later, passes `--add-opens=java.base/java.nio=ALL-UNNAMED`, as for any Arrow use. The Arrow C
Data Interface for hand-off between libraries is not provided.

## 7b. Mapped Arrow files

`MappedArrowFile.open(path)` maps an Arrow IPC *file* read-only and reads it in place through the flatbuffer footer: the values, validity, offsets and list buffers of each record batch are read-only little-endian slices of the map, with no allocator and no copy. `ArrowViews.span(file, column, lease)` is one chunk per batch over a float64 column without nulls; `ArrowViews.mat(file, column, batch)` is a row-major `Mat` over a fixed-size list of float64; `ArrowViews.nullsAsNaN(file, column, batch)` is the one copy (NaN for every null). The map is in pieces of at most 2 GB cut between batches, so a file of any size is read, a single batch over 2 GB is refused. Refused in words: compressed bodies, big-endian files, delta dictionaries (or more than one dictionary batch for a field), types outside int64, float64, bool, utf8, date32, timestamp[us, UTC], decimal128, dictionary<int32, utf8> and fixed-size list of float64, and a torn file. `close()` drops the references; Java 21 has no explicit unmap, so the system releases the memory when the last slice is collected.

## 8. Limits and sizes

| Thing | Limit | Why |
|---|---|---|
| values in a chunk | 2^31 - 1 (default chunk 2^27) | `ByteBuffer` capacity is an `int` |
| values in a span | 2^63 - 1 | `long` addressing |
| heap per chunked reduction | one or two blocks of 128 values (1 to 2 KiB) | the summation order |
| heap per `gemvRows` | `8 cols` bytes | one row at a time |
| workspace | the cap and the spill cap of its options | the host's promise |

## 9. What is not here yet

Chunked statistics (quantiles by histogram select, covariance by blocks, normal equations), a row-blocked `gemm` over spans,
the native zero-copy path, `plan()` for algorithms that need the whole matrix (decompositions, part 2), and the Arrow C Data Interface.

See also: [Tutorial 10](tutorials/10-arrow-in-and-out.md) (Arrow columns in and out), [pitfalls and memory](guide/PITFALLS.md).
