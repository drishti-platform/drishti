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

import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.identity.PreferenceStore;
import com.ash.drishtiplatform.api.kernel.api.security.Principal;
import com.ash.drishtiplatform.framework.registry.AccessRegistry;
import com.ash.drishtiplatform.framework.registry.ModuleManifest;
import com.ash.drishtiplatform.framework.registry.ModuleState;
import com.ash.drishtiplatform.framework.registry.Subject;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.core.env.Environment;

/**
 * Per-person module activation (i9f module model, sections 3.1 to 3.4, MM11): which of the modules a person is entitled to are in their Drishti.
 * Activation only decides what is LISTED (menus, type-ahead, search, the switcher, Home, Help, tool lists); entitlement alone decides access, so
 * an API of an entitled module answers whether or not it is active (owner decision 2026-12-06).
 *
 * <p>The effective set of a person: {@code entitled} (the registry's decision, one place) intersected with {@code active}: policy {@code always}, or the
 * person's own {@code on}, or policy {@code on} and not in the person's {@code off}; then closed under {@code requires} (what an active module needs
 * is active). {@code drishti.modules.user-activation=false} makes everything entitled active. The policy is read from the environment at every
 * call (the override store's changes reach it at once), and nothing of a person is kept here: every answer is computed from the registry, the
 * policy and the person's document (the preference store, replicated across a cluster's nodes), so two people at once cannot see each other's
 * set. The person's document {@code modules/activation} is {@code {on: [], off: [], version}} and keeps only what differs from the policy.
 */
public final class ModuleActivation implements com.ash.drishtiplatform.api.kernel.api.module.ActiveModules {

    /** The preference namespace and name of the person's document. */
    public static final String NS = "modules";
    public static final String NAME = "activation";
    private static final ObjectMapper JSON = new ObjectMapper();

    /** A module's policy: pinned, on by default, or off by default. */
    public enum Policy { ALWAYS, ON, OFF }

    /** Published after a person's activation changed: carries only the person's name (the console drops that one person's cached answer). */
    public record ActivationChanged(String user) {
    }

    private final AccessRegistry registry;
    private final PreferenceStore store;
    private final Environment env;
    private final Entitlements entitlements;
    private final AuditLog audit;
    private final ApplicationEventPublisher events;
    /** Striped: a person's changes are serialised by one of a fixed set of locks, so nothing is kept per person (G-BC S10). */
    private final Object[] locks = stripes(64);

    private static Object[] stripes(int n) {
        Object[] a = new Object[n];
        java.util.Arrays.setAll(a, i -> new Object());
        return a;
    }

    /** The stripe of a person's lock. */
    Object lockOf(String user) {
        return locks[Math.floorMod(user.hashCode(), locks.length)];
    }
    private final Set<String> ignored = ConcurrentHashMap.newKeySet();
    private volatile RequiredModules required;

    public ModuleActivation(AccessRegistry registry, PreferenceStore store, Environment env, Entitlements entitlements, AuditLog audit,
            ApplicationEventPublisher events) {
        this.registry = registry;
        this.store = store;
        this.env = env;
        this.entitlements = entitlements;
        this.audit = audit;
        this.events = events;
        this.required = new RequiredModules(env, registry);
    }

    /** The application's required modules (tests set a fixed list). */
    void required(RequiredModules r) {
        this.required = r;
    }

    /** The modules the application marks required, closed under requires. */
    public RequiredModules required() {
        return required;
    }

    /**
     * The module's policy: {@code always} for a module the application requires (whatever its setting says; a different setting is ignored and
     * said once in the log and on Health), else its own setting, else {@code drishti.modules.activation.default}, else on; a word that is not
     * one of the three is ignored.
     */
    public Policy policy(String id) {
        Policy own = parse(env.getProperty("drishti.modules." + ModuleManifest.id(id) + ".activation"));
        if (required.is(id)) {
            String key = ModuleManifest.id(id);
            if (own != null && own != Policy.ALWAYS && ignored.add(key)) {
                org.slf4j.LoggerFactory.getLogger(ModuleActivation.class).warn("drishti.modules.{}.activation={} is ignored: {} is required by {}"
                        + " and always on", key, own.name().toLowerCase(java.util.Locale.ROOT), key, required.application());
            }
            return Policy.ALWAYS;
        }
        if (own != null) {
            return own;
        }
        Policy dflt = parse(env.getProperty("drishti.modules.activation.default"));
        return dflt == null ? Policy.ON : dflt;
    }

    private static Policy parse(String text) {
        if (text != null) {
            for (Policy p : Policy.values()) {
                if (p.name().equalsIgnoreCase(text.strip())) {
                    return p;
                }
            }
        }
        return null;
    }

