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
package com.ash.drishtiplatform.framework.server.modules;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.api.kernel.api.approvals.ApprovalSource;
import com.ash.drishtiplatform.api.kernel.api.security.Principal;
import com.ash.drishtiplatform.framework.server.modules.ModuleSetProposals.Proposal;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import org.springframework.stereotype.Component;

/**
 * Module add and remove proposals in the Approvals queue (kind {@code module}, group {@code access}): on a production installation a second
 * administrator who holds {@code modules:install} decides, never the maker. Approving runs the change through the one
 * {@link ModuleSetService}; a refusal there is thrown and the proposal keeps waiting.
 */
@Component
public class ModuleApprovals implements ApprovalSource {

    private final ModuleSetCoordinator coordinator;
    private final Predicate<Principal> mayDecide;

    @org.springframework.beans.factory.annotation.Autowired
    public ModuleApprovals(ModuleSetCoordinator coordinator, Entitlements entitlements) {
        this(coordinator, p -> entitlements.isAdmin(p) && entitlements.holds(p, ModuleSetCoordinator.PERMISSION));
    }

    /** @param mayDecide who holds the right to decide a module proposal (an administrator with {@code modules:install}) */
    ModuleApprovals(ModuleSetCoordinator coordinator, Predicate<Principal> mayDecide) {
        this.coordinator = coordinator;
        this.mayDecide = mayDecide;
    }

    @Override
    public String kind() {
        return "module";
    }

    @Override
    public String group() {
        return "access";
    }

    @Override
    public String label() {
        return "Module";
    }

    private boolean decider(Principal p) {
        return mayDecide.test(p);
    }

    @Override
    public List<Item> items(Principal p, int limit) {
        boolean may = decider(p);
        List<Item> out = new ArrayList<>();
        List<Proposal> all = new ArrayList<>(coordinator.proposals());
        java.util.Collections.reverse(all);                                    // newest first
        for (Proposal x : all) {
            if (out.size() >= limit) {
                break;
            }
            if (may || x.proposedBy().equals(p.user())) {
                out.add(item(x, p, may));
            }
        }
        return out;
    }

    private Item item(Proposal x, Principal p, boolean may) {
        boolean mine = x.proposedBy().equals(p.user());
        String title = ("add".equals(x.action()) ? "Add " : "Remove ") + x.module() + (x.version() == null ? "" : " " + x.version());
        return new Item(kind(), x.id(), title, x.proposedBy(), Instant.parse(x.proposedAt()), x.state(), x.reason(), null,
                x.pending() && may && !mine, mine, x.pending() && mine, "/admin/modules", x.decidedBy(),
                x.decidedAt() == null ? null : Instant.parse(x.decidedAt()), null);
    }

    @Override
    public Detail detail(String id, Principal p) {
        Proposal x = coordinator.proposal(id);
        boolean may = decider(p);
        if (x == null || !(may || x.proposedBy().equals(p.user()))) {
            throw new DrishtiException(ErrorCode.PROPOSAL_NOT_FOUND, "no module proposal '" + id + "' for you");
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        if ("add".equals(x.action())) {
            rows.add(ApprovalSource.row("installed", false, true));
            rows.add(ApprovalSource.row("version", null, x.version()));
            rows.add(ApprovalSource.row("entitled", null, x.entitle()));
        } else {
            rows.add(ApprovalSource.row("installed", true, false));
        }
        List<String> effect = new ArrayList<>();
        effect.add("add".equals(x.action()) ? x.module() + " is staged on every node and then loaded; until roles are granted only administrators see it"
                : x.module() + " is taken off, drained and unloaded on every node; its data, bindings and saved work stay");
        List<String> rules = List.of("An administrator who holds modules:install decides; never the person who proposed it (four eyes)",
                "A reason is required to reject", "Approving runs the change through the module set service; if the server cannot do it yet, the "
                        + "proposal keeps waiting and the refusal says why");
        Map<String, Object> facts = new LinkedHashMap<>();
        facts.put("action", x.action());
        facts.put("module", x.module());
        if (x.file() != null) {
            facts.put("file", x.file());
        }
        return new Detail(item(x, p, may), ApprovalSource.fieldDiff(rows), effect, rules, facts);
    }

    @Override
    public Item decide(String id, String action, String comment, Map<String, Object> params, Principal p) {
        Proposal done = switch (action) {
            case "approve", "reject" -> {
                if (!decider(p)) {
                    throw new DrishtiException(ErrorCode.FORBIDDEN, p.user() + " does not hold the permission " + ModuleSetCoordinator.PERMISSION
                            + " (Admin -> Roles: a role with it)");
                }
                yield coordinator.decide(id, "approve".equals(action), comment, p.user());
            }
            case "withdraw" -> coordinator.withdraw(id, p.user());
            default -> throw new DrishtiException(ErrorCode.BAD_REQUEST, "a module proposal is approved, rejected or withdrawn");
        };
        return item(done, p, decider(p));
    }
}
