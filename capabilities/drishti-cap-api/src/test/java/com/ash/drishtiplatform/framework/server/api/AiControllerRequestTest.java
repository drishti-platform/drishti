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

import com.ash.drishtiplatform.ai.api.ChatMessage;
import com.ash.drishtiplatform.ai.api.ChatRequest;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** {@code POST /api/v1/ai/chat} builds the AI layer's request as before the answer schema and the seed existed: neither is set, every other field is the body's. */
@Tag("kernel")
class AiControllerRequestTest {

    @Test
    void aChatBodyAsksForNoSchemaAndNoSeedAndKeepsEveryOtherField() {
        List<ChatMessage> msgs = List.of(ChatMessage.user("hello"));
        ChatRequest r = AiController.request(new AiController.ChatBody("p/m", "be brief", null, "hello", 0.2, 64, true, 10, "x"), msgs);
        assertThat(r.responseSchema()).isNull();
        assertThat(r.seed()).isNull();
        assertThat(r.model()).isEqualTo("p/m");
        assertThat(r.system()).isEqualTo("be brief");
        assertThat(r.messages()).isEqualTo(msgs);
        assertThat(r.tools()).isEmpty();
        assertThat(r.temperature()).isEqualTo(0.2);
        assertThat(r.maxTokens()).isEqualTo(64);
        assertThat(r.jsonMode()).isTrue();
        assertThat(r.timeout()).isEqualTo(Duration.ofSeconds(10));
    }

    @Test
    void theTimeoutIsThirtySecondsWhenUnsetAndHeldToOneToOneHundredTwenty() {
        List<ChatMessage> msgs = List.of(ChatMessage.user("hi"));
        assertThat(AiController.request(new AiController.ChatBody(null, null, null, "hi", null, null, null, null, null), msgs).timeout()).isEqualTo(Duration.ofSeconds(30));
        assertThat(AiController.request(new AiController.ChatBody(null, null, null, "hi", null, null, null, 999, null), msgs).timeout()).isEqualTo(Duration.ofSeconds(120));
        assertThat(AiController.request(new AiController.ChatBody(null, null, null, "hi", null, null, null, 0, null), msgs).timeout()).isEqualTo(Duration.ofSeconds(1));
        assertThat(AiController.request(new AiController.ChatBody(null, null, null, "hi", null, null, null, null, null), msgs).jsonMode()).isFalse();
    }
}
