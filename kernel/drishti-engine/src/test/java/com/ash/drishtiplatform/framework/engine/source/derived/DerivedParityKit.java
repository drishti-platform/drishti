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
package com.ash.drishtiplatform.framework.engine.source.derived;


import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.DataNode;
import com.ash.drishtiplatform.api.EntityDocument;
import com.ash.drishtiplatform.api.EntityReader;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.Provenance;
import com.ash.drishtiplatform.api.SourceContext;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.io.BufferedReader;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ScheduledExecutorService;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;

/**
 * HEAP-vs-DISK parity of derived connectors (i9b D2), as a kit: every derived connector of the given packs, built over the rows a
 * {@link Committed} reader serves once with {@code store: heap} and once with {@code store: disk}, serves the same pages, the same ids and the
 * same search hits. A kind that differs is listed by name. A connector whose source kind has no rows is not built (and not counted). The kernel's
 * own test runs it on fixtures; the modules' test project runs it over every shipped pack.
 */
public final class DerivedParityKit {

    private DerivedParityKit() {
    }

    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory());
    private static final ObjectMapper JSON = new ObjectMapper();
    /** The most rows read of a kind (the newest file of each folder holding it): a parity check, not a benchmark. */
    private static final int ROWS = 4_000;

    /** A connector's settings as the plugin reads them: nested maps as dotted keys. */
    private static void flatten(String prefix, JsonNode n, Map<String, String> out) {
        if (n.isObject()) {
            n.fields().forEachRemaining(e -> flatten(prefix.isEmpty() ? e.getKey() : prefix + "." + e.getKey(), e.getValue(), out));
        } else if (!n.isNull()) {
            out.put(prefix, n.asText());
        }
    }

    /** The committed test rows of a kind as documents (the key columns of its contract make the id). */
    public static final class Committed implements EntityReader {
        private final Path contracts;
        private final Path data;
        private final Map<String, List<EntityDocument>> docs = new LinkedHashMap<>();

        /** @param contracts the folder holding the {@code <kind>.contract.yaml} files (any depth up to 5); @param data the folder holding {@code <kind>/*.jsonl[.gz]} (up to 3 deep) */
        public Committed(Path contracts, Path data) {
            this.contracts = contracts;
            this.data = data;
        }

        private List<EntityDocument> of(String kind) {
            return docs.computeIfAbsent(kind, k -> {
                try {
                    return load(k);
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            });
        }

        private List<EntityDocument> load(String kind) throws Exception {
            List<String> key = new ArrayList<>();
            try (Stream<Path> s = Files.walk(contracts, 5)) {
                for (Path c : s.filter(f -> f.getFileName().toString().equals(kind + ".contract.yaml")).toList()) {
                    YAML.readTree(c.toFile()).path("key").forEach(x -> key.add(x.asText()));
                }
            }
            List<Path> files = new ArrayList<>();
            try (Stream<Path> s = Files.walk(data, 3)) {
                s.filter(Files::isDirectory).filter(d -> d.getFileName().toString().equals(kind)
                        || d.getParent().getFileName().toString().equals("trades") && kind.equals("trade")).forEach(d -> {
                    try (Stream<Path> f = Files.list(d)) {
                        f.filter(x -> x.getFileName().toString().endsWith(".jsonl.gz") || x.getFileName().toString().endsWith(".jsonl")).max(java.util.Comparator.naturalOrder()).ifPresent(files::add);
                    } catch (java.io.IOException e) {
                        throw new java.io.UncheckedIOException(e);
                    }
                });
            }
            List<EntityDocument> out = new ArrayList<>();
            int n = 0;
            for (Path f : files.stream().sorted().toList()) {
                try (InputStream in = gz(f) ? new GZIPInputStream(Files.newInputStream(f)) : Files.newInputStream(f); BufferedReader r = new BufferedReader(new java.io.InputStreamReader(in, StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = r.readLine()) != null && n < ROWS) {
                        JsonNode row = JSON.readTree(line);
                        String id = key.isEmpty() ? String.valueOf(n) : String.join("|", key.stream().map(k -> row.path(k).asText()).toList());
                        EntityRef ref = EntityRef.of(kind, id.isBlank() || id.replace("|", "").isBlank() ? kind + "-row-" + n : id);
                        out.add(new EntityDocument(ref, DataNode.of(JSON.convertValue(row, Object.class)), new Provenance("test", 1, Instant.EPOCH, false, null)));
                        n++;
                    }
                }
            }
            return out;
        }

        private static boolean gz(Path f) {
            return f.getFileName().toString().endsWith(".gz");
        }

        boolean has(String kind) {
            return !of(kind).isEmpty();
        }

        @Override
        public List<EntityRef> list(String kind, AsOf asOf, int limit) {
            return of(kind).stream().map(EntityDocument::ref).limit(limit).toList();
        }

        @Override
        public Map<EntityRef, EntityDocument> read(Collection<EntityRef> refs, AsOf asOf) {
            Map<EntityRef, EntityDocument> by = new LinkedHashMap<>();
            refs.forEach(r -> of(r.kind()).stream().filter(d -> d.ref().equals(r)).findFirst().ifPresent(d -> by.put(r, d)));
            return by;
        }

        @Override
        public boolean documents(String kind, AsOf asOf, java.util.function.Consumer<EntityDocument> sink) {
            of(kind).forEach(sink);
            return true;
        }
    }

    record Ctx(Map<String, String> settings, EntityReader reader) implements SourceContext {
        @Override
        public DataNode parseJson(InputStream in) {
            throw new UnsupportedOperationException();
        }

        @Override
        public ScheduledExecutorService scheduler() {
            return null;
        }
    }

    private static DerivedSourcePlugin built(Map<String, String> settings, String store, Path dir, EntityReader reader) {
        Map<String, String> s = new LinkedHashMap<>(settings);
        s.put("store", store);
        s.put("store-dir", dir.toString());
        DerivedSourcePlugin p = new DerivedSourcePlugin();
        p.start(new Ctx(s, reader));
        return p;
    }

    /**
     * Builds every derived connector of the packs over the reader's rows, heap and disk, and compares them.
     *
     * @param checked receives {@code connector/kind} of every kind compared
     * @return the kinds whose pages or search hits differ, each with what differs (empty: parity)
     */
    public static List<String> sweep(List<Path> packs, Committed reader, Path tmp, Set<String> checked) throws Exception {
        List<String> differing = new ArrayList<>();
        for (Path pack : packs) {
            JsonNode connectors = YAML.readTree(pack.toFile()).path("connectors");
            for (var it = connectors.fields(); it.hasNext(); ) {
                var c = it.next();
                if (!"derived".equals(c.getValue().path("plugin").asText())) {
                    continue;
                }
                Map<String, String> settings = new LinkedHashMap<>();
                flatten("", c.getValue().path("settings"), settings);
                settings.entrySet().removeIf(e -> e.getKey().equals("store") || e.getKey().equals("store-dir"));
                List<String> sources = settings.entrySet().stream().filter(e -> e.getKey().endsWith(".from")).map(Map.Entry::getValue).distinct().toList();
                if (!sources.stream().allMatch(reader::has)) {
                    continue;                                           // no rows of its source kind: nothing to compare
                }
                DerivedSourcePlugin heap = built(settings, "heap", tmp.resolve(pack.hashCode() + "-" + c.getKey() + "-heap"), reader);
                DerivedSourcePlugin disk = built(settings, "disk", tmp.resolve(pack.hashCode() + "-" + c.getKey() + "-disk"), reader);
                for (JsonNode kn : c.getValue().path("kinds")) {
                    String kind = kn.asText();
                    checked.add(c.getKey() + "/" + kind);
                    differing.addAll(compare(c.getKey(), kind, heap, disk, reader));
                }
            }
        }
        return differing;
    }

    /** The fields of two pages that differ, each with the two values cut short. */
    private static String differing(DataNode a, DataNode b) {
        if (b == null || !(a instanceof DataNode.Obj x) || !(b instanceof DataNode.Obj y)) {
            return String.valueOf(b == null ? "no page on disk" : "the page itself");
        }
        List<String> out = new ArrayList<>();
        Set<String> names = new LinkedHashSet<>(x.fields().keySet());
        names.addAll(y.fields().keySet());
        for (String f : names) {
            DataNode l = x.fields().get(f);
            DataNode r = y.fields().get(f);
            if (!close(l, r)) {
                out.add(f + " (" + where(l, r) + ")");
            }
        }
        return String.join(", ", out);
    }

    /** Where two values first differ: an array's first differing element, else the two values cut short. */
    private static String where(DataNode l, DataNode r) {
        if (l instanceof DataNode.Arr x && r instanceof DataNode.Arr y) {
            if (x.elements().size() != y.elements().size()) {
                return "heap " + x.elements().size() + " elements | disk " + y.elements().size();
            }
            for (int i = 0; i < x.elements().size(); i++) {
                if (!close(x.elements().get(i), y.elements().get(i))) {
                    return "element " + i + ": " + where(x.elements().get(i), y.elements().get(i));
                }
            }
        }
        if (l instanceof DataNode.Obj x && r instanceof DataNode.Obj y) {
            for (String f : x.fields().keySet()) {
                if (!close(x.fields().get(f), y.fields().get(f))) {
                    return f + ": " + where(x.fields().get(f), y.fields().get(f));
                }
            }
        }
        return "heap " + cut(l) + typeOf(l) + " | disk " + cut(r) + typeOf(r);
    }

    /** The Java class (and, for a double, the raw bits) behind a value, so a difference of type or representation is visible. */
    private static String typeOf(DataNode n) {
        if (!(n instanceof DataNode.Val v) || v.value() == null) {
            return "";
        }
        Object o = v.value();
        return " {" + o.getClass().getSimpleName() + (o instanceof Double d ? " bits 0x" + Long.toHexString(Double.doubleToRawLongBits(d)) : "")
                + (o instanceof java.math.BigDecimal b ? " scale " + b.scale() : "") + "}";
    }

    /**
     * Equal pages. A sum is added in the order the members arrive (a pass over the sources' files on disk, id order in the heap), so its last bit
     * can differ: numbers are equal when they agree to 12 digits; everything else (ids, texts, lists, their order, the types) is exactly equal.
     */
    static boolean close(DataNode a, DataNode b) {
        if (a == null || b == null) {
            return a == b;
        }
        if (a instanceof DataNode.Val x && b instanceof DataNode.Val y) {
            if (x.value() instanceof Number m && y.value() instanceof Number n && x.value().getClass() == y.value().getClass()) {
                double p = m.doubleValue();
                double q = n.doubleValue();
                return p == q || Math.abs(p - q) <= 1e-12 * Math.max(Math.abs(p), Math.abs(q));
            }
            return x.equals(y);
        }
        if (a instanceof DataNode.Obj x && b instanceof DataNode.Obj y) {
            return x.fields().keySet().equals(y.fields().keySet()) && x.fields().keySet().stream().allMatch(f -> close(x.fields().get(f), y.fields().get(f)));
        }
        if (a instanceof DataNode.Arr x && b instanceof DataNode.Arr y) {
            if (x.elements().size() != y.elements().size()) {
                return false;
            }
            for (int i = 0; i < x.elements().size(); i++) {
                if (!close(x.elements().get(i), y.elements().get(i))) {
                    return false;
                }
            }
            return true;
        }
        return a.equals(b);
    }

    private static String cut(DataNode n) {
        String t = String.valueOf(n);
        return t.length() > 160 ? t.substring(0, 160) + "..." : t;
    }

    private static List<String> compare(String connector, String kind, DerivedSourcePlugin heap, DerivedSourcePlugin disk, EntityReader reader) {
        List<String> out = new ArrayList<>();
        String name = connector + "/" + kind;
        List<String> ids = heap.snapshotIds(kind);
        if (!ids.equals(disk.snapshotIds(kind))) {
            out.add(name + ": ids differ (heap " + ids.size() + ", disk " + disk.snapshotIds(kind).size() + ")");
            return out;
        }
        int bad = 0;
        for (String id : ids) {
            DataNode a = heap.fetch(EntityRef.of(kind, id), AsOf.LATEST).orElseThrow().data();
            DataNode b = disk.fetch(EntityRef.of(kind, id), AsOf.LATEST).map(EntityDocument::data).orElse(null);
            if (!close(a, b) && bad++ == 0) {
                out.add(name + ": page " + id + " differs in " + differing(a, b));
            }
        }
        if (bad > 1) {
            out.add(name + ": " + bad + " pages differ in all");
        }
        // three texts: a fragment of the first, the middle and the last id (what a person types), lower-cased
        List<String> texts = new ArrayList<>();
        for (int i : new int[] {0, ids.size() / 2, ids.size() - 1}) {
            if (!ids.isEmpty()) {
                String id = ids.get(Math.max(0, Math.min(i, ids.size() - 1)));
                texts.add(id.substring(0, Math.min(3, id.length())).toLowerCase(java.util.Locale.ROOT));
            }
        }
        texts.add("*");
        for (String t : texts) {
            if (!heap.search(kind, t, 50).equals(disk.search(kind, t, 50))) {
                out.add(name + ": search '" + t + "' differs: heap " + heap.search(kind, t, 50).size() + " hits, disk " + disk.search(kind, t, 50).size());
            }
        }
        return out;
    }
}
