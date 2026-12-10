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
package com.ash.drishtiplatform.framework.server.bi;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.api.extension.Extensions;
import com.ash.drishtiplatform.framework.module.runtime.Contributions;
import com.ash.drishtiplatform.framework.server.analytics.host.PythonItemSource;
import com.ash.drishtiplatform.framework.server.analytics.host.runs.RunQuestionSource;
import com.ash.drishtiplatform.framework.server.analytics.host.transform.TransformRunner;
import com.ash.drishtiplatform.framework.server.bi.mq.ReportModels;
import com.ash.drishtiplatform.framework.server.dist.ExportDoc;
import com.ash.drishtiplatform.framework.server.dist.ReportExports;
import com.ash.drishtiplatform.framework.server.dist.SubscriptionService;
import com.ash.drishtiplatform.framework.server.modules.host.ModuleSpi;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The ports the BI product (the {@code rupaka} module) implements for the platform, in one place. Each port is a platform interface
 * ({@link BiItemHooks}, {@link PythonItemSource}, {@link TransformRunner}, {@link RunQuestionSource}, {@link ReportModels}); the module provides an
 * object of the type and the module host collects it live ({@link Extensions}); the platform's own users hold a {@linkplain #facade facade} that asks the
 * module each time and, on a site where the module is off, answers as the port's {@code none} does: a refusal in words, or the answer of a site with no
 * reports. Nothing here names a class of the module.
 */
@Configuration
public class ProductPorts {

    private static final String WORDS = " needs the rupaka module, which is off on this site: ask an administrator to turn it on";

