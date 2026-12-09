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
import com.ash.drishtiplatform.framework.identity.PreferenceStore;
import com.ash.drishtiplatform.framework.identity.User;
import com.ash.drishtiplatform.framework.identity.UserService;
import com.ash.drishtiplatform.framework.packs.Pack;
import com.ash.drishtiplatform.framework.packs.PackRegistry;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Which domain packs a user may use and has chosen. <b>Installed</b> packs are what the server runs;
 * <b>enabled</b> packs are the installed ones administrators have not switched off (Admin → Packs: for everyone, at
 * once); <b>assigned</b> packs are those an admin gives a user (or the configured default); <b>active</b> packs are the
 * subset the user chose to see (all assigned, until they choose). A kind owned by a pack that is not active for
 * the user cannot be opened; kinds no pack owns are unaffected.
 */
public final class PackAccess {

    static final String NS = "settings";
    static final String KEY = "packs";

    private final PackRegistry registry;
    private final UserService users;
    private final PreferenceStore prefs;
    private final List<String> configuredDefaults;
    private final com.ash.drishtiplatform.framework.identity.PackStateStore states;
    /** kind -> owning pack, rebuilt when the registry's set of packs changes. */
    private record Owners(long version, Map<String, String> byKind) {}
    private volatile Owners owners = new Owners(-1, Map.of());
    /** Who sees sample packs, and who counts as a developer (author or admin power): see {@link #sampleVisible}. */
    private volatile com.ash.drishtiplatform.framework.packs.SamplePolicy samples = new com.ash.drishtiplatform.framework.packs.SamplePolicy("visible", null);
    private volatile java.util.function.Predicate<String> developer = u -> true;
    private final ObjectMapper json = new ObjectMapper();
    /**
     * Each user's effective packs, asked for every entity a page opens (the page's own and each linked one): read from the
     * identity database once per user and few seconds, not per entity. The registry's version (a pack loaded or unloaded)
     * and the user's own choice clear it at once; an administrator's change to the user shows within {@link #EFFECTIVE_FOR}.
     */
    private record Effective(long version, long states, String samples, Set<String> packs) {}
    static final java.time.Duration EFFECTIVE_FOR = java.time.Duration.ofSeconds(5);
    /** The cache of who sees which packs (Admin, Caches). */
    public com.github.benmanes.caffeine.cache.Cache<String, ?> effectiveCache() {
        return effectiveByUser;
    }

    private final com.github.benmanes.caffeine.cache.Cache<String, Effective> effectiveByUser =
            com.github.benmanes.caffeine.cache.Caffeine.newBuilder().expireAfterWrite(EFFECTIVE_FOR).maximumSize(100_000).build();

    public PackAccess(PackRegistry registry, UserService users, PreferenceStore prefs, List<String> defaults,
            com.ash.drishtiplatform.framework.identity.PackStateStore states) {
        this.registry = registry;
        this.states = states;
        this.users = users;
        this.prefs = prefs;
        this.configuredDefaults = defaults == null ? List.of() : List.copyOf(defaults);
    }

    /** The configured default packs for users with no choice made, or everything installed when none are configured. */
    private List<String> defaults() {
        return configuredDefaults.isEmpty() ? installed() : configuredDefaults;
    }

    private Map<String, String> kindOwner() {
        Owners o = owners;
        long v = registry.version();
        if (o.version() != v) {
            Map<String, String> m = new HashMap<>();
            for (Pack p : registry.packs()) {
                p.kinds().forEach(k -> m.put(k, p.name()));
            }
            o = new Owners(v, m);
            owners = o;
        }
        return o.byKind();
    }

    /** The commands administrators turned off (Admin → Functions): their kinds are not active for anyone. None until wired. */
    private volatile CommandSwitches commands;

    /** Wires the commands' switches: a kind whose command is off is allowed to no one ({@link #kindAllowed}, {@link #kindAssigned}). */
    public void commands(CommandSwitches c) {
        this.commands = c;
    }

    public CommandSwitches commands() {
        return commands;
    }

    /** Every pack's lifecycle on this node (docs/architecture/LIFECYCLE.md section 3); none until the server wires it. */
    private volatile com.ash.drishtiplatform.framework.packs.PackLifecycles lifecycles;

    /** Wires the packs' lifecycle: a kind of a suspended pack answers {@code 503 DRS-1037} ({@link #requireServing}). */
    public void lifecycles(com.ash.drishtiplatform.framework.packs.PackLifecycles l) {
        this.lifecycles = l;
    }

