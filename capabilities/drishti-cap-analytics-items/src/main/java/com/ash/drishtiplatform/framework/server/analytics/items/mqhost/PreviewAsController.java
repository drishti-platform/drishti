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
package com.ash.drishtiplatform.framework.server.analytics.items.mqhost;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.server.analytics.host.mq.MqService;
import com.ash.drishtiplatform.framework.server.items.ItemAccess;
import com.ash.drishtiplatform.framework.server.items.ItemService;
import com.ash.drishtiplatform.framework.server.model.mq.ModelCatalog;
import com.ash.drishtiplatform.framework.server.model.mq.MqBound;
import com.ash.drishtiplatform.framework.server.model.mq.MqException;
import com.ash.drishtiplatform.framework.server.model.mq.MqParser;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Preview as a role (docs/guides/API_REFERENCE.md "Models"; the model designer's *Preview as a role*): {@code POST /bi/models/{ref}/preview-as} with
 * {@code {role, query?}} answers a model query as a reader holding only that role would get it: the role's catalogue access to the model, its row rules,
 * its masks (the role's raw power) and its hidden fields. No user attributes are assumed, so a rule on {@code user.desks} gives no rows. Only a bi-admin or
 * the model's owner may ask, and every preview is audited ({@code bi-model-preview-as}), because it shows answers the asker's own role may not. The asker
 * sees every record and every value themselves: one with a limited view or with masks may not ask, for the role's answer would hold what they may not see.
 */
@RestController
@RequestMapping("/api/v1/bi")
public class PreviewAsController {

    private static final Pattern ROLE = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_.-]{0,63}");

    private final ModelCatalog catalog;
    private final MqService mq;
    private final ItemService bi;
    private final AuditLog audit;
    private final Entitlements entitlements;

    public PreviewAsController(ModelCatalog catalog, MqService mq, ItemService bi, AuditLog audit, Entitlements entitlements) {
        this.catalog = catalog;
        this.mq = mq;
        this.bi = bi;
        this.audit = audit;
        this.entitlements = entitlements;
    }

    @PostMapping("/models/{ref}/preview-as")
    public Map<String, Object> previewAs(@PathVariable String ref, @RequestBody JsonNode body, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        bi.requirePower(p, ItemAccess.BI);
        String role = body == null ? "" : body.path("role").asText("");
        if (!ROLE.matcher(role).matches()) {
            throw new MqException(MqException.Problem.of("DRS-9127", "role", "the role to preview as (a role name)"));
        }
        ModelCatalog.Found mine = catalog.find(p, ref);                         // the asker reads the model themselves
        String owner = mine.item() != null ? mine.item().owner() : mine.view().def().owner();
        if (!bi.has(p, ItemAccess.ADMIN) && !p.user().equals(owner)) {
            throw new DrishtiException(ErrorCode.BI_FORBIDDEN, "only a bi-admin or the model's owner (" + (owner == null || owner.isBlank() ? "none" : owner)
                    + ") may preview it as another role");
        }
        catalog.requireNotLimited(p, mine);                                     // the role's answer may hold records a row rule hides from the asker
        if (!entitlements.rawPower(p) || !entitlements.raw(p)) {               // ... and values a mask hides from them
            throw new DrishtiException(ErrorCode.BI_FORBIDDEN, "preview as a role is for a person who sees every value: masked values are hidden from "
                    + p.user() + ", and the role's answer may hold them");
        }
        JsonNode q = body.path("query");
        ObjectNode query = q.isObject() ? ((ObjectNode) q).deepCopy() : com.fasterxml.jackson.databind.node.JsonNodeFactory.instance.objectNode();
        query.put("mq", 1);
        query.put("model", ref);
        if (!query.has("select")) {
            query.putObject("select").putArray("measures");
        }
        Principal as = new Principal("preview-as:" + role, List.of(role));
        audit.record(p.user(), "bi-model-preview-as", mine.view().id(), "as role " + role);
        Map<String, Object> out;
        try {
            // a published model as the role reads it (their read on it included); a draft, which only its owner reads, as the owner sees it with the role's rules
            MqBound b = mine.item() != null && !mine.item().isPublished() ? catalog.bound(as, mine) : catalog.bind(as, ref);
            out = new LinkedHashMap<>(mq.ask(b, MqParser.parse(query), false).body());
        } catch (MqException e) {
            out = new LinkedHashMap<>();                                       // what the role would be told: shown, never the asker's own answer instead
            out.put("refused", e.problems().stream().map(x -> Map.of("code", x.code(), "path", x.path(), "message", x.detail())).toList());
            out.put("columns", List.of());
            out.put("rows", List.of());
        }
        out.put("previewAs", Map.of("role", role, "attributes", "none (a rule on user.* gives no rows)", "by", p.user()));
        return out;
    }
}
