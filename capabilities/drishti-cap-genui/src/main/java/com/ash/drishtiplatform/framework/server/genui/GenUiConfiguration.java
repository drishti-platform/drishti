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
package com.ash.drishtiplatform.framework.server.genui;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.registry.AccessRegistry;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.framework.server.security.PackAccess;
import com.ash.drishtiplatform.framework.server.data.DataViewService;
import com.ash.drishtiplatform.framework.server.tables.TablesService;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The GenUI endpoint set's beans. The visibility rule is always there (the fragment listings of the UI kit and Sutra library apply it too: a
 * fragment the caller may not see is absent); the catalogue and the controller exist only while {@code drishti.genui.enabled} is true
 * (default false), so off means the routes are absent, not refused.
 */
@Configuration
public class GenUiConfiguration {

    @Bean
    @ConditionalOnProperty(name = "drishti.genui.enabled", havingValue = "true")
    GenUiCatalogue genUiCatalogue(GenUiVisibility visibility) {
        return new GenUiCatalogue(GenUiSource.live(visibility::moduleOfPack));
    }

    @Bean
    @ConditionalOnProperty(name = "drishti.genui.enabled", havingValue = "true")
    GenUiData genUiData(TablesService tables, DataViewService data, Entitlements entitlements,
            @Value("${drishti.genui.risk-packs:}") List<String> riskPacks, com.ash.drishtiplatform.framework.server.links.EntityLinks links,
            org.springframework.beans.factory.ObjectProvider<com.ash.drishtiplatform.framework.server.live.mcp.McpFeeds> mcp,
            org.springframework.beans.factory.ObjectProvider<GenUiReads> reads) {
        Set<String> packs = Set.copyOf(riskPacks.stream().map(String::strip).filter(x -> !x.isEmpty()).toList());
        GenUiData live = new GenUiLiveData(tables, data, entitlements, () -> packs, links, name -> feedOf(mcp.getIfAvailable(), name));
        return who -> {                                             // the lake's tables, then the published reads offered to the person
            GenUiReads r = reads.getIfAvailable();
            if (r == null) {
                return live.tables(who);
            }
            List<GenUiData.Table> out = new java.util.ArrayList<>(live.tables(who));
            out.addAll(r.tables(who));
            return out;
        };
    }

    /** The state of the MCP feed a table is named after (D7), or null when no MCP server file declares one by that name. */
    static GenUiData.Feed feedOf(com.ash.drishtiplatform.framework.server.live.mcp.McpFeeds feeds, String table) {
        String source = com.ash.drishtiplatform.framework.server.live.mcp.McpFeeds.PREFIX + table;
        if (feeds == null || !feeds.declares(source)) {
            return null;
        }
        com.ash.drishtiplatform.framework.server.live.mcp.McpLiveStream.Feed f = feeds.feed(source);
        return new GenUiData.Feed(f.state(), f.since() > 0 ? java.time.Instant.ofEpochMilli((long) (f.since() * 1000)).toString() : null);
    }

    @Bean
    @ConditionalOnProperty(name = "drishti.genui.enabled", havingValue = "true")
    GenUiTables genUiTables(GenUiData data, @Value("${drishti.genui.contract-words:true}") boolean words) {
        return new GenUiTables(data, words);
    }

    @Bean
    @ConditionalOnProperty(name = "drishti.genui.enabled", havingValue = "true")
    GenUiCheck genUiCheck(GenUiData data, GenUiCatalogue catalogue, GenUiVisibility visibility, @Value("${drishti.genui.check-attempts:3}") int attempts) {
        return new GenUiCheck(data, catalogue, visibility, attempts);
    }

    @Bean
    @ConditionalOnProperty(name = "drishti.genui.enabled", havingValue = "true")
    GenUiBoards genUiBoards(com.zaxxer.hikari.HikariDataSource identityDataSource, @Value("${drishti.genui.board-ttl-hours:24}") int ttlHours,
            @Value("${drishti.genui.board-cap:50}") int cap, @Value("${drishti.genui.board-versions:10}") int versions) {
        return new GenUiBoards(identityDataSource, System::currentTimeMillis, ttlHours, cap, versions);
    }

