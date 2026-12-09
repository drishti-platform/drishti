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
package com.ash.drishtiplatform.framework.server.engines;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.ash.drishtiplatform.api.compute.ComputeEngine;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;
import org.springframework.core.env.StandardEnvironment;

/**
 * A module's engines attach one by one (i9f): an engine whose need has not attached yet is waited for (INFO, the true state) and starts when
 * the need does; DRS-1022 is a WARN only when a need is installed and not running.
 */
@Tag("kernel")
class EngineAttachLogTest {

    @TempDir
    Path tmp;

    private static EngineCatalogue.Entry entry(String id, String... needs) {
        return new EngineCatalogue.Entry(id, id, "", id + ".yaml", "drishti.engines." + id + ".enabled", "", List.of(), true, true, true,
                Map.of("needs", List.of(needs)));
    }

    private static ComputeEngine engine(String id) {
        return new ComputeEngine() {
            private boolean on;

            @Override
            public String id() {
                return id;
            }

            @Override
            public void running(boolean v) {
                on = v;
            }

            @Override
            public Boolean running() {
                return on;
            }

            @Override
            public void close() {
            }
        };
    }

    private EngineRegistry registry() {
        EngineCatalogue cat = new EngineCatalogue(List.of());
        StandardEnvironment env = new StandardEnvironment();
        EngineSwitches switches = new EngineSwitches(cat, env);
        EngineFiles files = new EngineFiles(tmp.resolve("engines"), k -> null, name -> List.of());
        com.ash.drishtiplatform.framework.server.switches.Switchboard board = new com.ash.drishtiplatform.framework.server.switches.Switchboard() {
            @Override
            public Optional<com.ash.drishtiplatform.framework.identity.SwitchLedger.Entry> engine(String id) {
                return Optional.empty();
            }

            @Override
            public Optional<com.ash.drishtiplatform.framework.identity.SwitchLedger.Entry> connector(String name) {
                return Optional.empty();
            }

            @Override
            public String node() {
                return "";
            }
        };
        return new EngineRegistry(cat, switches, files, board, new EngineHistory(tmp.resolve("history.jsonl")), null, () -> "n1", Duration.ofSeconds(1), List.of());
    }

    @Test
    void anEngineWaitingForAnEngineOfTheSameModuleIsToldAtInfoAndStartsWhenItAttaches() {
        Logger log = (Logger) LoggerFactory.getLogger(EngineRegistry.class);
        ListAppender<ILoggingEvent> seen = new ListAppender<>();
        seen.start();
        log.addAppender(seen);
        try (EngineRegistry r = registry()) {
            r.attach(engine("sa"), entry("sa", "mr"));
            assertThat(seen.list).noneMatch(e -> e.getLevel() == Level.WARN);
            assertThat(seen.list).anyMatch(e -> e.getLevel() == Level.INFO && e.getFormattedMessage().contains("sa waits for mr"));
            r.attach(engine("mr"), entry("mr"));
            assertThat(seen.list).noneMatch(e -> e.getLevel() == Level.WARN);
            assertThat(r.running()).contains("sa", "mr");
        }
        finally {
            log.detachAppender(seen);
        }
    }
}
