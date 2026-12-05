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
package com.ash.drishti.banking;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.context.event.ApplicationEnvironmentPreparedEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.core.env.ConfigurableEnvironment;

/**
 * Proof 2 of i9e phase 0 (R4, engine defaults as property sources): every effective engine property of a server with the banking module
 * on, as its environment holds it when it is prepared (before any bean), for every key any engine file names (the site's
 * {@code config/engines/*.yaml}). {@code -Dengine.props.dump=<file>} writes {@code key = value} lines, one run before the change and one
 * after, compared line by line; without it the test only checks that the VaR switch and settings are there.
 */
@Tag("module")
@Tag("module-banking")
class EnginePropertiesDumpTest {

    static final Path REPO = Path.of(System.getProperty("drishti.modules.home", "../../../../modules")).toAbsolutePath().normalize().getParent();

    /** Stops the application once its environment is ready: nothing else is built. */
    static final class Ready extends RuntimeException {
        final transient ConfigurableEnvironment env;

        Ready(ConfigurableEnvironment env) {
            super("environment ready", null, false, false);
            this.env = env;
        }
    }

    /** The keys of a YAML document as Spring names them (lists as {@code key[i]}; a key that is not text taken as its words). */
    static void flatten(String prefix, Object v, java.util.Set<String> out) {
        if (v instanceof Map<?, ?> m && !m.isEmpty()) {
            m.forEach((k, x) -> flatten(prefix.isEmpty() ? String.valueOf(k) : prefix + "." + k, x, out));
        } else if (v instanceof java.util.List<?> l && !l.isEmpty()) {
            for (int i = 0; i < l.size(); i++) {
                flatten(prefix + "[" + i + "]", l.get(i), out);
            }
        } else if (!prefix.isEmpty()) {
            out.add(prefix);
        }
    }

    @Test
    void everyEngineKeyAsTheEnvironmentHoldsIt() throws Exception {
        SpringApplication app = new SpringApplication(com.ash.drishti.server.DrishtiApplication.class);
        app.setWebApplicationType(WebApplicationType.NONE);
        app.setDefaultProperties(Map.of("drishti.rachana.hot-reload", "false"));
        app.addListeners((ApplicationListener<ApplicationEnvironmentPreparedEvent>) e -> {
            throw new Ready(e.getEnvironment());
        });
        ConfigurableEnvironment env = null;
        try {
            app.run();
        } catch (Ready r) {
            env = r.env;
        }
        assertThat(env).isNotNull();
        TreeSet<String> keys = new TreeSet<>();
        for (Path folder : List.of(REPO.resolve("config/engines"), REPO.resolve("modules/banking/engines"), REPO.resolve("modules/genomics/engines"))) {
            try (var files = Files.list(folder)) {         // the site's engine files and each module's own
                for (Path f : files.filter(p -> p.toString().endsWith(".yaml")).toList()) {
                    flatten("", new org.yaml.snakeyaml.Yaml().load(Files.readString(f)), keys);
                }
            }
        }
        Map<String, String> out = new TreeMap<>();
        for (String k : keys) {
            String v;
            try {
                v = env.getProperty(k);
            } catch (RuntimeException x) {
                v = "<" + x.getClass().getSimpleName() + ">";
            }
            out.put(k, v);
        }
        assertThat(out.get("drishti.engines.var.enabled")).isEqualTo("true");
        assertThat(out.get("drishti.module.banking.var.confidence")).isEqualTo("0.99");
        String dump = System.getProperty("engine.props.dump");
        if (dump != null && !dump.isBlank()) {
            StringBuilder b = new StringBuilder();
            out.forEach((k, v) -> b.append(k).append(" = ").append(v).append('\n'));
            Files.writeString(Path.of(dump), b.toString());
        }
    }
}
