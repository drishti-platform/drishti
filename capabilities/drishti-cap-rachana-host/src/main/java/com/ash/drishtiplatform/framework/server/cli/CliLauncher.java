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
package com.ash.drishtiplatform.framework.server.cli;

import com.ash.drishtiplatform.framework.common.JsonCodec;
import com.ash.drishtiplatform.framework.engine.ViewPipeline;
import com.ash.drishtiplatform.framework.engine.design.AutoDesigner;
import com.ash.drishtiplatform.framework.engine.shape.ShapeService;
import com.ash.drishtiplatform.framework.rachana.SutraRegistry;
import java.io.PrintStream;
import java.util.List;
import org.springframework.boot.Banner;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * Starts the engine for one {@code sutra} command: the application context without a web server (no port is opened, hot
 * reload and the demo ticker are off, logging is quiet), then the {@link SutraCli}, then closes it. Usage errors are decided
 * before anything starts. The command writes nothing to the site: its data folder is a scratch folder made for the run and
 * deleted after it (identity database, content store, caches, derived pages, temp files); the official VaR and exposure
 * captures, compute workers, write-back and Drishti*net are off; the packs' connector templates are read in memory. The
 * site's lakes (Delta, Iceberg, files, feeds) and its added and installed packs are still read from the real data folder.
 */
public final class CliLauncher {

    private CliLauncher() {}

    /** True when the command line is the CLI's: {@code sutra ...}. */
    public static boolean isCli(String[] args) {
        return args.length > 0 && "sutra".equals(args[0]);
    }

