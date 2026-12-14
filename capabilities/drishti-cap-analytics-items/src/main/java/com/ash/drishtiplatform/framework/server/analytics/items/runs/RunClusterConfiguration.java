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
package com.ash.drishtiplatform.framework.server.analytics.items.runs;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.server.analytics.host.mq.StandingHolders;
import com.ash.drishtiplatform.framework.server.analytics.host.runs.RunLeases;
import com.ash.drishtiplatform.framework.server.analytics.host.runs.RunService;
import com.ash.drishtiplatform.framework.server.analytics.host.runs.RunsProperties;
import com.ash.drishtiplatform.framework.server.net.ForwardLog;
import com.ash.drishtiplatform.framework.server.net.NetCallFilter;
import com.ash.drishtiplatform.framework.server.net.NetCaller;
import com.ash.drishtiplatform.framework.server.net.RunCluster;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.io.InputStream;
import java.net.http.HttpResponse;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * BI runs on the cluster (docs/architecture/ARCHITECTURE.md §28 13): the lease and adoption loop, the standing queries' relay and the forwarding of a
 * run's own calls, over the cluster's {@link RunCluster} (the model owners over the members alive, calls for a person). The cluster knows nothing of BI.
 */
@Configuration(proxyBeanMethods = false)
public class RunClusterConfiguration {

    /** The lease and adoption loop (thread {@code bi-runs-leases}). */
    @Bean(destroyMethod = "close")
    public RunLeases runLeases(RunCluster cluster, RunService runs, RunsProperties props) {
        return new RunLeases(cluster, runs, props).start();
    }

    /** A standing query's stream or close asked of a node that does not hold it is relayed from the one that does (its id names it). */
    @Bean
    public StandingHolders standingHolders(RunCluster cluster) {
        return new StandingHolders() {
            @Override
            public String self() {
                return cluster.on() ? cluster.self() : null;
            }

            @Override
            public boolean forwarded(HttpServletRequest request) {
                return NetCaller.fromPeer() || request.getAttribute(NetCallFilter.PEER) != null;
            }

            @Override
            public boolean alive(String node) {
                return cluster.alive(node);
            }

            @Override
            public HttpResponse<InputStream> stream(String node, String pathAndQuery, Principal p) throws IOException {
                return cluster.stream(node, pathAndQuery, p);
            }

            @Override
            public int delete(String node, String path, Principal p) throws IOException {
                return cluster.call(node, "DELETE", path, new byte[0], p, cluster.timeout()).status();
            }
        };
    }

    /** After the caller is known: a run's own calls go to the node that holds it (ARCHITECTURE.md §28 13.2). */
    @Bean
    public FilterRegistrationBean<RunForwardFilter> runForwardFilter(RunCluster cluster, RunService runs, ForwardLog log) {
        FilterRegistrationBean<RunForwardFilter> r = new FilterRegistrationBean<>(new RunForwardFilter(cluster, runs, log));
        r.addUrlPatterns("/api/v1/bi/runs/*");
        r.setOrder(4);
        return r;
    }
}
