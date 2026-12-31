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

import com.ash.drishtiplatform.api.kernel.preview.JobDefinition;
import com.ash.drishtiplatform.api.kernel.preview.JobResult;
import com.ash.drishtiplatform.api.kernel.preview.JobSchedule;
import com.ash.drishtiplatform.framework.jobs.JobService;
import com.ash.drishtiplatform.tools.codec.Hashes;
import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.DataNode;
import com.ash.drishtiplatform.api.EntityDocument;
import com.ash.drishtiplatform.api.EntityHit;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.Subscription;
import com.ash.drishtiplatform.api.compute.Viewer;
import com.ash.drishtiplatform.framework.compute.ComputeService;
import com.ash.drishtiplatform.framework.compute.reactive.ReactiveHost;
import com.ash.drishtiplatform.rachana.bind.SourceFailures;
import com.ash.drishtiplatform.framework.engine.source.SourceRouter;
import com.ash.drishtiplatform.framework.engine.time.BusinessDates;
import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.server.net.NetCaller;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.LongConsumer;
import java.util.function.UnaryOperator;

/**
 * What the server gives reactive connectors (DATA_ARCHITECTURE.md › Reactive connectors, section 6.2): the viewer of the request being served (from the
 * caller every {@code /api/} request carries), whether their roles may open a computed kind, inputs read through the router <em>as that
 * viewer</em> (kinds refused, field masks applied before anything reaches an engine), data versions for pins, the compute workers, audit,
 * cron and live entities. A viewer's view signature is a hash of what decides what they may see (their roles and the embedding app, as
 * {@link Principal#securitySignature()}): two people with the same rights share a cached answer, two with different rights never do.
 */
final class ReactiveHostImpl implements ReactiveHost {

    private static final Duration READ_BUDGET = Duration.ofSeconds(20);

    private final SourceRouter router;
    private final Entitlements entitlements;
    private final BusinessDates dates;
    private final ComputeService compute;
    private final AuditLog audit;
    private final boolean inProcessJava;
    /** The node's scheduler (null: schedule triggers never fire). */
    private final java.util.function.Supplier<JobService> jobs;

    ReactiveHostImpl(SourceRouter router, Entitlements entitlements, BusinessDates dates, ComputeService compute, AuditLog audit, boolean inProcessJava) {
        this(router, entitlements, dates, compute, audit, inProcessJava, null);
    }

    ReactiveHostImpl(SourceRouter router, Entitlements entitlements, BusinessDates dates, ComputeService compute, AuditLog audit, boolean inProcessJava,
            java.util.function.Supplier<JobService> jobs) {
        this.jobs = jobs;
        this.router = router;
        this.entitlements = entitlements;
        this.dates = dates;
        this.compute = compute;
        this.audit = audit;
        this.inProcessJava = inProcessJava;
    }

    /** The viewer of a principal: user, roles, and the hash of their rights. */
    static Viewer viewerOf(Principal p) {
        return new Viewer(p.user(), p.roles(), signature(p));
    }

    static String signature(Principal p) {
        byte[] h = Hashes.of(Hashes.SHA_256, p.securitySignature());
        return "vs-" + HexFormat.of().formatHex(h).substring(0, 16);
    }

    private static Principal principal(Viewer v) {
        return new Principal(v.user(), v.roles());
    }

    @Override
    public Optional<Viewer> viewer() {
        Optional<Viewer> v = Viewer.current();
        if (v.isPresent()) {
            return v;
        }
        return NetCaller.current().map(NetCaller.Caller::principal).map(ReactiveHostImpl::viewerOf);
    }

    @Override
    public Optional<String> refusal(Viewer viewer, String connector, String kind) {
        Principal p = principal(viewer);
        return entitlements.mayOpen(p, kind) ? Optional.empty()
                : Optional.of(entitlements.limited(p, kind) ? Entitlements.limitedWords(kind) : "your role cannot see " + kind);
    }

