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
import com.ash.drishtiplatform.framework.identity.SwitchLedger;
import com.ash.drishtiplatform.framework.registry.AccessRegistry;
import com.ash.drishtiplatform.framework.registry.Lens;
import com.ash.drishtiplatform.framework.registry.Licence;
import com.ash.drishtiplatform.framework.registry.ModuleManifest;
import com.ash.drishtiplatform.framework.registry.ModuleState;
import com.ash.drishtiplatform.framework.registry.Subject;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.framework.server.security.RoleCatalog;
import org.springframework.context.ApplicationEventPublisher;
import com.ash.drishtiplatform.api.kernel.api.security.Principal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * The module switch over REST (docs/architecture/KERNEL_AND_MODULES.md, docs/guides/OPERATIONS_GUIDE.md › Modules): every module with its state (installed,
 * licensed, enabled, on, why not), what it brings, whether it was loaded at this start; the licence; the lenses offered; and the
 * administrator's switch (an entry of the switch ledger for the whole cluster, never a file: i9b lane C, decision S1; audited with a
 * reason, taken at the next start). For administrators
 * only, never a token (the security settings' token-never list). {@code GET /api/v1/modules}, for anyone signed in, is what the console asks
 * for every door it draws (menus, the sitemap, the Build home, search, the command line and type-ahead, keys, Help, assets): the modules
 * loaded, those that are not (with why), the lenses open to the caller (with the modules each needs) and the functions the caller may not
 * use (each with its module and the words to say), decided as the person ({@link AccessRegistry#functionAllowed}: everyone may use every
 * function that is on, until per-person grants in 2.9.11.i).
 */
@RestController
public class ModuleAdminController {

    static final int MAX_REASON = 500;

    /**
     * A switch.
     *
     * @param module  the module's id
     * @param enabled on or off
     * @param reason  why (required)
     * @param grantee {@code role:<role>} or {@code role:*} (everyone): the change is of who is entitled to the module, not of its switch:
     *                {@code enabled} true grants, false denies (a deny wins over the person's other roles; an administrator is exempt); null: the switch
     */
    public record Change(String module, Boolean enabled, String reason, String grantee) {

        public Change(String module, Boolean enabled, String reason) {
            this(module, enabled, reason, null);
        }
    }

    private final AccessRegistry registry;
    private final ModuleConfiguration.Started started;
    private final Entitlements entitlements;
    private final AuditLog audit;
    private final ObjectProvider<SwitchLedger> ledger;

    public ModuleAdminController(AccessRegistry registry, ModuleConfiguration.Started started, Entitlements entitlements, AuditLog audit,
            ObjectProvider<SwitchLedger> ledger) {
        this.registry = registry;
        this.started = started;
        this.entitlements = entitlements;
        this.audit = audit;
        this.ledger = ledger;
    }

    /**
     * Admin → Modules (contract {@value ModuleClusterView#CONTRACT}, KERNEL_AND_MODULES.md section 4.2.2): every module with its switch
     * (this node's settings) and, across the cluster's nodes, the modules × nodes matrix of content hashes booted, each node's fingerprint
     * and whether it agrees, the problems (stale, refused, need not met, library copies, nodes that differ) and the install steps.
     */
    @GetMapping("/api/v1/admin/modules")
    public Map<String, Object> list(@RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        Map<String, Object> answer = cluster(switches());
        ModuleSetCoordinator c = setCoordinator;
        return c == null ? answer : ModuleSetView.extend(answer, c, entitlements.holds(p, ModuleSetCoordinator.PERMISSION));
    }

    /**
     * One module, or all of them, as the cluster sees it ({@code module status [id]}): the answer of {@link #list} with the rows narrowed to the
     * module; {@code 404 DRS-1025} when no module of that id is known to any node.
     */
    @SuppressWarnings("unchecked")
    @GetMapping("/api/v1/admin/modules/status")
    public Map<String, Object> status(@org.springframework.web.bind.annotation.RequestParam(name = "module", required = false) String module,
            @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        Map<String, Object> answer = list(p);
        if (module == null || module.isBlank()) {
            return answer;
        }
        String id = ModuleManifest.id(module);
        List<Map<String, Object>> rows = ((List<Map<String, Object>>) answer.get("modules")).stream().filter(r -> id.equals(r.get("id"))).toList();
        if (rows.isEmpty()) {
            throw new DrishtiException(ErrorCode.MODULE_OFF, "no module '" + module + "' is known to any node");
        }
        answer.put("modules", rows);
        answer.put("problems", ((List<Map<String, Object>>) answer.get("problems")).stream().filter(r -> id.equals(r.get("module"))).toList());
        return answer;
    }

    private volatile ModuleSetCoordinator setCoordinator;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setCoordinator(ModuleSetCoordinator c) {
        this.setCoordinator = c;
    }

    /**
     * The answer's cluster part over this node's switch answer: in a cluster every node as its digest says (this node's own digest
     * included, so every node shows the same matrix); a single server, or a member before its first digest, read directly.
     */
    private Map<String, Object> cluster(Map<String, Object> switches) {
        ModuleNode node = cluster == null ? null : cluster.node().getIfAvailable();
        com.ash.drishtiplatform.framework.server.net.DigestService digests = cluster == null ? null : cluster.digests().getIfAvailable();
        String self = node != null ? node.nodeId() : "local";
        List<ModuleClusterView.NodeModules> nodes = new ArrayList<>();
        var table = digests == null ? null : digests.table();
        var me = table == null ? null : table.node(table.self()).orElse(null);
        if (me != null && me.digest().modulesReported()) {
            self = me.id();
            for (var n : table.nodes()) {
                nodes.add(new ModuleClusterView.NodeModules(n.id(), n.self(), n.routable(), n.digest().modulesFingerprint(),
                        n.digest().modules()));
            }
        } else if (node != null) {
            nodes.add(new ModuleClusterView.NodeModules(self, true, true, node.modulesFingerprint(), node.identity()));
        }
        String kernel = cluster == null ? "dev" : cluster.build().getIfAvailable() == null ? "dev" : cluster.build().getIfAvailable().getVersion();
        List<java.nio.file.Path> homes = cluster == null ? List.of() : com.ash.drishtiplatform.framework.module.runtime.ModuleBoot.processHomes(cluster.env()::getProperty);
        return ModuleClusterView.fill(switches, self, kernel, homes.isEmpty() ? null : String.join(", ", homes.stream().map(java.nio.file.Path::toString).toList()), nodes);
    }

    /** What the cluster part reads: this node's modules, the peers' digests, the build, the settings. */
    record Cluster(ObjectProvider<ModuleNode> node, ObjectProvider<com.ash.drishtiplatform.framework.server.net.DigestService> digests,
            ObjectProvider<org.springframework.boot.info.BuildProperties> build, org.springframework.core.env.Environment env) {}

    private volatile Cluster cluster;

    @org.springframework.beans.factory.annotation.Autowired
    void cluster(ObjectProvider<ModuleNode> node, ObjectProvider<com.ash.drishtiplatform.framework.server.net.DigestService> digests,
            ObjectProvider<org.springframework.boot.info.BuildProperties> build, org.springframework.core.env.Environment env) {
        this.cluster = new Cluster(node, digests, build, env);
    }

    /** The application's required modules, or null when this controller has no environment (a test that builds it alone). */
    private RequiredModules requiredModules() {
        Cluster c = cluster;
        return c == null || c.env() == null ? null : new RequiredModules(c.env(), registry);
    }

    /** This node's switch rows, the licence, the lenses, the store and its warnings. */
    private Map<String, Object> switches() {
        List<Map<String, Object>> modules = new ArrayList<>();
        RequiredModules req = requiredModules();
        java.util.Set<String> requiredIds = req == null ? java.util.Set.of() : req.ids();
        for (ModuleState s : registry.modules()) {
            Map<String, Object> m = state(s);
            if (requiredIds.contains(s.id())) {
                m.put("required", true);                       // fixed by the application: always on, entitled for everyone
                m.put("application", req.application());
            }
            registry.manifest(s.id()).ifPresent(man -> m.put("brings", brings(man)));
            modules.add(m);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("modules", modules);
        out.put("licence", licence(registry.licence()));
        out.put("lenses", registry.lenses().stream().map(ModuleAdminController::lens).toList());
        out.put("store", registry.describe());
        out.put("warnings", registry.warnings());
        return out;
    }

    @PostMapping("/api/v1/admin/modules")
    public Map<String, Object> change(@RequestBody Change c, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        if (c == null || c.module() == null || c.module().isBlank() || c.enabled() == null) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "a module switch names the module and enabled: true or false");
        }
        String reason = c.reason() == null ? "" : c.reason().strip();
        if (reason.isEmpty() || reason.length() > MAX_REASON) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "a module switch needs a reason (at most " + MAX_REASON + " characters)");
        }
        String id = ModuleManifest.id(c.module());
        if (ModuleManifest.CORE.equals(id)) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "the core is always on");
        }
        if (registry.module(id).isEmpty()) {
            throw new DrishtiException(ErrorCode.MODULE_OFF, "no module '" + c.module() + "' here");
        }
        SwitchLedger l = ledger.getIfAvailable();
        if (l == null) {
            throw new IllegalStateException("the switch ledger is not available on this server: modules cannot be switched here");
        }
        RequiredModules req = requiredModules();
        if (!c.enabled() && req != null && req.is(id) && (c.grantee() == null || c.grantee().isBlank())) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, registry.module(id).map(ModuleState::title).orElse(id) + " is part of "
                    + req.application() + " and cannot be turned off.");
        }
        // the switch is an entry of the ledger for the whole cluster, never a file (decision S1); the ledger tells the registry
        // (ModuleSwitchLedger), and gossip takes it to every node
        if (c.grantee() != null && !c.grantee().isBlank()) {
            return access(c, id, reason, l, p);
        }
        l.set(List.of(new SwitchLedger.Change(SwitchLedger.MODULE, id, c.enabled())), reason, p.user());
        audit.record(p.user(), "module-switch", "module/" + id, (c.enabled() ? "on" : "off") + " | " + reason + " | switch ledger, all nodes");
        com.ash.drishtiplatform.framework.server.sources.SourceSystemsWiring w = sources;
        if (w != null) {
            w.refresh();                                       // a source module: its systems switched at once
        }
        ModuleState s = registry.module(id).orElseThrow();
        return state(s);
    }

    /**
     * Who is entitled to the module (the i9f module model, section 3.1): rows of the switch ledger {@code module:<id>:role:<role>} (on: granted;
     * off: denied, which wins over the person's other roles) or {@code role:*} (everyone). A grant also grants what the module requires (one row
     * each, said in the audit line); a deny names the modules that require it. An administrator is exempt from a deny. Written before any
     * door asks nothing new: the doors read the registry, which the ledger tells.
     */
    private Map<String, Object> access(Change c, String id, String reason, SwitchLedger l, Principal p) {
        // the one writer of module access rows (MK-G10): the role check, the grant closure, the audit line and module.access.changed
        ModuleAccessRows.Written w = new ModuleAccessRows(registry, () -> l, audit, () -> roleCatalog, () -> events)
                .required(requiredModules())
                .write(id, c.grantee(), c.enabled(), reason, p.user(), List.of());
        String role = w.role();
        List<String> ids = w.ids();
        List<String> dependents = c.enabled() ? List.of() : registry.modules().stream().map(ModuleState::id)
                .filter(m -> registry.manifest(m).map(x -> x.requires().stream().anyMatch(r -> ModuleManifest.id(r).equals(id))).orElse(false)).toList();
        Map<String, Object> out = new LinkedHashMap<>(state(registry.module(id).orElseThrow()));
        out.put("grantee", "role:" + role);
        out.put("access", c.enabled() ? "granted" : "denied");
        out.put("rows", ids);
        if (!dependents.isEmpty()) {
            out.put("dependents", dependents);        // modules that require this one: their own entitlement is not changed by a deny
        }
        return out;
    }

    /**
     * The Access tab (i9f module model, section 3): per module the roles granted and denied, whether everyone is granted, the activation policy and
     * the modules that require it. Read from the ledger's role rows; the writes are {@code POST /api/v1/admin/modules} with a {@code grantee}.
     */
    @GetMapping("/api/v1/admin/modules/access")
    public Map<String, Object> accessList(@RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        SwitchLedger l = ledger.getIfAvailable();
        RoleCatalog known = roleCatalog;
        ModuleActivation act = this.activation == null ? null : this.activation.getIfAvailable();
        List<String> ids = registry.modules().stream().map(ModuleState::id).filter(i -> !ModuleManifest.CORE.equals(i)).sorted().toList();
        Map<String, Object> view = ModuleAccessView.build(l == null ? List.of() : l.entries(), ids, known == null ? List.of() : new ArrayList<>(new TreeSet<>(known.get())),
                id -> act == null ? "on" : act.policy(id).name().toLowerCase(Locale.ROOT),
                id -> registry.modules().stream().map(ModuleState::id).filter(m -> registry.manifest(m)
                        .map(x -> x.requires().stream().anyMatch(r -> ModuleManifest.id(r).equals(id))).orElse(false)).sorted().toList());
        RequiredModules req = requiredModules();
        if (req != null) {
            // a required module is always active and entitled for everyone: say which rows of the ledger that overrides (G-BC M5)
            java.util.Set<String> requiredIds = req.ids();
            List<Map<String, Object>> ignored = RequiredOverrides.of(l == null ? List.of() : l.entries(), requiredIds, req.application());
            for (Object o : (List<?>) view.get("modules")) {
                @SuppressWarnings("unchecked")
                Map<String, Object> m = (Map<String, Object>) o;
                String id = String.valueOf(m.get("id"));
                if (requiredIds.contains(id)) {
                    m.put("required", true);
                    m.put("requiredBy", req.application());
                    m.put("ignored", ignored.stream().filter(r -> id.equals(r.get("module"))).map(r -> r.get("grantee") + " (" + r.get("effect") + ")").toList());
                }
            }
        }
        return view;
    }

    /** {@code module.access.changed}: told after a grant or a deny was written (the console drops its cached module answers). */
    public record AccessChanged(String module, String grantee, boolean granted) {
        public String name() {
            return "module.access.changed";
        }
    }

    private volatile RoleCatalog roleCatalog;
    private volatile ApplicationEventPublisher events;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void roles(RoleCatalog roles, ApplicationEventPublisher publisher) {
        this.roleCatalog = roles;
        this.events = publisher;
    }

    @GetMapping("/api/v1/modules")
    public Map<String, Object> mine(@RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        Subject who = entitlements.subject(p);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("modules", registry.modules().stream().filter(s -> started.loaded(s.id()) && registry.moduleAllowed(who, s.id()))
                .map(this::loadedEntry).toList());
        // what is installed but not here is for the administrator: to anyone else it is not there
        out.put("off", who.admin() ? registry.modules().stream().filter(s -> !started.loaded(s.id())).map(this::offEntry).toList() : List.of());
        ModuleActivation act = this.activation == null ? null : this.activation.getIfAvailable();
        Set<String> active = act == null ? null : act.active(p);
        out.put("lenses", registry.lensesFor(who).stream().map(l -> {
            Map<String, Object> m = lens(l);
            m.put("listed", active == null || active.containsAll(l.modules()));      // open when every module it needs is entitled; listed when all are active
            return m;
        }).toList());
        out.put("functions", Map.of("off", functionsOff(who)));
        ModuleWordController words = this.words == null ? null : this.words.getIfAvailable();
        if (words != null) {
            out.putAll(words.mineOf(p));                       // mine: what the person may use and has in their Drishti (i9f section 3.2)
        }
        return out;
    }

    private volatile ObjectProvider<ModuleWordController> words;
    private volatile ObjectProvider<ModuleActivation> activation;

    @org.springframework.beans.factory.annotation.Autowired
    void activation(ObjectProvider<ModuleActivation> activation) {
        this.activation = activation;
    }

    @org.springframework.beans.factory.annotation.Autowired
    void words(ObjectProvider<ModuleWordController> words) {
        this.words = words;
    }

    /** A loaded module: id, title, domain and its landing address (resolved once from {@code landing:} and its routes), null when it declares none. */
    private Map<String, Object> loadedEntry(ModuleState s) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", s.id());
        m.put("title", s.title());
        m.put("domain", s.domain());
        ModuleNode node = cluster == null ? null : cluster.node().getIfAvailable();
        m.put("landing", node == null ? null : node.runtime().loaded(s.id())
                .map(l -> com.ash.drishtiplatform.framework.module.runtime.ModuleLanding.address(l.manifest(), l.routes()).orElse(null)).orElse(null));
        return m;
    }

    private Map<String, Object> offEntry(ModuleState s) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", s.id());
        m.put("title", s.title());
        m.put("domain", s.domain());
        m.put("reason", why(s));
        return m;
    }

    /** Why a module is not loaded here, in words. */
    private String why(ModuleState s) {
        return s.on() ? "it was off when this server started; it loads at the next start" : s.reason();
    }

    /**
     * The functions the caller may not use: every word of every module's manifest (on or off) and every word an administrator switched off,
     * each with its module (none: the core's) and what the console says when it is typed anyway.
     */
    private List<Map<String, Object>> functionsOff(Subject who) {
        Set<String> words = new TreeSet<>();
        for (ModuleState s : registry.modules()) {
            registry.manifest(s.id()).ifPresent(m -> words.addAll(m.words()));
        }
        SwitchLedger l = ledger.getIfAvailable();
        if (l != null) {
            l.entries().stream().filter(e -> SwitchLedger.COMMAND.equals(e.scope()) && !e.on()).forEach(e -> words.add(e.name().toUpperCase(Locale.ROOT)));
        }
        List<Map<String, Object>> off = new ArrayList<>();
        for (String w : words) {
            if (registry.functionAllowed(who, w)) {
                continue;
            }
            Map<String, Object> f = new LinkedHashMap<>();
            f.put("word", w);
            String owner = registry.moduleOfFunction(w).orElse(ModuleManifest.CORE);
            f.put("module", who.admin() || registry.moduleAllowed(who, owner) ? owner : "");         // a module the person has no part in is not named
            f.put("reason", registry.functionOffReason(w).orElse("not granted to you"));
            Optional<String> data = registry.dataGateReason(w);
            if (data.isPresent()) {
                f.put("gate", "data");                          // here, waiting for data: its page says what to bind (DRS-1035)
                f.put("text", data.get());
            } else {
                f.put("text", w + " is not available to you: ask your administrator");
            }
            off.add(f);
        }
        return off;
    }

    /** The trading source systems (a source module's switch acts at once: DATA_LAKE_GUIDE.md, "Several source systems"). */
    private volatile com.ash.drishtiplatform.framework.server.sources.SourceSystemsWiring sources;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void sources(com.ash.drishtiplatform.framework.server.sources.SourceSystemsWiring s) {
        this.sources = s;
    }

    private Map<String, Object> state(ModuleState s) {
        Map<String, Object> m = switchRow(s, started.loaded(s.id()));
        com.ash.drishtiplatform.framework.server.sources.SourceSystemsWiring w = sources;
        List<Map<String, Object>> systems = w == null ? List.of() : w.of(s.id());
        if (!systems.isEmpty()) {
            // a source module: its switch acts at once (its connectors leave every read order), so no restart is needed for it
            m.put("sourceSystems", systems);
            m.put("restartNeeded", false);
            m.put("says", String.join(", ", systems.stream().map(x -> String.valueOf(x.get("says"))).toList()));
        }
        return m;
    }

    /** A module's switch row: installed, licensed, enabled, on (and why not), where the switch comes from, loaded at this start. */
    static Map<String, Object> switchRow(ModuleState s, boolean loaded) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", s.id());
        m.put("title", s.title());
        m.put("domain", s.domain());
        m.put("installed", s.installed());
        m.put("licensed", s.licensed());
        m.put("enabled", s.enabled());
        m.put("on", s.on());
        m.put("reason", s.reason());
        m.put("switchSource", s.switchSource());
        m.put("loaded", loaded);
        m.put("restartNeeded", loaded != s.on());
        return m;
    }

    private static Map<String, Object> brings(ModuleManifest m) {
        Map<String, Object> b = new LinkedHashMap<>();
        b.put("engines", m.engines());
        b.put("packs", m.packs());
        b.put("connectors", m.connectors());
        b.put("api", m.api());
        b.put("words", m.words());
        b.put("requires", m.requires());
        b.put("source", m.source());
        return b;
    }

    private static Map<String, Object> licence(Licence l) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("customer", l.customer());
        m.put("modules", l.modules());
        m.put("validFrom", l.validFrom() == null ? null : l.validFrom().toString());
        m.put("validTo", l.validTo() == null ? null : l.validTo().toString());
        m.put("signed", l.signed());
        m.put("development", l.development());
        m.put("source", l.source());
        return m;
    }

    static Map<String, Object> lens(Lens l) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", l.id());
        m.put("title", l.title());
        m.put("modules", l.modules());
        m.put("functions", l.functions());
        m.put("home", l.home());
        m.put("cards", l.cards());
        m.put("chips", l.chips());                                     // Home's chips (the same rule)                                     // Home's quick cards (the console shows those whose function is on)
        return m;
    }
}
