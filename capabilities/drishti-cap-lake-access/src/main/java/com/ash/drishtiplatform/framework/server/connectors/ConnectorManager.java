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
package com.ash.drishtiplatform.framework.server.connectors;

import com.ash.drishtiplatform.framework.server.node.DirectoryWatcher;
import java.util.concurrent.locks.ReentrantLock;
import com.ash.drishtiplatform.tools.settings.SettingSpec;
import com.ash.drishtiplatform.framework.common.ConnectorSecrets;
import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.framework.engine.source.ConnectionProbe;
import com.ash.drishtiplatform.framework.engine.source.PluginAliases;
import com.ash.drishtiplatform.framework.engine.source.SettingCatalogue;
import com.ash.drishtiplatform.framework.engine.source.SourceRegistry;
import com.ash.drishtiplatform.framework.engine.source.SourcesProperties;
import com.ash.drishtiplatform.framework.packs.ConnectorFiles;
import com.ash.drishtiplatform.framework.packs.ConnectorLayers;
import com.ash.drishtiplatform.framework.packs.Pack;
import com.ash.drishtiplatform.framework.packs.PackLoader;
import com.ash.drishtiplatform.framework.packs.PackRegistry;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.EnumerablePropertySource;
import org.springframework.core.env.PropertySource;

/**
 * Connectors as the site manages them: one file per connector in the connector folder, applied to the running server as
 * the files change. This class is the single place that reads, checks, writes and applies them; the REST controller, the
 * file watcher and the pack views all go through it.
 *
 * <p>A connector's definition comes from its file and the template of a pack or module that names it (the file's keys
 * are merged over the template, ConnectorLayers); no property defines a connector.
 *
 * <p>Concurrency: files are scanned one pass at a time; each connector is reconfigured under its own lock in the
 * {@link SourceRegistry}, so a slow restart of one never holds up another, and reads that are in flight finish on the old
 * instance before it closes. A file that cannot be used keeps the last good configuration running and is reported.
 */
public final class ConnectorManager {

    private static final Logger LOG = LoggerFactory.getLogger(ConnectorManager.class);
    private static final Pattern PLACEHOLDER = Pattern.compile("\\$\\{[^}]*}");
    private static final int MAX_VALUE = 2000;

    /** One finding about a definition; {@code level} is {@code error} (refused) or {@code warning} (shown, allowed). */
    public record Problem(String level, String field, String message) {}

    private final ConnectorFiles files;
    /** The Admin overrides (the database): the layer over the template and the operator's site file. The server never writes a connector file. */
    private final com.ash.drishtiplatform.framework.identity.OverrideStore overrides;
    private final SourceRegistry registry;
    private final SourcesProperties props;
    private final PackRegistry packs;
    private final ConfigurableEnvironment env;
    private final SettingCatalogue catalogue;
    private final ConnectionProbe probe;
    private final int probeDates;
    private final long probeTimeoutMs;

    /** The etag of each file as last processed (good or bad): a pass acts only on files that differ. */
    private final Map<String, String> seen = new java.util.concurrent.ConcurrentHashMap<>();
    /** What is wrong with a file now; the connector keeps running its last good configuration. */
    private final Map<String, String> fileProblems = new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<String, Instant> updated = new java.util.concurrent.ConcurrentHashMap<>();
    /** Connectors whose file was there at start (so the start-up properties still hold them) and has since been removed: they are gone, not "defined in application.yaml". */
    private final Set<String> goneFiles = java.util.concurrent.ConcurrentHashMap.newKeySet();
    /** Connectors held off because their {@code requires:} is not approved (rupaka/README.md section 6), with the reason in words. */
    private final Map<String, String> notApproved = new java.util.concurrent.ConcurrentHashMap<>();
    /** Who last saved a connector's file through Admin (the requester of its approval: four eyes). */
    private final Map<String, String> editors = new java.util.concurrent.ConcurrentHashMap<>();
    private volatile RequirementsGate gate = RequirementsGate.NONE;
    /** The switch ledger's connector entries (i9b lane C): above the file's {@code enabled}; Admin's switch writes here, never a file. */
    private volatile com.ash.drishtiplatform.framework.server.switches.Switchboard switchboard;
    private final List<String> bootstrapMessages;
    private volatile ConnectorFileDrift fileDrift;
    private volatile WriteCheck writeCheck;
    private final ReentrantLock scanLock = new ReentrantLock();   // file reads and writes: a ReentrantLock, not synchronized (blocking work takes a lock, never a monitor)
    /** Connectors that must not run: the ones only unloaded packs, or hidden sample packs, used. Their files stay on disk. */
    private volatile Set<String> suppressed;
    private volatile DirectoryWatcher watcher;
    /** The site's data bindings as applied (config/bindings.yaml): read by the router and shown in Admin. */
    private volatile com.ash.drishtiplatform.framework.packs.bindings.Bindings bindings = com.ash.drishtiplatform.framework.packs.bindings.Bindings.NONE;

    /** The bindings as the router applies them (the connectors serve what their plugins and lakes hold; the bindings set the read order). */
    public void adopt(com.ash.drishtiplatform.framework.packs.bindings.Bindings started) {
        bindings = started == null ? com.ash.drishtiplatform.framework.packs.bindings.Bindings.NONE : started;
    }

    /** The bindings as applied. */
    public com.ash.drishtiplatform.framework.packs.bindings.Bindings bindings() {
        return bindings;
    }

    public ConnectorManager(ConnectorFiles files, SourceRegistry registry, SourcesProperties props, PackRegistry packs, ConfigurableEnvironment env,
            SettingCatalogue catalogue, ConnectionProbe probe, int probeDates, int probeTimeoutSeconds) {
        this(files, com.ash.drishtiplatform.framework.identity.OverrideStore.inMemory("local"), registry, props, packs, env, catalogue, probe, probeDates, probeTimeoutSeconds);
    }

    public ConnectorManager(ConnectorFiles files, com.ash.drishtiplatform.framework.identity.OverrideStore overrides, SourceRegistry registry, SourcesProperties props,
            PackRegistry packs, ConfigurableEnvironment env, SettingCatalogue catalogue, ConnectionProbe probe, int probeDates, int probeTimeoutSeconds) {
        this.files = files;
        this.overrides = overrides;
        this.registry = registry;
        this.props = props;
        this.packs = packs;
        this.env = env;
        this.catalogue = catalogue;
        this.probe = probe;
        this.probeDates = probeDates;
        this.probeTimeoutMs = probeTimeoutSeconds * 1000L;
        refuseProperties(env);
        this.bootstrapMessages = indexed(env, "drishti.sources.connectors-bootstrap");
        this.suppressed = Set.copyOf(indexed(env, "drishti.sources.connectors-suppressed"));
        // what the environment post-processor loaded at start is "seen": only later changes are acted on
        Map<String, String> bad = new LinkedHashMap<>();
        for (String n : siteNames()) {
            try {
                String text = siteText(n);
                if (text == null) {
                    continue;
                }
                layered(n, text);                                        // the start-up properties merged the same layers
                seen.put(n, ConnectorFiles.etag(text));
                updated.put(n, modifiedOf(n));
            } catch (ConnectorFiles.InvalidFile | java.io.UncheckedIOException e) {
                bad.put(n, e.getMessage());
            }
        }
        bad.forEach((n, m) -> {
            fileProblems.put(n, m);
            String t = siteText(n);
            seen.put(n, t == null ? "" : ConnectorFiles.etag(t));
            LOG.warn("connector file {}.yaml is not usable: {}", n, m);
        });
        files.misnamed().forEach(f -> LOG.warn("{} in {} is not a connector file (names are lower case letters, digits and hyphens, ending .yaml); it is ignored", f, files.dir()));
        bootstrapMessages.forEach(m -> LOG.info("connectors: {}", m));
    }

    private Instant modifiedOf(String name) {
        Optional<com.ash.drishtiplatform.framework.identity.OverrideStore.Doc> o = overrideDoc(name);
        if (o.isPresent() && o.get().at() != null) {
            return o.get().at();
        }
        try {
            return java.nio.file.Files.getLastModifiedTime(files.file(name)).toInstant();
        } catch (java.io.IOException e) {
            return Instant.now();
        }
    }

    // -- the layers over the template: the operator's file, then the Admin override (the database) ------------------------

    /** The Admin override of a connector that is in force (not withdrawn, not a deletion). */
    private Optional<com.ash.drishtiplatform.framework.identity.OverrideStore.Doc> overrideDoc(String name) {
        return overrides.find(com.ash.drishtiplatform.framework.identity.OverrideStore.CONNECTOR, name).filter(d -> !d.removed());
    }

    /** The connectors deleted in Admin that a site file or a template still defines: off and hidden. */
    private Set<String> hidden() {
        return overrides.hidden(com.ash.drishtiplatform.framework.identity.OverrideStore.CONNECTOR).keySet();
    }

    /** The operator's file text, or null. */
    private String fileText(String name) {
        return files.exists(name) ? files.text(name) : null;
    }

    /** The site layer of a connector: the operator's file with the Admin override over it; null when neither is there. */
    public String siteText(String name) {
        return ConnectorLayers.stack(files, name, fileText(name), overrideDoc(name).map(com.ash.drishtiplatform.framework.identity.OverrideStore.Doc::document).orElse(null));
    }

    /** True when the operator's file or an Admin override defines the connector (and it is not deleted in Admin). */
    private boolean hasSite(String name) {
        return !hidden().contains(name) && (files.exists(name) || overrideDoc(name).isPresent());
    }

    /** The names the operator's files and the Admin overrides define, leaving out the ones deleted in Admin. */
    private Set<String> siteNames() {
        Set<String> out = new TreeSet<>(files.names());
        out.addAll(overrides.active(com.ash.drishtiplatform.framework.identity.OverrideStore.CONNECTOR).keySet());
        out.removeAll(hidden());
        return out;
    }

    /** The Admin overrides (wired by the server; a peer's edit is applied through {@link #scan()}). */
    public com.ash.drishtiplatform.framework.identity.OverrideStore overrides() {
        return overrides;
    }

