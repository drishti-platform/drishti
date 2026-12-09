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
package com.ash.drishtiplatform.framework.server.metrics;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.LoggerContext;
import com.ash.drishtiplatform.framework.common.Scope;
import io.micrometer.core.instrument.binder.logging.LogbackMetrics;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

/**
 * Micrometer's LogbackMetrics adds a listener to the process-wide logback context that keeps every registry it was bound to, and its own
 * close leaves it there: the server's bean hands its removal to the context's Scope, so a closed context leaves no registry in logback.
 */
@Tag("kernel")
class LogbackMetricsConfigurationTest {

    @Test
    void aClosedContextLeavesNoLogbackListener() {
        LoggerContext logback = (LoggerContext) LoggerFactory.getILoggerFactory();
        long before = listeners(logback);
        try (AnnotationConfigApplicationContext ctx = new AnnotationConfigApplicationContext()) {
            ctx.registerBean("serverScope", Scope.class, Scope::new, d -> d.setDestroyMethodName("close"));
            ctx.register(LogbackMetricsConfiguration.class);
            ctx.refresh();
            ctx.getBean(LogbackMetrics.class).bindTo(new SimpleMeterRegistry());
            assertThat(listeners(logback)).as("the metrics' listener while the context runs").isEqualTo(before + 1);
        }
        assertThat(listeners(logback)).as("gone with the context").isEqualTo(before);
    }

    private static long listeners(LoggerContext logback) {
        return logback.getCopyOfListenerList().stream().filter(l -> l.getClass().getEnclosingClass() == LogbackMetrics.class).count();
    }
}
