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
package com.ash.drishtiplatform.framework.server.lifecycle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.framework.engine.command.Mnemonics;
import com.ash.drishtiplatform.framework.packs.Pack;
import com.ash.drishtiplatform.framework.packs.PackRegistry;
import com.ash.drishtiplatform.framework.packs.SamplePolicy;
import com.ash.drishtiplatform.framework.rachana.SutraRegistry;
import com.ash.drishtiplatform.framework.server.connectors.ConnectorManager;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * Live pack reload against real folders: a pack folder added, edited (well and badly), extended by another and deleted, a
 * burst of callers, and the sample-pack mode. The watcher polls every 200 ms here; every change is picked up without a restart.
 */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.packs.dir=${drishti.test.dir}/pack-reloader/packs",
        "drishti.packs.installed-dir=${drishti.test.dir}/pack-reloader/installed",
        "drishti.packs.overlay=${drishti.test.dir}/pack-reloader/added.yaml",
        "drishti.sources.connectors-dir=${drishti.test.dir}/pack-reloader/connectors",
        "drishti.packs.samples-file=${drishti.test.dir}/pack-reloader/samples-mode",
        "drishti.sources.plugins.demo.settings.ticking=false", "drishti.packs.enabled=alpha",
        "drishti.packs.watch=poll", "drishti.packs.poll=200ms", "drishti.packs.reload-debounce=100ms",
        "drishti.retry.packs.initial=300ms", "drishti.retry.packs.max=1s", "drishti.retry.packs.jitter=0",
        "drishti.identity.database-url=jdbc:sqlite:${drishti.test.dir}/packreload-${random.uuid}/identity.db"})
class PackReloaderTest {

    static Path root;
    private static final String SUTRA = """
            rachana: 1.2
            sutra: widget-view
            version: 1
            description: A widget.
            match: { kind: widget, priority: 10 }
            title: { pill: "Widget", id: $.id }
            strip:
              - { label: Id, bind: $.id }
            panels:
              - { id: built, kind: provenance, title: How this view was built }
            """;

    static {
        try {
            root = com.ash.drishtiplatform.framework.server.TestRun.dir("pack-reloader");   // its own folder, named in the properties above
            write("alpha", "Alpha", List.of(), List.of("thing"), "ALP", false, false);
        } catch (IOException e) {
            throw new ExceptionInInitializerError(e);
        }
    }


    @Autowired PackRegistry registry;
    @Autowired PackReloader reloader;
    @Autowired Mnemonics mnemonics;
    @Autowired SutraRegistry sutras;
    @Autowired ConnectorManager connectors;
    @Autowired com.ash.drishtiplatform.framework.engine.source.SourceRegistry sources;
    @Autowired SamplePolicy samples;
    @Autowired com.ash.drishtiplatform.framework.server.security.RoleCatalog roles;
    @Autowired com.ash.drishtiplatform.framework.server.security.PackAccess access;
    @Autowired com.ash.drishtiplatform.framework.engine.search.SearchProperties search;
    @Autowired com.ash.drishtiplatform.framework.graph.ReferenceCatalog references;
    @Autowired com.ash.drishtiplatform.rachana.format.Formats formats;
    @Autowired com.ash.drishtiplatform.framework.rachana.about.AboutCatalog about;

    /** Writes a small pack: a kind, a mnemonic, a Sutra, and a connector template named {@code <name>-feed}. */
    private static void write(String name, String title, List<String> extend, List<String> kinds, String mnemonic, boolean connector, boolean sample)
            throws IOException {
        writeIn(root.resolve("packs"), name, title, extend, kinds, mnemonic, connector, sample);
    }

    /** As {@link #write}, into {@code folder}. */
    private static void writeIn(Path folder, String name, String title, List<String> extend, List<String> kinds, String mnemonic, boolean connector,
            boolean sample) throws IOException {
        Path pack = Files.createDirectories(folder.resolve(name));
        Files.createDirectories(pack.resolve("sutras"));
        Files.writeString(pack.resolve("pack.yaml"), "pack: " + name + "\n" + (sample ? "sample: true\n" : "") + "version: 1.0.0\ntitle: " + title
                + "\nextends: " + extend + "\nkinds: " + kinds + "\nmnemonics:\n  " + mnemonic + ": {kind: " + kinds.get(0) + ", label: " + title + "}\n"
                + (connector ? "connectors:\n  " + name + "-feed:\n    plugin: file\n    kinds: " + kinds + "\n    settings:\n      root: "
                + root.resolve("data-" + name) + "\n" : ""));
        if (kinds.contains("widget")) {
            Files.writeString(pack.resolve("sutras/widget.v1.sutra.yaml"), SUTRA);
        }
    }

