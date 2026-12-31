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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.http.ResponseEntity;

/**
 * No cache or proxy keeps an answer of a confirmation or a submit (a submit may carry a value shown once, a confirmation a single-use token):
 * {@code Cache-Control: no-store} and {@code Pragma: no-cache} on every status of both, refusals included.
 */
@Tag("kernel")
class GenUiActionNoStoreTest {

    static final Principal CAL = new Principal("cal", List.of("analyst"));

    static void noStore(ResponseEntity<?> r) {
        assertThat(r.getHeaders().getCacheControl()).as(String.valueOf(r.getStatusCode())).isEqualTo("no-store");
        assertThat(r.getHeaders().getPragma()).isEqualTo("no-cache");
    }

    static Map<String, Object> answer(String outcome, String code) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("answer", Map.of("outcome", outcome));
        if (code != null) {
            m.put("code", code);
        }
        return m;
    }

    @Test
    void everyAnswerOfConfirmAndSubmitIsNoStore() {
        GenUiActions actions = Mockito.mock(GenUiActions.class);
        GenUiActionController c = new GenUiActionController(actions);
        Mockito.when(actions.confirm(Mockito.any(), Mockito.eq("ok"), Mockito.any())).thenReturn(Map.of("ok", true));
        Mockito.when(actions.confirm(Mockito.any(), Mockito.eq("bad"), Mockito.any())).thenReturn(Map.of("ok", false));
        noStore(c.confirm("ok", null, CAL));
        noStore(c.confirm("bad", null, CAL));
        Map<String, Integer> statuses = Map.of("sent", 202, "ACT-409", 409, "ACT-422", 422);
        Mockito.when(actions.submit(Mockito.any(), Mockito.eq("sent"), Mockito.any())).thenReturn(answer("sent", null));
        Mockito.when(actions.submit(Mockito.any(), Mockito.eq("ACT-409"), Mockito.any())).thenReturn(answer("refused", "ACT-409"));
        Mockito.when(actions.submit(Mockito.any(), Mockito.eq("ACT-422"), Mockito.any())).thenReturn(answer("refused", "ACT-422"));
        statuses.forEach((id, status) -> {
            ResponseEntity<Map<String, Object>> r = c.submit(id, null, CAL);
            assertThat(r.getStatusCode().value()).isEqualTo(status);
            noStore(r);
        });
        for (var e : List.of(new GenUiException(410, "ACT-410", "used"), new GenUiException(428, "ACT-428", "confirm first"))) {
            ResponseEntity<Map<String, Object>> r = c.refused(e);
            assertThat(r.getStatusCode().value()).isEqualTo(e.status());
            noStore(r);
        }
        noStore(c.unreadable());
    }
}
