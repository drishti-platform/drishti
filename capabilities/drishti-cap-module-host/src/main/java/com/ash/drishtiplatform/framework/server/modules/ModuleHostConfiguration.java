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

import com.ash.drishtiplatform.framework.module.runtime.KernelFacts;
import com.ash.drishtiplatform.api.kernel.health.HealthFigures;
import com.ash.drishtiplatform.framework.server.modules.host.ApiMounts;
import com.ash.drishtiplatform.framework.server.modules.host.ModuleSpi;
import com.ash.drishtiplatform.framework.server.placement.PlacementService;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.web.servlet.HandlerExceptionResolver;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerAdapter;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/** The module host's beans: this node's module runtime and the Health figure. */
@Configuration(proxyBeanMethods = false)
public class ModuleHostConfiguration {

    static {
        // a library object made while a module's code ran keeps that thread's context class loader: the Hadoop configuration of a
        // Parquet codec (cached for the process) is given the kernel's back when the module leaves, so its loader can go
        com.ash.drishtiplatform.framework.common.ModuleLoaders.onLeave(ModuleHostConfiguration::releaseLibraryLoaders);
        // the JDK's one delay thread of CompletableFuture starts when first asked and keeps the access context of the code that asked:
        // started here, by the kernel, before any module's code runs, so it never holds a module's protection domain (and loader)
        new java.util.concurrent.CompletableFuture<Void>().completeOnTimeout(null, 1, java.util.concurrent.TimeUnit.MILLISECONDS);
    }

