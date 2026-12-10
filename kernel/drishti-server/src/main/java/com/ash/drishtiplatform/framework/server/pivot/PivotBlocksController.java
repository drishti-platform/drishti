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

import com.ash.drishtiplatform.framework.server.analytics.host.pivot.PivotInline;
import com.ash.drishtiplatform.framework.server.analytics.host.pivot.BlockForm;
import com.ash.drishtiplatform.framework.server.analytics.host.pivot.QueryForms;
import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.api.analytics.preview.Viewer;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.server.data.ArrowAnswers;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code POST /api/v1/pivot/blocks}: the grid's server-side block request answered by the pivot engine ({@link BlockForm}), JSON or, with
 * {@code Accept: application/vnd.apache.arrow.stream}, an Arrow stream ({@link ArrowAnswers}: the block's rows are the record batch, the
 * rest of the answer rides in the schema's metadata). Audited as {@code pivot.blocks}, never with values.
 */
@RestController
@RequestMapping("/api/v1/pivot")
public class PivotBlocksController {

    private final PivotInline door;
    private final QueryForms forms;
    private final AuditLog audit;

    public PivotBlocksController(PivotInline door, QueryForms forms, AuditLog audit) {
        this.door = door;
        this.forms = forms;
        this.audit = audit;
    }

    @PostMapping("/blocks")
    public ResponseEntity<Object> blocks(@RequestAttribute(Principal.ATTRIBUTE) Principal p, @RequestBody Map<String, Object> body,
            @RequestHeader(value = "Accept", required = false) String accept) {
        Viewer v = door.on(p);
        Map<String, Object> answer = forms.get(BlockForm.FORM).answer(v, body);
        audit.record(p.user(), "pivot.blocks", String.valueOf(body.get("source")), "level=" + answer.get("level") + "; kind=" + answer.get("kind")
                + "; groups=" + body.get("rowGroupCols") + "; rows=" + answer.get("startRow") + "+" + ((List<?>) answer.get("rows")).size() + "; rowCount="
                + answer.get("rowCount") + "; filters=" + (body.get("filterModel") instanceof Map<?, ?> m ? m.keySet() : List.of()));
        return ArrowAnswers.negotiate(accept, answer, "records", "rows");
    }
}
