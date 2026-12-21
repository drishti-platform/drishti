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
package com.ash.drishtiplatform.framework.server.analytics.host.mq;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.server.analytics.host.query.GenerationBus;
import com.ash.drishtiplatform.framework.server.model.mq.ModelCatalog;
import com.ash.drishtiplatform.framework.server.model.mq.ModelQuery;
import com.ash.drishtiplatform.framework.server.model.mq.ModelView;
import com.ash.drishtiplatform.framework.server.model.mq.MqBound;
import com.ash.drishtiplatform.framework.server.model.mq.MqException;
import com.ash.drishtiplatform.framework.server.model.mq.MqProperties;
import com.ash.drishtiplatform.framework.server.shard.ShardDirectory;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Standing queries (docs/architecture/ARCHITECTURE.md §28 section 4.6, ARCHITECTURE.md §28 › The model layer: the specification of wave W1, section 5.8): a model query asked once answers; subscribed, it is kept
 * current. Wave B: <b>pushed</b>, not polled: the {@link GenerationBus} tells which model's data moved (a live batch with its rows, a load, a refresh, a
 * history sample) and only the subscriptions on that model are evaluated. Subscriptions are grouped by <b>(plan hash, security signature)</b>
 * ({@link StandingQueryRegistry}): one evaluation per group however many subscribers share it (500 viewers of one report with 5 signatures are 5
 * evaluations per visual), each delivering to its own throttled, latest-wins mailbox. A group is kept current by its {@link Maintainer} (by difference, the
 * touched groups asked again, the whole question, or on the tick) within a per-model <b>maintenance budget</b>: past it the model's groups degrade to tick
 * mode and say {@code tick}. An evaluation that overruns its throttle three times doubles it ({@code throttled}). Caps: {@code DRS-9181}, {@code DRS-9182}; a
 * past as-of never changes ({@code DRS-9183}). A security change of the owner (roles, {@code user.*}) changes the signature: the group is re-planned, never
 * patched. Thread-safe.
 */
public final class StandingQueries implements AutoCloseable {

    /** What a delivery carries: the rows, the difference from the last delivery, or the one value (an alert). */
    public static final Set<String> DELIVERIES = Set.of("rows", "diff", "value");

    /** An event for a stream: {@code answer} or {@code status} with its body. */
    public record Event(String name, Map<String, Object> data) {}

    /** What the standing queries need of the models: a reader's binding, the data's generation, a live table's generation (the catalogue in the server). */
    public interface Models {
        MqBound bind(Principal p, String model);

        long generation(Principal p, ModelView v);

        long liveGeneration(String key, String table);

        /** The catalogue as the standing queries' models. */
        static Models of(ModelCatalog c) {
            return new Models() {
                @Override
                public MqBound bind(Principal p, String model) {
                    return c.bind(p, model);
                }

                @Override
                public long generation(Principal p, ModelView v) {
                    return c.generation(p, v);
                }

                @Override
                public long liveGeneration(String key, String table) {
                    return c.liveGeneration(key, table);
                }
            };
        }
    }

    private final Models catalog;
    private final MqService mq;
    private final MqProperties props;
    private final Clock clock;
    private final Map<String, Sub> subs = new ConcurrentHashMap<>();
    private final StandingQueryRegistry registry;
    private final ReentrantLock signal = new ReentrantLock();
    private final Condition moved = signal.newCondition();
    private volatile AutoCloseable listening;
    private final StandingStreams streams = new StandingStreams();
    /** Guards a subscription's count of readers against its closing (share, end, idle close). */
    private final Object sharing = new Object();

