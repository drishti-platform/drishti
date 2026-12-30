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
package com.ash.drishtiplatform.framework.server.edit;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.rachana.model.Form;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * {@code save.stamp} as the handler writes it (C-2, review 4.8): who approved, when, and the status an approval gives, all from the change
 * and the form, never from a client; nothing for a change released without approvals.
 */
@Tag("kernel")
class EditStampTest {

    private static List<EditableFields.Rule> rules(Map<String, Object> stamp) {
        Map<String, Object> raw = Map.of("key", "limit_id", "edit", "beside", "fields", List.of(Map.of("id", "limit_id", "bind", "LIMIT_ID", "readonly", true),
                Map.of("id", "limit", "bind", "LIMIT", "type", "number")), "save", Map.of("target", "owned", "approval", "one", "stamp", stamp));
        assertThat(Form.problems(raw)).isEmpty();
        Form f = Form.fromOption(raw).orElseThrow();
        return List.of(new EditableFields.Rule("limit", null, "limits", "desk", null, f, f.fields().get(1)));
    }

    private static Change change(List<Change.Approval> approvedBy) {
        return new Change("chg-1", "limit:L1", "limit", "L1", LocalDate.of(2026, 12, 29), List.of(new Change.Item("$.LIMIT", 10, 12)), null, "owned",
                null, null, Map.of(), "temp raise", "asha", Instant.parse("2026-12-29T10:00:00Z"), 1, Map.of(), false, approvedBy);
    }

    @Test
    void theStampWritesWhoWhenAndTheApprovedStatus() {
        List<Change.Item> got = EditHandler.stamps(change(List.of(new Change.Approval("kim", Instant.parse("2026-12-29T10:05:00Z")),
                new Change.Approval("ravi", Instant.parse("2026-12-29T10:07:00Z")))), rules(Map.of("by", "APPROVED_BY", "at", "APPROVED_AT",
                "status", Map.of("field", "STATUS", "value", "APPROVED"))));
        assertThat(got).containsExactly(new Change.Item("$.APPROVED_BY", null, "kim, ravi"), new Change.Item("$.APPROVED_AT", null, "2026-12-29T10:07:00Z"),
                new Change.Item("$.STATUS", null, "APPROVED"));
    }

    @Test
    void aChangeReleasedWithoutApprovalsIsNotStamped() {
        assertThat(EditHandler.stamps(change(List.of()), rules(Map.of("status", Map.of("field", "STATUS", "value", "APPROVED"))))).isEmpty();
    }
}
