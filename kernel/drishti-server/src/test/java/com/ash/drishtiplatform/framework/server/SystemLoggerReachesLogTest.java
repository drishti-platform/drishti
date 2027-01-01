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
package com.ash.drishtiplatform.framework.server;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.logging.LoggingSystem;

/**
 * The engines and the API log through {@code System.Logger} (they carry no logging library). A DEBUG line of theirs reaches the server's log when
 * {@code logging.level.<name>} asks for it, and only then: Spring Boot's bridge from java.util.logging and its level propagator carry both ways.
 */
@Tag("kernel")
class SystemLoggerReachesLogTest {

    static class Nothing {
    }

    @Test
    void aDebugLineOfThePlatformLoggerIsWrittenWhenTheSettingAsksForIt(@TempDir Path work) throws Exception {
        String asked = "drishti.test.reach.asked";
        String quiet = "drishti.test.reach.quiet";
        Path modules = Files.createDirectories(work.resolve("modules"));
        var app = new SpringApplicationBuilder(Nothing.class).web(WebApplicationType.NONE);
        try (var context = app.run("--drishti.data.dir=" + work.resolve("data"), "--drishti.modules.home=" + modules, "--logging.level." + asked + "=DEBUG")) {
            Logger root = (Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
            ListAppender<ILoggingEvent> seen = new ListAppender<>();
            seen.start();
            root.addAppender(seen);
            try {
                System.getLogger(asked + ".Pool").log(System.Logger.Level.DEBUG, "asked {0}", "for");
                System.getLogger(quiet + ".Pool").log(System.Logger.Level.DEBUG, "not asked for");
                assertThat(seen.list).extracting(ILoggingEvent::getFormattedMessage).contains("asked for").doesNotContain("not asked for");
            } finally {
                root.detachAppender(seen);
                LoggingSystem.get(getClass().getClassLoader()).setLogLevel(asked, null);
            }
        }
    }
}