    /** One subscription: its owner and query, how it is delivered, and what it delivered last. */
    static final class Sub {
        final String id;
        final Principal owner;
        final ModelQuery query;
        final String deliver;
        final ReentrantLock lock = new ReentrantLock();
        volatile Duration throttle;
        volatile Instant lastSent = Instant.EPOCH;
        volatile Instant lastRead;
        volatile StandingQueryRegistry.Group group;
        volatile List<List<Object>> delivered = List.of();
        volatile long seen;
        volatile long sentGeneration;
        volatile String failure;
        /** The readers that asked this very question (the same person with the same roles, query and delivery): closed when the last one ends it. */
        final java.util.concurrent.atomic.AtomicInteger refs = new java.util.concurrent.atomic.AtomicInteger(1);

        Sub(String id, Principal owner, ModelQuery query, String deliver, Duration throttle, Instant now) {
            this.id = id;
            this.owner = owner;
            this.query = query;
            this.deliver = deliver;
            this.throttle = throttle;
            this.lastRead = now;
        }
    }

    public StandingQueries(ModelCatalog catalog, MqService mq, MqProperties props, Clock clock) {
        this(Models.of(catalog), mq, props, clock);
    }

    public StandingQueries(Models catalog, MqService mq, MqProperties props, Clock clock) {
        this.catalog = catalog;
        this.mq = mq;
        this.props = props;
        this.clock = clock;
        this.registry = new StandingQueryRegistry(catalog, mq, props, clock, this::wake);
    }

    /** Listens to the generation bus: every notice for a model with subscriptions schedules their groups (push). */
    public void attach(GenerationBus bus) {
        AutoCloseable old = listening;
        listening = bus.listen(registry::onNotice);
        if (old != null) {
            try {
                old.close();
            } catch (Exception ignored) {
                // a listener handle's close cannot fail
            }
        }
    }

    /** The open streams (one per person's live channel). */
    public StandingStreams streams() {
        return streams;
    }

    StandingQueryRegistry registry() {
        return registry;
    }

    /** The live subscriptions on a model (one entry each, for the model's Used by). */
    public List<Map<String, Object>> on(java.util.function.Predicate<String> names) {
        return subs.values().stream().filter(s -> names.test(s.query.model()))
                .map(s -> Map.<String, Object>of("kind", "subscription", "id", s.id, "title", "live query (" + s.deliver + ")", "status", state(s), "owner", s.owner.user())).toList();
    }

    // ---- several Java nodes (wave B, section 6.5) --------------------------------------------------------------------

    /** A subscription held on another node (its owner of the model's shard): kept here so that it is held again when that node is lost. */
    private record Remote(String id, Principal owner, ModelQuery query, Duration throttle, String deliver, String node, String modelKey) {}

    private volatile ShardDirectory directory;
    private volatile Map<String, ShardPeer> peers = Map.of();
    private final Map<String, Remote> remotes = new ConcurrentHashMap<>();

    /** Joins a site of several Java nodes: subscriptions on a model whose shard another node owns are held there (sticky by shard). */
    public void cluster(ShardDirectory dir, Map<String, ShardPeer> others) {
        this.directory = dir;
        this.peers = Map.copyOf(others);
    }

    /** Subscribes the caller to a query: the first answer and the cursor it is at (the group's, when another reader of the same signature holds it already). */
    public Map<String, Object> subscribe(Principal p, ModelQuery q, Duration throttle, String deliver) {
        Map<String, Object> shared = directory == null ? shared(p, q, throttle, deliver) : null;
        return shared != null ? shared : subscribe(p, q, throttle, deliver, StandingId.next(node));
    }

