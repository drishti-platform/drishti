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
package com.ash.drishtiplatform.framework.server.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.identity.AccessLog;
import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.packs.Pack;
import com.ash.drishtiplatform.framework.packs.PackRegistry;
import com.ash.drishtiplatform.framework.server.collab.ShareService;
import com.ash.drishtiplatform.framework.server.security.TokenFilter;
import com.ash.drishtiplatform.framework.server.security.ViewAudit;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.HandlerMapping;

/**
 * The access recorder hands every answered read to the view audit, whether the access log is on or off: one line for an audited kind,
 * none for a plain kind or a refused read; a live stream is one line when it opens, none when it ends.
 */
@Tag("kernel")
class AccessRecorderViewAuditTest {

    final List<AuditLog.Event> lines = new CopyOnWriteArrayList<>();
    ViewAudit views;
    AccessRecorder recorder;

    @BeforeEach
    void setUp(@TempDir Path root) throws Exception {
        Path dir = root.resolve("aml");
        Files.createDirectories(dir.resolve("contracts"));
        Files.writeString(dir.resolve("contracts/aml-alert.contract.yaml"), "kind: aml-alert\nmnemonic: AMLAL\naudit: every-view\n");
        Files.writeString(dir.resolve("contracts/aml-scenario.contract.yaml"), "kind: aml-scenario\nmnemonic: AMLSC\n");
        AuditLog audit = new AuditLog() {
            @Override
            public void recordAllOrThrow(java.util.List<com.ash.drishtiplatform.framework.identity.AuditLog.Event> events) {
                recordAll(events);
            }

            @Override
            public void record(String actor, String action, String subject, String detail) {
                lines.add(new Event(Instant.now(), actor, action, subject, detail));
            }

            @Override
            public List<Event> recent(int limit, String subject) {
                return List.copyOf(lines);
            }
        };
        views = new ViewAudit(PackRegistry.of(List.of(new Pack("aml", "1", "AML", "", dir, Map.of()))), audit);
        StaticListableBeanFactory beans = new StaticListableBeanFactory();
        beans.addBean("viewAudit", views);
        // the access log switched off (drishti.access-log.enabled=false): the view audit still runs
        recorder = new AccessRecorder(beans.getBeanProvider(AccessLog.class), false, beans.getBeanProvider(ShareService.class),
                beans.getBeanProvider(ViewAudit.class));
    }

    @AfterEach
    void tearDown() {
        views.close();
    }

