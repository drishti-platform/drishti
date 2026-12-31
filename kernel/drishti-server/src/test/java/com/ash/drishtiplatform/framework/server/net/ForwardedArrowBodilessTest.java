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

import com.ash.drishtiplatform.framework.server.data.ArrowIpcWriter;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * A forwarded answer that has no body by its nature (to a {@code HEAD}, a {@code 204} or a {@code 205}) is passed back as the peer gave it,
 * whatever its content type; a body-carrying Arrow answer is passed only whole, else {@code 503 DRS-1032}.
 */
@Tag("kernel")
class ForwardedArrowBodilessTest {

    static final Map<String, List<String>> ARROW = Map.of("Content-Type", List.of(ArrowFraming.ARROW));

    @Test
    void aBodilessAnswerWithTheArrowTypeIsPassedAsItIs() throws Exception {
        MockHttpServletResponse head = new MockHttpServletResponse();
        ForwardedAnswers.write(head, "HEAD", 200, ARROW, new byte[0]);
        assertThat(head.getStatus()).isEqualTo(200);
        assertThat(head.getContentType()).isEqualTo(ArrowFraming.ARROW);
        for (int status : new int[] {204, 205}) {
            MockHttpServletResponse none = new MockHttpServletResponse();
            ForwardedAnswers.write(none, "GET", status, ARROW, new byte[0]);
            assertThat(none.getStatus()).as("status " + status).isEqualTo(status);
            assertThat(none.getContentAsByteArray()).isEmpty();
        }
    }

    @Test
    void aBodyCarryingArrowAnswerIsPassedOnlyWhole() throws Exception {
        byte[] whole = ArrowIpcWriter.write(List.of(new ArrowIpcWriter.Column("n", ArrowIpcWriter.Kind.INT64, new Object[] {1L, 2L, 3L})), 3);
        MockHttpServletResponse ok = new MockHttpServletResponse();
        ForwardedAnswers.write(ok, "GET", 200, ARROW, whole);
        assertThat(ok.getStatus()).isEqualTo(200);
        assertThat(ok.getContentAsByteArray()).isEqualTo(whole);
        for (byte[] cut : List.of(new byte[0], Arrays.copyOf(whole, whole.length - 8))) {
            MockHttpServletResponse r = new MockHttpServletResponse();
            ForwardedAnswers.write(r, "GET", 200, ARROW, cut);
            assertThat(r.getStatus()).as("an empty or cut body to a GET").isEqualTo(503);
            assertThat(r.getContentAsString()).contains("DRS-1032");
        }
    }
}
