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
package com.ash.drishtiplatform.framework.server.settings;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.identity.OverrideStore;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Changes to settings proposed in Admin → Configuration and decided by a second administrator (four eyes; docs/guides/OPERATIONS_GUIDE.md, "The
 * configuration editor"). A proposal names a key, the area whose settings hold it ({@code server}, {@code engines} or {@code console}), the
 * new value and why. Nothing changes until another administrator approves it: the person who proposed may withdraw it, never approve or
 * reject it. An approved change is a row of {@code drishti_override} (scope {@code setting}, name {@code <area>/<key>}), the store the connector
 * edits use: no operator file is written, the value in effect is the file's value replaced in memory by the row, the cluster shares it with
 * the switches, and every earlier value is kept (a reset and a restore are proposals too: {@link #proposeReset}, {@link #proposeRestore}, decided by a second administrator like any change). Secrets are never proposed here (they stay
 * in the environment or a secrets file). Every step is an audit entry. The proposals are kept in one JSON file under the data folder, written
 * atomically.
 */
public final class SettingProposals {

    /** One proposal. {@code state}: proposed, approved, rejected or withdrawn; {@code applied}: its override row written. */
    public record Proposal(String id, String key, String area, String value, String was, String reason, String proposedBy, String proposedAt,
            String state, String decidedBy, String decidedAt, String comment, boolean applied, String kind, String revision) {

        /** {@code set} (also a proposal filed before kinds existed), {@code reset} or {@code restore}. */
        public String kindOrSet() {
            return kind == null || kind.isEmpty() ? SET : kind;
        }

        Proposal decided(String newState, String by, String at, String why) {
            return new Proposal(id, key, area, value, was, reason, proposedBy, proposedAt, newState, by, at, why, applied, kind, revision);
        }

        Proposal asApplied() {
            return new Proposal(id, key, area, value, was, reason, proposedBy, proposedAt, state, decidedBy, decidedAt, comment, true, kind, revision);
        }
    }

    /** The kinds of proposal: a new value, a reset (the file's value back) or a restore of an earlier value. */
    public static final String SET = "set";
    public static final String RESET = "reset";
    public static final String RESTORE = "restore";
    static final String FILE_VALUE = "(the file's value)";
    static final Set<String> AREAS = Set.of("server", "engines", "console");
    private static final Pattern KEY = Pattern.compile("[a-z][a-z0-9_.\\-\\[\\]]{0,159}");
    private static final Pattern SECRET = Pattern.compile("(?i).*(secret|password|passwd|passphrase|token|credential|api-?key|private).*");
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int KEEP = 500;

    private final Path store;
    private final OverrideStore overrides;
    private final AuditLog audit;
    private final Clock clock;

    /**
     * @param store the proposals' file ({@code <drishti.data.dir>/settings/proposals.json})
     * @param overrides the override store an approval writes its row to (the one the connector edits use)
     */
    public SettingProposals(Path store, OverrideStore overrides, AuditLog audit, Clock clock) {
        this.store = store;
        this.overrides = overrides;
        this.audit = audit;
        this.clock = clock;
    }

    /** Newest first. */
    public synchronized List<Proposal> list() {
        List<Proposal> all = new ArrayList<>(read());
        java.util.Collections.reverse(all);
        return all;
    }

    /** Files a proposal; refused for a secret, an unknown area, a malformed key or a second open proposal of the same key. */
    public synchronized Proposal propose(String key, String area, String value, String was, String reason, String by) {
        String k = key == null ? "" : key.strip();
        if (!KEY.matcher(k).matches()) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "not a setting's key: " + key);
        }
        if (!AREAS.contains(area)) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "settings of " + area + " are changed in their own files or screens, not here");
        }
        if (SECRET.matcher(k).matches()) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "a secret is never proposed here: set " + k + " in the environment or the secrets file");
        }
        if (value == null || value.length() > 2000 || value.contains("\n")) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "the value must be one line of at most 2000 characters");
        }
        if (reason == null || reason.isBlank()) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "say why: the approver reads it");
        }
        return file(k, area, value, was, reason, by, SET, "");
    }

    /** Files a proposal to reset a setting (the file's value back); nothing changes until a second administrator approves it. */
    public synchronized Proposal proposeReset(String area, String key, String reason, String by) {
        requireArea(area);
        Active now = overrides.find(OverrideStore.SETTING, name(area, key)).filter(d -> !d.removed()).map(d -> new Active(area, key, d.document(), "", "", 0, ""))
                .orElseThrow(() -> new DrishtiException(ErrorCode.PROPOSAL_NOT_FOUND, key + " has no override to reset"));
        requireReason(reason);
        return file(key, area, FILE_VALUE, now.value(), reason, by, RESET, "");
    }

    /** Files a proposal to put an earlier value of a setting's override back; nothing changes until a second administrator approves it. */
    public synchronized Proposal proposeRestore(String area, String key, String revision, String reason, String by) {
        Earlier e = earlier(area, key, revision);
        requireReason(reason);
        String now = overrides.find(OverrideStore.SETTING, name(area, key)).filter(d -> !d.removed()).map(d -> d.document()).orElse("");
        return file(key, area, e.reset() ? FILE_VALUE : e.value(), now, reason, by, RESTORE, revision);
    }

    private static void requireReason(String reason) {
        if (reason == null || reason.isBlank()) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "say why: the approver reads it");
        }
    }

    private Proposal file(String key, String area, String value, String was, String reason, String by, String kind, String revision) {
        String k = key == null ? "" : key.strip();
        List<Proposal> all = new ArrayList<>(read());
        if (all.stream().anyMatch(p -> p.key().equals(k) && p.area().equals(area) && "proposed".equals(p.state()))) {
            throw new DrishtiException(ErrorCode.PROPOSAL_CONFLICT, k + " already has a change waiting for approval: decide that one first");
        }
        Proposal p = new Proposal(newId(), k, area, value, was == null ? "" : was, reason.strip(), by, now(), "proposed", "", "", "", false, kind, revision);
        all.add(p);
        write(all);
        audit.record(by, "setting-proposed", "setting/" + k, kind + " | " + area + " | " + value + " | " + p.reason());
        return p;
    }

    /** Approves or rejects; four eyes: never your own. An approval is applied at once: a row of the override store. */
    public synchronized Proposal decide(String id, boolean approve, String comment, String by) {
        List<Proposal> all = new ArrayList<>(read());
        int at = indexOf(all, id);
        Proposal p = all.get(at);
        if (!"proposed".equals(p.state())) {
            throw new DrishtiException(ErrorCode.PROPOSAL_CONFLICT, "proposal " + id + " is already " + p.state());
        }
        if (p.proposedBy().equals(by)) {
            throw new DrishtiException(ErrorCode.FOUR_EYES, "four eyes: a second administrator decides your proposal");
        }
        Proposal out = p.decided(approve ? "approved" : "rejected", by, now(), comment == null ? "" : comment.strip());
        if (approve) {
            String why = "proposal " + p.id() + " by " + p.proposedBy() + (out.comment().isEmpty() ? "" : ": " + out.comment());
            switch (p.kindOrSet()) {
                case RESET -> {
                    if (overrides.find(OverrideStore.SETTING, name(p.area(), p.key())).filter(d -> !d.removed()).isEmpty()) {
                        throw new DrishtiException(ErrorCode.PROPOSAL_NOT_FOUND, p.key() + " has no override to reset any more: reject this proposal");
                    }
                    overrides.set(OverrideStore.SETTING, name(p.area(), p.key()), "", true, "reset: " + why, by);
                }
                case RESTORE -> {
                    Earlier e = earlier(p.area(), p.key(), p.revision());
                    overrides.set(OverrideStore.SETTING, name(p.area(), p.key()), e.value(), e.reset(), "restored from version " + e.version() + ": " + why, by);
                }
                default -> overrides.set(OverrideStore.SETTING, name(p.area(), p.key()), p.value(), false, why, by);
            }
            out = out.asApplied();
        }
        all.set(at, out);
        write(all);
        audit.record(by, approve ? "setting-approved" : "setting-rejected", "setting/" + p.key(), p.kindOrSet() + " | " + p.area() + " | " + p.value() + " | proposed by "
                + p.proposedBy() + (out.comment().isEmpty() ? "" : " | " + out.comment()));
        return out;
    }

    /** The proposer takes it back. */
    public synchronized Proposal withdraw(String id, String by) {
        List<Proposal> all = new ArrayList<>(read());
        int at = indexOf(all, id);
        Proposal p = all.get(at);
        if (!"proposed".equals(p.state()) || !p.proposedBy().equals(by)) {
            throw new DrishtiException(ErrorCode.PROPOSAL_CONFLICT, "only its proposer withdraws a proposal still waiting");
        }
        Proposal out = p.decided("withdrawn", by, now(), "");
        all.set(at, out);
        write(all);
        audit.record(by, "setting-withdrawn", "setting/" + p.key(), p.area());
        return out;
    }

    // ---- the override rows ----------------------------------------------------------------------------------------------------

    /** The row name of a setting: {@code <area>/<key>}. */
    static String name(String area, String key) {
        return area + "/" + key;
    }

    /** One setting's override in force. */
    public record Active(String area, String key, String value, String actor, String reason, long version, String at) {}

    /** One earlier value of a setting, newest first. */
    public record Earlier(String id, String value, boolean reset, long version, String actor, String reason, String at) {}

    /** The overrides in force for an area ({@code server}, {@code engines} or {@code console}), by key. */
    public List<Active> active(String area) {
        requireArea(area);
        String prefix = area + "/";
        List<Active> out = new ArrayList<>();
        overrides.entries().stream().filter(d -> OverrideStore.SETTING.equals(d.scope()) && !d.removed() && d.name().startsWith(prefix)).forEach(d ->
                out.add(new Active(area, d.name().substring(prefix.length()), d.document(), d.actor(), d.reason(), d.version(),
                        d.at() == null ? "" : d.at().toString())));
        return out;
    }

    /** The earlier values of a setting's override, newest first (a reset is one of them). */
    public List<Earlier> history(String area, String key) {
        requireArea(area);
        return overrides.history(OverrideStore.SETTING, name(area, key)).stream().map(r -> new Earlier(r.id(), r.document(), r.removed(), r.version(),
                r.actor(), r.reason(), r.at() == null ? "" : r.at().toString())).toList();
    }

    private Earlier earlier(String area, String key, String revision) {
        requireArea(area);
        return history(area, key).stream().filter(h -> h.id().equals(revision)).findFirst()
                .orElseThrow(() -> new DrishtiException(ErrorCode.PROPOSAL_NOT_FOUND, "no earlier value " + revision + " of " + key));
    }

    private static void requireArea(String area) {
        if (!AREAS.contains(area)) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "no such area of settings: " + area);
        }
    }

    // ---- the store ----------------------------------------------------------------------------------------------------------------

    private List<Proposal> read() {
        if (!Files.isRegularFile(store)) {
            return List.of();
        }
        try {
            return JSON.readValue(java.nio.file.Files.readAllBytes(store), new TypeReference<List<Proposal>>() { });
        } catch (IOException e) {
            throw new DrishtiException(ErrorCode.PROPOSAL_CONFLICT, "the proposals file " + store + " cannot be read: " + e.getMessage(), e);
        }
    }

    private void write(List<Proposal> all) {
        List<Proposal> kept = all.size() > KEEP ? all.subList(all.size() - KEEP, all.size()) : all;
        try {
            Files.createDirectories(store.toAbsolutePath().getParent());
            Path tmp = com.ash.drishtiplatform.framework.common.TempFiles.createFile(store.toAbsolutePath().getParent(), "proposals-writing-", ".tmp");
            JSON.writerWithDefaultPrettyPrinter().writeValue(tmp.toFile(), kept);
            move(tmp, store);
        } catch (IOException e) {
            throw new DrishtiException(ErrorCode.PROPOSAL_CONFLICT, "the proposals file " + store + " cannot be written: " + e.getMessage(), e);
        }
    }

    private static void move(Path tmp, Path to) throws IOException {
        try {
            Files.move(tmp, to, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException x) {
            Files.move(tmp, to, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static int indexOf(List<Proposal> all, String id) {
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).id().equals(id)) {
                return i;
            }
        }
        throw new DrishtiException(ErrorCode.PROPOSAL_NOT_FOUND, "no proposal " + id);
    }

    private String now() {
        return clock.instant().toString();
    }

    private static String newId() {
        byte[] b = new byte[6];
        RANDOM.nextBytes(b);
        return "SP-" + HexFormat.of().formatHex(b);
    }

    /** The answer of the list, for the page. */
    public static Map<String, Object> answer(List<Proposal> list) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("proposals", list);
        return out;
    }
}
