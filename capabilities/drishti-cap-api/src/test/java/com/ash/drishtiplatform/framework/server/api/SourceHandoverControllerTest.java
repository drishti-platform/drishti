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
package com.ash.drishtiplatform.framework.server.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.api.BulkRequest;
import com.ash.drishtiplatform.api.Handover;
import com.ash.drishtiplatform.api.HandoverTickets;
import com.ash.drishtiplatform.api.SourcePlugin;
import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.engine.source.SourceRouter;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/** The hand-over route: the ticket is issued to the calling user, redeemed once by that user only, and expires; unknown kinds are refused. */
@Tag("kernel")
class SourceHandoverControllerTest {

    final AtomicLong nanos = new AtomicLong();
    final HandoverTickets tickets = new HandoverTickets(Duration.ofSeconds(60), nanos::get);
    final AtomicReference<BulkRequest> asked = new AtomicReference<>();
    final Principal ada = new Principal("ada", List.of("analyst"), null);
    final Principal bob = new Principal("bob", List.of("analyst"), null);
    SourceRouter router = Mockito.mock(SourceRouter.class);
    Entitlements entitlements = Mockito.mock(Entitlements.class);
    SourceHandoverController c;

    @BeforeEach
    void setUp() throws Exception {
        SourcePlugin lake = Mockito.mock(SourcePlugin.class);
        Mockito.when(lake.handover(Mockito.any(), Mockito.any())).thenAnswer(i -> {
            BulkRequest r = i.getArgument(0);
            String caller = i.getArgument(1);
            asked.set(r);
            return Optional.of(new Handover(Handover.Kind.FLIGHT, URI.create("grpc://host:1"), tickets.issue(caller, "{\"kind\":\"" + r.kind() + "\"}", null), -1, null));
        });
        SourcePlugin mapped = Mockito.mock(SourcePlugin.class);
        Mockito.when(mapped.handover(Mockito.any(), Mockito.any())).thenAnswer(i ->
                Optional.of(new Handover(Handover.Kind.MAPPED_FILE, URI.create("file:///x.arrow"), tickets.issue(i.getArgument(1), "{\"kind\":\"mapped:x\"}", null), 3, null)));
        Mockito.when(router.readers("mapped")).thenReturn(List.of(mapped));
        Mockito.when(router.readers("trade")).thenReturn(List.of(lake));
        Mockito.when(router.readers("nothing")).thenReturn(List.of());
        Mockito.when(router.overrides(Mockito.anyString(), Mockito.any(), Mockito.any()))      // no write-back correction on any kind
                .thenReturn(com.ash.drishtiplatform.framework.engine.source.Overrides.NONE);
        c = new SourceHandoverController(router, entitlements);
    }

    @Test
    void aMappedHandoverNamesTheCodeOfItsReleaseAndAFlightOneNamesNone() {
        assertThat(c.issue("mapped", new SourceHandoverController.Ask("2026-12-01", List.of("id"), null), ada).releaseCode()).isEqualTo("DRS-5611");
        assertThat(c.issue("trade", new SourceHandoverController.Ask("2026-12-01", List.of("id"), null), ada).releaseCode()).isNull();
    }

    @Test
    void theTicketIsIssuedToTheCallerForTheAskedDateAndColumns() {
        Handover h = c.issue("trade", new SourceHandoverController.Ask("2026-12-01", List.of("id", "pv"), null), ada);
        assertThat(h.kind()).isEqualTo(Handover.Kind.FLIGHT);
        assertThat(asked.get().asOf().businessDate()).hasToString("2026-12-01");
        assertThat(asked.get().columns()).containsExactly("id", "pv");
        Mockito.verify(entitlements).requireOpen(ada, "trade");
        assertThat(tickets.redeem(h.ticket(), "ada")).contains("trade");
    }

    @Test
    void anotherUserCannotRedeemAndTheOwnersTicketIsStillGood() {
        Handover h = c.issue("trade", new SourceHandoverController.Ask("2026-12-01", null, null), ada);
        assertThatThrownBy(() -> tickets.redeem(h.ticket(), "bob")).isInstanceOf(HandoverTickets.Refused.class).hasMessageContaining("someone else");
        assertThat(tickets.redeem(h.ticket(), "ada")).isNotBlank();
    }

    @Test
    void aTicketIsSingleUse() {
        Handover h = c.issue("trade", new SourceHandoverController.Ask("2026-12-01", null, null), ada);
        tickets.redeem(h.ticket(), "ada");
        assertThatThrownBy(() -> tickets.redeem(h.ticket(), "ada")).isInstanceOf(HandoverTickets.Refused.class);
    }

    @Test
    void aTicketExpires() {
        Handover h = c.issue("trade", new SourceHandoverController.Ask("2026-12-01", null, null), ada);
        nanos.addAndGet(Duration.ofSeconds(61).toNanos());
        assertThatThrownBy(() -> tickets.redeem(h.ticket(), "ada")).isInstanceOf(HandoverTickets.Refused.class);
    }

    @Test
    void unknownKindsMissingDatesAndSourcesThatCannotHandOverAreRefusedInWords() throws Exception {
        assertThatThrownBy(() -> c.issue("nothing", new SourceHandoverController.Ask("2026-12-01", null, null), ada))
                .isInstanceOf(DrishtiException.class).hasMessageContaining("no source serves 'nothing'");
        assertThatThrownBy(() -> c.issue("trade", new SourceHandoverController.Ask(null, null, null), ada))
                .isInstanceOf(DrishtiException.class).hasMessageContaining("business date");
        assertThatThrownBy(() -> c.issue("trade", new SourceHandoverController.Ask("yesterday", null, null), ada))
                .isInstanceOf(DrishtiException.class).hasMessageContaining("not 'yesterday'");
        SourcePlugin none = Mockito.mock(SourcePlugin.class);
        Mockito.when(none.handover(Mockito.any(), Mockito.any())).thenReturn(Optional.empty());
        Mockito.when(router.readers("quiet")).thenReturn(List.of(none));
        assertThatThrownBy(() -> c.issue("quiet", new SourceHandoverController.Ask("2026-12-01", null, null), ada))
                .isInstanceOf(DrishtiException.class).hasMessageContaining("hands over here");
        assertThat(tickets.openCount()).isZero();
    }
}
