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
package com.ash.drishtiplatform.framework.server.enginehost;

import com.ash.drishtiplatform.framework.common.support.PythonSetting;
import com.ash.drishtiplatform.api.pluginkit.Roots;
import com.ash.drishtiplatform.framework.engine.source.SourceRouter;
import com.ash.drishtiplatform.framework.enginehost.EngineHost;
import com.ash.drishtiplatform.framework.enginehost.EngineHostSettings;
import com.ash.drishtiplatform.framework.enginehost.HostedEngine;
import com.ash.drishtiplatform.framework.enginehost.KindContracts;
import com.ash.drishtiplatform.framework.enginehost.LakeOutputStore;
import com.ash.drishtiplatform.framework.enginehost.Outputs;
import com.ash.drishtiplatform.framework.enginehost.PackUses;
import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.module.runtime.Dmod;
import com.ash.drishtiplatform.framework.module.runtime.DmodManifest;
import com.ash.drishtiplatform.framework.module.runtime.HostLibraries;
import com.ash.drishtiplatform.framework.module.runtime.ModuleFolder;
import com.ash.drishtiplatform.framework.module.runtime.ModuleRefusedException;
import com.ash.drishtiplatform.framework.module.runtime.PythonPart;
import com.ash.drishtiplatform.framework.packs.LaunchRoots;
import com.ash.drishtiplatform.framework.packs.Pack;
import com.ash.drishtiplatform.framework.packs.PackRegistry;
import com.ash.drishtiplatform.framework.server.engines.EngineCatalogue;
import com.ash.drishtiplatform.framework.server.engines.EngineRegistry;
import com.ash.drishtiplatform.api.engine.Health;
import com.ash.drishtiplatform.api.engine.LifecycleState;
import com.ash.drishtiplatform.api.engine.host.HealthBoard;
import com.ash.drishtiplatform.api.engine.host.process.Supervisor;
import io.micrometer.core.instrument.FunctionCounter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tags;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.ToDoubleFunction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.scheduling.support.CronExpression;

/**
 * Drishti hosts engines (docs/architecture/ENGINES_IN_DRISHTI.md): the {@link EngineHost} built over the server's router, access rules,
 * EL compiler, packs and audit log; started when the server is ready (the connectors are up, so binding by contract sees the kinds served);
 * each engine with an engine file attached to the one engine registry, so Admin -> Engines, the switch, the API gate and the cluster's view
 * treat it as they treat every engine; the {@code engineHost} health entry; the {@code drishti_lifecycle_*} series of each engine
 * (docs/architecture/LIFECYCLE.md section 7: {@code type=engine}).
 */
@Configuration
public class EngineHostConfiguration {

    private static final Logger LOG = LoggerFactory.getLogger(EngineHostConfiguration.class);

    /** The host rules that turn a caller into a visibility ({@code access.visibility}): the server's row rules and masks. */
    public static final Set<String> VISIBILITY_RULES = Set.of("row-rules");

    /**
     * The one worker supervisor of the node (design D7): it starts every engine's worker processes and runs the kernel's one-shot jobs
     * (a feed run, a library check) under {@code <data>/engines/workers}, with the one interpreter {@link PythonSetting} resolves
     * ({@code DRISHTI_PYTHON}, then {@code drishti.python}; none: Python workers are refused in words, the host starts all the same). The
     * host sweeps what a dead run left when it starts; the bean's close ends every worker (it is destroyed after the host that uses it).
     */
    @Bean(destroyMethod = "close")
    public Supervisor workerSupervisor(ConfigurableEnvironment env) {
        return supervisor(env, System::getenv);
    }

    /**
     * The node's one cap on Python worker processes ({@code drishti.python-workers-max}; 0: none): the compute pools, every hosted engine and
     * the pivot functions each reserve their sets' {@code max} from it, and a set that does not fit is cut down or refused in words.
     */
    @Bean
    public com.ash.drishtiplatform.framework.common.support.WorkerCap workerCap(ConfigurableEnvironment env) {
        return new com.ash.drishtiplatform.framework.common.support.WorkerCap(env.getProperty("drishti.python-workers-max", Integer.class, 64));
    }