    @Bean
    @ConditionalOnProperty(name = "drishti.genui.enabled", havingValue = "true")
    GenUiBoardView genUiBoardView(com.ash.drishtiplatform.framework.engine.ViewPipeline pipeline, Entitlements entitlements, com.ash.drishtiplatform.framework.common.JsonCodec codec,
            TablesService tables, GenUiVisibility visibility) {
        return new GenUiBoardView(pipeline, entitlements, codec, tables, visibility::rachana);
    }

    @Bean
    @ConditionalOnProperty(name = "drishti.genui.enabled", havingValue = "true")
    GenUiAudit genUiAudit(com.ash.drishtiplatform.framework.identity.AccessLog accessLog) {
        return GenUiAudit.of(accessLog);
    }

    /** The prompt card, read once and held to its checks over the five table shapes it teaches (a site's own card through drishti.genui.ask.card is held to the same). */
    @Bean
    @ConditionalOnProperty(name = {"drishti.genui.enabled", "drishti.ai.enabled"}, havingValue = "true")
    GenUiAskCard genUiAskCard(GenUiCatalogue catalogue, @Value("${drishti.genui.ask.card:}") String override) {
        GenUiAskCard card = GenUiAskCard.load(override, GenUiAskCard.checker(GenUiAskCard.tables(), catalogue));
        if (!card.usable()) {
            org.slf4j.LoggerFactory.getLogger(GenUiConfiguration.class).warn("GenUI Ask is switched off: its prompt card was refused: {}", card.problem());
        }
        return card;
    }

    /** The Ask loop (design D5): on the AI layer, feature genui; present only with both switches on. */
    @Bean
    @ConditionalOnProperty(name = {"drishti.genui.enabled", "drishti.ai.enabled"}, havingValue = "true")
    GenUiAsk genUiAsk(com.ash.drishtiplatform.ai.api.llm.LLMFactory factory, GenUiCatalogue catalogue, GenUiVisibility visibility, GenUiData data, GenUiTables tables, GenUiCheck check,
            GenUiBoards boards, GenUiAudit audit, GenUiAskCard card, @Value("${drishti.genui.ask.rounds:8}") int rounds, @Value("${drishti.genui.ask.checks:3}") int checks,
            @Value("${drishti.genui.ask.model:}") String model, @Value("${drishti.genui.ask.profile:auto}") String profile,
            @Value("${drishti.genui.ask.direct.card:}") String directCard, @Value("${drishti.genui.ask.direct.fragments:5}") int fragments,
            @Value("${drishti.genui.ask.direct.shots:3}") int shots, @Value("${drishti.genui.ask.direct.seed:-1}") int seed) {
        GenUiAsk.Settings settings = new GenUiAsk.Settings(rounds, checks, model, profile, fragments, shots, seed);
        GenUiAskDirect.Card direct = GenUiAskDirect.Card.load(directCard);
        if (!"tools".equals(settings.profile()) && !directCard.isBlank() && !direct.usable()) {
            org.slf4j.LoggerFactory.getLogger(GenUiConfiguration.class).warn("GenUI Ask's direct profile is switched off: {}", direct.problem());
        }
        return new GenUiAsk(factory, catalogue, visibility, data, tables, check, boards, audit, card, direct, settings);
    }

