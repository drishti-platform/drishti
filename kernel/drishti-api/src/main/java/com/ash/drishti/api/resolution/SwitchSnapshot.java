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
package com.ash.drishti.api.resolution;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/**
 * The switch ledger as one node read it once, before its context starts (i9b lane C): every entry of {@code drishti_switch}, and the
 * node key it was read for. Immutable. Module and connector switches apply to the whole cluster (the {@code *} entry only); engine
 * switches apply per node (this node's entry, else the {@code *} entry). An entry whose {@link Entry#on()} is null is a reset (a
 * tombstone): it has no opinion, so the next level of {@link SwitchPrecedence} decides.
 *
 * @param node    the node key the snapshot was read for ({@code n-} and ten hex digits), empty when unknown
 * @param where   where it was read from, for messages (a file, or a database URL without its query), empty for {@link #EMPTY}
 * @param entries every entry, sorted by key
 */
public record SwitchSnapshot(String node, String where, List<Entry> entries) {

    public static final String MODULE = "module";
    public static final String ENGINE = "engine";
    public static final String CONNECTOR = "connector";
    public static final String EVERYONE = "*";
    /** The name of the property source the server's start publishes the snapshot as (below the launch settings, above every file). */
    public static final String PROPERTY_SOURCE = "switch ledger";

    /** What carries the snapshot read at start (the {@value #PROPERTY_SOURCE} property source): the one way a reader gets it. */
    public interface Carrier {
        SwitchSnapshot switchSnapshot();
    }

    /** No ledger: a fresh site, a missing database file or table. */
    public static final SwitchSnapshot EMPTY = new SwitchSnapshot("", "", List.of());

    /**
     * One row of the ledger.
     *
     * @param scope   {@link #MODULE}, {@link #ENGINE}, {@link #CONNECTOR}, or a scope of the commands and packs
     * @param name    the module, engine or connector id
     * @param grantee {@link #EVERYONE}, or a node key (engine entries)
     * @param on      on or off; null for a reset (no opinion)
     * @param reason  why it was changed
     * @param actor   who changed it
     * @param stamp   the hybrid-logical-clock stamp
     * @param origin  the node the change was made on
     * @param at      when it was made, null when the row does not say
     */
    public record Entry(String scope, String name, String grantee, Boolean on, String reason, String actor, long stamp, String origin, Instant at) {

        public Entry {
            grantee = grantee == null || grantee.isBlank() ? EVERYONE : grantee;
            reason = reason == null ? "" : reason;
            actor = actor == null ? "" : actor;
            origin = origin == null ? "" : origin;
        }

        public String key() {
            return scope + ":" + name + ":" + grantee;
        }

        /** True for a reset: the entry is kept (so a peer's older value cannot come back) but says nothing. */
        public boolean reset() {
            return on == null;
        }
    }

    public SwitchSnapshot {
        node = node == null ? "" : node;
        where = where == null ? "" : where;
        entries = entries == null ? List.of() : entries.stream().sorted(Comparator.comparing(Entry::key)).toList();
    }

    /** The {@code *} entry of a switch that applies to the whole cluster (modules, connectors), resets included. */
    public Optional<Entry> all(String scope, String name) {
        return find(scope, name, EVERYONE);
    }

    /** This node's own entry of a switch (engines), resets included; empty when the node key is unknown. */
    public Optional<Entry> mine(String scope, String name) {
        return node.isEmpty() ? Optional.empty() : find(scope, name, node);
    }

    private Optional<Entry> find(String scope, String name, String grantee) {
        String id = norm(name);
        return entries.stream().filter(e -> e.scope().equals(scope) && norm(e.name()).equals(id) && e.grantee().equals(grantee)).findFirst();
    }

    /** A module's ledger value: the {@code *} entry's, null when there is none or it was reset. */
    public Boolean module(String id) {
        return all(MODULE, id).map(Entry::on).orElse(null);
    }

    /** A connector's ledger value: the {@code *} entry's, null when there is none or it was reset. */
    public Boolean connector(String id) {
        return all(CONNECTOR, id).map(Entry::on).orElse(null);
    }

    /** An engine's ledger value on this node: this node's entry, else the {@code *} entry; null when neither says. */
    public Boolean engine(String id) {
        Boolean mine = mine(ENGINE, id).map(Entry::on).orElse(null);
        return mine != null ? mine : all(ENGINE, id).map(Entry::on).orElse(null);
    }

    /** Every module the ledger switches (on or off), by id; resets left out. */
    public Map<String, Boolean> modules() {
        Map<String, Boolean> out = new TreeMap<>();
        entries.stream().filter(e -> MODULE.equals(e.scope()) && EVERYONE.equals(e.grantee()) && !e.reset()).forEach(e -> out.put(norm(e.name()), e.on()));
        return out;
    }

    /**
     * The engine switches of this node as settings, {@code drishti.engines.<id>.enabled} = {@code true} or {@code false}: what the
     * {@code switch ledger} property source holds, so every reader of an engine's switch sees the ledger with no change of its own.
     */
    public Map<String, Object> engineSettings() {
        Map<String, Object> out = new TreeMap<>();
        for (Entry e : entries) {
            if (ENGINE.equals(e.scope())) {
                Boolean v = engine(e.name());
                if (v != null) {
                    out.put("drishti.engines." + norm(e.name()) + ".enabled", v.toString());
                }
            }
        }
        return out;
    }

    private static String norm(String id) {
        return id == null ? "" : id.strip().toLowerCase(Locale.ROOT);
    }
}
