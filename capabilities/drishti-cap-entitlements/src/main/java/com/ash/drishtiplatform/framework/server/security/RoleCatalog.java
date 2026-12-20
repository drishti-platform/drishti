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
package com.ash.drishtiplatform.framework.server.security;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.framework.identity.RoleDefinition;
import com.ash.drishtiplatform.framework.identity.RoleNames;
import com.ash.drishtiplatform.framework.identity.RoleStore;
import com.ash.drishtiplatform.framework.identity.UserService;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

/**
 * Every role there is: the built-in ones (configuration and packs: {@code drishti.security.roles}, read-only) and those
 * administrators define in Admin → Roles (the identity database). A built-in name always means the built-in role.
 * Lookups are lock-free reads of immutable maps.
 */
public final class RoleCatalog implements RoleNames, com.ash.drishtiplatform.framework.common.LiveSettings {

    /** Swapped whole when packs change their roles: a lookup sees the old set or the new, so a signed-in user's kinds follow at the next call. */
    private volatile Map<String, SecurityProperties.Role> builtIn;
    private final RoleStore store;

    public RoleCatalog(SecurityProperties props, RoleStore store) {
        this.builtIn = withAdmin(props.roles());
        this.store = store;
    }

    private static Map<String, SecurityProperties.Role> withAdmin(Map<String, SecurityProperties.Role> configured) {
        Map<String, SecurityProperties.Role> roles = new java.util.HashMap<>(configured);
        roles.putIfAbsent("admin", new SecurityProperties.Role(List.of("*"), true, true, true, false, true, true, true, false));
        return Map.copyOf(roles);
    }

    @Override
    public Runnable prepare(org.springframework.core.env.Environment candidate) {
        Map<String, SecurityProperties.Role> fresh = org.springframework.boot.context.properties.bind.Binder.get(candidate)
                .bind("drishti.security.roles", org.springframework.boot.context.properties.bind.Bindable.mapOf(String.class, SecurityProperties.Role.class))
                .orElse(Map.of());
        Map<String, SecurityProperties.Role> next = withAdmin(fresh);
        return () -> builtIn = next;
    }

    /** The roles of the configuration and the packs as they are now, with their row rules and source systems; never the snapshot of the start. */
    Map<String, SecurityProperties.Role> configured() {
        return builtIn;
    }

    public Optional<RoleDefinition> find(String name) {
        SecurityProperties.Role r = builtIn.get(name);
        if (r != null) {
            return Optional.of(new RoleDefinition(name, "", r.kinds(), r.raw(), r.author(), r.approve(), r.admin(), r.calc(), r.layout(), r.collaborate(), r.compliance(), true, null, "",
                    r.admin() ? Set.copyOf(RoleDefinition.BI_POWERS) : Set.copyOf(r.bi()), r.edit(),
                    Set.copyOf(r.permissions().stream().filter(RoleDefinition::isPermission).toList())));
        }
        return store.find(name);
    }

    public boolean exists(String name) {
        return find(name).isPresent();
    }

    /** Built-in roles first, then administrators' roles, each by name. */
    public List<RoleDefinition> all() {
        List<RoleDefinition> out = new ArrayList<>();
        Map<String, SecurityProperties.Role> built = builtIn;
        built.keySet().stream().sorted().forEach(n -> find(n).ifPresent(out::add));
        store.all().stream().filter(r -> !built.containsKey(r.name())).sorted(Comparator.comparing(RoleDefinition::name)).forEach(out::add);
        return out;
    }

    @Override
    public Set<String> get() {
        Set<String> names = new TreeSet<>(builtIn.keySet());
        store.all().forEach(r -> names.add(r.name()));
        return Set.copyOf(names);
    }

    /** The choices of each permission family (prefix to the parameters now valid), registered by the module that owns the parameter. */
    private final Map<String, java.util.function.Supplier<Set<String>>> families = new java.util.concurrent.ConcurrentHashMap<>();

    /** Registers a permission family ({@link RoleDefinition#PERMISSION_FAMILIES}): its parameters are what {@code choices} answers at the time of asking. */
    public void registerFamily(String prefix, java.util.function.Supplier<Set<String>> choices) {
        if (!RoleDefinition.PERMISSION_FAMILIES.contains(prefix)) {
            throw new IllegalArgumentException("'" + prefix + "' is not a permission family: " + RoleDefinition.PERMISSION_FAMILIES);
        }
        families.put(prefix, choices);
    }

    /** The choices of a family, sorted (empty when nobody registered it). */
    public Set<String> choices(String prefix) {
        java.util.function.Supplier<Set<String>> s = families.get(prefix);
        return s == null ? Set.of() : new TreeSet<>(s.get());
    }

    /** Every permission a role may be given now: the fixed ones and each family's choices, sorted. */
    public List<String> grantable() {
        Set<String> out = new TreeSet<>(RoleDefinition.PERMISSIONS);
        families.forEach((prefix, c) -> c.get().forEach(x -> out.add(prefix + x)));
        return List.copyOf(out);
    }

    /** Refuses, in words, a permission that is neither fixed nor a family member whose parameter exists (for example a source root nobody configured). */
    public void requireGrantable(java.util.Collection<String> permissions) {
        for (String p : permissions) {
            if (RoleDefinition.PERMISSIONS.contains(p)) {
                continue;
            }
            String prefix = RoleDefinition.PERMISSION_FAMILIES.stream().filter(p::startsWith).findFirst().orElse(null);
            if (prefix == null) {
                throw new DrishtiException(ErrorCode.BAD_REQUEST, "'" + p + "' is not a permission; permissions are " + RoleDefinition.PERMISSIONS
                        + " and " + RoleDefinition.PERMISSION_FAMILIES.stream().map(f -> f + "<name>").toList());
            }
            Set<String> choices = choices(prefix);
            if (!choices.contains(p.substring(prefix.length()))) {
                throw new DrishtiException(ErrorCode.BAD_REQUEST, "'" + p + "' names '" + p.substring(prefix.length()) + "', which is not a configured "
                        + (prefix.equals("sources:declare:") ? "source root; the roots are " : prefix + "<name> name; they are ")
                        + (choices.isEmpty() ? (prefix.equals("sources:declare:") ? "none (add one in Admin, Source roots)" : "none (no pack or engine declares functions)") : choices.toString()));
            }
        }
    }

    public RoleDefinition save(RoleDefinition role, String actor) {
        requireGrantable(role.permissions());
        return store.save(role, actor, builtIn.keySet());
    }

    /** Refused while any user holds the role: take it away from them first. */
    public boolean delete(String name, String actor, UserService users) {
        if (builtIn.containsKey(name)) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "'" + name + "' is a built-in role (configuration or a pack); it cannot be deleted here");
        }
        List<String> holders = users.list(null).stream().filter(u -> u.roles().contains(name)).map(u -> u.username()).toList();
        if (!holders.isEmpty()) {
            throw new DrishtiException(ErrorCode.ROLE_IN_USE, "'" + name + "' is held by " + holders + "; remove it from them first");
        }
        return store.delete(name, actor);
    }
}
