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
package com.ash.drishtiplatform.framework.engine.live;

import com.ash.drishtiplatform.rachana.view.Patch;

import com.ash.drishtiplatform.rachana.view.Frame;

import com.ash.drishtiplatform.api.DataNode;
import com.ash.drishtiplatform.api.EntityDocument;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.Subscription;
import com.ash.drishtiplatform.framework.engine.ViewPipeline;
import com.ash.drishtiplatform.rachana.control.ControlValues;
import com.ash.drishtiplatform.rachana.view.ViewModel;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

/**
 * One live view for one client. It listens to the entity's topic and to the topics of the entities its
 * charts read from; on any change it rebuilds the view (the layout is cached, so this is binding only),
 * diffs it against what the client has, and hands the patches to the sink. Rebuilds never overlap: a
 * change during a rebuild triggers exactly one more.
 *
 * <p>When the source pushes the entity's deletion ({@link EntityDocument#deleted()}), the client gets one frame with a
 * {@code deleted} patch carrying when it was deleted, and nothing is rebuilt while it stays deleted; if the entity
 * comes back, the next frame starts with a {@code restored} patch.
 *
 * <p>Every rebuild is made as the client may see it ({@code redact}, the client's field masks), so patches carry masked
 * values exactly as the first view did.
 */
public final class ViewStream implements AutoCloseable {

    private final EntityRef ref;
    private final ViewPipeline pipeline;
    private final PatchDiffer differ = new PatchDiffer();
    private final ExecutorService executor;
    private final LiveMetrics metrics;
    private final Consumer<Frame> sink;
    private final com.ash.drishtiplatform.framework.engine.ViewerContext who;
    private final ControlValues controls;
    private final List<Subscription> subscriptions = new ArrayList<>();
    private final AtomicReference<ViewModel> shown = new AtomicReference<>();
    private final AtomicReference<EntityDocument> latestMain = new AtomicReference<>();
    private final AtomicBoolean dirty = new AtomicBoolean();
    private final AtomicBoolean running = new AtomicBoolean();
    private final AtomicLong seq = new AtomicLong();
    private volatile Instant tickAt = Instant.now();
    private volatile boolean closed;

    public ViewStream(EntityRef ref, ViewModel initial, List<EntityRef> sources, TopicHub hub, ViewPipeline pipeline,
            ExecutorService executor, LiveMetrics metrics, Consumer<Frame> sink) {
        this(ref, initial, sources, hub, pipeline, executor, metrics, sink, UnaryOperator.identity());
    }

    /** A live view rebuilt as the client may see it: {@code redact} masks what the client's role may not see. */
    public ViewStream(EntityRef ref, ViewModel initial, List<EntityRef> sources, TopicHub hub, ViewPipeline pipeline,
            ExecutorService executor, LiveMetrics metrics, Consumer<Frame> sink, UnaryOperator<DataNode> redact) {
        this(ref, initial, sources, hub, pipeline, executor, metrics, sink, redact, k -> true);
    }

    /** As above; every rebuild also leaves out the sourced entities of kinds {@code mayOpen} refuses (their panels show "no access"). */
    public ViewStream(EntityRef ref, ViewModel initial, List<EntityRef> sources, TopicHub hub, ViewPipeline pipeline,
            ExecutorService executor, LiveMetrics metrics, Consumer<Frame> sink, UnaryOperator<DataNode> redact,
            java.util.function.Predicate<String> mayOpen) {
        this(ref, initial, sources, hub, pipeline, executor, metrics, sink, com.ash.drishtiplatform.framework.engine.ViewerContext.of(redact, mayOpen), ControlValues.NONE);
    }

    /** As above, and every rebuild applies the control values the stream was opened with ({@code ctl.leg=L2}): a tick keeps the filter. */
    public ViewStream(EntityRef ref, ViewModel initial, List<EntityRef> sources, TopicHub hub, ViewPipeline pipeline,
            ExecutorService executor, LiveMetrics metrics, Consumer<Frame> sink, com.ash.drishtiplatform.framework.engine.ViewerContext who, ControlValues controls) {
        this.controls = controls;
        this.ref = ref;
        this.who = who;
        this.pipeline = pipeline;
        this.executor = executor;
        this.metrics = metrics;
        this.sink = sink;
        this.shown.set(initial);
        subscriptions.add(hub.subscribe(ref, d -> {
            latestMain.set(d);
            changed(d.provenance().fetchedAt());
        }));
        for (EntityRef s : sources) {
            if (!s.equals(ref)) {
                subscriptions.add(hub.subscribe(s, d -> changed(d.provenance().fetchedAt())));
            }
        }
    }

    public EntityRef ref() {
        return ref;
    }

    private void changed(Instant at) {
        tickAt = at;
        dirty.set(true);
        if (running.compareAndSet(false, true)) {
            executor.execute(this::drain);
        }
    }

    /** Consecutive failed rebuilds; only the single drainer touches it (handed over through {@code running}). */
    private int failures;
    /** The client was told the entity is deleted; only the single drainer touches it. */
    private boolean gone;

    private void drain() {
        try {
            while (!closed && dirty.getAndSet(false)) {
                Instant at = tickAt;
                EntityDocument main = latestMain.get();
                if (main != null && (main.deleted() || !who.mayView().test(ref.kind(), main.data()))) {     // gone, or no longer a record their row rule shows
                    if (!gone) {                       // told once; ticks of its chart sources rebuild nothing meanwhile
                        gone = true;
                        double latency = Duration.between(at, Instant.now()).toNanos() / 1e6;
                        sink.accept(new Frame(seq.incrementAndGet(), main.provenance().generation(),
                                List.of(new Patch("deleted", null, null, null, null, main.provenance().fetchedAt())), latency, metrics.percentile(99)));
                    }
                    continue;
                }
                ViewModel next = main != null ? pipeline.build(main, System.nanoTime(), System.nanoTime(), who, controls)
                        : pipeline.view(ref, com.ash.drishtiplatform.api.AsOf.LATEST, who, controls);
                ViewModel before = shown.getAndSet(next);
                List<Patch> patches = differ.diff(before, next);
                if (gone) {
                    gone = false;
                    List<Patch> back = new ArrayList<>(patches.size() + 1);
                    back.add(new Patch("restored", null, null, null, null));
                    back.addAll(patches);
                    patches = back;
                }
                if (!patches.isEmpty()) {
                    double latency = Duration.between(at, Instant.now()).toNanos() / 1e6;
                    metrics.record(latency);
                    sink.accept(new Frame(seq.incrementAndGet(), next.provenance().generation(), patches, latency, metrics.percentile(99)));
                }
            }
            failures = 0;
        } catch (RuntimeException e) {
            // Retry later, not at once: a source that is down or an entity that is gone would otherwise be rebuilt
            // in a tight loop. The delay doubles from 0.5 s to 30 s; any new tick still retries immediately.
            long delay = Math.min(30_000L, 500L << Math.min(failures++, 6));
            CompletableFuture.delayedExecutor(delay, TimeUnit.MILLISECONDS, executor).execute(() -> {
                if (!closed) {
                    changed(tickAt);
                }
            });
        } finally {
            running.set(false);
            if (dirty.get() && !closed && running.compareAndSet(false, true)) {
                executor.execute(this::drain);
            }
        }
    }

    @Override
    public void close() {
        closed = true;
        subscriptions.forEach(Subscription::close);
    }
}