    /**
     * The same question asked again by the same person (same roles, query and delivery: two visuals of one page, a page open in two tabs): their
     * subscription, counted once more, with its current answer; null when they hold none. The rights are checked again (the model is bound as
     * the caller). A {@code diff} is never shared: each reader's difference is from what it was sent.
     */
    private Map<String, Object> shared(Principal p, ModelQuery q, Duration throttle, String deliver) {
        if ("diff".equals(deliver) || !DELIVERIES.contains(deliver)) {
            return null;
        }
        catalog.bind(p, q.model());
        Sub s;
        synchronized (sharing) {
            s = subs.values().stream().filter(x -> x.deliver.equals(deliver) && x.group != null && sameRights(x.owner, p) && x.query.equals(q)).findFirst().orElse(null);
            if (s == null) {
                return null;
            }
            s.refs.incrementAndGet();
            s.lastRead = clock.instant();
        }
        Duration t = throttle == null || throttle.compareTo(props.minThrottle()) < 0 ? props.minThrottle() : throttle;
        if (t.compareTo(s.throttle) < 0) {
            s.throttle = t;                                                     // the quickest reader's pace
        }
        StandingQueryRegistry.Group g = s.group;
        StandingQueryRegistry.Snapshot snap = g.snapshot();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("subscription", s.id);
        out.put("throttle", s.throttle.toMillis() + "ms");
        out.put("deliver", deliver);
        out.put("answer", snap.body());
        out.put("cursor", cursor(snap.generation()));
        out.put("group", g.id());
        out.put("mode", g.mode());
        out.put("subscribers", g.members());
        out.put("readers", s.refs.get());
        return out;
    }

    private volatile String node;

    /** The name of this node on a cluster (its subscriptions' ids name it, so any node relays their stream from here); null off a cluster. */
    public void node(String name) {
        this.node = name;
    }

    /**
     * As {@link #subscribe(Principal, ModelQuery, Duration, String)} under a given id: a node that forwards a subscription to the shard's owner keeps its id,
     * so the subscription is the same one when it is held again elsewhere. On a site of several nodes, a model whose shard another node owns is held there.
     */
    public Map<String, Object> subscribe(Principal p, ModelQuery q, Duration throttle, String deliver, String id) {
        ShardDirectory dir = directory;
        if (dir != null) {
            String key = catalog.bind(p, q.model()).view().key();
            String owner = dir.owner(key);
            if (!owner.equals(dir.self())) {
                ShardPeer peer = peers.get(owner);
                if (peer == null || !peer.alive()) {
                    throw new DrishtiException(com.ash.drishtiplatform.api.error.ErrorCode.SQ_OWNER_UNREACHABLE, "the node that holds this model's standing queries (" + owner
                            + ") cannot be reached: try again");
                }
                Map<String, Object> out = peer.subscribe(p, q, throttle, deliver, id);
                remotes.put(id, new Remote(id, p, q, throttle, deliver, owner, key));
                Map<String, Object> m = new LinkedHashMap<>(out);
                m.put("node", owner);
                return m;
            }
        }
        return subscribeHere(p, q, throttle, deliver, id);
    }

    private Map<String, Object> subscribeHere(Principal p, ModelQuery q, Duration throttle, String deliver, String id) {
        sweep();
        if (!DELIVERIES.contains(deliver)) {
            throw new MqException(MqException.Problem.of("DRS-9150", "deliver", "deliver is rows, diff or value"));
        }
        MqBound b = catalog.bind(p, q.model());
        if (q.time().asOf() != null && b.context().today() != null && q.time().asOf().isBefore(b.context().today())) {
            throw new MqException(new MqException.Problem("DRS-9183", "time.as-of", "an answer as of " + q.time().asOf() + " never changes: ask it once instead of subscribing",
                    Map.of("remove", "time.as-of")));
        }
        if (subs.size() >= props.maxSubscriptions()) {
            throw new MqException(MqException.Problem.of("DRS-9181", "", "the server holds " + props.maxSubscriptions() + " standing queries already (drishti.model.mq.max-subscriptions)"));
        }
        long mine = subs.values().stream().filter(s -> s.owner.user().equals(p.user())).count();
        if (mine >= props.maxSubscriptionsPerUser()) {
            throw new MqException(MqException.Problem.of("DRS-9182", "", "you hold " + mine + " standing queries already (drishti.model.mq.max-subscriptions-per-user): close one"));
        }
        Duration t = throttle == null || throttle.compareTo(props.minThrottle()) < 0 ? props.minThrottle() : throttle;
        Sub s = new Sub(id, p, q, deliver, t, clock.instant());
        StandingQueryRegistry.Group g = registry.join(p, b, q, s.id, t);
        s.group = g;
        StandingQueryRegistry.Snapshot snap = g.snapshot();
        s.delivered = snap.rows();
        s.seen = snap.version();
        s.sentGeneration = snap.generation();
        s.lastSent = clock.instant();
        subs.put(s.id, s);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("subscription", s.id);
        out.put("throttle", t.toMillis() + "ms");
        out.put("deliver", deliver);
        out.put("answer", snap.body());
        out.put("cursor", cursor(snap.generation()));
        out.put("group", g.id());
        out.put("mode", g.mode());
        out.put("subscribers", g.members());
        return out;
    }

