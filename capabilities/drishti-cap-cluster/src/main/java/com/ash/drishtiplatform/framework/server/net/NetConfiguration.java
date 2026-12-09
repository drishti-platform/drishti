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
package com.ash.drishtiplatform.framework.server.net;

import com.ash.drishtiplatform.framework.net.config.NetFolder;
import com.ash.drishtiplatform.framework.net.config.NetSchema;
import com.ash.drishtiplatform.framework.net.member.NetClock;
import java.nio.file.Path;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/**
 * Drishti*net's beans (docs/guides/CLUSTER_GUIDE.md). They always exist, and do nothing while {@code config/net/node.yaml}
 * does not say {@code enabled: true}: no thread gossips, no peer is asked, no request is forwarded, and the cluster's endpoints
 * answer that the cluster is off.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(NetProperties.class)
public class NetConfiguration {

    /** The gossip port (2.6.7): a connector of its own with platform threads, opened when the node joins. */
    @Bean(destroyMethod = "close")
    public GossipConnector gossipConnector(org.springframework.context.ApplicationContext context,
            ObjectProvider<org.springframework.boot.autoconfigure.web.ServerProperties> server, ObjectProvider<org.springframework.boot.ssl.SslBundles> bundles) {
        return new GossipConnector(context, server, bundles);
    }

    /**
     * The priority path (2.6.7): gossip, probes and digests answered by the very first filter, on either port, before request activity, the
     * guards, the token filter and any admission gate.
     */
    @Bean
    public FilterRegistrationBean<GossipPath> gossipPath(NetService net, ObjectProvider<DigestService> digests, GossipConnector port,
            ObjectProvider<com.ash.drishtiplatform.framework.identity.SwitchLedger> switches) {
        GossipPath path = new GossipPath(net, digests::getIfAvailable, port);
        path.switches(() -> {
            com.ash.drishtiplatform.framework.identity.SwitchLedger l = switches.getIfAvailable();
            return l == null ? null : com.ash.drishtiplatform.framework.server.switches.SwitchSync.toWire(net.nodeId(), l);
        });
        FilterRegistrationBean<GossipPath> r = new FilterRegistrationBean<>(path);
        r.addUrlPatterns("/*");
        r.setOrder(org.springframework.core.Ordered.HIGHEST_PRECEDENCE);
        return r;
    }

    /**
     * HTTP/2 between nodes (2.6.7): {@code server.http2.enabled} (on in application.yaml) adds Tomcat's HTTP/2 to the server's port ({@code h2c}
     * by the upgrade on plain HTTP, ALPN on TLS). A peer multiplexes all its forwarded reads over one connection, so the per-connection
     * limits are raised from Tomcat's 20 streams executing at once to what the server's own admission bounds anyway.
     */
    @Bean
    public org.springframework.boot.web.server.WebServerFactoryCustomizer<org.springframework.boot.web.embedded.tomcat.TomcatServletWebServerFactory> peerHttp2Limits() {
        return factory -> factory.addConnectorCustomizers(connector -> {
            for (org.apache.coyote.UpgradeProtocol u : connector.findUpgradeProtocols()) {
                if (u instanceof org.apache.coyote.http2.Http2Protocol h2) {
                    h2.setMaxConcurrentStreams(PEER_STREAMS);
                    h2.setMaxConcurrentStreamExecution(PEER_STREAMS);
                    h2.setKeepAliveTimeout(60_000);              // a peer's connection outlives a quiet spell (PeerHttp primes after 30 s)
                }
            }
        });
    }

    /** Streams a peer may have open, and executing, on one HTTP/2 connection. */
    static final int PEER_STREAMS = 1000;

    @Bean(destroyMethod = "close")
    public NetService netService(NetProperties props, Environment env, ObjectProvider<org.springframework.boot.info.BuildProperties> build,
            GossipConnector gossipPort) {
        Path state = Path.of(env.getProperty("drishti.data.dir", com.ash.drishtiplatform.framework.common.support.Roots.data()), "net");
        // ${ENV} references in the files are read from the environment, then from the server's own properties (a test, a run configuration)
        NetSchema schema = new NetSchema(name -> {
            String v = System.getenv(name);
            return v != null ? v : env.getProperty(name);
        });
        NetFolder folder = new NetFolder(Path.of(props.dir()), state, schema);
        String version = build.getIfAvailable() == null ? "dev" : build.getIfAvailable().getVersion();
        NetService net = new NetService(folder, state, props, version, NetClock.SYSTEM);
        net.advertiseDefault("true".equalsIgnoreCase(env.getProperty("server.ssl.enabled")) ? "https" : "http",
                env.getProperty("server.port", Integer.class, 8080));
        net.gossipPorts(gossipPort::open);        // 2.6.7: the gossip port opens as the node joins
        net.joinWhenReady();                      // SOAK-03: gossip "alive" only once the port answers and the connectors have started
        net.start();
        return net;
    }

    /** The server is ready (web server up, connectors started, start-up runners done): the node joins Drishti*net now (SOAK-03). */
    @Bean
    public JoinWhenReady netJoinsWhenReady(NetService net) {
        return new JoinWhenReady(net);
    }

    /** Lets the node join once the application is ready. */
    public static final class JoinWhenReady implements org.springframework.context.ApplicationListener<
            org.springframework.boot.context.event.ApplicationReadyEvent> {
        private final NetService net;

        JoinWhenReady(NetService net) {
            this.net = net;
        }

        @Override
        public void onApplicationEvent(org.springframework.boot.context.event.ApplicationReadyEvent e) {
            net.ready();
        }
    }

    @Bean(destroyMethod = "close")
    public DigestService digestService(NetService net, com.ash.drishtiplatform.framework.packs.PackRegistry packs, com.ash.drishtiplatform.framework.server.security.PackAccess packAccess,
            com.ash.drishtiplatform.framework.engine.command.Mnemonics mnemonics, com.ash.drishtiplatform.framework.engine.source.SourceRegistry sources,
            com.ash.drishtiplatform.framework.engine.time.BusinessDates dates, com.ash.drishtiplatform.framework.server.http.RequestActivity activity,
            com.ash.drishtiplatform.framework.server.security.SecurityProperties security, com.ash.drishtiplatform.framework.packs.edition.Edition edition) {
        DigestService d = new DigestService(net, packs, packAccess, mnemonics, sources, () -> dates.calendar().name(), activity, security);
        if (edition.active()) {                 // every member should run the same edition: Admin -> Net warns when they do not (LENSES.md 6)
            d.service(com.ash.drishtiplatform.framework.net.digest.CapabilityTable.EDITION_SERVICE, edition::name);
        }
        return d;
    }

    @Bean
    public NetViews netViews(NetService net, DigestService digests, ObjectProvider<StateSync> state) {
        NetViews v = new NetViews(net, digests);
        v.digestSummary(id -> NetViews.summary(id.equals(net.nodeId()) && net.running() ? digests.self() : digests.peers().get(id)));
        v.userState(() -> {
            StateSync s = state.getIfAvailable();
            return s == null ? java.util.Map.of() : s.summary();
        });
        return v;
    }

    @Bean
    public ForwardLog forwardLog(io.micrometer.core.instrument.MeterRegistry meters) {
        return new ForwardLog(meters);
    }

    /**
     * The per-user store tells Drishti*net of every change, so a user's settings, layouts, pivots and workspaces follow them to another node
     * (N7). A plain store while the cluster is off.
     */
    @Bean
    public static org.springframework.beans.factory.config.BeanPostProcessor netReplicatedPreferences(ObjectProvider<StateSync> sync) {
        return new org.springframework.beans.factory.config.BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String name) {
                if (bean instanceof com.ash.drishtiplatform.framework.identity.PreferenceStore p && !(bean instanceof ReplicatedPreferences)) {
                    return new ReplicatedPreferences(p, sync::getIfAvailable);
                }
                return bean;
            }
        };
    }

    @Bean(destroyMethod = "close")
    public StateSync stateSync(NetService net, com.ash.drishtiplatform.framework.identity.PreferenceStore prefs, ForwardLog log,
            ObjectProvider<com.ash.drishtiplatform.framework.identity.SessionStore> sessions) {
        com.ash.drishtiplatform.framework.identity.PreferenceStore raw = prefs instanceof ReplicatedPreferences r ? r.delegate() : prefs;
        com.ash.drishtiplatform.framework.identity.SessionStore ss = sessions.getIfAvailable();
        return new StateSync(net, () -> raw, () -> ss, log);
    }

    /**
     * Users, roles and API tokens follow over the same batches (CLUSTER_GUIDE.md › Drishti*net: many servers, one Drishti, section 11): a person known to one node is known to all, so
     * a console that falls over keeps them signed in. A user deleted on a peer is forgotten here as a deletion here forgets them.
     */
    @Bean(destroyMethod = "close")
    public IdentitySync identitySync(StateSync sync, com.ash.drishtiplatform.framework.identity.JpaUserStore users, com.ash.drishtiplatform.framework.identity.RoleStore roles,
            com.ash.drishtiplatform.framework.identity.ApiTokenStore tokens, com.ash.drishtiplatform.framework.identity.JpaAuditLog audit, Environment env,
            com.ash.drishtiplatform.framework.identity.PreferenceStore prefs, com.ash.drishtiplatform.framework.server.security.PackAccess packAccess,
            ObjectProvider<com.ash.drishtiplatform.framework.identity.SessionStore> sessions, ObjectProvider<com.ash.drishtiplatform.framework.identity.design.DesignService> designs,
            ObjectProvider<com.ash.drishtiplatform.framework.identity.collab.InboxStore> inbox) {
        com.ash.drishtiplatform.framework.identity.PreferenceStore raw = prefs instanceof ReplicatedPreferences r ? r.delegate() : prefs;
        Path state = Path.of(env.getProperty("drishti.data.dir", com.ash.drishtiplatform.framework.common.support.Roots.data()), "net");
        return new IdentitySync(sync, users, roles, tokens, audit, state, packAccess::forget, user -> {
            packAccess.forget(user);
            raw.forget(user);
            tokens.forget(user);
            sessions.ifAvailable(s -> s.dropAllAdopted(user));
            designs.ifAvailable(d -> d.forget(user));
            inbox.ifAvailable(i -> i.forget(user));
        });
    }

    @Bean
    public NetHealth netHealth(NetService net, ForwardLog log, io.micrometer.core.instrument.MeterRegistry meters,
            ObjectProvider<IdentitySync> identity, DigestService digests) {
        return new NetHealth(net, log, meters, identity::getIfAvailable).joining(digests::joining).modules(() -> digests.table().modules());
    }

    @Bean
    public NetRouting netRouting(NetService net, DigestService digests, com.ash.drishtiplatform.framework.packs.PackRegistry packs,
            com.ash.drishtiplatform.framework.server.security.PackAccess packAccess) {
        // a peer-only pack is hidden from this node's own users and served to peers (CLUSTER_GUIDE.md › Drishti*net: many servers, one Drishti, section 6)
        packAccess.hiddenFromUsers(pack -> net.running() && net.config().node().peerOnlyPacks().contains(pack) && !NetCaller.fromPeer());
        return new NetRouting(net, digests, packs, packAccess);
    }

    @Bean
    public SearchScatter searchScatter(NetRouting routing, ForwardLog log, java.util.concurrent.ExecutorService drishtiVirtualExecutor) {
        return new SearchScatter(routing, log, drishtiVirtualExecutor);
    }

    /** The node that answered a view, named to administrators in "How this view was built". */
    @Bean
    public NetServedBy netServedBy(NetService net, com.ash.drishtiplatform.framework.server.security.Entitlements entitlements) {
        return new NetServedBy(net, entitlements);
    }

    @Bean
    public PeerSources peerSources(NetRouting routing, NetService net, com.ash.drishtiplatform.framework.common.JsonCodec codec, ForwardLog log,
            com.ash.drishtiplatform.framework.engine.source.SourceRouter router, com.ash.drishtiplatform.framework.engine.live.TopicHub hub, SearchScatter scatter) {
        // a live relay from a peer is masked there for the user it was opened for: while the cluster runs, viewers share an upstream only
        // with viewers of the same roles (CLUSTER_GUIDE.md › Drishti*net: many servers, one Drishti, section 8, as built)
        java.util.function.Supplier<String> partition = () -> !net.running() ? "" : NetCaller.current().map(NetCaller.Caller::principal)
                .map(com.ash.drishtiplatform.api.kernel.security.Principal::securitySignature).orElse("");
        hub.partition(partition);
        router.partition(partition);           // the map panels' cache of documents read through peers (SOAK2-01)
        PeerSources sources = new PeerSources(routing, net, codec, log, router);
        sources.groups(new GroupGather(router, routing, scatter, codec));   // grouped pages gathered across the nodes (section 8)
        sources.scatter(scatter);                                          // the map panels' listing asks the peers too (QA4-02)
        return sources;
    }

    /** After the token filter (the caller is known): who the request is for, for the router and the peer sources. */
    @Bean
    public FilterRegistrationBean<NetCaller.Filter> netCallerFilter() {
        FilterRegistrationBean<NetCaller.Filter> r = new FilterRegistrationBean<>(new NetCaller.Filter());
        r.addUrlPatterns("/api/*");
        r.setOrder(2);
        return r;
    }

    /** After the caller is known: a request for a kind another node serves goes there whole (view forwarding). */
    @Bean
    public FilterRegistrationBean<ViewForwardFilter> viewForwardFilter(NetRouting routing, com.ash.drishtiplatform.framework.server.security.Entitlements entitlements,
            ForwardLog log, ObjectProvider<com.ash.drishtiplatform.framework.identity.AccessLog> access, ObjectProvider<com.ash.drishtiplatform.framework.engine.command.Mnemonics> mnemonics,
            SearchScatter scatter, ObjectProvider<ReportKinds> reports) {
        FilterRegistrationBean<ViewForwardFilter> r = new FilterRegistrationBean<>(new ViewForwardFilter(routing, entitlements, log, access, mnemonics, scatter)
                .withReports(reports));
        r.addUrlPatterns("/api/*");
        r.setOrder(5);                                            // after the selections' own node (one server per screen)
        return r;
    }

    /** After the caller is known, before view forwarding: a screen's clicks and children go to the node that holds its selections. */
    @Bean
    public FilterRegistrationBean<SelectionForwardFilter> selectionForwardFilter(RunCluster cluster, ForwardLog log) {
        FilterRegistrationBean<SelectionForwardFilter> r = new FilterRegistrationBean<>(new SelectionForwardFilter(cluster, log));
        r.addUrlPatterns("/api/v1/views/*");
        r.setOrder(3);
        return r;
    }

    /** The cluster's calls for a person (ARCHITECTURE.md §28 13): the model owners over the members alive; BI's lease loop is bi.runs.RunLeases. */
    @Bean
    public RunCluster runCluster(NetService net) {
        return new RunCluster(net);
    }

    /** After the path guard and the size limit, before the token filter: a node's call is verified here and needs no bearer token. */
    @Bean
    public FilterRegistrationBean<NetCallFilter> netCallFilter(NetService net) {
        FilterRegistrationBean<NetCallFilter> r = new FilterRegistrationBean<>(new NetCallFilter(net));
        r.addUrlPatterns("/api/*");
        r.setOrder(0);
        return r;
    }
}
