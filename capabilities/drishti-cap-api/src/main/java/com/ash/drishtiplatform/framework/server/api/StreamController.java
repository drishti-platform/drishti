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

import com.ash.drishtiplatform.framework.engine.live.LiveStreamSlots;
import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.framework.engine.ViewPipeline;
import com.ash.drishtiplatform.rachana.control.ControlValues;
import com.ash.drishtiplatform.rachana.view.Frame;
import com.ash.drishtiplatform.framework.engine.live.LiveMetrics;
import com.ash.drishtiplatform.framework.engine.live.LiveProperties;
import com.ash.drishtiplatform.framework.engine.live.TopicHub;
import com.ash.drishtiplatform.framework.engine.live.ViewStream;
import com.ash.drishtiplatform.rachana.view.PanelData;
import com.ash.drishtiplatform.rachana.view.ViewModel;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Live views over Server-Sent Events. A stream opens with a {@code view} event (the full ViewModel) and
 * then carries {@code frame} events of patches. Each client has its own writer (a virtual thread) and a
 * latest-wins mailbox, so a slow client never slows the others. A reconnecting client simply receives a
 * fresh {@code view} event, so nothing is lost across reconnects. When the source deletes the entity, a frame carries a
 * {@code deleted} patch with the time of the delete (and a {@code restored} patch if it comes back).
 */
@RestController
@RequestMapping("/api/v1")
public class StreamController {

    private final ViewPipeline pipeline;
    private final TopicHub hub;
    private final LiveMetrics metrics;
    private final LiveProperties props;
    private final ExecutorService executor;
    private final LiveStreamSlots slots;
    private final com.ash.drishtiplatform.framework.server.embed.EmbedUsage embedUsage;
    private final Entitlements entitlements;
    private final com.ash.drishtiplatform.framework.engine.command.RecentEntities recents;

    public StreamController(ViewPipeline pipeline, TopicHub hub, LiveMetrics metrics, LiveProperties props,
            ExecutorService drishtiVirtualExecutor, Entitlements entitlements, io.micrometer.core.instrument.MeterRegistry meters,
            LiveStreamSlots slots, com.ash.drishtiplatform.framework.engine.command.RecentEntities recents,
            com.ash.drishtiplatform.framework.server.embed.EmbedUsage embedUsage) {
        this.embedUsage = embedUsage;
        this.entitlements = entitlements;
        this.recents = recents;
        this.slots = slots;
        io.micrometer.core.instrument.Gauge.builder("drishti.live.streams", slots.counter(), AtomicInteger::get).register(meters);
        io.micrometer.core.instrument.Gauge.builder("drishti.live.topics", hub, TopicHub::topicCount).register(meters);
        io.micrometer.core.instrument.Gauge.builder("drishti.live.latency.p99", metrics, m -> m.percentile(99))
                .baseUnit("milliseconds").register(meters);
        io.micrometer.core.instrument.FunctionCounter.builder("drishti.live.frames", metrics, LiveMetrics::frames).register(meters);
        this.pipeline = pipeline;
        this.hub = hub;
        this.metrics = metrics;
        this.props = props;
        this.executor = drishtiVirtualExecutor;
    }

    /** Write-back (absent in a test that makes the controller itself): keeps a view of a record open for its applied changes. */
    private org.springframework.beans.factory.ObjectProvider<com.ash.drishtiplatform.framework.server.edit.EditRuntime> edits;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void edits(org.springframework.beans.factory.ObjectProvider<com.ash.drishtiplatform.framework.server.edit.EditRuntime> e) {
        this.edits = e;
    }