    /**
     * The guard of the disk an image build's scratch rows grow on (engine API 0.1.10): the build needs about half of what it has written
     * again (the image beside its rows) and 64 MB, and the disk must keep Drishti's own guard ({@code drishti.disk.min-free-percent} and
     * {@code min-free-gb}) after it; refused with {@code ENG-5003} in words otherwise. Without the disk budget: the folder's free space.
     */
    static com.ash.drishtiplatform.api.engine.host.KeptImages.Room keptRoom(ObjectProvider<com.ash.drishtiplatform.framework.server.disk.DiskBudget> disk) {
        return (dir, written) -> {
            com.ash.drishtiplatform.framework.server.disk.DiskBudget budget = disk.getIfAvailable();
            if (budget == null) {
                com.ash.drishtiplatform.api.engine.host.KeptImages.Room.FREE_SPACE.check(dir, written);
                return;
            }
            long need = written / 2 + (64L << 20);
            if (!budget.fits(dir, need)) {
                throw new com.ash.drishtiplatform.api.engine.EngineException("ENG-5003", com.ash.drishtiplatform.api.engine.EngineException.Kind.LIMIT,
                        String.format(java.util.Locale.ROOT, "the kept images' disk cannot hold this build: about %.2f GB more is needed in %s and the disk's guard of %.2f GB "
                                + "(drishti.disk.min-free-percent and drishti.disk.min-free-gb) would be passed. Free space on that disk, or purge dates in Admin > Caches, and ask again",
                                need / (double) (1L << 30), dir, budget.guardBytes(dir) / (double) (1L << 30)), java.util.Map.of("dir", String.valueOf(dir)), null);
            }
        };
    }

    /** The nearest existing folder at or above {@code p} (the kept folder is made when an engine first builds): the disk to measure. */
    private static Path nearest(Path p) {
        Path at = p;
        while (at != null && !java.nio.file.Files.exists(at)) {
            at = at.getParent();
        }
        return at == null ? p : at;
    }

    static Supervisor supervisor(ConfigurableEnvironment env, java.util.function.UnaryOperator<String> getenv) {
        Path data = Path.of(env.getProperty("drishti.data.dir", Roots.data()));
        String python = PythonSetting.interpreter(env::getProperty, getenv);
        String refusal = PythonSetting.refusal(python);
        if (refusal != null) {
            LOG.warn("workers: {}; Python workers are off until it is fixed", refusal);
        }
        return new Supervisor(data.resolve("engines").resolve("workers"), Supervisor.Os.current(), python);
    }

    /**
     * What the modules that are on ship, as their manifests name it: engine JARs ({@code engines.jars}) and Python engines ({@code engines.python}). A
     * package's files are held against its own hash list; a source folder has none, so its Python runs only under the development switch,
     * as its Java does. {@code probe} asks this node's Python for its version and the libraries a module names.
     */
    static java.util.List<com.ash.drishtiplatform.framework.enginehost.ShippedEngines> moduleEngines(ConfigurableEnvironment env, boolean cluster,
            java.util.function.Function<java.util.Collection<String>, HostLibraries.Probe> probe) {
        java.util.List<com.ash.drishtiplatform.framework.enginehost.ShippedEngines> out = new java.util.ArrayList<>();
        for (Path dir : com.ash.drishtiplatform.framework.packs.PackPaths.moduleDirs(env, "engines")) {
            Path home = dir.getParent();
            try {
                DmodManifest m = ModuleFolder.manifest(home);
                if (!m.engineJars().isEmpty() || !m.pythonEngines().isEmpty()) {
                    out.add(new com.ash.drishtiplatform.framework.enginehost.ShippedEngines(m.id(), dir, !m.engineJars().isEmpty(),
                            m.pythonEngines().isEmpty() ? null : python(m, home, env, cluster, probe)));
                }
            } catch (ModuleRefusedException e) {
                LOG.warn("engines: the engines of {} are not read: {}", home, e.getMessage());
            }
        }
        return out;
    }

