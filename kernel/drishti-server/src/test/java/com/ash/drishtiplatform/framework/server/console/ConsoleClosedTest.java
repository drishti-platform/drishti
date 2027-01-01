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
package com.ash.drishtiplatform.framework.server.console;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.identity.DoorGate;
import com.ash.drishtiplatform.framework.server.api.CatalogController;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.framework.server.security.PackAccess;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

/** The person's console answer carries {@code closed}: every address a door gate closes to them, with the words (S15 module doors). */
@Tag("kernel")
public class ConsoleClosedTest {

    /** The {@code closed} of the person's console answer ({@code GET /api/v1/me/console}) with these door gates (the doors table's tests ask it). */
    @SuppressWarnings("unchecked")
    public static Object closedOfAnswer(List<DoorGate> gates, Principal p) {
        ConsoleAnswers answers = mock(ConsoleAnswers.class);
        CatalogController catalog = mock(CatalogController.class);
        when(catalog.packs(any())).thenReturn(List.of());
        AtomicReference<Map<String, Object>> doc = new AtomicReference<>();
        when(answers.person(any())).thenAnswer(i -> {
            doc.set(i.getArgument(0));
            throw new IllegalStateException("seen");
        });
        ConsoleController c = new ConsoleController(answers, mock(Entitlements.class), mock(PackAccess.class), catalog,
                mock(ObjectProvider.class), mock(ObjectProvider.class));
        c.doorGates(gates);
        assertThatThrownBy(() -> c.me(p, null)).hasMessage("seen");
        return doc.get().get("closed");
    }

    @Test
    @SuppressWarnings("unchecked")
    void theAnswerListsTheAddressesTheGatesCloseToThePerson() {
        ConsoleAnswers answers = mock(ConsoleAnswers.class);
        CatalogController catalog = mock(CatalogController.class);
        when(catalog.packs(any())).thenReturn(List.of());
        AtomicReference<Map<String, Object>> doc = new AtomicReference<>();
        when(answers.person(any())).thenAnswer(i -> {
            doc.set(i.getArgument(0));
            throw new IllegalStateException("seen");                // the document is what is under test, not its digest
        });
        ConsoleController c = new ConsoleController(answers, mock(Entitlements.class), mock(PackAccess.class), catalog,
                mock(ObjectProvider.class), mock(ObjectProvider.class));
        Principal bob = new Principal("bob", List.of("analyst"));
        DoorGate broken = p -> {
            throw new IllegalStateException("restarting");               // a gate that throws closes nothing; the answer still comes (F7)
        };
        c.doorGates(List.of(broken, p -> List.of(new DoorGate.Closed("/bi/", true, "needs the bi power")),
                p -> p.user().equals("bob") ? List.of(new DoorGate.Closed("/live/trade", false, "bob may not open trade records")) : List.of()));

        assertThatThrownBy(() -> c.me(bob, null)).hasMessage("seen");
        assertThat(doc.get().get("closed")).isEqualTo(List.of(
                Map.of("address", "/bi/", "prefix", true, "reason", "needs the bi power"),
                Map.of("address", "/live/trade", "prefix", false, "reason", "bob may not open trade records")));
        assertThat(c.closed(new Principal("ann", List.of()))).hasSize(1);
    }
}
