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
package com.ash.drishtiplatform.framework.server.genui;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.api.kernel.preview.ReadContract;
import com.ash.drishtiplatform.api.kernel.preview.ReadProvider;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.identity.AccessLog;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

/**
 * Published reads (KV-D1 D1-8: a provider SPI, not a virtual table) answer only what is declared, as the person, masks applied; and RGK-230: a
 * generated page feeds a secret input only from a password field of the form that submits it.
 */
@Tag("kernel")
class GenUiReadsAndSecretRuleTest {

    static final Principal ADA = new Principal("ada", List.of("admin"));
    static final Principal CAL = new Principal("cal", List.of("analyst"));

    static final ReadContract USERS = ReadContract.listOf(new Yaml().load("""
            - name: users
              title: Users
              key: username
              requires: [admin]
              provider: test.users
              search: [username]
              columns:
                username: {type: text}
                email: {type: text, mask: pii}
                enabled: {type: boolean}
            """), "test").get(0);

    final List<AccessLog.Event> events = new CopyOnWriteArrayList<>();
    final List<ReadProvider.Query> asked = new ArrayList<>();
    final ReadProvider provider = new ReadProvider() {
        @Override public String id() { return "test.users"; }

        @Override
        public Page rows(Principal who, ReadContract read, Query q) {
            asked.add(q);
            return new Page(List.of(Map.of("username", "eve", "email", "eve@example.org", "enabled", true, "hash", "never")), 1, "v1");
        }
    };
    final GenUiReads reads = new GenUiReads(() -> List.of(new GenUiReads.Declared("core", "kernel.users", USERS)),
            id -> id.equals("test.users") ? Optional.of(provider) : Optional.empty(), (p, m) -> true, (p, mask) -> "pii".equals(mask) && p.user().equals("ada"),
            new GenUiAudit(events::add, events::add, () -> Instant.EPOCH));

    @Test
    void aReadIsOfferedOnlyToWhomItMayServeAndJoinsDescribeData() {
        assertThat(reads.tables(ADA)).extracting(GenUiData.Table::name).containsExactly("kernel.users");
        assertThat(reads.tables(CAL)).isEmpty();
        assertThatThrownBy(() -> reads.page(CAL, "kernel.users", Map.of())).satisfies(t -> assertThat(((GenUiException) t).code()).isEqualTo("ACT-404"));
    }

    @Test
    void aWindowAnswersDeclaredColumnsOnlyWithMasksApplied() {
        Map<String, Object> page = reads.page(ADA, "kernel.users", Map.of("size", "10", "sort", "-username", "filter.enabled", "true", "q", "ev"));
        @SuppressWarnings("unchecked")
        Map<String, Object> row = ((List<Map<String, Object>>) page.get("rows")).get(0);
        assertThat(row).containsEntry("username", "eve").doesNotContainKey("hash").doesNotContainValue("eve@example.org");
        assertThat(page).containsEntry("total", 1L).containsEntry("version", "v1");
        ReadProvider.Query q = asked.get(0);
        assertThat(q.size()).isEqualTo(10);
        assertThat(q.sort()).containsExactly(new ReadProvider.Sort("username", true));
        assertThat(q.filters()).containsKey("enabled");
        assertThat(q.search()).isEqualTo("ev");
        assertThat(String.valueOf(events)).contains("genui.read").doesNotContain("eve@example.org");
    }

    @Test
    void anythingNotDeclaredIsRefused() {
        for (Map<String, String> bad : List.of(Map.of("sort", "hash"), Map.of("filter.hash", "x"), Map.of("size", "501"), Map.of("size", "0"),
                Map.of("colour", "red"))) {
            assertThatThrownBy(() -> reads.page(ADA, "kernel.users", bad)).as(bad.toString())
                    .satisfies(t -> assertThat(((GenUiException) t).code()).isEqualTo("ACT-400"));
        }
        assertThat(asked).isEmpty();
    }

    static Object page(String yaml) {
        return new Yaml().load(yaml);
    }

    static final Map<String, List<String>> SECRETS = Map.of("kernel.users.reset-password", List.of("password"));

    @Test
    void aSecretComesOnlyFromAPasswordFieldOfTheSubmittingForm() {
        Object good = page("""
                panels:
                  - id: reset
                    kind: form
                    form: {fields: [{id: who, type: text}, {id: pw, type: password}]}
                    on:
                      submit: {host: kernel.users.reset-password, with: {username: event.who, password: event.pw}}
                """);
        assertThat(GenUiSecretInputRule.check("pages/a.sutra.yaml", good, SECRETS)).isEmpty();
        Object textField = page("""
                panels:
                  - id: reset
                    kind: form
                    form: {fields: [{id: who, type: text}, {id: pw, type: text}]}
                    on:
                      submit: {host: kernel.users.reset-password, with: {username: event.who, password: event.pw}}
                """);
        Object literal = page("""
                panels:
                  - id: reset
                    kind: form
                    form: {fields: [{id: pw, type: password}]}
                    on:
                      submit: {host: kernel.users.reset-password, with: {password: "Hunter2-literal"}}
                """);
        Object click = page("""
                panels:
                  - id: grid
                    kind: grid
                    on:
                      click: {host: kernel.users.reset-password, with: {password: event.pw}}
                """);
        Object formAction = page("""
                panels:
                  - id: reset
                    kind: form
                    form: {fields: [{id: pw, type: password}]}
                    action: kernel.users.reset-password
                """);
        for (Object bad : List.of(textField, literal, click, formAction)) {
            assertThat(GenUiSecretInputRule.check("pages/a.sutra.yaml", bad, SECRETS)).as(String.valueOf(bad))
                    .extracting(GenUiAppFolder.Problem::code).containsExactly("RGK-230");
        }
        assertThat(GenUiSecretInputRule.check("pages/a.sutra.yaml", click, Map.of())).as("no secret action installed").isEmpty();
    }
}
