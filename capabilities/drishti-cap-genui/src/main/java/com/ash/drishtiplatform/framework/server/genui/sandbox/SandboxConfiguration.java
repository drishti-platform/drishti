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
package com.ash.drishtiplatform.framework.server.genui.sandbox;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.engine.ViewerContext;
import com.ash.drishtiplatform.framework.server.genui.GenUiActions;
import com.ash.drishtiplatform.framework.server.genui.GenUiApps;
import com.ash.drishtiplatform.framework.server.genui.GenUiData;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.framework.server.security.SecurityProperties;
import com.ash.drishtiplatform.framework.server.tables.TablesService;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The code sandbox's beans (L3 contract 1.0), present while {@code drishti.genui.enabled} is true. The service answers the code layer's
 * health ({@link com.ash.drishtiplatform.framework.server.genui.GenUiLayers.SandboxHealth}), so {@code drishti.genui.layers} accepts
 * {@code code} only while it stands. One start-up line and one health row ({@code genui.sandbox}) say why the sandbox is or is not available.
 */
@Configuration
@ConditionalOnProperty(name = "drishti.genui.enabled", havingValue = "true")
public class SandboxConfiguration {

    @Bean
    SandboxSettings sandboxSettings(@Value("${drishti.genui.layers:sutra}") List<String> layers, @Value("${drishti.genui.sandbox.origin:}") String origin,
            @Value("${drishti.genui.sandbox.console.origin:}") String consoleOrigin, @Value("${drishti.genui.sandbox.token.ttl:60}") int tokenTtl,
            @Value("${drishti.genui.sandbox.confirm.ttl:60}") int confirmTtl, @Value("${drishti.genui.sandbox.harness:false}") boolean harness,
            @Value("${drishti.profile:}") String profile, @Value("${drishti.genui.code.browsers:chromium>=156,firefox>=157}") String browsers,
            @Value("${drishti.genui.code.panels-per-page:3}") int panels, @Value("${drishti.genui.code.bundle.max-bytes:262144}") int bundleMax,
            @Value("${drishti.genui.code.limit.nodes:5000}") int nodes, @Value("${drishti.genui.code.limit.start-ms:3000}") int startMs,
            @Value("${drishti.genui.code.limit.height-max:480}") int heightMax, @Value("${drishti.genui.code.bridge.reads-per-minute:120}") int reads,
            @Value("${drishti.genui.code.bridge.requests-per-minute:6}") int requests) {
        return SandboxSettings.of(layers, origin, consoleOrigin, tokenTtl, confirmTtl, harness, "production".equalsIgnoreCase(profile == null ? "" : profile.strip()), browsers,
                panels, bundleMax, nodes, startMs, heightMax, reads, requests);
    }

    /**
     * The frame token's key (addendum A2, Q2): derived from the one secret every node and the console already share ({@code drishti.security.secret}).
     * With the code layer on and sign-in on, a secret shorter than 32 bytes stops the start in words: it is never
     * replaced in silence by a key of this process. Otherwise (the code layer off, or sign-in off, where the code layer is refused anyway) a random
     * key of this process signs nothing that is served.
     */
    @Bean
    FrameToken sandboxFrameToken(SecurityProperties security, @Value("${drishti.genui.layers:sutra}") List<String> layers) {
        return frameToken(security.enabled(), security.secret(), layers);
    }

    static FrameToken frameToken(boolean signIn, String secret, List<String> layers) {
        int bytes = secret == null ? 0 : secret.getBytes(StandardCharsets.UTF_8).length;
        if (signIn && bytes >= 32) {
            return new FrameToken(secret.getBytes(StandardCharsets.UTF_8));
        }
        boolean code = layers != null && layers.stream().anyMatch(l -> l != null && com.ash.drishtiplatform.framework.server.genui.GenUiLayers.CODE.equalsIgnoreCase(l.strip()));
        if (signIn && code) {
            throw new IllegalStateException("drishti.genui.layers names code, but drishti.security.secret is " + bytes + " bytes: the frame token is signed with it"
                    + " on every node, and it must be at least 32 bytes (set a longer secret, or take code out of drishti.genui.layers)");
        }
        return FrameToken.random();
    }

    /** The code bundles, by the hash of their bytes, with each pass of {@code check_code} (identity database). */
    @Bean
    BundleStore sandboxBundleStore(com.zaxxer.hikari.HikariDataSource identityDataSource) {
        return new BundleStore(identityDataSource, System::currentTimeMillis);
    }