    private static void remove(String name) throws IOException {
        Path d = root.resolve("packs").resolve(name);
        if (Files.exists(d)) {
            try (Stream<Path> s = Files.walk(d)) {
                s.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
            }
        }
    }

    private void until(String what, BooleanSupplier ok) throws InterruptedException {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (System.nanoTime() < end) {
            if (ok.getAsBoolean()) {
                return;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("gave up waiting for: " + what + "; packs " + names() + ", problems " + registry.problems());
    }

    private static List<String> names0(PackRegistry r) {
        return r.packs().stream().map(Pack::name).toList();
    }

    private List<String> names() {
        return names0(registry);
    }

    private Pack pack(String name) {
        return registry.packs().stream().filter(p -> p.name().equals(name)).findFirst().orElse(null);
    }

    @AfterEach
    void clean() throws Exception {
        samples.clear();
        for (String n : List.of("beta", "gamma", "delta", "sam", "solo")) {
            remove(n);
        }
        until("the test packs to be gone", () -> names().equals(List.of("alpha")));
    }

    /** A folder no pack is edited in (Python's byte-code cache, git's) is matched by name, whatever the separator of the operating system. */
    @Test
    void cacheAndGitFoldersAreNoPartOfAPacksFingerprint() {
        assertThat(PackReloader.ignored(Path.of("scripts", "__pycache__", "make.cpython-313.pyc"))).isTrue();
        assertThat(PackReloader.ignored(Path.of("scripts", "__pycache__"))).isTrue();
        assertThat(PackReloader.ignored(Path.of(".git", "HEAD"))).isTrue();
        assertThat(PackReloader.ignored(Path.of("scripts", "make.py"))).isFalse();
        assertThat(PackReloader.ignored(Path.of("sutras", "my__pycache__notes.sutra.yaml"))).isFalse();
    }

    @Test
    void aNewPackFolderIsLoadedEditedAndRemovedWithoutARestart() throws Exception {
        assertThat(names()).containsExactly("alpha");
        write("beta", "Beta", List.of(), List.of("widget"), "WGT", true, false);                // added
        until("beta to be loaded", () -> pack("beta") != null);
        assertThat(mnemonics.of("WGT")).isPresent();
        assertThat(mnemonics.of("ALP")).isPresent();                                             // what was there stays
        until("beta's Sutra", () -> sutras.latest("widget-view").isPresent());
        until("beta's template to be a connector", () -> connectors.template("beta-feed").isPresent());
        assertThat(connectors.files().exists("beta-feed")).as("the server writes no connector file").isFalse();
        until("beta to be remembered for the next start", () -> {
            try {
                return Files.readString(root.resolve("added.yaml")).contains("beta");
            } catch (IOException e) {
                return false;
            }
        });
        assertThat(registry.problems()).isEmpty();

        write("beta", "Beta two", List.of(), List.of("widget"), "WGT", true, false);            // modified
        until("the new title", () -> pack("beta").title().equals("Beta two"));
        write("beta", "Beta three", List.of(), List.of("widget"), "WGX", true, false);          // a mnemonic renamed
        until("WGX", () -> mnemonics.of("WGX").isPresent());
        assertThat(mnemonics.of("WGT")).isEmpty();

        Path yaml = root.resolve("packs/beta/pack.yaml");                                        // a bad edit keeps the last good version
        Files.writeString(yaml, "pack: beta\nkinds: [widget\n");
        until("the problem to be reported", () -> registry.problems().containsKey("beta"));
        assertThat(pack("beta").title()).isEqualTo("Beta three");
        assertThat(mnemonics.of("WGX")).isPresent();
        write("beta", "Beta four", List.of(), List.of("widget"), "WGX", true, false);           // fixed
        until("the fix", () -> pack("beta").title().equals("Beta four") && registry.problems().isEmpty());

        remove("beta");                                                                          // deleted
        until("beta to be unloaded", () -> pack("beta") == null);
        assertThat(mnemonics.of("WGX")).isEmpty();
        assertThat(registry.removedOwner("widget")).isEqualTo("beta");                           // open views say "pack removed"
        until("its connector to stop with its template", () -> connectors.template("beta-feed").isEmpty() && !connectors.names().contains("beta-feed"));
        until("beta to be forgotten", () -> {
            try {
                return !Files.readString(root.resolve("added.yaml")).contains("beta");
            } catch (IOException e) {
                return false;
            }
        });
        assertThat(sutras.latest("widget-view")).isEmpty();
    }

    @Test
    void aPackAnotherPackExtendsIsNeverUnloaded() throws Exception {
        write("gamma", "Gamma", List.of(), List.of("widget"), "GAM", false, false);
        write("delta", "Delta", List.of("gamma"), List.of("gizmo"), "DEL", false, false);
        until("both to be loaded", () -> pack("gamma") != null && pack("delta") != null);

        remove("gamma");
        until("the dependency to be reported", () -> registry.problems().containsKey("gamma"));
        assertThat(registry.problems().get("gamma")).contains("delta");
        assertThat(names()).contains("gamma", "delta");                                          // kept as last loaded
        assertThatThrownBy(() -> reloader.unload("gamma", "test")).hasMessageContaining("extend");

        remove("delta");
        until("both to be gone", () -> pack("gamma") == null && pack("delta") == null);
        assertThat(registry.problems()).isEmpty();
    }

    @Test
    void aBadNewPackDoesNotHoldBackTheGoodOnes() throws Exception {
        write("beta", "Beta", List.of(), List.of("widget"), "WGT", false, false);
        write("gamma", "Gamma", List.of(), List.of("widget"), "GAM", false, false);              // claims the kind beta owns: they clash
        until("one of them loaded and the other reported", () -> registry.problems().size() == 1 && names().size() == 2);
        assertThat(registry.problems().values().iterator().next()).contains("widget");
        assertThat(names()).contains("alpha");                                                   // what was loaded keeps running
    }

    @Test
    void rolesLinksSearchColumnsFormatsAndAboutFollowAPackWithoutARestart() throws Exception {
        Path pack = Files.createDirectories(root.resolve("packs/delta/config"));
        Files.writeString(pack.resolve("formats.yaml"), "formats:\n  gizmo-fmt: {type: number, decimals: 2}\n");
        Files.writeString(pack.resolve("about.yaml"), "about:\n  kinds:\n    gizmo:\n      what: A gizmo.\n");
        String manifest = "pack: delta\nversion: 1.0.0\ntitle: Delta\nextends: []\nkinds: [gizmo]\nmnemonics:\n  GZM: {kind: gizmo, label: Gizmo}\n"
                + "roles:\n  gizmo-reader: {kinds: [gizmo]}\n" + "columns:\n  gizmo: [size, colour]\n" + "graph:\n  fields:\n    gizmoRef: {kind: gizmo, label: Gizmo}\n"
                + "formats: config/formats.yaml\nabout: config/about.yaml\n";
        Files.writeString(root.resolve("packs/delta/pack.yaml"), manifest);
        // the registry takes the pack first and its commits (roles, links, search, formats, hints, About...) follow it, in no fixed order under load
        until("the pack", () -> pack("delta") != null && about.sources().stream().anyMatch(s -> s.name().equals("delta"))
                && !search.columnsOf("gizmo").isEmpty() && formats.has("gizmo-fmt"));      // each commit is its own listener: wait for all checked
        assertThat(registry.problems()).isEmpty();
        assertThat(roles.find("gizmo-reader")).isPresent();                                       // roles
        assertThat(roles.find("gizmo-reader").get().kinds()).containsExactly("gizmo");
        assertThat(search.columnsOf("gizmo")).containsExactly("$.size", "$.colour");              // search columns
        assertThat(references.kindOfField("gizmoRef")).contains("gizmo");                         // link graph
        assertThat(formats.has("gizmo-fmt")).isTrue();                                            // formats
        assertThat(about.sources()).extracting(s -> s.name()).contains("delta");                  // About pages

        Files.writeString(root.resolve("packs/delta/pack.yaml"), manifest.replace("[size, colour]", "[colour]").replace("kinds: [gizmo]\n    gizmoRef", "x")
                .replace("roles:\n  gizmo-reader: {kinds: [gizmo]}", "roles:\n  gizmo-reader: {kinds: [gizmo, widget]}"));        // edited
        until("the new columns and role", () -> search.columnsOf("gizmo").equals(List.of("$.colour"))
                && roles.find("gizmo-reader").map(r -> r.kinds().size()).orElse(0) == 2);

        remove("delta");                                                                          // removed
        // as when it came: each commit is its own listener, in no fixed order under load (a slow machine): wait for all checked below
        until("delta to be gone", () -> pack("delta") == null && about.sources().stream().noneMatch(s -> s.name().equals("delta"))
                && roles.find("gizmo-reader").isEmpty() && search.columnsOf("gizmo").isEmpty() && references.kindOfField("gizmoRef").isEmpty()
                && !formats.has("gizmo-fmt"));
        assertThat(roles.find("gizmo-reader")).isEmpty();
        assertThat(search.columnsOf("gizmo")).isEmpty();
        assertThat(references.kindOfField("gizmoRef")).isEmpty();
        assertThat(formats.has("gizmo-fmt")).isFalse();
        assertThat(about.sources()).extracting(s -> s.name()).doesNotContain("delta");
    }

    /**
     * A row rule follows its pack while the server runs (KERNEL_AND_MODULES.md section 19.10): it holds from the moment its role opens the kind, a
     * rule made tighter hides more at once, a rule taken away shows all, and a person is never let in by the role of a pack that has gone.
     */
    @Test
    void aRowRuleArrivesTightensAndGoesWithItsPackWithoutARestart() throws Exception {
        var security = new com.ash.drishtiplatform.framework.server.security.SecurityProperties(true, null, null, java.util.Map.of(), null, null, null, null, null, null, null, null, null);
        var entitlements = new com.ash.drishtiplatform.framework.server.security.Entitlements(security, access, roles);
        var ann = new com.ash.drishtiplatform.api.kernel.security.Principal("ann", List.of("gizmo-reader"));
        var small = com.ash.drishtiplatform.api.DataNode.of(java.util.Map.of("size", 1, "colour", "red"));
        var big = com.ash.drishtiplatform.api.DataNode.of(java.util.Map.of("size", 9, "colour", "red"));
        String manifest = "pack: delta\nversion: 1.0.0\ntitle: Delta\nextends: []\nkinds: [gizmo]\nmnemonics:\n  GZM: {kind: gizmo, label: Gizmo}\n"
                + "roles:\n  gizmo-reader: {kinds: [gizmo]%s}\n";
        Files.createDirectories(root.resolve("packs/delta"));
        Path yaml = root.resolve("packs/delta/pack.yaml");

        Files.writeString(yaml, manifest.formatted(", rows: {gizmo: \"colour = 'red'\"}"));      // the pack comes, with its rule
        until("the role", () -> roles.find("gizmo-reader").isPresent());
        assertThat(entitlements.mayOpen(ann, "gizmo")).as("the rule holds as soon as the role does").isFalse();
        until("the pack to serve", () -> entitlements.mayOpenKind(ann, "gizmo"));
        assertThat(entitlements.limited(ann, "gizmo")).isTrue();
        assertThat(entitlements.mayView(ann, "gizmo", big)).isTrue();

        Files.writeString(yaml, manifest.formatted(", rows: {gizmo: \"colour = 'red' and size = 1\"}"));       // tighter
        until("the tighter rule", () -> !entitlements.mayView(ann, "gizmo", big));
        assertThat(entitlements.mayView(ann, "gizmo", small)).isTrue();
        assertThat(entitlements.mayOpen(ann, "gizmo")).isFalse();

        Files.writeString(yaml, manifest.formatted(""));                                               // taken away
        until("the rule to be gone", () -> entitlements.mayOpen(ann, "gizmo"));
        assertThat(entitlements.mayView(ann, "gizmo", big)).isTrue();

        Files.writeString(yaml, manifest.formatted(", rows: {gizmo: \"colour = 'blue'\"}"));      // a rule for a role that had none
        until("the new rule", () -> entitlements.limited(ann, "gizmo"));
        assertThat(entitlements.mayView(ann, "gizmo", small)).isFalse();

        remove("delta");
        until("delta to be gone", () -> pack("delta") == null && roles.find("gizmo-reader").isEmpty());
        assertThat(entitlements.mayOpenKind(ann, "gizmo")).isFalse();
    }

    @Test
    void settingsThatCannotBeBuiltRefuseTheWholeChangeAndTheLastGoodStaysUntilItIsFixed() throws Exception {
        Files.createDirectories(root.resolve("packs/delta"));
        String good = "pack: delta\nversion: 1.0.0\ntitle: Delta\nextends: []\nkinds: [gizmo]\nmnemonics:\n  GZM: {kind: gizmo, label: Gizmo}\n"
                + "columns:\n  gizmo: [size]\n";
        Files.writeString(root.resolve("packs/delta/pack.yaml"), good);
        until("delta", () -> pack("delta") != null && search.columnsOf("gizmo").equals(List.of("$.size")));
        Files.writeString(root.resolve("packs/delta/pack.yaml"), good.replace("[size]", "[size, colour]") + "graph:\n  badges:\n    gizmo: \"$.size +\"\n");
        until("the change to be refused", () -> registry.problems().containsKey("(all)"));
        assertThat(registry.problems().get("(all)")).contains("nothing was changed");
        assertThat(search.columnsOf("gizmo")).containsExactly("$.size");                         // the columns of the same edit were not swapped either
        assertThat(pack("delta").title()).isEqualTo("Delta");
        Files.writeString(root.resolve("packs/delta/pack.yaml"), good.replace("[size]", "[size, colour]"));        // fixed
        until("the fix", () -> search.columnsOf("gizmo").size() == 2 && !registry.problems().containsKey("(all)"));
    }

    /**
     * Two new packs arrive together, each clashing with a different running pack: both are refused, and each is told its own clash, never
     * the other pair's (a failure of one pair must not appear in the load of an unrelated pack).
     */
    @Test
    void twoNewPacksThatClashWithDifferentRunningPacksAreEachToldTheirOwnClash() throws Exception {
        write("beta", "Beta", List.of(), List.of("wbeta"), "WBE", false, false);
        write("gamma", "Gamma", List.of(), List.of("wgamma"), "WGA", false, false);
        until("beta and gamma to run", () -> pack("beta") != null && pack("gamma") != null);
        Path waiting = root.resolve("waiting");                                                  // made beside the packs, moved in together
        writeIn(waiting, "delta", "Delta", List.of(), List.of("wdelta"), "WBE", false, false);  // beta's mnemonic, another label
        writeIn(waiting, "solo", "Solo", List.of(), List.of("wsolo"), "WGA", false, false);     // gamma's mnemonic, another label
        Files.move(waiting.resolve("delta"), root.resolve("packs/delta"));
        Files.move(waiting.resolve("solo"), root.resolve("packs/solo"));
        until("both refused", () -> registry.problems().containsKey("delta") && registry.problems().containsKey("solo"));
        assertThat(registry.problems().get("delta")).contains("WBE").doesNotContain("WGA");
        assertThat(registry.problems().get("solo")).contains("WGA").doesNotContain("WBE");
        assertThat(names()).contains("alpha", "beta", "gamma").doesNotContain("delta", "solo");
    }

    @Test
    void aRefusedPackIsListedForRetryAndLoadsWhenTheConflictIsRemovedWithoutAnyChangeInItsOwnFolder() throws Exception {
        write("beta", "Beta", List.of(), List.of("widget"), "WGT", false, false);
        write("gamma", "Gamma", List.of(), List.of("widget"), "GAM", false, false);              // clashes with beta over the kind
        until("one loaded and one refused", () -> registry.problems().size() == 1 && names().size() == 2);
        String refused = registry.problems().keySet().iterator().next();
        String loaded = refused.equals("beta") ? "gamma" : "beta";
        until("the refused pack to be listed for retry", () -> reloader.retryStatus().containsKey(refused));
        var st = reloader.retryStatus().get(refused);
        assertThat(st.get("lastError").toString()).contains("widget");
        assertThat((Long) st.get("nextRetryInSeconds")).isGreaterThanOrEqualTo(0L);
        until("it to be tried again on the schedule", () -> ((Integer) reloader.retryStatus().get(refused).get("attempt")) >= 3);
        assertThat(names()).doesNotContain(refused);
        remove(loaded);                                                                          // the conflict goes; the refused folder is untouched
        until("the refused pack to load", () -> pack(refused) != null && pack(loaded) == null);
        until("the problem and its retry to clear", () -> registry.problems().isEmpty() && reloader.retryStatus().isEmpty());
    }

    @Test
    void aPackThatLoadsOnItsRetryStartsItsConnectorsAndSoDoesANewPack() throws Exception {
        write("beta", "Beta", List.of(), List.of("widget"), "WGT", true, false);
        write("gamma", "Gamma", List.of(), List.of("widget"), "GAM", true, false);               // clashes with beta over the kind
        until("one loaded and one refused", () -> registry.problems().size() == 1 && names().size() == 2);
        String refused = registry.problems().keySet().iterator().next();
        String loaded = refused.equals("beta") ? "gamma" : "beta";
        until("the loaded pack's connector to run from its template", () -> sources.applied(loaded + "-feed").isPresent());
        assertThat(sources.applied(refused + "-feed")).as("a refused pack's connector does not run").isEmpty();
        remove(loaded);                                                                          // the refused pack recovers in place, on its retry
        until("the refused pack to load", () -> pack(refused) != null && pack(loaded) == null);
        until("its connector to start with it, no restart and no file", () -> sources.applied(refused + "-feed").isPresent()
                && sources.connectorStatuses().containsKey(refused + "-feed"));
        assertThat(connectors.summary(refused + "-feed").get("state")).isNotEqualTo("NOT_LOADED");
        until("the removed pack's connector to stop", () -> sources.applied(loaded + "-feed").isEmpty());
        assertThat(connectors.files().exists(refused + "-feed")).as("the server writes no connector file").isFalse();
    }

    @Test
    void retryNowTriesAtOnceAndIsAudited() throws Exception {
        write("beta", "Beta", List.of(), List.of("widget"), "WGT", false, false);
        write("gamma", "Gamma", List.of(), List.of("widget"), "GAM", false, false);
        until("one refused", () -> registry.problems().size() == 1 && !reloader.retryStatus().isEmpty());
        int before = (Integer) reloader.retryStatus().values().iterator().next().get("attempt");
        reloader.retryNow("test-admin");
        assertThat((Integer) reloader.retryStatus().values().iterator().next().get("attempt")).isGreaterThan(before);
        assertThat(registry.problems()).hasSize(1);                                              // still a real conflict
    }

    @Test
    void sampleModeHiddenUnloadsSamplesAndTheirConnectorsAndVisibleBringsThemBack() throws Exception {
        write("sam", "Sample", List.of(), List.of("widget"), "SAM", true, true);
        until("the sample pack", () -> pack("sam") != null && pack("sam").sample());
        samples.set("hidden");
        reloader.reconcile("test", "hidden", Set.of());
        assertThat(pack("sam")).isNull();
        assertThat(connectors.suppressed()).contains("sam-feed");
        assertThat(sources.applied("sam-feed")).as("held back with its pack").isEmpty();
        samples.set("visible");
        reloader.reconcile("test", "visible", Set.of());
        assertThat(pack("sam")).isNotNull();
        assertThat(connectors.suppressed()).doesNotContain("sam-feed");
        assertThat(sources.applied("sam-feed")).as("no file names it: the pack's template alone starts it again").isPresent();
    }

    @Test
    void manyCallersAtOnceReloadOneAtATimeAndEndConsistent() throws Exception {
        write("solo", "Solo", List.of(), List.of("widget"), "SOL", false, false);
        until("solo", () -> pack("solo") != null);
        ExecutorService pool = Executors.newFixedThreadPool(12);
        List<Throwable> failures = new CopyOnWriteArrayList<>();
        List<Object> done = new ArrayList<>();
        for (int i = 0; i < 24; i++) {
            final int n = i;
            pool.submit(() -> {
                try {
                    if (n % 4 == 0) {
                        write("solo", "Solo " + n, List.of(), List.of("widget"), "SOL", false, false);
                    }
                    reloader.reconcile("test", "burst " + n, Set.of("solo"));
                    synchronized (done) {
                        done.add(n);
                    }
                } catch (Throwable t) {
                    failures.add(t);
                }
            });
        }
        pool.shutdown();
        assertThat(pool.awaitTermination(60, TimeUnit.SECONDS)).isTrue();
        assertThat(failures).isEmpty();
        assertThat(done).hasSize(24);
        reloader.reconcile("test", "settle", Set.of("solo"));
        String onDisk = Files.readAllLines(root.resolve("packs/solo/pack.yaml")).stream().filter(l -> l.startsWith("title: ")).findFirst().orElseThrow()
                .substring(7);
        assertThat(pack("solo").title()).isEqualTo(onDisk);                                      // the last write is what runs
        assertThat(names().stream().filter("solo"::equals).count()).isEqualTo(1);                // never twice
    }

    @Autowired com.ash.drishtiplatform.framework.server.explain.NumberExplainService explain;
    @Autowired ResolutionFollower follower;

    /** A module's explainer (as banking's VaR one), contributed the way the module host contributes it (Extensions). */
    record ModuleExplainer(String kind) implements com.ash.drishtiplatform.api.kernel.explain.Explainer {
        @Override
        public String title() {
            return "a module's number";
        }

        @Override
        public List<String> measures() {
            return List.of("v");
        }

        @Override
        public com.ash.drishtiplatform.api.kernel.explain.Explanation explain(com.ash.drishtiplatform.api.kernel.security.Principal p,
                com.ash.drishtiplatform.api.kernel.explain.ExplainRequest r) {
            return new com.ash.drishtiplatform.api.kernel.explain.Explanation(kind, "v", "BANK", "V").value(1.0, "USD", "2026-11-06").formula("V = 1");
        }
    }

    @Test
    void theWatchStartsOnceTheModulesHaveLoadedAndFindsNothingChanged() {
        // the server is ready: its modules have loaded (ModuleHostConfiguration#startModules), the first load is no change under way any
        // more, and the watch compares with what the folders hold now, so its first look reloads nothing
        assertThat(com.ash.drishtiplatform.api.extension.Extensions.settled()).isTrue();
        assertThat(reloader.watchState()).isNotEqualTo("OFF");
        assertThat(reloader.fingerprints()).isEqualTo(reloader.seen());
    }

    @Test
    void explainAnswersContinuouslyThroughPackReloadsAndResolutionFollows() throws Exception {
        Runnable withdraw = com.ash.drishtiplatform.api.extension.Extensions.add(com.ash.drishtiplatform.api.kernel.explain.Explainer.class, "banking",
                new ModuleExplainer("reload-kind"));
        java.util.concurrent.atomic.AtomicInteger answers = new java.util.concurrent.atomic.AtomicInteger();
        List<String> failures = new CopyOnWriteArrayList<>();
        java.util.concurrent.atomic.AtomicBoolean stop = new java.util.concurrent.atomic.AtomicBoolean();
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            for (int i = 0; i < 4; i++) {
                pool.submit(() -> {
                    while (!stop.get()) {
                        try {
                            explain.explain(null, new com.ash.drishtiplatform.api.kernel.explain.ExplainRequest("reload-kind", "v", "all", java.util.Map.of("scope", "BANK")));
                            answers.incrementAndGet();
                        } catch (RuntimeException e) {
                            failures.add(e.toString());
                        }
                    }
                });
            }
            for (int n = 0; n < 5; n++) {
                write("alpha", "Alpha " + n, List.of(), List.of("thing"), "ALP", false, false);        // a pack edited: reloaded
                assertThat(reloader.reconcile("test", "explain through a reload", Set.of("alpha")).reloaded()).contains("alpha");
                follower.follow();                                                                     // the resolution rebuilt and followed
            }
            until("a thousand answers", () -> answers.get() >= 1000);
        } finally {
            stop.set(true);
            pool.shutdown();
            pool.awaitTermination(10, TimeUnit.SECONDS);
            withdraw.run();
            write("alpha", "Alpha", List.of(), List.of("thing"), "ALP", false, false);
        }
        assertThat(failures).as("explain answered through every reload").isEmpty();
        until("alpha back as it was", () -> pack("alpha") != null && pack("alpha").title().equals("Alpha"));
    }
}
