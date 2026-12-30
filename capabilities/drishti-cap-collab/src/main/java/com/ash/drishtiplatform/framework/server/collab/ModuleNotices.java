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
package com.ash.drishtiplatform.framework.server.collab;

import com.ash.drishtiplatform.api.kernel.preview.NoticeContract;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.identity.PreferenceStore;
import com.ash.drishtiplatform.framework.identity.collab.InboxStore;
import com.ash.drishtiplatform.framework.identity.collab.Notice;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Notices a module raises (KV-D1 D1-12, KG-2 fixes 13 and 14): one store, the inbox. {@link #raise} takes the kind from the calling module's own
 * manifest (a module cannot raise another's kind), checks the fields against the kind's declaration (keys and small facts of the declared types,
 * at most 4 KB, never a row value), checks that the person holds one of the kind's {@code requires}, and stores one inbox row of type
 * {@value Notice#MODULE}; a person reads theirs as the live table {@code kernel.notices} ({@link #rows}) and marks only their own
 * ({@link #markRead}). The reader's rights are asked again at read. A cap per module per person per hour refuses a flood ({@code ACT-429}, said
 * once in the log); module notices are kept apart from shares by {@code inbox.keep}. Across nodes the inbox hub polls the store: live on every
 * node only with a shared identity database. Subscriptions ({@link #subscribe}) are user state: a person may turn a kind off.
 */
public final class ModuleNotices implements InboxService.ModuleKinds {

    private static final Logger LOG = LoggerFactory.getLogger(ModuleNotices.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final TypeReference<LinkedHashMap<String, Object>> MAP = new TypeReference<>() {};
    /** The preference namespace and key of a person's subscriptions. */
    static final String NAMESPACE = "notices";
    static final String KEY = "subscriptions";

    /** A kind with the module that declares it. */
    public record Kind(String module, NoticeContract contract) {}

    /** A raise refused, with its code and words. */
    public static final class Refused extends RuntimeException {
        private final String code;

        public Refused(String code, String words) {
            super(words);
            this.code = code;
        }

        public String code() {
            return code;
        }
    }

    private final Supplier<List<Kind>> kinds;
    private final InboxService inbox;
    private final InboxStore store;
    private final Function<String, Principal> people;
    private final PreferenceStore preferences;
    private final Clock clock;
    private final int perHour;
    private final Map<String, int[]> window = new ConcurrentHashMap<>();
    private final Set<String> said = ConcurrentHashMap.newKeySet();

    /**
     * @param kinds       every declared kind (modules' {@code notices:} and the kernel's own)
     * @param people      a person as they are now (null when there is no such person)
     * @param preferences where a person's subscriptions are kept (null: none can be kept)
     * @param perHour     the most notices one module raises to one person in an hour
     */
    public ModuleNotices(Supplier<List<Kind>> kinds, InboxService inbox, InboxStore store, Function<String, Principal> people, PreferenceStore preferences,
            Clock clock, int perHour) {
        this.kinds = kinds;
        this.inbox = inbox;
        this.store = store;
        this.people = people;
        this.preferences = preferences;
        this.clock = clock;
        this.perHour = perHour;
        inbox.kinds(this);
    }

    /** The kind of that id, first declaration wins. */
    public Optional<Kind> kind(String id) {
        for (Kind k : kinds.get()) {
            if (k.contract().id().equals(id)) {
                return Optional.of(k);
            }
        }
        return Optional.empty();
    }

    /**
     * Raises one notice of {@code module}'s kind {@code kind} for {@code to}. Refused ({@code ACT-404}) for a kind no manifest declares,
     * ({@code ACT-403}) for another module's kind, ({@code ACT-422}) for fields the kind does not declare or of the wrong type or over 4 KB, or a
     * person who does not hold the kind's {@code requires}; ({@code ACT-429}) past the hourly cap. A person who turned the kind off gets nothing
     * (answered empty).
     */
    public Optional<Notice> raise(String module, String kind, String to, Map<String, ?> fields) {
        Kind k = kind(kind).orElseThrow(() -> new Refused("ACT-404", "no notice kind " + kind + " is declared"));
        if (!k.module().equals(module)) {
            throw new Refused("ACT-403", "the notice kind " + kind + " belongs to module " + k.module() + ": module " + module + " raises only its own kinds");
        }
        String why = k.contract().problem(fields);
        if (why != null) {
            throw new Refused("ACT-422", why);
        }
        String json;
        try {
            json = JSON.writeValueAsString(fields == null ? Map.of() : fields);
        } catch (IOException e) {
            throw new Refused("ACT-422", "the notice's fields are not plain facts");
        }
        if (json.getBytes(StandardCharsets.UTF_8).length > NoticeContract.MAX_FIELD_BYTES) {
            throw new Refused("ACT-422", "the notice's fields are over " + NoticeContract.MAX_FIELD_BYTES + " bytes");
        }
        Principal p = people.apply(to);
        if (p == null || !holds(p, k.contract().requires())) {
            throw new Refused("ACT-422", "the person may not receive notices of the kind " + kind);
        }
        if (off(to).contains(kind)) {
            return Optional.empty();
        }
        if (!admit(module, to)) {
            if (said.add(module + "|" + to + "|" + hour())) {
                LOG.warn("module {} raised more than {} notices for one person in an hour: the rest of the hour is refused (ACT-429)", module, perHour);
            }
            throw new Refused("ACT-429", "module " + module + " raised more than " + perHour + " notices for this person in an hour");
        }
        Notice n = new Notice(0, to, clock.instant(), Notice.MODULE, module, kind, null, null, null, null, module, null, kind, json);
        return Optional.of(inbox.add(n));
    }

    private synchronized boolean admit(String module, String to) {
        long h = hour();
        int[] w = window.computeIfAbsent(module + "|" + to, x -> new int[] {(int) h, 0});
        if (w[0] != (int) h) {
            w[0] = (int) h;
            w[1] = 0;
        }
        return ++w[1] <= perHour;
    }

    private long hour() {
        return clock.instant().getEpochSecond() / 3600;
    }

    /** The rows of {@code kernel.notices} for the reader: id, kind, title, at, read, fields; only kinds the reader may read now. */
    public List<Map<String, Object>> rows(Principal reader, boolean unreadOnly, int limit, long before) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Notice n : store.list(reader.user(), Notice.MODULE, unreadOnly, Math.max(1, Math.min(limit, 500)), before)) {
            if (!mayRead(reader, n.noticeKind())) {
                continue;
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", n.seq());
            m.put("kind", n.noticeKind());
            m.put("title", title(n.noticeKind()));
            m.put("at", n.at().toString());
            m.put("read", n.readAt() != null);
            m.put("fields", fields(n.fields()));
            m.put("module", n.kind());
            out.add(m);
        }
        return out;
    }

    /** Marks the reader's own notices read (another person's rows are never reached: the user is part of every store call). */
    public int markRead(Principal reader, List<Long> ids, Long upTo) {
        return inbox.markRead(reader.user(), ids, upTo);
    }

    /** Turns a kind on or off for the person (user state, never page content). Answers the kinds now off. */
    public List<String> subscribe(Principal who, String kind, boolean on) {
        if (kind(kind).isEmpty() || !mayRead(who, kind)) {
            throw new Refused("ACT-404", "no notice kind " + kind + " is offered to you");
        }
        if (preferences == null) {
            throw new Refused("ACT-503", "subscriptions cannot be kept on this server");
        }
        Set<String> off = new LinkedHashSet<>(off(who.user()));
        if (on) {
            off.remove(kind);
        } else {
            off.add(kind);
        }
        preferences.put(who.user(), NAMESPACE, KEY, JSON.valueToTree(Map.of("off", List.copyOf(off))));
        return List.copyOf(off);
    }

    /** The kinds the person turned off. */
    public Set<String> off(String user) {
        if (preferences == null) {
            return Set.of();
        }
        Set<String> out = new LinkedHashSet<>();
        preferences.get(user, NAMESPACE, KEY).map(n -> n.path("off")).filter(JsonNode::isArray).ifPresent(a -> a.forEach(x -> out.add(x.asText())));
        return out;
    }

    @Override
    public String title(String kind) {
        return kind(kind).map(k -> k.contract().title()).orElse(kind);
    }

    @Override
    public boolean mayRead(Principal reader, String kind) {
        return kind(kind).map(k -> holds(reader, k.contract().requires())).orElse(false);
    }

    static boolean holds(Principal p, List<String> roles) {
        return roles.isEmpty() || p.roles().contains("*") || roles.stream().anyMatch(p.roles()::contains);
    }

    private static Map<String, Object> fields(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            return JSON.readValue(json, MAP);
        } catch (IOException e) {
            return Map.of();
        }
    }

    /** How long the hourly cap's window is (for the guide). */
    public static Duration window() {
        return Duration.ofHours(1);
    }

    /** When the cap's current window began. */
    Instant windowStart() {
        return Instant.ofEpochSecond(hour() * 3600);
    }
}
