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
package com.ash.drishti.server.caches;

import com.ash.drishti.engine.ViewPipeline;
import com.ash.drishti.engine.source.SourceRegistry;
import com.ash.drishti.server.disk.DiskBudget;
import com.ash.drishti.server.net.NetService;
import com.ash.drishti.server.net.PeerCalls;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Admin, Caches (2.9.7, O1): the board of every cache, the server's own cache owners, and the calls to the other members (PO-5, PO-6). */
@Configuration
@org.springframework.boot.context.properties.EnableConfigurationProperties(MemoryProperties.class)
public class CachesConfiguration {

    /** The one cache budget (D3): a share of the heap in weighted pools; the connectors' and engines' byte-weighed caches join it. */
    @Bean(destroyMethod = "close")
    public MemoryBudget memoryBudget(MemoryProperties props) {
        MemoryBudget b = new MemoryBudget(props.cacheShare(), props.weights(), props.squeezeAt(), com.ash.drishti.server.caches.MemoryBudget.heapBytes(),
                props.inFlightShare());
        // the Delta connectors' shared caches: each pool's share is their maximum (a connector with a size of its own keeps it)
        com.ash.drishti.plugin.delta.DeltaSourcePlugin.sharedCaches().forEach((pool, c) -> b.join(pool, MemoryBudget.of("delta." + pool, c, 0)));
        b.watchHeap();
        return b;
    }

    /**
     * Once everything is up: the engines' byte-weighed answer caches join {@code engine.answers} (each keeps its own limit when smaller),
     * and the start-up check says when the caches' own limits add up to more than the budget.
     */
    @org.springframework.context.event.EventListener(org.springframework.boot.context.event.ApplicationReadyEvent.class)
    public void joinEngines(org.springframework.boot.context.event.ApplicationReadyEvent e) {
        var ctx = e.getApplicationContext();
        MemoryBudget b = ctx.getBean(MemoryBudget.class);
        ctx.getBeanProvider(CacheGroup.class).orderedStream().forEach(g -> g.join(b));     // the modules' engines' caches (KERNEL_AND_MODULES.md J2)
        ctx.getBeanProvider(com.ash.drishti.server.pivot.PivotConfiguration.States.class).ifAvailable(s -> b.join("engine.answers",
                MemoryBudget.of(com.ash.drishti.server.pivot.PivotConfiguration.CACHE, s.caffeine(),
                        (long) ctx.getBean(com.ash.drishti.server.pivot.PivotProperties.class).cacheMb() << 20)));
        ctx.getBeanProvider(com.ash.drishti.server.bi.engine.QueryService.class).ifAvailable(q -> {
            if (q.resultCache() != null) {
                b.join("engine.answers", MemoryBudget.of("bi.results", q.resultCache(), q.props().cacheMaxBytes()));
            }
        });
        b.startupCheck();
        java.lang.ref.WeakReference<MemoryBudget> ref = new java.lang.ref.WeakReference<>(b);
        Thread.ofVirtual().name("drishti-memory-rebalance").start(() -> {      // an idle member that fills is given more (i9b M1)
            try {
                while (ref.get() != null) {                                 // no strong reference is held while it sleeps
                    Thread.sleep(15_000);
                    MemoryBudget x = ref.get();
                    if (x == null) {
                        return;
                    }
                    if (x.closed()) {
                        return;
                    }
                    x.restore();                                            // the minute of a squeeze is over (no thread per squeeze)
                    x.rebalance();
                }
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
            } catch (RuntimeException ex) {
                org.slf4j.LoggerFactory.getLogger(CachesConfiguration.class).warn("memory: the periodic rebalance stopped: {}", ex.toString());
            }
        });
    }

    @Bean
    public CacheBoard cacheBoard(SourceRegistry sources, ViewPipeline pipeline, com.ash.drishti.engine.explain.ExplainService explain,
            ObjectProvider<com.ash.drishti.engine.history.HistoryService> history, ObjectProvider<CacheReport.Owner> owners,
            ObjectProvider<DiskBudget> disk, ObjectProvider<MemoryBudget> memory) {
        return new CacheBoard(sources, pipeline, explain, history, owners, disk, () -> {
            MemoryBudget m = memory.getIfAvailable();
            return m != null ? m.describe() : heap();
        });
    }

    /** The heap now, when no memory budget is set up (tests). */
    static Map<String, Object> heap() {
        Runtime r = Runtime.getRuntime();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("heapMaxBytes", com.ash.drishti.server.caches.MemoryBudget.heapBytes());
        m.put("heapUsedBytes", r.totalMemory() - r.freeMemory());
        return m;
    }

    @Bean
    public ServerCaches serverCaches(ObjectProvider<com.ash.drishti.server.bi.engine.QueryService> bi,
            ObjectProvider<com.ash.drishti.server.security.PackAccess> packs) {
        return new ServerCaches(bi, packs);
    }

    @Bean
    public PeerCalls peerCalls(ObjectProvider<NetService> net) {
        return new PeerCalls(net::getIfAvailable);
    }
}