    static void releaseLibraryLoaders(ClassLoader leaving) {
        try {
            java.lang.reflect.Field f = Class.forName("org.apache.parquet.hadoop.CodecFactory").getDeclaredField("CODEC_BY_NAME");
            f.setAccessible(true);
            for (Object codec : List.copyOf(((java.util.Map<?, ?>) f.get(null)).values())) {
                java.lang.reflect.Method getConf = codec.getClass().getMethod("getConf");
                Object conf = getConf.invoke(codec);
                if (conf != null && conf.getClass().getMethod("getClassLoader").invoke(conf) == leaving) {
                    conf.getClass().getMethod("setClassLoader", ClassLoader.class).invoke(conf, ModuleHostConfiguration.class.getClassLoader());
                }
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            LoggerFactory.getLogger(ModuleHostConfiguration.class).debug("the Parquet codecs' configurations were not released: {}", e.toString());
        }
    }

    @Bean(destroyMethod = "close")
    public ModuleNode moduleNode(PlacementService placement, ApplicationContext ctx, Environment env,
            ObjectProvider<com.ash.drishtiplatform.framework.server.net.NetService> net, ObjectProvider<ModuleTraffic> traffic) {
        ApiMounts mounts = new ApiMounts(() -> ctx.getBean("requestMappingHandlerMapping", RequestMappingHandlerMapping.class), () -> {
            Collection<Object> out = new ArrayList<>(ctx.getBeansOfType(RequestMappingHandlerAdapter.class).values());
            out.addAll(ctx.getBeansOfType(HandlerExceptionResolver.class).values());
            out.addAll(ctx.getBeansOfType(org.springframework.core.convert.ConversionService.class).values());
            out.addAll(ctx.getBeansOfType(com.fasterxml.jackson.databind.ObjectMapper.class).values());
            ctx.getBeansOfType(RequestMappingHandlerAdapter.class).values().forEach(a -> a.getMessageConverters().forEach(c -> {
                if (c instanceof org.springframework.http.converter.json.AbstractJackson2HttpMessageConverter j) {
                    out.add(j.getObjectMapper());
                }
            }));
            return out;
        });
        com.ash.drishtiplatform.framework.server.modules.host.ModuleWiring wiring = new com.ash.drishtiplatform.framework.server.modules.host.ModuleWiring(
                () -> ctx.getBeanProvider(com.ash.drishtiplatform.framework.engine.source.SourceRegistry.class).getIfAvailable(),
                () -> ctx.getBeanProvider(com.ash.drishtiplatform.framework.server.engines.EngineRegistry.class).getIfAvailable(),
                () -> ctx.getBeanProvider(com.ash.drishtiplatform.framework.engine.source.SourceRouter.class).getIfAvailable(),
                () -> ctx.getBeanProvider(com.ash.drishtiplatform.framework.identity.AuditLog.class).getIfAvailable(),
                env instanceof org.springframework.core.env.ConfigurableEnvironment c ? c : null,
                () -> ctx.getBeanProvider(com.ash.drishtiplatform.framework.server.caches.MemoryBudget.class).getIfAvailable())
                .bindings(() -> ctx.getBeanProvider(com.ash.drishtiplatform.framework.server.bindings.BindingService.class).getIfAvailable())
                .spis(() -> ctx.getBeanProvider(ModuleSpi.class).orderedStream().toList())
                .entitlements(() -> ctx.getBeanProvider(com.ash.drishtiplatform.framework.server.security.Entitlements.class).getIfAvailable())
                .kernel(() -> ctx.getBeanProvider(com.ash.drishtiplatform.api.kernel.services.Kernel.class).getIfAvailable())
                .notices(() -> ctx.getBeanProvider(com.ash.drishtiplatform.framework.server.modules.host.ModuleNoticesDoor.class).getIfAvailable())
                .packs(() -> ctx.getBeanProvider(com.ash.drishtiplatform.framework.server.lifecycle.PackReloader.class).getIfAvailable())
                .feeds(() -> ctx.getBeanProvider(com.ash.drishtiplatform.framework.server.feeds.ModuleFeedRefresh.class).getIfAvailable())
                .sutras(() -> ctx.getBeanProvider(com.ash.drishtiplatform.framework.rachana.SutraRegistry.class).getIfAvailable())
                .python(() -> ctx.getBeanProvider(com.ash.drishtiplatform.framework.compute.ComputeService.class).getIfAvailable(),
                        m -> placement.computePartHere(m.id()),
                        names -> com.ash.drishtiplatform.framework.module.runtime.HostLibraries.probe(
                                com.ash.drishtiplatform.framework.common.support.PythonSetting.interpreter(env::getProperty, System::getenv), names,
                                new com.ash.drishtiplatform.framework.server.modules.host.HostPythonProbe(
                                        () -> ctx.getBeanProvider(com.ash.drishtiplatform.api.engine.host.process.Supervisor.class).getIfAvailable(),
                                        java.nio.file.Path.of(env.getProperty("drishti.data.dir", com.ash.drishtiplatform.api.pluginkit.Roots.data()), "modules", "probe"),
                                        java.time.Duration.ofSeconds(30))));
        // the kernel facts of the start's snapshot; each later apply verifies with the facts of its own snapshot (ModuleNode.apply)
        KernelFacts facts = com.ash.drishtiplatform.framework.module.runtime.ModuleBoot.current().map(com.ash.drishtiplatform.framework.module.runtime.ModuleBoot.Result::facts)
                .orElseGet(KernelFacts::ofKernel);
        wiring.guard().count(traffic.getIfAvailable());               // every call into a module is counted, so a remove drains it (i9f MM06 fix D1)
        long bound = env.getProperty(ModuleSets.GRACE_SETTING, Long.class, 30L) + env.getProperty(ModuleSets.NOTIFY_SETTING, Long.class, 30L);
        return new ModuleNode(facts, placement, mounts, wiring)
                .lockBound(java.time.Duration.ofSeconds(bound))
                .development(com.ash.drishtiplatform.framework.packs.LaunchRoots.devAsked(env),
                        () -> com.ash.drishtiplatform.framework.packs.LaunchRoots.devRefusal(env, net.getIfAvailable() != null && net.getIfAvailable().running()))
                .siteSwitch(id -> ctx.getBeanProvider(com.ash.drishtiplatform.framework.registry.AccessRegistry.class).getIfAvailable() == null
                        || ctx.getBean(com.ash.drishtiplatform.framework.registry.AccessRegistry.class).module(id).map(s -> s.enabled() && s.licensed()).orElse(true));
    }

    /**
     * The modules' first load is a change of the live contributions under way from the moment this server's beans are made: its web layer
     * answers a second or two before the modules have loaded, and a question that needs a module's contribution (an explainer) waits for
     * them rather than hearing it is not here. Ended when the modules have loaded, or when the server stops without getting there.
     */
    private final Runnable firstLoad = com.ash.drishtiplatform.api.extension.Extensions.changing();

    @jakarta.annotation.PreDestroy
    void stopping() {
        firstLoad.run();
    }

    /** Loads the active modules placed here once the server's web layer is up (the request mapping exists). */
    @org.springframework.context.event.EventListener(org.springframework.boot.context.event.ApplicationReadyEvent.class)
    @org.springframework.core.annotation.Order(org.springframework.core.Ordered.LOWEST_PRECEDENCE - 1)   // before ModuleEnginesCheck, which reads the loaded modules
    public void startModules(org.springframework.boot.context.event.ApplicationReadyEvent e) {
        try {
            // the module set decides once the override store is up (i9f MM06): the start's one reconcile is the add's own code (build, swap,
            // apply); with no set document it changes nothing and loads the start's snapshot
            ModuleNode node = e.getApplicationContext().getBean(ModuleNode.class).open(e.getApplicationContext());
            ModuleSets sets = e.getApplicationContext().getBeanProvider(ModuleSets.class).getIfAvailable();
            if (sets != null) {
                sets.start();                                            // a failed reconcile fails closed (required modules only) and retries
            } else {
                node.checkLeaks(node.apply(com.ash.drishtiplatform.framework.common.resolution.ModuleHomes.snapshot().orElse(null)));
            }
            // the cluster's digest carries what this node booted (content hash per module, the fingerprint): Admin -> Modules compares
            e.getApplicationContext().getBeanProvider(com.ash.drishtiplatform.framework.server.net.DigestService.class)
                    .ifAvailable(d -> d.modules(node::identity, node::modulesFingerprint));
        } finally {
            // the modules are in: a connector that named a module's engine class before they loaded starts now (the start's order, not a
            // retry); one whose class is still missing fails in words from here on
            e.getApplicationContext().getBeanProvider(com.ash.drishtiplatform.framework.engine.source.SourceRegistry.class).ifAvailable(
                    com.ash.drishtiplatform.framework.engine.source.SourceRegistry::modulesLoaded);
            // the packs' watch starts from what the folders hold now that the modules' packs are in place (no reload of unchanged packs)
            e.getApplicationContext().getBeanProvider(com.ash.drishtiplatform.framework.server.lifecycle.PackReloader.class).ifAvailable(com.ash.drishtiplatform.framework.server.lifecycle.PackReloader::modulesLoaded);
            // the one health board's modules: each module loaded now gets its RUNNING machine. The lifecycle's own ready step syncs too, but
            // two ready listeners run in no promised order and the modules load here, after the web layer: without this the board listed no
            // module whenever that step ran first (BrokenPartsStartTest, H-T6)
            e.getApplicationContext().getBeanProvider(com.ash.drishtiplatform.framework.server.lifecycle.ModuleLifecycles.class)
                    .ifAvailable(m -> m.sync(com.ash.drishtiplatform.framework.engine.source.SourceRegistry.SYSTEM));
            firstLoad.run();
        }
    }

    @Bean
    public HealthFigures moduleDeployHealth(ModuleNode node) {
        return new HealthFigures() {
            @Override
            public String key() {
                return "deployedModules";
            }

            @Override
            public Object value() {
                return node.runtime() == null ? List.of() : node.status().get("modules");
            }
        };
    }

    /**
     * Health's distribution card (docs/architecture/KERNEL_AND_MODULES.md): the running distribution, the modules it asked for and which of them
     * loaded (each module's domain module, today).
     */
    @Bean
    public com.ash.drishtiplatform.api.kernel.health.HealthFigures distributionHealth(Environment env,
            org.springframework.beans.factory.ObjectProvider<ModuleConfiguration.Started> started,
            org.springframework.beans.factory.ObjectProvider<ModuleNode> node,
            org.springframework.beans.factory.ObjectProvider<com.ash.drishtiplatform.framework.server.edition.EditionContext> editionContext) {
        String info = com.ash.drishtiplatform.framework.packs.edition.EditionEnvironmentPostProcessor.INFO;
        return new com.ash.drishtiplatform.api.kernel.health.HealthFigures() {
            @Override
            public String key() {
                return "distribution";
            }

            @Override
            public Object value() {
                java.util.Map<String, Object> m = new java.util.LinkedHashMap<>();
                m.put("id", env.getProperty(info + ".id", "drishti.all"));
                m.put("title", env.getProperty(info + ".title", env.getProperty("drishti.branding.product", "")));
                m.put("file", env.getProperty(info + ".file", ""));
                boolean all = Boolean.parseBoolean(env.getProperty(info + ".all", "true"));
                ModuleConfiguration.Started s = started.getIfAvailable();
                java.util.Map<String, Boolean> loaded = new java.util.LinkedHashMap<>(s == null ? java.util.Map.of() : s.loaded());
                ModuleNode n = node.getIfAvailable();   // and the .dmod modules this node holds
                if (n != null && n.runtime() != null) {
                    n.runtime().health().forEach(h -> loaded.putIfAbsent(h.id(), h.state() == com.ash.drishtiplatform.framework.module.runtime.ModuleHealth.State.LOADED));
                }
                java.util.List<String> asked = java.util.Arrays.stream(env.getProperty(info + ".modules", "").split(",")).filter(x -> !x.isBlank()).toList();
                java.util.List<String> domains = java.util.Arrays.stream(env.getProperty(info + ".domains", "").split(",")).filter(x -> !x.isBlank()).toList();
                java.util.Map<String, Object> modules = new java.util.LinkedHashMap<>();
                if (all) {
                    loaded.forEach((k, v) -> modules.put(k, Boolean.TRUE.equals(v) ? "loaded" : "off"));
                } else {
                    for (String pair : domains) {                       // market_data=market_data: the module and the domain module carrying it
                        String d = pair.substring(pair.indexOf('=') + 1);
                        modules.put(pair.substring(0, pair.indexOf('=') < 0 ? pair.length() : pair.indexOf('=')),
                                Boolean.TRUE.equals(loaded.get(d)) ? "loaded" : loaded.containsKey(d) ? "off" : "not installed");
                    }
                }
                m.put("all", all);
                m.put("asked", all ? java.util.List.of("all") : asked);
                m.put("modules", modules);
                com.ash.drishtiplatform.framework.server.edition.EditionContext ec = editionContext.getIfAvailable();   // a lens named that is not offered: red on Health (LensOffer)
                m.put("lensProblems", ec == null ? java.util.List.of() : ec.lensProblems());
                m.put("lensNotices", ec == null ? java.util.List.of() : ec.lensNotices());     // a listed lens whose module is off or not installed: a warning
                return m;
            }
        };
    }
}