    /**
     * The local-model application: present only with GenUI, AI and {@code drishti.genui.local-app.enabled} on; it still answers switched off until the ship
     * rule passes on the numbers of a held-out run for the configured model. The card is the direct profile's ({@code drishti.genui.ask.direct.card}); each page is
     * checked alone by the server's check, the plan offers the caller's actions from the installed modules' contracts, and the whole draft (application
     * document and pages) is compiled by the server's compiler with those contracts: only a draft that compiles is answered {@code built}.
     */
    @Bean
    @ConditionalOnProperty(name = {"drishti.genui.enabled", "drishti.ai.enabled", "drishti.genui.local-app.enabled"}, havingValue = "true")
    GenUiLocalApp genUiLocalApp(com.ash.drishtiplatform.ai.api.llm.LLMFactory factory, GenUiCatalogue catalogue, GenUiVisibility visibility, GenUiData data, GenUiCheck check,
            GenUiAudit audit, GenUiActions actions, GenUiAppCompiler compiler,
            @Value("${drishti.genui.local-app.deadline-seconds:300}") int deadlineSeconds, @Value("${drishti.genui.local-app.concurrent:2}") int concurrent, @Value("${drishti.genui.local-app.model:}") String model, @Value("${drishti.genui.local-app.ship-rule:}") String shipRule,
            @Value("${drishti.genui.local-app.recipes:}") String recipes, @Value("${drishti.genui.local-app.repairs:2}") int repairs,
            @Value("${drishti.genui.local-app.pages:12}") int pages, @Value("${drishti.genui.local-app.rounds:24}") int rounds,
            @Value("${drishti.genui.local-app.fragments:5}") int fragments, @Value("${drishti.genui.local-app.shots:2}") int shots,
            @Value("${drishti.genui.local-app.seed:-1}") int seed, @Value("${drishti.genui.local-app.tables:3}") int tables,
            @Value("${drishti.genui.local-app.ship.on-percent:80}") double on, @Value("${drishti.genui.local-app.ship.experimental-percent:60}") double experimental,
            @Value("${drishti.genui.local-app.ship.p50-seconds:10}") double p50, @Value("${drishti.genui.local-app.ship.hosted-gap:10}") double gap,
            @Value("${drishti.genui.local-app.ship.min-tasks:100}") int minTasks, @Value("${drishti.genui.ask.direct.card:}") String directCard) {
        GenUiLocalApp.Settings settings = new GenUiLocalApp.Settings(true, model, repairs, pages, rounds, fragments, shots, seed, tables, deadlineSeconds, concurrent);
        String modelId;
        try {
            modelId = factory.gateway().registry().chat(model.isBlank() ? null : model.strip()).info().id();
        } catch (RuntimeException e) {
            modelId = "";                                                // no model resolves: the ship rule says so (another model's numbers)
        }
        GenUiShipRule.Verdict verdict = GenUiShipRule.read(shipRule, modelId, new GenUiShipRule.Bars(on, experimental, p50, gap, minTasks));
        GenUiLocalApp app = new GenUiLocalApp(settings, GenUiLocalAppPlan.Recipes.load(recipes), GenUiAskDirect.Card.load(directCard), verdict,
                com.ash.drishtiplatform.framework.rachana.DrishtiRachana.level(), data, GenUiLocalApp.fragments(catalogue, visibility), (who, appDocument, page) -> check.verify(who, page),
                who -> new java.util.ArrayList<>(actions.pins(who).keySet()), audit, GenUiLocalApp.opener(factory, model), System::nanoTime,
                (who, files) -> compiler.check(who, files).stream().map(p -> p.code() + " " + p.file() + ": " + p.message()).toList());
        String off = app.off();
        org.slf4j.LoggerFactory.getLogger(GenUiConfiguration.class).info("GenUI local-model applications: {}", off == null ? "offered (" + verdict.state() + ")" : "switched off: " + off);
        return app;
    }

    /**
     * The action registry (GenUI design, action contracts): the actions every installed module's manifest declares, read from the registry on
     * each call (a module switched on or off changes the list at once), mapped onto the write-back front door.
     */
    @Bean
    @ConditionalOnProperty(name = "drishti.genui.enabled", havingValue = "true")
    GenUiActions genUiActions(AccessRegistry registry, GenUiVisibility visibility, Entitlements entitlements,
            com.ash.drishtiplatform.framework.server.edit.EditService edits, com.ash.drishtiplatform.framework.server.edit.EditableFields fields,
            GenUiAudit audit, com.ash.drishtiplatform.framework.engine.time.BusinessDates dates,
            org.springframework.beans.factory.ObjectProvider<GenUiDeclarations> kernel, org.springframework.beans.factory.ObjectProvider<GenUiServiceActions> services) {
        java.util.function.Supplier<List<GenUiActions.Declared>> declared = () -> {
            List<GenUiActions.Declared> out = new java.util.ArrayList<>();
            kernel.orderedStream().forEach(k -> k.actions().forEach(a -> out.add(new GenUiActions.Declared(k.module(), a))));   // the kernel's own first
            for (com.ash.drishtiplatform.framework.registry.ModuleState m : registry.modules()) {
                registry.manifest(m.id()).ifPresent(mf -> mf.actions().forEach(a -> out.add(new GenUiActions.Declared(m.id(), a))));
            }
            return out;
        };
        GenUiActions actions = actions(declared, visibility::moduleOpen, entitlements, edits, fields, audit, dates::current);
        services.ifAvailable(actions::services);
        return actions;
    }

