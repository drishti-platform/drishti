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
package com.ash.drishtiplatform.framework.plugin.file;

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.DataNode;
import com.ash.drishtiplatform.api.DateCoverage;
import com.ash.drishtiplatform.api.EntityDocument;
import com.ash.drishtiplatform.api.EntityHit;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.framework.common.support.HitIndex;
import com.ash.drishtiplatform.api.PluginManifest;
import com.ash.drishtiplatform.api.Provenance;
import com.ash.drishtiplatform.api.SourceCapabilities;
import com.ash.drishtiplatform.api.SourceContext;
import com.ash.drishtiplatform.api.SourcePlugin;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * Serves JSON-lines files, one per kind per business day ({@code <root>/<yyyy-MM-dd>/<kind>.jsonl}, or undated
 * {@code <root>/<kind>.jsonl}), each line an entity (see {@link JsonlDay}); a day's file is indexed once (ids with
 * their byte offsets, and the kind's promoted fields as columns), so a million lines a day are served by a positioned
 * read per entity and searches, derived kinds, impact and reverse lookups from the columns. See
 * {@code docs/connectors/types/file/README.md}.
 *
 * <p>Also serves feed files from a directory laid out as {@code <root>/<kind>/<id>.json} (JSON Lines is the data standard), and, for dated
 * data, {@code <root>/<yyyy-MM-dd>/<kind>/<id>.json}. A read for a business date takes the file from the latest
 * dated folder on or before that date (within {@code lookback-days}), then the undated folder. The generation is
 * the file's modification time in milliseconds, so a rewritten file is newer data.
 *
 * <p>Settings: {@code root} (required; with {@code domain}, the folder {@code <root>/<domain>}), {@code source-name}
 * (default {@code file}), {@code rescan-seconds} (default 30) for the search index and the list of dated folders,
 * {@code lookback-days} (default 10), {@code mode.<kind>} ({@code snapshot}: every entity every day, the default, or
 * {@code effective}: a line when an entity changes), {@code layout.<kind>.columns} (the promoted paths),
 * {@code id-field} (the id of a plain document per line, default {@code id}), {@code index-cache-mb} (1024: days of
 * indexes kept by memory), {@code max-load-rows} (200000: lines a reverse lookup reads for a kind without promoted
 * link columns).
 */
public final class FileSourcePlugin implements SourcePlugin {

    private static final java.util.regex.Pattern DATE = java.util.regex.Pattern.compile("\\d{4}-\\d{2}-\\d{2}");

    private final HitIndex index = new HitIndex();
    /** Which kinds are held in the search index: the rule every lake connector shares ({@link com.ash.drishtiplatform.framework.common.support.SearchScope}). */
    private volatile com.ash.drishtiplatform.framework.common.support.SearchScope scope = new com.ash.drishtiplatform.framework.common.support.SearchScope(java.util.Map.of());
    private volatile FileDatedIndex datedIdx;                // past days (index.days > 1), set at start
    private volatile List<LocalDate> dates = List.of();   // dated folders, newest first
    private SourceContext context;
    private Path root;
    private String sourceName;
    private int lookbackDays;
    private static final LocalDate UNDATED = LocalDate.MIN;
    private record DayKey(String kind, LocalDate day) {}
    private final java.util.Map<String, String> modes = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.Map<String, List<String>> promoted = new java.util.concurrent.ConcurrentHashMap<>();
    /** {@code layout.<kind>.title}: promoted columns written after the id in the search title, so type-ahead finds an entity by them too. */
    private final java.util.Map<String, List<String>> titles = new java.util.concurrent.ConcurrentHashMap<>();
    private volatile java.util.Map<String, java.util.NavigableSet<LocalDate>> jsonl = java.util.Map.of();   // kind -> days with a file
    private com.github.benmanes.caffeine.cache.Cache<DayKey, JsonlDay> days;
    private final com.ash.drishtiplatform.tools.concurrent.SingleFlight<DayKey> builds = new com.ash.drishtiplatform.tools.concurrent.SingleFlight<>();
    private String idField;
    private String businessZone = "America/New_York";      // the zone whose today is the business date health checks the folders against
    private volatile Set<String> kinds = Set.of();
    private int maxLoadRows;
    private JsonlFormat format = JsonlFormat.DEFAULT;
    /** Days whose file had unreadable lines, duplicate ids, or could not be read: for health and stats. */
    private final java.util.Map<DayKey, JsonlDay.Report> problems = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.concurrent.atomic.LongAdder indexBuilds = new java.util.concurrent.atomic.LongAdder();
    private static final System.Logger LOG = System.getLogger(FileSourcePlugin.class.getName());

