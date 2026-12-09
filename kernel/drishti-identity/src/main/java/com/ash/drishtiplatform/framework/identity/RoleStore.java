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
package com.ash.drishtiplatform.framework.identity;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.framework.identity.db.IdentityRepositories;
import com.ash.drishtiplatform.framework.identity.db.RoleEntity;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Roles administrators define, kept in the identity database. Every permission check reads an immutable snapshot
 * (lock-free; replaced after each change), so checks never touch the database. Changes are serialised.
 */
public final class RoleStore {

    /** The power that lets a role use Calc, kept in {@code drishti_role_power}. */
    static final String CALC = "calc";
    /**
     * Layout mode is allowed unless a role is marked otherwise: the row says the role may <em>not</em> customise layouts,
     * so a role saved by an earlier release keeps the default (allowed) without a migration.
     */
    static final String NO_LAYOUT = "no-layout";
    /** Sharing and commenting are allowed unless a role is marked otherwise (same reason as {@link #NO_LAYOUT}). */
    static final String NO_COLLABORATE = "no-collaborate";
    /** The compliance power: holds, exports, reading any share. */
    static final String COMPLIANCE = "compliance";
    /** The write-back power: submit changes (ADMIN_GUIDE.md › The design and its reasons, section 12). */
    static final String EDIT = "edit";
    /** Business-intelligence powers are kept as {@code bi:<power>} rows of {@code drishti_role_power}. */
    static final String BI_PREFIX = "bi:";
    private static final Pattern NAME = Pattern.compile("[a-z][a-z0-9-]{1,63}");
    private final IdentityRepositories.Roles roles;
    private final TransactionTemplate tx;
    private final AuditLog audit;
    private final ReentrantLock writes = new ReentrantLock();
    private volatile Map<String, RoleDefinition> snapshot;

    /** Told of every role saved or deleted here by an administrator (Drishti*net copies them to the other nodes). */
    public interface Listener {
        void saved(RoleDefinition role);

        void deleted(String name, Instant at);
    }

    private final List<Listener> listeners = new java.util.concurrent.CopyOnWriteArrayList<>();

    public void listen(Listener l) {
        listeners.add(l);
    }

    public RoleStore(IdentityRepositories.Roles roles, TransactionTemplate tx, AuditLog audit) {
        this.roles = roles;
        this.tx = tx;
        this.audit = audit;
        reload();
    }

    /** Re-reads the table: another server sharing the database may have changed it. */
    public void refresh() {
        writes.lock();
        try {
            reload();
        } finally {
            writes.unlock();
        }
    }

    private void reload() {
        snapshot = tx.execute(s -> roles.findAll().stream().map(RoleStore::toDefinition)
                .collect(Collectors.toUnmodifiableMap(RoleDefinition::name, Function.identity())));
    }

    public Optional<RoleDefinition> find(String name) {
        return Optional.ofNullable(snapshot.get(name));
    }

    public List<RoleDefinition> all() {
        return snapshot.values().stream().sorted(Comparator.comparing(RoleDefinition::name)).toList();
    }

