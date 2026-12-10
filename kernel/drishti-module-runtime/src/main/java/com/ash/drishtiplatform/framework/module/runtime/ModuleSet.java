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
package com.ash.drishtiplatform.framework.module.runtime;

import com.ash.drishtiplatform.api.kernel.ledger.StampedDocument;
import com.ash.drishtiplatform.tools.codec.Hashes;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * The cluster's module set, as data and pure logic: the distribution's {@code modules:} plus the administrators' documents
 * ({@link ModuleSetDocument}, rows of the override store, scope {@link StampedDocument#MODULE_SCOPE}). A folder of {@code .dmod} files only
 * <em>offers</em>; the set decides what is installed. Nothing here touches the running server: the live snapshot (MM05b) calls
 * {@link #of}.
 *
 * <p>Rules:
 * <ul>
 * <li>No distribution named ({@code distributionModules} null): every offered package is the base set (a development folder, the drill,
 * {@code drishti.all}), so nothing changes for today's installs.</li>
 * <li>With a distribution: the base is its modules. A document that is active adds a module; a document that is {@code removed} or
 * {@code leaving} takes a base module out, <b>unless the distribution marks it required</b> (refused in words, the module stays); a staged
 * document adds nothing yet. With no distribution named the same holds when the staged package is the only one a folder offers for the id.</li>
 * <li>Two documents of one id: the newer by (stamp, node) wins, by {@link StampedDocument#newerThan}, the ledger's own rule.</li>
 * <li>A document naming a content hash selects the package with that hash; another package of the id is {@linkplain #available() available}.
 * Without a hash, one offered package is the package; two are refused in words (one id, one package).</li>
 * <li>A member that requires an absent module is reported in {@link #problems()}; nothing is added for it.</li>
 * </ul>
 * Immutable; every answer is a pure function of the arguments of {@link #of}.
 */
public final class ModuleSet {

    /** Where a module id stands in the set. */
    public enum Status {
        /** Not in the set and no folder offers it. */
        ABSENT,
        /** A folder offers it; the set does not name it. */
        AVAILABLE,
        /** Added and being prepared on the nodes; not loaded anywhere. */
        STAGED,
        /** In the set. */
        INSTALLED,
        /** On its way out: its routes are off, the set no longer names it. */
        LEAVING
    }

    /**
     * One package a folder offers.
     *
     * @param id the module id
     * @param version its version
     * @param contentHash SHA-256 of its {@code DMOD.MF} (empty for a development folder: it cannot be named by hash)
     * @param requires the ids it needs (not the optional ones)
     * @param apiPrefix the REST namespace its manifest declares ({@code api.prefix}, as {@code /api/v1/<prefix>}); empty when it declares none
     */
    public record Offered(String id, String version, String contentHash, List<String> requires, String apiPrefix) {

        public Offered {
            version = version == null ? "" : version;
            contentHash = contentHash == null ? "" : contentHash;
            requires = requires == null ? List.of() : List.copyOf(requires);
            apiPrefix = apiPrefix == null ? "" : apiPrefix;
        }

        /** An offer that declares no API namespace. */
        public Offered(String id, String version, String contentHash, List<String> requires) {
            this(id, version, contentHash, requires, "");
        }

        /** The offer of a verified package. */
        public static Offered of(DmodManifest manifest, String contentHash) {
            List<String> req = manifest.requires().stream().filter(r -> !r.optional()).map(DmodManifest.Requirement::id).toList();
            String prefix = manifest.api() == null || manifest.api().prefix() == null || manifest.api().prefix().isBlank() ? ""
                    : "/api/v1/" + manifest.api().prefix().strip();
            return new Offered(manifest.id(), manifest.version(), contentHash, req, prefix);
        }
    }

    private final boolean hasDistribution;
    private final Map<String, Offered> installed;          // id -> its package, or null when the file is not there yet
    private final Map<String, Status> status;
    private final Map<String, ModuleSetDocument> documents; // the winning, readable documents by id
    private final List<Offered> available;
    private final List<String> problems;
    private final String fingerprint;

    private ModuleSet(boolean hasDistribution, Map<String, Offered> installed, Map<String, Status> status, Map<String, ModuleSetDocument> documents,
            List<Offered> available, List<String> problems, String fingerprint) {
        this.hasDistribution = hasDistribution;
        this.installed = installed;
        this.status = status;
        this.documents = documents;
        this.available = available;
        this.problems = problems;
        this.fingerprint = fingerprint;
    }

    /**
     * Builds the set.
     *
     * @param distributionModules the ids the distribution names, or null when no distribution is named
     * @param requiredIds the distribution's {@code required: true} modules (always in the set; null is none)
     * @param documents the rows of scope {@link StampedDocument#MODULE_SCOPE}, removed rows included (null is none)
     * @param packagesOffered every package the module folders offer (null is none)
     */
    public static ModuleSet of(Collection<String> distributionModules, Collection<String> requiredIds, Collection<? extends StampedDocument> documents,
            Collection<Offered> packagesOffered) {
        List<String> problems = new ArrayList<>();
        boolean dist = distributionModules != null;
        Set<String> required = requiredIds == null ? Set.of() : new TreeSet<>(requiredIds);
        Map<String, List<Offered>> offered = new TreeMap<>();
        if (packagesOffered != null) {
            packagesOffered.stream().filter(o -> o != null && o.id() != null).forEach(o -> offered.computeIfAbsent(o.id(), k -> new ArrayList<>()).add(o));
        }
        Set<String> base = new TreeSet<>();
        if (dist) {
            base.addAll(distributionModules);
            base.addAll(required);
        } else {
            base.addAll(offered.keySet());
        }
        Map<String, StampedDocument> newest = newestRows(documents);
        Map<String, ModuleSetDocument> docs = new TreeMap<>();
        Set<String> members = new TreeSet<>(base);
        Set<String> staged = new TreeSet<>();
        Set<String> leaving = new TreeSet<>();
        for (StampedDocument row : newest.values()) {
            String id = row.name();
            if (ModuleSetStore.unset(row)) {
                continue;                                                // no document: the base decides, as if no row had been written
            }
            ModuleSetDocument d = null;
            if (!row.removed()) {
                try {
                    d = ModuleSetDocument.read(row.document());
                    if (!d.id().equals(id)) {
                        problems.add("The module set document stored as `" + id + "` names module `" + d.id() + "`; it is ignored.");
                        continue;
                    }
                    docs.put(id, d);
                } catch (IllegalArgumentException e) {
                    problems.add("The module set document of `" + id + "` is ignored: " + e.getMessage());
                    continue;
                }
            }
            boolean out = row.removed() || d.state() == ModuleSetDocument.State.LEAVING;
            if (out) {
                if (required.contains(id)) {
                    problems.add("`" + id + "` is required by the distribution: it cannot be removed, so it stays.");
                } else {
                    members.remove(id);
                    if (d != null) {
                        leaving.add(id);
                    }
                }
            } else if (d.state() == ModuleSetDocument.State.ACTIVE) {
                members.add(id);
                leaving.remove(id);
            } else if (!members.contains(id)) {
                staged.add(id);
            } else if (!dist && stagedOnly(d, offered.getOrDefault(id, List.of()))) {
                members.remove(id);                                      // no distribution named: the folder offers it, the staged document has not said Go yet
                staged.add(id);
            }
        }
        leaving.removeAll(members);
        // one package per member
        Map<String, Offered> chosen = new LinkedHashMap<>();
        Set<String> notChosen = new TreeSet<>();
        List<Offered> extra = new ArrayList<>();
        for (String id : members) {
            List<Offered> have = offered.getOrDefault(id, List.of());
            ModuleSetDocument d = docs.get(id);
            Offered pick = null;
            if (d != null && d.state() == ModuleSetDocument.State.ACTIVE && d.namesPackage()) {
                pick = have.stream().filter(o -> o.contentHash().equals(d.contentHash())).findFirst().orElse(null);
                if (pick == null) {
                    problems.add("`" + id + "` is waiting for its file: no folder offers the package with content hash " + d.contentHash() + ".");
                }
            } else if (have.size() == 1) {
                pick = have.get(0);
            } else if (have.size() > 1) {
                problems.add("`" + id + "` is offered by " + have.size() + " packages (versions " + versions(have)
                        + ") and the set names none of them: add it by content hash, or remove the extra file.");
            } else {
                problems.add("`" + id + "` is in the module set but no folder offers its package.");
            }
            chosen.put(id, pick);
            for (Offered o : have) {
                if (o != pick) {
                    extra.add(o);
                }
            }
        }
        // requires
        for (Map.Entry<String, Offered> e : chosen.entrySet()) {
            if (e.getValue() == null) {
                continue;
            }
            for (String r : e.getValue().requires()) {
                if (!members.contains(r)) {
                    problems.add("`" + e.getKey() + "` requires `" + r + "`, which is not in the module set; add `" + r + "` first.");
                }
            }
        }
        // available: offered, not chosen, not staged
        List<Offered> avail = new ArrayList<>(extra);
        for (Map.Entry<String, List<Offered>> e : offered.entrySet()) {
            if (!members.contains(e.getKey()) && !staged.contains(e.getKey())) {
                avail.addAll(e.getValue());
            }
        }
        avail.sort(Comparator.comparing(Offered::id).thenComparing(Offered::contentHash).thenComparing(Offered::version, VersionRange::compare));
        Map<String, Status> st = new TreeMap<>();
        offered.keySet().forEach(id -> st.put(id, Status.AVAILABLE));
        staged.forEach(id -> st.put(id, Status.STAGED));
        leaving.forEach(id -> st.put(id, Status.LEAVING));
        members.forEach(id -> st.put(id, Status.INSTALLED));
        java.util.Collections.sort(problems);
        return new ModuleSet(dist, chosen, st, docs, List.copyOf(avail), List.copyOf(new LinkedHashSet<>(problems)), fingerprint(members, chosen, docs, staged, leaving));
    }

    /** A staged document with no distribution named: nothing but the staged package is offered, so the id was in the base only because a folder offers it. */
    private static boolean stagedOnly(ModuleSetDocument d, List<Offered> have) {
        return d.state() == ModuleSetDocument.State.STAGED && (!d.namesPackage() || have.stream().allMatch(o -> o.contentHash().equals(d.contentHash())));
    }

    private static Map<String, StampedDocument> newestRows(Collection<? extends StampedDocument> rows) {
        Map<String, StampedDocument> out = new TreeMap<>();
        if (rows == null) {
            return out;
        }
        for (StampedDocument r : rows) {
            if (r == null || !StampedDocument.MODULE_SCOPE.equals(r.scope()) || r.name() == null) {
                continue;
            }
            StampedDocument held = out.get(r.name());
            if (held == null || wins(r, held)) {
                out.put(r.name(), r);
            }
        }
        return out;
    }

    /** The ledger's rule ({@link StampedDocument#newerThan}); only a full tie (same stamp and node) is settled by the text, so input order never matters. */
    private static boolean wins(StampedDocument a, StampedDocument b) {
        if (a.newerThan(b)) {
            return true;
        }
        if (b.newerThan(a)) {
            return false;
        }
        int c = a.document().compareTo(b.document());
        return c != 0 ? c > 0 : a.removed() && !b.removed();
    }

    private static String versions(List<Offered> have) {
        return have.stream().map(Offered::version).sorted(VersionRange::compare).toList().toString();
    }

    private static String fingerprint(Set<String> members, Map<String, Offered> chosen, Map<String, ModuleSetDocument> docs, Set<String> staged,
            Set<String> leaving) {
        StringBuilder sb = new StringBuilder("module-set-1\n");
        for (String id : members) {
            Offered o = chosen.get(id);
            ModuleSetDocument d = docs.get(id);
            sb.append("installed ").append(id).append(' ').append(o == null ? "-" : o.contentHash().isEmpty() ? o.version() : o.contentHash()).append(' ')
                    .append(d == null ? "" : d.entitle()).append('\n');
        }
        staged.forEach(id -> sb.append("staged ").append(id).append(' ').append(docs.get(id) == null ? "" : docs.get(id).contentHash()).append('\n'));
        leaving.forEach(id -> sb.append("leaving ").append(id).append('\n'));
        return HexFormat.of().formatHex(Hashes.digest("SHA-256").digest(sb.toString().getBytes(StandardCharsets.UTF_8)));
    }

    /** True when a distribution was named; false means every offered package is installed. */
    public boolean hasDistribution() {
        return hasDistribution;
    }

    /** The ids in the module set, sorted. */
    public List<String> installed() {
        return List.copyOf(new TreeSet<>(installed.keySet()));
    }

    /** The package chosen for an installed module; empty when the id is not installed or its file is not there yet. */
    public Optional<Offered> packageOf(String id) {
        return Optional.ofNullable(installed.get(id));
    }

    /** The document of a module (the winning one), when one is stored and readable. */
    public Optional<ModuleSetDocument> document(String id) {
        return Optional.ofNullable(documents.get(id));
    }

    /** Packages the folders offer that the set does not use: modules not in the set, and the other packages of a module that names a hash. Sorted. */
    public List<Offered> available() {
        return available;
    }

    public Status state(String id) {
        return status.getOrDefault(id, Status.ABSENT);
    }

    /** What is wrong, in words, sorted: a refused removal, a missing requirement, a file not there, two packages of one id, an unreadable document. */
    public List<String> problems() {
        return problems;
    }

    /**
     * A hash of what the set decides: the installed ids with their chosen package and entitlement, the staged and the leaving. Stable across
     * restarts and node order (it reads no stamp, node or time), so two nodes holding the same decision agree; the cluster digest carries it.
     */
    public String fingerprint() {
        return fingerprint;
    }
}