    /**
     * The actions over {@code declared}: the one wiring of their rights (edit power, the kind, the form's roles, masks, the module) and of the
     * write-back front door every action goes through, as the person.
     */
    public static GenUiActions actions(java.util.function.Supplier<List<GenUiActions.Declared>> declared,
            java.util.function.BiPredicate<Principal, String> moduleOpen, Entitlements entitlements, com.ash.drishtiplatform.framework.server.edit.EditService edits,
            com.ash.drishtiplatform.framework.server.edit.EditableFields fields, GenUiAudit audit, java.util.function.Supplier<java.time.LocalDate> today) {
        GenUiActions.Rights rights = new GenUiActions.Rights() {
            @Override
            public boolean editingOn() {
                return edits.settings().enabled();
            }

            @Override
            public boolean mayEdit(Principal p) {
                return entitlements.mayEdit(p);
            }

            @Override
            public boolean mayOpenKind(Principal p, String kind) {
                return entitlements.mayOpenKind(p, kind);
            }

            @Override
            public List<String> formRoles(Principal p) {
                return entitlements.formRoles(p);
            }

            @Override
            public boolean masked(Principal p, String field) {
                return entitlements.masked(p, field);
            }

            @Override
            public boolean moduleOpen(Principal p, String module) {
                return moduleOpen.test(p, module);
            }
        };
        GenUiActions.FrontDoor door = new GenUiActions.FrontDoor() {
            @Override
            public java.util.Map<String, com.ash.drishtiplatform.framework.server.edit.EditableFields.Rule> form(String sutra, String panel) {
                return fields.ofForm(sutra, panel);
            }

            @Override
            public List<com.ash.drishtiplatform.framework.server.edit.Change> check(Principal p, com.fasterxml.jackson.databind.JsonNode body) {
                return edits.changes(p, body);
            }

            @Override
            public List<java.util.Map<String, Object>> submit(Principal p, com.fasterxml.jackson.databind.JsonNode body) {
                return edits.submit(p, body);
            }
        };
        return new GenUiActions(declared, rights, door, audit, today);
    }

    /**
     * The layers this site offers ({@code drishti.genui.layers}, default {@code sutra}); the code layer also needs its sandbox site
     * ({@code drishti.genui.sandbox.origin}), the console's origins ({@code drishti.genui.sandbox.console.origin}) and a sandbox service whose
     * status is ok (the frame service's {@code status}), asked at every judgement, and sign-in ({@code drishti.security.enabled}).
     */
    @Bean
    @ConditionalOnProperty(name = "drishti.genui.enabled", havingValue = "true")
    GenUiLayers genUiLayers(@Value("${drishti.genui.layers:sutra}") List<String> layers, @Value("${drishti.genui.sandbox.origin:}") String origin,
            @Value("${drishti.genui.sandbox.console.origin:}") String consoleOrigin, org.springframework.beans.factory.ObjectProvider<GenUiLayers.SandboxHealth> health,
            com.ash.drishtiplatform.framework.server.security.SecurityProperties security) {
        String site = origin == null ? "" : origin.strip();
        String console = consoleOrigin == null ? "" : consoleOrigin.strip();
        return new GenUiLayers(layers, () -> {
            if (site.isEmpty()) {
                return GenUiLayers.Sandbox.none();
            }
            if (console.isEmpty()) {
                return new GenUiLayers.Sandbox(false, "drishti.genui.sandbox.console.origin is not set (the console's public origins are required with the sandbox site)");
            }
            GenUiLayers.SandboxHealth h = health.getIfAvailable();
            return h == null ? new GenUiLayers.Sandbox(false, "the sandbox site " + site + " is set, but no sandbox service on this server answers for it") : h.now(site);
        }, security::enabled);
    }

    /**
     * The one source of the Elements kinds this server offers: the compiler and the tools' card read it, so they never
     * disagree. A manifest that cannot be read or cannot stand stops the start.
     */
    @Bean
    @ConditionalOnProperty(name = "drishti.genui.enabled", havingValue = "true")
    GenUiElementsSource genUiElementsSource(@Value("${drishti.genui.elements.manifest:}") String manifest,
            @Value("${drishti.genui.elements.offered:}") List<String> offered) {
        GenUiElementsSource s = GenUiElementsSource.read(manifest, offered);
        org.slf4j.LoggerFactory.getLogger(GenUiElementsSource.class).info("genui.elements: {}",
                s.manifest() == null ? "no manifest (element panels do not compile)" : s.offered().size() + " kinds offered from Elements " + s.elementsVersion());
        return s;
    }

