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

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.api.kernel.approvals.ApprovalSource;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.server.edit.ChangeRequests;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Service-action requests in the one Approvals queue (KV-D1 D1-7): the requests of {@link GenUiActionRequests} beside record changes, Sutra
 * proposals and the rest. Who sees one: its requester, and those who may decide it (one of the action's {@code approve-requires}, never the
 * requester). A decision goes through {@link GenUiActions#decideRequest}, which checks the request again with the requester's rights as they are
 * now before the handler runs. The diff lists the inputs by name and value as the request holds them (a request never holds a secret).
 */
public final class GenUiActionApprovals implements ApprovalSource {

    private final GenUiActions actions;
    private final GenUiActionRequests requests;
    private final Predicate<Principal> admin;

    public GenUiActionApprovals(GenUiActions actions, GenUiActionRequests requests, Predicate<Principal> admin) {
        this.actions = actions;
        this.requests = requests;
        this.admin = admin;
    }

    @Override
    public String kind() {
        return "action";
    }

    @Override
    public String group() {
        return "access";
    }

    @Override
    public String label() {
        return "Action request";
    }

    /** How many requests are read for each item answered (the filter by person runs after the read). */
    static final int READ_FACTOR = 10;

    @Override
    public List<Item> items(Principal p, int limit) {
        List<Item> out = new ArrayList<>();
        for (String state : List.of(ChangeRequests.AWAITING, ChangeRequests.REJECTED)) {
            // read past the others' requests: the person's own and those they decide are filtered here, so read a fixed multiple
            for (GenUiActionRequests.Request r : requests.list(state, null, null, Math.min(1_000, Math.max(1, limit) * READ_FACTOR))) {
                boolean mine = r.by().equals(p.user());
                boolean decider = !mine && actions.mayDecideRequest(p, r.action());
                if (mine || decider) {
                    out.add(item(r, p, decider));
                }
            }
        }
        return out.size() > limit ? out.subList(0, limit) : out;
    }

    private Item item(GenUiActionRequests.Request r, Principal p, boolean decider) {
        boolean mine = r.by().equals(p.user());
        String status = r.waiting() ? PENDING : r.state();
        String stage = r.needed() > 1 ? r.approvals().size() + " of " + r.needed() + " approvals" : null;
        String title = r.action() + (r.entity() == null ? "" : " for " + r.entity());
        return new Item(kind(), r.id(), title, r.by(), r.at(), status, r.reason(), null, decider && r.waiting(), mine,
                r.waiting() && (mine || admin.test(p)), "/admin/approvals", r.decidedBy(), r.decidedAt(), stage);
    }

    @Override
    public Detail detail(String id, Principal p) {
        GenUiActionRequests.Request r = requests.get(id).orElseThrow(() -> new DrishtiException(ErrorCode.PROPOSAL_NOT_FOUND, "no such request"));
        boolean mine = r.by().equals(p.user());
        boolean decider = !mine && actions.mayDecideRequest(p, r.action());
        if (!mine && !decider) {
            throw new DrishtiException(ErrorCode.PROPOSAL_NOT_FOUND, "no such request");
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        r.input().forEach((k, v) -> rows.add(ApprovalSource.row(k, null, v)));
        List<String> effect = List.of("When approved, the action " + r.action() + " runs as " + r.by() + ", checked again with their rights as they are then");
        List<String> rules = List.of("One of the action's approver roles decides; never the person who asked (four eyes, whatever the policy)",
                "A reason is required to reject", "A request that no longer holds when it is decided is closed, not run");
        Map<String, Object> facts = new LinkedHashMap<>();
        facts.put("action", r.action());
        facts.put("module", r.module());
        facts.put("approvals", r.approvals().size());
        facts.put("needed", r.needed());
        if (r.stateReason() != null) {
            facts.put("decision", r.stateReason());
        }
        return new Detail(item(r, p, decider), ApprovalSource.fieldDiff(rows), effect, rules, facts);
    }

    @Override
    public Item decide(String id, String action, String comment, Map<String, Object> params, Principal p) {
        GenUiActionRequests.Request r;
        try {
            r = actions.decideRequest(p, id, action, comment, admin.test(p));
        } catch (GenUiException e) {
            throw new DrishtiException(e.status() == 404 ? ErrorCode.PROPOSAL_NOT_FOUND : e.status() == 403 ? ErrorCode.FORBIDDEN
                    : e.status() == 409 ? ErrorCode.PROPOSAL_CONFLICT : ErrorCode.BAD_REQUEST, e.code() + ": " + e.getMessage());
        }
        return item(r, p, false);
    }
}
