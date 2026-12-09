/*
 * Project Drishti · Any data. Any domain. One grammar.
 *
 * Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
 * All rights reserved.
 *
 * PROPRIETARY AND CONFIDENTIAL.
 *
 * This file is the confidential and proprietary property of Ashutosh Sinha.
 * Unauthorised copying, use, modification, distribution or disclosure of this
 * file, via any medium, is strictly prohibited except with the express prior
 * written permission of the copyright holder.
 *
 * See the LICENSE file in the root of this repository for the full terms.
 */
package com.ash.drishtiplatform.framework.server;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * The view equivalence tool's two halves that need no server: the canonical form of a run, and the diff of two runs (i9d, lane H0).
 *
 * <p>A run is one document {@code {"meta": {...}, "views": {"<reader>|<what>": {"status": 200, "body": {...}}}}}, written canonically: keys sorted at
 * every depth, and the {@link #VOLATILE} fields removed, each named with its reason. The diff of two runs lists what changed, grouped by kind of
 * change, then by the normalised path ({@code $.panels[*].data.rows[*].cells[*].text}); a change that an {@code accepted-differences.json} entry covers
 * (kind of change, path pattern, view pattern, a reason in words) is shown apart from the others, and only the others fail the test.
 *
 * <p>Command line: {@code java -cp <test classpath> com.ash.drishtiplatform.framework.server.ViewEquivalenceDiff before.json.gz after.json.gz [accepted-differences.json]}
 * (exit 1 when there is a difference no accepted entry covers).
 */
final class ViewEquivalenceDiff {

    /** Fields removed from every object at any depth before a run is written or compared: name to the reason it is not part of the page. */
    static final Map<String, String> VOLATILE = volatileFields();

    private static Map<String, String> volatileFields() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("tookMs", "wall-clock time the build took");
        m.put("elapsedMs", "wall-clock time of a step");
        m.put("fetchMs", "wall-clock time of the fetch");
        m.put("timings", "wall-clock times of the build's steps");
        m.put("fetchedAt", "the instant the source answered");
        m.put("builtAt", "the instant the view was built");
        m.put("computedAt", "the instant a figure was computed");
        m.put("servedBy", "the cluster node that answered (differs by run)");
        m.put("requestId", "a per-request id");
        m.put("traceId", "a per-request trace id");
        m.put("timestamp", "the instant an error answer was written");
        m.put("updatedAt", "the instant a record or panel's source last wrote (the demo data stamps the moment it was served)");
        m.put("UPDATED_AT", "a Home table's last-update instant (the moment of the run)");
        m.put("UPDATED", "a Home table's last-update time, drawn relative to the moment of the run");
        m.put("generation", "provenance.generation: a counter of the data loads the node has seen, which depends on which tests ran before in the JVM");
        m.put("AGE", "a Home table's age column, relative to the moment of the run");
        return java.util.Collections.unmodifiableMap(m);
    }

    private static final ObjectMapper JSON = new ObjectMapper().enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS);

    private ViewEquivalenceDiff() {}

    // ---- canonical form ----------------------------------------------------------------------------------------

    /** The node with keys sorted at every depth and the volatile fields removed (a new tree; the argument is not changed). */
    static JsonNode canonical(JsonNode n) {
        if (n == null) {
            return JSON.nullNode();
        }
        if (n.isObject()) {
            TreeMap<String, JsonNode> sorted = new TreeMap<>();
            for (Iterator<Map.Entry<String, JsonNode>> it = n.fields(); it.hasNext(); ) {
                var e = it.next();
                if (!VOLATILE.containsKey(e.getKey())) {
                    sorted.put(e.getKey(), canonical(e.getValue()));
                }
            }
            JsonNode label = sorted.get("label");
            JsonNode text = sorted.get("text");
            if (label != null && text != null && text.isTextual() && AGE_LABELS.contains(label.asText()) && AGE_TEXT.matcher(text.asText()).matches()) {
                sorted.put("text", com.fasterxml.jackson.databind.node.TextNode.valueOf("<age>"));   // a relative age drawn at the moment of the run ("0m", then "1m" in a slow one)
            }
            ObjectNode out = JSON.createObjectNode();
            sorted.forEach(out::set);
            return out;
        }
        if (n.isArray()) {
            ArrayNode out = JSON.createArrayNode();
            n.forEach(c -> out.add(canonical(c)));
            return out;
        }
        if (n.isTextual() && GEN_TEXT.matcher(n.asText()).find()) {
            return com.fasterxml.jackson.databind.node.TextNode.valueOf(GEN_TEXT.matcher(n.asText()).replaceAll("gen N"));
        }
        return n;
    }

    /** A Home table's age cell: its column label and a relative age such as "0m", "5s" or "2h", which depend on how long the run took. */
    private static final java.util.Set<String> AGE_LABELS = java.util.Set.of("Updated", "Age");
    private static final java.util.regex.Pattern AGE_TEXT = java.util.regex.Pattern.compile("\\d+[smhd]");

    /** Derived text such as "gen 7" repeats provenance.generation, so it is volatile for the same reason. */
    private static final java.util.regex.Pattern GEN_TEXT = java.util.regex.Pattern.compile("\\bgen \\d+\\b");

    // ---- files -------------------------------------------------------------------------------------------------

    static void write(Path file, JsonNode run) throws IOException {
        Files.createDirectories(file.toAbsolutePath().getParent());
        try (OutputStream out = file.toString().endsWith(".gz") ? new GZIPOutputStream(Files.newOutputStream(file)) : Files.newOutputStream(file)) {
            JSON.writerWithDefaultPrettyPrinter().writeValue(out, run);
        }
    }

    /** A run file, its view bodies put through {@link #canonical} again (so a field added to {@link #VOLATILE} later also leaves an older file). */
    static JsonNode read(Path file) throws IOException {
        JsonNode run;
        try (InputStream in = file.toString().endsWith(".gz") ? new GZIPInputStream(Files.newInputStream(file)) : Files.newInputStream(file)) {
            run = JSON.readTree(in);
        }
        for (Iterator<Map.Entry<String, JsonNode>> it = run.path("views").fields(); it.hasNext(); ) {
            var e = it.next();
            ((ObjectNode) e.getValue()).set("body", canonical(e.getValue().path("body")));
        }
        return run;
    }

    /** The views a run's meta names unstable (they differ between two independent runs of the same code): removed from a run before it is compared. */
    static JsonNode withoutUnstable(JsonNode run, JsonNode baselineMeta) {
        ObjectNode copy = ((ObjectNode) run).deepCopy();
        ObjectNode views = (ObjectNode) copy.path("views");
        baselineMeta.path("unstable").fieldNames().forEachRemaining(views::remove);
        return copy;
    }

    /**
     * The baseline from two independent runs of the same code: the first run, less the views whose canonical form differs between the two (named in
     * {@code meta.unstable}, with the first difference, and not compared later: the pipeline or the data is not deterministic for them). Applied again to
     * the result and a further run it narrows the baseline further (a view that was stable twice and differs the third time), keeping what it named before.
     */
    static JsonNode stabilise(JsonNode first, JsonNode second) {
        ObjectNode out = ((ObjectNode) first).deepCopy();
        ObjectNode unstable = first.path("meta").path("unstable") instanceof ObjectNode u ? u.deepCopy() : JSON.createObjectNode();   // earlier rounds' findings stay
        ObjectNode views = (ObjectNode) out.path("views");
        for (Change c : diff(first, withoutUnstable(second, first.path("meta")))) {
            if (!unstable.has(c.view())) {
                unstable.put(c.view(), c.kind() + " " + c.path());
            }
        }
        unstable.fieldNames().forEachRemaining(views::remove);
        ((ObjectNode) out.path("meta")).set("unstable", unstable);
        ((ObjectNode) out.path("meta")).put("views", views.size());
        return out;
    }

    // ---- diff --------------------------------------------------------------------------------------------------

    /** Kinds of change, in the order the report lists them. */
    static final List<String> KINDS = List.of("VIEW_ADDED", "VIEW_REMOVED", "STATUS_CHANGED", "FIELD_ADDED", "FIELD_REMOVED", "ELEMENT_ADDED",
            "ELEMENT_REMOVED", "TYPE_CHANGED", "VALUE_CHANGED");

    /** One difference: its kind, the view, the exact path, the path with every index as {@code [*]}, and the words. */
    record Change(String kind, String view, String path, String normalised, String detail) {}

    /** The changes from {@code before} to {@code after} (both runs: documents with a {@code views} object). */
    static List<Change> diff(JsonNode before, JsonNode after) {
        List<Change> out = new ArrayList<>();
        JsonNode a = before.path("views");
        JsonNode b = after.path("views");
        TreeSet<String> keys = new TreeSet<>();
        a.fieldNames().forEachRemaining(keys::add);
        b.fieldNames().forEachRemaining(keys::add);
        for (String k : keys) {
            if (!a.has(k)) {
                out.add(new Change("VIEW_ADDED", k, "$", "$", "status " + b.path(k).path("status").asText()));
            } else if (!b.has(k)) {
                out.add(new Change("VIEW_REMOVED", k, "$", "$", "status " + a.path(k).path("status").asText()));
            } else {
                if (!a.path(k).path("status").equals(b.path(k).path("status"))) {
                    out.add(new Change("STATUS_CHANGED", k, "$.status", "$.status", a.path(k).path("status") + " -> " + b.path(k).path("status")));
                }
                walk(k, "$", "$", a.path(k).path("body"), b.path(k).path("body"), out);
            }
        }
        return out;
    }

    private static void walk(String view, String path, String norm, JsonNode a, JsonNode b, List<Change> out) {
        if (a.isObject() && b.isObject()) {
            TreeSet<String> names = new TreeSet<>();
            a.fieldNames().forEachRemaining(names::add);
            b.fieldNames().forEachRemaining(names::add);
            for (String f : names) {
                String p = path + "." + f;
                String np = norm + "." + f;
                if (!a.has(f)) {
                    out.add(new Change("FIELD_ADDED", view, p, np, brief(b.get(f))));
                } else if (!b.has(f)) {
                    out.add(new Change("FIELD_REMOVED", view, p, np, brief(a.get(f))));
                } else {
                    walk(view, p, np, a.get(f), b.get(f), out);
                }
            }
        } else if (a.isArray() && b.isArray()) {
            int n = Math.min(a.size(), b.size());
            for (int i = 0; i < n; i++) {
                walk(view, path + "[" + i + "]", norm + "[*]", a.get(i), b.get(i), out);
            }
            for (int i = n; i < b.size(); i++) {
                out.add(new Change("ELEMENT_ADDED", view, path + "[" + i + "]", norm + "[*]", brief(b.get(i))));
            }
            for (int i = n; i < a.size(); i++) {
                out.add(new Change("ELEMENT_REMOVED", view, path + "[" + i + "]", norm + "[*]", brief(a.get(i))));
            }
        } else if (a.getNodeType() != b.getNodeType() && !(a.isNumber() && b.isNumber())) {
            out.add(new Change("TYPE_CHANGED", view, path, norm, a.getNodeType() + " -> " + b.getNodeType()));
        } else if (!a.equals(b)) {
            out.add(new Change("VALUE_CHANGED", view, path, norm, brief(a) + " -> " + brief(b)));
        }
    }

    private static String brief(JsonNode n) {
        String s = n.toString();
        return s.length() > 90 ? s.substring(0, 87) + "..." : s;
    }

    // ---- accepted differences ----------------------------------------------------------------------------------

    /** One accepted difference: kind of change ({@code *} for any), path pattern, view pattern, and why the owner accepted it. */
    record Accepted(String change, String path, String views, String reason) {

        boolean covers(Change c) {
            return ("*".equals(change) || change.equals(c.kind())) && glob(path, c.normalised(), true) && glob(views == null ? "*" : views, c.view(), false);
        }
    }

    /**
     * A pattern against a string: {@code *} is any run of characters (in a path: not across a dot, a bracket {@code [*]} being literal), {@code **}
     * any run at all; a path pattern also covers everything under it (it matches a prefix ending at a dot or a bracket).
     */
    static boolean glob(String pattern, String text, boolean path) {
        StringBuilder re = new StringBuilder();
        for (int i = 0; i < pattern.length(); i++) {
            char c = pattern.charAt(i);
            if (c == '*' && pattern.startsWith("**", i)) {
                re.append(".*");
                i++;
            } else if (c == '*' && path && i > 0 && pattern.charAt(i - 1) == '[') {
                re.append("\\*");
            } else if (c == '*') {
                re.append(path ? "[^.\\[]*" : ".*");
            } else {
                re.append(Pattern.quote(String.valueOf(c)));
            }
        }
        return Pattern.compile(re + (path ? "(?:[.\\[].*)?" : "")).matcher(text).matches();
    }

    /** The accepted differences of a file ({@code {"accepted": [ {change, path, views, reason} ]}}); none when it is absent. */
    static List<Accepted> accepted(Path file) throws IOException {
        List<Accepted> out = new ArrayList<>();
        if (file == null || !Files.isRegularFile(file)) {
            return out;
        }
        for (JsonNode n : JSON.readTree(Files.readString(file)).path("accepted")) {
            String reason = n.path("reason").asText("");
            if (reason.isBlank()) {
                throw new IllegalArgumentException("an accepted difference names its reason: " + n);
            }
            out.add(new Accepted(n.path("change").asText("*"), n.path("path").asText(), n.path("views").asText("*"), reason));
        }
        return out;
    }

    /** The changes split into those an accepted entry covers (in order of the entries) and the rest. */
    record Result(List<Change> accepted, List<Change> unlisted, Map<Accepted, Integer> uses) {}

    static Result classify(List<Change> changes, List<Accepted> accepted) {
        List<Change> ok = new ArrayList<>();
        List<Change> rest = new ArrayList<>();
        Map<Accepted, Integer> uses = new LinkedHashMap<>();
        accepted.forEach(a -> uses.put(a, 0));
        for (Change c : changes) {
            Accepted by = accepted.stream().filter(a -> a.covers(c)).findFirst().orElse(null);
            if (by == null) {
                rest.add(c);
            } else {
                ok.add(c);
                uses.merge(by, 1, Integer::sum);
            }
        }
        return new Result(ok, rest, uses);
    }

    // ---- report ------------------------------------------------------------------------------------------------

    /** The changes grouped by kind of change, then by normalised path, each with its count and up to {@code samples} examples. */
    static void report(String title, List<Change> changes, PrintStream out, int samples) {
        out.println(title + ": " + changes.size());
        for (String kind : KINDS) {
            Map<String, List<Change>> byPath = new TreeMap<>();
            for (Change c : changes) {
                if (c.kind().equals(kind)) {
                    byPath.computeIfAbsent(c.normalised(), x -> new ArrayList<>()).add(c);
                }
            }
            if (byPath.isEmpty()) {
                continue;
            }
            int total = byPath.values().stream().mapToInt(List::size).sum();
            out.println("  " + kind + " (" + total + ")");
            byPath.forEach((p, list) -> {
                out.println("    " + p + "  x" + list.size() + "  in " + list.stream().map(Change::view).distinct().count() + " views");
                for (int i = 0; i < Math.min(samples, list.size()); i++) {
                    Change c = list.get(i);
                    out.println("      e.g. " + c.view() + " " + c.path() + ": " + c.detail());
                }
            });
        }
    }

    /** Diffs two run files; prints the report; exit status 1 when a change no accepted entry covers remains. */
    public static void main(String[] args) throws IOException {
        if (args.length == 4 && "stabilise".equals(args[0])) {            // stabilise run1 run2 baseline-out
            write(Path.of(args[3]), stabilise(read(Path.of(args[1])), read(Path.of(args[2]))));
            return;
        }
        if (args.length < 2) {
            System.err.println("usage: ViewEquivalenceDiff before.json.gz after.json.gz [accepted-differences.json]\n       ViewEquivalenceDiff stabilise run1.json.gz run2.json.gz baseline.json.gz");
            System.exit(2);
        }
        JsonNode before = read(Path.of(args[0]));
        List<Change> changes = diff(before, withoutUnstable(read(Path.of(args[1])), before.path("meta")));
        Result r = classify(changes, accepted(args.length > 2 ? Path.of(args[2]) : null));
        report("accepted", r.accepted(), System.out, 1);
        report("UNLISTED", r.unlisted(), System.out, 3);
        System.exit(r.unlisted().isEmpty() ? 0 : 1);
    }
}