    static String cursor(long g) {
        return "g-" + g;
    }

    /** Ends a subscription of the caller (DRS-9180 when they hold none of that id). */
    public void unsubscribe(Principal p, String id) {
        Remote r = remotes.get(id);
        if (r != null && r.owner().user().equals(p.user())) {
            remotes.remove(id);
            ShardPeer peer = peers.get(r.node());
            if (peer != null && peer.alive()) {
                peer.unsubscribe(p, id);
            }
            return;
        }
        Sub s = subs.get(id);
        if (s == null || !s.owner.user().equals(p.user())) {
            throw new MqException(MqException.Problem.of("DRS-9180", "", "you hold no standing query '" + id + "'"));
        }
        synchronized (sharing) {
            if (s.refs.decrementAndGet() > 0) {
                return;                                                         // another reader of the same question still follows it
            }
            subs.remove(id);
        }
        streams.forget(id);
        registry.leave(s.group, id);
    }

    /** Which of {@code ids} the caller holds (theirs, with the roles they have now) and why each other one is refused ({@code DRS-9180}). */
    public record Held(List<String> ids, List<Map<String, Object>> gone) {}

    /**
     * The caller's subscriptions among {@code ids}, and the others refused in words. With {@code recheck} each held one's model is bound again as
     * its owner: one the person may no longer read (the model withdrawn, a role taken from its readers) is closed and refused with the reason.
     */
    public Held held(Principal p, List<String> ids, boolean recheck) {
        List<String> ok = new ArrayList<>();
        List<Map<String, Object>> gone = new ArrayList<>();
        Map<String, String> refused = new java.util.HashMap<>();          // model -> the reason, one bind per model
        for (String id : ids) {
            Sub s = subs.get(id);
            Remote r = remotes.get(id);
            if (r != null && sameRights(r.owner(), p)) {
                ok.add(id);
                continue;
            }
            if (s == null || !sameRights(s.owner, p)) {
                gone.add(goneOf(id, "DRS-9180", "you hold no standing query '" + id + "' (it was closed, or your rights changed): subscribe again"));
                continue;
            }
            if (recheck) {
                String why = refused.computeIfAbsent(s.query.model(), m -> {
                    try {
                        catalog.bind(s.owner, m);
                        return "";
                    } catch (DrishtiException e) {
                        return e.errorCode().code() + "\u0000" + e.getMessage();
                    }
                });
                if (!why.isEmpty()) {
                    int at = why.indexOf('\u0000');
                    synchronized (sharing) {
                        subs.remove(id);
                    }
                    streams.forget(id);
                    registry.leave(s.group, id);
                    gone.add(goneOf(id, why.substring(0, at), why.substring(at + 1)));
                    continue;
                }
            }
            ok.add(id);
        }
        return new Held(List.copyOf(ok), List.copyOf(gone));
    }

