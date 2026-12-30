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
package com.ash.drishtiplatform.framework.server.genui.tools;

import com.ash.drishtiplatform.framework.server.genui.GenUiAudit;
import com.ash.drishtiplatform.framework.server.genui.GenUiBoardView;
import com.ash.drishtiplatform.framework.server.genui.GenUiBoards;
import com.ash.drishtiplatform.framework.server.genui.GenUiCheck;
import com.ash.drishtiplatform.rachana.stream.StreamLimits;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The beans of the tools' routes: the Elements kinds the elements layer offers, and the server's framed streams. */
@Configuration
public class GenUiToolConfiguration {

    @Bean
    @ConditionalOnProperty(name = "drishti.genui.enabled", havingValue = "true")
    GenUiElements genUiElements(com.ash.drishtiplatform.framework.server.genui.GenUiElementsSource source) {
        return new GenUiElements(source);                   // the server's one Elements source, the compiler's too (review S15 R1 2.1)
    }

    @Bean
    @ConditionalOnProperty(name = "drishti.genui.enabled", havingValue = "true")
    GenUiStreams genUiStreams(GenUiCheck check, GenUiBoardView views, GenUiBoards boards, GenUiAudit audit,
            org.springframework.beans.factory.ObjectProvider<com.fasterxml.jackson.databind.ObjectMapper> json,
            @Value("${drishti.genui.streams.max-open:2}") int maxOpen, @Value("${drishti.genui.streams.quiet-seconds:30}") int quiet,
            @Value("${drishti.genui.streams.total-seconds:300}") int total, @Value("${drishti.ai.enabled:false}") boolean ai) {
        StreamLimits d = StreamLimits.DEFAULTS;
        StreamLimits host = new StreamLimits(d.maxPanels(), d.headChars(), d.panelChars(), GenUiCheck.MAX_BYTES, Math.max(5, quiet) * 1000L,
                Math.max(30, total) * 1000L, d.attempts());
        return new GenUiStreams(check, views, boards, audit, json.getIfAvailable(), host, maxOpen, ai, System::currentTimeMillis);
    }
}
