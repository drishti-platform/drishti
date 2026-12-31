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
import static org.junit.jupiter.api.Assertions.assertFalse;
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

/**
 * Joining Drishti Events: off by default and inert; a signed-in person's ticket through the Events Java client, by key or for the person's
 * ID token (never mixed, the token passed on and never answered); a refusal is a 401, unreachable a 503; the health line names the mode.
 */
@Tag("kernel")
class EventsTicketControllerTest {

    private static final Principal ALICE = new Principal("alice", List.of("trader"));
    private static final String KEY = "events-app-key-0123456789-0123456789";

    /** A minter that records what it was asked and answers as told. */
    private static final class Fake implements EventsTicketController.Minter {
        final List<String> asked = new ArrayList<>();
        RuntimeException fail;

        @Override
        public EventsTickets.Ticket mint(String user, List<String> roles) {
            asked.add("key:" + user + roles);
            if (fail != null) {
                throw fail;
            }
            return new EventsTickets.Ticket("t-1", 1234L);
        }

        @Override
        public EventsTickets.Ticket mintForIdToken(String idToken) {
            asked.add("id:" + idToken);
            if (fail != null) {
                throw fail;
            }
            return new EventsTickets.Ticket("t-2", 5678L);
        }
    }

    private static EventsTicketController.Prober up() {
        return () -> new EventsTickets.Health("connected", "the events server answers (UP)");
    }

    @Test
    void offByDefaultAndWhenHalfConfigured() {
        List<String> asked = new ArrayList<>();
        assertEquals(404, new EventsTicketController(false, "https://events.test", "K", "key", n -> { asked.add(n); return KEY; }, () -> 0)
                .ticket(ALICE, null).getStatusCode().value());
        assertEquals(404, new EventsTicketController(true, "", "K", "key", n -> KEY, () -> 0).ticket(ALICE, null).getStatusCode().value(), "no address");
        assertEquals(404, new EventsTicketController(true, "https://events.test", "K", "key", n -> null, () -> 0).ticket(ALICE, null).getStatusCode().value(),
                "no key in the environment");
        assertEquals(404, new EventsTicketController(true, "https://events.test", "K", "key", n -> "short-key", () -> 0).ticket(ALICE, null)
                .getStatusCode().value(), "a key under 32 characters");
        assertEquals(404, new EventsTicketController(true, "https://events.test", "K", "oidc", n -> KEY, () -> 0).ticket(ALICE, null)
                .getStatusCode().value(), "an unknown sign-in mode does not join (no guess)");
    }

    @Test
    void keyModeMintsForTheSignedInPersonAndIsNeverCached() {
        Fake f = new Fake();
        EventsTicketController c = new EventsTicketController(f, up(), () -> 0, EventsTicketController.KEY);
        ResponseEntity<Map<String, Object>> r = c.ticket(ALICE, null);
        assertEquals(200, r.getStatusCode().value());
        assertEquals("t-1", r.getBody().get("token"));
        assertEquals(1234L, r.getBody().get("expiresAt"));
        assertTrue(r.getHeaders().getCacheControl().contains("no-store"));
        assertEquals(List.of("key:alice[trader]"), f.asked);
        assertEquals(401, c.ticket(null, null).getStatusCode().value());
        assertEquals(401, c.ticket(new Principal("alice", List.of(), "some-app"), null).getStatusCode().value(), "an embedded application is not a person");
        assertEquals(400, c.ticket(ALICE, Map.of("idToken", "id.token.x")).getStatusCode().value(), "key mode takes no ID token (no mixing)");
        assertEquals(1, f.asked.size());
    }

    @Test
    void idTokenModePassesTheTokenOnAndNeverMintsByKey() {
        Fake f = new Fake();
        EventsTicketController c = new EventsTicketController(f, up(), () -> 0, EventsTicketController.ID_TOKEN);
        ResponseEntity<Map<String, Object>> r = c.ticket(ALICE, Map.of("idToken", "header.claims.sig"));
        assertEquals(200, r.getStatusCode().value());
        assertEquals("t-2", r.getBody().get("token"));
        assertFalse(r.getBody().toString().contains("header.claims.sig"), "the ID token is never answered");
        assertEquals(List.of("id:header.claims.sig"), f.asked);
        assertEquals(400, c.ticket(ALICE, null).getStatusCode().value(), "no ID token: refused, never a key ticket");
        assertEquals(400, c.ticket(ALICE, Map.of("idToken", " ")).getStatusCode().value());
        assertEquals(1, f.asked.size());
    }

    @Test
    void aRefusalIs401AndUnreachableIs503() {
        Fake f = new Fake();
        EventsTicketController c = new EventsTicketController(f, up(), () -> 0, EventsTicketController.ID_TOKEN);
        f.fail = new EventsException("ticket", "the identity token is not accepted: the token has expired", false);
        ResponseEntity<Map<String, Object>> refused = c.ticket(ALICE, Map.of("idToken", "a.b.c"));
        assertEquals(401, refused.getStatusCode().value(), "an expired token, a wrong audience or another person: sign in again");
        f.fail = new EventsException("unreachable", "the events server cannot be reached", true);
        ResponseEntity<Map<String, Object>> r = c.ticket(ALICE, Map.of("idToken", "a.b.c"));
        assertEquals(503, r.getStatusCode().value());
        assertTrue(String.valueOf(r.getBody().get("error")).contains("works as before"));
    }

    @Test
    void theHealthLineSaysOffConnectedOrUnreachableAndTheMode() {
        Map<String, Object> off = new EventsTicketController(false, "https://events.test", "K", "key", n -> KEY, () -> 0).line(ALICE);
        assertEquals("off", off.get("state"), "not joined: off, and nothing is asked");
        EventsTicketController byKey = new EventsTicketController(new Fake(), up(), () -> 0, EventsTicketController.KEY);
        assertEquals("connected", byKey.line(ALICE).get("state"));
        assertEquals("key", byKey.line(ALICE).get("signIn"));
        assertTrue(String.valueOf(byKey.line(ALICE).get("words")).contains("application key"));
        EventsTicketController byToken = new EventsTicketController(new Fake(), () -> new EventsTickets.Health("unreachable", "refused"), () -> 0,
                EventsTicketController.ID_TOKEN);
        assertEquals("unreachable", byToken.line(ALICE).get("state"));
        assertEquals("DEGRADED", byToken.line(ALICE).get("status"), "the line carries the Health form");
        assertEquals("UP", byKey.line(ALICE).get("status"));
        assertEquals("id-token", byToken.line(ALICE).get("signIn"));
        assertThrows(org.springframework.web.server.ResponseStatusException.class, () -> byKey.line(null), "no one signed in");
    }
}
