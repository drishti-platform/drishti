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
package com.ash.drishti.server.modules;

import com.ash.drishti.api.error.DrishtiException;
import com.ash.drishti.api.error.ErrorCode;
import com.ash.drishti.identity.AuditLog;
import com.ash.drishti.identity.SwitchLedger;
import com.ash.drishti.registry.AccessRegistry;
import com.ash.drishti.registry.ModuleGrants;
import com.ash.drishti.registry.ModuleManifest;
import com.ash.drishti.server.security.RoleCatalog;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import org.springframework.context.ApplicationEventPublisher;

/**
 * The one writer of a module's access rows (the i9f module model, section 3.1; MK-G10): rows of the switch ledger
 * {@code module:<id>:role:<role>} (on: granted; off: denied, which wins over the person's other roles) or {@code role:*} (everyone). A grant
 * also grants what the module requires (one row each, said in the audit line); the role must be one the role catalogue defines; every write is
 * audited ({@code module-grant} or {@code module-deny}) and told ({@code module.access.changed}). Called by Admin → Modules → Access
 * ({@link ModuleAdminController}) and by a hot add ({@link ModuleSets}, owner decision 1: administrators only unless the add says otherwise),
 * one way for both.
 */
public final class ModuleAccessRows {

    /**
     * What one write did.
     *
     * @param ids     the modules written (the module, then what a grant also granted)
     * @param role    the role ({@code *}: everyone)
     * @param granted on (granted) or off (denied)
     */
    public record Written(List<String> ids, String role, boolean granted) {
        public Written {
            ids = List.copyOf(ids);
        }
    }

    private final AccessRegistry registry;
    private final Supplier<SwitchLedger> ledger;
    private final AuditLog audit;
    private final Supplier<RoleCatalog> roles;
    private final Supplier<ApplicationEventPublisher> events;

    public ModuleAccessRows(AccessRegistry registry, Supplier<SwitchLedger> ledger, AuditLog audit, Supplier<RoleCatalog> roles,
            Supplier<ApplicationEventPublisher> events) {
        this.registry = registry;
        this.ledger = ledger == null ? () -> null : ledger;
        this.audit = audit;
        this.roles = roles == null ? () -> null : roles;
        this.events = events == null ? () -> null : events;
    }

    /** Whether a switch ledger stands behind this server (no ledger: nothing can be written). */
    public boolean available() {
        return ledger.get() != null;
    }

    /**
     * Writes who may use the module: the role's row (and, for a grant, the rows of what the module requires: from the registry, or for a module
     * it does not know yet, from {@code requires}, the ids its manifest requires), audited and told.
     *
     * @throws DrishtiException a role that is not {@code role:<role>} or {@code role:*}, or that the role catalogue does not define
     */
    public Written write(String module, String grantee, boolean granted, String reason, String actor, Collection<String> requires) {
        String id = ModuleManifest.norm(module);
        String g = grantee == null ? "" : grantee.strip();
        String role = g.startsWith(ModuleGrants.ROLE) ? g.substring(ModuleGrants.ROLE.length()).strip() : "";
        if (role.isEmpty()) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "the grantee is role:<role> or role:* (everyone)");
        }
        RoleCatalog known = roles.get();
        if (!"*".equals(role) && known != null && !known.get().contains(role)) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "no role '" + role + "' is defined here (Admin -> Roles)");
        }
        SwitchLedger l = ledger.get();
        if (l == null) {
            throw new IllegalStateException("the switch ledger is not available on this server: module access cannot be written here");
        }
        List<String> ids = granted ? closure(id, requires) : List.of(id);
        List<SwitchLedger.Change> rows = new ArrayList<>();
        for (String m : ids) {
            rows.add(new SwitchLedger.Change(SwitchLedger.MODULE, ModuleManifest.norm(m), ModuleGrants.grantee(role), granted));
        }
        l.set(rows, reason, actor);
        String also = ids.size() > 1 ? " | with what it requires: " + String.join(", ", ids.subList(1, ids.size())) : "";
        if (audit != null) {
            audit.record(actor, granted ? "module-grant" : "module-deny", "module/" + id, "role:" + role + " | " + reason + also);
        }
        ApplicationEventPublisher ev = events.get();
        if (ev != null) {
            ev.publishEvent(new ModuleAdminController.AccessChanged(id, "role:" + role, granted));
        }
        return new Written(ids, role, granted);
    }

    /**
     * The rows of a module just added (owner decision 1), written before it can serve and only when it has no role row yet (an administrator's
     * grants of an earlier install are kept): {@code admins} (the default) is {@code role:*} off, {@code everyone} {@code role:*} on, roles one
     * grant each. Answers what was written (empty: the module had rows already, or the server has no ledger).
     */
    public List<Written> entitleAdded(String module, String entitle, String reason, String actor, Collection<String> requires) {
        SwitchLedger l = ledger.get();
        String id = ModuleManifest.norm(module);
        if (l == null || l.entries().stream().anyMatch(e -> SwitchLedger.MODULE.equals(e.scope()) && id.equals(e.name()) && e.grantee() != null
                && e.grantee().startsWith(ModuleGrants.ROLE))) {
            return List.of();
        }
        String who = entitle == null || entitle.isBlank() ? "admins" : entitle.strip();
        String why = reason == null || reason.isBlank() ? "module add" : reason;
        RoleCatalog known = roles.get();
        if (known != null && !"admins".equals(who) && !"everyone".equals(who)) {      // every role checked before any row is written
            for (String role : who.split(",")) {
                if (!role.isBlank() && !known.get().contains(role.strip())) {
                    throw new DrishtiException(ErrorCode.BAD_REQUEST, "no role '" + role.strip() + "' is defined here (Admin -> Roles)");
                }
            }
        }
        List<Written> out = new ArrayList<>();
        switch (who) {
            case "admins" -> out.add(write(id, ModuleGrants.grantee("*"), false, why, actor, requires));
            case "everyone" -> out.add(write(id, ModuleGrants.grantee("*"), true, why, actor, requires));
            default -> {
                for (String role : who.split(",")) {
                    if (!role.isBlank()) {
                        out.add(write(id, ModuleGrants.grantee(role.strip()), true, why, actor, requires));
                    }
                }
            }
        }
        return out;
    }

    /**
     * Takes back the rows an add wrote (its module did not load): each grant is written off, so nothing the failed add opened stays open; a
     * deny stays (closed). Answers what was written.
     */
    public List<Written> takeBack(String module, List<Written> written, String reason, String actor) {
        List<Written> out = new ArrayList<>();
        for (Written w : written) {
            if (w.granted()) {
                out.add(write(module, ModuleGrants.grantee(w.role()), false, reason, actor, List.of()));
            }
        }
        return out;
    }

    private List<String> closure(String id, Collection<String> requires) {
        if (registry.module(id).isPresent() || requires == null || requires.isEmpty()) {
            return registry.grantClosure(id);
        }
        Set<String> out = new LinkedHashSet<>();
        out.add(id);
        for (String r : requires) {
            out.addAll(registry.grantClosure(r));
        }
        return List.copyOf(out);
    }
}
