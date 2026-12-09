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
import com.ash.drishtiplatform.framework.module.runtime.Dmod;
import com.ash.drishtiplatform.framework.module.runtime.DmodManifest;
import com.ash.drishtiplatform.framework.module.runtime.ModuleBoot;
import com.ash.drishtiplatform.framework.module.runtime.ModuleIds;
import com.ash.drishtiplatform.framework.registry.AccessRegistry;
import com.ash.drishtiplatform.framework.registry.ModuleManifest;
import com.ash.drishtiplatform.framework.registry.ModuleState;
import com.ash.drishtiplatform.framework.server.modules.ModuleSetProposals.Proposal;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * The rules of {@code module add / remove / status / list --available} and of Admin → Modules (contract {@value ModuleClusterView#CONTRACT}):
 * what a request must say, what may be added (a package in a module folder, or a {@code .dmod} an operator named on this machine: never bytes
 * from the browser), what may be removed (not the core, not what an installed module requires), the four eyes of a production installation
 * (a proposal in the Approvals inbox, decided by a second administrator), and the audit of every step. The action itself goes through the one
 * {@link ModuleSetService}; this class never loads or unloads anything, and answers success only when the service did.
 */
@Component
public final class ModuleSetCoordinator {

    /** The named permission that adds and removes modules (a role's permission; an administrator holds every one). */
    public static final String PERMISSION = "modules:install";
    /** The longest reason kept. */
    public static final int MAX_REASON = 500;
    /** {@code drishti.modules.four-eyes}: {@code auto} (on for the production profile), {@code on} or {@code off}. */
    public static final String FOUR_EYES_SETTING = "drishti.modules.four-eyes";

    private static final Pattern ROLE = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_.-]{0,63}");
    private static final SecureRandom RANDOM = new SecureRandom();

    /** One step of the audit trail. */
    @FunctionalInterface
    public interface Audit {
        void record(String user, String action, String target, String detail);
    }

    /**
     * A package in a module folder.
     *
     * @param id       the module's id ({@code null} when the package does not read)
     * @param version  its version
     * @param title    its title
     * @param file     the file's absolute path
     * @param bytes    its size
     * @param sha256   the hash of the file
     * @param requires the modules it requires (not the optional ones)
     * @param problem  why it cannot be added, or null
     */
    public record Available(String id, String version, String title, String file, long bytes, String sha256, List<String> requires, String problem) {
        Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", id);
            m.put("version", version);
            m.put("title", title);
            m.put("file", file);
            m.put("fileName", Path.of(file).getFileName().toString());
            m.put("bytes", bytes);
            m.put("sha256", sha256);
            m.put("short", sha256 == null ? null : sha256.substring(0, ModuleBoot.HASH_DIGITS / 2));
            m.put("requires", requires);
            m.put("addable", problem == null);
            m.put("problem", problem);
            return m;
        }
    }

    /**
     * The answer to an add or a remove.
     *
     * @param action   {@code add} or {@code remove}
     * @param module   the module's id
     * @param version  the version, or null
     * @param mode     {@code applied} (the service did it) or {@code proposed} (a second administrator decides)
     * @param state    the module-set state reached ({@code staged}, {@code active}, {@code leaving}) or {@code pending}
     * @param message  one sentence
     * @param proposal the proposal when {@code mode} is {@code proposed}, else null
     */
    public record Result(String action, String module, String version, String mode, String state, String message, Proposal proposal) {
        public Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("contract", ModuleClusterView.CONTRACT);
            m.put("action", action);
            m.put("module", module);
            m.put("version", version);
            m.put("mode", mode);
            m.put("state", state);
            m.put("message", message);
            m.put("proposal", proposal == null ? null : proposalMap(proposal));
            return m;
        }
    }

    private final Supplier<Map<String, ModuleState>> installed;
    private final Function<String, List<String>> requiresOf;
    private final Supplier<List<Path>> folders;
    private final Supplier<ModuleSetService> service;
    private final BooleanSupplier fourEyes;
    private final Audit audit;
    private final ModuleSetProposals proposals;
    private final Clock clock;
    private final java.util.function.IntSupplier members;

    /** For tests: every input given. */
    public ModuleSetCoordinator(Supplier<Map<String, ModuleState>> installed, Function<String, List<String>> requiresOf, Supplier<List<Path>> folders,
            Supplier<ModuleSetService> service, BooleanSupplier fourEyes, Audit audit, ModuleSetProposals proposals, Clock clock) {
        this(installed, requiresOf, folders, service, fourEyes, audit, proposals, clock, () -> 1);
    }

    /** For tests and the bean: {@code members} is how many members the cluster has (1 for a single server). */
    public ModuleSetCoordinator(Supplier<Map<String, ModuleState>> installed, Function<String, List<String>> requiresOf, Supplier<List<Path>> folders,
            Supplier<ModuleSetService> service, BooleanSupplier fourEyes, Audit audit, ModuleSetProposals proposals, Clock clock,
            java.util.function.IntSupplier members) {
        this.members = members;
        this.installed = installed;
        this.requiresOf = requiresOf;
        this.folders = folders;
        this.service = service;
        this.fourEyes = fourEyes;
        this.audit = audit;
        this.proposals = proposals;
        this.clock = clock;
    }

    @org.springframework.beans.factory.annotation.Autowired
    public ModuleSetCoordinator(AccessRegistry registry, ObjectProvider<ModuleSetService> service, AuditLog audit, Environment env,
            ObjectProvider<com.ash.drishtiplatform.framework.server.net.DigestService> digests) {
        this(() -> {
            Map<String, ModuleState> m = new LinkedHashMap<>();
            registry.modules().stream().filter(ModuleState::installed).forEach(s -> m.put(s.id(), s));
            return m;
        }, id -> registry.manifest(id).map(ModuleManifest::requires).orElse(List.of()),
                () -> {
                    Path home = ModuleBoot.processHome(env::getProperty);
                    return home == null ? List.of() : List.of(home);
                }, () -> service.getIfAvailable(() -> ModuleSetService.UNAVAILABLE),
                () -> fourEyesOn(env), audit::record,
                new ModuleSetProposals(Path.of(env.getProperty("drishti.data.dir", com.ash.drishtiplatform.framework.common.support.Roots.data()), "modules", "proposals.json")),
                Clock.systemUTC(), () -> {
                    com.ash.drishtiplatform.framework.server.net.DigestService d = digests.getIfAvailable();
                    if (d == null) {
                        return 1;
                    }
                    int live = (int) d.table().nodes().stream().filter(n -> n.member().state() != com.ash.drishtiplatform.framework.net.member.MemberState.LEFT).count();
                    // a cluster is decided by the configuration (seeds, saved members), not by who is up now: a node whose peer left
                    // gracefully is still one of a cluster (a rolling restart of two nodes)
                    return members(live, d.configuredAsCluster());
                });
        this.required = new RequiredModules(env, registry);
        try {
            this.distribution = com.ash.drishtiplatform.framework.packs.ModuleSetPlan.plan((org.springframework.core.env.ConfigurableEnvironment) env).base().name();
        } catch (RuntimeException e) {
            this.distribution = null;
        }
    }

    /** The application's required modules (null: none known, as in a test that builds this alone). */
    private volatile RequiredModules required;

    /** How many members the cluster has now (1 for a single server). */
    public int clusterMembers() {
        return Math.max(1, members.getAsInt());
    }

    /** The members to count: a node configured into a cluster is never alone, however many of its peers have left. */
    static int members(int live, boolean configuredAsCluster) {
        return configuredAsCluster ? Math.max(2, live) : live;
    }

    /** The distribution file this server started with (null: none named). */
    private volatile String distribution;

    /** For tests: names the distribution file the words point to. */
    public ModuleSetCoordinator distribution(String file) {
        this.distribution = file;
        return this;
    }

    /** The cluster words for this server: with a distribution named, a placed package is only available until the file lists it. */
    public String clusterWords() {
        return clusterWords(clusterMembers(), distribution);
    }

    public static String clusterWords(int members) {
        return clusterWords(members, null);
    }

    /** The words that refuse a run-time add or remove on a cluster (409 {@code DRS-1033}); shown by the CLI and Admin → Modules. */
    public static String clusterWords(int members, String distribution) {
        return "this server is one of " + members + " in a cluster, and a module is not added or removed on a cluster while it runs: every node "
                + "must load the same set, and adding or removing a module on all nodes at once comes in a later release. Nothing was changed. "
                + "Copy the module's file into the modules folder of every node (or remove it from every node) and restart the nodes one at a time"
                + (distribution == null ? "" : ". A placed package is only available to the set: list it under modules: in " + distribution
                        + " on every node as well, otherwise the restart does not add it");
    }

    private void requireSingleNode(String what) {
        int n = clusterMembers();
        if (n > 1) {
            throw new DrishtiException(ErrorCode.MODULE_SET_CLUSTER, what + " while the server runs: " + clusterWords(n, distribution));
        }
    }

    private static boolean fourEyesOn(Environment env) {
        String v = env.getProperty(FOUR_EYES_SETTING, "auto").strip().toLowerCase(Locale.ROOT);
        return switch (v) {
            case "on", "true" -> true;
            case "off", "false" -> false;
            default -> "production".equals(com.ash.drishtiplatform.framework.server.profile.ProductionProfile.name(env));
        };
    }

    // -- what the page and the commands read -------------------------------------------------------------------------

    /** Whether add and remove wait for a second administrator. */
    public boolean fourEyes() {
        return fourEyes.getAsBoolean();
    }

    /** Whether a runtime stands behind add and remove. */
    public boolean runtimeAvailable() {
        return service.get().available() && clusterMembers() == 1;
    }

    /** The module folders offered. */
    public List<Path> folders() {
        return folders.get();
    }

    /** Every proposal, oldest first. */
    public List<Proposal> proposals() {
        return proposals.all();
    }

    /** One proposal, or null. */
    public Proposal proposal(String id) {
        return proposals.find(id);
    }

    /** Packages in the folders that the module set does not name, by id then version; a package that does not read is listed with its problem. */
    public List<Available> available() {
        Set<String> have = installed.get().keySet();
        List<Available> out = new ArrayList<>();
        for (Path folder : folders.get()) {
            for (Path p : ModuleBoot.packages(folder)) {
                Available a = read(p);
                if (a.id() == null || !have.contains(a.id())) {
                    out.add(a);
                }
            }
        }
        out.sort(java.util.Comparator.comparing((Available a) -> String.valueOf(a.id())).thenComparing(a -> String.valueOf(a.version())));
        return out;
    }

    /** Reads a package's manifest and hash; never throws. */
    Available read(Path file) {
        String name = file.toAbsolutePath().normalize().toString();
        long size = 0;
        try {
            size = Files.size(file);
            String sha;
            try (InputStream in = Files.newInputStream(file)) {
                sha = Dmod.sha256(in);
            }
            try (ZipFile z = new ZipFile(file.toFile())) {
                ZipEntry e = z.getEntry(DmodManifest.FILE);
                if (e == null) {
                    return new Available(null, null, null, name, size, sha, List.of(), "it has no " + DmodManifest.FILE + ": not a module package");
                }
                DmodManifest m;
                try (InputStream in = z.getInputStream(e)) {
                    m = DmodManifest.read(in, name);
                }
                List<String> req = m.requires().stream().filter(r -> !r.optional()).map(DmodManifest.Requirement::id).toList();
                return new Available(m.id(), m.version(), m.title(), name, size, sha, req, null);
            }
        } catch (IOException | RuntimeException e) {
            return new Available(null, null, null, name, size, null, List.of(), "it does not read as a module package: " + e.getMessage());
        }
    }

    /** The modules installed and on that require {@code id}: what stops its removal. */
    public List<String> requiredBy(String id) {
        return installed.get().values().stream().filter(s -> !s.id().equals(id) && s.on())
                .filter(s -> requiresOf.apply(s.id()).contains(id)).map(ModuleState::id).sorted().toList();
    }

    /** Facts per module for Admin → Modules: whether it is required, who requires it, whether it may be removed and what says no. */
    public Map<String, Object> removal(String id) {
        List<String> by = requiredBy(id);
        boolean core = ModuleManifest.CORE.equals(id);
        RequiredModules req = required;
        boolean fixed = !core && req != null && req.is(id);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("required", core || fixed);
        m.put("requiredBy", by);
        m.put("removable", !core && !fixed && by.isEmpty());
        m.put("removeNote", core ? "the core is always on" : fixed ? "part of " + req.application() + ": always on, it cannot be removed"
                : by.isEmpty() ? null : "required by " + String.join(", ", by) + ": remove those first");
        return m;
    }

    // -- add and remove ----------------------------------------------------------------------------------------------

    /**
     * Validates, then adds through the service, or (four eyes) records a proposal. {@code 400} for a bad request, {@code 404} for an unknown
     * package, {@code 409} for one already installed or whose requirements are missing, {@code 503} while no runtime stands behind it.
     */
    public Result add(ModuleSetService.Add r, String actor) {
        requireSingleNode("adding a module is refused");
        String reason = reason(r.reason(), "adding a module");
        boolean byFile = r.file() != null && !r.file().isBlank();
        boolean byId = r.module() != null && !r.module().isBlank();
        if (byFile == byId) {
            throw bad("an add names the module (an id from module list --available) or a file (the .dmod on this machine), one of the two");
        }
        Available pkg = byFile ? fromFile(r.file()) : fromId(r.module());
        if (pkg.problem() != null) {
            throw bad(pkg.file() + ": " + pkg.problem());
        }
        if (!ModuleIds.isValid(pkg.id())) {
            throw bad("the module id '" + pkg.id() + "' is not valid: " + ModuleIds.MESSAGE);
        }
        if (installed.get().containsKey(pkg.id())) {
            throw new DrishtiException(ErrorCode.LIFECYCLE_REFUSED, pkg.id() + " is already installed; remove it first to add another build");
        }
        List<String> missing = pkg.requires().stream().filter(x -> !installed.get().containsKey(x)).toList();
        if (!missing.isEmpty()) {
            throw new DrishtiException(ErrorCode.LIFECYCLE_REFUSED, pkg.id() + " requires " + String.join(", ", missing)
                    + ", which " + (missing.size() == 1 ? "is" : "are") + " not installed: add " + (missing.size() == 1 ? "it" : "them") + " first");
        }
        String entitle = entitle(r.entitle());
        ModuleSetService.Add req = new ModuleSetService.Add(pkg.id(), pkg.file(), entitle, reason, r.goWithout());
        if (fourEyes()) {
            requireRuntime("adding a module");
            Proposal p = propose(new Proposal(newId(), "add", pkg.id(), pkg.version(), pkg.file(), entitle, r.goWithout(), reason, actor,
                    clock.instant().toString(), "pending", null, null, null));
            return new Result("add", pkg.id(), pkg.version(), "proposed", "pending", "waits for a second administrator (Approvals, kind module)", p);
        }
        return applied(service.get().add(req, actor), actor, reason);
    }

    /** Validates, then removes through the service, or (four eyes) records a proposal. */
    public Result remove(ModuleSetService.Remove r, String actor) {
        requireSingleNode("removing a module is refused");
        String reason = reason(r.reason(), "removing a module");
        String id = r.module() == null ? "" : r.module().strip().toLowerCase(Locale.ROOT);
        if (id.isEmpty() || !ModuleIds.isValid(id)) {
            throw bad("a remove names the module by its id");
        }
        if (ModuleManifest.CORE.equals(id)) {
            throw bad("the core is always on: it cannot be removed");
        }
        ModuleState s = installed.get().get(id);
        if (s == null) {
            throw new DrishtiException(ErrorCode.MODULE_OFF, "no module '" + id + "' is installed here");
        }
        List<String> by = requiredBy(id);
        if (!by.isEmpty()) {
            throw new DrishtiException(ErrorCode.LIFECYCLE_REFUSED, id + " is required by " + String.join(", ", by) + ": remove "
                    + (by.size() == 1 ? "that module" : "those modules") + " first");
        }
        ModuleSetService.Remove req = new ModuleSetService.Remove(id, reason);
        if (fourEyes()) {
            requireRuntime("removing a module");
            Proposal p = propose(new Proposal(newId(), "remove", id, null, null, null, List.of(), reason, actor, clock.instant().toString(), "pending",
                    null, null, null));
            return new Result("remove", id, null, "proposed", "pending", "waits for a second administrator (Approvals, kind module)", p);
        }
        return applied(service.get().remove(req, actor), actor, reason);
    }

    // -- four eyes ---------------------------------------------------------------------------------------------------

    /**
     * A second administrator decides. Approve runs the add or remove through the service (a refusal there leaves the proposal waiting and is
     * thrown); reject needs a comment. Never the maker ({@code DRS-2007}).
     */
    public Proposal decide(String id, boolean approve, String comment, String by) {
        Proposal p = proposals.find(id);
        if (p == null) {
            throw new DrishtiException(ErrorCode.PROPOSAL_CONFLICT, "no module proposal '" + id + "'");
        }
        if (!p.pending()) {
            throw new DrishtiException(ErrorCode.PROPOSAL_CONFLICT, "the proposal is already " + p.state());
        }
        if (p.proposedBy().equals(by)) {
            throw new DrishtiException(ErrorCode.FOUR_EYES, "a second administrator decides a module change (four eyes); you may withdraw it");
        }
        String note = comment == null ? "" : comment.strip();
        if (!approve && note.isEmpty()) {
            throw bad("say why it is rejected");
        }
        String at = clock.instant().toString();
        if (approve) {
            requireSingleNode("the " + p.action() + " of " + p.module() + " is refused");
            ModuleSetService svc = service.get();
            if ("add".equals(p.action())) {
                svc.add(new ModuleSetService.Add(p.module(), p.file(), p.entitle(), p.reason(), p.goWithout()), p.proposedBy());
            } else {
                svc.remove(new ModuleSetService.Remove(p.module(), p.reason()), p.proposedBy());
            }
        }
        Proposal d = p.decided(approve ? "approved" : "rejected", by, at, note);
        proposals.replace(d);
        audit.record(by, approve ? "module-approved" : "module-rejected", "module/" + p.module(),
                p.action() + " | proposed by " + p.proposedBy() + " | " + p.reason() + (note.isEmpty() ? "" : " | " + note));
        return d;
    }

    /** The maker takes a proposal back. */
    public Proposal withdraw(String id, String by) {
        Proposal p = proposals.find(id);
        if (p == null || !p.pending() || !p.proposedBy().equals(by)) {
            throw new DrishtiException(ErrorCode.PROPOSAL_CONFLICT, "only its proposer withdraws a proposal that still waits");
        }
        Proposal d = p.decided("withdrawn", by, clock.instant().toString(), "");
        proposals.replace(d);
        audit.record(by, "module-withdrawn", "module/" + p.module(), p.action());
        return d;
    }

    private Proposal propose(Proposal p) {
        if (proposals.all().stream().anyMatch(x -> x.pending() && x.module().equals(p.module()))) {
            throw new DrishtiException(ErrorCode.PROPOSAL_CONFLICT, "a change of " + p.module() + " already waits for a decision");
        }
        proposals.add(p);
        audit.record(p.proposedBy(), "module-proposed", "module/" + p.module(), p.action() + " | " + p.reason() + " | four eyes");
        return p;
    }

    private Result applied(ModuleSetService.Outcome o, String actor, String reason) {
        audit.record(actor, "module-" + o.action(), "module/" + o.module(), o.state() + " | " + reason);
        return new Result(o.action(), o.module(), o.version(), "applied", o.state(), o.message(), null);
    }

    private void requireRuntime(String what) {
        if (!service.get().available()) {
            throw new DrishtiException(ErrorCode.MODULE_PART_UNAVAILABLE, what + " while the server runs is " + ModuleSetService.NOT_YET);
        }
    }

    // -- the request's parts -----------------------------------------------------------------------------------------

    private Available fromFile(String text) {
        Path p;
        try {
            p = Path.of(text.strip());
        } catch (java.nio.file.InvalidPathException e) {
            throw bad("'" + text + "' is not a path");
        }
        if (!p.isAbsolute()) {
            throw bad("the file is an absolute path on this machine: " + text);
        }
        if (!p.getFileName().toString().endsWith(ModuleBoot.EXTENSION)) {
            throw bad(text + " is not a " + ModuleBoot.EXTENSION + " package");
        }
        if (!Files.isRegularFile(p) || !Files.isReadable(p)) {
            throw new DrishtiException(ErrorCode.MODULE_OFF, "no readable file " + text + " on this machine (a package is added from a file an operator placed here; nothing is uploaded)");
        }
        return read(p);
    }

    private Available fromId(String id) {
        String want = id.strip().toLowerCase(Locale.ROOT);
        Optional<Available> a = available().stream().filter(x -> want.equals(x.id())).reduce((x, y) -> y);   // the newest version listed last
        if (a.isPresent()) {
            return a.get();
        }
        if (installed.get().containsKey(want)) {
            throw new DrishtiException(ErrorCode.LIFECYCLE_REFUSED, want + " is already installed");
        }
        throw new DrishtiException(ErrorCode.MODULE_OFF, "no available package '" + id + "' in the module folders (module list --available shows what is offered)");
    }

    /** {@code admins} (default), {@code everyone}, or roles separated by commas, normalised. */
    static String entitle(String text) {
        if (text == null || text.isBlank()) {
            return "admins";
        }
        List<String> parts = java.util.Arrays.stream(text.split(",")).map(String::strip).filter(s -> !s.isEmpty()).toList();
        if (parts.isEmpty()) {
            return "admins";
        }
        boolean words = parts.stream().anyMatch(s -> s.equals("admins") || s.equals("everyone"));
        if (words && parts.size() > 1) {
            throw bad("--entitle is admins, everyone, or roles separated by commas: not a mixture (" + text + ")");
        }
        for (String s : parts) {
            if (!ROLE.matcher(s).matches()) {
                throw bad("'" + s + "' is not a role name (entitle: admins, everyone, or roles separated by commas)");
            }
        }
        return String.join(",", parts);
    }

    private static String reason(String text, String what) {
        String r = text == null ? "" : text.strip();
        if (r.isEmpty() || r.length() > MAX_REASON) {
            throw bad(what + " needs a reason (at most " + MAX_REASON + " characters): it is kept in the audit log");
        }
        return r;
    }

    private static DrishtiException bad(String words) {
        return new DrishtiException(ErrorCode.BAD_REQUEST, words);
    }

    private static String newId() {
        return "mod-" + HexFormat.of().formatHex(RANDOM.generateSeed(6));
    }

    /** A proposal as the API says it. */
    public static Map<String, Object> proposalMap(Proposal p) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", p.id());
        m.put("action", p.action());
        m.put("module", p.module());
        m.put("version", p.version());
        m.put("file", p.file());
        m.put("entitle", p.entitle());
        m.put("reason", p.reason());
        m.put("proposedBy", p.proposedBy());
        m.put("proposedAt", p.proposedAt());
        m.put("state", p.state());
        m.put("decidedBy", p.decidedBy());
        m.put("decidedAt", p.decidedAt());
        m.put("comment", p.comment());
        return m;
    }
}