    /** A facade over a port: each call goes to the first object the loaded modules provide, or to {@code none} when there is none. */
    public static <T> T facade(Class<T> type, T none) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, m, args) -> {
            if (m.getDeclaringClass() == Object.class) {
                return switch (m.getName()) {
                    case "toString" -> type.getSimpleName() + " facade";
                    case "hashCode" -> System.identityHashCode(proxy);
                    default -> proxy == args[0];
                };
            }
            List<T> all = Extensions.of(type);
            try {
                return m.invoke(all.isEmpty() ? none : all.get(0), args);
            } catch (InvocationTargetException e) {
                throw e.getCause();
            }
        }));
    }

    /** The types a module's objects are collected as. */
    @Bean
    ModuleSpi biItemHooksSpi() {
        return new ModuleSpi(BiItemHooks.class, Contributions.Surface.SPI);
    }

    @Bean
    ModuleSpi pythonItemSourceSpi() {
        return new ModuleSpi(PythonItemSource.class, Contributions.Surface.SPI);
    }

    @Bean
    ModuleSpi transformRunnerSpi() {
        return new ModuleSpi(TransformRunner.class, Contributions.Surface.SPI);
    }

    @Bean
    ModuleSpi runQuestionSourceSpi() {
        return new ModuleSpi(RunQuestionSource.class, Contributions.Surface.SPI);
    }

    @Bean
    ModuleSpi reportModelsSpi() {
        return new ModuleSpi(ReportModels.class, Contributions.Surface.SPI);
    }

    @Bean
    ModuleSpi reportExportsSpi() {
        return new ModuleSpi(ReportExports.class, Contributions.Surface.SPI);
    }

    @Bean
    ModuleSpi packBiContentSpi() {
        return new ModuleSpi(com.ash.drishtiplatform.framework.server.api.PackBiContent.class, Contributions.Surface.SPI);
    }

    /** The BI items a pack carries: loaded through the product's bundle import; on a site without it, not loaded. */
    @Bean
    com.ash.drishtiplatform.framework.server.api.PackBiContent packBiContent() {
        return facade(com.ash.drishtiplatform.framework.server.api.PackBiContent.class, new com.ash.drishtiplatform.framework.server.api.PackBiContent() {
            @Override
            public boolean present() {
                return false;
            }

            @Override
            public Map<String, Object> preview(com.ash.drishtiplatform.api.kernel.security.Principal p, java.nio.file.Path packRoot, String pack, String version) {
                return Map.of();
            }

            @Override
            public Map<String, Object> load(com.ash.drishtiplatform.api.kernel.security.Principal p, java.nio.file.Path packRoot, String pack, String version, boolean force) {
                return Map.of("items", 0);
            }
        });
    }

    @Bean
    ModuleSpi pythonTableRunsSpi() {
        return new ModuleSpi(com.ash.drishtiplatform.framework.server.tables.PythonTableRuns.class, Contributions.Surface.SPI);
    }

    @Bean
    ModuleSpi reportAlertReaderSpi() {
        return new ModuleSpi(com.ash.drishtiplatform.framework.server.alerts.ReportAlertReader.class, Contributions.Surface.SPI);
    }

    @Bean
    ModuleSpi boardAlertsSpi() {
        return new ModuleSpi(com.ash.drishtiplatform.framework.server.alerts.AlertEnvironment.Boards.class, Contributions.Surface.SPI);
    }

    /** Alerts on a report's visual or a board tile: an error that says so on a site without the module; every other source is the platform's. */
    @Bean
    com.ash.drishtiplatform.framework.server.alerts.ReportAlertReader reportAlertReader() {
        return facade(com.ash.drishtiplatform.framework.server.alerts.ReportAlertReader.class, new com.ash.drishtiplatform.framework.server.alerts.ReportAlertReader() {
            private static final String OFF = "an alert on a report visual or a board tile needs the rupaka module, which is off on this site";

            @Override
            public com.ash.drishtiplatform.framework.server.alerts.AlertLogic.Reading visual(com.ash.drishtiplatform.framework.server.alerts.AlertSpec.Source s,
                    com.ash.drishtiplatform.api.kernel.security.Principal who, java.time.LocalDate date) {
                return com.ash.drishtiplatform.framework.server.alerts.AlertLogic.Reading.error(OFF);
            }

            @Override
            public com.ash.drishtiplatform.framework.server.alerts.AlertLogic.Reading tile(com.ash.drishtiplatform.framework.server.alerts.AlertSpec.Source s,
                    com.ash.drishtiplatform.api.kernel.security.Principal who, java.time.LocalDate date) {
                return com.ash.drishtiplatform.framework.server.alerts.AlertLogic.Reading.error(OFF);
            }

            @Override
            public com.ash.drishtiplatform.framework.server.alerts.AlertLogic.Reading pythonMeasure(com.ash.drishtiplatform.framework.server.alerts.AlertSpec.Source s,
                    com.ash.drishtiplatform.api.kernel.security.Principal who, java.time.LocalDate date) {
                return null;
            }

            @Override
            public void checkVisual(com.ash.drishtiplatform.framework.server.alerts.AlertSpec.Source s, com.ash.drishtiplatform.api.kernel.security.Principal who) {
                throw new DrishtiException(ErrorCode.ALERT_INVALID, OFF);
            }

            @Override
            public long generation(com.ash.drishtiplatform.framework.server.alerts.AlertSpec spec, com.ash.drishtiplatform.api.kernel.security.Principal who, boolean tile) {
                return -1;
            }
        });
    }

    /** The board tiles that notify, as alerts: none without the module. */
    @Bean
    com.ash.drishtiplatform.framework.server.alerts.AlertEnvironment.Boards boardAlerts() {
        return facade(com.ash.drishtiplatform.framework.server.alerts.AlertEnvironment.Boards.class, new com.ash.drishtiplatform.framework.server.alerts.AlertEnvironment.Boards() {
            @Override
            public List<com.ash.drishtiplatform.framework.server.alerts.AlertSpec> specs() {
                return List.of();
            }

            @Override
            public List<com.ash.drishtiplatform.framework.server.dist.SubscriptionService.Person> audience(com.ash.drishtiplatform.framework.server.alerts.AlertSpec spec, int max) {
                return List.of();
            }
        });
    }

    @Bean
    ModuleSpi narratorSpi() {
        return new ModuleSpi(SubscriptionService.Narrator.class, Contributions.Surface.SPI);
    }

    /** A report as an export or subscription target (statements included): refused in words on a site without the module. */
    @Bean
    ReportExports reportExports() {
        return facade(ReportExports.class, ReportExports.NONE);
    }

    /** The AI narrative of a subscription mail (the product's BI AI): none, and said so, on a site without the module. */
    @Bean
    SubscriptionService.Narrator subscriptionNarrator() {
        return facade(SubscriptionService.Narrator.class, new SubscriptionService.Narrator() {
            @Override
            public String unavailable() {
                return "the BI AI needs the rupaka module, which is off on this site";
            }

            @Override
            public SubscriptionService.Narration write(com.ash.drishtiplatform.api.kernel.security.Principal recipient, ExportDoc doc) {
                return SubscriptionService.Narration.skipped(unavailable());
            }
        });
    }

    /** Python items (a Python measure of a model query, a Transform behind a derived dataset): refused in words on a site without the module. */
    @Bean
    PythonItemSource pythonItemSource() {
        return facade(PythonItemSource.class, new PythonItemSource() {
            @Override
            public Map<String, Object> describe(com.ash.drishtiplatform.api.kernel.security.Principal p, String ref, boolean viaReport) {
                throw refused("a Python item");
            }

            @Override
            public TransformItem transform(String ref) {
                throw refused("a Transform");
            }
        });
    }

    @Bean
    TransformRunner transformRunner() {
        return facade(TransformRunner.class, new TransformRunner() {
            @Override
            public Result run(Request request) {
                throw refused("a Python Transform");
            }
        });
    }

    @Bean
    RunQuestionSource reportQuestions() {
        return facade(RunQuestionSource.class, new RunQuestionSource() {
            @Override
            public String kind() {
                return "report";
            }

            @Override
            public Map<String, Object> query(com.ash.drishtiplatform.api.kernel.security.Principal p, String id, String page, String visual,
                    com.fasterxml.jackson.databind.JsonNode state) {
                throw refused("a report");
            }

            @Override
            public Optional<com.ash.drishtiplatform.framework.server.analytics.host.query.Footprints.Footprint> footprint(
                    com.ash.drishtiplatform.api.kernel.security.Principal p, String id, String page, String visual, com.fasterxml.jackson.databind.JsonNode state) {
                return Optional.empty();
            }

            @Override
            public Optional<Shared> accessProfile(com.ash.drishtiplatform.api.kernel.security.Principal p, String id, String page, String visual,
                    com.fasterxml.jackson.databind.JsonNode state) {
                return Optional.empty();
            }

            @Override
            public Titles titles(com.ash.drishtiplatform.api.kernel.security.Principal p, String id, String page, String visual) {
                return new Titles(null, null);
            }
        });
    }

    @Bean
    ReportModels reportModels() {
        return facade(ReportModels.class, new ReportModels() {
            @Override
            public Ref parse(String body) {
                return null;
            }

            @Override
            public boolean isBoard(String kind, String body) {
                return false;
            }
        });
    }

    private static DrishtiException refused(String what) {
        return new DrishtiException(ErrorCode.PYTHON_INVALID, what + WORDS);
    }
}