    /** A module's Python engines; what already blocks them here is said in words: the hash list, the node's Python. */
    private static com.ash.drishtiplatform.api.engine.host.PythonEngines.Source python(DmodManifest m, Path home, ConfigurableEnvironment env, boolean cluster,
            java.util.function.Function<java.util.Collection<String>, HostLibraries.Probe> probe) {
        java.util.List<String> problems = new java.util.ArrayList<>();
        Map<String, String> hashes = null;
        if (java.nio.file.Files.exists(home.resolve(Dmod.HASHES))) {
            hashes = Dmod.readHashes(home, m.label());
        } else {
            String refused = LaunchRoots.devAsked(env) ? LaunchRoots.devRefusal(env, cluster) : "the development switch (drishti.modules.dev) is off";
            if (refused != null) {
                problems.add(m.label() + ": " + home + " is a source folder with no hash list and " + refused
                        + ": its Python engines run from its package (drishti.py module pack)");
            }
        }
        PythonPart part = m.python().orElseThrow();
        String words = HostLibraries.refusal(m.label(), m.id(), part, probe.apply(part.hostRequires().keySet()));
        if (words != null) {
            problems.add(words);
        }
        return PythonModuleEngines.source(m, home, hashes, problems.stream().map(w -> new com.ash.drishtiplatform.api.engine.host.Problem("ENG-1007", w)).toList());
    }

    /**
     * Whether the registry lists {@code id} as an engine of the server's or a module's own code. The engines this host runs are listed there too,
     * once started ({@link #startEngines}): those are the host's, and their files are read again at each change of the module set.
     */
    private static boolean builtIn(EngineRegistry registry, String id) {
        return registry != null && registry.known(id) && !(registry.engine(id) instanceof HostedComputeEngine);
    }

    /** Admin -> Engines shows each hosted engine's card ({@link EngineHostController#card}). */
    @Bean
    public com.ash.drishtiplatform.framework.server.engines.HostedCard hostedCard(EngineHost engineHost) {
        return id -> engineHost.engine(id).filter(x -> x.descriptor() != null).map(x -> EngineHostController.card(engineHost, x));
    }

    /** A finding's business date (ISO), or null: one with no date is about no day and is not kept. */
    static java.time.LocalDate findingDate(String date) {
        try {
            return date == null || date.isBlank() ? null : java.time.LocalDate.parse(date.strip().substring(0, Math.min(10, date.strip().length())));
        } catch (java.time.format.DateTimeParseException e) {
            return null;
        }
    }