    /** Rachana's compile of applications: propose and approve of the elements and code layers hold the language's rules. */
    @Bean
    @ConditionalOnProperty(name = "drishti.genui.enabled", havingValue = "true")
    GenUiAppCompiler genUiAppCompiler(GenUiActions actions, GenUiElementsSource elements, GenUiVisibility visibility) {
        return GenUiAppCompiler.drishti(actions::rachanaContracts, elements, visibility);
    }

    /** The check of an application folder as a person: the folder, the layers, the person's tables and actions, the lock. */
    @Bean
    @ConditionalOnProperty(name = "drishti.genui.enabled", havingValue = "true")
    GenUiAppCheck genUiAppCheck(GenUiData data, GenUiActions actions, GenUiLayers layers, GenUiElementsSource elements, GenUiVisibility visibility,
            org.springframework.beans.factory.ObjectProvider<GenUiAppCheck.Language> language,
            org.springframework.beans.factory.ObjectProvider<GenUiAppCompiler> compiler,
            org.springframework.beans.factory.ObjectProvider<com.ash.drishtiplatform.framework.server.genui.sandbox.CodeCheck> codeCheck,
            org.springframework.beans.factory.ObjectProvider<com.ash.drishtiplatform.framework.server.genui.sandbox.BundleStore> bundles,
            @Value("${drishti.genui.apps.max-pages:12}") int pages, @Value("${drishti.genui.apps.max-panels:60}") int panels,
            @Value("${drishti.genui.apps.max-files:64}") int files, @Value("${drishti.genui.code.panels-per-page:3}") int codePanels) {
        java.util.function.Supplier<java.util.Map<String, String>> kinds = GenUiConfiguration::hostKindPins;
        return new GenUiAppCheck(who -> GenUiAppCheck.names(data.tables(who)), actions::pins, kinds, layers, language.getIfAvailable(() -> GenUiAppCheck.Language.NONE),
                new GenUiAppFolder.Limits(Math.max(1, pages), Math.max(1, panels), Math.max(2, files), GenUiCheck.MAX_BYTES, Math.min(3, Math.max(1, codePanels))),
                elements).kindSeen(visibility::usesHostKind).secrets(actions::secretInputs).ladder(ladder((f, page) -> {
                    GenUiAppCompiler c = compiler.getIfAvailable();
                    return c == null ? null : c.declarations(f, page);
                }, codeCheck::getIfAvailable, bundles::getIfAvailable));
    }

    /**
     * RGK-212 from check_code's report (the report's {@code ladder}): the panel's stored declaration from the compile,
     * its stored bundle, and the ladder of a passing check of the two. Looked up at each call, so a checker or a store installed later counts.
     */
    static GenUiAppCheck.Ladder ladder(
            java.util.function.BiFunction<java.util.Map<String, String>, String, java.util.Map<String, java.util.Map<String, Object>>> declarations,
            java.util.function.Supplier<com.ash.drishtiplatform.framework.server.genui.sandbox.CodeCheck> codeCheck,
            java.util.function.Supplier<com.ash.drishtiplatform.framework.server.genui.sandbox.BundleStore> bundles) {
        return (files, pageFile, panel, bundle) -> {
            com.ash.drishtiplatform.framework.server.genui.sandbox.CodeCheck cc = codeCheck.get();
            com.ash.drishtiplatform.framework.server.genui.sandbox.BundleStore store = bundles.get();
            if (cc == null || store == null) {
                return null;
            }
            java.util.Map<String, java.util.Map<String, Object>> stored = declarations.apply(files, pageFile);
            java.util.Map<String, Object> decl = stored == null ? null : stored.get(panel);
            if (decl == null || !bundle.equals(decl.get("bundle"))) {
                return null;
            }
            return store.get(bundle).map(s -> {
                com.ash.drishtiplatform.framework.server.genui.sandbox.CodeCheck.Result r = cc.check(s.text(), decl);
                return r.ok() && bundle.equals(r.hash()) ? r.ladder() : null;
            }).orElse(null);
        };
    }