    @Override
    public PluginManifest manifest() {
        // the kinds found (JSON-lines files and kind folders) once there are JSON-lines files; else any kind, as files appear
        return new PluginManifest("file", "1.0", jsonl.isEmpty() ? Set.of() : kinds, new SourceCapabilities(false, true, true, true));
    }

    @Override
    public void start(SourceContext ctx) {
        this.context = ctx;
        this.root = com.ash.drishtiplatform.framework.common.resolution.TableCatalogue.locateLocal(ctx.setting("root", com.ash.drishtiplatform.framework.common.support.DataDir.under("feeds")),
                ctx.setting("domain", ""));
        this.idField = ctx.setting("id-field", "id");
        this.businessZone = ctx.setting("business-zone", "America/New_York");
        this.maxLoadRows = Integer.parseInt(ctx.setting("max-load-rows", "200000"));
        this.format = JsonlFormat.of(ctx.settings());
        java.util.Map<String, String> scoped = new java.util.HashMap<>(ctx.settings());
        ctx.settings().forEach((k, v) -> {
            if (k.startsWith("layout.") && k.endsWith(".title")) {      // a title's columns are this store's type-ahead columns
                scoped.putIfAbsent(k.substring(0, k.length() - 6) + ".type-ahead", v);
            }
        });
        this.scope = new com.ash.drishtiplatform.framework.common.support.SearchScope(scoped);
        ctx.settings().forEach((k, v) -> {
            if (k.startsWith("mode.")) {
                modes.put(k.substring(5), v);
            } else if (k.startsWith("layout.") && k.endsWith(".columns")) {
                promoted.put(k.substring(7, k.length() - 8), java.util.Arrays.stream(v.split(",")).map(String::trim).filter(x -> !x.isEmpty()).toList());
            } else if (k.startsWith("layout.") && k.endsWith(".title")) {
                titles.put(k.substring(7, k.length() - 6), java.util.Arrays.stream(v.split(",")).map(String::trim).filter(x -> !x.isEmpty()).toList());
            }
        });
        this.days = com.github.benmanes.caffeine.cache.Caffeine.newBuilder()
                .maximumWeight(Long.parseLong(ctx.setting("index-cache-mb", "1024")) * 1024 * 1024)
                .weigher((DayKey k, JsonlDay v) -> (int) Math.min(Integer.MAX_VALUE, v.weight()))
                .removalListener((DayKey k, JsonlDay v, com.github.benmanes.caffeine.cache.RemovalCause cause) -> {
                    if (v != null) {
                        v.close();                                 // its file: a read still holding it builds a new index
                    }
                }).build();
        this.sourceName = ctx.setting("source-name", "file");
        this.datedIdx = new FileDatedIndex(root, sourceName, ctx.settings(), (kind, d) -> {
            List<String> ids = new ArrayList<>();
            for (String id : day(kind, d).ids()) {
                ids.add(id);
            }
            return ids;
        });
        long rescan = Long.parseLong(ctx.setting("rescan-seconds", "30"));
        this.lookbackDays = Integer.parseInt(ctx.setting("lookback-days", "10"));
        rescan();
        ctx.scheduler().scheduleWithFixedDelay(this::rescan, rescan, rescan, TimeUnit.SECONDS);
    }

    @Override
    public Optional<EntityDocument> fetch(EntityRef ref) throws IOException {
        return fetch(ref, AsOf.LATEST);
    }

    @Override
    public Optional<EntityDocument> fetch(EntityRef ref, AsOf asOf) throws IOException {
        Optional<EntityDocument> line = fromJsonl(ref, asOf.businessDate());
        if (line.isPresent()) {
            return line;
        }
        LocalDate want = asOf.businessDate();
        for (LocalDate d : dates) {
            if (want != null && (d.isAfter(want) || d.isBefore(want.minusDays(lookbackDays)))) {
                continue;
            }
            Optional<EntityDocument> hit = read(ref, root.resolve(d.toString()), d);
            if (hit.isPresent()) {
                return hit;
            }
        }
        return read(ref, root, null);
    }

    private Optional<EntityDocument> read(EntityRef ref, Path base, LocalDate date) throws IOException {
        for (String ext : List.of(".json")) {
            Path p = resolve(base, ref, ext);
            if (p != null && Files.isRegularFile(p)) {
                return Optional.of(new EntityDocument(ref, parse(p), new Provenance(sourceName,
                        Files.getLastModifiedTime(p).toMillis(), Instant.now(), false, date)));
            }
        }
        return Optional.empty();
    }

