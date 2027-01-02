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
package com.ash.drishtiplatform.framework.server.compute;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.DataNode;
import com.ash.drishtiplatform.api.EntityDocument;
import com.ash.drishtiplatform.api.EntityReader;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.SourceContext;
import com.ash.drishtiplatform.api.compute.Viewer;
import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.compute.functions.WebGet;
import com.ash.drishtiplatform.framework.compute.lookup.LookupHost;
import com.ash.drishtiplatform.framework.compute.lookup.LookupHub;
import com.ash.drishtiplatform.framework.compute.lookup.LookupSourcePlugin;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import java.io.InputStream;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * {@code GET /api/v1/lookup/offer} (LookupController.offer): the offered path and each reason it is not offered, over a running lookup connector
 * on the process hub with a stand-in host. Nothing is fetched by an offer.
 */
@Tag("kernel")
class LookupOfferControllerTest {

    /** Who may look up, offline, the function off; counts calls (an offer makes none). */
    static final class Host implements LookupHost {
        volatile boolean offline;
        volatile String functionOff;
        int calls;
        final WebGet web = new WebGet(() -> false);

        @Override
        public Optional<Viewer> viewer() {
            return Optional.empty();
        }

        @Override
        public boolean mayLookup(Viewer v) {
            return v != null && v.roles().contains("admin");
        }

        @Override
        public boolean offline() {
            return offline;
        }

        @Override
        public Optional<String> functionOff(String ref) {
            return Optional.ofNullable(functionOff);
        }

        @Override
        public Map<String, String> call(String ref, String pack, Map<String, Object> p, Duration budget) {
            calls++;
            throw new IllegalStateException("an offer never calls the function");
        }

        @Override
        public LocalDate businessToday() {
            return LocalDate.parse("2026-12-30");
        }

        @Override
        public void write(String lake, String domain, String kind, LocalDate date, List<Row> rows, List<String> promote) {
        }

        @Override
        public Optional<String> tableProblem(String lake, String domain, String kind) {
            return Optional.empty();
        }

        @Override
        public WebGet web() {
            return web;
        }

        @Override
        public void audit(String user, String action, String subject, String detail) {
        }
    }

    static final Principal ADMIN = new Principal("ada", List.of("admin"));
    static final Principal READER = new Principal("bob", List.of("market-analyst"));

    private final Host host = new Host();
    private final Entitlements entitlements = mock(Entitlements.class);
    private ScheduledExecutorService scheduler;
    private Runnable uninstall;
    private LookupSourcePlugin plugin;
    private LookupController controller;

    private Map<String, String> settings() {
        Map<String, String> s = new HashMap<>();
        s.put("source-name", "news-lookup");
        s.put("internal-ok", "true");
        s.put("function", "news-and-markets/lookup@1");
        s.put("cache-lake", "newslake");
        s.put("cache-kind.quote", "lookup-quote");
        s.put("cache-table.quote", "news.lookup-quote");
        s.put("cache-kind.news", "lookup-news");
        s.put("cache-table.news", "news.lookup-news");
        s.put("source.quote", "quotes");
        s.put("source.news", "news");
        s.put("fresh.quote", "60s");
        s.put("stale-max.quote", "1d");
        s.put("fresh.news", "10m");
        s.put("stale-max.news", "7d");
        s.put("write.every", "1h");
        s.put("write.rows", "3");
        s.put("quotes.base-url", "https://query1.finance.yahoo.com/v8/finance/chart");
        s.put("news.base-url", "https://news.google.com/rss/search");
        s.put("notice.quotes", "Yahoo's terms forbid redistribution: the answer is for internal use only.");
        return s;
    }

    private SourceContext context(Map<String, String> s) {
        EntityReader reader = new EntityReader() {
            @Override
            public List<EntityRef> list(String kind, AsOf asOf, int limit) {
                return List.of();
            }

            @Override
            public Map<EntityRef, EntityDocument> read(Collection<EntityRef> refs, AsOf asOf) {
                return Map.of();
            }
        };
        return new SourceContext() {
            @Override
            public Map<String, String> settings() {
                return s;
            }

            @Override
            public DataNode parseJson(InputStream in) {
                throw new UnsupportedOperationException();
            }

            @Override
            public ScheduledExecutorService scheduler() {
                return scheduler;
            }

            @Override
            public EntityReader reader() {
                return reader;
            }
        };
    }

    @BeforeEach
    void start() {
        scheduler = Executors.newSingleThreadScheduledExecutor();
        uninstall = LookupHub.get().install(host);
        when(entitlements.mayOpen(any(), anyString())).thenReturn(true);
        controller = new LookupController(entitlements, org.mockito.Mockito.mock(com.ash.drishtiplatform.framework.engine.source.SourceRegistry.class));
    }

