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

import com.ash.drishtiplatform.api.kernel.security.Principal;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * The optional-externals boot of the direct profile (Sutra S3 h): GenUI and AI on, the direct profile chosen, and no provider file and no card. The server starts,
 * Ask is there but not available, and a question is answered "switched off" without a model call (no provider exists to be called).
 */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.rachana.hot-reload=false", "drishti.genui.enabled=true", "drishti.ai.enabled=true", "drishti.genui.ask.profile=direct",
        "drishti.ai.dir=${drishti.test.dir}/ai-none-${random.uuid}", "drishti.sources.plugins.demo.settings.ticking=false",
        "drishti.identity.database-url=jdbc:sqlite:${drishti.test.dir}/identity-${random.uuid}/identity.db"})
class GenUiAskDirectBootTest {

    @Autowired GenUiAsk ask;

    @Test
    void withNoProviderAndNoCardTheServerStartsAndAskIsSwitchedOff() {
        assertThat(ask.available()).isFalse();
        GenUiAsk.Answer a = ask.ask(new Principal("ann", List.of("analyst")), "show me the limits");
        assertThat(a.outcome()).isEqualTo("switched-off");
        assertThat(a.board()).isNull();
        assertThat(a.rounds()).isZero();
    }
}
