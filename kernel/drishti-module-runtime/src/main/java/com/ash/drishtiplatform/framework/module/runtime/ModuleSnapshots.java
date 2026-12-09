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

import com.ash.drishtiplatform.framework.common.resolution.ModuleHomes;
import com.ash.drishtiplatform.api.kernel.ledger.StampedDocument;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;

/**
 * The one writer of the live module snapshot (i9f MM05b, KERNEL_AND_MODULES.md section 4.2): a snapshot is the homes every reader takes,
 * the boot result and the module set of the same moment, as one value in the one holder ({@link ModuleHomes.Holder}). The start publishes the
 * first one ({@link #publishBoot}); after it a change of the installed modules (MM06's add and remove) builds the whole next value outside
 * any lock and calls {@link #swap} with the version it read: the holder compares, sets and releases its lock, then tells the listeners on
 * the thread {@code module-snapshot}. Two writers at once: the second is refused with the version it lost to, and retries on purpose.
 *
 * <p>Also the decision of the start: the set of installed modules from the packages the folders offer ({@link #setOf}; with no distribution
 * named every offered package is installed, as always), and the boot result kept to that set ({@link #decide}).
 */
public final class ModuleSnapshots {

    private static final ModuleSnapshots PROCESS = new ModuleSnapshots(ModuleHomes.HOLDER);

    private final ModuleHomes.Holder holder;
    private final ModuleHomes.Holder.Writer writer;

    /**
     * The writer over a holder (a test's own; the process's is {@link #process()}): takes the holder's one {@link ModuleHomes.Holder.Writer},
     * so a holder has one {@code ModuleSnapshots} at most.
     */
    public ModuleSnapshots(ModuleHomes.Holder holder) {
        this.holder = Objects.requireNonNull(holder, "holder");
        this.writer = holder.writer();
    }

    /** The writer of this process's holder ({@link ModuleHomes#HOLDER}). */
    public static ModuleSnapshots process() {
        return PROCESS;
    }

    /** The holder written. */
    public ModuleHomes.Holder holder() {
        return holder;
    }

    /** The snapshot now. */
    public Optional<ModuleHomes.Snapshot> current() {
        return holder.snapshot();
    }

    /** The boot result of a snapshot. */
    public static Optional<ModuleBoot.Result> boot(ModuleHomes.Snapshot s) {
        return s == null ? Optional.empty() : s.part(ModuleBoot.Result.class);
    }

    /** The module set of a snapshot. */
    public static Optional<ModuleSet> set(ModuleHomes.Snapshot s) {
        return s == null ? Optional.empty() : s.part(ModuleSet.class);
    }

    /**
     * The start's snapshot: these homes (the boot's, with the site's overrides laid over), the boot result and the module set. The first
     * publish of a process tells no listener; a later one (a second start in one JVM) tells them like a swap.
     */
    public ModuleHomes.Swapped publishBoot(ModuleBoot.Result boot, ModuleHomes homes, ModuleSet set) {
        return writer.publish(homes, boot, set);
    }

    /**
     * Replaces the snapshot whole (MM06's door: an add or a remove builds the whole next value first). Refused ({@link ModuleHomes.SwapRefused})
     * when the holder is no longer at {@code expectedVersion}, and when called from a listener.
     */
    public ModuleHomes.Swapped swap(long expectedVersion, ModuleHomes homes, ModuleBoot.Result boot, ModuleSet set) {
        return writer.swap(expectedVersion, homes, boot, set);
    }

    /**
     * A test's restore ({@code ModuleSnapshotRestore}, after a test that booted modules in the JVM): the holder holds {@code saved}'s value
     * again at a new version, or nothing for null; the listeners hear it. Never a production path.
     */
    public ModuleHomes.Swapped restore(ModuleHomes.Snapshot saved) {
        return writer.restore(saved);
    }

    // ---- the start's decision -------------------------------------------------------------------------------------------------------------

    /** The packages a boot result offers: each booted module and each package it holds available, with its content hash. */
    public static List<ModuleSet.Offered> offered(ModuleBoot.Result r) {
        List<ModuleSet.Offered> out = new ArrayList<>();
        r.modules().values().forEach(m -> out.add(ModuleSet.Offered.of(m.manifest(), m.contentHash())));
        out.addAll(r.available());
        return out;
    }

    /**
     * The module set over the packages a boot offers (MM05a's {@link ModuleSet#of}): {@code distribution} null means no distribution named,
     * so every offered package is installed (the drill, development, {@code drishti.all}: exactly as before the set existed).
     */
    public static ModuleSet setOf(ModuleBoot.Result r, Collection<String> distribution, Collection<String> required,
            Collection<? extends StampedDocument> documents) {
        return ModuleSet.of(distribution, required, documents, offered(r));
    }

    /**
     * The content hash each module's winning set document names (an active document that names a package), for {@link ModuleBoot#boot}'s
     * choice between two packages of one id; null for an id no document names. The documents are merged by the ledger's rule (the set's).
     */
    public static Function<String, String> chosen(Collection<? extends StampedDocument> documents) {
        ModuleSet docs = ModuleSet.of(null, null, documents, List.of());
        return id -> docs.document(id).filter(d -> d.state() == ModuleSetDocument.State.ACTIVE && d.namesPackage())
                .map(ModuleSetDocument::contentHash).orElse(null);
    }

    /**
     * The boot result kept to the set: the modules the set installs stay; every other booted module becomes available (offered, not loaded).
     * The same result when the set installs every module (no distribution named).
     */
    public static ModuleBoot.Result decide(ModuleBoot.Result r, ModuleSet set) {
        List<String> installed = set.installed();
        if (installed.containsAll(r.modules().keySet())) {
            return r;
        }
        Map<String, ModuleBoot.Module> kept = new LinkedHashMap<>();
        List<ModuleSet.Offered> available = new ArrayList<>(r.available());
        r.modules().forEach((id, m) -> {
            if (installed.contains(id)) {
                kept.put(id, m);
            } else {
                available.add(ModuleSet.Offered.of(m.manifest(), m.contentHash()));
            }
        });
        available.sort(java.util.Comparator.comparing(ModuleSet.Offered::id).thenComparing(ModuleSet.Offered::version, VersionRange::compare));
        return new ModuleBoot.Result(kept, r.refused(), r.leftovers(), r.notes(), r.firstParty(), r.facts(), available);
    }
}
