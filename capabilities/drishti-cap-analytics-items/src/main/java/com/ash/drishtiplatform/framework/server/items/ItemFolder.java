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
package com.ash.drishtiplatform.framework.server.items;

import com.ash.drishtiplatform.framework.identity.items.ItemStore;
import com.ash.drishtiplatform.framework.server.node.DirectoryWatcher;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The shipped content of the BI folder (the BI folder of the one resolution): {@code reports/<id>.report.yaml}, {@code boards/<id>.board.yaml},
 * {@code notebooks/<id>.notebook.yaml}, {@code python/}, {@code themes/}; and the table layer's folder (the tables kind of the one resolution): a folder per
 * domain of {@code .table.yaml} and {@code .model.yaml} files, items of the kinds {@code table} and {@code model}. Each file is a published, read-only item of the virtual
 * workspace {@value #WORKSPACE}; its catalogue fields come from the top-level keys {@code title}, {@code description}, {@code owner},
 * {@code tags}, {@code endorsement} and {@code audience} ({@code roles}, {@code users}, {@code packs}). Phase 1 stores the body and does not run it.
 *
 * <p>The folder is watched ({@code drishti.items.watch}: auto, poll or off; file events with a polling safety net, the pattern of the Sutra
 * registry and the connector files): a file added appears, a file changed becomes the next version, a file deleted is gone, and a file that
 * does not parse keeps its last good version and is listed in {@link #problems()}. Readers use an immutable snapshot and never wait on the disk.
 * With {@code watch: off} the folder is read when {@code folder-refresh} has passed since the last read, on the next request.
 */
public final class ItemFolder implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(ItemFolder.class);
    /** The id of the virtual workspace that holds the folder's items. */
    public static final String WORKSPACE = "shipped";
    /** The tag a shipped file with {@code sample: true} carries; the sample-visibility setting hides tagged items from those who may not see samples. */
    public static final String SAMPLE_TAG = com.ash.drishtiplatform.framework.server.model.mq.ModelItems.SAMPLE_TAG;
    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory());
    private static final Map<String, String> KINDS = Map.of("reports", "report", "boards", "board", "notebooks", "notebook", "python", "python", "themes", "theme");
    /** BI's old folders of dataset and model files: a file there is refused with the migration's command (docs/architecture/ARCHITECTURE.md §28 Q18). */
    private static final List<String> OLD_FOLDERS = List.of("datasets", "models");
    /** The code of an old dataset or model file the server refuses (rupaka/TABLES_AND_MODELS.md, the migration). */
    public static final String MIGRATE_FIRST = "DRS-9196";
    /** The code of a file refused because another file (another domain folder's) holds the same id: neither is read. */
    public static final String DEFINED_TWICE = "DRS-9610";
    /** The table layer's files (docs/architecture/ARCHITECTURE.md §28 step 5): items of the kinds {@code table} and {@code model}, as the editors store them. */
    private static final Map<String, String> LAYER = Map.of("table", "table", "model", "model");

    /** One file as last read: its stamp, the last good item (null until one parses) and the problem with the latest content, if any. */
    private record Entry(long modified, long size, ItemStore.Item item, String problem, Instant problemSince) {}

    /** A file that could not be read: shown in Admin, BI settings and on Health. */
    public record Problem(String file, String message, Instant since, boolean keptLastGood) {}

    private final Path dir;
    private final Path tablesDir;
    /** The release's own BI and table folders, read first and never written (a site folder that is a separate one); the site's files win by their path. */
    private Path defaultsDir;
    private Path defaultsTablesDir;
    /** Drishti's own folders of files uploaded in Admin, read after the site's (an upload wins by path); the operator's folders are never written. */
    private volatile Path uploadsDir;
    private volatile Path uploadsTablesDir;
    /** True: the shipped BI and table files come from the one resolution ({@link #withResolution}); the folders are then only the uploads and the old-form check. */
    private volatile boolean resolved;
    private volatile java.util.function.Function<String, List<com.ash.drishtiplatform.framework.common.resolution.ModuleResources.Located>> scan;
    private volatile Map<String, com.ash.drishtiplatform.framework.common.resolution.ModuleResources.Dirs> resolvedDirs;
    private final Duration refresh;
    private final String watchMode;
    private final AtomicBoolean loading = new AtomicBoolean();
    private final List<Runnable> changeListeners = new java.util.concurrent.CopyOnWriteArrayList<>();
    private volatile Map<String, Entry> entries = Map.of();
    /** The files refused because another file holds their id (file key: the problem naming every such file). */
    private volatile Map<String, String> duplicates = Map.of();
    private volatile List<ItemStore.Item> items = List.of();
    private volatile List<ItemStore.Item> everything = List.of();
    private volatile Set<String> hidden = Set.of();
    private volatile long loadedAt = Long.MIN_VALUE;
    private volatile DirectoryWatcher watcher;
    private volatile DirectoryWatcher tablesWatcher;
    /** The folders of the modules that are on, by kind ({@code bi}, {@code tables}): watched beside the site's (null: none). */
    private volatile java.util.function.Function<String, List<Path>> moduleDirs;
    private final List<DirectoryWatcher> moduleWatchers = new java.util.concurrent.CopyOnWriteArrayList<>();

    /** Whether a domain folder's content is read: false for the folder of a module that is off ({@link #withDomains}). */
    private volatile java.util.function.Predicate<String> domainOn = d -> true;

    /**
     * Reads a domain folder ({@code reports/sample/}, {@code tables/sample/}: docs/architecture/KERNEL_AND_MODULES.md section 8) only while
     * {@code on} says its domain is on: a module that is off brings no BI file.
     */
    public ItemFolder withDefaults(Path biDefaults, Path tablesDefaults) {
        this.defaultsDir = biDefaults == null || biDefaults.normalize().equals(dir.normalize()) ? null : biDefaults;
        this.defaultsTablesDir = tablesDefaults == null || tablesDir == null || tablesDefaults.normalize().equals(tablesDir.normalize()) ? null : tablesDefaults;
        return this;
    }

    /**
     * Reads the shipped BI files and the table layer's files through the one resolution ({@link com.ash.drishtiplatform.framework.packs.PackPaths#scan},
     * kinds {@code bi} and {@code tables}: the site's, the modules' that are on, the kernel's) in place of the folders given. A name is unique
     * across them; Drishti's own uploads are read after, as before.
     */
    public ItemFolder withResolution(java.util.function.Function<String, List<com.ash.drishtiplatform.framework.common.resolution.ModuleResources.Located>> scan,
            Map<String, com.ash.drishtiplatform.framework.common.resolution.ModuleResources.Dirs> dirs) {
        this.scan = scan;
        this.resolvedDirs = dirs;
        this.resolved = true;
        return this;
    }

    /** The folders of the modules that are on, by resolution kind: watched with the site's, so a file added to a module's BI or table folder is seen. */
    public ItemFolder withModuleDirs(java.util.function.Function<String, List<Path>> dirs) {
        this.moduleDirs = dirs;
        return this;
    }

    /** Names Drishti's own folders of uploaded BI and table-layer files, read after the site's own. */
    public ItemFolder withUploads(Path bi, Path tables) {
        this.uploadsDir = bi;
        this.uploadsTablesDir = tables;
        return this;
    }

    public ItemFolder withDomains(java.util.function.Predicate<String> on) {
        this.domainOn = on == null ? d -> true : on;
        return this;
    }

    public ItemFolder(String dir, Duration refresh, String watchMode) {
        this(dir, null, refresh, watchMode);
    }

    /**
     * @param dir the BI folder (reports, boards, notebooks, Python items, themes)
     * @param tablesDir the table layer's folder (the tables kind of the one resolution: a folder per domain of {@code .table.yaml} and {@code .model.yaml}), or null
     */
    public ItemFolder(String dir, String tablesDir, Duration refresh, String watchMode) {
        this.dir = Path.of(dir);
        this.tablesDir = tablesDir == null ? null : Path.of(tablesDir);
        this.refresh = refresh;
        this.watchMode = watchMode == null ? "auto" : watchMode;
        if (!Set.of("auto", "poll", "off").contains(this.watchMode)) {
            throw new IllegalArgumentException("drishti.items.watch must be auto, poll or off, not " + watchMode);
        }
    }

    /**
     * Refuses a site that still has its items in the old {@code bi/} folder beside the default {@code rupaka/} (a folder the site names
     * itself with {@code drishti.items.dir} is its own): the old folder is named with the new one, nothing is read from it.
     */
    public static void refuseRetiredFolder(Path siteDir) {
        if (siteDir == null || siteDir.getParent() == null || !"rupaka".equals(String.valueOf(siteDir.getFileName()))) {
            return;
        }
        Path old = siteDir.getParent().resolve("bi");
        for (String sub : KINDS.keySet()) {
            if (Files.isDirectory(old.resolve(sub))) {
                throw new IllegalStateException(old + " is the old folder of the items (reports, boards, notebooks, python, themes): rename it to " + siteDir
                        + " (its tables/ folder, if any, goes to the site's tables/ folder), then start again");
            }
        }
    }

    /** Reads the folder once and starts watching it (unless {@code watch: off}). */
    public void start() {
        reload();
        if (!"off".equals(watchMode) && watcher == null) {
            DirectoryWatcher w = new DirectoryWatcher(dir, watchMode, Math.max(50, refresh.toMillis()), this::reload, "drishti-bi-watch");
            w.start();
            watcher = w;
            if (tablesDir != null) {
                DirectoryWatcher t = new DirectoryWatcher(tablesDir, watchMode, Math.max(50, refresh.toMillis()), this::reload, "drishti-bi-tables-watch");
                t.start();
                tablesWatcher = t;
            }
            if (moduleDirs != null) {
                java.util.Set<Path> seen = new java.util.LinkedHashSet<>();
                for (String kind : List.of("rupaka", "tables")) {            // one watcher for each module folder, once
                    for (Path d : moduleDirs.apply(kind)) {
                        if (seen.add(d.toAbsolutePath().normalize())) {
                            DirectoryWatcher m = new DirectoryWatcher(d, watchMode, Math.max(50, refresh.toMillis()), this::reload, "drishti-bi-module-watch");
                            m.start();
                            moduleWatchers.add(m);
                        }
                    }
                }
            }
        }
    }

    /**
     * The module set changed (i9f MM06, a listener of the module snapshot): the module folders watched follow it (a watcher for each new
     * module folder, the watcher of a removed one closed), then the files are read again, so an added module's BI and tables appear and a
     * removed one's go.
     */
    public void modulesChanged() {
        java.util.function.Function<String, List<Path>> dirs = moduleDirs;
        if (dirs != null && watcher != null) {
            java.util.Set<Path> now = new java.util.LinkedHashSet<>();
            for (String kind : List.of("rupaka", "tables")) {
                dirs.apply(kind).forEach(d -> now.add(d.toAbsolutePath().normalize()));
            }
            for (DirectoryWatcher m : List.copyOf(moduleWatchers)) {
                if (!now.remove(m.dir().toAbsolutePath().normalize())) {
                    m.close();
                    moduleWatchers.remove(m);
                }
            }
            for (Path d : now) {
                DirectoryWatcher m = new DirectoryWatcher(d, watchMode, Math.max(50, refresh.toMillis()), this::reload, "drishti-bi-module-watch");
                m.start();
                moduleWatchers.add(m);
            }
        }
        reload();
    }

    @Override
    public void close() {
        DirectoryWatcher w = watcher;
        watcher = null;
        if (w != null) {
            w.close();
        }
        DirectoryWatcher t = tablesWatcher;
        tablesWatcher = null;
        if (t != null) {
            t.close();
        }
        moduleWatchers.forEach(DirectoryWatcher::close);
        moduleWatchers.clear();
    }

    /** OFF, WATCHING or POLLING. */
    public String watchState() {
        DirectoryWatcher w = watcher;
        return w == null ? "OFF" : w.state();
    }

    /** The folder's items (all published); never null. A version number counts the content changes seen since the server started. */
    public List<ItemStore.Item> items() {
        if (watcher == null && (loadedAt == Long.MIN_VALUE || System.nanoTime() - loadedAt > refresh.toNanos())) {
            reload();
        }
        return items;
    }

    /** Every file's item, hidden ones included (Admin, Artifacts reads this to count dependants; the catalogue never does). */
    public List<ItemStore.Item> allItems() {
        items();
        return everything;
    }

    /** Hides the files with these catalogue ids from the catalogue (Admin, Artifacts, Disable); the files stay on disk. */
    public void hide(Set<String> ids) {
        hidden = Set.copyOf(ids);
        items = visible(everything, hidden);
    }

    public Set<String> hidden() {
        return hidden;
    }

    private static List<ItemStore.Item> visible(List<ItemStore.Item> all, Set<String> hide) {
        return hide.isEmpty() ? all : all.stream().filter(i -> !hide.contains(i.id())).toList();
    }

    private volatile Map<String, String> moduleOfItem = Map.of();

    /** The module whose BI or tables folder holds the item's file; "" for a file of the site, the kernel or an upload, and for a stored item. */
    public String moduleOf(String id) {
        return moduleOfItem.getOrDefault(id, "");
    }

    public Optional<ItemStore.Item> item(String id) {
        return items().stream().filter(i -> i.id().equals(id)).findFirst();
    }

    public List<Problem> problems() {
        List<Problem> out = new ArrayList<>();
        Map<String, String> twice = duplicates;
        entries.forEach((file, e) -> {
            if (twice.containsKey(file)) {
                out.add(new Problem(file, twice.get(file), Instant.now(), false));          // refused, not kept: no version of it is read
            } else if (e.problem() != null) {
                out.add(new Problem(file, e.problem(), e.problemSince(), e.item() != null));
            }
        });
        out.sort(Comparator.comparing(Problem::file));
        return out;
    }

    /** The id of the BI module: the files it ships in its own folder are BI's own items (module "kernel" in the catalogue), not another module's. */
    private static final String BI_MODULE = "rupaka";

    public static boolean isShipped(String id) {
        return com.ash.drishtiplatform.framework.server.model.mq.ModelItems.isShipped(id);
    }

    /** Looks at the folder now: adds, changes and removes what the files say. One pass at a time; a pass already running makes this a no-op. */
    public void reload() {
        if (!loading.compareAndSet(false, true)) {
            return;
        }
        try {
            Map<String, Entry> next = new TreeMap<>();
            Map<String, Object[]> cands = new TreeMap<>();                    // key -> {kind, file}: read after the folders and the resolution are walked
            Map<String, String> candModule = new TreeMap<>();                 // key -> the module whose folder holds the file (absent: site, kernel or upload)
            List<Path> biRoots = new java.util.ArrayList<>();       // the release's files, then the site's, then Drishti's uploads (each wins over the one before by path)
            if (defaultsDir != null) {
                biRoots.add(defaultsDir);
            }
            biRoots.add(dir);
            if (resolved) {                                                  // the shipped files come from the resolution; the folders: the old-form check
                var d = resolvedDirs.get("rupaka");
                biRoots.clear();
                if (d != null && d.kernel() != null) {
                    biRoots.add(d.kernel());
                }
                if (d != null && d.site() != null) {
                    biRoots.add(d.site());
                }
                for (var l : scan.apply("rupaka")) {
                    String[] seg = l.rel().split("/");
                    String kind = KINDS.get(seg[0]);
                    if (kind != null && (seg.length < 3 || domainOn.test(seg[1]))) {
                        cands.put(l.rel(), new Object[] {kind, l.path()});
                        if (l.module() != null && !BI_MODULE.equals(l.module())) {      // BI's own files (its themes) are BI's own items: kernel, not a module's
                            candModule.put(l.rel(), l.module());
                        }
                    }
                }
                for (var l : scan.apply("tables")) {
                    String n = l.name();
                    String layerKind = n.endsWith(".table.yaml") ? "table" : n.endsWith(".model.yaml") ? "model" : null;
                    String[] seg = l.rel().split("/");
                    if (layerKind != null && (seg.length < 2 || domainOn.test(seg[0]))) {
                        cands.put("tables/" + l.rel(), new Object[] {layerKind, l.path()});
                        if (l.module() != null) {
                            candModule.put("tables/" + l.rel(), l.module());
                        }
                    }
                }
            }
            if (uploadsDir != null) {
                biRoots.add(uploadsDir);
            }
            List<Path> tableRoots = new java.util.ArrayList<>();
            if (tablesDir != null && !resolved) {
                if (defaultsTablesDir != null) {
                    tableRoots.add(defaultsTablesDir);
                }
                tableRoots.add(tablesDir);
            }
            if (uploadsTablesDir != null) {
                tableRoots.add(uploadsTablesDir);
            }
            for (Path biRoot : biRoots) {
            for (String old : OLD_FOLDERS) {                                   // BI's own dataset and model files: refused, the command named
                Path folder = biRoot.resolve(old);
                if (!Files.isDirectory(folder)) {
                    continue;
                }
                try (Stream<Path> files = Files.list(folder)) {
                    for (Path f : files.filter(p -> p.getFileName().toString().endsWith(".yaml")).sorted().toList()) {
                        String key = old + "/" + f.getFileName();
                        Entry was = entries.get(key);
                        next.put(key, new Entry(0, 0, null, MIGRATE_FIRST + ": a " + old.substring(0, old.length() - 1) + " file in BI's old form is not read: "
                                + "write it as tables and a model under the table layer's folder (TABLES_AND_MODELS.md)",
                                was != null && was.problemSince() != null ? was.problemSince() : Instant.now()));
                    }
                } catch (IOException e) {
                    LOG.warn("BI folder: {} unreadable: {}", folder, e.getMessage());
                }
            }
            for (Map.Entry<String, String> k : KINDS.entrySet()) {
                Path folder = biRoot.resolve(k.getKey());
                if (!Files.isDirectory(folder) || resolved && !isUploadRoot(biRoot)) {
                    continue;
                }
                try (Stream<Path> files = Files.list(folder)) {
                    for (Path f : files.sorted().toList()) {
                        if (Files.isDirectory(f)) {                            // a domain folder: reports/sample/x.report.yaml
                            if (!domainOn.test(f.getFileName().toString())) {
                                continue;
                            }
                            try (Stream<Path> inner = Files.list(f)) {
                                for (Path g : inner.filter(x -> x.getFileName().toString().endsWith("." + k.getValue() + ".yaml")).sorted().toList()) {
                                    String key = k.getKey() + "/" + f.getFileName() + "/" + g.getFileName();
                                    cands.put(key, new Object[] {k.getValue(), g});
                                }
                            }
                        } else if (f.getFileName().toString().endsWith("." + k.getValue() + ".yaml")) {
                            String key = k.getKey() + "/" + f.getFileName();
                            cands.put(key, new Object[] {k.getValue(), f});
                        }
                    }
                } catch (IOException e) {
                    LOG.warn("BI folder: {} unreadable: {}", folder, e.getMessage());
                }
            }
            }
            for (Path tablesRoot : tableRoots) {
            if (Files.isDirectory(tablesRoot)) {
                try (Stream<Path> domains = Files.list(tablesRoot)) {
                    for (Path domain : domains.filter(Files::isDirectory).filter(d -> domainOn.test(d.getFileName().toString())).sorted().toList()) {
                        try (Stream<Path> files = Files.list(domain)) {
                            for (Path f : files.sorted().toList()) {
                                String n = f.getFileName().toString();
                                String layerKind = n.endsWith(".table.yaml") ? "table" : n.endsWith(".model.yaml") ? "model" : null;
                                if (layerKind != null) {
                                    String key = "tables/" + domain.getFileName() + "/" + n;
                                    cands.put(key, new Object[] {LAYER.get(layerKind), f});
                                }
                            }
                        }
                    }
                } catch (IOException e) {
                    LOG.warn("BI folder: the tables folder {} unreadable: {}", tablesRoot, e.getMessage());
                }
            }
            }
            cands.forEach((key, kf) -> next.put(key, read((String) kf[0], (Path) kf[1], entries.get(key))));
            entries.keySet().stream().filter(x -> !next.containsKey(x)).forEach(x -> LOG.info("BI folder: {} removed", x));
            entries = Map.copyOf(next);
            // one id, one file: two files of one id (a report in reports/ and in reports/sample/, a model in tables/bi/ and in
            // tables/sample/) are BOTH refused and listed, never one picked: the other's readers would get it without their rules and masks
            Map<String, List<String>> filesOf = new java.util.LinkedHashMap<>();
            next.forEach((key, e) -> {
                if (e.item() != null && !key.startsWith("boards/")) {
                    filesOf.computeIfAbsent(e.item().id(), k -> new ArrayList<>()).add(key);
                }
            });
            Map<String, String> twice = new TreeMap<>();
            filesOf.forEach((id, keys) -> {
                if (keys.size() > 1) {
                    String why = DEFINED_TWICE + ": '" + id + "' is defined in " + String.join(" and ", keys)
                            + "; none is read: a name is unique across the domain folders (keep one, rename or remove the others)";
                    keys.forEach(k -> twice.put(k, why));
                    LOG.warn("BI folder: {}", why);
                }
            });
            duplicates = Map.copyOf(twice);
            Map<String, ItemStore.Item> byId = new java.util.LinkedHashMap<>();
            Map<String, String> modulesOf = new java.util.HashMap<>();
            next.forEach((key, e) -> {
                if (e.item() == null || (filesOf.getOrDefault(e.item().id(), List.of()).size() > 1)) {
                    return;
                }
                if (key.startsWith("boards/") && byId.containsKey(e.item().id())) {
                    return;
                }
                if (byId.containsKey(e.item().id()) && !key.startsWith("boards/")) {
                    LOG.warn("BI folder: {} and a board file of the same name: the report file is used, the board file is left out", key);
                }
                String owner = candModule.get(key);
                if (owner != null) {
                    modulesOf.put(e.item().id(), owner);
                } else {
                    modulesOf.remove(e.item().id());
                }
                byId.put(e.item().id(), e.item());                             // a 2.3 board file read as a report (R7) gives way to a report file of its name
            });
            List<ItemStore.Item> before = everything;
            everything = List.copyOf(byId.values());
            moduleOfItem = Map.copyOf(modulesOf);
            items = visible(everything, hidden);
            loadedAt = System.nanoTime();
            if (!before.equals(everything)) {
                changeListeners.forEach(l -> {
                    try {
                        l.run();
                    } catch (RuntimeException e) {
                        LOG.warn("BI folder: a change listener failed: {}", e.toString());
                    }
                });
            }
        } finally {
            loading.set(false);
        }
    }

    /** Runs {@code l} after a pass that changed what the folder holds (a file added, changed or removed, or read again because a module's hook arrived). */
    public void onChange(Runnable l) {
        changeListeners.add(l);
    }

    private boolean isUploadRoot(Path root) {
        return root.equals(uploadsDir);
    }

    private Entry read(String kind, Path file, Entry before) {
        long modified;
        long size;
        try {
            modified = Files.getLastModifiedTime(file).toMillis();
            size = Files.size(file);
        } catch (IOException e) {
            return before != null ? before : new Entry(0, 0, null, e.getMessage(), Instant.now());
        }
        if (before != null && before.modified() == modified && before.size() == size
                && !(before.item() != null && "board".equals(before.item().kind()) && ItemHooks.current() != ItemHooks.NONE)) {
            return before;                                                    // unchanged (a 2.3 board kept as a board was read before the BI product's hook was there: read it again once it is)
        }
        try {
            String text = Files.readString(file, StandardCharsets.UTF_8);
            ItemStore.Item parsed = parse(kind, file, text, Instant.ofEpochMilli(modified));
            ItemStore.Item old = before == null ? null : before.item();
            int version = old == null ? 1 : old.body().equals(text) ? old.publishedVersion() : old.publishedVersion() + 1;
            ItemStore.Item item = new ItemStore.Item(parsed.id(), parsed.workspace(), parsed.kind(), parsed.title(), parsed.description(), parsed.owner(),
                    parsed.tags(), parsed.body(), "published", version, parsed.endorsement(), parsed.endorsedBy(), parsed.audienceRoles(), parsed.audienceUsers(),
                    parsed.audiencePacks(), "", null, parsed.createdAt(), parsed.updatedAt(), "", parsed.publishedAt(), "");
            LOG.info("BI folder: {} {} (version {})", file.getFileName(), old == null ? "added" : "changed", version);
            return new Entry(modified, size, item, null, null);
        } catch (IOException | RuntimeException e) {
            String why = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage().lines().findFirst().orElse("");
            LOG.warn("BI folder: {} not loaded{}: {}", file, before != null && before.item() != null ? " (keeping the last good version)" : "", why);
            return new Entry(modified, size, before == null ? null : before.item(), why,
                    before != null && before.problem() != null ? before.problemSince() : Instant.now());
        }
    }

    private static ItemStore.Item parse(String kind, Path file, String text, Instant modified) throws IOException {
        JsonNode root = YAML.readTree(text);
        if (root == null || !root.isObject()) {
            throw new IOException("the file is YAML with a mapping at the top (key: value)");
        }
        String name = file.getFileName().toString();
        if (root.has("table") || root.path("rachana").asInt(0) == 3 && root.has("model")) {
            name = root.path(root.has("table") ? "table" : "model").asText(name);    // a definition of the table layer: its name
        } else {
            name = name.substring(0, name.length() - ("." + kind + ".yaml").length());
        }
        if ("board".equals(kind)) {                                       // 2.4.0 (R7): a board is a report with board pages; a 2.3 board file is read as one
            String converted = ItemHooks.current().boardFileToReport(text, "boards/" + file.getFileName());
            if (converted == null) {
                LOG.warn("BI folder: {} is a 2.3 board that does not parse, so it is not read as a report with board pages; its problems show on its item page", file.getFileName());
            } else {
                LOG.info("BI folder: {} is a 2.3 board, read as the report file:report:{}", file.getFileName(), name);
                kind = "report";
                text = converted;
            }
        }
        String endorsement = root.path("endorsement").asText("none");
        List<String> tags = strings(root.path("tags"));
        if (root.path("sample").asBoolean(false) && !tags.contains(SAMPLE_TAG)) {
            tags = new ArrayList<>(tags);
            tags.add(SAMPLE_TAG);                                    // sample content is hidden from business users as sample packs are
        }
        return new ItemStore.Item("file:" + kind + ":" + name, WORKSPACE, kind, root.path("title").asText(name), root.path("description").asText(""),
                root.path("owner").asText("shipped"), tags, text, "published", 1,
                List.of("none", "promoted", "certified").contains(endorsement) ? endorsement : "none", root.path("endorsedBy").asText(""),
                strings(root.path("audience").path("roles")), strings(root.path("audience").path("users")), strings(root.path("audience").path("packs")),
                "", null, modified, modified, "", modified, "");
    }

    private static List<String> strings(JsonNode n) {
        List<String> out = new ArrayList<>();
        if (n.isArray()) {
            n.forEach(x -> out.add(x.asText()));
        }
        return out;
    }
}