    @Override
    public List<DataNode> read(Viewer viewer, String kind, List<String> ids, AsOf asOf, int limit) {
        Principal p = principal(viewer);
        if (!entitlements.mayOpen(p, kind)) {
            throw new SecurityException("your role cannot read " + kind + ", which this computation needs");
        }
        AsOf at = asOf == null ? dates.resolve(AsOf.LATEST) : asOf.businessDate() == null ? dates.resolve(asOf) : asOf;
        List<EntityRef> refs = new ArrayList<>();
        if (ids == null) {
            SourceFailures failures = new SourceFailures();
            for (EntityHit h : router.listAcross(kind, limit, READ_BUDGET, at, failures).hits()) {
                refs.add(h.ref());
            }
        } else {
            new LinkedHashSet<>(ids).forEach(id -> refs.add(EntityRef.of(kind, id)));
        }
        if (refs.isEmpty()) {
            return List.of();
        }
        Map<EntityRef, EntityDocument> docs = router.fetchAll(refs, READ_BUDGET, at);
        UnaryOperator<DataNode> redact = entitlements.redactor(p);
        List<DataNode> out = new ArrayList<>(refs.size());
        for (EntityRef r : refs) {
            EntityDocument d = docs.get(r);
            if (d != null && !d.deleted() && out.size() < limit) {
                out.add(redact.apply(d.data()));
            }
        }
        return out;
    }

    @Override
    public Optional<String> dataVersion(String kind, AsOf asOf) {
        try {
            return router.dataVersion(kind, asOf == null || asOf.businessDate() == null ? dates.resolve(asOf == null ? AsOf.LATEST : asOf) : asOf);
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    @Override
    public LocalDate today() {
        return dates.current();
    }

    @Override
    public ComputeService compute() {
        return compute;
    }

    @Override
    public boolean inProcessJava() {
        return inProcessJava;
    }

    @Override
    public void audit(String actor, String action, String subject, String detail) {
        if (audit != null) {
            audit.record(actor, action, subject, detail.length() > 2000 ? detail.substring(0, 2000) : detail);
        }
    }

    /**
     * A schedule trigger as a Drishti Jobs job, {@code reactive/<connector>-schedule-<n>}, on every node that runs the connector: each fire
     * ticks the connector with the fire's instant. A cron line the scheduler cannot read never fires, said in the log as before.
     */
    @Override
    public AutoCloseable schedule(String connector, int index, String cron, ZoneId zone, Duration every, java.util.function.Consumer<Instant> fire) {
        JobService j = jobs == null ? null : jobs.get();
        if (j == null) {
            return () -> { };
        }
        JobDefinition def;
        try {
            def = definition(connector, index, cron, zone, every);
            j.register(def, ctx -> {
                fire.accept(ctx.scheduledFor());
                return JobResult.ok("ticked " + connector);
            });
        } catch (IllegalArgumentException e) {
            org.slf4j.LoggerFactory.getLogger(ReactiveHostImpl.class).warn("reactive: {}: the schedule '{}' ({}) never fires on this server: {}", connector, cron, zone,
                    e.getMessage());
            return () -> { };
        }
        String id = def.id();
        return () -> j.remove(id);
    }

    /** The job of one schedule trigger: {@code every} from fire to fire, the first one period from now; a cron line in {@code zone}. */
    static JobDefinition definition(String connector, int index, String cron, ZoneId zone, Duration every) {
        JobSchedule when = every != null ? JobSchedule.every(every, null, true) : JobSchedule.at(cron, zone);
        return JobDefinition.hostChore("reactive/" + JobDefinition.idPart(connector) + "-schedule-" + index, connector + " schedule " + index, when,
                JobDefinition.Target.host("reactive-tick"), JobDefinition.Where.EVERY_NODE);
    }

    @Override
    public AutoCloseable subscribe(String kind, String id, LongConsumer onChange) {
        try {
            Subscription s = router.subscribe(EntityRef.of(kind, id), d -> onChange.accept(d.provenance() == null ? 0 : d.provenance().generation()));
            return s::close;
        } catch (RuntimeException e) {
            return () -> { };                                        // not live here: nothing to follow
        }
    }
}