    @Bean(destroyMethod = "close")
    public EngineHost engineHost(ConfigurableEnvironment env, Supervisor workerSupervisor, SourceRouter router, PackRegistry packs, EngineCatalogue catalogue,
            ObjectProvider<AuditLog> audit, ObjectProvider<EngineRegistry> registry,
            ObjectProvider<com.ash.drishtiplatform.framework.server.caches.MemoryBudget> memory, com.ash.drishtiplatform.framework.common.support.WorkerCap workerCap,
            ObjectProvider<com.ash.drishtiplatform.framework.server.disk.DiskBudget> disk, ObjectProvider<com.ash.drishtiplatform.framework.server.net.NetService> net,
            ObjectProvider<com.ash.drishtiplatform.api.kernel.quality.Quality> quality) {
        Path home = Roots.home();
        Path config = Path.of(env.getProperty(Roots.SITE, Roots.site()));     // the site folder: the engines' files and the licence (never the release)
        Path data = Path.of(env.getProperty("drishti.data.dir", Roots.data()));
        EngineHostSettings settings = EngineHostSettings.of(env::getProperty, home, config, data);
        Map<String, Map<String, Object>> manifests = new TreeMap<>();
        for (Pack p : packs.packs()) {
            manifests.put(p.name(), p.manifest());
        }
        AuditLog log = audit.getIfAvailable();
        HostedEngine.Auditor auditor = log == null ? null : log::record;
        Outputs outputs = new Outputs(new LakeOutputStore(env::resolveRequiredPlaceholders, env.getRequiredProperty("drishti.engine-lib.store-format")));
        EngineHost.Ports ports = new EngineHost.Ports(new RouterKindData(router, Duration.ofSeconds(env.getProperty("drishti.engine-lib.read-seconds",
                Long.class, 60L)), vectorReads(env.getProperty("drishti.engine-lib.read-decoders", Integer.class, 0)), RouterKindData.contractsOf(packs)), KindContracts.of(manifests), PackUses.of(manifests), new ElWhere(), outputs, auditor, VISIBILITY_RULES,
                env::resolvePlaceholders, id -> catalogue.get(id).isPresent() || builtIn(registry.getIfAvailable(), id),
                EngineHostConfiguration::nextCron,
                (id, file) -> env.getProperty("drishti.engines." + id + ".enabled", Boolean.class, file),   // the ledger above the file: the one precedence
                workerSupervisor);
        EngineHost host = new EngineHost(settings, EngineHost.class.getClassLoader(), ports);
        host.keptLimitBytes(settings.keptMaxBytes() > 0 ? settings.keptMaxBytes()
                : com.ash.drishtiplatform.framework.server.disk.DiskBudget.shareOfDisk(nearest(settings.keptRoot()), 0.5));   // 0: half the disk holding the kept images
        host.moduleEngines(() -> moduleEngines(env, net.getIfAvailable() != null && net.getIfAvailable().running(), names -> HostLibraries.probe(
                PythonSetting.interpreter(env::getProperty, System::getenv), names, new com.ash.drishtiplatform.framework.server.modules.host.HostPythonProbe(
                        () -> workerSupervisor, data.resolve("engines").resolve("probe"), Duration.ofSeconds(30)))),
                PythonModuleEngines.MAKER);
        host.engineFiles(() -> {                                     // the one resolution: each engine's module default, then the site's, key over key
            Map<String, List<Path>> layers = new TreeMap<>();
            for (var l : com.ash.drishtiplatform.framework.packs.PackPaths.scan(env, "engines")) {
                if (l.name().endsWith(".yaml")) {
                    layers.computeIfAbsent(l.name().replaceFirst("\\.yaml$", ""), k -> new java.util.ArrayList<>()).add(l.path());
                }
            }
            Map<String, String> out = new TreeMap<>();
            layers.forEach((id, files) -> {
                try {
                    out.put(id, com.ash.drishtiplatform.framework.common.resolution.ModuleResources.merged(files));
                } catch (java.io.IOException e) {
                    throw new java.io.UncheckedIOException(e);
                }
            });
            return out;
        });
        host.keptRoom(keptRoom(disk));
        host.hostNotes(EngineHostConfiguration::linearAlgebraNotes);
        host.findings(found -> quality.ifAvailable(q -> found.forEach(f -> {   // an engine's intake findings kept by data quality (DATA_QUALITY.md)
            java.time.LocalDate day = findingDate(f.date());
            if (day != null) {
                q.report(new com.ash.drishtiplatform.api.kernel.quality.Finding(f.kind(), day, f.rule(), f.onFail(), f.checked(), f.failing(), f.words(), f.sampleKeys()));
            }
        })));
        host.workerCap(workerCap);
        host.requestAllocMb(env.getProperty("drishti.engine-lib.request-alloc-mb", Long.class, 0L));
        long tableFilesMb = env.getProperty("drishti.engine-lib.table-files-mb", Long.class, 256L);
        if (tableFilesMb > 0) {                                         // table files (API 0.1.3): Arrow buffers under the one root, reserved on a direct budget
            host.tableFiles(com.ash.drishtiplatform.framework.compute.arrow.ArrowMemory::child, tableFilesMb << 20);
            memory.ifAvailable(m -> m.offHeap(new com.ash.drishtiplatform.framework.server.caches.MemoryBudget.OffHeap("engines.tablefiles", host::tableFilesBytes,
                    host::tableFilesMaximum)));
        }
        memory.ifAvailable(m -> enginesPool(host, m));
        memory.ifAvailable(m -> m.offHeap(new com.ash.drishtiplatform.framework.server.caches.MemoryBudget.OffHeap("engines.answers.mapped", host::answersMappedBytes,
                host::answersMappedMaximum)));                          // the spilled answers: mapped, never heap
        return host;
    }

    /**
     * The engines pool (design S2): the memory budget resolves it (heap x (squeeze-at - cache share - in-flight share)) and the host's
     * slices are floors in it; the budget's ledger lists the slices, and its squeeze asks the engines for what they borrowed.
     */
    static void enginesPool(EngineHost host, com.ash.drishtiplatform.framework.server.caches.MemoryBudget m) {
        host.memory(m.heapMaxBytes(), m.enginesPoolBytes());
        host.onCulprit(() -> m.governor().culprit(m.engines(), System.currentTimeMillis()));
        m.engines(new com.ash.drishtiplatform.framework.server.caches.MemoryBudget.Engines() {
            @Override
            public long usedBytes() {
                return host.pool().used();
            }

            @Override
            public List<Map<String, Object>> slices() {
                List<Map<String, Object>> out = new ArrayList<>();
                for (HostedEngine h : host.engines()) {
                    Map<String, Object> v = h.budgetView();
                    if (!v.isEmpty() && (h.lifecycle() == com.ash.drishtiplatform.api.engine.LifecycleState.RUNNING || h.lifecycle() == com.ash.drishtiplatform.api.engine.LifecycleState.SUSPENDED)) {
                        Map<String, Object> r = new LinkedHashMap<>();
                        r.put("id", h.id());
                        r.putAll(v);
                        out.add(r);
                    }
                }
                return out;
            }

            @Override
            public long yieldWarm(long bytes) {
                return host.yieldWarm(bytes);
            }

            @Override
            public long yieldIdle(long bytes) {
                return host.yieldIdle(bytes);
            }

            @Override
            public void refuseOpens(java.time.Duration howLong) {
                host.refuseOpens(howLong);
            }

            @Override
            public String cancelHeaviest() {
                return host.cancelHeaviest();
            }
        });
    }

