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
package com.ash.drishti.server.switches;

import com.ash.drishti.api.resolution.SwitchSnapshot;
import com.ash.drishti.identity.IdentityProperties;
import com.ash.drishti.identity.SwitchLedgerReader;
import com.ash.drishti.server.net.NodeKey;
import java.util.Map;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.CommandLinePropertySource;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.Environment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.StandardEnvironment;

/**
 * Reads the switch ledger before the server's context exists (i9b lane C, start order step 2): the module set is decided while the
 * environment is prepared, one phase before any DataSource, and the engine switches are read by beans in an order nothing controls. So
 * the ledger is read here once, with plain JDBC ({@link SwitchLedgerReader}), on the identity database the pool will use (bound from the
 * environment the same way), and published as the property source {@value #SOURCE}:
 * <ul>
 * <li>it holds {@code drishti.engines.<id>.enabled} for this node's entries, else the entries for every node, so every reader of an
 * engine's switch sees the ledger with no change;</li>
 * <li>it sits below the command line, the system properties and the environment variables (a launch setting overrides the ledger,
 * decision O2) and above the configuration files and the engine files;</li>
 * <li>it carries the whole {@link SwitchSnapshot}, which the module registry takes as an explicit input ({@link #snapshot}).</li>
 * </ul>
 * A node never asks its peers at start (decision O1): a node that was down during a change starts on its own ledger and reports
 * "pending restart" once gossip brings the change. A database that cannot be read stops the start, in words (decision O3); it never
 * falls back to the switch files.
 */
public final class SwitchLedgerBoot implements EnvironmentPostProcessor, Ordered {

    /** After the launch roots (+11), the edition (+12) and the module settings (+13); before every processor of the lowest order. */
    public static final int ORDER = Ordered.HIGHEST_PRECEDENCE + 14;
    public static final String SOURCE = "switch ledger";

    /** The property source that carries the snapshot it was made from. */
    static final class LedgerSource extends MapPropertySource {
        private final SwitchSnapshot snapshot;

        LedgerSource(SwitchSnapshot snapshot) {
            super(SOURCE, Map.copyOf(snapshot.engineSettings()));
            this.snapshot = snapshot;
        }

        SwitchSnapshot snapshot() {
            return snapshot;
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
            throw new IllegalStateException(com.ash.drishti.common.Branding.name("the server") + " does not start: " + e.getMessage(), e);
        }
        install(env.getPropertySources(), new LedgerSource(snapshot));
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
        if (env instanceof ConfigurableEnvironment c && c.getPropertySources().get(SOURCE) instanceof LedgerSource s) {
            return s.snapshot();
        }
        return SwitchSnapshot.EMPTY;
    }
}