    @Bean
    SandboxService sandboxService(SandboxSettings settings, FrameToken tokens, GenUiApps apps, GenUiActions actions, GenUiData tablesOffered, TablesService tables,
            Entitlements entitlements, com.zaxxer.hikari.HikariDataSource identityDataSource, com.ash.drishtiplatform.framework.identity.AccessLog accessLog,
            SecurityProperties security, ObjectProvider<com.ash.drishtiplatform.framework.identity.UserService> users, ObjectProvider<CodeCheck> check,
            com.ash.drishtiplatform.framework.server.genui.GenUiAppCompiler compiler, com.ash.drishtiplatform.framework.server.genui.GenUiVisibility visibility,
            BundleStore bundleStore,
            @Value("${drishti.genui.code.bridge.max-rows:20000}") long maxRows,
            @Value("${drishti.genui.code.bridge.max-staged-rows:100000}") long maxStagedRows,
            ObjectProvider<com.ash.drishtiplatform.framework.server.genui.GenUiReads> reads) {
        SandboxService.Accounts accounts = user -> {
            if (!security.enabled()) {
                return Optional.of(Principal.anonymous(user));
            }
            com.ash.drishtiplatform.framework.identity.UserService u = users.getIfAvailable();
            return u == null ? Optional.empty() : u.find(user).filter(com.ash.drishtiplatform.framework.identity.User::enabled)
                    .map(x -> new Principal(x.username(), List.copyOf(x.roles())));
        };
        SandboxService s = new SandboxService(settings, SandboxFiles.fromClassPath(settings.harness()), tokens, new CodePanels(apps, compiler::declarations, compiler::stamp,
                        new CodePanels.Readers(visibility::rachana, (who, files, page) -> compiler.page(who, files, page) != null)),
                bundleStore, new MountLedger(identityDataSource),
                data(tablesOffered, tables, entitlements, new SandboxReads(16, 30_000L, maxRows, maxStagedRows, System::currentTimeMillis), table -> {
                    var r = reads.getIfAvailable();
                    return r != null && r.publishes(table);
                }), actions, apps,
                check.getIfAvailable(() -> CodeCheck.NONE), accounts, accessLog::record, System::currentTimeMillis);
        LoggerFactory.getLogger(SandboxService.class).info("genui.sandbox: {}", s.healthWords());
        return s;
    }

    /**
     * A code panel's read through the one data service a Core panel uses: the table must be one the caller may use now (module switches,
     * visibility), and is read as the caller (row rules, masks, hidden columns). An entry is read whole by its {@code table}; it may name its
     * rows' {@code key}; any other key is {@code BR-422} ({@link SandboxData#table}). The table is staged once per version of the read and each
     * window is cut from it ({@link SandboxReads}); a table over {@code drishti.genui.code.bridge.max-rows} is {@code BR-413}.
     */
    static SandboxData data(GenUiData offered, TablesService tables, Entitlements entitlements, SandboxReads windows) {
        return data(offered, tables, entitlements, windows, table -> false);
    }

    /**
     * As above; a published read ({@code kernel.audit}, {@code kernel.sessions}, {@code kernel.tokens}: a service-backed table offered to a page
     * through {@code /api/v1/genui/reads}) is never read by a code panel, whoever runs it ({@code BR-403}).
     */
    static SandboxData data(GenUiData offered, TablesService tables, Entitlements entitlements, SandboxReads windows,
            java.util.function.Predicate<String> published) {
        SandboxReads.Source<ViewerContext> source = new SandboxReads.Source<>() {
            @Override
            public String version(ViewerContext v, String table) {
                try {
                    return tables.version(v, table, null);
                } catch (RuntimeException e) {
                    return null;
                }
            }

            @Override
            public SandboxReads.Staged read(ViewerContext v, String table) {
                com.ash.drishtiplatform.framework.tables.read.TableReads.Read r;
                try {
                    r = tables.read(tables.reads(v), v, table, null, null, null);
                } catch (RuntimeException e) {
                    throw new SandboxData.Refused("BR-403", "the table could not be read as you");
                }
                return new SandboxReads.Staged(r.columns(), r.rows());
            }
        };
        return (who, entry, bind, start, size) -> {
            String table = SandboxData.table(entry);
            if (published.test(table)) {
                throw new SandboxData.Refused("BR-403", "a code panel reads no published read (" + table + "): a page reads it through its host");
            }
            if (offered.tables(who).stream().noneMatch(t -> t.name().equals(table))) {
                throw new SandboxData.Refused("BR-403", "the table is not yours");
            }
            return windows.window(source, entitlements.viewer(who), table, start, size);
        };
    }

    /**
     * {@code /actuator/health}'s {@code genuiSandbox}: the row {@code genui.sandbox}, in the same words as {@code status.reason}. Up only while
     * nothing stops the sandbox and the last frame was not refused; otherwise UNKNOWN, which says so on the row and never takes the server down
     * (UNKNOWN ranks below UP in the aggregate).
     */
    @Bean
    HealthIndicator genuiSandboxHealthIndicator(SandboxService sandbox) {
        return () -> health(sandbox.healthy(), sandbox.healthWords());
    }

    static Health health(boolean healthy, String words) {
        return (healthy ? Health.up() : Health.unknown()).withDetail("genui.sandbox", words).build();
    }
}