    @GetMapping(path = "/views/{kind}/{id}/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@PathVariable String kind, @PathVariable String id, AsOf asOf,
            @RequestAttribute(Principal.ATTRIBUTE) Principal principal, jakarta.servlet.http.HttpServletRequest request) {
        ControlValues controls = ControlValues.of(request.getParameterMap());
        entitlements.requireOpenKind(principal, kind);
        LiveStreamSlots.Slot slot = slots.tryAcquire(principal);   // taken first and atomically: concurrent requests cannot overshoot the cap
        if (slot == null) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "too many live streams on this server");
        }
        EntityRef ref = EntityRef.of(kind, id);
        var redact = entitlements.redactor(principal);           // the first view and every rebuild: as the caller may see it
        ViewModel initial;
        try {
            initial = pipeline.view(ref, asOf, entitlements.viewer(principal, request), controls);
        } catch (RuntimeException e) {
            slot.release();
            throw e;
        }
        // Drishti*net: the node that answered, in "How this view was built", for administrators only (null for anyone else)
        com.ash.drishtiplatform.framework.server.net.NetServedBy sb = servedBy == null ? null : servedBy.getIfAvailable();
        String served = sb == null ? null : sb.lineFor(principal);
        com.ash.drishtiplatform.framework.server.edit.EditRuntime er = edits == null ? null : edits.getIfAvailable();
        ViewModel shown = com.ash.drishtiplatform.framework.server.net.NetServedBy.annotate(com.ash.drishtiplatform.framework.server.edit.EditNotes.annotate(er, initial, ref, asOf), served);
        SseEmitter emitter = new SseEmitter(0L);
        // write-back on: a view of the current date stays open even when no source streams the record, so an applied change reaches it
        boolean edited = er != null && er.layer().active() && (asOf == null || asOf.isLatest());
        if (!initial.provenance().live() && !edited) {
            // a past business date, or a static source: one view, no ticks, no slot held
            slot.release();
            executor.execute(() -> {
                try {
                    emitter.send(SseEmitter.event().name("view").id("0").data(shown, MediaType.APPLICATION_JSON));
                    emitter.complete();
                } catch (IOException | IllegalStateException e) {
                    emitter.completeWithError(e);
                }
            });
            return emitter;
        }
        FrameMailbox box = new FrameMailbox();
        ViewStream stream;
        try {
            stream = new ViewStream(ref, initial, chartSources(initial), hub, pipeline,
                    com.ash.drishtiplatform.framework.server.compute.ViewerExecutor.of(executor, principal), metrics, f -> {   // rebuilds act for this viewer (computed panels)
                if (f.patches().stream().anyMatch(p -> "deleted".equals(p.op()))) {
                    recents.forget(ref);              // the command line stops offering a deleted entity as recent
                }
                box.offer(f);
            }, entitlements.viewer(principal, request), controls);
        } catch (RuntimeException e) {
            slot.release();
            throw e;
        }
        String embedApp = principal.embedApp();
        if (embedApp != null) {
            embedUsage.streamOpened(embedApp);          // Admin → Embedding: live streams open per host application
        }
        Runnable closeAll = () -> {
            stream.close();
            slot.release();
            if (embedApp != null) {
                embedUsage.streamClosed(embedApp);
            }
        };
        executor.execute(() -> write(emitter, shown, box, closeAll, served));
        return emitter;
    }

    /** Drishti*net's line naming the node that answered (absent in a test that makes the controller itself). */
    private org.springframework.beans.factory.ObjectProvider<com.ash.drishtiplatform.framework.server.net.NetServedBy> servedBy;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void servedBy(org.springframework.beans.factory.ObjectProvider<com.ash.drishtiplatform.framework.server.net.NetServedBy> s) {
        this.servedBy = s;
    }

    /** Entities whose changes also change this view: the sources of its charts. */
    static List<EntityRef> chartSources(ViewModel v) {
        List<EntityRef> out = new ArrayList<>();
        for (ViewModel.PanelView p : v.panels()) {
            if (p.data() instanceof PanelData.Chart c && c.source() != null) {
                out.add(EntityRef.of(c.source().kind(), c.source().id()));
            }
        }
        return out;
    }

    private void write(SseEmitter emitter, ViewModel initial, FrameMailbox box, Runnable closeAll, String served) {
        try {
            emitter.send(SseEmitter.event().name("view").id("0").data(initial, MediaType.APPLICATION_JSON));
            long heartbeat = props.heartbeat().toMillis();
            while (!Thread.currentThread().isInterrupted()) {
                Frame f = box.take(heartbeat);
                if (f == null) {
                    emitter.send(SseEmitter.event().comment("hb"));
                } else {
                    emitter.send(SseEmitter.event().name("frame").id(Long.toString(f.seq()))
                            .data(com.ash.drishtiplatform.framework.server.net.NetServedBy.annotate(f, served), MediaType.APPLICATION_JSON));
                }
            }
        } catch (IOException | IllegalStateException e) {
            emitter.completeWithError(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            emitter.complete();
        } finally {
            closeAll.run();
        }
    }

    @GetMapping("/health/live")
    public Map<String, Object> live() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("streams", slots.open());
        m.put("topics", hub.topicCount());
        m.put("frames", metrics.frames());
        m.put("p50Ms", metrics.percentile(50));
        m.put("p99Ms", metrics.percentile(99));
        return m;
    }

    int openStreams() {
        return slots.open();
    }

}
