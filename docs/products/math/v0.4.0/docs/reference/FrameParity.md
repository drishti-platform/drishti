<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->

# FrameParity

The parity harness (section 3 of `docs/FRAME-CONTRACT.md`): runs every case of a JSONL fixture through an engine and reports the cases whose result differs from the one worked out by hand. Every engine is held to the same fixture.

## `boolean ok()`

True when no case failed.

## `static String difference(Frame expect, Frame got, double tol)`

What differs between the expected and the actual frame, in words; null when they agree (section 3.2 of the contract).

## `static Frame parseFrame(String json)`

A frame of the fixture's JSON form: `{"columns":[{"name":..,"type":..,"values":[..]`]}}.

## `static String toJson(Frame f)`

The fixture's JSON form of a frame (non-finite numbers as the strings NaN, Infinity, -Infinity).
