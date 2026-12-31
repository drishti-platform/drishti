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

import com.ash.drishtiplatform.api.engine.Health;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.api.lifecycle.HealthView;
import com.ash.drishtiplatform.events.client.EventsException;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.events.client.EventsTickets;
import com.ash.drishtiplatform.framework.common.Branding;
import java.net.URI;
import java.time.Instant;
import java.util.LinkedHashMap;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Joining Drishti Events (docs/guides/ADMIN_GUIDE.md "Drishti Events"): {@code POST /api/v1/events/ticket} mints, through the Events Java
 * client, a short ticket for the signed-in person, which the console hands to that person's page so it can sign in to the Events server.
 * Off by default ({@code drishti.events.client.enabled=false}): then the address answers 404 and nothing is ever sent anywhere.
 * The application key is read from the environment variable that {@code drishti.events.client.key-env} names; it is never logged.
 * <p>{@code drishti.events.client.sign-in} says how: {@code key} (the server names the person; the Events application has
 * {@code require-id-token: false}) or {@code id-token} (the console posts the person's ID token, which goes on server to server and the
 * Events server takes the person from it; the application has {@code require-id-token: true}). The two never mix: in {@code id-token}
 * mode a request without an ID token is refused (400), in {@code key} mode a request with one is refused (400), and the health line says
 * which mode is on. The ID token is never logged or answered. A refusal of the Events server answers 401 (the console shows Events off);
 * an unreachable Events server answers 503 within two seconds and is logged at most once a minute.
 */
@RestController
public class EventsTicketController {

    private static final Logger LOG = LoggerFactory.getLogger(EventsTicketController.class);
    private static final long LOG_PAUSE_MS = 60_000;

    /** Mints a ticket: (user, roles) or an ID token to the ticket, or an EventsException. */
    interface Minter {
        EventsTickets.Ticket mint(String user, List<String> roles);

        EventsTickets.Ticket mintForIdToken(String idToken);
    }

    /** The key sign-in. */
    static final String KEY = "key";
    /** The ID-token sign-in. */
    static final String ID_TOKEN = "id-token";

    /** Whether the Events server answers (the Java client's health). */
    interface Prober {
        EventsTickets.Health health();
    }

    private final boolean enabled;
    private final String signIn;
    private final String url;
    private final Minter minter;
    private final Prober prober;
    private final LongSupplier clock;
    private Entitlements entitlements;
    private volatile long loggedAt;

    @Autowired
    public EventsTicketController(@Value("${drishti.events.client.enabled:false}") boolean enabled, @Value("${drishti.events.client.url:}") String url,
            @Value("${drishti.events.client.key-env:DRISHTI_EVENTS_APP_KEY}") String keyEnv,
            @Value("${drishti.events.client.sign-in:key}") String signIn) {
        this(enabled, url, keyEnv, signIn, System::getenv, System::currentTimeMillis);
    }

    EventsTicketController(boolean enabled, String url, String keyEnv, String signIn, Function<String, String> env, LongSupplier clock) {
        String key = keyEnv == null || keyEnv.isBlank() ? null : env.apply(keyEnv);
        String mode = signIn == null ? "" : signIn.trim().toLowerCase(java.util.Locale.ROOT);
        boolean goodMode = KEY.equals(mode) || ID_TOKEN.equals(mode);
        boolean goodKey = key != null && key.length() >= 32;
        this.enabled = enabled && !url.isBlank() && goodKey && goodMode;
        this.signIn = goodMode ? mode : KEY;
        this.url = url;
        this.clock = clock;
        if (enabled && !this.enabled) {
            LOG.warn("Drishti Events: drishti.events.client.enabled is true but {}; tickets are off",
                    url.isBlank() ? "drishti.events.client.url is empty"
                            : !goodMode ? "drishti.events.client.sign-in is neither key nor id-token"
                            : key == null || key.isBlank() ? "the variable " + keyEnv + " is not set"
                            : "the key in the variable " + keyEnv + " is shorter than 32 characters");
        }
        EventsTickets tickets = this.enabled ? new EventsTickets(URI.create(url), key) : null;
        this.minter = tickets == null ? null : new Minter() {
            @Override
            public EventsTickets.Ticket mint(String user, List<String> roles) {
                return tickets.mint(user, roles, List.of());
            }

            @Override
            public EventsTickets.Ticket mintForIdToken(String idToken) {
                return tickets.mintForIdToken(idToken);
            }
        };
        this.prober = tickets == null ? null : tickets::health;
    }