    /** The linear-algebra binding as a health reason line when {@code auto} fell back to Java (the engines stay serving: DEGRADED never down). */
    static List<String> linearAlgebraNotes() {
        com.ash.drishtiplatform.framework.compute.linalg.Blas.Status b = com.ash.drishtiplatform.framework.compute.linalg.Blas.status();
        return b.degraded() ? List.of("linear algebra: Java path serves, OpenBLAS not bound" + (b.reason() == null || b.reason().isBlank() ? "" : " (" + b.reason() + ")"))
                : List.of();
    }

    /** Decoded rows a vector read may hold waiting, per decoder (MB). */
    static final long READ_BUFFER_MB_PER_DECODER = 32;

    /**
     * How an engine's vector read decodes ({@code drishti.engine-lib.read-decoders}): that many files of a date at once, 0 the machine's
     * cores at most 8, 1 one file after the other; {@link #READ_BUFFER_MB_PER_DECODER} MB of decoded rows waiting per decoder.
     */
    static com.ash.drishtiplatform.framework.common.support.VectorReads.Options vectorReads(int decoders) {
        int n = decoders > 0 ? decoders : Math.max(1, Math.min(8, Runtime.getRuntime().availableProcessors()));
        return new com.ash.drishtiplatform.framework.common.support.VectorReads.Options(n, n * READ_BUFFER_MB_PER_DECODER << 20);
    }

    static Instant nextCron(String cron, String zone, Instant now) {
        ZonedDateTime next = CronExpression.parse(cron).next(ZonedDateTime.ofInstant(now, ZoneId.of(zone)));
        return next == null ? null : next.toInstant();
    }

    /**
     * When the server is ready: the lib folder read, the engines started, each engine with an engine file attached to the registry (its
     * switch read from the file, as a site's engine file is), and its metrics registered.
     */
    @EventListener(ApplicationReadyEvent.class)
    @org.springframework.core.annotation.Order(org.springframework.core.Ordered.LOWEST_PRECEDENCE - 1)   // before ModuleEnginesCheck, which reads what it started
    public void startEngines(ApplicationReadyEvent event) {
        var ctx = event.getApplicationContext();
        EngineHost host = ctx.getBean(EngineHost.class);
        ConfigurableEnvironment env = ctx.getBean(ConfigurableEnvironment.class);
        try {
            host.start();
        } catch (java.io.IOException | RuntimeException e) {
            LOG.warn("engines: the engine lib folder {} could not be read: {}; no hosted engine runs", host.settings().libPathsText(), e.toString());
            return;
        }
        list(host, ctx.getBean(EngineRegistry.class), env, ctx.getBean(PackRegistry.class));
        ctx.getBeanProvider(MeterRegistry.class).ifAvailable(m -> host.engines().forEach(h -> metrics(m, host, h)));
    }

    /**
     * An engine whose file came with an added module joins the engine switches at once, as the engines of the start do. It always runs after the
     * host hosted the engine: the host's own listener is registered when the bean moduleSnapshotRegistry is made, the followers only once every
     * singleton exists, and listeners run in the order they were registered.
     */
    @Bean
    public com.ash.drishtiplatform.framework.server.modules.ModuleSetFollower hostedEngineSwitches(EngineHost host, ObjectProvider<EngineRegistry> registry,
            ConfigurableEnvironment env, ObjectProvider<PackRegistry> packs) {
        return new com.ash.drishtiplatform.framework.server.modules.ModuleSetFollower() {
            @Override
            public String name() {
                return "engine-switches";
            }

            @Override
            public void modulesChanged() {
                registry.ifAvailable(r -> packs.ifAvailable(p -> list(host, r, env, p)));
            }
        };
    }

