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
package com.ash.drishtiplatform.framework.server.live.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("kernel")
class JsonFrameEncoderTest {

    @Test
    void writesTheSseEventWithItsSequenceToken() throws Exception {
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("t", "msg");
        d.put("epoch", "e1");
        d.put("seq", 7);
        d.put("rows", 2);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        FrameEncoder e = new JsonFrameEncoder(new ObjectMapper());
        e.write(d, out);
        assertThat(e.mediaType()).isEqualTo("text/event-stream");
        assertThat(out.toString(StandardCharsets.UTF_8)).isEqualTo("event:msg\nid:e1:7\ndata:{\"t\":\"msg\",\"epoch\":\"e1\",\"seq\":7,\"rows\":2}\n\n");
        out.reset();
        e.write(Map.of("t", "gap"), out);
        assertThat(out.toString(StandardCharsets.UTF_8)).startsWith("event:gap\ndata:").doesNotContain("id:");
    }
}