    /**
     * Resolves the file for {@code ref}, refusing a kind or id that would leave the kind's own folder: the kind is one
     * folder directly under the root or a day folder, and the id's file lies inside it (SEC-09: {@code ../<other
     * kind>/<id>} stays refused even though it would stay under the root).
     */
    Path resolve(EntityRef ref, String ext) {
        return resolve(root, ref, ext);
    }

    private Path resolve(Path base, EntityRef ref, String ext) {
        Path dir = kindFolder(base, ref.kind());
        if (dir == null) {
            return null;
        }
        Path p = dir.resolve(ref.id() + ext).normalize();
        return p.startsWith(dir) && !p.equals(dir) ? p : null;
    }

    /** The folder of {@code kind} directly under {@code base} (inside the root), or null for a kind that is not one plain name. */
    private Path kindFolder(Path base, String kind) {
        Path b = base.normalize();
        Path dir = b.resolve(kind).normalize();
        return b.startsWith(root) && b.equals(dir.getParent()) && dir.getFileName().toString().equals(kind) ? dir : null;
    }

    private DataNode parse(Path p) throws IOException {
        try (InputStream in = Files.newInputStream(p)) {
            return context.parseJson(in);
        }
    }

    private boolean effective(String kind) {
        return "effective".equals(modes.get(kind));
    }

    private Path jsonlFile(String kind, LocalDate day) {
        Path base = day.equals(UNDATED) ? root : root.resolve(day.toString()).normalize();
        Path p = base.resolve(kind + ".jsonl").normalize();
        return p.startsWith(root) && base.equals(p.getParent()) && p.getFileName().toString().equals(kind + ".jsonl")
                ? p
                : null;
    }