    /** Lists the host's configured engines with the engine switches; those listed already stay as they are. */
    private static void list(EngineHost host, EngineRegistry registry, ConfigurableEnvironment env, PackRegistry packs) {
        PackUses uses = PackUses.of(manifests(packs));
        for (HostedEngine h : host.engines()) {
            if (h.file() == null && h.problems().isEmpty() || h.descriptor() == null || registry.engine(h.id()) instanceof HostedComputeEngine) {
                continue;                                    // not configured, or not installed: listed by the host's own view; or listed already
            }
            Path file = host.settings().enginesDir().resolve(h.id() + ".yaml");
            env.getPropertySources().addLast(new MapPropertySource("Config resource 'file [" + file + "]' via the engine host",
                    Map.<String, Object>of("drishti.engines." + h.id() + ".enabled", h.enabled())));
            try {
                registry.attach(new HostedComputeEngine(host, h), entry(h, uses));
            } catch (RuntimeException e) {
                LOG.warn("engines: {} could not be listed with the engine switches: {}", h.id(), e.getMessage());
            }
        }
    }

    private static Map<String, Map<String, Object>> manifests(PackRegistry packs) {
        Map<String, Map<String, Object>> out = new TreeMap<>();
        packs.packs().forEach(p -> out.put(p.name(), p.manifest()));
        return out;
    }

    /** The switch page's entry of a hosted engine: drawn from its descriptor; what turning it off hides is what the packs name of it. */
    static EngineCatalogue.Entry entry(HostedEngine h, PackUses uses) {
        Map<String, List<String>> lists = new LinkedHashMap<>();
        lists.put("api", List.of("/api/v1/engines/" + h.id()));
        List<String> words = new ArrayList<>();
        List<String> kinds = new ArrayList<>();
        uses.of(h.id()).forEach(u -> u.as().values().forEach(a -> {
            if (a.get("mnemonic") != null) {
                words.add(a.get("mnemonic"));
            }
            if (a.get("kind") != null) {
                kinds.add(a.get("kind"));
            }
        }));
        if (!words.isEmpty()) {
            lists.put("words", words);
        }
        if (!kinds.isEmpty()) {
            lists.put("kinds", kinds);
        }
        String title = h.descriptor().title() + " " + h.descriptor().version();
        return new EngineCatalogue.Entry(h.id(), title, h.descriptor().about() == null ? "" : h.descriptor().about(), h.id() + ".yaml",
                "drishti.engines." + h.id() + ".enabled", "", List.of(), h.enabled(), true, true, lists);
    }

    /**
     * One engine's series, tagged {@code type=engine,name=<id>}: state, health, counters and latencies, read from the last poll. The
     * registry holds the measured host and engine weakly (Micrometer's contract); the functions capture the engine's id only, never the
     * engine or the host, so a registry that outlives its context (logback's and Spring Boot's process-wide holders keep it) does not
     * keep the context.
     */
    static void metrics(MeterRegistry m, EngineHost host, HostedEngine h) {
        String id = h.id();
        Tags tags = Tags.of("type", "engine", "name", id);
        Gauge.builder("drishti_lifecycle_state", h, x -> state(x.lifecycle())).tags(tags).register(m);
        Gauge.builder("drishti_lifecycle_health", host, x -> health(x, id)).tags(tags).register(m);
        counter(m, "drishti_lifecycle_requests", host, id, tags, e -> e.stats().sinceStart().asked());
        counter(m, "drishti_lifecycle_errors", host, id, tags, e -> e.stats().sinceStart().failed());
        counter(m, "drishti_lifecycle_refusals", host, id, tags, e -> e.stats().sinceStart().refused());
        counter(m, "drishti_lifecycle_rows_written", host, id, tags, e -> e.stats().sinceStart().rowsOut());
        counter(m, "drishti_lifecycle_cache_hits", host, id, tags, e -> e.stats().sinceStart().cacheHits());
        FunctionCounter.builder("drishti_lifecycle_rows_read", h, HostedEngine::rowsDelivered).tags(tags).register(m);
        FunctionCounter.builder("drishti_lifecycle_host_refusals", h, HostedEngine::refusedByHost).tags(tags).register(m);
        Gauge.builder("drishti_lifecycle_latency_p50", host, x -> nanos(x, id, 50)).tags(tags).baseUnit("milliseconds").register(m);
        Gauge.builder("drishti_lifecycle_latency_p95", host, x -> nanos(x, id, 95)).tags(tags).baseUnit("milliseconds").register(m);
        Gauge.builder("drishti_lifecycle_latency_p99", host, x -> nanos(x, id, 99)).tags(tags).baseUnit("milliseconds").register(m);
        Gauge.builder("drishti_lifecycle_in_flight", host, x -> last(x, id).map(e -> (double) e.stats().sinceStart().inFlight()).orElse(0d))
                .tags(tags).register(m);
    }