    /** The settings of required modules that were ignored so far (module ids), for Health. */
    public Set<String> ignoredSettings() {
        return new java.util.TreeSet<>(ignored);
    }

    /** Whether people may switch modules for themselves here. */
    public boolean selfService() {
        return !"false".equalsIgnoreCase(env.getProperty("drishti.modules.user-activation", "true"));
    }

    /** The modules the person is entitled to (on and theirs: the registry decides), in the registry's order. */
    public List<ModuleState> entitled(Principal p) {
        Subject who = entitlements.subject(p);
        List<ModuleState> out = new ArrayList<>();
        for (ModuleState s : registry.modules()) {
            if (registry.module(s.id()).filter(x -> registry.moduleAllowed(who, x.id())).isPresent()) {
                out.add(s);
            }
        }
        return out;
    }

    /** The ids of the person's effective set: entitled and activated, closed under requires. */
    @Override
    public Set<String> active(Principal p) {
        return effective(entitled(p), document(p.user()));
    }

    /** The effective set from an entitled list and a person's document (pure: the table tests drive it). */
    Set<String> effective(List<ModuleState> entitled, JsonNode doc) {
        Set<String> ids = new LinkedHashSet<>();
        entitled.forEach(s -> ids.add(s.id()));
        if (!selfService()) {
            return ids;
        }
        Set<String> on = names(doc, "on");
        Set<String> off = names(doc, "off");
        Set<String> out = new LinkedHashSet<>();
        for (String id : ids) {
            Policy pol = policy(id);
            if (pol == Policy.ALWAYS || on.contains(id) || pol == Policy.ON && !off.contains(id)) {
                out.add(id);
            }
        }
        boolean grew = true;
        while (grew) {                                           // what an active module requires is active, to any depth
            grew = false;
            for (String id : new ArrayList<>(out)) {
                for (String r : registry.manifest(id).map(m -> m.requires()).orElse(List.of())) {
                    String need = ModuleManifest.id(r);
                    if (ids.contains(need) && out.add(need)) {
                        grew = true;
                    }
                }
            }
        }
        return out;
    }

    /** The person's stored document, or null when they never touched anything. */
    public JsonNode document(String user) {
        return store.get(user, NS, NAME).orElse(null);
    }

    /**
     * Stores the person's activation of these modules in one step, keeping only what differs from the policy, and says so in the audit
     * and to the other workers. A person's changes are applied one at a time (read, change, write under the person's lock).
     */
    public void change(Principal p, List<String> ids, boolean turnOn) {
        if (!turnOn) {
            for (String id : ids) {
                if (required.is(id)) {
                    throw new com.ash.drishtiplatform.api.error.DrishtiException(com.ash.drishtiplatform.api.error.ErrorCode.BAD_REQUEST,
                            registry.module(id).map(ModuleState::title).orElse(id) + " is part of " + required.application() + " and cannot be turned off.");
                }
            }
        }
        String user = p.user();
        synchronized (lockOf(user)) {
            JsonNode old = document(user);
            Set<String> on = names(old, "on");
            Set<String> off = names(old, "off");
            for (String id : ids) {
                boolean policyOn = policy(id) != Policy.OFF;
                on.remove(id);
                off.remove(id);
                if (turnOn && !policyOn) {
                    on.add(id);
                } else if (!turnOn && policyOn) {
                    off.add(id);
                }
            }
            ObjectNode doc = JSON.createObjectNode();
            ArrayNode a = doc.putArray("on");
            on.stream().sorted().forEach(a::add);
            ArrayNode b = doc.putArray("off");
            off.stream().sorted().forEach(b::add);
            doc.put("version", (old == null ? 0 : old.path("version").asLong()) + 1);
            store.put(user, NS, NAME, doc);
        }
        for (String id : ids) {
            audit.record(user, turnOn ? "module-activate" : "module-deactivate", "module/" + id, "self | " + user);
        }
        publish(user);
    }

    /** Support: forgets one person's choices so they follow the policy again; true when they had any. */
    public boolean reset(String actor, String user) {
        boolean had = store.delete(user, NS, NAME);
        audit.record(actor, "module-activation-reset", "user/" + user, had ? "document removed" : "no document");
        if (had) {
            publish(user);
        }
        return had;
    }

    private void publish(String user) {
        if (events != null) {
            events.publishEvent(new ActivationChanged(user));
        }
    }

    private static Set<String> names(JsonNode doc, String field) {
        Set<String> out = new HashSet<>();
        if (doc != null && doc.path(field).isArray()) {
            doc.path(field).forEach(n -> out.add(ModuleManifest.id(n.asText())));
        }
        return out;
    }
}
