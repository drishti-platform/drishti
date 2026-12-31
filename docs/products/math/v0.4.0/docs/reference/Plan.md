<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->

# Plan

A plan: a tree of operations over named sources, immutable, written as the canonical JSON of the plan format (version 1) in `docs/FRAME-CONTRACT.md`. A plan names its sources; the frames are given when it runs.

## `Set<String> sources()`

The names of the sources the plan reads, in order of first use.

## `Map<String, com.ash.drishtiplatform.math.frame.model.DataType> check(Map<String, Frame> sources)`

Checks the plan against the given source frames without running it, as every frame engine must before any data moves: a source the plan reads but was not given, an unknown column, a wrong type and every other build-time rule of the contract are refused in words.

## `String toJson()`

The canonical JSON text of the plan: equal plans give equal text.

## `static Plan fromJson(String json)`

Reads the canonical JSON; refuses another version, an unknown operation, a wrong number of inputs or arguments, a missing attribute.

## `String explain()`

The plan as an indented tree, one operation per line, the source at the bottom.

## `Plan optimise()`

The plan after the optimiser: adjacent filters merge into one conjunction and a filter moves below a sort. The result of the plan does not change, only its cost.