    static MockHttpServletRequest read(String pattern, Map<String, String> vars, Principal who) {
        MockHttpServletRequest r = new MockHttpServletRequest("GET", pattern);
        r.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, pattern);
        r.setAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE, vars);
        r.setAttribute(Principal.ATTRIBUTE, who);
        return r;
    }

    static final Principal ANA = new Principal("ana", List.of("analyst"));

    List<AuditLog.Event> written() {
        views.flush(5_000);
        return lines;
    }

    @Test
    void aRecordPageOfAnAuditedKindIsOneLineEvenWithTheAccessLogOff() {
        MockHttpServletRequest r = read("/api/v1/views/{kind}/{id}", Map.of("kind", "aml-alert", "id", "AAL-000004"), ANA);
        r.addHeader("X-Drishti-As-Of", "2026-11-27");
        recorder.afterCompletion(r, new MockHttpServletResponse(), null, null);
        assertThat(written()).singleElement().satisfies(e -> {
            assertThat(e.actor()).isEqualTo("ana");
            assertThat(e.action()).isEqualTo("data.view");
            assertThat(e.subject()).isEqualTo("aml-alert");
            assertThat(e.detail()).isEqualTo("surface=record; id=AAL-000004; rows=1; date=2026-11-27; through=session");
        });
    }

    @Test
    void aPlainKindARefusedReadAndAnUnknownRouteWriteNothing() {
        recorder.afterCompletion(read("/api/v1/views/{kind}/{id}", Map.of("kind", "aml-scenario", "id", "SC-1"), ANA), new MockHttpServletResponse(), null, null);
        MockHttpServletResponse refused = new MockHttpServletResponse();
        refused.setStatus(403);
        recorder.afterCompletion(read("/api/v1/views/{kind}/{id}", Map.of("kind", "aml-alert", "id", "AAL-1"), ANA), refused, null, null);
        recorder.afterCompletion(read("/api/v1/views/{kind}/{id}", Map.of("kind", "aml-alert", "id", "AAL-1"), ANA), new MockHttpServletResponse(), null,
                new IllegalStateException("failed"));
        recorder.afterCompletion(read("/api/v1/views/switched-off/{kind}", Map.of("kind", "aml-alert"), ANA), new MockHttpServletResponse(), null, null);
        assertThat(written()).isEmpty();
    }

    @Test
    void aSearchNamesItsQueryAndRowsAndTheKindOfItsMnemonic() {
        MockHttpServletRequest r = read("/api/v1/search", Map.of(), ANA);
        r.setParameter("q", "AMLAL where SEVERITY = CRITICAL");
        r.setAttribute(ViewAudit.ROWS, 7L);
        r.setAttribute(TokenFilter.GRANT_ATTRIBUTE, new TokenFilter.Grant("tok_9", ANA, List.of("read"), null));
        recorder.afterCompletion(r, new MockHttpServletResponse(), null, null);
        MockHttpServletRequest plain = read("/api/v1/search", Map.of(), ANA);
        plain.setParameter("q", "AMLSC");
        recorder.afterCompletion(plain, new MockHttpServletResponse(), null, null);
        assertThat(written()).singleElement().satisfies(e -> {
            assertThat(e.subject()).isEqualTo("aml-alert");
            assertThat(e.detail()).isEqualTo("surface=search; query=AMLAL where SEVERITY = CRITICAL; rows=7; date=current; through=token tok_9");
        });
    }

    @Test
    void aLiveStreamIsOneLineWhenItOpensAndNoneWhenItEnds() {
        MockHttpServletRequest r = read("/api/v1/views/{kind}/{id}/stream", Map.of("kind", "aml-alert", "id", "AAL-2"), ANA);
        recorder.afterConcurrentHandlingStarted(r, new MockHttpServletResponse(), null);
        r.setDispatcherType(jakarta.servlet.DispatcherType.ASYNC);
        recorder.afterCompletion(r, new MockHttpServletResponse(), null, null);
        assertThat(written()).singleElement().satisfies(e -> assertThat(e.detail()).startsWith("surface=live; id=AAL-2; rows=1;"));
    }

    @Test
    void aShareLinkAndAnEmbeddedViewSayHowTheyCame() {
        MockHttpServletRequest shared = read("/api/v1/views/{kind}/{id}", Map.of("kind", "aml-alert", "id", "AAL-3"), ANA);
        shared.addHeader(AccessRecorder.SHARE_HEADER, "sh_01HZZZZZZZZZZZZZZZZZZZZZZZ");
        recorder.afterCompletion(shared, new MockHttpServletResponse(), null, null);
        recorder.afterCompletion(read("/api/v1/entities/{kind}/{id}/raw", Map.of("kind", "aml-alert", "id", "AAL-4"), new Principal("ana", List.of(), "crm")),
                new MockHttpServletResponse(), null, null);
        assertThat(written()).extracting(AuditLog.Event::detail).containsExactly(
                "surface=record; id=AAL-3; rows=1; date=current; through=share sh_01HZZZZZZZZZZZZZZZZZZZZZZZ",
                "surface=raw; id=AAL-4; rows=1; date=current; through=embed crm");
    }

    @Test
    void aModulesTypedReadIsOneLineThroughTheModule() {
        recorder.record(ANA, "raw", "aml-alert", "AAL-5", null, "2026-11-27", 1L);
        recorder.record(ANA, "search", null, null, "AMLAL where SCORE > 90", null, 3L);
        recorder.record(ANA, "raw", "aml-scenario", "SC-2", null, null, 1L);
        assertThat(written()).extracting(AuditLog.Event::detail).containsExactly(
                "surface=raw; id=AAL-5; rows=1; date=2026-11-27; through=module",
                "surface=search; query=AMLAL where SCORE > 90; rows=3; date=current; through=module");
    }
}
