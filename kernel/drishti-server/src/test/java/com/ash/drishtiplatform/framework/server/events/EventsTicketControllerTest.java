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
package com.ash.drishtiplatform.framework.server.events;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.events.client.EventsException;
import com.ash.drishtiplatform.events.client.EventsTickets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

/** Joining Drishti Events: off by default and inert; a signed-in person's ticket through the Events Java client; unreachable is a 503. */
@Tag("kernel")
class EventsTicketControllerTest {

    private static final Principal ALICE = new Principal("alice", List.of("trader"));

    @Test
    void offByDefaultAndWhenHalfConfigured() {
        List<String> asked = new ArrayList<>();
        assertEquals(404, new EventsTicketController(false, "https://events.test", "K", n -> { asked.add(n); return "key"; }, () -> 0).ticket(ALICE)
                .getStatusCode().value());
        assertEquals(404, new EventsTicketController(true, "", "K", n -> "key", () -> 0).ticket(ALICE).getStatusCode().value(), "no address");
        assertEquals(404, new EventsTicketController(true, "https://events.test", "K", n -> null, () -> 0).ticket(ALICE).getStatusCode().value(),
                "no key in the environment");
    }

    @Test
    void aSignedInPersonGetsATicketThatIsNeverCached() {
        List<String> who = new ArrayList<>();
        EventsTicketController c = new EventsTicketController((user, roles) -> {
            who.add(user + roles);
            return new EventsTickets.Ticket("t-1", 1234L);
        }, () -> new EventsTickets.Health("connected", "up"), () -> 0);
        ResponseEntity<Map<String, Object>> r = c.ticket(ALICE);
        assertEquals(200, r.getStatusCode().value());
        assertEquals("t-1", r.getBody().get("token"));
        assertEquals(1234L, r.getBody().get("expiresAt"));
        assertTrue(r.getHeaders().getCacheControl().contains("no-store"));
        assertEquals(List.of("alice[trader]"), who);
        assertEquals(401, c.ticket(null).getStatusCode().value());
        assertEquals(401, c.ticket(new Principal("alice", List.of(), "some-app")).getStatusCode().value(), "an embedded application is not a person");
    }

    @Test
    void anUnreachableEventsServerIsA503() {
        EventsTicketController c = new EventsTicketController((user, roles) -> {
            throw new EventsException("unreachable", "the events server cannot be reached", true);
        }, () -> new EventsTickets.Health("unreachable", "the events server cannot be reached: refused"), () -> 0);
        ResponseEntity<Map<String, Object>> r = c.ticket(ALICE);
        assertEquals(503, r.getStatusCode().value());
        assertTrue(String.valueOf(r.getBody().get("error")).contains("works as before"));
    }

    @Test
    void theHealthLineSaysOffConnectedOrUnreachable() {
        assertEquals("off", new EventsTicketController(false, "https://events.test", "K", n -> "key", () -> 0).health(ALICE).get("state"),
                "not joined: off, and nothing is asked");
        EventsTicketController up = new EventsTicketController((u, r) -> null, () -> new EventsTickets.Health("connected", "the events server answers (UP)"), () -> 0);
        assertEquals("connected", up.health(ALICE).get("state"));
        EventsTicketController down = new EventsTicketController((u, r) -> null, () -> new EventsTickets.Health("unreachable", "refused"), () -> 0);
        assertEquals(Map.of("state", "unreachable", "words", "refused", "url", "test"), down.health(ALICE));
        assertThrows(org.springframework.web.server.ResponseStatusException.class, () -> up.health(null), "no one signed in");
    }
}
