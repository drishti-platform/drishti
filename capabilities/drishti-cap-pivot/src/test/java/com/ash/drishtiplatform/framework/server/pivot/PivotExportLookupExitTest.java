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
package com.ash.drishtiplatform.framework.server.pivot;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.server.data.InternalOnlyExits;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/** A pivot export of a lookup cache kind is refused in words, before anything is written, without the terms acknowledgement. */
@Tag("kernel")
class PivotExportLookupExitTest {

    @Test
    void anExportOfACacheKindIsRefusedBeforeTheResponseIsTouched() {
        PivotController c = Mockito.mock(PivotController.class, Mockito.CALLS_REAL_METHODS);
        c.exits(new InternalOnlyExits(false, List.of("lookup-news", "lookup-quote")));
        Map<String, Object> body = Map.of("view", Map.of("source", "lookup-quote", "rows", List.of("SYMBOL"), "values", List.of()), "format", "csv");
        Principal p = new Principal("ada", List.of("admin"));
        com.ash.drishtiplatform.api.analytics.preview.PivotView view = Mockito.mock(com.ash.drishtiplatform.api.analytics.preview.PivotView.class);
        Mockito.when(view.source()).thenReturn("lookup-quote");
        Mockito.doReturn(view).when(c).view(p, body);
        Mockito.doReturn(null).when(c).on(p);
        HttpServletResponse res = Mockito.mock(HttpServletResponse.class);
        assertThatThrownBy(() -> c.export(p, body, res)).isInstanceOf(DrishtiException.class)
                .hasMessageContaining("lookup-quote holds live lookup answers").hasMessageContaining("through a pivot export");
        Mockito.verifyNoInteractions(res);
    }
}