    private static List<String> indexed(ConfigurableEnvironment env, String prefix) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < 1000; i++) {
            String v = env.getProperty(prefix + "[" + i + "]");
            if (v == null) {
                break;
            }
            out.add(v);
        }
        return out;
    }

    public ConnectorFiles files() {
        return files;
    }

    public SettingCatalogue catalogue() {
        return catalogue;
    }

    /** What the start found about the connector files (the superseded generated files), for the log. */
    public List<String> bootstrapMessages() {
        return bootstrapMessages;
    }

    // -- the one way: connector files -------------------------------------------------------------------------------

    /**
     * A connector is defined by its file (and the template of a pack or module), never by a property: a {@code drishti.sources.connectors.<name>.*}
     * property or environment variable, set anywhere but by this server's own loading of the files, refuses the start and says which file to write.
     */
    private void refuseProperties(ConfigurableEnvironment env) {
        Set<String> out = new TreeSet<>();
        String prefix = "drishti.sources.connectors.";
        for (PropertySource<?> ps : env.getPropertySources()) {
            if (com.ash.drishtiplatform.framework.packs.PackEnvironmentPostProcessor.SOURCE.equals(ps.getName())
                    || com.ash.drishtiplatform.framework.packs.PackEnvironmentPostProcessor.FILES_SOURCE.equals(ps.getName())
                    || com.ash.drishtiplatform.framework.server.switches.SwitchLedgerBoot.SOURCE.equals(ps.getName())
                    || "configurationProperties".equals(ps.getName()) || !(ps instanceof EnumerablePropertySource<?> eps)) {
                continue;
            }
            for (String key : eps.getPropertyNames()) {
                String k = key.toLowerCase(java.util.Locale.ROOT).replace('_', '-');
                if (key.startsWith(prefix)) {
                    String rest = key.substring(prefix.length());
                    int dot = rest.indexOf('.');
                    out.add(dot < 0 ? rest : rest.substring(0, dot));
                } else if (k.startsWith("drishti-sources-connectors-") && !k.startsWith("drishti-sources-connectors-dir")
                        && !k.startsWith("drishti-sources-connectors-watch") && !k.startsWith("drishti-sources-connectors-poll")
                        && !k.startsWith("drishti-sources-connectors-drain") && !k.startsWith("drishti-sources-connectors-generate")
                        && !k.startsWith("drishti-sources-connectors-bootstrap") && !k.startsWith("drishti-sources-connectors-migrated")
                        && !k.startsWith("drishti-sources-connectors-suppressed")) {
                    out.add("(environment variable " + key + ")");
                }
            }
        }
        if (!out.isEmpty()) {
            throw new IllegalStateException("a connector is a file, not a property: " + out + " are set as drishti.sources.connectors.<name>.* properties or "
                    + "environment variables, which the server no longer reads. Write each one as " + files.dir() + "/<name>.yaml "
                    + "(docs/guides/DATA_GUIDE.md, 'Connector files'); to switch one off, Admin -> Connectors (the switch ledger)");
        }
    }

    // -- watching --------------------------------------------------------------------------------------------------

    /** The connectors held back (their files stay); {@link #scan()} stops those running and starts those released. */
    public Set<String> suppressed() {
        return suppressed;
    }

    /** Holds back exactly these connectors: stops the ones now running, and starts the ones no longer held back. */
    public List<String> suppress(Set<String> names) {
        scanLock.lock();
        try {
            Set<String> before = suppressed;
            suppressed = Set.copyOf(names);
            before.stream().filter(n -> !names.contains(n)).forEach(seen::remove);
            List<String> acted = new ArrayList<>(scan());
            for (String n : names) {                                  // defined only by a pack's template (no file): stop it directly
                if (!hasSite(n) && registry.applied(n).isPresent()) {
                    registry.remove(n);
                    acted.add(n);
                }
            }
            return acted;                                             // one let go and defined only by a template: scan() started it
        } finally {
            scanLock.unlock();
        }
    }

    /** Starts watching the folder according to {@code drishti.sources.connectors-watch}. */
    public void startWatching() {
        if (watcher != null) {
            return;
        }
        watcher = new DirectoryWatcher(files.dir(), props.connectorsWatch(), props.connectorsPoll().toMillis(), this::scan);
        watcher.start();
    }

    public void stopWatching() {
        DirectoryWatcher w = watcher;
        if (w != null) {
            w.close();
        }
    }

    /** {@code WATCHING}, {@code POLLING}, {@code OFF}, or {@code STOPPED: reason}. */
    public String watchState() {
        return watcher == null ? "OFF" : watcher.state();
    }

    /**
     * One pass over the folder and the loaded packs: starts connectors whose file is new, restarts those whose file changed, stops those whose
     * file is gone (a pack's template takes over where there is one), and starts the template of a loaded pack that nothing runs yet (a pack
     * that came after the start: loaded, retried after a refusal, its module switched on, let go). The one way a connector follows the
     * folder and the pack set: the reloader runs it after every change of the packs. Safe to call from any thread; returns the names acted on.
     */
    public List<String> scan() {
        scanLock.lock();
        try {
            List<String> acted = new ArrayList<>();
            Set<String> present = new LinkedHashSet<>(siteNames());
            goneFiles.removeAll(present);                                   // a file that is back is no longer gone
            for (String name : present) {
                String text;
                try {
                    text = siteText(name);
                } catch (RuntimeException e) {
                    problem(name, e.getMessage(), "");
                    continue;
                }
                if (text == null) {
                    continue;
                }
                String etag = ConnectorFiles.etag(text);
                if (suppressed.contains(name)) {
                    if (registry.applied(name).isPresent() || !etag.equals(seen.get(name))) {
                        registry.remove(name);
                        LOG.info("connector {} is held back: only packs that are unloaded or hidden use it", name);
                        acted.add(name);
                    }
                    seen.put(name, etag);
                    continue;
                }
                if (!etag.equals(seen.get(name)) && load(name, text, etag)) {
                    acted.add(name);
                }
            }
            for (String name : new ArrayList<>(seen.keySet())) {
                if (!present.contains(name)) {
                    seen.remove(name);
                    fileProblems.remove(name);
                    updated.remove(name);
                    fileGone(name);
                    acted.add(name);
                }
            }
            startTemplates(acted);
            return acted;
        } finally {
            scanLock.unlock();
        }
    }

    /**
     * The templates of the loaded packs that nothing runs: every connector of the start's packs was applied at the start (on or off), so one
     * not applied belongs to a pack that came later. Held back, deleted in Admin, defined by a site file or override: not here.
     */
    private void startTemplates(List<String> acted) {
        Set<String> hidden = hidden();
        for (Pack p : packs.packs()) {
            for (String n : p.connectorTemplates().keySet()) {
                if (suppressed.contains(n) || hidden.contains(n) || hasSite(n) || fileProblems.containsKey(n) || registry.applied(n).isPresent()) {
                    continue;
                }
                template(n).map(Template::definition).ifPresent(t -> {
                    var st = registry.apply(n, fromTemplate(n, t));          // the switch ledger decides on or off, as at a start
                    LOG.info("connector {} started from the template of {}: {}{}", n, p.name(), st.state(), st.problem() == null ? "" : " (" + st.problem() + ")");
                    acted.add(n);
                });
            }
        }
    }

    private void problem(String name, String message, String etag) {
        if (!message.equals(fileProblems.put(name, message))) {
            LOG.warn("connector file {}.yaml is not usable; {}: {}", name, registry.applied(name).isPresent() ? "the last good configuration keeps running" : "nothing was started", message);
        }
        seen.put(name, etag);
    }

    private boolean load(String name, String text, String etag) {
        ConnectorFiles.Definition d;
        try {
            ConnectorLayers.Effective e = layered(name, text);      // the site file merged over its template, in memory
            if (e.superseded()) {
                seen.put(name, etag);
                fileProblems.remove(name);
                Optional<Map<String, Object>> template = template(name).map(Template::definition);
                if (template.isPresent()) {
                    registry.apply(name, fromTemplate(name, template.get()));
                    LOG.info("connector file {}.yaml was generated by an earlier release and never edited: the template is in force", name);
                }
                return true;
            }
            d = e.definition();
        } catch (ConnectorFiles.InvalidFile e) {
            problem(name, e.getMessage(), etag);
            return false;
        }
        SourcesProperties.ConnectorSettings cs;
        try {
            cs = resolved(d);
        } catch (IllegalArgumentException e) {
            problem(name, e.getMessage(), etag);
            return false;
        }
        seen.put(name, etag);
        fileProblems.remove(name);
        updated.put(name, Instant.now());
        if (!d.requires().isEmpty()) {
            Optional<String> refused = gateOf(name, d);
            if (refused.isPresent()) {
                notApproved.put(name, refused.get());
                registry.apply(name, new SourcesProperties.ConnectorSettings(cs.plugin(), false, cs.kinds(), cs.settings()));
                LOG.warn("connector {} stays off: {}", name, refused.get());
                return true;
            }
        }
        notApproved.remove(name);
        var st = registry.apply(name, cs);
        LOG.info("connector {} reconfigured from {}.yaml: {}{}", name, name, st.state(), st.problem() == null ? "" : " (" + st.problem() + ")");
        return true;
    }

    private Optional<String> gateOf(String name, ConnectorFiles.Definition d) {
        Object by = d.requires().get("requested-by");
        String requester = by != null && !String.valueOf(by).isBlank() ? String.valueOf(by) : editors.getOrDefault(name, "file " + name + ".yaml");
        try {
            return gate.refusal(name, d.requires(), requester);
        } catch (RuntimeException e) {
            return Optional.of("its requirements cannot be checked: " + e.getMessage());
        }
    }

    /** Wires the approval of {@code requires:} (the compute module); connectors already loaded are checked again. */
    public void requirementsGate(RequirementsGate g) {
        gate = g == null ? RequirementsGate.NONE : g;
        recheckRequirements();
    }

    /** Checks every connector with {@code requires:} again (after an approval, a rejection or a revocation). */
    public void recheckRequirements() {
        scanLock.lock();
        try {
            for (String name : siteNames()) {
                ConnectorFiles.Definition d = safeRead(name);
                if (d != null && !d.requires().isEmpty()) {
                    seen.remove(name);
                }
            }
            scan();
        } finally {
            scanLock.unlock();
        }
    }

    /** Remembers who is saving a connector's file through Admin, so its approval request names them (four eyes). */
    public void editor(String name, String user) {
        if (user != null && !user.isBlank()) {
            editors.put(name, user);
        }
    }

    /** Why a connector is held off for its requirements, or empty. */
    public Optional<String> notApproved(String name) {
        return Optional.ofNullable(notApproved.get(name));
    }

    /** What the start-up properties say about the connector, unless its file has been removed since. */
    private Optional<SourcesProperties.ConnectorSettings> startup(String name) {
        return goneFiles.contains(name) ? Optional.empty() : Optional.ofNullable(props.connectors().get(name));
    }

    private void fileGone(String name) {
        goneFiles.add(name);
        Optional<Map<String, Object>> template = template(name).map(Template::definition);
        if (template.isPresent()) {
            LOG.info("connector file {}.yaml was removed; the pack's template applies", name);
            registry.apply(name, fromTemplate(name, template.get()));
        } else {
            LOG.info("connector file {}.yaml was removed; the connector stops", name);
            registry.remove(name);
        }
    }

    /** The settings with environment placeholders resolved; a variable that is not set refuses the file. */
    private SourcesProperties.ConnectorSettings resolved(ConnectorFiles.Definition d) {
        Map<String, String> settings = new LinkedHashMap<>();
        d.settings().forEach((k, v) -> settings.put(k, resolve(d.name(), k, v)));
        boolean enabled = enabled(d);
        List<String> kinds = new ArrayList<>();
        d.kinds().forEach(k -> kinds.add(resolve(d.name(), "kinds", k)));
        return new SourcesProperties.ConnectorSettings(d.plugin(), enabled, kinds, settings);
    }

    /**
     * The connector's switch: the switch ledger's entry when it has one, else the file's {@code enabled} with its placeholder resolved: true
     * or false in any case, else the file is refused with the message a literal value gets, naming what it resolved to (QA4-04:
     * {@code ${VAR:nope}} switched the connector off without a word).
     */
    private boolean enabled(ConnectorFiles.Definition d) {
        String v = resolve(d.name(), "enabled", d.enabled()).trim();
        Optional<String> refused = d.enabledRefusal(v);
        if (refused.isPresent()) {
            throw new IllegalArgumentException(refused.get());
        }
        return ledgerSwitch(d.name()).orElse(Boolean.parseBoolean(v));
    }

    /** The switch ledger's word on a connector, when it has one. */
    private Optional<Boolean> ledgerSwitch(String name) {
        com.ash.drishtiplatform.framework.server.switches.Switchboard b = switchboard;
        return b == null ? Optional.empty() : b.connector(name).map(com.ash.drishtiplatform.framework.identity.SwitchLedger.Entry::on);
    }

    /**
     * Wires the switch ledger (its connector entries decide over the files' {@code enabled}). What the server started with was read
     * before the context ({@link com.ash.drishtiplatform.framework.server.switches.SwitchLedgerBoot}); this is for the scans and the changes after.
     */
    public void switchboard(com.ash.drishtiplatform.framework.server.switches.Switchboard b) {
        switchboard = b;
    }

    /**
     * A connector's switch changed in the ledger (here, or learned from a peer): it is applied again from its file or template, with the
     * ledger's value. Nothing is written.
     */
    public void switched(String name) {
        scanLock.lock();
        try {
            if (suppressed.contains(name) || fileProblems.containsKey(name)) {
                return;
            }
            String text = hasSite(name) ? siteText(name) : null;
            if (text != null) {
                load(name, text, ConnectorFiles.etag(text));
                return;
            }
            Optional<Map<String, Object>> template = template(name).map(Template::definition);
            if (template.isPresent()) {
                registry.apply(name, fromTemplate(name, template.get()));
                return;
            }
            SourcesProperties.ConnectorSettings cs = registry.applied(name).or(() -> startup(name)).orElse(null);
            if (cs != null) {
                boolean on = ledgerSwitch(name).orElse(cs.enabled());
                registry.apply(name, new SourcesProperties.ConnectorSettings(cs.plugin(), on, cs.kinds(), cs.settings()));
            }
        } finally {
            scanLock.unlock();
        }
    }

    /** {@code enabled} as the connector runs it: the placeholder resolved; the file's own text when it cannot be (the file is refused). */
    private boolean shownEnabled(ConnectorFiles.Definition d) {
        try {
            return enabled(d);
        } catch (IllegalArgumentException e) {
            return d.isEnabled();
        }
    }

    private String resolve(String name, String key, String raw) {
        try {
            return env.resolveRequiredPlaceholders(raw);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(name + ".yaml: '" + key + "' refers to an environment variable that is not set (" + raw + ")");
        }
    }

    // -- templates -------------------------------------------------------------------------------------------------

    /** A pack's suggested definition of a connector. */
    public record Template(String pack, Map<String, Object> definition) {
        /** Where the template comes from: {@code pack trading}, or {@code module source_endur} for a source module's connector. */
        public String owner() {
            Object m = definition.get(com.ash.drishtiplatform.lake.config.ModuleConnectors.FROM_MODULE);
            return m == null ? "pack " + pack : "module " + m;
        }
    }

    /** The template for a connector name: the most specific pack that offers one. */
    public Optional<Template> template(String name) {
        for (String pn : PackLoader.lineage(packs.packs()).order()) {
            for (Pack p : packs.packs()) {
                if (p.name().equals(pn) && p.connectorTemplates().containsKey(name)) {
                    return Optional.of(new Template(p.name(), com.ash.drishtiplatform.framework.packs.PackEnvironmentPostProcessor.officialReaders(env)
                            .apply(com.ash.drishtiplatform.framework.packs.ConnectorLayers.packBound(p.name(), p.connectorTemplates().get(name)))));                // the readers of official results follow their format
                }
            }
        }
        com.ash.drishtiplatform.framework.common.resolution.ConfigResolution res = com.ash.drishtiplatform.framework.packs.PackPaths.resolution(env);
        // a module's template no pack carries (its kinds are in no loaded pack): the resolution the packs were loaded from holds it
        com.ash.drishtiplatform.framework.common.resolution.ModuleTemplates.Template m = res.templates().get(name);
        if (m != null) {
            return Optional.of(new Template(m.module(), com.ash.drishtiplatform.framework.packs.PackEnvironmentPostProcessor.officialReaders(env).apply(m.definition())));
        }
        return Optional.empty();
    }

    @SuppressWarnings("unchecked")
    private SourcesProperties.ConnectorSettings fromTemplate(String name, Map<String, Object> t) {
        Map<String, Object> flat = new LinkedHashMap<>();
        PackLoader.flatten("", t.get("settings") instanceof Map<?, ?> s ? (Map<String, Object>) s : Map.of(), flat);
        Map<String, String> settings = new LinkedHashMap<>();
        flat.forEach((k, v) -> settings.put(k, env.resolvePlaceholders(String.valueOf(v))));
        String spec = ConnectorFiles.computeSetting(ConnectorFiles.computeOf(t));   // a reactive connector's computation (DATA_ARCHITECTURE.md)
        if (spec != null) {
            settings.put(ConnectorFiles.COMPUTE_SETTING, env.resolvePlaceholders(spec));
        }
        List<String> kinds = ConnectorFiles.kindNames(t.get("kinds"));
        String en = t.get("enabled") == null ? "true" : env.resolvePlaceholders(String.valueOf(t.get("enabled")));
        return new SourcesProperties.ConnectorSettings(String.valueOf(t.get("plugin")), ledgerSwitch(name).orElse(Boolean.parseBoolean(en.trim())), kinds, settings);
    }

    @SuppressWarnings("unchecked")
    public String templateText(Template t) {
        Map<String, Object> d = t.definition();
        Map<String, Object> flat = new LinkedHashMap<>();
        PackLoader.flatten("", d.get("settings") instanceof Map<?, ?> s ? (Map<String, Object>) s : Map.of(), flat);
        List<String> kinds = ConnectorFiles.kindNames(d.get("kinds"));
        return files.render("# The default suggested by pack '" + t.pack() + "'.", String.valueOf(d.get("plugin")), d.get("enabled"), kinds,
                d.get("description") == null ? "" : String.valueOf(d.get("description")), flat, Map.of(), ConnectorFiles.computeOf(d));
    }

    // -- reading ---------------------------------------------------------------------------------------------------

    /** Every connector name the server knows: files, pack templates, and what runs. */
    public Set<String> names() {
        Set<String> out = new TreeSet<>(siteNames());
        out.addAll(fileProblems.keySet());
        props.connectors().keySet().stream().filter(n -> !goneFiles.contains(n)).forEach(out::add);
        out.addAll(registry.connectorStatuses().keySet());
        for (Pack p : packs.packs()) {
            out.addAll(p.connectorTemplates().keySet());
        }
        out.removeAll(hidden());                                          // deleted in Admin: off and hidden while a file or template defines it
        return out;
    }

    /** True when something defines this connector (a file, a template). */
    public boolean defined(String name) {
        return !hidden().contains(name) && (hasSite(name) || fileProblems.containsKey(name) || (props.connectors().containsKey(name) && !goneFiles.contains(name))
                || registry.connectorStatuses().containsKey(name) || template(name).isPresent());
    }

    public String origin(String name) {
        if (overrideDoc(name).isPresent()) {
            return template(name).isPresent() ? "pack" : "admin";
        }
        if (files.exists(name) || fileProblems.containsKey(name)) {
            return "file";
        }
        if (template(name).isPresent()) {
            return "pack";
        }
        return "application";
    }

    /** Packs that name the connector and the kinds each sends to it. */
    public List<Map<String, Object>> usedBy(String name) {
        List<Map<String, Object>> out = new ArrayList<>();
        ConnectorFiles.Definition d = safeRead(name);
        for (Pack p : packs.packs()) {
            if (!p.connectorRefs().contains(name)) {
                continue;
            }
            Set<String> kinds = new TreeSet<>();
            p.routes().forEach((kind, c) -> {
                if (c.equals(name)) {
                    kinds.add(kind);
                }
            });
            Map<String, Object> t = p.connectorTemplates().get(name);
            if (t != null) {
                kinds.addAll(ConnectorFiles.kindNames(t.get("kinds")));
            }
            if (d != null) {
                d.kinds().stream().filter(k -> p.kinds().contains(k)).forEach(kinds::add);
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("pack", p.name());
            row.put("kinds", List.copyOf(kinds));
            out.add(row);
        }
        return out;
    }

    /** The effective connector (its site file over its template, else the template alone), or null. */
    private ConnectorFiles.Definition safeRead(String name) {
        return effective(name).orElse(null);
    }

    /** The connector its site file and its template make (docs/guides/DATA_GUIDE.md, "Connector layers"); empty without a file. */
    public Optional<ConnectorLayers.Effective> layered(String name) {
        String text = hasSite(name) ? siteText(name) : null;
        return text == null ? Optional.empty() : Optional.of(layered(name, text));
    }

    /**
     * The effective connector of a name (KERNEL_AND_MODULES.md section 18.5): the site file merged over its template, else the template
     * alone (a pack's, or a module that is on); empty when neither is here or the file is not used.
     */
    public Optional<ConnectorFiles.Definition> effective(String name) {
        try {
            if (hasSite(name)) {
                ConnectorLayers.Effective e = layered(name, siteText(name));
                return Optional.of(e.definition());
            }
            return template(name).map(t -> files.parse(name, ConnectorLayers.templateText(files, name, t.definition(), "")));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    private ConnectorLayers.Effective layered(String name, String text) {
        Optional<Template> t = template(name);
        return ConnectorLayers.effective(files, name, text, t.map(Template::definition).orElse(null));
    }

    /** The connector names a pack refers to for which nothing is defined (the pack loads; those kinds report it). */
    public List<String> missingFor(Pack pack) {
        return pack.connectorRefs().stream().filter(n -> !defined(n)).toList();
    }

    /** What a pack's template would create, by name: for the pre-filled New connector form. */
    public Optional<Map<String, Object>> suggestion(String name) {
        return template(name).map(t -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("pack", t.pack());
            m.put("text", templateText(t));
            return m;
        });
    }

    /** A row of the list. */
    public Map<String, Object> summary(String name) {
        Map<String, Object> m = new LinkedHashMap<>();
        ConnectorFiles.Definition d = safeRead(name);
        Optional<SourcesProperties.ConnectorSettings> live = registry.applied(name);
        Optional<SourcesProperties.ConnectorSettings> startup = startup(name);
        Optional<Template> t = template(name);
        String plugin = d != null ? d.plugin() : live.map(SourcesProperties.ConnectorSettings::plugin).orElse(startup.map(SourcesProperties.ConnectorSettings::plugin)
                .orElse(t.map(x -> String.valueOf(x.definition().get("plugin"))).orElse(null)));
        List<String> kinds = d != null ? d.kinds() : live.map(SourcesProperties.ConnectorSettings::kinds).orElse(startup.map(SourcesProperties.ConnectorSettings::kinds).orElse(List.of()));
        m.put("name", name);
        m.put("origin", origin(name));
        m.put("plugin", plugin);
        // the resolved value (QA4-04: "${DRISHTI_LAKE_ENABLED:true}" with the variable false was listed as on while DISABLED)
        boolean enabled = d != null ? shownEnabled(d) : live.map(SourcesProperties.ConnectorSettings::enabled).orElse(startup.map(SourcesProperties.ConnectorSettings::enabled).orElse(true));
        List<String> listed = kinds.isEmpty() ? List.copyOf(bindings.kindsOf(name)) : kinds;       // the kinds bound to it (config/bindings.yaml)
        if (listed.isEmpty() && !enabled) {                 // one that is off is routed nothing and so bound nothing: its template says what it carries
            listed = t.map(x -> ConnectorFiles.kindNames(x.definition().get("kinds"))).orElse(listed);
        }
        m.put("kinds", listed);
        m.put("description", d == null ? "" : d.description());
        var status = registry.connectorStatuses().get(name);
        m.put("enabled", enabled);
        m.put("state", status == null ? (fileProblems.containsKey(name) ? "NOT_LOADED" : enabled ? "NOT_LOADED" : "DISABLED") : status.state());
        com.ash.drishtiplatform.api.engine.Health health = null;
        Instant last = null;
        var plugin1 = registry.plugin(name);
        if (plugin1.isPresent()) {
            health = registry.health(name);                    // the board's verdict (bounded): never the plugin's own check on a request
            last = registry.freshness(name).lastUpdate();
        }
        m.put("health", health == null ? null : com.ash.drishtiplatform.api.lifecycle.HealthView.line(health));
        // the connector's database pool (open, in use, idle, waiting, longest borrow); null when it has none
        m.put("pool", plugin1.map(com.ash.drishtiplatform.framework.server.connectors.PoolReport::of).orElse(null));
        m.put("lastUpdate", last);
        m.put("updated", updated.get(name));
        m.put("etag", d == null ? null : d.etag());
        m.put("problems", problemsOf(name, status));
        Object retry = registry.retryStatus(name).map(s -> com.ash.drishtiplatform.tools.concurrent.RetryBoard.describe(s, Instant.now())).orElse(null);
        m.put("retry", retry);
        // an internet connector that is off has its kinds served by the other connectors that hold them (the captured snapshot's store)
        List<String> standIns = registry.standIns(name);
        String[] shown = shown((String) m.get("state"), health, retry != null, standIns);
        m.put("servedBy", standIns);
        m.put("level", shown[0]);
        m.put("label", shown[1]);
        m.put("usedBy", usedBy(name));
        String held = notApproved.get(name);
        if (held != null) {                                             // requirements not approved: off, and saying why (rupaka/README.md section 6)
            m.put("state", "NOT_APPROVED");
            m.put("health", "DOWN: " + held);
            m.put("level", "warn");
            m.put("label", "waiting for approval");
            @SuppressWarnings("unchecked")
            List<String> problems = new ArrayList<>((List<String>) m.get("problems"));
            problems.add(0, held);
            m.put("problems", problems);
        }
        m.put("template", t.map(Template::pack).orElse(null));
        m.put("supersededFile", superseded(name) ? SUPERSEDED : null);
        String source = files.source(name);
        m.put("source", source == null ? origin(name) : source);
        return m;
    }

    /**
     * What the badge says, so no screen shows "running" for a connector that is down or serving nothing: {level, label} where the level is
     * ok, warn, down or off. A connector that runs but reports DOWN (or is being retried) is "down, retrying"; one that reports DEGRADED
     * (some of its tables cannot be read) is "degraded"; one only waiting for its broker is "degraded (live updates paused)", the state
     * Health's row shows; one whose health carries a warning (unreadable lines, nothing served for the day) is "running, with a warning".
     */
    /** The badge of an internet connector switched off whose kinds other connectors serve ({@code servedBy}): offline mode in all but name. */
    static final String SERVED_FROM_SNAPSHOT = "off (served from the snapshot)";

    static String[] shown(String state, com.ash.drishtiplatform.api.engine.Health health, boolean retrying) {
        return shown(state, health, retrying, List.of());
    }

    /** As above; {@code servedBy}: the connectors that serve the kinds of a switched-off internet connector ({@code SourceRegistry.standIns}). */
    static String[] shown(String state, com.ash.drishtiplatform.api.engine.Health health, boolean retrying, List<String> servedBy) {
        if ("DISABLED".equals(state) && servedBy != null && !servedBy.isEmpty()) {
            return new String[] {"off", SERVED_FROM_SNAPSHOT};
        }
        if ("DISABLED".equals(state)) {
            return new String[] {"off", "disabled"};
        }
        if (com.ash.drishtiplatform.framework.engine.source.OfflineMode.STATE.equals(state)) {
            return new String[] {"off", "off (offline mode)"};
        }
        if ("FAILED".equals(state)) {
            return new String[] {"down", retrying ? "failed, retrying" : "failed"};
        }
        if ("SUSPENDED".equals(state)) {
            return new String[] {"warn", "suspended (state kept)"};   // an administrator's suspend (docs/architecture/LIFECYCLE.md): Resume brings it back
        }
        if ("SHUTDOWN".equals(state)) {
            return new String[] {"off", "shut down"};
        }
        if ("IDLE".equals(state)) {
            return new String[] {"ok", "not configured"};         // an optional feature nobody set up: calm, never a fault
        }
        if (!"RUNNING".equals(state)) {
            return new String[] {"warn", "NOT_LOADED".equals(state) ? "not started" : String.valueOf(state).toLowerCase(java.util.Locale.ROOT)};
        }
        if (health != null && health.livePausedOnly()) {
            // the same state as Health's row (DEGRADED: live updates paused); the snapshot is served, and no roll-up counts it
            return new String[] {"warn", "degraded (live updates paused)"};
        }
        if (health != null && health.state() == com.ash.drishtiplatform.api.engine.Health.State.DOWN || retrying) {
            return new String[] {"down", retrying ? "down, retrying" : "down"};
        }
        if (health != null && health.state() == com.ash.drishtiplatform.api.engine.Health.State.DEGRADED) {
            // it serves, but some of its data cannot be read (an Iceberg table moved after it was written): never "running" (QA3B-03)
            return new String[] {"warn", "degraded"};
        }
        String notes = health == null ? "" : String.join("; ", health.reasons());
        if (notes.contains("unreadable") || notes.contains("0 rows served") || notes.contains("duplicate")) {
            return new String[] {"warn", "running, with a warning"};
        }
        return new String[] {"ok", "running"};
    }

    /** A generated file of an earlier release nobody edited: ignored, its template is in force (safe to delete; never deleted for you). */
    private boolean superseded(String name) {
        try {
            return template(name).isPresent() && ConnectorLayers.supersededFile(files, name);
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** The generated files of an earlier release that are ignored: never edited, their template is in force (Admin lists them). */
    public List<String> supersededFiles() {
        return files.names().stream().filter(this::superseded).toList();        // the operator's files only: an override is never a generated file
    }

    /** The message Admin shows for a superseded generated file. */
    static final String SUPERSEDED = "superseded generated file: an earlier release wrote it from the template and it was never edited; "
            + "the template is in force and the file is ignored (safe to delete)";

    private List<String> problemsOf(String name, SourceRegistry.ConnectorStatus status) {
        List<String> out = new ArrayList<>();
        if (fileProblems.containsKey(name)) {
            out.add(fileProblems.get(name) + (registry.applied(name).isPresent() ? " (the last good configuration is running)" : ""));
        }
        if (status != null && status.problem() != null && !"RUNNING".equals(status.state()) && !"DISABLED".equals(status.state())
                && !com.ash.drishtiplatform.framework.engine.source.OfflineMode.STATE.equals(status.state())) {
            out.add(status.state().equals("IDLE") ? "not configured: " + status.problem() : status.problem());
        }
        return out;
    }

    public List<Map<String, Object>> list() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (String n : names()) {
            out.add(summary(n));
        }
        return out;
    }

    /** Folder level problems: files that are not connector files by name. */
    public List<String> misnamed() {
        return files.misnamed();
    }

    /** The detail of one connector: effective settings with credentials masked, the file text, version and usage. */
    public Map<String, Object> detail(String name) {
        if (!defined(name)) {
            throw new DrishtiException(ErrorCode.CONNECTOR_NOT_FOUND, "no connector named '" + name + "'");
        }
        Map<String, Object> m = new LinkedHashMap<>(summary(name));
        ConnectorFiles.Definition d = safeRead(name);
        Map<String, String> settings;
        if (d != null) {
            settings = d.settings();
        } else {
            settings = registry.applied(name).map(SourcesProperties.ConnectorSettings::settings).orElse(
                    startup(name).map(SourcesProperties.ConnectorSettings::settings).orElse(Map.of()));
        }
        Map<String, String> shown = new LinkedHashMap<>();
        settings.forEach((k, v) -> shown.put(k, ConnectorSecrets.secretKey(k) && !v.isBlank() && !ConnectorSecrets.reference(v) ? "***" : v));
        m.put("settings", shown);
        java.util.Set<String> served = new java.util.LinkedHashSet<>();          // the kinds it carries: its own list, and every pack's route to it
        if (m.get("kinds") instanceof java.util.Collection<?> own) {
            own.forEach(k -> served.add(String.valueOf(k)));
        }
        packs.packs().forEach(pk -> pk.routes().forEach((kind, to) -> {
            if (name.equals(to)) {
                served.add(kind);
            }
        }));
        m.put("indexed", indexedKinds(String.valueOf(m.get("plugin")), served, settings));
        m.put("tls", tlsSummary(settings));
        m.put("proxy", ConnectorProxy.summary(takesProxy(String.valueOf(m.get("plugin"))), settings, env::resolveRequiredPlaceholders));
        m.put("text", hasSite(name) ? siteText(name) : null);       // the site layer: the operator's file with the Admin override over it
        if (files.exists(name)) {
            m.put("file", files.file(name).toString());               // the operator's file: read only here
        }
        m.put("override", overrideDoc(name).isPresent());
        m.put("layers", layersOf(name));
        // which layer each value came from: the template, the site's override, or a complete site file
        Optional<ConnectorLayers.Effective> layers = Optional.empty();
        try {
            layers = layered(name);
        } catch (RuntimeException e) {
            // an unusable file: its problem is in the summary
        }
        Map<String, String> origins = new LinkedHashMap<>();
        if (layers.isPresent()) {
            origins.putAll(layers.get().origins());
            m.put("layer", layers.get().layer());
            m.put("superseded", layers.get().superseded());
        } else {
            settings.keySet().forEach(k -> origins.put(k, template(name).isPresent() ? ConnectorLayers.TEMPLATE : "server"));
            m.put("layer", template(name).isPresent() ? ConnectorLayers.TEMPLATE : "server");
            m.put("superseded", false);
        }
        m.put("origins", origins);
        template(name).ifPresent(t -> m.put("templateFrom", t.owner()));
        m.put("directory", files.dir().toString());
        template(name).ifPresent(t -> m.put("packDefault", templateText(t)));
        m.put("history", overrides.history(com.ash.drishtiplatform.framework.identity.OverrideStore.CONNECTOR, name).stream().map(r -> {
            Map<String, Object> h = new LinkedHashMap<>();
            h.put("id", r.id());
            h.put("at", r.at());
            h.put("bytes", r.document().getBytes(java.nio.charset.StandardCharsets.UTF_8).length);
            h.put("by", r.actor());
            h.put("reason", r.reason());
            return h;
        }).toList());
        return m;
    }

    /**
     * Per kind of the connector, whether its ids are in the search index ({@link com.ash.drishtiplatform.framework.common.support.SearchScope}, the
     * rule the lake plugin and the file store apply to their own settings): what {@code doctor --acceptance} asks of a kind (search, or DATA).
     * Null for a plugin whose search no layout decides.
     */
    static Map<String, Boolean> indexedKinds(String plugin, Object kinds, Map<String, String> settings) {
        var scope = com.ash.drishtiplatform.framework.common.support.SearchScope.of(plugin, settings);
        if (scope.isEmpty() || !(kinds instanceof java.util.Collection<?> list)) {
            return null;
        }
        Map<String, Boolean> out = new LinkedHashMap<>();
        list.forEach(k -> out.put(String.valueOf(k), scope.get().indexed(String.valueOf(k))));
        return out;
    }

    /** The operator's file and the Admin override, each with its own settings (Admin shows both; the override wins). */
    private Map<String, Object> layersOf(String name) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("site", layerOf(fileText(name)));
        out.put("override", layerOf(overrideDoc(name).map(com.ash.drishtiplatform.framework.identity.OverrideStore.Doc::document).orElse(null)));
        return out;
    }

    private Map<String, Object> layerOf(String text) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("present", text != null);
        m.put("text", text);
        Map<String, String> settings = new LinkedHashMap<>();
        if (text != null && !text.isBlank()) {
            try {
                Map<String, Object> raw = new com.fasterxml.jackson.databind.ObjectMapper(new com.fasterxml.jackson.dataformat.yaml.YAMLFactory())
                        .readValue(text, new com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>() {});
                Map<String, Object> flat = new LinkedHashMap<>();
                if (raw != null && raw.get("settings") instanceof Map<?, ?> st) {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> typed = (Map<String, Object>) st;
                    PackLoader.flatten("", typed, flat);
                }
                flat.forEach((k, v) -> settings.put(k, ConnectorSecrets.secretKey(k) && v != null && !ConnectorSecrets.reference(String.valueOf(v)) ? "***" : String.valueOf(v)));
            } catch (java.io.IOException | RuntimeException e) {
                // an unusable layer: its problem is in the summary
            }
        }
        m.put("settings", settings);
        return m;
    }

    /** True when the plugin's connectors speak HTTP and so offer the shared {@code proxy.*} section. */
    private boolean takesProxy(String plugin) {
        SettingCatalogue.PluginSpec spec = catalogue.of(plugin);
        return spec != null && spec.proxy();
    }

    /** The TLS the settings ask for and when each configured certificate expires; {@code null} when no {@code tls.*} setting is given. */
    public static Map<String, Object> tlsSummary(Map<String, String> settings) {
        return com.ash.drishtiplatform.framework.server.net.TlsSummary.of(settings);
    }

    /** The connectors a pack names, with the state of each and where to edit it; those nothing defines are listed as missing. */
    public Map<String, Object> packView(String packName) {
        Pack pack = packs.packs().stream().filter(p -> p.name().equals(packName)).findFirst().orElseThrow(
                () -> new DrishtiException(ErrorCode.ENTITY_NOT_FOUND, "'" + packName + "' is not a loaded pack (load it first: Admin -> Packs -> Load)"));
        List<Map<String, Object>> rows = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        for (String n : pack.connectorRefs()) {
            Map<String, Object> row = new LinkedHashMap<>();
            if (defined(n)) {
                row.putAll(summary(n));
                row.put("defined", true);
            } else {
                row.put("name", n);
                row.put("defined", false);
                row.put("state", "NOT_CONFIGURED");
                row.put("level", "down");
                row.put("label", "not configured");
                row.put("problems", List.of("connector " + n + " is not configured"));
                missing.add(n);
            }
            row.put("kinds", pack.routes().entrySet().stream().filter(e -> e.getValue().equals(n)).map(Map.Entry::getKey).toList());
            row.put("editUrl", "/admin/connectors?name=" + n);
            row.put("createUrl", "/admin/connectors?new=" + n);
            row.put("hasTemplate", pack.connectorTemplates().containsKey(n));
            rows.add(row);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("pack", packName);
        out.put("connectors", rows);
        out.put("missing", missing);
        out.put("directory", files.dir().toString());
        return out;
    }

    // -- plugins ---------------------------------------------------------------------------------------------------

    public List<Map<String, Object>> plugins() {
        List<Map<String, Object>> out = new ArrayList<>();
        catalogue.all().forEach((name, spec) -> {
            out.add(pluginRow(name, spec));
            if (name.equals(PluginAliases.LAKE)) {           // the older names stay listed (as Admin's probe lists them), each with the lake plugin's form
                for (String alias : PluginAliases.names()) {
                    Map<String, Object> a = pluginRow(alias, spec);
                    a.put("aliasOf", PluginAliases.LAKE);
                    a.put("format", PluginAliases.format(alias).orElseThrow());
                    out.add(a);
                }
            }
        });
        return out;
    }

    private static Map<String, Object> pluginRow(String name, SettingCatalogue.PluginSpec spec) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", name);
        m.put("tls", spec.tls());
        m.put("proxy", spec.proxy());
        m.put("declared", spec.declared());
        m.put("settings", spec.settings().stream().map(s -> {
            Map<String, Object> x = new LinkedHashMap<>();
            x.put("name", s.name());
            x.put("type", s.type());
            x.put("required", s.required());
            x.put("default", s.defaultValue());
            x.put("description", s.description());
            x.put("secret", s.secret() || ConnectorSecrets.secretKey(s.name()));
            x.put("group", s.group());
            return x;
        }).toList());
        return m;
    }

    // -- validation ------------------------------------------------------------------------------------------------

    /** Checks a definition as the form or the file would save it. {@code strict} refuses literal credentials. */
    public List<Problem> validate(ConnectorFiles.Definition d, boolean strict) {
        List<Problem> out = new ArrayList<>();
        var spec = catalogue.of(d.plugin());
        if (spec == null) {
            out.add(new Problem("error", "plugin", "no plugin named '" + d.plugin() + "' (installed: " + String.join(", ", new TreeSet<>(catalogue.all().keySet())) + ")"));
        }
        Set<String> known = new TreeSet<>();
        packs.packs().forEach(p -> known.addAll(p.kinds()));
        for (String k : d.kinds()) {
            if (!known.isEmpty() && !known.contains(k)) {
                out.add(new Problem("warning", "kinds", "kind '" + k + "' is not owned by a loaded pack (loaded: " + String.join(", ", known.stream().limit(8).toList()) + (known.size() > 8 ? ", and " + (known.size() - 8) + " more" : "") + ")"));
            }
        }
        List<String> own = com.ash.drishtiplatform.lake.config.ConnectorLake.PLUGINS.contains(d.plugin())
                ? com.ash.drishtiplatform.lake.config.ConnectorLake.overridden(d.settings()) : List.of();
        for (String k : own) {                                  // both forms: the explicit path wins (DATA_LAKE_GUIDE.md section 6)
            out.add(new Problem("warning", "settings." + k, "the connector names lake " + d.settings().get(com.ash.drishtiplatform.lake.config.ConnectorLake.LAKE)
                    + " and gives " + k + " itself: its own value wins over the lake file's"));
        }
        boolean on = shownEnabled(d);
        try {
            enabled(d);
        } catch (IllegalArgumentException e) {
            if (e.getMessage().contains("'enabled' is true or false")) {     // a placeholder that resolves to neither (QA4-04)
                out.add(new Problem("error", "enabled", e.getMessage().substring(e.getMessage().indexOf("'enabled'"))));
            }
        }
        for (Map.Entry<String, String> e : d.settings().entrySet()) {
            String key = e.getKey();
            String v = e.getValue();
            String where = "settings." + key;
            if (v.length() > MAX_VALUE || v.indexOf('\n') >= 0 || v.indexOf('\r') >= 0) {
                out.add(new Problem("error", where, "one line of at most " + MAX_VALUE + " characters"));
                continue;
            }
            SettingSpec s = spec == null ? null : spec.find(key);
            boolean secret = s != null ? s.secret() : ConnectorSecrets.secretKey(key);
            if (s != null && !s.secret() && ConnectorSecrets.secretKey(key)) {
                secret = true;
            }
            if (secret && !v.isEmpty() && !ConnectorSecrets.reference(v)) {
                out.add(new Problem(strict ? "error" : "warning", where, "a credential is never written into a connector file; use an environment reference such as ${"
                        + key.replaceAll("[^A-Za-z0-9]+", "_").toUpperCase(java.util.Locale.ROOT) + "} or a file: reference such as file:/run/secrets/" + key));
            } else if (!secret && ConnectorSecrets.urlPassword(v)) {
                out.add(new Problem(strict ? "error" : "warning", where, "a password inside a URL is never written into a connector file; give it as a separate setting that is a ${ENV} reference"));
            }
            if (s != null && !PLACEHOLDER.matcher(v).find()) {
                String t = s.type();
                if ("int".equals(t) && !v.matches("-?\\d+")) {
                    out.add(new Problem("error", where, "a whole number"));
                } else if ("boolean".equals(t) && !v.equalsIgnoreCase("true") && !v.equalsIgnoreCase("false")) {
                    out.add(new Problem("error", where, "true or false"));
                } else if (t.startsWith("enum:") && !List.of(t.substring(5).split("\\|")).contains(v)) {
                    out.add(new Problem("error", where, "one of " + t.substring(5).replace("|", ", ")));
                }
            }
            if (spec != null && spec.declared() && s == null && !com.ash.drishtiplatform.framework.common.NamedResources.REFERENCES.containsKey(key)) {   // broker:, db: name a section
                out.add(new Problem("warning", where, "'" + key + "' is not a setting the " + d.plugin() + " plugin reads (a typo?)"));
            }
        }
        if (spec != null && spec.proxy() && d.settings().keySet().stream().anyMatch(k -> k.equals("proxy") || k.startsWith("proxy."))) {
            // the proxy block is checked for meaning (a missing url, a half-given login, an https proxy), not only for shape
            Object bad = ConnectorProxy.summary(true, d.settings(), v -> v).get("error");
            if (bad != null && !String.valueOf(bad).contains("is not set")) {
                out.add(new Problem("error", "settings.proxy", String.valueOf(bad)));
            }
        }
        boolean named = com.ash.drishtiplatform.framework.common.NamedResources.REFERENCES.keySet().stream().anyMatch(k -> d.settings().get(k) != null
                && !d.settings().get(k).isBlank());                // a named broker's or database's section supplies the connection
        if (on && spec != null && spec.declared()) {
            for (SettingSpec s : spec.settings()) {
                if (s.required() && !s.name().endsWith(".*") && s.defaultValue() == null
                        && !(named && com.ash.drishtiplatform.framework.common.NamedResources.KNOWN.contains(s.name()))
                        && (d.settings().get(s.name()) == null || d.settings().get(s.name()).isBlank())) {
                    out.add(new Problem("error", "settings." + s.name(), "required by the " + d.plugin() + " plugin"));
                }
            }
        }
        // writes: (ADMIN_GUIDE.md section 28.4): a command without its guard or idempotency clause, or naming an unknown :param, is refused
        // and the connector stays read-only for it; said as a warning, so the connector itself still loads and reads
        WriteCheck check = writeCheck;
        (check == null ? Map.<String, List<String>>of() : check.problems(d, registry.plugin(d.name()))).forEach((cmd, ps) ->
                ps.forEach(m -> out.add(new Problem("warning", "writes." + cmd, m + " (this command is refused: the connector stays read-only for it)"))));
        return out;
    }

    private static String errors(List<Problem> ps) {
        return String.join("; ", ps.stream().filter(p -> "error".equals(p.level())).map(p -> p.field() + ": " + p.message()).toList());
    }

    /** Turns the body of a PUT or a test into the file text: either the YAML as typed, or the form's fields rendered. */
    @SuppressWarnings("unchecked")
    public String textOf(String name, Map<String, Object> body, String user) {
        if (body.get("text") instanceof String t) {
            return t;
        }
        List<String> kinds = new ArrayList<>();
        if (body.get("kinds") instanceof List<?> l) {
            l.forEach(x -> kinds.add(String.valueOf(x)));
        }
        Map<String, Object> flat = new LinkedHashMap<>();
        if (body.get("settings") instanceof Map<?, ?> s) {
            PackLoader.flatten("", (Map<String, Object>) s, flat);
        }
        flat.values().removeIf(v -> v == null || String.valueOf(v).isEmpty());
        if (body.get("plugin") == null) {
            throw new DrishtiException(ErrorCode.CONNECTOR_INVALID, "'plugin' is required");
        }
        Map<String, Object> requires = Map.of();                          // the form has no requires: field; keep the file's (rupaka/README.md section 4)
        ConnectorFiles.Definition before = safeRead(name);
        if (body.get("requires") instanceof Map<?, ?> r) {
            requires = (Map<String, Object>) r;
        } else if (before != null) {
            requires = before.requires();
        }
        // nor a computation's (DATA_ARCHITECTURE.md › Reactive connectors, section 5): a reactive connector's kinds, reads, engine and triggers are kept as written
        Map<String, Object> compute = before != null && "reactive".equals(String.valueOf(body.get("plugin"))) ? before.compute() : Map.of();
        flat.remove(ConnectorFiles.COMPUTE_SETTING);
        return files.render("# Written from Admin -> Connectors by " + user + " on " + java.time.LocalDate.now(java.time.ZoneOffset.UTC) + ".", String.valueOf(body.get("plugin")),
                body.get("enabled"), kinds, body.get("description") == null ? "" : String.valueOf(body.get("description")), flat, requires, compute,
                before == null ? Map.of() : before.writes());          // nor writes: (ADMIN_GUIDE.md section 28.4): kept as written
    }

    /** Parses a text as the named connector's file and validates it; throws DRS-5031 with every error. */
    public ConnectorFiles.Definition check(String name, String text, List<Problem> warningsOut) {
        if (!ConnectorFiles.validName(name)) {
            throw new DrishtiException(ErrorCode.CONNECTOR_INVALID, "'" + name + "' is not a connector name: lower case letters, digits and hyphens, starting with a letter or digit"
                    + ("plugins".equals(name) || "history".equals(name) ? " ('" + name + "' is reserved)" : ""));
        }
        ConnectorFiles.Definition d;
        try {
            d = layered(name, ConnectorLayers.stack(files, name, fileText(name), text)).definition();   // an override is checked merged over its file and template
        } catch (ConnectorFiles.InvalidFile e) {
            throw new DrishtiException(ErrorCode.CONNECTOR_INVALID, e.getMessage());
        }
        List<Problem> ps = validate(d, true);
        String errs = errors(ps);
        if (!errs.isEmpty()) {
            throw new DrishtiException(ErrorCode.CONNECTOR_INVALID, "the connector is not valid: " + errs);
        }
        if (warningsOut != null) {
            ps.stream().filter(p -> "warning".equals(p.level())).forEach(warningsOut::add);
        }
        return d;
    }

    /** The kinds the loaded packs own, for the kinds picker. */
    public List<String> knownKinds() {
        Set<String> known = new TreeSet<>();
        packs.packs().forEach(p -> known.addAll(p.kinds()));
        return List.copyOf(known);
    }

    /** A YAML text as the form's fields, plus its findings (a text that cannot be read comes back as one error). */
    public Map<String, Object> parseDraft(String name, String text) {
        Map<String, Object> m = new LinkedHashMap<>();
        try {
            ConnectorFiles.Definition d = files.parse(ConnectorFiles.validName(name) ? name : "draft", text);
            m.put("plugin", d.plugin());
            m.put("enabled", d.isEnabled());
            m.put("kinds", d.kinds());
            m.put("description", d.description());
            m.put("settings", d.settings());
            m.put("problems", validate(d, true));
        } catch (ConnectorFiles.InvalidFile e) {
            m.put("problems", List.of(new Problem("error", "yaml", e.getMessage())));
        }
        return m;
    }

    /** Structured findings for a draft, without saving anything (errors and warnings). */
    public List<Problem> validateText(String name, String text) {
        if (!ConnectorFiles.validName(name)) {
            return List.of(new Problem("error", "name", "lower case letters, digits and hyphens, starting with a letter or digit"));
        }
        try {
            return validate(files.parse(name, text), true);
        } catch (ConnectorFiles.InvalidFile e) {
            return List.of(new Problem("error", "yaml", e.getMessage()));
        }
    }

    // -- changing --------------------------------------------------------------------------------------------------

    /** The outcome of a change: the new detail, the setting names that changed, and what the server did. */
    public record Change(Map<String, Object> detail, List<String> changed, List<Problem> warnings) {}

    private void requireUnused(String name, String what, boolean confirm) {
        List<Map<String, Object>> used = usedBy(name);
        if (!used.isEmpty() && !confirm) {
            throw new DrishtiException(ErrorCode.CONNECTOR_CONFLICT, what + " connector '" + name + "' would stop serving " + usageText(used)
                    + "; repeat with confirm=true to go ahead");
        }
    }

    public static String usageText(List<Map<String, Object>> used) {
        List<String> parts = new ArrayList<>();
        for (Map<String, Object> u : used) {
            @SuppressWarnings("unchecked")
            List<String> kinds = (List<String>) u.get("kinds");
            parts.add("pack " + u.get("pack") + (kinds.isEmpty() ? "" : " (" + String.join(", ", kinds) + ")"));
        }
        return String.join("; ", parts);
    }

    /**
     * Saves a connector's Admin override (a row of the Drishti database; the operator's files are never written). An existing connector
     * needs the etag the caller read ({@code ifMatch}); switching off a connector that packs use needs {@code confirm}. The change is
     * applied at once, on every node, and its outcome is in the returned detail.
     */
    public Change save(String name, String text, String ifMatch, boolean confirm) {
        return save(name, text, ifMatch, confirm, "", "");
    }

    /** As above, recording who saved it and why (the override's history). */
    public Change save(String name, String text, String ifMatch, boolean confirm, String actor, String reason) {
        List<Problem> warnings = new ArrayList<>();
        ConnectorFiles.Definition next = check(name, text, warnings);
        scanLock.lock();
        try {
            String current = hasSite(name) ? ConnectorFiles.etag(siteText(name)) : null;
            if (current != null && (ifMatch == null || !ifMatch.equals(current))) {
                throw new DrishtiException(ErrorCode.CONNECTOR_CONFLICT, ifMatch == null
                        ? "connector '" + name + "' already exists; send the etag you read as If-Match to change it"
                        : "connector '" + name + "' changed since you read it (now " + current + ", you have " + ifMatch + "); reload it and apply your edit again");
            }
            ConnectorFiles.Definition before = safeRead(name);
            if (before != null && shownEnabled(before) && !shownEnabled(next)) {
                requireUnused(name, "disabling", confirm);
            }
            List<String> changed = diff(before, next);
            String override = overrideText(name, text, next);
            if (override == null) {
                if (overrideDoc(name).isPresent() || hidden().contains(name)) {
                    withdraw(name, "nothing differs from the layers below", actor);        // the template and the site file decide again
                }
            } else {
                write(name, override, false, reason, actor);
            }
            scan();
            return new Change(detail(name), changed, warnings);
        } finally {
            scanLock.unlock();
        }
    }

    /** Withdraws the override of a connector: the row stays (so a peer's older text cannot come back) and says so. */
    private void withdraw(String name, String reason, String actor) {
        write(name, "", true, reason, actor);
    }

    /** Stores an Admin override: given by the Admin controller, the only writer of the override store (guard, like the switch ledger's). */
    @FunctionalInterface
    public interface OverrideWriter {
        void write(String name, String document, boolean removed, String reason, String actor);
    }

    private volatile OverrideWriter writer;

    /** Wires the writer of the override store (the Admin controller gives it). */
    public void overrideWriter(OverrideWriter w) {
        writer = w;
    }

    private void write(String name, String document, boolean removed, String reason, String actor) {
        OverrideWriter w = writer;
        if (w == null) {
            throw new IllegalStateException("the override store is not wired on this server: connectors cannot be edited here");
        }
        w.write(name, document, removed, reason == null ? "" : reason, actor == null ? "" : actor);
    }

    /**
     * What Admin and the connector designer write for a connector with a template: only the keys that differ from it (the site override,
     * docs/guides/DATA_GUIDE.md "Connector layers"); null when nothing differs. The text as given when there is no template, it names
     * another plugin, it drops a template setting, or it is already the override.
     */
    String overrideText(String name, String text, ConnectorFiles.Definition wanted) {
        Optional<Template> t = template(name);
        String fileText = fileText(name);
        if (t.isEmpty() && fileText == null) {
            return text;                                                  // a connector of its own, created in Admin: the whole text
        }
        Map<String, Object> ov;
        try {
            ConnectorFiles.Definition base = t.isPresent() ? ConnectorLayers.effective(files, name, fileText == null ? "" : fileText, t.get().definition()).definition()
                    : files.parse(name, fileText);
            ov = ConnectorLayers.overrideOf(base, wanted);
        } catch (RuntimeException e) {
            return text;
        }
        if (ov == null) {
            return text;
        }
        if (ov.isEmpty()) {
            return null;
        }
        String header = "# The Admin override of connector " + name + ": only what Admin changes. The rest is "
                + (t.isPresent() ? t.get().owner() + "'s template" : "the site file") + ", merged in memory (docs/guides/DATA_GUIDE.md, \"Connector layers\").";
        Object en = ov.get("enabled");
        @SuppressWarnings("unchecked")
        Map<String, Object> st = ov.get("settings") instanceof Map<?, ?> s ? (Map<String, Object>) s : Map.of();
        try {
            Map<String, Object> doc = new LinkedHashMap<>();
            if (en != null) {
                doc.put("enabled", en);
            }
            if (ov.get("description") != null) {
                doc.put("description", ov.get("description"));
            }
            if (!st.isEmpty()) {
                doc.put("settings", st);
            }
            return header + "\n" + new com.fasterxml.jackson.databind.ObjectMapper(new com.fasterxml.jackson.dataformat.yaml.YAMLFactory()
                    .disable(com.fasterxml.jackson.dataformat.yaml.YAMLGenerator.Feature.WRITE_DOC_START_MARKER)
                    .enable(com.fasterxml.jackson.dataformat.yaml.YAMLGenerator.Feature.MINIMIZE_QUOTES)).writeValueAsString(doc);
        } catch (java.io.IOException e) {
            return text;
        }
    }

    /** Records a connector's switch in the switch ledger: given by an Admin controller, the only writer of the ledger (guard mk-g10). */
    @FunctionalInterface
    public interface Recorder {
        void record(String name, boolean on, String reason, String actor);
    }

    /**
     * Switches a connector on or off for the whole cluster: checked here (switching off a connector a pack uses needs {@code confirm}),
     * recorded by Admin's {@code recorder} as an entry of the switch ledger (i9b lane C, decision S1), then applied; its file is never
     * written.
     */
    public Change setEnabled(String name, boolean enabled, String reason, String actor, boolean confirm, Recorder recorder) {
        if (!defined(name)) {
            throw new DrishtiException(ErrorCode.CONNECTOR_NOT_FOUND, "no connector named '" + name + "'");
        }
        if (switchboard == null) {
            throw new IllegalStateException("the switch ledger is not wired on this server: connectors cannot be switched here");
        }
        ConnectorFiles.Definition before = safeRead(name);
        boolean on = before != null ? shownEnabled(before) : registry.applied(name).or(() -> startup(name)).map(SourcesProperties.ConnectorSettings::enabled)
                .orElse(true);
        if (!enabled && on) {
            requireUnused(name, "disabling", confirm);
        }
        recorder.record(name, enabled, reason, actor);
        switched(name);
        return new Change(detail(name), List.of("enabled"), List.of());
    }

    /** Text of a connector that has no file yet: its pack template, or what runs. */
    private String baseText(String name) {
        Optional<Template> t = template(name);
        if (t.isPresent()) {
            return templateText(t.get());
        }
        SourcesProperties.ConnectorSettings cs = registry.applied(name).or(() -> startup(name)).orElse(null);
        if (cs == null) {
            throw new DrishtiException(ErrorCode.CONNECTOR_NOT_FOUND, "no connector named '" + name + "'");
        }
        return files.render("# Created from the running definition.", cs.plugin(), cs.enabled(), cs.kinds(), "", cs.settings());
    }

    /**
     * Deletes a connector in Admin. The server never removes an operator's file or a pack's template: a connector one of them still
     * defines is switched off in the switch ledger and hidden (an override row says so), and the answer tells the operator to remove the
     * file themselves. A connector only an Admin override defines is gone with its override.
     */
    public Change delete(String name, String ifMatch, boolean confirm, String actor, String reason, Recorder recorder) {
        scanLock.lock();
        try {
            if (!defined(name)) {
                throw new DrishtiException(ErrorCode.CONNECTOR_NOT_FOUND, "no connector named '" + name + "'");
            }
            String site = hasSite(name) ? siteText(name) : null;
            if (ifMatch != null && site != null && !ifMatch.equals(ConnectorFiles.etag(site))) {
                throw new DrishtiException(ErrorCode.CONNECTOR_CONFLICT, "connector '" + name + "' changed since you read it; reload it");
            }
            requireUnused(name, "deleting", confirm);
            Optional<Template> t = template(name);
            boolean file = files.exists(name);
            boolean lower = file || t.isPresent() || startup(name).isPresent();
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("name", name);
            out.put("deleted", true);
            if (lower) {
                write(name, "hidden: true\n", true, reason, actor);
                recorder.record(name, false, "deleted in Admin" + (reason == null || reason.isBlank() ? "" : ": " + reason), actor);
                out.put("message", file ? removeYourself(name, files.file(name).toString(), "file", "connector")
                        : t.isPresent() ? removeYourself(name, t.get().owner() + "'s template", t.get().owner().startsWith("module") ? "module" : "pack", "connector")
                        : name + " is switched off and hidden; the server's configuration still defines it: remove it there");
            } else {
                withdraw(name, "deleted in Admin", actor);
                out.put("message", name + " is deleted");
            }
            scan();
            switched(name);
            if (lower && t.isEmpty()) {
                registry.remove(name);
            }
            return new Change(out, List.of(), List.of());
        } finally {
            scanLock.unlock();
        }
    }

    /**
     * The one wording of an Admin delete or uninstall of something the operator's (or the release's) files define: the server never removes
     * those, so it is switched off and hidden and the operator is told what to remove ({@code of}: connector, pack, file).
     */
    public static String removeYourself(String name, String where, String what, String of) {
        return name + " is switched off and hidden; " + where + " still defines it: remove that " + what + " to remove the " + of + " for good";
    }

    /** The check of a definition's {@code writes:} (given by the edit module); without it there are no write problems. */
    public void writeCheck(WriteCheck c) {
        this.writeCheck = c;
    }

    /** Admin, Health's comparison of this node's connector files with the other nodes'. */
    public void fileDrift(ConnectorFileDrift d) {
        this.fileDrift = d;
    }

    /** Connector edits an earlier release kept in the content store, never folded on this node: listed in Health, not applied. */
    private volatile List<String> storeLeftovers = List.of();

    /** The content store's connector edits of an earlier release (listed in Health; save each in Admin -> Connectors to apply it). */
    public void storeLeftovers(List<String> names) {
        storeLeftovers = names == null ? List.of() : List.copyOf(names);
    }

    /** Puts the layers below the Admin override back in force (the template and the site file decide again): the override is withdrawn, its text kept in the history. */
    public Change reset(String name, String ifMatch, String actor) {
        if (template(name).isEmpty() && overrideDoc(name).isEmpty()) {
            throw new DrishtiException(ErrorCode.CONNECTOR_CONFLICT,
                    "connector '" + name + "' has no template or Admin override to go back from; delete it, or edit it");
        }
        scanLock.lock();
        try {
            String text = hasSite(name) ? siteText(name) : null;
            if (text != null && ifMatch != null && !ifMatch.equals(ConnectorFiles.etag(text))) {
                throw new DrishtiException(ErrorCode.CONNECTOR_CONFLICT, "connector '" + name + "' changed since you read it; reload it");
            }
            ConnectorFiles.Definition before = safeRead(name);
            if (overrideDoc(name).isPresent()) {
                withdraw(name, "reset in Admin", actor);
            }
            scan();
            ConnectorFiles.Definition after = safeRead(name);
            return new Change(detail(name), before == null || after == null ? List.of() : diff(before, after), List.of());
        } finally {
            scanLock.unlock();
        }
    }

    public Change reset(String name, String ifMatch) {
        return reset(name, ifMatch, "");
    }

    public Change restore(String name, String id, String ifMatch, boolean confirm) {
        return restore(name, id, ifMatch, confirm, "");
    }

    /** Puts a kept earlier text back (saved as a new edit; the history keeps both). */
    public Change restore(String name, String id, String ifMatch, boolean confirm, String actor) {
        String text = revisionText(name, id);
        String current = hasSite(name) ? ConnectorFiles.etag(siteText(name)) : null;
        return save(name, text, current == null ? null : ifMatch == null ? current : ifMatch, confirm, actor, "restored version " + id);
    }

    /** The text of a kept earlier version of the Admin override. */
    public String revisionText(String name, String id) {
        return overrides.history(com.ash.drishtiplatform.framework.identity.OverrideStore.CONNECTOR, name).stream().filter(r -> r.id().equals(id)).findFirst()
                .map(com.ash.drishtiplatform.framework.identity.OverrideStore.Revision::document)
                .orElseThrow(() -> new DrishtiException(ErrorCode.CONNECTOR_NOT_FOUND, "no kept version " + id + " of connector '" + name + "'"));
    }

    private static List<String> diff(ConnectorFiles.Definition a, ConnectorFiles.Definition b) {
        List<String> out = new ArrayList<>();
        if (a == null) {
            out.add("(new connector)");
            out.addAll(b.settings().keySet());
            return out;
        }
        if (!a.plugin().equals(b.plugin())) {
            out.add("plugin");
        }
        if (!a.enabled().equals(b.enabled())) {
            out.add("enabled");
        }
        if (!a.kinds().equals(b.kinds())) {
            out.add("kinds");
        }
        Set<String> keys = new TreeSet<>(a.settings().keySet());
        keys.addAll(b.settings().keySet());
        for (String k : keys) {
            if (!java.util.Objects.equals(a.settings().get(k), b.settings().get(k))) {
                out.add(k);
            }
        }
        return out;
    }

    // -- testing ---------------------------------------------------------------------------------------------------

    /** Starts a throwaway instance on the text's settings, reads from it, and reports; nothing running is touched. */
    public Map<String, Object> test(String name, String text) {
        return test(name, text, List.of());
    }

    /**
     * {@link #test(String, String)} with the kinds the person means to bind it to ({@code asked}: the connector designer's Kinds, before a
     * binding exists): a file names no kind (config/bindings.yaml does), so without them a new connector's test could list nothing it holds.
     */
    public Map<String, Object> test(String name, String text, List<String> asked) {
        ConnectorFiles.Definition d;
        try {
            d = files.parse(name, text);
        } catch (ConnectorFiles.InvalidFile e) {
            return failure(name, "the connector is not valid: " + e.getMessage(), null);
        }
        List<Problem> ps = validate(d, false);
        String errs = errors(ps);
        if (!errs.isEmpty()) {
            return failure(name, "the connector is not valid: " + errs, d.plugin());
        }
        Map<String, String> resolved = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : d.settings().entrySet()) {
            try {
                resolved.put(e.getKey(), env.resolveRequiredPlaceholders(e.getValue()));
            } catch (IllegalArgumentException x) {
                return failure(name, "setting '" + e.getKey() + "' refers to an environment variable that is not set: " + e.getValue(), d.plugin());
            }
        }
        Map<String, String> read;
        try {
            read = ConnectorSecrets.resolve(com.ash.drishtiplatform.framework.common.NamedResources.connector(name, d.plugin(), resolved));   // as it runs
        } catch (IllegalArgumentException | IllegalStateException x) {
            return failure(name, x.getMessage(), d.plugin());
        }
        List<String> secrets = new ArrayList<>();
        read.forEach((k, v) -> {
            if (ConnectorSecrets.secretKey(k) && !v.isBlank()) {
                secrets.add(v);
            }
        });
        // the kinds it serves: a reactive connector's own, else what its packs route to it and what config/bindings.yaml binds to it
        List<String> kinds = d.kinds().isEmpty() ? java.util.stream.Stream.concat(usedBy(name).stream().flatMap(u -> {
            @SuppressWarnings("unchecked")
            List<String> ks = (List<String>) u.get("kinds");
            return ks.stream();
        }), java.util.stream.Stream.concat(bindings.kindsOf(name).stream(), (asked == null ? List.<String>of() : asked).stream()))
                .filter(k -> k != null && !k.isBlank()).distinct().toList() : d.kinds();
        ConnectionProbe.Result r = probe.probe(d.plugin(), kinds, read, probeDates, probeTimeoutMs);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("connector", name);
        out.put("plugin", d.plugin());
        out.put("ok", r.ok());
        out.put("health", r.health());
        out.put("ms", r.ms());
        String err = r.error();
        for (String s : secrets) {
            err = err == null ? null : err.replace(s, "***");
        }
        out.put("error", err);
        out.put("hint", err == null ? null : hint(err));
        // the connection test goes through the proxy the connector would use, and says so (never the proxy password)
        Map<String, Object> proxy = ConnectorProxy.summary(takesProxy(d.plugin()), read, v -> v);
        out.put("proxy", proxy);
        if (proxy != null && Boolean.TRUE.equals(proxy.get("viaProxy"))) {
            out.put("via", "through the " + proxy.get("sourceLabel") + " proxy " + String.valueOf(proxy.get("url")).replaceFirst("^http://", ""));
        }
        List<Map<String, Object>> ks = new ArrayList<>();
        for (ConnectionProbe.KindRows k : r.kinds()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("kind", k.kind());
            m.put("exact", k.exact());
            m.put("note", k.note());
            m.put("dates", k.dates().stream().map(x -> {
                Map<String, Object> y = new LinkedHashMap<>();
                y.put("date", x.date() == null ? null : x.date().toString());
                y.put("rows", x.rows());
                return y;
            }).toList());
            ks.add(m);
        }
        out.put("kinds", ks);
        out.put("warnings", ps.stream().filter(p -> "warning".equals(p.level())).map(p -> p.field() + ": " + p.message()).toList());
        return out;
    }

    /**
     * Real records of one kind from a draft's source (the preview of the connector designer): a throwaway instance on the text's settings reads the
     * first {@code limit} records and is closed; nothing running changes. Secrets are resolved here and never returned.
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> preview(String name, String text, String kind, String date, int limit) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("connector", name);
        out.put("kind", kind);
        ConnectorFiles.Definition d;
        try {
            d = files.parse(name, text);
        } catch (ConnectorFiles.InvalidFile e) {
            out.put("ok", false);
            out.put("error", "the connector is not valid: " + e.getMessage());
            out.put("rows", List.of());
            return out;
        }
        String errs = errors(validate(d, false));
        Map<String, String> read = new LinkedHashMap<>();
        String problem = errs.isEmpty() ? null : "the connector is not valid: " + errs;
        if (problem == null) {
            try {
                Map<String, String> resolved = new LinkedHashMap<>();
                for (Map.Entry<String, String> e : d.settings().entrySet()) {
                    resolved.put(e.getKey(), env.resolveRequiredPlaceholders(e.getValue()));
                }
                read.putAll(ConnectorSecrets.resolve(com.ash.drishtiplatform.framework.common.NamedResources.connector(name, d.plugin(), resolved)));
            } catch (IllegalArgumentException | IllegalStateException x) {
                problem = x.getMessage();
            }
        }
        if (problem != null) {
            out.put("ok", false);
            out.put("error", problem);
            out.put("rows", List.of());
            return out;
        }
        java.time.LocalDate day = date == null || date.isBlank() ? null : java.time.LocalDate.parse(date);
        ConnectionProbe.Sample s = probe.sample(d.plugin(), kind, read, day, Math.max(1, Math.min(limit, 200)), probeTimeoutMs);
        out.put("ok", s.ok());
        out.put("ms", s.ms());
        out.put("error", s.error());
        com.fasterxml.jackson.databind.ObjectMapper om = new com.fasterxml.jackson.databind.ObjectMapper();
        List<Object> rows = new ArrayList<>();
        for (String j : s.documents()) {
            try {
                rows.add(om.readValue(j, Object.class));
            } catch (java.io.IOException e) {
                rows.add(Map.of("value", j));
            }
        }
        out.put("rows", rows);
        return out;
    }

    private static Map<String, Object> failure(String name, String message, String plugin) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("connector", name);
        out.put("plugin", plugin);
        out.put("ok", false);
        out.put("health", "DOWN");
        out.put("ms", 0);
        out.put("error", message);
        out.put("hint", null);
        out.put("kinds", List.of());
        out.put("warnings", List.of());
        return out;
    }

    /** A plain-words reading of the errors people meet with TLS and connections. */
    static String hint(String error) {
        String e = error.toLowerCase(java.util.Locale.ROOT);
        if (e.contains("refused the credentials") && e.contains("proxy") || e.contains("407")) {
            return "The proxy refused the login (HTTP 407). Check proxy.username and the environment variable or file behind proxy.password; "
                    + "if the proxy needs no login, remove them.";
        }
        if (e.contains("cannot connect to the proxy") || e.contains("unable to tunnel through proxy") || e.contains("refused to open a tunnel")) {
            return "The proxy could not be used. Check proxy.url (http://host:port), that the proxy is running and reachable from this server, "
                    + "and that it allows CONNECT to the target's port (usually 443).";
        }
        if (e.contains("pkix path building failed") || e.contains("unable to find valid certification path") || e.contains("unknown ca")
                || e.contains("certificate_unknown") || e.contains("self-signed") || e.contains("self signed")) {
            return "The server's certificate is not trusted. Put the certificate authority that signed it in tls.ca-file (a PEM file) "
                    + "or tls.truststore (a PKCS12 or JKS store with tls.truststore-password).";
        }
        if (e.contains("no subject alternative names") || e.contains("hostname") && e.contains("verif") || e.contains("certificate doesn't match")) {
            return "The certificate does not name the host you connect to. Connect using a name the certificate carries, or have a certificate issued for this name.";
        }
        if (e.contains("certificate expired") || e.contains("notafter") || e.contains("certificateexpired")) {
            return "The server's certificate has expired; it needs renewing on the server.";
        }
        if (e.contains("keystore was tampered") || e.contains("password was incorrect") || e.contains("wrong password")) {
            return "The truststore or keystore could not be opened with that password. Check the environment variable or file the password reference points to.";
        }
        if (e.contains("handshake") || e.contains("ssl") || e.contains("tls")) {
            return "The TLS handshake failed. Check that the port speaks TLS, that the protocol versions match, and that tls.* points at the right stores.";
        }
        if (e.contains("connection refused")) {
            return "Nothing is listening at that address and port, or a firewall refuses the connection.";
        }
        if (e.contains("unknownhost") || e.contains("unknown host") || e.contains("nodename nor servname")) {
            return "The host name does not resolve from this server.";
        }
        if (e.contains("timed out") || e.contains("timeout") || e.contains("no answer within")) {
            return "No answer in time. The host may be unreachable from this server, or the service is slow to start.";
        }
        if (e.contains("authentication") || e.contains("password authentication failed") || e.contains("access denied") || e.contains("not authorized")) {
            return "The service refused the credentials. Check the user and what the password reference resolves to.";
        }
        return null;
    }

    // -- health ----------------------------------------------------------------------------------------------------

    /** For the Health page: counts and what needs attention. */
    public Map<String, Object> healthSummary() {
        Map<String, Object> m = new LinkedHashMap<>();
        List<Map<String, Object>> rows = list();
        long failed = rows.stream().filter(r -> "FAILED".equals(r.get("state"))).count();
        List<String> badFiles = new ArrayList<>(new TreeSet<>(fileProblems.keySet()));
        m.put("count", rows.size());
        m.put("failed", failed);
        m.put("badFiles", badFiles);
        m.put("fileDrift", fileDrift == null ? List.of() : fileDrift.differing());   // connectors whose file differs on another node (Admin -> Health)
        Map<String, String> changed = new java.util.TreeMap<>();
        for (Map<String, Object> r : rows) {
            if (r.get("supersededFile") != null) {
                changed.put(String.valueOf(r.get("name")), String.valueOf(r.get("supersededFile")));
            }
        }
        m.put("supersededFiles", changed);
        if (!storeLeftovers.isEmpty()) {
            m.put("contentStoreEdits", storeLeftovers.stream().map(n -> n + ": an edit of an earlier release in the content store is not applied: "
                    + "save it in Admin -> Connectors").toList());
        }
        m.put("problems", new LinkedHashMap<>(new java.util.TreeMap<>(fileProblems)));
        m.put("watch", watchState());
        m.put("directory", files.dir().toString());
        return m;
    }

    public Map<String, String> fileProblems() {
        return Map.copyOf(fileProblems);
    }
}
