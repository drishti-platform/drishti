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
package com.ash.drishtiplatform.framework.server.alerts;

import com.ash.drishtiplatform.framework.engine.live.TopicHub;
import com.ash.drishtiplatform.framework.engine.source.SourceRouter;
import com.ash.drishtiplatform.framework.engine.time.BusinessDates;
import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.identity.PreferenceStore;
import com.ash.drishtiplatform.framework.identity.UserService;
import com.ash.drishtiplatform.framework.identity.collab.CollabProperties;
import com.ash.drishtiplatform.framework.rachana.LiveCompiler;
import com.ash.drishtiplatform.rachana.format.Formats;
import com.ash.drishtiplatform.framework.server.bi.BiService;
import com.ash.drishtiplatform.framework.server.analytics.host.query.DatasetService;
import com.ash.drishtiplatform.framework.server.bi.board.BiBoardService;
import com.ash.drishtiplatform.framework.server.bi.report.BiReportService;
import com.ash.drishtiplatform.framework.server.collab.InboxHub;
import com.ash.drishtiplatform.framework.server.collab.InboxService;
import com.ash.drishtiplatform.framework.server.collab.Principals;
import com.ash.drishtiplatform.framework.server.collab.bridge.BridgeItemRenderer;
import com.ash.drishtiplatform.framework.server.collab.bridge.BridgeMessage;
import com.ash.drishtiplatform.framework.server.collab.bridge.BridgeNotifier;
import com.ash.drishtiplatform.framework.server.collab.mail.MailRenderer;
import com.ash.drishtiplatform.framework.server.collab.mail.MailTemplates;
import com.ash.drishtiplatform.framework.server.collab.mail.MailTransport;
import com.ash.drishtiplatform.framework.server.dist.SubscriptionService.Person;
import com.ash.drishtiplatform.framework.server.loads.LoadService;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.framework.server.security.SecurityProperties;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.javamail.JavaMailSender;