    private void running() {
        plugin = new LookupSourcePlugin();
        plugin.start(context(settings()));
    }

    @AfterEach
    void stop() {
        if (plugin != null) {
            plugin.close();
        }
        uninstall.run();
        scheduler.shutdownNow();
    }

    @Test
    void withNoRunningLookupNothingIsOfferedAndTheWordsSaySo() {
        Map<String, Object> o = controller.offer("QUOTE-ACME", "", ADMIN);
        assertThat(o).containsEntry("lookup", false);
        assertThat((String) o.get("why")).startsWith("No live lookup takes QUOTE-ACME on this site").contains("DRISHTI_NEWS_LOOKUP_ENABLED");
        assertThat((String) controller.offer("QUOTE-ACME", "quote", ADMIN).get("why")).startsWith("Live lookup is off on this site for quote");
    }

    @Test
    void anAdministratorIsOfferedTheLookupWithTheNoticeAndTheKindFromTheId() {
        running();
        Map<String, Object> o = controller.offer("QUOTE-ACME", "", ADMIN);
        assertThat(o).containsEntry("lookup", true).containsEntry("kind", "quote").containsEntry("offered", true).containsEntry("why", "")
                .containsEntry("source", "quotes").containsEntry("connector", "news-lookup");
        assertThat((String) o.get("notice")).isEqualTo("Looking QUOTE-ACME up sends \"ACME\" to query1.finance.yahoo.com (the quotes source). "
                + "Yahoo's terms forbid redistribution: the answer is for internal use only.");
        assertThat(controller.offer("NEWS-Federal_Reserve", "", ADMIN)).containsEntry("kind", "news").containsEntry("offered", true);
        assertThat(controller.offer("news-acme", "", ADMIN)).as("the prefix in any case").containsEntry("kind", "news");
        assertThat(host.calls).isZero();
    }

    @Test
    void anIdNoLookupTakesIsNotALookup() {
        running();
        assertThat(controller.offer("TRADE-1", "", ADMIN)).containsEntry("lookup", false);
        assertThat(controller.offer("QUOTE-", "", ADMIN)).as("a prefix alone").containsEntry("lookup", false);
        assertThat(controller.offer("T-1", "trade", ADMIN)).containsEntry("lookup", false);
    }

    @Test
    void eachReasonItIsNotOfferedIsSaidInTheServersWords() {
        running();
        assertThat(controller.offer("QUOTE-ACME", "", READER)).containsEntry("lookup", true).containsEntry("offered", false)
                .containsEntry("why", "Live lookup needs the permission data:lookup.");
        host.offline = true;
        assertThat(controller.offer("QUOTE-ACME", "", ADMIN)).containsEntry("offered", false)
                .containsEntry("why", "This site runs offline (DRISHTI_OFFLINE): nothing is fetched.");
        host.offline = false;
        host.functionOff = "compute is off (DRISHTI_COMPUTE_ENABLED): the lookup runs in a compute pool";
        assertThat(controller.offer("QUOTE-ACME", "", ADMIN)).containsEntry("offered", false)
                .containsEntry("why", "Live lookup cannot run: compute is off (DRISHTI_COMPUTE_ENABLED): the lookup runs in a compute pool.");
        host.functionOff = null;
        when(entitlements.mayOpen(any(), anyString())).thenReturn(false);
        Map<String, Object> closed = controller.offer("QUOTE-ACME", "", ADMIN);
        assertThat(closed).containsEntry("offered", false).containsEntry("why", "You may not open quote.");
        assertThat((String) closed.get("notice")).as("the notice is still said").contains("query1.finance.yahoo.com");
        assertThat(host.calls).isZero();
    }

    /** The lookup asks mayOpen, which is closed to a person with a row rule on the kind: refused before the permission and before anything is fetched. */
    @Test
    void aPersonTheKindIsClosedToIsRefusedTheLookupBeforeAnythingIsFetched() {
        running();
        when(entitlements.mayOpen(any(), anyString())).thenReturn(false);
        assertThatThrownBy(() -> controller.lookup("quote", "QUOTE-ACME", READER)).isInstanceOf(DrishtiException.class)
                .satisfies(e -> assertThat(((DrishtiException) e).errorCode()).isEqualTo(ErrorCode.FORBIDDEN)).hasMessageContaining("may not open kind quote");
        verify(entitlements, never()).requirePermission(any(), anyString());
        assertThat(host.calls).isZero();
    }
}