    /** The dates the kind has a dated {@code <kind>.jsonl} for (the folders already scanned; no data read); empty when it has none. */
    @Override
    public Optional<java.util.NavigableSet<LocalDate>> heldDates(String kind) {
        java.util.NavigableSet<LocalDate> held = jsonl.get(kind);
        if (held == null || held.tailSet(UNDATED, false).isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(java.util.Collections.unmodifiableNavigableSet(new java.util.TreeSet<>(held.tailSet(UNDATED, false))));
    }

    @Override
    public java.util.Map<LocalDate, Long> inventory(String kind, int maxDates) {
        java.util.NavigableSet<LocalDate> held = jsonl.get(kind);
        java.util.Map<LocalDate, Long> out = new java.util.LinkedHashMap<>();
        if (held != null) {
            for (LocalDate d : held.descendingSet()) {
                if (out.size() >= maxDates) {
                    break;
                }
                out.put(d, (long) day(kind, d).size());
            }
        }
        return out;
    }

    /**
     * A day's index, built on first use and again whenever the file changes. A file with unreadable lines, duplicate
     * ids, or that cannot be read at all is indexed once (and logged once) and kept until it changes.
     *
     * @throws java.io.UncheckedIOException when the file is gone
     */
    private JsonlDay day(String kind, LocalDate day) {
        DayKey key = new DayKey(kind, day);
        JsonlDay d = days.getIfPresent(key);
        if (d != null && !d.current()) {
            days.asMap().remove(key, d);
        }
        return builds.get(key, days::getIfPresent, k -> {            // not Cache.get(key, loader): that blocks inside synchronized (pins a virtual thread on Java 21)
            try {
                Path file = jsonlFile(kind, day);
                JsonlDay built = JsonlDay.index(file, day.equals(UNDATED) ? null : day, promoted.getOrDefault(kind, List.of()), idField, format);
                indexBuilds.increment();
                report(k, built);
                return built;
            } catch (IOException e) {
                problems.remove(k);
                throw new java.io.UncheckedIOException(e);
            }
        }, days::put);
    }

    /** Where a day's file is, relative to the root, as health and answers name it. */
    private String where(DayKey k) {
        Path f = jsonlFile(k.kind(), k.day());
        return f == null ? k.kind() + ".jsonl" : root.relativize(f).toString().replace('\\', '/');
    }

    /** Records what was wrong with a day's file (logged once per version of the file), or that nothing was. */
    private void report(DayKey k, JsonlDay d) {
        JsonlDay.Report r = d.report();
        if (r.clean()) {
            problems.remove(k);
            return;
        }
        problems.put(k, r);
        LOG.log(System.Logger.Level.WARNING, "{0}: {1}", sourceName, r.describe(where(k)));
    }

    /** Why the day's columns may be missing entities, or null. */
    private String incomplete(DayKey k, JsonlDay d) {
        return d.report().incomplete() ? d.report().describe(where(k)) : null;
    }

    /** The snapshot day of a kind on {@code asked}: its newest dated file on or before it, within the lookback. */
    private Optional<LocalDate> snapshotDay(String kind, LocalDate asked) {
        java.util.NavigableSet<LocalDate> ds = jsonl.get(kind);
        if (ds == null) {
            return Optional.empty();
        }
        java.util.NavigableSet<LocalDate> dated = ds.tailSet(UNDATED, false);
        if (dated.isEmpty()) {
            return ds.contains(UNDATED) ? Optional.of(UNDATED) : Optional.empty();
        }
        LocalDate d = asked == null ? dated.last() : dated.floor(asked);
        if (d == null || asked != null && d.isBefore(asked.minusDays(lookbackDays))) {
            return ds.contains(UNDATED) ? Optional.of(UNDATED) : Optional.empty();
        }
        return Optional.of(d);
    }

    private Optional<EntityDocument> fromJsonl(EntityRef ref, LocalDate asked) throws IOException {
        if (!jsonl.containsKey(ref.kind())) {
            return Optional.empty();
        }
        List<LocalDate> tries = new ArrayList<>();
        if (effective(ref.kind())) {                                 // the entity's latest line on or before the date
            java.util.NavigableSet<LocalDate> ds = jsonl.get(ref.kind());
            (asked == null ? ds : ds.headSet(asked, true)).descendingSet().forEach(tries::add);
        } else {
            snapshotDay(ref.kind(), asked).ifPresent(tries::add);
        }
        for (LocalDate d : tries) {
            Optional<EntityDocument> found = fromJsonlDay(ref, d);
            if (found.isPresent()) {
                return found;
            }
        }
        return Optional.empty();
    }

    /**
     * The entity's line in one day's file. A read that finds the file changed under its index (replaced, rewritten)
     * builds a new index and reads again, so it never uses one file's offsets on another.
     */
    private Optional<EntityDocument> fromJsonlDay(EntityRef ref, LocalDate d) throws IOException {
        DayKey key = new DayKey(ref.kind(), d);
        for (int attempt = 0; ; attempt++) {
            JsonlDay index;
            try {
                index = day(ref.kind(), d);
            } catch (java.io.UncheckedIOException e) {
                if (e.getCause() instanceof java.nio.file.NoSuchFileException || !Files.exists(jsonlFile(ref.kind(), d))) {
                    return Optional.empty();                       // the file went away: the next rescan forgets it
                }
                // the file is there but cannot be read (permissions, an I/O error): a failure, which stops the read with
                // DRS-1003, not "not held", which would let another store answer with other data (unreadable lines are
                // skipped and counted by the index: that day is incomplete, not failed)
                throw e.getCause();
            }
            if (index.report().failure() != null) {
                // the file is there but could not be read at all (indexed once, until it changes): a failure, not "not
                // held"; a day with some unreadable lines skipped is served (its searches say partial)
                throw new IOException(sourceName + " cannot read " + where(key) + ": " + index.report().failure());
            }
            Optional<byte[]> doc;
            try {
                doc = index.document(ref.id());
            } catch (JsonlDay.StaleIndexException e) {
                days.asMap().remove(key, index);
                if (attempt < 4) {
                    continue;
                }
                throw e;
            }
            if (doc.isEmpty()) {
                return Optional.empty();
            }
            return Optional.of(new EntityDocument(ref, format.read(doc.get()),
                    new Provenance(sourceName, index.modified(), Instant.now(), false, d.equals(UNDATED) ? null : d)));
        }
    }

    /**
     * A kind kept as dated JSON-lines snapshots (every entity every day) is held for a date when a day's file serves it
     * (the newest on or before the date, within {@code lookback-days}): an entity that file does not list is not held
     * then, and no store behind this one is asked (DATA-12). With no such file, and no feed folder the date could be
     * read from, the date is not held; nor is any date of a kind the connector has no file or folder of (the shipped
     * {@code file} connector serves every kind until files appear). Undated files, {@code effective} kinds (a line only
     * when an entity changes) and feed folders cannot tell.
     */
    @Override
    public DateCoverage coverage(String kind, AsOf asOf) {
        if (!jsonl.containsKey(kind)) {                 // per-entity files only, or nothing of the kind at all
            return feedFolders(kind, asOf.businessDate()) ? DateCoverage.UNKNOWN : DateCoverage.NOT_HELD;
        }
        if (effective(kind)) {
            return DateCoverage.UNKNOWN;
        }
        Optional<LocalDate> d = snapshotDay(kind, asOf.businessDate());
        if (d.isPresent()) {
            return d.get().equals(UNDATED) ? DateCoverage.UNKNOWN : DateCoverage.HELD;
        }
        return feedFolders(kind, asOf.businessDate()) ? DateCoverage.UNKNOWN : DateCoverage.NOT_HELD;
    }

    /** True when a feed folder ({@code <root>/<date>/<kind>/} within the lookback, or {@code <root>/<kind>/}) may hold the kind. */
    private boolean feedFolders(String kind, LocalDate want) {
        Path undated = kindFolder(root, kind);
        if (undated != null && Files.isDirectory(undated)) {
            return true;
        }
        for (LocalDate d : dates) {
            if (want != null && (d.isAfter(want) || d.isBefore(want.minusDays(lookbackDays)))) {
                continue;
            }
            Path dir = kindFolder(root.resolve(d.toString()), kind);
            if (dir != null && Files.isDirectory(dir)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public Optional<com.ash.drishtiplatform.api.ArrowScan> scan(com.ash.drishtiplatform.api.ScanRequest request) {
        return com.ash.drishtiplatform.framework.common.support.ColumnScans.over(this, request);
    }

    /**
     * Every document of a dated JSON-lines kind on the date, in one pass over the day's file (what a whole-kind read, a shaped connector's
     * {@code where}, {@code set} and {@code map}, and the live blotters use, as the Delta and Iceberg connectors give). False, giving
     * nothing, for a kind these files do not hold as snapshots (the caller reads entity by entity); true, perhaps with nothing, otherwise.
     */
    @Override
    public boolean documents(String kind, AsOf asOf, java.util.function.Consumer<EntityDocument> sink) throws Exception {
        if (!jsonl.containsKey(kind) || effective(kind)) {
            return false;
        }
        Optional<LocalDate> d = snapshotDay(kind, asOf.businessDate());
        if (d.isEmpty()) {
            return true;                                           // a day these files do not hold
        }
        for (String id : day(kind, d.get()).ids()) {
            Optional<EntityDocument> doc = fromJsonlDay(EntityRef.of(kind, id), d.get());
            if (doc.isPresent()) {
                sink.accept(doc.get());
            }
        }
        return true;
    }

    @Override
    public Set<String> columnar(String kind) {
        return effective(kind) || !jsonl.containsKey(kind) ? Set.of() : Set.copyOf(promoted.getOrDefault(kind, List.of()));
    }

    @Override
    public Optional<com.ash.drishtiplatform.api.ColumnSet> columns(String kind, java.util.Collection<String> paths, AsOf asOf) throws IOException {
        if (!columnar(kind).containsAll(paths)) {
            return Optional.empty();
        }
        Optional<LocalDate> d = snapshotDay(kind, asOf.businessDate());
        if (d.isEmpty()) {
            return Optional.empty();                               // a day these files do not hold: another store may
        }
        JsonlDay index = day(kind, d.get());
        if (!index.readable()) {
            // the file is there but cannot be read (health says why): a failure, so another store's columns are not used in
            // its place; the search says partial and names this connector (DATA-03)
            throw new IOException(sourceName + " cannot read " + where(new DayKey(kind, d.get())) + ": " + index.report().failure());
        }
        com.ash.drishtiplatform.api.ColumnSet all = index.columns().select(paths);
        // a day with unreadable lines answers what it holds and says why it may be missing some, for a partial answer
        return Optional.of(new com.ash.drishtiplatform.api.ColumnSet(all.ids(), all.numbers(), all.texts(), all.businessDate(),
                incomplete(new DayKey(kind, d.get()), index), all.mixed()));
    }

    @Override
    public List<EntityRef> reverse(EntityRef target, String kind) {
        return reverse(target, kind, AsOf.LATEST);
    }

    @Override
    public List<EntityRef> reverse(EntityRef target, String kind, AsOf asOf) {
        List<EntityRef> out = new ArrayList<>();
        for (String k : kind == null ? jsonl.keySet() : Set.of(kind)) {
            if (effective(k)) {
                effectiveReverse(target, k, asOf.businessDate()).forEach(i -> out.add(EntityRef.of(k, i)));
                continue;
            }
            Optional<LocalDate> d = snapshotDay(k, asOf.businessDate());
            if (d.isEmpty()) {
                continue;
            }
            try {
                JsonlDay index = day(k, d.get());
                java.util.Collection<String> found;
                if (!columnar(k).isEmpty()) {                       // promoted link columns: no line is read
                    found = new java.util.TreeSet<>();
                    com.ash.drishtiplatform.api.ColumnSet c = index.columns();
                    List<Object[]> columns = new ArrayList<>(c.texts().values());
                    columns.addAll(c.mixed().values());
                    for (Object[] values : columns) {
                        for (int i = 0; i < values.length; i++) {
                            if (target.id().equals(values[i])) {
                                found.add(c.ids()[i]);
                            }
                        }
                    }
                } else {
                    found = index.mentioning(target.id(), maxLoadRows);
                }
                found.forEach(i -> out.add(EntityRef.of(k, i)));
            } catch (IOException | RuntimeException e) {
                // no referrers from here, not an error page
            }
        }
        return out;
    }

    /**
     * Entities of a kind kept in {@code effective} mode whose version on {@code asked} (their newest line on or before
     * it, as {@link #fetch} reads them) mentions the target (DATA-08): the days are read newest first and each entity
     * only in its newest line, at most {@code max-load-rows} lines in all. A day that cannot be read ends the lookup
     * there, so an older version never stands in for a newer one.
     */
    private List<String> effectiveReverse(EntityRef target, String kind, LocalDate asked) {
        java.util.NavigableSet<LocalDate> ds = jsonl.get(kind);
        List<String> found = new ArrayList<>();
        if (ds == null) {
            return found;
        }
        Set<String> seen = new java.util.HashSet<>();
        for (LocalDate d : (asked == null ? ds : ds.headSet(asked, true)).descendingSet()) {
            int left = maxLoadRows - seen.size();
            if (left <= 0) {
                break;
            }
            try {
                found.addAll(day(kind, d).mentioning(target.id(), left, seen));
            } catch (IOException | RuntimeException e) {
                break;                                             // no referrers from here, not an error page
            }
        }
        return found;
    }

    @Override
    public java.util.Optional<com.ash.drishtiplatform.api.TypeAheadIndex> typeAheadIndex() {
        return datedIdx != null && datedIdx.enabled() ? java.util.Optional.of(datedIdx.index()) : java.util.Optional.empty();
    }

    @Override
    public java.util.Map<String, Object> cacheStats() {
        java.util.Map<String, Object> m = new java.util.LinkedHashMap<>();
        m.put("jsonlKinds", jsonl.size());
        m.put("jsonlDays", jsonl.values().stream().mapToInt(Set::size).sum());
        m.put("indexedDays", days == null ? 0 : days.estimatedSize());
        m.put("ids", index.size());
        m.put("searchIndexEntries", index.size());
        m.put("searchIndexBytes", index.heapBytes());
        if (datedIdx.enabled()) {
            m.putAll(datedIdx.index().health());
        }
        m.put("indexBuilds", indexBuilds.sum());
        m.put("unreadableLines", problems.values().stream().mapToLong(JsonlDay.Report::unreadable).sum());
        m.put("duplicateIds", problems.values().stream().mapToLong(JsonlDay.Report::duplicates).sum());
        m.put("unreadableFiles", problems.values().stream().filter(r -> r.failure() != null).count());
        return m;
    }

    @Override
    public void purgeCaches() {
        if (days != null) {
            days.invalidateAll();
        }
        problems.clear();
        if (root != null) {
            rescan();               // a load just announced: the new day's file is listed and searched now, not at the next scheduled rescan
        }
    }

    @Override
    public void close() {
        if (days != null) {
            days.invalidateAll();
        }
        problems.clear();
    }

    /** The newest file's modification time: when the folder last received new data. */
    private volatile java.time.Instant lastUpdate;

    @Override
    public java.time.Instant lastUpdate() {
        return lastUpdate;
    }

    /** Each kind's table identity: the folder and the fingerprint of the kind's files at the last rescan ({@link FileSet}). */
    private volatile java.util.Map<String, String> identities = java.util.Map.of();
    /** True once a rescan has listed the folder's files. */
    private volatile boolean scanned;

    /**
     * The folder this connector reads and a fingerprint of the kind's files in it (each file's path under the folder, size and
     * modification time), as of the last rescan: two servers that read the same files say the same, so Drishti*net asks one of them
     * (replicas); empty while the kind has no file here. Cheap: computed by the rescan.
     */
    @Override
    public Optional<String> tableIdentity(String kind) {
        return Optional.ofNullable(identities.get(kind));
    }

    /** No file of the kind in the folder at the last rescan (Drishti*net leaves this source out of the digest for it). */
    @Override
    public boolean holdsNone(String kind) {
        return scanned && !identities.containsKey(kind);
    }

    /** The multi-day index (tests). */
    com.ash.drishtiplatform.framework.common.support.DatedHitIndex datedIndexForTest() {
        return datedIdx.index();
    }

    void rescan() {
        if (!Files.isDirectory(root)) {
            identities = java.util.Map.of();
            scanned = true;                                    // no folder: no file of any kind
            return;
        }
        FileSet fileSet = new FileSet(root);
        try (Stream<Path> all = Files.walk(root)) {
            all.forEach(f -> {
                try {
                    var a = Files.readAttributes(f, java.nio.file.attribute.BasicFileAttributes.class);
                    if (a.isRegularFile()) {
                        fileSet.add(f, a.size(), a.lastModifiedTime().toMillis());
                    }
                } catch (IOException e) {
                    // a file that vanished mid-walk is seen next time
                }
            });
            if (fileSet.newest() != null) {
                lastUpdate = fileSet.newest();
            }
            identities = fileSet.identities();
            scanned = true;
        } catch (IOException | java.io.UncheckedIOException e) {
            // the next rescan tries again
        }
        List<EntityHit> hits = new ArrayList<>();
        List<LocalDate> found = new ArrayList<>();
        java.util.Map<String, java.util.NavigableSet<LocalDate>> lines = new java.util.TreeMap<>();
        try (Stream<Path> kinds = Files.list(root)) {
            for (Path f : kinds.toList()) {
                String n = f.getFileName().toString();
                if (Files.isRegularFile(f) && n.endsWith(".jsonl")) {
                    lines.computeIfAbsent(n.substring(0, n.length() - 6), k -> new java.util.TreeSet<>()).add(UNDATED);
                } else if (Files.isDirectory(f) && DATE.matcher(n).matches()) {
                    try (Stream<Path> inDay = Files.list(f)) {
                        for (Path g : inDay.toList()) {
                            String m = g.getFileName().toString();
                            if (Files.isRegularFile(g) && m.endsWith(".jsonl")) {
                                lines.computeIfAbsent(m.substring(0, m.length() - 6), k -> new java.util.TreeSet<>()).add(LocalDate.parse(n));
                            }
                        }
                    }
                }
            }
        } catch (IOException e) {
            return;
        }
        jsonl = java.util.Collections.unmodifiableMap(lines);
        problems.keySet().removeIf(k -> !lines.getOrDefault(k.kind(), java.util.Collections.emptyNavigableSet()).contains(k.day()));   // files gone
        Set<String> held = new java.util.TreeSet<>(lines.keySet());
        try (Stream<Path> kinds = Files.list(root)) {
            for (Path kindDir : kinds.filter(Files::isDirectory).toList()) {
                String kind = kindDir.getFileName().toString();
                if (DATE.matcher(kind).matches()) {
                    found.add(LocalDate.parse(kind));
                    continue;
                }
                held.add(kind);
                try (Stream<Path> files = Files.list(kindDir)) {
                    files.map(f -> f.getFileName().toString())
                            .filter(n -> n.endsWith(".json"))
                            .forEach(n -> {
                                String id = n.substring(0, n.lastIndexOf('.'));
                                hits.add(new EntityHit(EntityRef.of(kind, id), id, kind + " · " + sourceName));
                            });
                }
            }
        } catch (IOException e) {
            return;
        }
        found.sort(java.util.Comparator.reverseOrder());
        dates = List.copyOf(found);
        kinds = Set.copyOf(held);
        java.util.Map<EntityRef, EntityHit> unique = new java.util.LinkedHashMap<>();
        hits.forEach(h -> unique.putIfAbsent(h.ref(), h));
        if (!found.isEmpty()) {
            indexDated(root.resolve(found.get(0).toString()), unique);
        }
        // each JSON-lines kind's newest file (or its undated one): its ids, from the day's index (built here, in the background)
        lines.forEach((kind, ds) -> {
            if (!scope.indexed(kind)) {
                return;
            }
            LocalDate newest = effective(kind) ? null : snapshotDay(kind, null).orElse(null);
            for (LocalDate d : newest == null ? ds : Set.of(newest)) {
                try {
                    JsonlDay jd = day(kind, d);
                    List<String> titled = titles.getOrDefault(kind, List.of());
                    com.ash.drishtiplatform.api.ColumnSet cols = titled.isEmpty() ? null : jd.columns();
                    if (cols != null) {
                        for (int i = 0; i < cols.size(); i++) {
                            String id = cols.ids()[i];
                            StringBuilder t = new StringBuilder(id);
                            for (String path : titled) {
                                Object v = cols.value(path, i);
                                if (v != null && !String.valueOf(v).isBlank()) {
                                    t.append(" · ").append(v instanceof Double x && x == Math.rint(x) ? String.valueOf(x.longValue()) : v);
                                }
                            }
                            unique.putIfAbsent(EntityRef.of(kind, id), new EntityHit(EntityRef.of(kind, id), t.toString(), kind + " · " + sourceName));
                        }
                        continue;
                    }
                    for (String id : jd.ids()) {
                        unique.putIfAbsent(EntityRef.of(kind, id), new EntityHit(EntityRef.of(kind, id), id, kind + " · " + sourceName));
                    }
                } catch (RuntimeException e) {
                    // an unreadable file: its kind is not suggested until it is fixed
                }
            }
        });
        unique.keySet().removeIf(r -> !scope.indexed(r.kind()));
        index.replaceAll(new ArrayList<>(unique.values()));
        datedIdx.refresh(found, lines, modes.entrySet().stream().filter(e -> "effective".equals(e.getValue())).map(java.util.Map.Entry::getKey)
                .collect(java.util.stream.Collectors.toSet()));
    }

    /** Adds the newest dated folder's entities to the search index (ids are stable across dates). */
    private void indexDated(Path dir, java.util.Map<EntityRef, EntityHit> hits) throws java.io.UncheckedIOException {
        try (Stream<Path> kinds = Files.list(dir)) {
            for (Path kindDir : kinds.filter(Files::isDirectory).toList()) {
                String kind = kindDir.getFileName().toString();
                try (Stream<Path> files = Files.list(kindDir)) {
                    files.map(f -> f.getFileName().toString()).filter(n -> n.endsWith(".json")).forEach(n -> {
                        String id = n.substring(0, n.lastIndexOf('.'));
                        EntityRef r = EntityRef.of(kind, id);
                        hits.putIfAbsent(r, new EntityHit(r, id, kind + " · " + sourceName));   // a map: a million ids stay linear
                    });
                }
            }
        } catch (IOException ignored) {
            // a folder that vanished mid-scan is picked up next time
        }
    }

    @Override
    public List<EntityHit> search(String kind, String text, int limit) {
        return index.search(kind, text, limit);
    }

    @Override
    public List<EntityHit> search(String kind, String text, int limit, AsOf asOf) {
        return datedIdx.search(kind, text, limit, asOf).orElseGet(() -> index.search(kind, text, limit));
    }

    /**
     * Kinds whose dated files all lie after {@code today} (a wrong business date or a folder dated ahead): the connector is up and
     * answers nothing for the day, so health says so instead of a plain UP. A lake that holds only older days is left alone.
     */
    List<String> stale(LocalDate today) {
        List<String> out = new ArrayList<>();
        jsonl.forEach((kind, ds) -> {
            java.util.NavigableSet<LocalDate> dated = ds.tailSet(UNDATED, false);
            if (!dated.isEmpty() && !effective(kind) && dated.first().isAfter(today) && snapshotDay(kind, today).isEmpty()) {
                out.add("0 rows served for " + today + ": '" + kind + "' holds " + (dated.size() == 1 ? "only " + dated.first() : dated.first() + " to " + dated.last())
                        + ", none on or before " + today + " within lookback-days " + lookbackDays);
            }
        });
        return out;
    }

    /**
     * UP, and what is wrong with the files indexed so far: "UP (3 unreadable lines in trading/2026-09-30/trade.jsonl
     * (line 201: ...))". The rest of each such file is served.
     */
    @Override
    public com.ash.drishtiplatform.api.engine.Health health() {
        Instant now = Instant.now();
        if (!Files.isDirectory(root)) {
            return com.ash.drishtiplatform.api.engine.Health.down(now, "no directory " + root);
        }
        List<String> said = problems.entrySet().stream()
                .sorted(java.util.Map.Entry.comparingByKey(java.util.Comparator.comparing(DayKey::day).reversed().thenComparing(DayKey::kind)))
                .map(e -> e.getValue().describe(where(e.getKey()))).toList();
        String indexNote = datedIdx.enabled() ? datedIdx.index().summary() : null;
        said = new ArrayList<>(said);
        said.addAll(stale(LocalDate.now(java.time.ZoneId.of(businessZone))));
        List<String> notes = new ArrayList<>(said.subList(0, Math.min(3, said.size())));
        if (said.size() > 3) {
            notes.add("and " + (said.size() - 3) + " more files");
        }
        if (indexNote != null) {
            notes.add(indexNote);
        }
        return new com.ash.drishtiplatform.api.engine.Health(com.ash.drishtiplatform.api.engine.Health.State.UP, notes, now);
    }
}