    EventsTicketController(Minter minter, Prober prober, LongSupplier clock, String signIn) {
        this.enabled = true;
        this.signIn = signIn;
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
     * finds: {@code connected} or {@code unreachable}, with the reason in words, and the line's {@link Health} in its one JSON form
     * ({@code status}, {@code reasons}, {@code checkedAt}). Answers within about two seconds.
     * @param p the signed-in administrator
     * @return {state, words, url, signIn, status, reasons, checkedAt}
     */
    @GetMapping("/api/v1/admin/events")
    public Map<String, Object> line(@RequestAttribute(name = Principal.ATTRIBUTE, required = false) Principal p) {
        if (p == null) {
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.UNAUTHORIZED);
        }
        if (entitlements != null) {
            entitlements.requireAdmin(p);       // DRS forbidden for anyone else
        }
        if (!enabled) {
            String words = "this instance has not joined " + events();
            return line("off", words, "", Health.up(Instant.ofEpochMilli(clock.getAsLong())));
        }
        EventsTickets.Health found = prober.health();
        Instant at = Instant.ofEpochMilli(clock.getAsLong());
        String words = found.words() + "; tickets by " + (ID_TOKEN.equals(signIn) ? "the person's ID token" : "the application key");
        // the console works without the Events server, so an unreachable one degrades this line and nothing more
        return line(found.state(), words, url, "connected".equals(found.state()) ? Health.up(at) : Health.degraded(at, found.words()));
    }

    private Map<String, Object> line(String state, String words, String address, Health health) {
        Map<String, Object> out = new LinkedHashMap<>(HealthView.of(health));
        out.put("state", state);
        out.put("words", words);
        out.put("url", address);
        out.put("signIn", signIn);
        return out;
    }

    /** The events server by the product's name. */
    private static String events() {
        return Branding.current().feature("Events");
    }

    /**
     * @param p the signed-in person
     * @return {token, expiresAt}; 404 when the instance has not joined; 401 for no one signed in; 503 when the Events server cannot mint
     */
    @PostMapping("/api/v1/events/ticket")
    public ResponseEntity<Map<String, Object>> ticket(@RequestAttribute(name = Principal.ATTRIBUTE, required = false) Principal p,
            @RequestBody(required = false) Map<String, Object> body) {
        if (!enabled) {
            return ResponseEntity.status(404).body(Map.of("error", "this instance has not joined " + events()));
        }
        if (p == null || p.user() == null || p.user().isBlank() || p.embedApp() != null) {
            return ResponseEntity.status(401).body(Map.of("error", "a signed-in person is required"));
        }
        Object given = body == null ? null : body.get("idToken");
        String idToken = given instanceof String s && !s.isBlank() ? s : null;
        if (ID_TOKEN.equals(signIn) && idToken == null) {
            return ResponseEntity.status(400).body(Map.of("error", "this instance gets Events tickets only for the person's ID token"));
        }
        if (KEY.equals(signIn) && given != null) {
            return ResponseEntity.status(400).body(Map.of("error", "this instance mints Events tickets with its key; set drishti.events.client.sign-in: id-token"));
        }
        try {
            EventsTickets.Ticket t = idToken != null ? minter.mintForIdToken(idToken) : minter.mint(p.user(), p.roles() == null ? List.of() : p.roles());
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Map.of("token", t.token(), "expiresAt", t.expiresAt()));
        } catch (EventsException e) {
            if (!e.retry()) {
                return ResponseEntity.status(401).body(Map.of("error", events() + " did not accept the sign-in"));
            }
            long now = clock.getAsLong();
            if (now - loggedAt > LOG_PAUSE_MS) {
                loggedAt = now;
                LOG.warn("Drishti Events: no ticket from {}: {} (said at most once a minute)", url, e.getMessage());
            }
            return ResponseEntity.status(503).body(Map.of("error", events() + " cannot be reached; the console works as before"));
        }
    }
}
