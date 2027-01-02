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
package com.ash.drishtiplatform.framework.registry;

import com.ash.drishtiplatform.framework.common.resolution.SwitchPrecedence;
import com.ash.drishtiplatform.framework.common.resolution.SwitchSnapshot;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * The registry in process (KERNEL_AND_MODULES.md section 19.5): decides over an {@link AccessStore} and keeps the decisions as one immutable
 * snapshot, recomputed when the store's model changes ({@link #refresh()}, or the store's watch). Thread-safe: readers see one snapshot.
 * Per-person questions keep nothing per person (session isolation).
 *
 * <p>A module's switch is decided by the one rule ({@link SwitchPrecedence}, i9b lane C, decision S1), highest first: a launch setting
 * {@code drishti.modules.<id>.enabled}; the switch ledger's entry for the whole cluster (the start's snapshot, {@link #startLedger}, then the
 * server's ledger live, {@link #liveLedger}); the same setting in a configuration file; the module's file in {@code config/modules} (the
 * site's over the release's); the shipped default. Nothing here writes a switch: Admin records it in the ledger. A hand edit of a module's
 * file under a ledger entry that says otherwise is not applied ({@link #onFileEditNotApplied}).
 */
public final class EmbeddedAccessRegistry implements AccessRegistry, AutoCloseable {

    private static final System.Logger LOG = System.getLogger(EmbeddedAccessRegistry.class.getName());

    private final AccessStore store;
    private final Function<String, Boolean> overrides;
    private final Clock clock;
    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();
    private volatile Snapshot snapshot;
    private final Object refreshLock = new Object();
    private volatile AutoCloseable watch;
    private volatile FunctionSwitches functionSwitches = FunctionSwitches.NONE;
    private volatile Function<String, Optional<String>> dataGate = w -> Optional.empty();
    private volatile Predicate<String> launched = id -> true;
    private volatile Function<String, SwitchSnapshot.Entry> ledger = id -> null;
    private volatile boolean ledgerJoined;
    private volatile Supplier<List<SwitchSnapshot.Entry>> grantRows = List::of;
    private volatile Supplier<String> entitlementDefault = () -> "open";
    private volatile Supplier<Set<String>> documented = Set::of;
    private volatile Supplier<Set<String>> required = Set::of;
    private volatile Predicate<String> loadedHere = id -> true;
    private final List<Consumer<FileEdit>> fileEdits = new CopyOnWriteArrayList<>();

    /**
     * A module's file edited by hand while the switch ledger's entry says otherwise: not applied, the entry stays in force.
     *
     * @param module the module
     * @param fileOn what the file says now
     * @param entry  the ledger's entry in force
     */
    public record FileEdit(String module, boolean fileOn, SwitchSnapshot.Entry entry) {}

    /**
     * @param store     where the model is kept
     * @param overrides a module's switch set above the store (the setting {@code drishti.modules.<id>.enabled}: the command line, the
     *                  environment), or null when not set
     * @param clock     today, for the licence's dates
     */
    public EmbeddedAccessRegistry(AccessStore store, Function<String, Boolean> overrides, Clock clock) {
        this.store = store;
        this.overrides = overrides == null ? id -> null : overrides;
        this.clock = clock == null ? Clock.systemUTC() : clock;
        this.snapshot = decide();
    }

    /** Watches the store every {@code every} and recomputes on a change. */
    public EmbeddedAccessRegistry watch(Duration every) {
        this.watch = store.watch(every, this::refresh);
        return this;
    }

    /**
     * The switch ledger as the start read it, joined once (later calls change nothing): {@code launched} says whether a module's setting is
     * a launch setting (above the ledger) or one in a configuration file (below it); {@code entries} gives a module's entry for the whole
     * cluster, null when it has none.
     */
    public synchronized void startLedger(Predicate<String> launched, Function<String, SwitchSnapshot.Entry> entries) {
        if (ledgerJoined) {
            return;
        }
        ledgerJoined = true;
        this.launched = launched == null ? id -> true : launched;
        this.ledger = entries == null ? id -> null : entries;
        refresh();
    }

    /** The server's switch ledger, live: its entries replace the start's; a change told by the ledger is a {@link #refresh()}. */
    public synchronized void liveLedger(Function<String, SwitchSnapshot.Entry> entries) {
        ledgerJoined = true;
        this.ledger = entries == null ? id -> null : entries;
        refresh();
    }

    /**
     * The role rows of the switch ledger, live (i9f module model, section 3.1): every row of the scope {@code module}, read at each
     * {@link #refresh()}; the grants of the people are decided from them ({@link ModuleGrants}). The server's ledger tells a change.
     */
    public void liveGrants(Supplier<List<SwitchSnapshot.Entry>> rows) {
        this.grantRows = rows == null ? List::of : rows;
        refresh();
    }

    /**
     * The setting {@code drishti.modules.entitlement.default} ({@code open} or {@code closed}), read at each {@link #refresh()}: what a module
     * without a role row is for a person (open: everyone; closed: administrators). Anything else is {@code open}, with a warning.
     */
    public void entitlementDefault(Supplier<String> setting) {
        this.entitlementDefault = setting == null ? () -> "open" : setting;
        refresh();
    }

    /**
     * The modules a module set document installs (i9f MM07, staged or active), read at each {@link #refresh()}: such a module with no role row
     * is for administrators only, whatever {@code drishti.modules.entitlement.default} says. A cluster node may load an added module before the
     * access rows written with it reach it; it never serves it to anyone else in between (the rows and the document travel in either order).
     */
    public void documentedModules(Supplier<Set<String>> ids) {
        this.documented = ids == null ? Set::of : ids;
        refresh();
    }

    /**
     * The modules the application marks {@code required: true} (and what they require), read at each {@link #refresh()}: such a module is
     * entitled for everyone, whatever a deny row or {@code drishti.modules.entitlement.default=closed} says (it still has to be on and loaded).
     */
    public void requiredModules(Supplier<Set<String>> ids) {
        this.required = ids == null ? Set::of : ids;
        refresh();
    }

    @Override
    public void loaded(Predicate<String> loaded) {
        this.loadedHere = loaded == null ? id -> true : loaded;
        refresh();                                    // a module loaded or unloaded at run time moves the version
    }

    /** The switch ledger's entry of a module (for the whole cluster), when it has one that says on or off. */
    public Optional<SwitchSnapshot.Entry> ledgerEntry(String id) {
        SwitchSnapshot.Entry e = ledger.apply(ModuleManifest.id(id));
        return e == null || e.reset() ? Optional.empty() : Optional.of(e);
    }

    /** Calls {@code listener} for each hand edit of a module's file that is not applied (a ledger entry says otherwise). */
    public AutoCloseable onFileEditNotApplied(Consumer<FileEdit> listener) {
        fileEdits.add(listener);
        return () -> fileEdits.remove(listener);
    }

    /** Reads the model again and recomputes the decisions; listeners are told when anything changed. */
    public void refresh() {
        Snapshot next;
        Snapshot before;
        synchronized (refreshLock) {                  // decide and swap as one step: an older answer is never installed last
            next = decide();
            before = snapshot;
            snapshot = next;
        }
        if (before != null) {
            notApplied(before.model.switches(), next.model.switches());
        }
        if (!next.sameAs(before)) {
            for (Runnable l : listeners) {
                try {
                    l.run();
                } catch (RuntimeException e) {
                    LOG.log(System.Logger.Level.WARNING, "an access listener failed: " + e);
                }
            }
        }
    }

    @Override
    public List<ModuleState> modules() {
        return snapshot.states;
    }

    @Override
    public Optional<ModuleState> module(String id) {
        return Optional.ofNullable(snapshot.byId.get(ModuleManifest.id(id)));
    }

    @Override
    public boolean moduleOn(String id) {
        ModuleState s = snapshot.byId.get(ModuleManifest.id(id));
        return s != null && s.on();
    }

    @Override
    public Optional<ModuleManifest> manifest(String id) {
        String n = ModuleManifest.id(id);
        if (ModuleManifest.CORE.equals(n)) {
            return Optional.of(ModuleManifest.CORE_MODULE);
        }
        return snapshot.model.modules().stream().filter(m -> m.id().equals(n)).findFirst();
    }

    @Override
    public Optional<String> moduleOfClass(String className) {
        return snapshot.model.modules().stream().filter(m -> m.ownsClass(className)).map(ModuleManifest::id).findFirst();
    }

    @Override
    public Optional<String> moduleOfEngine(String engineId) {
        return snapshot.model.modules().stream().filter(m -> m.engines().contains(engineId)).map(ModuleManifest::id).findFirst();
    }

    @Override
    public Optional<String> moduleOfApi(String path) {
        return snapshot.model.modules().stream().filter(m -> m.ownsApi(path)).map(ModuleManifest::id).findFirst();
    }

    @Override
    public Optional<String> moduleOfConnector(String name) {
        return snapshot.model.modules().stream().filter(m -> m.connectors().contains(name)).map(ModuleManifest::id).findFirst();
    }

    @Override
    public boolean packOn(String packId, String domain) {
        Snapshot s = snapshot;
        for (ModuleManifest m : s.model.modules()) {
            if (m.packs().contains(packId)) {
                return moduleOn(m.id());
            }
        }
        String d = ModuleManifest.norm(domain);
        if (d.isEmpty() || ModuleManifest.CORE.equals(d)) {
            return true;
        }
        boolean known = false;
        for (ModuleManifest m : s.model.modules()) {
            if (m.domain().equals(d)) {
                known = true;
                if (moduleOn(m.id())) {
                    return true;
                }
            }
        }
        return !known;
    }

    @Override
    public Set<String> words() {
        return snapshot.words;
    }

    @Override
    public Optional<String> moduleOfFunction(String word) {
        String w = word == null ? "" : word.strip().toUpperCase(java.util.Locale.ROOT);
        return snapshot.model.modules().stream().filter(m -> m.words().contains(w)).map(ModuleManifest::id).findFirst();
    }

    @Override
    public Optional<String> functionOfApi(String path) {
        // the most specific function wins: a longer prefix (/x/y/z) takes its calls from a function on /x/y
        String best = null;
        int longest = -1;
        for (ModuleManifest m : snapshot.model.modules()) {
            for (FunctionSpec f : m.functions()) {
                for (String prefix : f.api()) {
                    if (prefix.length() > longest && ModuleManifest.under(path, List.of(prefix))) {
                        best = f.word();
                        longest = prefix.length();
                    }
                }
            }
        }
        return Optional.ofNullable(best);
    }

    @Override
    public boolean functionOn(String word) {
        return functionOffReason(word).isEmpty();
    }

    @Override
    public Optional<String> functionOffReason(String word) {
        if (word == null || word.isBlank()) {
            return Optional.empty();
        }
        String w = word.strip().toUpperCase(java.util.Locale.ROOT);
        Optional<String> module = moduleOfFunction(w);
        if (module.isPresent() && !moduleOn(module.get())) {
            return Optional.of("its module '" + module.get() + "' is off: " + module(module.get()).map(ModuleState::reason).orElse(""));
        }
        Boolean on = functionSwitches.on(w);
        if (Boolean.FALSE.equals(on)) {
            return Optional.of("an administrator switched it off (Admin -> Functions)");
        }
        return dataGate.apply(w);
    }

    @Override
    public Optional<String> dataGateReason(String word) {
        Optional<String> off = functionOffReason(word);
        if (off.isEmpty()) {
            return off;
        }
        Optional<String> data = dataGate.apply(word.strip().toUpperCase(java.util.Locale.ROOT));
        return data.isPresent() && data.get().equals(off.get()) ? data : Optional.empty();
    }

    @Override
    public void dataGate(Function<String, Optional<String>> gate) {
        this.dataGate = gate == null ? w -> Optional.empty() : gate;
    }

    @Override
    public boolean functionAllowed(Subject subject, String word) {
        return subject != null && functionOn(word) && moduleOfFunction(word).map(m -> moduleAllowed(subject, m)).orElse(true);
    }

    @Override
    public void functionSwitches(FunctionSwitches switches) {
        this.functionSwitches = switches == null ? FunctionSwitches.NONE : switches;
    }

    @Override
    public List<Lens> lenses() {
        return snapshot.lenses;
    }

    @Override
    public boolean lensDeclared(String id) {
        String n = ModuleManifest.id(id);
        return snapshot.model.lenses().stream().anyMatch(l -> l.id().equals(n));
    }

    @Override
    public boolean lensOffered(String id) {
        String n = ModuleManifest.id(id);
        return snapshot.lenses.stream().anyMatch(l -> l.id().equals(n));
    }

    @Override
    public List<Lens> lensesFor(Subject subject) {
        Snapshot s = snapshot;
        if (subject == null) {
            return List.of();
        }
        Set<String> roles = rolesOf(s, subject);
        boolean all = subject.admin() || s.model.roles().isEmpty();
        List<Lens> out = new ArrayList<>();
        for (Lens l : s.lenses) {
            if (!modulesAllowed(s, subject, l)) {
                continue;
            }
            if (all || s.model.roles().stream().anyMatch(r -> roles.contains(r.id()) && r.opens(l.id()))) {
                out.add(l);
            }
        }
        return List.copyOf(out);
    }

    @Override
    public boolean allowed(Subject subject, String lens, String action) {
        Snapshot s = snapshot;
        if (subject == null || !lensOffered(lens)) {
            return false;
        }
        Lens l = s.lenses.stream().filter(x -> x.id().equals(ModuleManifest.norm(lens))).findFirst().orElse(null);
        if (l == null || !modulesAllowed(s, subject, l)) {
            return false;
        }
        if (subject.admin() || s.model.roles().isEmpty()) {
            return true;
        }
        Set<String> roles = rolesOf(s, subject);
        return s.model.roles().stream().anyMatch(r -> roles.contains(r.id()) && r.allows(lens, action));
    }

    @Override
    public boolean moduleAllowed(Subject subject, String id) {
        String n = ModuleManifest.id(id);
        Snapshot s = snapshot;
        if (subject == null) {
            return false;
        }
        return allowed(s, subject, n);
    }

    @Override
    public List<String> modulesFor(Subject subject) {
        Snapshot s = snapshot;
        if (subject == null) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (ModuleState st : s.states) {
            if (allowed(s, subject, st.id())) {
                out.add(st.id());
            }
        }
        return List.copyOf(out);
    }

    @Override
    public List<String> grantClosure(String id) {
        Set<String> out = new LinkedHashSet<>();
        closure(ModuleManifest.id(id), out);
        return List.copyOf(out);
    }

    private void closure(String id, Set<String> out) {
        if (ModuleManifest.CORE.equals(id) || !out.add(id)) {
            return;
        }
        manifest(id).ifPresent(m -> m.requires().forEach(r -> closure(ModuleManifest.id(r), out)));
    }

    /**
     * The one decision (section 3.2): the module is on and loaded, no role of the person is denied, and a role of theirs (or
     * {@code role:*}) is granted or they are an administrator; with no role row the setting decides. Pure over one snapshot: nothing
     * is kept per person.
     */
    @Override
    public boolean moduleEntitled(Subject subject, String id) {
        String n = ModuleManifest.id(id);
        Snapshot s = snapshot;
        if (subject == null) {
            return false;
        }
        return s.byId.containsKey(n) && entitled(s, subject, n);
    }

    private boolean allowed(Snapshot s, Subject subject, String module) {
        if (ModuleManifest.CORE.equals(module)) {
            return true;
        }
        ModuleState st = s.byId.get(module);
        if (st == null || !st.on() || !s.loaded.contains(module)) {
            return false;
        }
        return entitled(s, subject, module);
    }

    /** The roles' answer for a module the registry knows, on or not (the core is everyone's). */
    private boolean entitled(Snapshot s, Subject subject, String module) {
        if (ModuleManifest.CORE.equals(module)) {
            return true;
        }
        if (s.required.contains(module)) {
            return true;                                                        // required by the application: entitled for everyone
        }
        Set<String> roles = rolesOf(s, subject);
        if (subject.admin() || roles.contains("*")) {                           // sign-in off: the role * holds everything
            return true;                                                        // an administrator has every module that is on and loaded
        }
        Boolean g = s.grants.decide(module, roles);
        if (g == null && s.documented.contains(module)) {
            return false;                                                       // installed by a set document, no role row yet: administrators only
        }
        return g != null ? g : !s.closed;
    }

    private boolean modulesAllowed(Snapshot s, Subject subject, Lens lens) {
        for (String need : lens.modules()) {
            if (!allowed(s, subject, need)) {
                return false;
            }
        }
        return true;
    }

    @Override
    public Licence licence() {
        return snapshot.model.licence();
    }

    @Override
    public List<String> warnings() {
        return snapshot.warnings;
    }

    /** The modules whose file changed to a value the ledger's entry in force contradicts: logged and told, never applied. */
    private void notApplied(Map<String, Boolean> before, Map<String, Boolean> after) {
        for (Map.Entry<String, Boolean> f : after.entrySet()) {
            if (f.getValue() == null || f.getValue().equals(before.get(f.getKey()))) {
                continue;
            }
            Optional<SwitchSnapshot.Entry> e = ledgerEntry(f.getKey());
            if (e.isEmpty() || e.get().on().equals(f.getValue())) {
                continue;
            }
            FileEdit edit = new FileEdit(f.getKey(), f.getValue(), e.get());
            LOG.log(System.Logger.Level.WARNING, "the module ''{0}'': its file was edited ({1}), not applied: the switch ledger''s entry ({2}) stays in force",
                    f.getKey(), f.getValue() ? "on" : "off", e.get().on() ? "on" : "off");
            for (Consumer<FileEdit> l : fileEdits) {
                try {
                    l.accept(edit);
                } catch (RuntimeException ex) {
                    LOG.log(System.Logger.Level.WARNING, "a module file-edit listener failed: " + ex);
                }
            }
        }
    }

    @Override
    public long version() {
        return snapshot.version;
    }

    @Override
    public AutoCloseable onChange(Runnable listener) {
        listeners.add(listener);
        return () -> listeners.remove(listener);
    }

    @Override
    public String describe() {
        return store.describe();
    }

    @Override
    public void close() {
        AccessRegistries.release(this);
        AutoCloseable w = watch;
        if (w != null) {
            try {
                w.close();
            } catch (Exception e) {
                LOG.log(System.Logger.Level.DEBUG, "closing the access watch: " + e);
            }
        }
    }

    private static Set<String> rolesOf(Snapshot s, Subject subject) {
        Set<String> roles = new HashSet<>(subject.roles());
        for (Assignment a : s.model.assignments()) {
            if (a.matches(subject)) {
                roles.addAll(a.roles());
            }
        }
        return roles;
    }

    private Snapshot decide() {
        AccessModel model = store.read();
        LocalDate today = LocalDate.now(clock);
        Map<String, ModuleManifest> byId = new LinkedHashMap<>();
        for (ModuleManifest m : model.modules()) {
            byId.put(m.id(), m);
        }
        Map<String, ModuleState> states = new LinkedHashMap<>();
        states.put(ModuleManifest.CORE, new ModuleState(ModuleManifest.CORE, ModuleManifest.CORE_MODULE.title(), ModuleManifest.CORE, true, true, true, true,
                "", "always on"));
        for (ModuleManifest m : model.modules()) {
            state(m, byId, model, today, states, new LinkedHashSet<>());
        }
        Set<String> words = new LinkedHashSet<>();
        for (ModuleManifest m : model.modules()) {
            if (states.get(m.id()).on()) {
                words.addAll(m.words());
            }
        }
        List<Lens> lenses = new ArrayList<>();
        List<String> warnings = new ArrayList<>(model.warnings());
        for (Lens l : model.lenses()) {
            boolean on = true;
            for (String need : l.modules()) {
                ModuleState st = states.get(need);
                if (st == null) {
                    if (!byId.containsKey(need)) {
                        warnings.add("the lens '" + l.id() + "' (" + l.source() + ") needs the module '" + need + "', which is not known here");
                    }
                    on = false;
                } else if (!st.on()) {
                    on = false;
                }
            }
            if (on) {
                lenses.add(l);
            }
        }
        ModuleGrants grants = ModuleGrants.of(grantRows.get());
        String raw = entitlementDefault.get();
        String dflt = raw == null ? "" : raw.strip().toLowerCase(java.util.Locale.ROOT);
        boolean closed = false;
        if (!dflt.isEmpty() && !"open".equals(dflt)) {                           // not set: open, silently
            closed = true;                                                       // a typo of closed must not open every module
            if (!"closed".equals(dflt)) {
                warnings.add("drishti.modules.entitlement.default is '" + dflt + "': it is open or closed; closed is used");
            }
        }
        Set<String> loadedIds = new HashSet<>();
        for (ModuleState st : states.values()) {
            if (loadedHere.test(st.id())) {
                loadedIds.add(st.id());
            }
        }
        long version = 17;
        for (ModuleState st : states.values()) {
            version = 31 * version + st.hashCode();
        }
        version = 31 * version + lenses.hashCode();
        version = 31 * version + model.roles().hashCode();
        version = 31 * version + model.assignments().hashCode();
        version = 31 * version + model.licence().hashCode();
        version = 31 * version + grants.hashCode();
        version = 31 * version + (closed ? 1 : 0);
        version = 31 * version + new java.util.TreeSet<>(loadedIds).hashCode();
        Set<String> docs = Set.copyOf(documented.get());
        version = 31 * version + new java.util.TreeSet<>(docs).hashCode();
        Set<String> req = Set.copyOf(required.get());
        version = 31 * version + new java.util.TreeSet<>(req).hashCode();
        return new Snapshot(model, List.copyOf(states.values()), Map.copyOf(states), Set.copyOf(words), List.copyOf(lenses), List.copyOf(warnings), version,
                grants, closed, Set.copyOf(loadedIds), docs, req);
    }

    /** A module's state, its requirements decided first (a cycle is refused: both off). */
    private ModuleState state(ModuleManifest m, Map<String, ModuleManifest> byId, AccessModel model, LocalDate today, Map<String, ModuleState> states,
            Set<String> visiting) {
        ModuleState done = states.get(m.id());
        if (done != null) {
            return done;
        }
        Boolean set = overrides.apply(m.id());
        boolean launch = set != null && launched.test(m.id());
        Boolean file = launch || set == null ? model.switches().get(m.id()) : set;    // a setting in a configuration file sits below the ledger
        // a module the application requires is always active: a ledger row that switched it off (written before the application named it, or
        // gossiped from a node that did not) is ignored at read, as a deny row is; Health and Access list such rows (G-BC S9)
        SwitchSnapshot.Entry row = required.get().contains(m.id()) ? null : ledger.apply(m.id());
        SwitchPrecedence.Effective eff = SwitchPrecedence.decide(new SwitchPrecedence.Levels(launch ? set : null, null, null,
                row, file, null, m.shipped()));
        boolean enabled = eff.on();
        String setting = "setting drishti.modules." + m.id() + ".enabled";
        String source = switch (eff.source()) {
            case SETTING -> setting;
            case LEDGER_NODE, LEDGER_ALL -> "switch ledger";
            case SITE_FILE, RELEASE_FILE -> set != null ? setting : "config/modules/" + m.id() + ".yaml";
            case SHIPPED -> "shipped";
        };
        String refusal = model.licence().refusal(m.feature(), today);
        String reason = "";
        if (!m.installed()) {
            reason = "not installed (its jar is not on the class path)";
        } else if (refusal != null) {
            reason = "not licensed: " + refusal;
        } else if (!enabled) {
            reason = "switched off (" + source + ")";
        } else if (!visiting.add(m.id())) {
            reason = "its requirements form a cycle";
        } else {
            String need = com.ash.drishtiplatform.framework.common.resolution.ModuleSwitches.firstRequirementOff(m.requires(), r -> {
                ModuleManifest dep = byId.get(r);
                ModuleState ds = dep == null ? null : state(dep, byId, model, today, states, visiting);
                return ds == null ? null : ds.on();
            });
            if (need != null) {
                ModuleManifest dep = byId.get(need);
                reason = "needs the module '" + need + "', which is " + (dep == null ? "not known here" : "off");
            }
            visiting.remove(m.id());
        }
        ModuleState s = new ModuleState(m.id(), m.title(), m.domain(), m.installed(), refusal == null, enabled, reason.isEmpty(), reason, source);
        states.put(m.id(), s);
        return s;
    }

    private record Snapshot(AccessModel model, List<ModuleState> states, Map<String, ModuleState> byId, Set<String> words, List<Lens> lenses,
            List<String> warnings, long version, ModuleGrants grants, boolean closed, Set<String> loaded, Set<String> documented, Set<String> required) {

        boolean sameAs(Snapshot other) {
            return other != null && version == other.version && warnings.equals(other.warnings);
        }
    }
}