    /** The gate of the pack lifecycle: throws {@link com.ash.drishtiplatform.api.lifecycle.ComponentSuspended} when the kind's pack is suspended here. */
    public void requireServing(String kind) {
        com.ash.drishtiplatform.framework.packs.PackLifecycles l = lifecycles;
        if (l != null && kind != null) {
            l.requireServing(kind);
        }
    }

    /** True when an administrator turned the kind's command off. */
    public boolean commandOff(String kind) {
        CommandSwitches c = commands;
        return c != null && !c.active(kind);
    }

    /** Packs hidden from this server's own users at the moment of asking (Drishti*net's peer-only packs, served to peers only). */
    private volatile java.util.function.Predicate<String> hidden = p -> false;

    /**
     * Sets which packs are hidden from this server's own users: not in their catalog, forms home, type-ahead or command line, their kinds
     * not opened. The test is asked on every call (it depends on whether the request being served came from a peer), never cached.
     */
    public void hiddenFromUsers(java.util.function.Predicate<String> h) {
        this.hidden = h == null ? p -> false : h;
    }

    /** True when the pack is hidden from the user of the request being served. */
    public boolean hidden(String pack) {
        return hidden.test(pack);
    }

    /** Sets who sees sample packs and who counts as a developer (the author or admin power). */
    public void samples(com.ash.drishtiplatform.framework.packs.SamplePolicy policy, java.util.function.Predicate<String> developer) {
        this.samples = policy;
        this.developer = developer;
        effectiveByUser.invalidateAll();                          // who sees sample packs changed for everyone
    }

    public com.ash.drishtiplatform.framework.packs.SamplePolicy samplePolicy() {
        return samples;
    }

    /**
     * False when the pack is a sample and this user may not see samples: always in {@code hidden} mode, and for anyone
     * without the author or admin power in {@code developers} mode ({@code user} null: the public, who are not developers).
     * Filtered here, on the server, exactly as a pack an administrator switched off.
     */
    public boolean sampleVisible(String user, String pack) {
        Pack p = registry.packs().stream().filter(x -> x.name().equals(pack)).findFirst().orElse(null);
        if (p == null || !p.sample()) {
            return true;
        }
        return switch (samples.mode()) {
            case com.ash.drishtiplatform.framework.packs.SamplePolicy.HIDDEN -> false;
            case com.ash.drishtiplatform.framework.packs.SamplePolicy.DEVELOPERS -> user != null && developer.test(user);
            default -> true;
        };
    }

    /**
     * Whether this user may see sample content that is not a pack, such as the sample BI datasets: the rule {@link #sampleVisible} applies to a
     * sample pack (never in {@code hidden} mode, only authors and administrators in {@code developers} mode).
     */
    public boolean samplesVisible(String user) {
        return switch (samples.mode()) {
            case com.ash.drishtiplatform.framework.packs.SamplePolicy.HIDDEN -> false;
            case com.ash.drishtiplatform.framework.packs.SamplePolicy.DEVELOPERS -> user != null && developer.test(user);
            default -> true;
        };
    }

    public List<String> installed() {
        return registry.packs().stream().map(Pack::name).toList();
    }

    /** An enabled pack whose code ({@code MKT}) or name ({@code market_data}) is {@code text}, ignoring case. */
    public java.util.Optional<String> byCodeOrName(String text) {
        return byCodeOrName(null, text, false);
    }

    /** As {@link #byCodeOrName(String)}, leaving out sample packs the user may not see. */
    public java.util.Optional<String> byCodeOrName(String user, String text) {
        return byCodeOrName(user, text, true);
    }

    private java.util.Optional<String> byCodeOrName(String user, String text, boolean forUser) {
        String t = text == null ? "" : text.trim();
        return registry.packs().stream().filter(p -> states.enabled(p.name())).filter(p -> !forUser || sampleVisible(user, p.name()))
                .filter(p -> !forUser || !hidden.test(p.name()))
                .filter(p -> p.name().equalsIgnoreCase(t) || (!p.code().isEmpty() && p.code().equalsIgnoreCase(t))).map(Pack::name).findFirst();
    }

    /** Installed packs administrators have not switched off. */
    public List<String> enabled() {
        return installed().stream().filter(states::enabled).toList();
    }

    public boolean isEnabled(String pack) {
        return states.enabled(pack);
    }

    /** Enabled packs that extend {@code pack}, directly or not: they need it. */
    public List<String> requiredBy(String pack) {
        return registry.packs().stream().filter(p -> !p.name().equals(pack) && states.enabled(p.name()))
                .filter(p -> closure(p.name()).contains(pack)).map(Pack::name).toList();
    }