    private static void counter(MeterRegistry m, String name, EngineHost host, String id, Tags tags, ToDoubleFunction<HealthBoard.Entry> f) {
        FunctionCounter.builder(name, host, x -> last(x, id).map(f::applyAsDouble).orElse(0d)).tags(tags).register(m);
    }

    private static java.util.Optional<HealthBoard.Entry> last(EngineHost host, String id) {
        return host.report().engines().stream().filter(e -> e.engineId().equals(id)).findFirst();
    }

    private static double nanos(EngineHost host, String id, int p) {
        return last(host, id).map(e -> {
            var c = e.stats().sinceStart();
            long n = p == 50 ? c.p50Nanos() : p == 95 ? c.p95Nanos() : c.p99Nanos();
            return n / 1e6;
        }).orElse(0d);
    }

    /** LIFECYCLE.md section 7: 0 new, 1 initialized, 2 running, 3 suspended, 4 failed, 5 shut down. */
    static double state(LifecycleState s) {
        return switch (s) {
            case NEW -> 0;
            case INITIALISED -> 1;
            case RUNNING -> 2;
            case SUSPENDED -> 3;
            case FAILED -> 4;
            case SHUTDOWN -> 5;
        };
    }

    /** LIFECYCLE.md section 7: 0 up, 1 degraded, 2 suspended, 3 down ({@link Health.State#severity}: the same numbers, by name). */
    static double health(EngineHost host, String id) {
        return last(host, id).map(e -> e.health().state()).orElse(Health.State.DOWN).severity();
    }

    /**
     * {@code /actuator/health}'s {@code engineHost}: every hosted engine's state and health with its words, the JARs, the packs' uses that do
     * not hold, misplaced JARs. Always UP: an engine that is off, blocked or suspended is a site's choice or a fact to fix, never the server's
     * fault (the optional-externals rule).
     */
    @Bean
    public HealthIndicator engineHostHealthIndicator(EngineHost host, ConfigurableEnvironment env, Supervisor workerSupervisor) {
        return () -> {
            Map<String, Object> d = new LinkedHashMap<>();
            d.put("platform", host.platform());
            for (HostedEngine h : host.engines()) {
                Health hh = last(host, h.id()).map(HealthBoard.Entry::health).orElse(Health.of(h.lifecycle(), java.time.Instant.now()));   // the board's last poll: no engine is called
                d.put(h.id(), h.state() + (h.words().isBlank() ? "" : ": " + h.words()) + " | " + hh.state() + (hh.reasons().isEmpty() ? "" : " " + hh.reasons()));
            }
            d.put("workers", workersRow(workerSupervisor));
            if (!host.packNotes().isEmpty()) {
                d.put("packs", host.packNotes());
            }
            Path shared = Path.of(env.getProperty("drishti.lib.path", Roots.home(com.ash.drishtiplatform.framework.common.SharedLib.DEFAULT)));
            List<String> misplaced = EngineHost.misplaced(shared.isAbsolute() ? shared : Roots.home().resolve(shared), host.settings().libPaths().get(0));
            if (!misplaced.isEmpty()) {
                d.put("misplaced", misplaced);
            }
            return org.springframework.boot.actuate.health.Health.up().withDetails(d).build();
        };
    }

    /** The kernel's {@code workers} row: what the supervisor offers, the RAM its workers may hold and the engines that have workers. */
    static Map<String, Object> workersRow(Supervisor workers) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("offers", new java.util.TreeSet<>(workers.offers()));
        m.put("python", workers.python() == null ? "none configured" : workers.python());
        m.put("ramBytes", workers.ramBytes());
        m.put("engines", workers.engines());
        return m;
    }
}