/** Alerts on measures, fields and board tiles ({@code drishti.alerts}): the service and its wiring to the BI engine, the inbox, mail, the chat bridges and the load signal. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(AlertProperties.class)
public class AlertConfiguration {

    @Bean
    public FieldValueReader fieldValueReader(SourceRouter router, LiveCompiler el, Formats formats, Entitlements entitlements) {
        return new FieldValueReader(router, el, formats, entitlements);
    }

    @Bean
    public PythonAlertReader pythonAlertReader(DatasetService datasets, BiReportService reports, com.ash.drishtiplatform.framework.server.bi.python.PythonItems items,
            com.ash.drishtiplatform.framework.server.analytics.host.transform.TransformRunner runner, com.ash.drishtiplatform.framework.server.bi.report.BiReportProperties report) {
        return new PythonAlertReader(datasets, reports, items, runner, report.pythonRows());
    }

    @Bean
    public BiValueReader biValueReader(BiReportService reports, DatasetService datasets, BiBoardService boards, PythonAlertReader python,
            com.ash.drishtiplatform.framework.server.bi.mq.ModelCatalog models, com.ash.drishtiplatform.framework.server.analytics.host.mq.MqService mq) {
        return new BiValueReader(reports, datasets, boards, python).withModels(models, mq);
    }

    @Bean(destroyMethod = "close")
    @SuppressWarnings("java:S107")
    public ServerAlertSources serverAlertSources(BiReportService reports, DatasetService datasets, BiBoardService boards, BiService bi, Entitlements entitlements,
            FieldValueReader fields, SourceRouter router, TopicHub hub, com.ash.drishtiplatform.framework.server.bi.mq.ModelCatalog models, com.ash.drishtiplatform.framework.server.analytics.host.mq.MqService mq) {
        return new ServerAlertSources(reports, datasets, boards, bi, entitlements, fields, router, hub, Clock.systemUTC()).withModels(models, mq);
    }

    @Bean
    public BoardAlertSource boardAlertSource(BiService bi, UserService users, Principals principals, AlertProperties props) {
        return new BoardAlertSource(bi, users, principals, props, Clock.systemUTC());
    }

    @Bean
    @SuppressWarnings("java:S107")
    public AlertChannels alertChannels(InboxService inbox, InboxHub hub, ObjectProvider<JavaMailSender> sender, CollabProperties collab, ObjectProvider<BridgeNotifier> bridges,
            com.ash.drishtiplatform.framework.server.notify.NotifyChannels notify, com.ash.drishtiplatform.framework.server.notify.PhoneBook phones,
            @Value("${drishti.branding.product:}") String product) {
        String from = collab.email().from();
        String host = from.contains("@") ? from.substring(from.indexOf('@') + 1) : "localhost";
        JavaMailSender smtp = sender.getIfAvailable();
        MailTransport transport = smtp != null ? MailTransport.smtp(smtp) : (m, f) -> {
            throw new IllegalStateException("no SMTP host: set spring.mail.host");
        };
        return new ServerAlertChannels(inbox, hub, new MailRenderer(new MailTemplates(collab.email().templatesDir()), product, host), transport, from, collab.consoleUrl(),
                bridges.getIfAvailable()).with(notify, phones);
    }

    @Bean(destroyMethod = "close")
    @SuppressWarnings("java:S107")
    public AlertService alertService(PreferenceStore store, BiValueReader bi, FieldValueReader fields, ServerAlertSources sources, BoardAlertSource boards,
            AlertChannels channels, UserService users, Principals principals, SecurityProperties security, AuditLog audit, AlertProperties props, BusinessDates dates, LoadService loads,
            ObjectProvider<BridgeItemRenderer> renderer, CollabProperties collab, org.springframework.core.env.Environment env, @Value("${drishti.branding.product:}") String product,
            ObjectProvider<com.ash.drishtiplatform.framework.server.bi.mq.ModelCatalog> models, ObjectProvider<com.ash.drishtiplatform.framework.server.metrics.PlatformAlerts> platform) {
        ValueReader reader = (spec, who, date) -> spec.source().type().equals("field") ? fields.read(spec, who, date) : bi.read(spec, who, date);
        // with security off the signed-in name need not be a user of the directory: it is still a person to alert (no email address, the rights security-off gives)
        AlertEnvironment.People people = name -> users.find(name)
                .map(u -> new Person(u.username(), u.displayName() == null || u.displayName().isBlank() ? u.username() : u.displayName(), u.email(), u.enabled(),
                        principals.of(u.username())))
                .or(() -> security.enabled() ? Optional.empty() : Optional.of(new Person(name, name, "", true, principals.of(name))));
        AlertService s = new AlertService(store, reader, sources, people, sources, boards, channels, audit, props, dates, Clock.systemUTC(), true);
        s.retryWith(com.ash.drishtiplatform.tools.concurrent.RetryPolicy.of(env::getProperty, "alerts"));       // drishti.retry.alerts.*
        loads.onReady(r -> s.onLoad(r.kind(), r.businessDate()));                      // the data-load signal: every ready load
        loads.alertsOnLoad(s::onLoad);                                                  // and a verified load's alerts step says how many look (the same, idempotent)
        int converted = s.convertOldRules();                                            // the retired entity-rule engine's rules, once
        if (converted > 0) {
            org.slf4j.LoggerFactory.getLogger(AlertConfiguration.class).info("alerts: {} entity rule(s) converted to alerts with the condition rule", converted);
        }
        com.ash.drishtiplatform.framework.server.metrics.PlatformAlerts pa = platform.getIfAvailable();
        if (pa != null) {                                                               // the platform alerts: listed, acknowledged and snoozed here
            s.systemAlerts(() -> pa.openAndRecent().stream().map(a -> new AlertService.SystemAlert(com.ash.drishtiplatform.framework.server.metrics.PlatformAlerts.key(a), a.rule(),
                    a.severity(), a.summary(), a.member(), a.openedAt(), a.closedAt())).toList());
            pa.quiet(a -> s.systemSnoozed(com.ash.drishtiplatform.framework.server.metrics.PlatformAlerts.key(a)));
        }
        com.ash.drishtiplatform.framework.server.bi.mq.ModelCatalog catalog = models.getIfAvailable();
        if (catalog != null) {                                                          // an alert on a model query is one of the model's consumers
            catalog.consumers().source(names -> s.all().stream().filter(a -> "model".equals(a.path("source").path("type").asText()) && names.test(a.path("source").path("model").asText()))
                    .map(a -> java.util.Map.<String, Object>of("kind", "alert", "id", a.path("owner").asText() + "/" + a.path("name").asText(),
                            "title", a.path("title").asText(a.path("name").asText()), "status", a.path("enabled").asBoolean(true) ? "enabled" : "paused", "owner", a.path("owner").asText()))
                    .toList());
        }
        BridgeItemRenderer br = renderer.getIfAvailable();
        if (br != null) {
            String base = collab.consoleUrl() == null ? "" : collab.consoleUrl().replaceAll("/+$", "");
            br.alertPosts(ref -> s.bridgeFacts(ref).map(f -> new BridgeMessage("alert", ref.substring(ref.lastIndexOf('|') + 1), product, "Alert fired: " + f.get("title"),
                    "Alert", null, f.get("label"), null, "Condition: " + f.get("condition") + " · severity " + f.get("severity") + " · " + f.get("owner") + ". Open it to see the number you are allowed to see.",
                    base + f.get("link"), Instant.now())));
        }
        return s;
    }
}
