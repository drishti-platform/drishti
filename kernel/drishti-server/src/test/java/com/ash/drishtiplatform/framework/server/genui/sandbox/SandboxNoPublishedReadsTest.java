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
package com.ash.drishtiplatform.framework.server.genui.sandbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.server.genui.GenUiData;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.framework.server.tables.TablesService;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/**
 * A code panel reads no published read through the bridge, not even an administrator's panel offered it: the rows of {@code kernel.audit},
 * {@code kernel.sessions} and {@code kernel.tokens} reach a page only through its host ({@code BR-403}); nothing is read from the tables.
 */
@Tag("kernel")
class SandboxNoPublishedReadsTest {

    static final Principal ADA = new Principal("ada", List.of("admin"));

    @Test
    void anAdministratorsCodePanelReadsNoPublishedRead() {
        Set<String> published = Set.of("kernel.audit", "kernel.sessions", "kernel.tokens");
        GenUiData offered = who -> published.stream()
                .map(t -> new GenUiData.Table(t, t, "", "key", true, false, "core", false, List.of(), null)).toList();
        TablesService tables = Mockito.mock(TablesService.class);
        SandboxData data = SandboxConfiguration.data(offered, tables, Mockito.mock(Entitlements.class),
                new SandboxReads(4, 1_000L, 100L, System::currentTimeMillis), published::contains);
        for (String t : published) {
            assertThatThrownBy(() -> data.read(ADA, Map.of("table", t), Map.of(), 0, 10)).as(t)
                    .isInstanceOfSatisfying(SandboxData.Refused.class, r -> assertThat(r.code()).isEqualTo("BR-403"));
        }
        Mockito.verifyNoInteractions(tables);
    }
}
