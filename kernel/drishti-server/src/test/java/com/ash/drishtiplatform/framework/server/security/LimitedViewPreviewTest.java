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
package com.ash.drishtiplatform.framework.server.security;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.server.analytics.host.mq.MqService;
import com.ash.drishtiplatform.framework.server.items.ItemAccess;
import com.ash.drishtiplatform.framework.server.items.ItemService;
import com.ash.drishtiplatform.framework.server.model.mq.ModelCatalog;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The owner of a model may look at it as another role. Whoever sees only some of a kind's records may not: the role's answer would hold the others. Nor
 * may whoever reads masked values masked: the role's answer would hold them in the clear.
 */
@Tag("kernel")
class LimitedViewPreviewTest {

    @Test
    void anotherRolesAnswerIsNeverAskedForAPersonWithALimitedView() throws Exception {
        Principal p = new Principal("u-owner", List.of("acme-only"));
        ModelCatalog.Found found = new ModelCatalog.Found(mock(com.ash.drishtiplatform.framework.server.model.mq.ModelView.class, org.mockito.Mockito.RETURNS_DEEP_STUBS), null);
        ModelCatalog catalog = mock(ModelCatalog.class);
        when(catalog.find(p, "m")).thenReturn(found);
        doThrow(new DrishtiException(ErrorCode.FORBIDDEN, Entitlements.limitedWords("task"))).when(catalog).requireNotLimited(p, found);
        ItemService items = mock(ItemService.class);
        when(items.has(any(), org.mockito.ArgumentMatchers.eq(ItemAccess.ADMIN))).thenReturn(true);
        MqService mq = mock(MqService.class);
        AuditLog audit = mock(AuditLog.class);

        assertThatThrownBy(() -> new com.ash.drishtiplatform.framework.server.analytics.items.mqhost.PreviewAsController(catalog, mq, items, audit, mock(Entitlements.class))
                .previewAs("m", new ObjectMapper().readTree("{\"role\":\"everything\"}"), p))
                .hasMessageContaining(Entitlements.limitedWords("task"));
        verifyNoInteractions(mq, audit);
    }

    @Test
    void anotherRolesAnswerIsNeverAskedForAPersonWhoseValuesAreMasked() throws Exception {
        Principal p = new Principal("u-owner", List.of("masked-author"));
        ModelCatalog.Found found = new ModelCatalog.Found(mock(com.ash.drishtiplatform.framework.server.model.mq.ModelView.class, org.mockito.Mockito.RETURNS_DEEP_STUBS), null);
        ModelCatalog catalog = mock(ModelCatalog.class);
        when(catalog.find(p, "m")).thenReturn(found);
        ItemService items = mock(ItemService.class);
        when(items.has(any(), org.mockito.ArgumentMatchers.eq(ItemAccess.ADMIN))).thenReturn(true);
        MqService mq = mock(MqService.class);
        AuditLog audit = mock(AuditLog.class);
        for (boolean[] power : new boolean[][] {{false, true}, {true, false}}) {        // no raw power; the site's own redaction applies to them
            Entitlements e = mock(Entitlements.class);
            when(e.rawPower(p)).thenReturn(power[0]);
            when(e.raw(p)).thenReturn(power[1]);
            assertThatThrownBy(() -> new com.ash.drishtiplatform.framework.server.analytics.items.mqhost.PreviewAsController(catalog, mq, items, audit, e)
                    .previewAs("m", new ObjectMapper().readTree("{\"role\":\"everything\"}"), p))
                    .hasMessageContaining("masked values are hidden from u-owner");
        }
        verifyNoInteractions(mq, audit);
    }
}