    /**
     * Switches a pack on or off for everyone. A pack another enabled pack builds on cannot be switched off (switch that
     * one off first); switching a pack on switches on what it builds on.
     */
    public void setEnabled(String pack, boolean on, String actor) {
        setEnabled(pack, on, actor, "");
    }

    /** As {@link #setEnabled(String, boolean, String)}, with the reason the switches' audit log keeps. */
    public void setEnabled(String pack, boolean on, String actor, String reason) {
        if (!installed().contains(pack)) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "'" + pack + "' is not loaded; installed: " + installed());
        }
        if (!on) {
            List<String> needs = requiredBy(pack);
            if (!needs.isEmpty()) {
                throw new DrishtiException(ErrorCode.BAD_REQUEST, "'" + pack + "' is needed by " + needs + "; switch those off first");
            }
            states.set(pack, false, actor, reason);
            follow(pack, false, actor);
            return;
        }
        for (String p : closure(pack)) {
            if (!states.enabled(p) || p.equals(pack)) {
                states.set(p, true, actor, reason);
                follow(p, true, actor);
            }
        }
    }

    /**
     * Applies the stored switch of each of {@code packs} to this node's lifecycle (pre-gate S17): at start, every installed pack (one switched
     * off before the restart would otherwise start RUNNING, its connectors pulling), and whenever a switch reaches this node from another
     * (the switches ledger's gossip), the packs it names, so every node of a cluster suspends and resumes, not only the one that took the
     * Admin call. A pack already in its switch's state is left as it is; a pack not named is never touched (a lifecycle suspend stays).
     *
     * @return the packs whose state changed here
     */
    public List<String> reconcile(java.util.Collection<String> packs, String actor) {
        com.ash.drishtiplatform.framework.packs.PackLifecycles l = lifecycles;
        List<String> changed = new ArrayList<>();
        Set<String> here = new java.util.HashSet<>(installed());
        boolean named = false;
        if (l != null) {
            for (String p : packs) {
                if (!here.contains(p)) {
                    continue;
                }
                named = true;
                try {
                    changed.addAll(l.follow(p, states.enabled(p), actor));
                } catch (RuntimeException e) {
                    org.slf4j.LoggerFactory.getLogger(PackAccess.class).warn("pack {}: its switch ({}) was not applied on this node: {}", p,
                            states.enabled(p) ? "on" : "off", e.toString());
                }
            }
        }
        if (named || !changed.isEmpty()) {                              // a pack's lifecycle already in the switch's state still leaves its listeners to follow
            fireSwitchListeners();                                      // a switch that came from another node moves this node's source systems too
        }
        return changed;
    }

    /** The switch also stops (or restarts) the pack's own connectors and gate: one switch, one state (the lifecycle's suspend and resume). */
    private void follow(String pack, boolean on, String actor) {
        com.ash.drishtiplatform.framework.packs.PackLifecycles l = lifecycles;
        if (l != null) {
            l.follow(pack, on, actor);
        }
        fireSwitchListeners();
    }

    private void fireSwitchListeners() {
        switchListeners.forEach(r -> {
            try {
                r.run();
            } catch (RuntimeException e) {
                org.slf4j.LoggerFactory.getLogger(PackAccess.class).warn("a pack switch listener failed: {}", e.toString());
            }
        });
    }

    private final java.util.List<Runnable> switchListeners = new java.util.concurrent.CopyOnWriteArrayList<>();

    /** Told after every pack switch (a source system follows its pack: SourceSystemsWiring). */
    public void onSwitch(Runnable r) {
        switchListeners.add(r);
    }

    private Set<String> closure(String pack) {
        Map<String, Pack> byName = new HashMap<>();
        registry.packs().forEach(p -> byName.put(p.name(), p));
        Set<String> out = new LinkedHashSet<>();
        java.util.ArrayDeque<String> todo = new java.util.ArrayDeque<>(List.of(pack));
        while (!todo.isEmpty()) {
            String n = todo.pop();
            if (out.add(n) && byName.containsKey(n)) {
                todo.addAll(byName.get(n).requires());
            }
        }
        return out;
    }

    /** Packs an admin made available to the user, limited to what is installed and enabled (and not hidden from them now). */
    public List<String> assigned(String user) {
        return assignedAll(user).stream().filter(p -> !hidden.test(p)).toList();
    }

    private List<String> assignedAll(String user) {
        Set<String> chosen = users.find(user).map(User::packs).orElse(null);
        List<String> base = chosen == null ? defaults() : List.copyOf(chosen);
        return enabled().stream().filter(base::contains).filter(p -> sampleVisible(user, p)).toList();
    }

    /** Packs the user chose to see: the saved choice within what is assigned, or everything assigned (none hidden from them now). */
    public List<String> active(String user) {
        return activeAll(user).stream().filter(p -> !hidden.test(p)).toList();
    }

    /** As {@link #active}, with no pack hidden: what the cached set of effective packs is built from, the same whoever asks. */
    private List<String> activeAll(String user) {
        List<String> assigned = assignedAll(user);
        return prefs.get(user, NS, KEY).map(n -> {
            List<String> out = new ArrayList<>();
            n.path("active").forEach(x -> {
                if (assigned.contains(x.asText())) {
                    out.add(x.asText());
                }
            });
            return out.isEmpty() ? assigned : out;
        }).orElse(assigned);
    }

    public List<String> choose(String user, List<String> active) {
        List<String> assigned = assigned(user);
        Set<String> want = new LinkedHashSet<>(active == null ? List.of() : active);
        if (want.isEmpty() || !assigned.containsAll(want)) {
            throw new DrishtiException(ErrorCode.FORBIDDEN, "choose one or more of your packs: " + assigned);
        }
        var node = json.createObjectNode();
        var arr = node.putArray("active");
        installed().stream().filter(want::contains).forEach(arr::add);
        prefs.put(user, NS, KEY, node);
        effectiveByUser.invalidate(user);
        return active(user);
    }

    /** The user's active packs and every pack they require (a risk pack brings its reference data with it). */
    public Set<String> effective(String user) {
        long v = registry.version();
        long st = states.version();
        String mode = samples.mode();
        Effective e = effectiveByUser.getIfPresent(user);
        if (e != null && e.version() == v && e.states() == st && java.util.Objects.equals(e.samples(), mode)) {
            return e.packs();
        }
        Set<String> packs = java.util.Collections.unmodifiableSet(computeEffective(user));
        effectiveByUser.put(user, new Effective(v, st, mode, packs));
        return packs;
    }

    /** Forgets what is cached of a user's packs (an administrator changed the user). */
    public void forget(String user) {
        effectiveByUser.invalidate(user);
    }

    private Set<String> computeEffective(String user) {
        Map<String, Pack> byName = new HashMap<>();
        registry.packs().forEach(p -> byName.put(p.name(), p));
        Set<String> out = new LinkedHashSet<>();
        java.util.ArrayDeque<String> todo = new java.util.ArrayDeque<>(activeAll(user));
        while (!todo.isEmpty()) {
            String n = todo.pop();
            if (out.add(n) && byName.containsKey(n)) {
                todo.addAll(byName.get(n).requires());
            }
        }
        return out;
    }

    /**
     * False when the kind belongs to a pack that is switched off, or that is neither active for the user nor required
     * by one that is.
     */
    public boolean kindAllowed(String user, String kind) {
        if (commandOff(kind)) {
            return false;
        }
        String owner = kindOwner().get(kind);
        return owner == null || (states.enabled(owner) && !hidden.test(owner) && effective(user).contains(owner));
    }

    /** The pack that owned the kind until it was unloaded while the server ran, or null. */
    public String removedOwner(String kind) {
        return registry.removedOwner(kind);
    }

    /** Every kind a loaded pack owns. */
    public java.util.Set<String> ownedKinds() {
        return java.util.Collections.unmodifiableSet(kindOwner().keySet());
    }

    /** The pack that owns the kind, or null when no pack does. */
    public String ownerOf(String kind) {
        return kindOwner().get(kind);
    }

    /**
     * True when the kind's pack is <em>assigned</em> to the user (directly, or required by an assigned pack), whether or not
     * the user has it switched on; kinds no pack owns are always reachable. A switched-off pack for everyone is not reachable.
     */
    public boolean kindAssigned(String user, String kind) {
        if (commandOff(kind)) {
            return false;
        }
        String owner = kindOwner().get(kind);
        if (owner == null) {
            return true;
        }
        if (!states.enabled(owner) || hidden.test(owner)) {
            return false;
        }
        for (String a : assigned(user)) {
            if (closure(a).contains(owner)) {
                return true;
            }
        }
        return false;
    }

    public void validate(Set<String> packs) {
        if (packs != null && !installed().containsAll(packs)) {
            throw new DrishtiException(ErrorCode.INVALID_USER, "unknown pack; installed: " + installed());
        }
    }
}
