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
import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.identity.SwitchLedger;
import com.ash.drishtiplatform.framework.registry.AccessRegistry;
import com.ash.drishtiplatform.framework.registry.ModuleGrants;
import com.ash.drishtiplatform.framework.registry.ModuleManifest;
import com.ash.drishtiplatform.framework.server.security.RoleCatalog;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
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
     * @param earlier each written module's row of this role as it was before the write (on or off); a module not named had no row
     */
    public record Written(List<String> ids, String role, boolean granted, Map<String, Boolean> earlier) {
        public Written {
            ids = List.copyOf(ids);
            earlier = Map.copyOf(earlier);
        }
    }

    private final AccessRegistry registry;
    private final Supplier<SwitchLedger> ledger;
    private final AuditLog audit;
    private final Supplier<RoleCatalog> roles;
    private final Supplier<ApplicationEventPublisher> events;
    private volatile Supplier<String> entitlementDefault = () -> "open";
    private volatile RequiredModules required;

    public ModuleAccessRows(AccessRegistry registry, Supplier<SwitchLedger> ledger, AuditLog audit, Supplier<RoleCatalog> roles,
            Supplier<ApplicationEventPublisher> events) {
        this.registry = registry;
        this.ledger = ledger == null ? () -> null : ledger;
        this.audit = audit;
        this.roles = roles == null ? () -> null : roles;
        this.events = events == null ? () -> null : events;
    }

    /** The setting {@code drishti.modules.entitlement.default} (open when not set), for the take-back of a row that had no value. */
    public ModuleAccessRows entitlementDefault(Supplier<String> setting) {
        this.entitlementDefault = setting == null ? () -> "open" : setting;
        return this;
    }

    /** The application's required modules: a deny row on one of them is refused (it is entitled for everyone). */
    public ModuleAccessRows required(RequiredModules required) {
        this.required = required;
        return this;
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
        String id = ModuleManifest.id(module);
        String g = grantee == null ? "" : grantee.strip();
        String role = g.startsWith(ModuleGrants.ROLE) ? g.substring(ModuleGrants.ROLE.length()).strip() : "";
        if (role.isEmpty()) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "the grantee is role:<role> or role:* (everyone)");
        }
        RoleCatalog known = roles.get();
        if (!"*".equals(role) && known != null && !known.get().contains(role)) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "no role '" + role + "' is defined here (Admin -> Roles)");
        }
        RequiredModules req = required;
        if (!granted && req != null && req.is(id)) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, registry.module(id).map(m -> m.title()).orElse(id) + " is part of " + req.application()
                    + " and is for everyone: it cannot be denied to a role.");
        }
        SwitchLedger l = ledger.get();
        if (l == null) {
            throw new IllegalStateException("the switch ledger is not available on this server: module access cannot be written here");
        }
        List<String> ids = granted ? closure(id, requires) : List.of(id);
        return writeRows(l, id, ids, role, granted, reason, actor);
    }

    /** Writes one role's row of each module of {@code ids} (the first is {@code id}), keeping each row's earlier value; audited and told. */
    private Written writeRows(SwitchLedger l, String id, List<String> ids, String role, boolean granted, String reason, String actor) {
        List<SwitchLedger.Change> rows = new ArrayList<>();
        Map<String, Boolean> earlier = new TreeMap<>();
        for (String m : ids) {
            String n = ModuleManifest.id(m);
            l.find(SwitchLedger.MODULE, n, ModuleGrants.grantee(role)).ifPresent(e -> earlier.put(n, e.on()));
            rows.add(new SwitchLedger.Change(SwitchLedger.MODULE, n, ModuleGrants.grantee(role), granted));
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
        return new Written(ids, role, granted, earlier);
    }

    /** True when the module has a role row already (an earlier install's, or an administrator's): an add then keeps them and writes none. */
    public boolean hasRoleRows(String module) {
        SwitchLedger l = ledger.get();
        String id = ModuleManifest.id(module);
        return l != null && l.entries().stream().anyMatch(e -> SwitchLedger.MODULE.equals(e.scope()) && id.equals(e.name()) && e.grantee() != null
                && e.grantee().startsWith(ModuleGrants.ROLE));
    }

    /**
     * The rows of a module just added (owner decision 1), written before it can serve and only when it has no role row yet (an administrator's
     * grants of an earlier install are kept, {@link #hasRoleRows}): {@code admins} (the default) is {@code role:*} off, {@code everyone}
     * {@code role:*} on, roles one grant each. Answers what was written (empty: the module had rows already, or the server has no ledger). A
     * grant also writes the rows of what the module requires ({@code requires}); every row keeps its earlier value for {@link #takeBack}.
     */
    public List<Written> entitleAdded(String module, String entitle, String reason, String actor, Collection<String> requires) {
        SwitchLedger l = ledger.get();
        String id = ModuleManifest.id(module);
        if (l == null || hasRoleRows(id)) {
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
     * Takes back every row an add wrote (its module did not load), the rows of the modules it requires included (MM06 review F1): a row that
     * was there before the add gets its earlier value back. The ledger keeps a row once written, so "no row" cannot come back: a row the add
     * created is written to the value that opens nothing more than before: off for the added module and for a role's row; for the
     * {@code role:*} row of a module it requires, what {@code drishti.modules.entitlement.default} gave it (open: on, closed: off). Rows are
     * taken back newest write first, so a row two writes touched ends as it was before the first. One audit line
     * ({@code module-access-restored}) and one tell. Answers the rows written.
     */
    public List<SwitchLedger.Change> takeBack(String module, List<Written> written, String reason, String actor) {
        SwitchLedger l = ledger.get();
        if (l == null || written.isEmpty()) {
            return List.of();
        }
        String id = ModuleManifest.id(module);
        String d = entitlementDefault.get();
        boolean open = d == null || d.isBlank() || "open".equalsIgnoreCase(d.strip());
        Map<String, SwitchLedger.Change> back = new java.util.LinkedHashMap<>();
        for (int i = written.size() - 1; i >= 0; i--) {
            Written w = written.get(i);
            for (String m : w.ids()) {
                String grantee = ModuleGrants.grantee(w.role());
                Boolean was = w.earlier().get(m);
                boolean value = was != null ? was : !m.equals(id) && "*".equals(w.role()) && open;
                back.put(SwitchLedger.Entry.key(SwitchLedger.MODULE, m, grantee), new SwitchLedger.Change(SwitchLedger.MODULE, m, grantee, value));
            }
        }
        List<SwitchLedger.Change> rows = List.copyOf(back.values());
        l.set(rows, reason, actor);
        if (audit != null) {
            audit.record(actor, "module-access-restored", "module/" + id, rows.stream().map(c -> c.name() + " " + c.grantee() + " " + (c.on() ? "on" : "off"))
                    .collect(java.util.stream.Collectors.joining(", ")) + " | " + reason);
        }
        ApplicationEventPublisher ev = events.get();
        if (ev != null) {
            ev.publishEvent(new ModuleAdminController.AccessChanged(id, "role:*", false));
        }
        return rows;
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