    private static Map<String, Object> goneOf(String id, String code, String detail) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("subscription", id);
        m.put("code", code);
        m.put("detail", detail);
        return m;
    }

    /** The next delivery of each of {@code ids} is its current answer, whole (a stream opened again after a break, or a reader that joined). */
    public void fresh(java.util.Collection<String> ids) {
        for (String id : ids) {
            Sub s = subs.get(id);
            if (s == null) {
                continue;
            }
            s.lock.lock();
            try {
                s.seen = Long.MIN_VALUE;
                s.lastSent = Instant.EPOCH;
                s.sentGeneration = Long.MIN_VALUE;
                s.delivered = List.of();
                s.failure = null;
            } finally {
                s.lock.unlock();
            }
        }
        wake();
    }

    /** Wakes the streams (one was given more subscriptions). */
    public void nudge() {
        wake();
    }

    /** The caller's subscriptions among {@code ids} (all of theirs when empty); DRS-9180 for an id that is not theirs. */
    public List<String> mine(Principal p, List<String> ids) {
        if (ids.isEmpty()) {
            List<String> all = new ArrayList<>(subs.values().stream().filter(s -> sameRights(s.owner, p)).map(s -> s.id).toList());
            remotes.values().stream().filter(r -> sameRights(r.owner(), p)).forEach(r -> all.add(r.id()));
            return all;
        }
        for (String id : ids) {
            Sub s = subs.get(id);
            Remote r = remotes.get(id);
            if (r != null && sameRights(r.owner(), p)) {
                continue;
            }
            if (s == null || !sameRights(s.owner, p)) {
                throw new MqException(MqException.Problem.of("DRS-9180", "ids", "you hold no standing query '" + id + "'"));
            }
        }
        return List.copyOf(ids);
    }

    /** The person with the roles they had when they subscribed: a subscription is computed with those, so after a change of roles it is not read again (it closes when idle). */
    static boolean sameRights(Principal owner, Principal p) {
        return owner.user().equals(p.user()) && Set.copyOf(owner.roles()).equals(Set.copyOf(p.roles()));
    }

    /**
     * The deliveries now due to the given subscriptions: each whose group moved on since it last delivered and whose throttle has passed gives an
     * {@code answer} (rows, the difference, or the value); one whose group failed gives a {@code status}. Nothing is evaluated here: the groups are kept
     * current by the bus. Ids no longer held are skipped.
     */
    public List<Event> poll(List<String> ids) {
        List<Event> out = new ArrayList<>(remote(ids, false));
        Instant now = clock.instant();
        for (String id : ids) {
            Sub s = subs.get(id);
            if (s == null) {
                continue;
            }
            s.lastRead = now;
            if (!s.lock.tryLock()) {
                continue;
            }
            try {
                Event e = deliver(s, now);
                if (e != null) {
                    out.add(e);
                }
            } finally {
                s.lock.unlock();
            }
        }
        return out;
    }

    /** As {@link #poll}, waiting up to {@code millis} for a delivery (a stream's loop: woken by the groups it reads, never by a timer of generations). */
    public List<Event> await(List<String> ids, long millis) throws InterruptedException {
        return await(() -> ids, millis);
    }

    /** As {@link #await(List, long)} over a set that may change while it waits (an open stream's subscriptions: read again at each wake). */
    public List<Event> await(java.util.function.Supplier<List<String>> current, long millis) throws InterruptedException {
        long until = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(millis);
        while (true) {
            List<String> ids = current.get();
            List<Event> out = poll(ids);
            long left = until - System.nanoTime();
            if (!out.isEmpty() || left <= 0) {
                return out;
            }
            long wait = Math.min(left, TimeUnit.MILLISECONDS.toNanos(Math.max(5, nextDue(ids))));
            signal.lock();
            try {
                moved.awaitNanos(wait);
            } finally {
                signal.unlock();
            }
        }
    }

    /** The milliseconds until a moved subscription's throttle lets it deliver (a long wait when none moved). */
    private long nextDue(List<String> ids) {
        long best = props.poll().toMillis() * 10;
        Instant now = clock.instant();
        for (String id : ids) {
            Sub s = subs.get(id);
            if (s != null && s.group != null && s.group.version() > s.seen) {
                best = Math.min(best, Math.max(1, Duration.between(now, s.lastSent.plus(s.throttle)).toMillis()));
            }
        }
        return best;
    }

    private void wake() {
        signal.lock();
        try {
            moved.signalAll();
        } finally {
            signal.unlock();
        }
    }

    private Event deliver(Sub s, Instant now) {
        StandingQueryRegistry.Group g = s.group;
        if (g == null) {
            return null;
        }
        StandingQueryRegistry.Snapshot snap = g.snapshot();
        if (snap.version() <= s.seen) {
            return null;
        }
        if (Duration.between(s.lastSent, now).compareTo(s.throttle) < 0) {
            return null;                                                        // latest wins: the newest state is delivered when the throttle has passed
        }
        s.seen = snap.version();
        s.lastSent = now;
        if (snap.failure() != null) {
            if (Objects.equals(s.failure, snap.failure().getMessage())) {
                return null;
            }
            s.failure = snap.failure().getMessage();
            DrishtiException e = snap.failure();
            return new Event("status", Map.of("subscription", s.id, "state", "failed", "code", e.errorCode().code(), "detail", e.getMessage()));
        }
        s.failure = null;
        if (snap.generation() == s.sentGeneration && sameRows(snap.rows(), s.delivered)) {
            return null;                                                        // the data moved but not this answer
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("subscription", s.id);
        data.put("cursor", cursor(snap.generation()));
        switch (s.deliver) {
            case "diff" -> data.put("diff", diff(s.delivered, snap.rows(), snap.keyColumns()));
            case "value" -> data.put("value", snap.rows().isEmpty() || snap.rows().get(0).isEmpty() ? null : snap.rows().get(0).get(snap.rows().get(0).size() - 1));
            default -> data.put("rows", snap.rows());
        }
        if (snap.body() != null && snap.body().get("totals") != null) {
            data.put("totals", snap.body().get("totals"));
        }
        data.put("mode", snap.mode());
        s.delivered = snap.rows();
        s.sentGeneration = snap.generation();
        return new Event("answer", data);
    }

    private String state(Sub s) {
        StandingQueryRegistry.Group g = s.group;
        return g == null ? "closed" : g.state();
    }

    /** The status of each subscription (the stream's heartbeat): its state ({@code live}, {@code throttled}, {@code tick}, {@code failed}), mode and cursor. */
    public List<Event> status(List<String> ids) {
        List<Event> out = new ArrayList<>(remote(ids, true));
        for (String id : ids) {
            Sub s = subs.get(id);
            if (s != null) {
                StandingQueryRegistry.Group g = s.group;
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("subscription", s.id);
                m.put("state", state(s));
                m.put("throttle", s.throttle.toMillis() + "ms");
                m.put("cursor", cursor(s.sentGeneration));
                if (g != null) {
                    m.put("mode", g.mode());
                    m.put("group", g.id());
                    m.put("lagMillis", g.lagMillis());
                }
                out.add(new Event("status", m));
            }
        }
        return out;
    }

    /**
     * The events of the subscriptions held on other nodes, asked of their owners. A subscription whose owner is lost is held again where its model's shard
     * moved (here, or on the node that now owns it) under the same id: its first answer there is delivered as an {@code answer}, the stream goes on.
     */
    private List<Event> remote(List<String> ids, boolean status) {
        if (remotes.isEmpty()) {
            return List.of();
        }
        Map<String, List<String>> byNode = new LinkedHashMap<>();
        for (String id : ids) {
            Remote r = remotes.get(id);
            if (r != null) {
                byNode.computeIfAbsent(r.node(), k -> new ArrayList<>()).add(id);
            }
        }
        List<Event> out = new ArrayList<>();
        for (Map.Entry<String, List<String>> e : byNode.entrySet()) {
            ShardPeer peer = peers.get(e.getKey());
            if (peer != null && peer.alive()) {
                try {
                    out.addAll(status ? peer.status(e.getValue()) : peer.poll(e.getValue()));
                    continue;
                } catch (RuntimeException lost) {
                    // the node went away during the call: its subscriptions move below
                }
            }
            for (String id : e.getValue()) {
                Remote r = remotes.remove(id);
                Map<String, Object> again = subscribe(r.owner(), r.query(), r.throttle(), r.deliver(), id);   // held where the shard is now
                Object answer = again.get("answer");
                if (answer instanceof Map<?, ?> a) {
                    Map<String, Object> data = new LinkedHashMap<>();
                    data.put("subscription", id);
                    data.put("cursor", again.get("cursor"));
                    data.put("rows", a.get("rows"));
                    data.put("moved", again.getOrDefault("node", directory == null ? "" : directory.self()));
                    out.add(new Event("answer", data));
                }
            }
        }
        return out;
    }

    public static boolean sameRows(List<List<Object>> a, List<List<Object>> b) {
        if (a.size() != b.size()) {
            return false;
        }
        for (int i = 0; i < a.size(); i++) {
            if (!sameRow(a.get(i), b.get(i))) {
                return false;
            }
        }
        return true;
    }

    public static boolean sameRow(List<Object> a, List<Object> b) {
        if (a == null || b == null || a.size() != b.size()) {
            return Objects.equals(a, b);
        }
        for (int i = 0; i < a.size(); i++) {
            Object x = a.get(i);
            Object y = b.get(i);
            if (x instanceof Number u && y instanceof Number w) {
                double d = u.doubleValue();
                double e = w.doubleValue();
                if (Double.compare(d, e) != 0 && Math.abs(d - e) > 1e-9 * Math.max(1, Math.abs(d))) {
                    return false;
                }
            } else if (!Objects.equals(x, y)) {
                return false;
            }
        }
        return true;
    }

    /** The rows that are new or changed (by the values of the field columns) and the keys of the rows that went away. */
    static Map<String, Object> diff(List<List<Object>> before, List<List<Object>> after, int keys) {
        Map<List<Object>, List<Object>> was = new LinkedHashMap<>();
        before.forEach(r -> was.put(r.subList(0, Math.min(keys, r.size())), r));
        Map<List<Object>, List<Object>> now = new LinkedHashMap<>();
        after.forEach(r -> now.put(r.subList(0, Math.min(keys, r.size())), r));
        List<List<Object>> upsert = new ArrayList<>();
        now.forEach((k, r) -> {
            if (!sameRow(was.get(k), r)) {
                upsert.add(r);
            }
        });
        List<List<Object>> delete = new ArrayList<>();
        was.keySet().forEach(k -> {
            if (!now.containsKey(k)) {
                delete.add(k);
            }
        });
        return Map.of("upsert", upsert, "delete", delete);
    }

    /** Drops subscriptions no stream has read for {@code drishti.model.mq.idle-close}. */
    public void sweep() {
        Instant cut = clock.instant().minus(props.idleClose());
        for (Sub s : List.copyOf(subs.values())) {
            if (s.lastRead.isBefore(cut)) {
                synchronized (sharing) {
                    subs.remove(s.id);
                }
                streams.forget(s.id);
                registry.leave(s.group, s.id);
            }
        }
    }

    /** The longest a group took from a change of its data to its new answer, in seconds (the metric {@code drishti_bi_sq_lag_seconds}). */
    public double maxLagSeconds() {
        return registry.groups().stream().mapToLong(StandingQueryRegistry.Group::lagMillis).max().orElse(0) / 1000.0;
    }

    /** Waits until every notice so far has been applied to the groups (tests; an orderly shutdown). */
    public boolean settled(long millis) {
        return registry.settled(millis);
    }

    public Map<String, Object> stats() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("subscriptions", subs.size());
        m.put("max", props.maxSubscriptions());
        m.put("maxPerUser", props.maxSubscriptionsPerUser());
        m.putAll(registry.stats());
        return m;
    }

    @Override
    public void close() {
        AutoCloseable l = listening;
        if (l != null) {
            try {
                l.close();
            } catch (Exception ignored) {
                // a listener handle's close cannot fail
            }
        }
        registry.close();
    }
}
