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
import com.ash.drishtiplatform.framework.rachana.LiveCompiler;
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
            org.springframework.beans.factory.ObjectProvider<com.ash.drishtiplatform.framework.server.live.mcp.McpFeeds> mcp) {
        Set<String> packs = Set.copyOf(riskPacks.stream().map(String::strip).filter(x -> !x.isEmpty()).toList());
        return new GenUiLiveData(tables, data, entitlements, () -> packs, links, name -> feedOf(mcp.getIfAvailable(), name));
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
        return new GenUiCheck(data, catalogue, visibility, LiveCompiler.current(), attempts);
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
            TablesService tables) {
        return new GenUiBoardView(pipeline, entitlements, codec, tables);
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
        GenUiAskCard card = GenUiAskCard.load(override, GenUiAskCard.checker(GenUiAskCard.tables(), catalogue, LiveCompiler.current()));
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
     * The local-model application (S16-10): present only with GenUI, AI and {@code drishti.genui.local-app.enabled} on; it still answers switched off until the ship
     * rule passes on the numbers of a held-out run for the configured model. The card is the direct profile's ({@code drishti.genui.ask.direct.card}); each page is
     * checked alone by the server's check (the whole-application check joins when the application store wires checkApp).
     */
    @Bean
    @ConditionalOnProperty(name = {"drishti.genui.enabled", "drishti.ai.enabled", "drishti.genui.local-app.enabled"}, havingValue = "true")
    GenUiLocalApp genUiLocalApp(com.ash.drishtiplatform.ai.api.llm.LLMFactory factory, GenUiCatalogue catalogue, GenUiVisibility visibility, GenUiData data, GenUiCheck check,
            GenUiAudit audit, @Value("${drishti.genui.local-app.model:}") String model, @Value("${drishti.genui.local-app.ship-rule:}") String shipRule,
            @Value("${drishti.genui.local-app.recipes:}") String recipes, @Value("${drishti.genui.local-app.repairs:2}") int repairs,
            @Value("${drishti.genui.local-app.pages:12}") int pages, @Value("${drishti.genui.local-app.rounds:24}") int rounds,
            @Value("${drishti.genui.local-app.fragments:5}") int fragments, @Value("${drishti.genui.local-app.shots:2}") int shots,
            @Value("${drishti.genui.local-app.seed:-1}") int seed, @Value("${drishti.genui.local-app.tables:3}") int tables,
            @Value("${drishti.genui.local-app.ship.on-percent:80}") double on, @Value("${drishti.genui.local-app.ship.experimental-percent:60}") double experimental,
            @Value("${drishti.genui.local-app.ship.p50-seconds:10}") double p50, @Value("${drishti.genui.local-app.ship.hosted-gap:10}") double gap,
            @Value("${drishti.genui.local-app.ship.min-tasks:100}") int minTasks, @Value("${drishti.genui.ask.direct.card:}") String directCard) {
        GenUiLocalApp.Settings settings = new GenUiLocalApp.Settings(true, model, repairs, pages, rounds, fragments, shots, seed, tables);
        String modelId;
        try {
            modelId = factory.gateway().registry().chat(model.isBlank() ? null : model.strip()).info().id();
        } catch (RuntimeException e) {
            modelId = "";                                                // no model resolves: the ship rule says so (another model's numbers)
        }
        GenUiShipRule.Verdict verdict = GenUiShipRule.read(shipRule, modelId, new GenUiShipRule.Bars(on, experimental, p50, gap, minTasks));
        GenUiLocalApp app = new GenUiLocalApp(settings, GenUiLocalAppPlan.Recipes.load(recipes), GenUiAskDirect.Card.load(directCard), verdict,
                com.ash.drishtiplatform.framework.rachana.DrishtiRachana.level(), data, GenUiLocalApp.fragments(catalogue, visibility), (who, appDocument, page) -> check.verify(who, page),
                who -> java.util.List.of(), audit, GenUiLocalApp.opener(factory, model), System::nanoTime);
        String off = app.off();
        org.slf4j.LoggerFactory.getLogger(GenUiConfiguration.class).info("GenUI local-model applications: {}", off == null ? "offered (" + verdict.state() + ")" : "switched off: " + off);
        return app;
    }

    /** Removes the boards whose time passed and records each (every node runs it; a board is removed, and recorded, by one). */
    @Bean
    @ConditionalOnProperty(name = "drishti.genui.enabled", havingValue = "true")
    GenUiBoardSweep genUiBoardSweep(GenUiBoards boards, GenUiAudit audit, @Value("${drishti.genui.board-sweep-minutes:10}") int minutes) {
        return new GenUiBoardSweep(boards, audit, minutes);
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
