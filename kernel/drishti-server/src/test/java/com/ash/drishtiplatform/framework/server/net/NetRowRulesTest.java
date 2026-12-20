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
package com.ash.drishtiplatform.framework.server.net;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.net.security.OnBehalfOf;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

/**
 * What a node gives another node for a person (KERNEL_AND_MODULES.md section 19.10): the person's row rule holds on the node that reads the
 * records too, so a record it hides leaves by none of the peer routes.
 */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.rachana.hot-reload=false", "drishti.sources.plugins.demo.settings.ticking=false", "drishti.packs.enabled=workplan",
        "drishti.security.enabled=true", "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long",
        "drishti.identity.database-url=jdbc:sqlite:${drishti.test.dir}/netrows-${random.uuid}.db",
        "drishti.security.roles.everything.kinds[0]=*", "drishti.security.roles.everything.raw=true",
        "drishti.security.roles.acme-only.kinds[0]=*", "drishti.security.roles.acme-only.raw=true",
        "drishti.security.roles.acme-only.rows.task=VENDOR = 'VND-ACME'"})
@AutoConfigureMockMvc(addFilters = false)
class NetRowRulesTest {

    @Autowired MockMvc mvc;

    private String as(String role, String path) throws Exception {
        String user = "u-" + role;
        return mvc.perform(get(path).requestAttr(Principal.ATTRIBUTE, new Principal(user, List.of(role))).requestAttr(NetCallFilter.PEER, "n-other-node")
                .requestAttr(NetCallFilter.CLAIMS, new OnBehalfOf.Claims(user, List.of(role), null, "n-other-node", "r", "n", System.currentTimeMillis() + 30_000)))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/v1/net/fetch/task/TSK-1002", "/api/v1/net/list/task", "/api/v1/net/search?q=TSK"})
    void aRecordTheRuleHidesIsNotGivenToAnotherNode(String path) throws Exception {
        assertThat(as("everything", path)).as("the control").contains("TSK-1002");
        assertThat(as("acme-only", path)).doesNotContain("VND-BRIGHT").doesNotContain("BUGFIX");
    }
}
