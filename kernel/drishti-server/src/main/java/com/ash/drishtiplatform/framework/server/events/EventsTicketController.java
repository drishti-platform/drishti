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

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.events.client.EventsException;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.events.client.EventsTickets;
import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.LongSupplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RestController;

/**
 * Joining Drishti Events (docs/guides/ADMIN_GUIDE.md "Drishti Events"): {@code POST /api/v1/events/ticket} mints, through the Events Java
 * client, a five-minute ticket for the signed-in person, which the console hands to that person's page so it can sign in to the Events
 * server. Off by default ({@code drishti.events.client.enabled=false}): then the address answers 404 and nothing is ever sent anywhere.
 * The application key is read from the environment variable that {@code drishti.events.client.key-env} names; it is never logged.
 * An unreachable Events server answers 503 within two seconds and is logged at most once a minute.
 */
@RestController
public class EventsTicketController {

    private static final Logger LOG = LoggerFactory.getLogger(EventsTicketController.class);
    private static final long LOG_PAUSE_MS = 60_000;

    /** Mints a ticket: (user, roles) to the ticket, or an EventsException. */
    interface Minter {
        EventsTickets.Ticket mint(String user, List<String> roles);
    }

    /** Whether the Events server answers (the Java client's health). */
    interface Prober {
        EventsTickets.Health health();
    }

    private final boolean enabled;
    private final String url;
    private final Minter minter;
    private final Prober prober;
    private final LongSupplier clock;
    private Entitlements entitlements;
    private volatile long loggedAt;

    @Autowired
    public EventsTicketController(@Value("${drishti.events.client.enabled:false}") boolean enabled, @Value("${drishti.events.client.url:}") String url,
            @Value("${drishti.events.client.key-env:DRISHTI_EVENTS_APP_KEY}") String keyEnv) {
        this(enabled, url, keyEnv, System::getenv, System::currentTimeMillis);
    }

    EventsTicketController(boolean enabled, String url, String keyEnv, Function<String, String> env, LongSupplier clock) {
        String key = keyEnv == null || keyEnv.isBlank() ? null : env.apply(keyEnv);
        this.enabled = enabled && !url.isBlank() && key != null && !key.isBlank();
        this.url = url;
        this.clock = clock;
        if (enabled && !this.enabled) {
            LOG.warn("Drishti Events: drishti.events.client.enabled is true but {}; tickets are off",
                    url.isBlank() ? "drishti.events.client.url is empty" : "the variable " + keyEnv + " is not set");
        }
        EventsTickets tickets = this.enabled ? new EventsTickets(URI.create(url), key) : null;
        this.minter = tickets == null ? null : (user, roles) -> tickets.mint(user, roles, List.of());
        this.prober = tickets == null ? null : tickets::health;
    }

    EventsTicketController(Minter minter, Prober prober, LongSupplier clock) {
        this.enabled = true;
        this.url = "test";
        this.minter = minter;
        this.prober = prober;
        this.clock = clock;
    }

    /** @param entitlements who is an administrator (for the health line) */
    @Autowired
    void entitlements(Entitlements entitlements) {
        this.entitlements = entitlements;
    }

    /**
     * The Events line of Admin, Health (administrators): {@code off} while this instance has not joined, else what the Events Java client
     * finds: {@code connected} or {@code unreachable}, with the reason in words. Answers within about two seconds.
     * @param p the signed-in administrator
     * @return {state, words, url}
     */
    @GetMapping("/api/v1/admin/events")
    public Map<String, Object> health(@RequestAttribute(name = Principal.ATTRIBUTE, required = false) Principal p) {
        if (p == null) {
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.UNAUTHORIZED);
        }
        if (entitlements != null) {
            entitlements.requireAdmin(p);       // DRS forbidden for anyone else
        }
        if (!enabled) {
            return Map.of("state", "off", "words", "this instance has not joined Drishti Events", "url", "");
        }
        EventsTickets.Health h = prober.health();
        return Map.of("state", h.state(), "words", h.words(), "url", url);
    }

    /**
     * @param p the signed-in person
     * @return {token, expiresAt}; 404 when the instance has not joined; 401 for no one signed in; 503 when the Events server cannot mint
     */
    @PostMapping("/api/v1/events/ticket")
    public ResponseEntity<Map<String, Object>> ticket(@RequestAttribute(name = Principal.ATTRIBUTE, required = false) Principal p) {
        if (!enabled) {
            return ResponseEntity.status(404).body(Map.of("error", "this instance has not joined Drishti Events"));
        }
        if (p == null || p.user() == null || p.user().isBlank() || p.embedApp() != null) {
            return ResponseEntity.status(401).body(Map.of("error", "a signed-in person is required"));
        }
        try {
            EventsTickets.Ticket t = minter.mint(p.user(), p.roles() == null ? List.of() : p.roles());
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Map.of("token", t.token(), "expiresAt", t.expiresAt()));
        } catch (EventsException e) {
            long now = clock.getAsLong();
            if (now - loggedAt > LOG_PAUSE_MS) {
                loggedAt = now;
                LOG.warn("Drishti Events: no ticket from {}: {} (said at most once a minute)", url, e.getMessage());
            }
            return ResponseEntity.status(503).body(Map.of("error", "Drishti Events cannot be reached; the console works as before"));
        }
    }
}
