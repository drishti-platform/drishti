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
package com.ash.drishtiplatform.framework.server.switches;

import com.ash.drishtiplatform.framework.common.resolution.SwitchSnapshot;
import com.ash.drishtiplatform.framework.identity.IdentityProperties;
import com.ash.drishtiplatform.framework.identity.SwitchLedgerReader;
import com.ash.drishtiplatform.framework.server.net.NodeKey;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.CommandLinePropertySource;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.Environment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.StandardEnvironment;

/**
 * Reads the switch ledger before the server's context exists (i9b lane C, start order step 2): the module set is decided while the
 * environment is prepared, one phase before any DataSource, and the engine switches are read by beans in an order nothing controls. So
 * the ledger is read here once, with plain JDBC ({@link SwitchLedgerReader}), on the identity database the pool will use (bound from the
 * environment the same way), and published as the property source {@value #SOURCE}:
 * <ul>
 * <li>it holds {@code drishti.engines.<id>.enabled} for this node's entries, else the entries for every node, so every reader of an
 * engine's switch sees the ledger with no change;</li>
 * <li>it holds the settings Admin overrode (rows of {@code drishti_override}, scope {@code setting}, areas server and engines): the
 * file's value replaced in memory, nothing written;</li>
 * <li>it holds {@code drishti.sources.connectors.<name>.enabled} for the connectors the ledger switches, but only for a connector some
 * file or pack defines (its {@code plugin} is set below), so an entry of a connector since removed defines nothing;</li>
 * <li>it sits below the command line, the system properties and the environment variables (a launch setting overrides the ledger,
 * decision O2) and above the configuration files and the engine files;</li>
 * <li>it carries the whole {@link SwitchSnapshot} ({@link SwitchSnapshot.Carrier}): the module registry reads its module entries
 * ({@code com.ash.drishtiplatform.framework.packs.Modules#switchSnapshot}) until the server's switch ledger takes over, live.</li>
 * </ul>
 * A node never asks its peers at start (decision O1): a node that was down during a change starts on its own ledger and reports
 * "pending restart" once gossip brings the change. A database that cannot be read stops the start, in words (decision O3); it never
 * falls back to the switch files.
 */
public final class SwitchLedgerBoot implements EnvironmentPostProcessor, Ordered {

    /** After the launch roots (+11), the edition (+12) and the module settings (+13); before every processor of the lowest order. */
    public static final int ORDER = Ordered.HIGHEST_PRECEDENCE + 14;
    public static final String SOURCE = SwitchSnapshot.PROPERTY_SOURCE;

    /** The property source that carries the snapshot it was made from. */
    static final class LedgerSource extends MapPropertySource implements SwitchSnapshot.Carrier {
        private static final String CONNECTORS = "drishti.sources.connectors.";
        private static final String ENABLED = ".enabled";
        private final SwitchSnapshot snapshot;
        private final Map<String, Object> connectors;
        private final MutablePropertySources sources;

        LedgerSource(SwitchSnapshot snapshot) {
            this(snapshot, null);
        }

        LedgerSource(SwitchSnapshot snapshot, MutablePropertySources sources) {
            super(SOURCE, withSettings(snapshot));
            this.snapshot = snapshot;
            this.sources = sources;
            Map<String, Object> c = new TreeMap<>();
            snapshot.entries().stream().filter(e -> SwitchSnapshot.CONNECTOR.equals(e.scope()) && SwitchSnapshot.EVERYONE.equals(e.grantee()) && !e.reset())
                    .forEach(e -> c.put(CONNECTORS + e.name() + ENABLED, e.on().toString()));
            this.connectors = Map.copyOf(c);
        }

        /** The settings Admin overrode (area server, engines), then the engine switches: a switch of the ledger wins over a setting row. */
        private static Map<String, Object> withSettings(SwitchSnapshot snapshot) {
            Map<String, Object> m = new TreeMap<>(snapshot.settingOverrides("server", "engines"));
            m.putAll(snapshot.engineSettings());
            return Map.copyOf(m);
        }

        @Override
        public SwitchSnapshot switchSnapshot() {
            return snapshot;
        }

        /**
         * A connector's key counts only while some other source defines that connector (names its plugin). The sources are asked one by
         * one, never Spring's view over all of them ({@code configurationProperties}), which would ask this source again.
         */
        private boolean defined(String key) {
            if (sources == null || !connectors.containsKey(key)) {
                return false;
            }
            String plugin = key.substring(0, key.length() - ENABLED.length()) + ".plugin";
            for (PropertySource<?> ps : sources) {
                if (ps != this && !"configurationProperties".equals(ps.getName()) && ps.containsProperty(plugin)) {
                    return true;
                }
            }
            return false;
        }

        @Override
        public Object getProperty(String name) {
            Object v = super.getProperty(name);
            return v != null ? v : defined(name) ? connectors.get(name) : null;
        }

        @Override
        public boolean containsProperty(String name) {
            return super.containsProperty(name) || defined(name);
        }

        @Override
        public String[] getPropertyNames() {
            List<String> names = new ArrayList<>(List.of(super.getPropertyNames()));
            connectors.keySet().stream().filter(this::defined).forEach(names::add);
            return names.toArray(String[]::new);
        }
    }

    @Override
    public int getOrder() {
        return ORDER;
    }

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment env, SpringApplication app) {
        IdentityProperties db = Binder.get(env).bindOrCreate("drishti.identity", IdentityProperties.class);
        String node = NodeKey.of(env);
        SwitchSnapshot snapshot;
        try {
            snapshot = SwitchLedgerReader.read(db, node);
        } catch (SwitchLedgerReader.Unreadable e) {
            throw new IllegalStateException(com.ash.drishtiplatform.framework.common.Branding.name("the server") + " does not start: " + e.getMessage(), e);
        }
        install(env.getPropertySources(), new LedgerSource(snapshot, env.getPropertySources()));
    }

    /** Puts the source below the launch settings and above the files; an in-place restart replaces the one before. */
    static void install(MutablePropertySources sources, LedgerSource source) {
        if (sources.contains(SOURCE)) {
            sources.replace(SOURCE, source);
            return;
        }
        for (String above : new String[] {StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME,
                StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME}) {
            if (sources.contains(above)) {
                sources.addAfter(above, source);
                return;
            }
        }
        if (sources.contains(CommandLinePropertySource.COMMAND_LINE_PROPERTY_SOURCE_NAME)) {
            sources.addAfter(CommandLinePropertySource.COMMAND_LINE_PROPERTY_SOURCE_NAME, source);
        } else {
            sources.addFirst(source);
        }
    }

    /** The snapshot read at start, or {@link SwitchSnapshot#EMPTY} when the ledger was not read (a tool, a test with no server). */
    public static SwitchSnapshot snapshot(Environment env) {
        return com.ash.drishtiplatform.framework.packs.Modules.switchSnapshot(env);
    }
}
