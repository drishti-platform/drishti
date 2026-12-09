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
package com.ash.drishtiplatform.framework.server.live;

import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.api.kernel.api.security.Principal;
import java.util.Map;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code POST /api/v1/rdp/tables/{table}/detail}: a chart's level of detail of a table, {@code {form: m4 | bins, x, y?, from?, to?,
 * buckets? | bins?, filterModel?, quickFilter?, date?}} ({@link com.ash.drishtiplatform.framework.server.live.api.Detail}). The module that holds the
 * table answers ({@link DetailForms}); rights and masks are applied to the rows before any binning. Audited as {@code live.detail}.
 */
@RestController
@RequestMapping(LiveTablesController.BASE)
public class LiveDetailController {

    private final DetailForms forms;
    private final AuditLog audit;

    public LiveDetailController(DetailForms forms, AuditLog audit) {
        this.forms = forms;
        this.audit = audit;
    }

    @PostMapping("/tables/{table}/detail")
    public Map<String, Object> detail(@PathVariable String table, @RequestBody Map<String, Object> body,
            @RequestAttribute(Principal.ATTRIBUTE) Principal person) {
        Map<String, Object> a = forms.answer(table, body, person);
        audit.record(person.user(), "live.detail", table, "form=" + a.get("form") + "; x=" + a.get("x") + "; y=" + a.get("y") + "; rows=" + a.get("rows"));
        return a;
    }
}