    /**
     * Creates or replaces a role.
     *
     * @param reserved names that may not be used (built-in roles)
     */
    public RoleDefinition save(RoleDefinition role, String actor, java.util.Set<String> reserved) {
        if (role.name() == null || !NAME.matcher(role.name()).matches()) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "role names are 2-64 of a-z, 0-9 and -, starting with a letter");
        }
        if (reserved.contains(role.name())) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "'" + role.name() + "' is a built-in role; choose another name");
        }
        if (role.kinds().isEmpty()) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "a role opens at least one kind (or * for all)");
        }
        RoleDefinition saved = write(role, actor, Instant.now(), actor);
        listeners.forEach(l -> l.saved(saved));
        return saved;
    }

    /**
     * A role as another node of the cluster saved it (Drishti*net copies roles, CLUSTER_GUIDE.md › Drishti*net: many servers, one Drishti, section 11): written with its own time
     * and author, audited here as {@code actor} (the node it came from), and no listener is told, so it is not sent back.
     */
    public RoleDefinition adopt(RoleDefinition role, String actor) {
        if (role.name() == null || !NAME.matcher(role.name()).matches() || role.kinds().isEmpty()) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "not a role that can be saved: " + role.name());
        }
        return write(role, actor, role.updatedAt() == null ? Instant.now() : role.updatedAt(), role.updatedBy());
    }

    private RoleDefinition write(RoleDefinition role, String actor, Instant at, String by) {
        writes.lock();
        try {
            boolean created = tx.execute(s -> {
                RoleEntity e = roles.findById(role.name()).orElse(null);
                boolean isNew = e == null;
                if (isNew) {
                    e = new RoleEntity();
                    e.name = role.name();
                    e.createdAt = at;
                }
                e.description = role.description();
                e.raw = role.raw();
                e.author = role.author();
                e.approve = role.approve();
                e.admin = role.admin();
                e.powers.clear();
                if (role.calc()) {
                    e.powers.add(CALC);
                }
                if (!role.layout()) {
                    e.powers.add(NO_LAYOUT);
                }
                if (!role.collaborate()) {
                    e.powers.add(NO_COLLABORATE);
                }
                if (role.compliance()) {
                    e.powers.add(COMPLIANCE);
                }
                if (role.edit()) {
                    e.powers.add(EDIT);
                }
                for (String b : role.bi()) {
                    if (RoleDefinition.BI_POWERS.contains(b)) {
                        e.powers.add(BI_PREFIX + b);
                    }
                }
                for (String x : role.permissions()) {
                    if (RoleDefinition.PERMISSIONS.contains(x)) {
                        e.powers.add(x);                                // kept by its own name (var:system-baskets)
                    }
                }
                e.updatedAt = at;
                e.updatedBy = by;
                e.kinds.clear();
                e.kinds.addAll(new TreeSet<>(role.kinds()));
                roles.save(e);
                return isNew;
            });
            reload();
            audit.record(actor, created ? "role-created" : "role-updated", role.name(), describe(role));
            return snapshot.get(role.name());
        } finally {
            writes.unlock();
        }
    }

    public boolean delete(String name, String actor) {
        boolean gone = remove(name, actor);
        if (gone) {
            Instant at = Instant.now();
            listeners.forEach(l -> l.deleted(name, at));
        }
        return gone;
    }

    /** A role another node of the cluster deleted: removed here, audited as {@code actor}, not sent back. */
    public boolean adoptDelete(String name, String actor) {
        return remove(name, actor);
    }

    private boolean remove(String name, String actor) {
        writes.lock();
        try {
            boolean gone = Boolean.TRUE.equals(tx.execute(s -> {
                if (!roles.existsById(name)) {
                    return false;
                }
                roles.deleteById(name);
                return true;
            }));
            if (gone) {
                reload();
                audit.record(actor, "role-deleted", name, "");
            }
            return gone;
        } finally {
            writes.unlock();
        }
    }

    private static String describe(RoleDefinition r) {
        return "kinds=" + r.kinds() + (r.raw() ? " raw" : "") + (r.author() ? " author" : "") + (r.approve() ? " approve" : "")
                + (r.admin() ? " admin" : "") + (r.calc() ? " calc" : "") + (r.layout() ? "" : " no-layout")
                + (r.collaborate() ? "" : " no-collaborate") + (r.compliance() ? " compliance" : "") + (r.edit() ? " edit" : "")
                + (r.bi().isEmpty() ? "" : " bi=" + new TreeSet<>(r.bi()))
                + (r.permissions().isEmpty() ? "" : " permissions=" + new TreeSet<>(r.permissions()));
    }

    private static RoleDefinition toDefinition(RoleEntity e) {
        return new RoleDefinition(e.name, e.description, List.copyOf(new TreeSet<>(e.kinds)), e.raw, e.author, e.approve, e.admin,
                e.powers.contains(CALC), !e.powers.contains(NO_LAYOUT), !e.powers.contains(NO_COLLABORATE), e.powers.contains(COMPLIANCE), false,
                e.updatedAt, e.updatedBy, e.powers.stream().filter(x -> x.startsWith(BI_PREFIX)).map(x -> x.substring(BI_PREFIX.length()))
                .collect(Collectors.toUnmodifiableSet()), e.powers.contains(EDIT),
                e.powers.stream().filter(RoleDefinition.PERMISSIONS::contains).collect(Collectors.toUnmodifiableSet()));
    }
}
