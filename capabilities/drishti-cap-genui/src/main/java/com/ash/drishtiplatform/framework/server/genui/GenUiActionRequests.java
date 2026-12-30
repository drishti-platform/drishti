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

import com.ash.drishtiplatform.framework.server.edit.Change;
import com.ash.drishtiplatform.framework.server.edit.ChangeRequests;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Service-action requests that wait for approval (KV-D1 D1-7), kept as entries of the <b>existing</b> approvals queue of the write-back front
 * door: the change store {@link ChangeRequests} (table {@code drishti_edit_request}), no second table. An entry is a {@link Change} of the
 * reserved kind {@value #KIND} (no record kind can carry the {@code @}): entity = the handler's subject ({@code alice}), target = the action
 * id, command = the handler id, params = the checked inputs (a contract with a {@code secret} input never waits, so none is kept), origin =
 * the module. The front door's own lists and decisions leave this kind alone; the approvals queue shows it through {@link GenUiActionApprovals}.
 */
public final class GenUiActionRequests {

    /** The kind of an action request in the change store. */
    public static final String KIND = com.ash.drishtiplatform.framework.server.edit.EditService.ACTION_REQUEST;

    private static final SecureRandom RANDOM = new SecureRandom();

    /** One request as the queue holds it. */
    public record Request(String id, String action, String handler, String module, String entity, Map<String, Object> input, String reason, String by,
            Instant at, String state, int needed, List<ChangeRequests.Approval> approvals, String decidedBy, Instant decidedAt, String stateReason,
            List<String> subjects) {

        /** Whether it still waits. */
        public boolean waiting() {
            return ChangeRequests.AWAITING.equals(state);
        }
    }

    private final ChangeRequests store;

    public GenUiActionRequests(ChangeRequests store) {
        this.store = store;
    }

    /** Keeps a request about one subject (its entity); answers its id. */
    public String add(String action, String handler, String module, String entity, Map<String, Object> input, String reason, String by, int needed) {
        return add(action, handler, module, entity, entity == null || entity.isBlank() ? List.of() : List.of(entity), input, reason, by, needed);
    }

    /**
     * Keeps a request that waits for {@code needed} approvals, with everyone it changes ({@code subjects}: kept with it, so one waiting request
     * per user holds for a batch too, and none of them approves it); answers its id.
     */
    public String add(String action, String handler, String module, String entity, List<String> subjects, Map<String, Object> input, String reason,
            String by, int needed) {
        byte[] raw = new byte[8];
        RANDOM.nextBytes(raw);
        String id = "a-" + HexFormat.of().formatHex(raw);
        String subject = entity == null || entity.isBlank() ? "-" : entity;
        Change c = new Change(id, Change.keyOf(KIND, subject), KIND, subject, null, List.of(), null, action, null, handler, input, reason, by,
                Instant.now(), needed, Map.of("module", module, "action", action, "subjects", String.join(",", subjects)), false);
        store.add(c, needed);
        return id;
    }

    /** One request (any state), or empty when there is none of this kind by that id. */
    public Optional<Request> get(String id) {
        return store.get(id).filter(r -> KIND.equals(r.change().kind())).map(GenUiActionRequests::of);
    }

    /** Requests, newest first: in a state (null: every state), of an action (null: any), about an entity (null: any). */
    public List<Request> list(String state, String action, String entity, int limit) {
        List<Request> out = new ArrayList<>();
        for (ChangeRequests.Request r : store.list(state, KIND, entity, Math.max(limit, 1) * (action == null ? 1 : 4))) {
            if (action == null || action.equals(r.change().target())) {
                out.add(of(r));
            }
            if (out.size() >= limit) {
                break;
            }
        }
        return out;
    }

    /** Keeps on an approved request why its change was not made (its state stays {@code approved}: the approvals were given). */
    public boolean notApplied(String id, String words) {
        return store.annotate(id, ChangeRequests.APPROVED, words);
    }

    /** Records one approval (compare-and-set); answers the request as it is now. */
    public Optional<Request> approve(String id, String by, String note) {
        return store.approve(id, by, note, Instant.now()).map(GenUiActionRequests::of);
    }

    /** Rejects or withdraws a waiting request (compare-and-set); false when it no longer waits. */
    public boolean decide(String id, String state, String by, String reason) {
        return store.decide(id, state, by, reason, Instant.now());
    }

    /** The subjects kept with a request (user names carry no comma); its entity for a request kept before subjects were. */
    private static List<String> subjects(Change c) {
        String kept = c.origin("subjects");
        if (kept == null) {
            return "-".equals(c.entity()) ? List.of() : List.of(c.entity());
        }
        return kept.isBlank() ? List.of() : List.of(kept.split(","));
    }

    private static Request of(ChangeRequests.Request r) {
        Change c = r.change();
        Map<String, Object> input = new LinkedHashMap<>(c.params());
        return new Request(c.id(), c.target(), c.command(), c.origin("module"), "-".equals(c.entity()) ? null : c.entity(), input, c.reason(), r.by(),
                r.submittedAt(), r.state(), r.needed(), r.approvals(), r.decidedBy(), r.decidedAt(), r.reason(), subjects(c));
    }
}
