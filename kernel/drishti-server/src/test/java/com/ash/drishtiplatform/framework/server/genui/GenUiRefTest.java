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

import com.ash.drishtiplatform.api.kernel.api.security.Principal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** {@code describe_data} carries a column's {@code ref} (the kind its values name) as the reader's source gave it, never for a masked column. */
@Tag("kernel")
class GenUiRefTest {

    @SuppressWarnings("unchecked")
    @Test
    void aColumnWithARefIsDescribedWithItAndAMaskedOneIsNot() {
        GenUiData data = who -> List.of(new GenUiData.Table("trade", "Trades", null, null, false, true, "trading", false, List.of(
                new GenUiData.Col("TRADE_ID", "text", null, null, false, null, new GenUiData.Ref("trade", null)),
                new GenUiData.Col("CPTY_NAME", "text", null, null, false, null, new GenUiData.Ref("counterparty", "CPTY")),
                new GenUiData.Col("CPTY", "text", null, null, true, null, new GenUiData.Ref("counterparty", null)),
                new GenUiData.Col("NOTIONAL", "decimal", null, null, false, null))));
        Map<String, Object> out = new GenUiTables(data, true).list(new Principal("ann", List.of("trader")), null, null, null);
        List<Map<String, Object>> cols = (List<Map<String, Object>>) ((Map<String, Object>) ((List<?>) out.get("tables")).get(0)).get("columns");
        assertThat(cols.get(0)).containsEntry("ref", Map.of("kind", "trade"));
        assertThat(cols.get(1)).containsEntry("ref", Map.of("kind", "counterparty", "id", "CPTY"));
        assertThat(cols.get(2)).doesNotContainKey("ref");
        assertThat(cols.get(3)).doesNotContainKey("ref");
    }
}