    /** The application store: versions by content hash, the lifecycle with four eyes, in the identity database. */
    @Bean
    @ConditionalOnProperty(name = "drishti.genui.enabled", havingValue = "true")
    GenUiApps genUiApps(com.zaxxer.hikari.HikariDataSource identityDataSource, Entitlements entitlements, GenUiAppCheck check,
            com.ash.drishtiplatform.framework.server.security.SecurityProperties security) {
        GenUiApps.Rights rights = new GenUiApps.Rights() {
            @Override
            public boolean signInOn() {
                return security.enabled();
            }

            @Override
            public boolean mayAuthor(Principal p) {
                return entitlements.mayAuthor(p);
            }

            @Override
            public boolean mayApprove(Principal p) {
                return entitlements.mayApprove(p);
            }

            @Override
            public boolean holds(Principal p, String permission) {
                return entitlements.holds(p, permission);
            }
        };
        return new GenUiApps(identityDataSource, System::currentTimeMillis, rights, check);
    }

    /** The hashes of the host kinds this server knows, as an application's lock pins them (one place for the check and the promoted). */
    static java.util.Map<String, String> hostKindPins() {
        java.util.Map<String, String> out = new java.util.TreeMap<>();
        com.ash.drishtiplatform.framework.rachana.DrishtiRachana.hostKinds().forEach(k -> out.put(k.kind(), GenUiAppFolder.sha256(k.toString())));
        return out;
    }

    @Bean
    @ConditionalOnProperty(name = "drishti.genui.enabled", havingValue = "true")
    com.ash.drishtiplatform.framework.server.genui.promote.GenUiPromoted.Installed genUiPromotedInstalled(AccessRegistry registry,
            org.springframework.core.env.Environment env) {
        java.nio.file.Path kernelApps = kernelAppsDir(env.getProperty(KERNEL_APPS_DIR));
        return new com.ash.drishtiplatform.framework.server.genui.promote.GenUiPromoted.Installed() {
            @Override
            public List<com.ash.drishtiplatform.framework.server.genui.promote.GenUiPromoted.Shipped> modules() {
                List<com.ash.drishtiplatform.framework.server.genui.promote.GenUiPromoted.Shipped> out = new java.util.ArrayList<>();
                List<String> core = kernelAppNames(kernelApps);
                if (!core.isEmpty()) {
                    out.add(new com.ash.drishtiplatform.framework.server.genui.promote.GenUiPromoted.Shipped(
                            com.ash.drishtiplatform.framework.registry.ModuleManifest.CORE, kernelApps, core));
                }
                com.ash.drishtiplatform.framework.common.resolution.ModuleHomes homes =
                        com.ash.drishtiplatform.framework.common.resolution.ModuleHomes.current().orElse(com.ash.drishtiplatform.framework.common.resolution.ModuleHomes.none());
                for (com.ash.drishtiplatform.framework.registry.ModuleState m : registry.modules()) {
                    if (!registry.moduleOn(m.id())) {
                        continue;
                    }
                    List<String> names = registry.manifest(m.id()).map(com.ash.drishtiplatform.framework.registry.ModuleManifest::apps).orElse(List.of());
                    java.util.Optional<java.nio.file.Path> dir = homes.dir(m.id());
                    if (!names.isEmpty() && dir.isPresent()) {
                        out.add(new com.ash.drishtiplatform.framework.server.genui.promote.GenUiPromoted.Shipped(m.id(), dir.get(), names));
                    }
                }
                return out;
            }

            @Override
            public long version() {
                return 31L * com.ash.drishtiplatform.framework.common.resolution.ModuleHomes.version() + modules().hashCode();
            }
        };
    }

    /** The setting that names the folder of the core's own applications (one sub-folder each); a relative value is anchored under drishti.home at the start. */
    public static final String KERNEL_APPS_DIR = "drishti.genui.kernel-apps.dir";

    /** The core's applications folder: the setting's value when it is an absolute folder (the start anchors a relative one), else none. */
    static java.nio.file.Path kernelAppsDir(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        java.nio.file.Path p = java.nio.file.Path.of(value.strip());
        return p.isAbsolute() ? p.normalize() : null;                 // never the folder the process happens to start in
    }

