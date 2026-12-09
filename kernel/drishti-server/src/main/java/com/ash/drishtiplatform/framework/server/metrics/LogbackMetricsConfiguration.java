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

import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.LoggerContextListener;
import com.ash.drishtiplatform.framework.common.Scope;
import io.micrometer.core.instrument.binder.logging.LogbackMetrics;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.type.AnnotatedTypeMetadata;

/**
 * The logback event counters ({@code logback.events}), as Spring Boot's own auto-configuration makes them, with what they put into the
 * process taken back at close. Micrometer's {@link LogbackMetrics} adds a listener to the process-wide logback context that keeps every
 * registry it was bound to, and its {@code close()} removes the turbo filters but never that listener: each closed context's meter
 * registry, and through its meters the context itself, stayed reachable from logback. This bean (Spring Boot's backs off for it) hands
 * the listener's removal to the context's {@link Scope}.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnClass(name = {"ch.qos.logback.classic.LoggerContext", "io.micrometer.core.instrument.binder.logging.LogbackMetrics"})
@Conditional(LogbackMetricsConfiguration.OnLogback.class)
public class LogbackMetricsConfiguration {

    @Bean
    LogbackMetrics logbackMetrics(Scope serverScope) {
        LoggerContext logback = (LoggerContext) LoggerFactory.getILoggerFactory();
        List<LoggerContextListener> before = logback.getCopyOfListenerList();
        LogbackMetrics metrics = new LogbackMetrics(List.of(), logback);
        List<LoggerContextListener> added = new ArrayList<>();
        for (LoggerContextListener l : logback.getCopyOfListenerList()) {
            if (l.getClass().getEnclosingClass() == LogbackMetrics.class && before.stream().noneMatch(b -> b == l)) {
                added.add(l);                                          // the one this instance added (it keeps its registries)
            }
        }
        serverScope.hold(() -> added.forEach(logback::removeListener));
        return metrics;
    }

    /** As Spring Boot's own condition: slf4j is bound to logback. */
    static final class OnLogback implements Condition {
        @Override
        public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
            return LoggerFactory.getILoggerFactory() instanceof LoggerContext;
        }
    }
}
