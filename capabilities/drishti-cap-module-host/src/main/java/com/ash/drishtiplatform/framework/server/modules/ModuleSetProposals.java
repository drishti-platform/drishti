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

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;

/**
 * The four-eyes proposals to add or remove a module (a production installation: the Approvals inbox, kind {@code module}). One JSON file in
 * the data folder ({@code <data>/modules/proposals.json}), written whole through a temporary file; no table, no schema.
 */
public final class ModuleSetProposals {

    private static final ObjectMapper JSON = com.ash.drishtiplatform.framework.common.KernelJson.plainMapper();

    /**
     * One proposal.
     *
     * @param id         its id within the kind
     * @param action     {@code add} or {@code remove}
     * @param module     the module's id (for an add by file, the id the package declares)
     * @param version    the version of the package (add), or null
     * @param file       the absolute file of an add by path, or null
     * @param entitle    the add's entitlement, or null
     * @param goWithout  nodes not waited for
     * @param reason     the maker's reason
     * @param proposedBy the maker
     * @param proposedAt when (ISO-8601)
     * @param state      {@code pending}, {@code approved}, {@code rejected} or {@code withdrawn}
     * @param decidedBy  who decided, or null
     * @param decidedAt  when, or null
     * @param comment    the decider's note, or null
     */
    public record Proposal(String id, String action, String module, String version, String file, String entitle, List<String> goWithout,
            String reason, String proposedBy, String proposedAt, String state, String decidedBy, String decidedAt, String comment) {
        public Proposal {
            module = com.ash.drishtiplatform.framework.common.support.ModuleIdMap.current(module);         // proposals.json of before i9f: the current id (written back by the next change)
            goWithout = goWithout == null ? List.of() : List.copyOf(goWithout);
        }

        public boolean pending() {
            return "pending".equals(state);
        }

        Proposal decided(String s, String by, String at, String why) {
            return new Proposal(id, action, module, version, file, entitle, goWithout, reason, proposedBy, proposedAt, s, by, at, why);
        }
    }

    private final Path file;
    private static final long LOCK_SECONDS = 10;
    private final ReentrantLock lock = new ReentrantLock();

    public ModuleSetProposals(Path file) {
        this.file = file;
    }

    /** Takes the file's lock, bounded: a holder that does not let go in {@value #LOCK_SECONDS} s is an error in words, never a wait without end (guard mk-g9). */
    private void acquire() {
        try {
            if (!lock.tryLock(LOCK_SECONDS, java.util.concurrent.TimeUnit.SECONDS)) {
                throw new IllegalStateException("the module proposals file " + file + " stayed locked for " + LOCK_SECONDS + " s");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("interrupted while waiting for the module proposals file " + file, e);
        }
    }

    /** Every proposal, oldest first. */
    public List<Proposal> all() {
        acquire();
        try {
            if (!Files.isRegularFile(file)) {
                return List.of();
            }
            return List.copyOf(JSON.readValue(file.toFile(), new TypeReference<List<Proposal>>() {}));
        } catch (IOException e) {
            throw new UncheckedIOException("cannot read " + file, e);
        } finally {
            lock.unlock();
        }
    }

    /** The proposal with this id, or null. */
    public Proposal find(String id) {
        return all().stream().filter(p -> p.id().equals(id)).findFirst().orElse(null);
    }

    /** Adds a proposal. */
    public void add(Proposal p) {
        acquire();
        try {
            List<Proposal> all = new ArrayList<>(all());
            all.add(p);
            save(all);
        } finally {
            lock.unlock();
        }
    }

    /** Replaces the proposal of the same id. */
    public void replace(Proposal p) {
        acquire();
        try {
            List<Proposal> all = new ArrayList<>(all());
            for (int i = 0; i < all.size(); i++) {
                if (all.get(i).id().equals(p.id())) {
                    all.set(i, p);
                }
            }
            save(all);
        } finally {
            lock.unlock();
        }
    }

    private void save(List<Proposal> all) {
        try {
            Files.createDirectories(file.getParent());
            Path tmp = file.resolveSibling(file.getFileName() + ".part");
            JSON.writerWithDefaultPrettyPrinter().writeValue(tmp.toFile(), all);
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            throw new UncheckedIOException("cannot write " + file, e);
        }
    }
}