    /** The names of the core's applications: the sub-folders of the folder whose names are application names, sorted; none without the folder. */
    static List<String> kernelAppNames(java.nio.file.Path dir) {
        if (dir == null || !java.nio.file.Files.isDirectory(dir, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            return List.of();
        }
        try (java.util.stream.Stream<java.nio.file.Path> s = java.nio.file.Files.list(dir)) {
            return s.filter(p -> java.nio.file.Files.isDirectory(p, java.nio.file.LinkOption.NOFOLLOW_LINKS))
                    .map(p -> p.getFileName().toString()).filter(n -> GenUiAppFolder.NAME.matcher(n).matches()).sorted().toList();
        } catch (java.io.IOException e) {
            return List.of();
        }
    }

    /**
     * The promoted applications of the installed modules ({@code apps:} of each module that is on, the folders {@code apps/<name>/} in the folder
     * the module boot gave it) and of the core (the sub-folders of {@value #KERNEL_APPS_DIR}), judged against the installed actions, kinds and layers at each call.
     */
    @Bean
    @ConditionalOnProperty(name = "drishti.genui.enabled", havingValue = "true")
    com.ash.drishtiplatform.framework.server.genui.promote.GenUiPromoted genUiPromoted(com.ash.drishtiplatform.framework.server.genui.promote.GenUiPromoted.Installed installed,
            GenUiActions actions, GenUiLayers layers, GenUiAppCheck check, GenUiVisibility visibility, Entitlements entitlements, GenUiAppCompiler compiler,
            org.springframework.beans.factory.ObjectProvider<com.ash.drishtiplatform.framework.server.genui.sandbox.CodeCheck> codeCheck) {
        com.ash.drishtiplatform.framework.server.genui.promote.GenUiPromoted.BundleVerdict verdict = (files, pageFile, panel, bundle, script) -> {
            com.ash.drishtiplatform.framework.server.genui.sandbox.CodeCheck cc = codeCheck.getIfAvailable();
            if (cc == null) {
                return com.ash.drishtiplatform.framework.server.genui.promote.GenUiPromoted.BundleVerdict.NONE.why(files, pageFile, panel, bundle, script);
            }
            java.util.Map<String, java.util.Map<String, Object>> stored = compiler.declarations(files, pageFile);
            java.util.Map<String, Object> decl = stored == null ? null : stored.get(panel);
            if (decl == null || !bundle.equals(decl.get("bundle"))) {
                return "the page does not compile here, or its stored form names another bundle";
            }
            com.ash.drishtiplatform.framework.server.genui.sandbox.CodeCheck.Result r = cc.check(script, decl);
            return r.ok() && bundle.equals(r.hash()) ? null
                    : "check_code refuses it (" + String.join(",", r.problems().stream().map(com.ash.drishtiplatform.framework.server.genui.sandbox.CodeCheck.Problem::code).distinct().toList()) + ")";
        };
        return new com.ash.drishtiplatform.framework.server.genui.promote.GenUiPromoted(installed, actions::installedPins, GenUiConfiguration::hostKindPins,
                layers, check.limits(), new com.ash.drishtiplatform.framework.server.genui.promote.GenUiPromoted.Access() {
                    @Override
                    public boolean moduleOpen(Principal who, String module) {
                        return GenUiServiceConfiguration.moduleOpen(visibility).test(who, module);   // the core's applications: open to whoever holds their requires
                    }

                    @Override
                    public boolean holds(Principal who, String permission) {
                        return entitlements.holds(who, permission);
                    }
                }, verdict);
    }

    /** Promotion requests and the export of an approved version as a module's folder; the sandbox's bundle store when this server has one. */
    @Bean
    @ConditionalOnProperty(name = "drishti.genui.enabled", havingValue = "true")
    com.ash.drishtiplatform.framework.server.genui.promote.GenUiPromotion genUiPromotion(GenUiApps apps, com.zaxxer.hikari.HikariDataSource identityDataSource,
            org.springframework.beans.factory.ObjectProvider<com.ash.drishtiplatform.framework.server.genui.promote.GenUiPromotion.Bundles> bundles) {
        return new com.ash.drishtiplatform.framework.server.genui.promote.GenUiPromotion(apps, identityDataSource, System::currentTimeMillis,
                bundles.getIfAvailable(() -> com.ash.drishtiplatform.framework.server.genui.promote.GenUiPromotion.Bundles.NONE));
    }

    /**
     * Driven sessions ({@code genui:drive}): synthetic rows from the data contracts' samples of the table's kind (its pack's
     * {@code contracts/<kind>.contract.yaml}), never from a lake; writes as dry runs of the checks only.
     */
    @Bean
    @ConditionalOnProperty(name = "drishti.genui.enabled", havingValue = "true")
    com.ash.drishtiplatform.framework.server.genui.drive.GenUiDrive genUiDrive(GenUiApps apps, com.ash.drishtiplatform.framework.server.genui.promote.GenUiPromoted promoted,
            GenUiData data, GenUiActions actions, GenUiAudit audit, TablesService tables, Entitlements entitlements,
            com.ash.drishtiplatform.framework.packs.PackRegistry packs) {
        com.ash.drishtiplatform.framework.server.genui.drive.GenUiSynthetic.Samples samples = (who, table) -> {
            for (TablesService.Visible v : tables.visibleTables(entitlements.viewer(who))) {
                if (!v.def().name().equals(table)) {
                    continue;
                }
                for (com.ash.drishtiplatform.framework.packs.Pack p : packs.packs()) {
                    if (p.kinds().contains(v.kind())) {
                        List<com.ash.drishtiplatform.framework.server.genui.drive.GenUiContractSamples.Column> cols = v.def().columns().values().stream()
                                .map(c -> new com.ash.drishtiplatform.framework.server.genui.drive.GenUiContractSamples.Column(c.name(), c.path())).toList();
                        return com.ash.drishtiplatform.framework.server.genui.drive.GenUiContractSamples.of(cols, DataViewService.contract(p.dir(), v.kind()));
                    }
                }
                return java.util.Map.of();
            }
            return java.util.Map.of();
        };
        return new com.ash.drishtiplatform.framework.server.genui.drive.GenUiDrive(apps, promoted, data, samples, actions, audit);
    }

    /** Removes the boards whose time passed and records each (every node runs it; a board is removed, and recorded, by one). */
    @Bean
    @ConditionalOnProperty(name = "drishti.genui.enabled", havingValue = "true")
    GenUiBoardSweep genUiBoardSweep(GenUiBoards boards, GenUiAudit audit, @Value("${drishti.genui.board-sweep-minutes:10}") int minutes,
            org.springframework.beans.factory.ObjectProvider<com.ash.drishtiplatform.framework.jobs.JobService> jobs) {
        return new GenUiBoardSweep(boards, audit, minutes, jobs.getIfAvailable());
    }

    @Bean
    GenUiVisibility genUiVisibility(AccessRegistry registry, PackAccess packs, Entitlements entitlements,
            org.springframework.beans.factory.ObjectProvider<com.ash.drishtiplatform.api.kernel.module.ActiveModules> activation,
            com.ash.drishtiplatform.framework.rachana.LibraryProperties libraryProps) {
        return new GenUiVisibility(new GenUiVisibility.Access() {
            @Override
            public java.util.List<String> modulesOfLibrary(String library) {
                return registry.modulesOfLibrary(library);
            }

            /** A framework library, or one no module names (a site folder's: platform and site vocabulary is everyone's). */
            @Override
            public boolean libraryEveryones(String library) {
                return libraryProps.bundledNames().contains(library) || registry.modulesOfLibrary(library).isEmpty();
            }

            @Override
            public boolean moduleOn(String module) {
                return registry.moduleOn(module);
            }

            @Override
            public boolean moduleAllowed(Principal who, String module) {
                return registry.moduleAllowed(entitlements.subject(who), module);
            }

            @Override
            public boolean moduleActive(Principal who, String module) {
                com.ash.drishtiplatform.api.kernel.module.ActiveModules act = activation == null ? null : activation.getIfAvailable();
                return act == null || act.active(who).contains(module);
            }

            @Override
            public String moduleOfPack(String pack) {
                return registry.moduleOfPack(pack).orElse(null);
            }

            @Override
            public boolean packVisible(Principal who, String pack) {
                if (!packs.isEnabled(pack) || packs.hidden(pack) || !packs.effective(who.user()).contains(pack)) {
                    return false;
                }
                var owned = packs.ownedKinds().stream().filter(k -> pack.equals(packs.ownerOf(k))).toList();
                return owned.isEmpty() || owned.stream().anyMatch(k -> entitlements.mayOpenKind(who, k));
            }
        });
    }
}