    /** Runs {@code args} (starting with {@code sutra}) as the {@code application} (the server's main class) and returns the exit code. */
    public static int launch(Class<?> application, String[] args, PrintStream out, PrintStream err) {
        List<String> rest = List.of(args).subList(1, args.length);
        try {
            CliArgs.parse(rest);                              // fail fast on a bad command line, without starting the engine
        } catch (CliArgs.UsageException e) {
            return new SutraCli(null, out, err).run(rest);
        }
        java.nio.file.Path scratch;
        try {
            scratch = com.ash.drishtiplatform.framework.common.TempFiles.createDir("sutra-cli");   // the CLI keeps nothing: everything it writes goes here
        } catch (java.io.IOException e) {
            err.println("sutra: cannot make a scratch directory: " + e.getMessage());
            return SutraCli.PROBLEMS;
        }
        // the packs the command line names are loaded, whatever DRISHTI_PACKS says: a pack is checked with its own About text
        java.util.Map<String, String> was = new java.util.HashMap<>();
        java.util.Map<String, String> props = new java.util.LinkedHashMap<>(packProperties(rest));
        // system properties, so they win over application.yaml and the environment (Spring's default properties rank below both)
        props.putAll(scratchProperties(scratch, props, System.getenv()));
        props.forEach((k, v) -> { was.put(k, System.getProperty(k)); System.setProperty(k, v); });
        // run in-process (a test's JVM), the command's context configures the process-wide Rachana settings with its scratch folder: put back
        Runnable rachana = com.ash.drishtiplatform.framework.rachana.DrishtiRachana.keep();
        try (ConfigurableApplicationContext ctx = new SpringApplicationBuilder(application)
                .web(WebApplicationType.NONE).bannerMode(Banner.Mode.OFF).logStartupInfo(false)
                .run()) {
            String noPacks = draftWithoutPacks(rest, ctx.getBean(com.ash.drishtiplatform.framework.packs.PackRegistry.class).packs().stream().map(com.ash.drishtiplatform.framework.packs.Pack::name).toList(),
                    String.join(", ", com.ash.drishtiplatform.framework.module.runtime.ModuleBoot.foldersOf(System::getProperty).stream().map(java.nio.file.Path::toString).toList()));
            if (noPacks != null) {
                err.println(noPacks);
                return SutraCli.PROBLEMS;
            }
            SutraCli.Services s = new SutraCli.Services(ctx.getBean(SutraRegistry.class), ctx.getBean(ViewPipeline.class),
                    ctx.getBean(ShapeService.class), ctx.getBean(AutoDesigner.class), ctx.getBean(JsonCodec.class),
                    new HelpChecks(ctx.getBean(com.ash.drishtiplatform.framework.rachana.about.AboutCatalog.class), glossaryLookup(ctx),
                            ctx.getBean(com.ash.drishtiplatform.rachana.format.Formats.class), ctx.getBean(JsonCodec.class)));
            return new SutraCli(s, out, err).run(rest);
        } catch (RuntimeException | OutOfMemoryError e) {
            Throwable root = e;
            while (root.getCause() != null && root.getCause() != root) {
                root = root.getCause();
            }
            err.println("sutra: the engine could not start or finish: " + (root.getMessage() == null ? root.getClass().getSimpleName() : root.getMessage())
                    + (root instanceof OutOfMemoryError ? " (the input is too large)" : "; check DRISHTI_PACKS_DIR and DRISHTI_PACKS"));
            return SutraCli.PROBLEMS;
        } finally {
            rachana.run();
            was.forEach((k, v) -> { if (v == null) { System.clearProperty(k); } else { System.setProperty(k, v); } });
            try (java.util.stream.Stream<java.nio.file.Path> walk = java.nio.file.Files.walk(scratch)) {
                walk.sorted(java.util.Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
            } catch (java.io.IOException ignored) {
                // a scratch directory left in the temp folder is harmless
            }
        }
    }

    /**
     * Why a draft ({@code sutra design}) cannot be made: it needs the packs' graph configuration (id-patterns and fields: a {@code CP-...} value
     * is a counterparty, so the title, F7 and the links panel link to it), and no pack is loaded, which happens when the modules folder holds
     * no module package (a checkout whose modules are not built). Null when a pack is loaded or the command is not a draft.
     */
    static String draftWithoutPacks(List<String> rest, java.util.Collection<String> loadedPacks, String modulesHome) {
        if (rest.isEmpty() || !"design".equals(rest.get(0)) || !loadedPacks.isEmpty()) {
            return null;
        }
        return "sutra design: no pack is loaded (the modules folder " + modulesHome + " holds no module package), so the draft would have none of the links "
                + "the packs' id-patterns define: build the packages (python tools/drishti.py build modules) or name the folder that holds them (DRISHTI_MODULES_HOME)";
    }

    /** Settings of the site's data folder a command reads, each named by the variable that overrides it, and its place in the data folder. */
    private static final String[][] READ_FROM_SITE = {
        {com.ash.drishtiplatform.lake.config.Lakes.DEMO_ROOT_ENV, "delta/demo"}, {"DRISHTI_ICEBERG_ROOT", "iceberg"}, {"DRISHTI_FILES_ROOT", "files"}, {"DRISHTI_FEEDS", "feeds"},
        {"DRISHTI_PACKS_OVERLAY", "packs/added.yaml"}, {"DRISHTI_PACKS_INSTALLED", "packs/installed"},
        {"DRISHTI_PACKS_SAMPLES_FILE", "packs/samples-mode"}};

    /** Every folder, file or database a server writes, pointed into the scratch folder whatever the environment names. */
    private static final String[][] WRITTEN_TO_SCRATCH = {
        {"drishti.tmp-dir", "tmp"}, {"DRISHTI_CACHE_ROOT", "data/cache"}, {"drishti.store.file", "store.yaml"},
        {"drishti.store.root", "data/fstore"}, {"drishti.index.dir", "data/index"}, {"drishti.collab.dir", "data/collab"},
        {"drishti.admin.uninstalled-dir", "data/uninstalled"}, {"drishti.reports.folder", "data/reports"},
        {"drishti.bi.query.store-dir", "data/bi-store"}, {"drishti.identity.users-file", "data/identity/users.json"},
        {"drishti.identity.audit-file", "data/identity/audit.jsonl"}, {"drishti.ui-kit.site-dir", "data/ui-kit"},
        {"drishti.governance.dir", "data/governance"}, {"drishti.builder.designs.dir", "data/designs"},
        {"drishti.builder.dev-dir", "data/dev-sutras"}, {"drishti.loads.dir", "data/loads"},
        {"drishti.packs.deploy.history-file", "data/packs/deploy-history.jsonl"}, {"drishti.disk.dumps-dir", "data/dumps"},
        {"drishti.net.dir", "net"}, {"drishti.compute.file", "compute.yaml"}, {"drishti.edit.file", "edit.yaml"}};

    /**
     * The settings that keep one command off the site: the data folder and every folder a server writes in {@code scratch}
     * (a missing store, compute, write-back or net file means that feature's defaults: a local store, compute, write-back and
     * Drishti*net off; a module's own folders default under the data folder, so they are the scratch folder's too), ticking and hot reload off, and the site's lakes and added packs read where they
     * are, unless {@code given} (the command line's packs), a system property or {@code env} names them already.
     */
    static java.util.Map<String, String> scratchProperties(java.nio.file.Path scratch, java.util.Map<String, String> given, java.util.Map<String, String> env) {
        java.nio.file.Path site = java.nio.file.Path.of(com.ash.drishtiplatform.framework.common.support.DataDir.root());   // absolute (Roots)
        java.util.Map<String, String> out = new java.util.LinkedHashMap<>();
        for (String[] r : READ_FROM_SITE) {
            boolean named = given.containsKey(r[0]) || System.getProperty(r[0]) != null || env.get(r[0]) != null
                    || "DRISHTI_PACKS_INSTALLED".equals(r[0]) && (given.containsKey("drishti.packs.installed-dir")
                            || System.getProperty("drishti.packs.installed-dir") != null);
            if (!named) {
                out.put(r[0], site.resolve(r[1]).toString());
            }
        }
        out.put(com.ash.drishtiplatform.framework.common.support.DataDir.PROPERTY, scratch.resolve("data").toString());
        for (String[] w : WRITTEN_TO_SCRATCH) {
            out.put(w[0], scratch.resolve(w[1]).toString());
        }
        out.put("drishti.identity.database-url", "jdbc:sqlite:" + scratch.resolve("data/identity/drishti.db"));
        out.put("drishti.rachana.hot-reload", "false");
        out.put("drishti.sources.plugins.demo.settings.ticking", "false");
        out.put("spring.main.lazy-initialization", "true");
        out.put("logging.level.root", "WARN");
        return out;
    }

    /**
     * The lint's "does this field have an explanation" question, answered by the same resolver as the About drawer: the kind's
     * glossary, the pack's vocabulary, a derived kind's formula, then the core vocabulary.
     */
    private static com.ash.drishtiplatform.framework.rachana.about.GlossaryLookup glossaryLookup(ConfigurableApplicationContext ctx) {
        var resolver = new com.ash.drishtiplatform.framework.rachana.about.GlossaryResolver(ctx.getBean(com.ash.drishtiplatform.framework.rachana.about.AboutCatalog.class));
        var router = ctx.getBean(com.ash.drishtiplatform.framework.engine.source.SourceRouter.class);
        return (kind, field) -> resolver.resolve(kind, field, key -> key.indexOf('.') >= 0 ? java.util.Optional.empty()
                : router.describeField(kind, key)
                        .map(n -> com.ash.drishtiplatform.framework.rachana.about.GlossaryEntry.derived(key, n.means(), n.formula(), n.origin()))).isPresent();
    }

    /**
     * The packs behind the paths of a command line (a pack folder, or a Sutra file inside one: the nearest folder holding a
     * {@code pack.yaml}), added to the enabled packs, so {@code sutra lint|test modules/<module>/packs/alpha} checks alpha with its
     * About text and glossary even when DRISHTI_PACKS names other packs. A pack outside the packs folder is read from its
     * parent folder (as an installed pack). Empty when no path is in a pack.
     */
    static java.util.Map<String, String> packProperties(List<String> rest) {
        java.util.Set<String> names = new java.util.LinkedHashSet<>();
        java.nio.file.Path outside = null;
        String named = System.getProperty("drishti.packs.dir", System.getenv("DRISHTI_PACKS_DIR"));
        java.nio.file.Path packsDir = named != null && !named.isBlank() ? com.ash.drishtiplatform.framework.common.support.Roots.anchored(named)
                : java.nio.file.Path.of(com.ash.drishtiplatform.framework.common.support.Roots.config("packs"));   // under the install folder only when no packs folder is named
        for (String arg : rest) {
            if (arg.startsWith("-")) {
                continue;
            }
            java.nio.file.Path p = java.nio.file.Path.of(arg).toAbsolutePath().normalize();
            for (java.nio.file.Path d = java.nio.file.Files.isDirectory(p) ? p : p.getParent(); d != null; d = d.getParent()) {
                java.nio.file.Path yaml = d.resolve("pack.yaml");
                if (java.nio.file.Files.isRegularFile(yaml)) {
                    names.add(packName(yaml, d.getFileName().toString()));
                    java.nio.file.Path found = d;
                    boolean resolved = com.ash.drishtiplatform.framework.common.resolution.ConfigResolution.ofProcess().packs().packs().values().stream().anyMatch(l -> l.dir().equals(found));
                    if (!resolved && !com.ash.drishtiplatform.framework.common.support.PackFolders.roots(packsDir).contains(d.getParent()) && outside == null) {   // a pack the resolution finds is inside
                        outside = d.getParent();
                    }
                    break;
                }
            }
        }
        if (names.isEmpty()) {
            return java.util.Map.of();
        }
        String already = System.getProperty("drishti.packs.enabled", java.util.Objects.requireNonNullElse(System.getenv("DRISHTI_PACKS"), ""));
        java.util.Set<String> all = new java.util.LinkedHashSet<>();
        for (String n : already.split(",")) {
            if (!n.isBlank()) {
                all.add(n.strip());
            }
        }
        all.addAll(names);
        java.util.Map<String, String> out = new java.util.LinkedHashMap<>();
        out.put("drishti.packs.enabled", String.join(",", all));
        // a command-line check never writes the site's connector files (config/connectors): it gets a private folder
        // unless one is named (drishti.sources.connectors-dir or DRISHTI_CONNECTORS_DIR)
        if (System.getProperty("drishti.sources.connectors-dir") == null && System.getenv("DRISHTI_CONNECTORS_DIR") == null) {
            out.put("drishti.sources.connectors-dir", com.ash.drishtiplatform.framework.common.TempFiles.root()
                    .resolve("drishti-cli-connectors-" + ProcessHandle.current().pid()).toString());
        }
        if (outside != null) {
            out.put("drishti.packs.installed-dir", outside.toString());
        }
        // nor does it load the packs an administrator added to this site (<data dir>/packs/added.yaml): a pack checked on its own
        // is checked with the packs it names, not with whatever the server in this folder runs (a pack defining counterparty
        // failed beside the site's core pack)
        if (System.getProperty("DRISHTI_PACKS_OVERLAY") == null && System.getenv("DRISHTI_PACKS_OVERLAY") == null) {
            out.put("DRISHTI_PACKS_OVERLAY", com.ash.drishtiplatform.framework.common.TempFiles.root()
                    .resolve("drishti-cli-no-added-packs-" + ProcessHandle.current().pid() + ".yaml").toString());
        }
        return out;
    }

    private static String packName(java.nio.file.Path yaml, String folder) {
        try {
            for (String line : java.nio.file.Files.readAllLines(yaml)) {
                if (line.startsWith("name:")) {
                    String n = line.substring(5).strip().replace("\"", "").replace("'", "");
                    return n.isEmpty() ? folder : n;
                }
            }
        } catch (java.io.IOException ignored) {
            // the folder's name stands in
        }
        return folder;
    }
}
