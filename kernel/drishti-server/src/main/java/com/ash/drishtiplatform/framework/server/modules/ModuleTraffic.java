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
package com.ash.drishtiplatform.framework.server.modules;

import com.ash.drishtiplatform.framework.server.modules.host.ModuleCallGuard;
import jakarta.servlet.AsyncContext;
import jakarta.servlet.AsyncEvent;
import jakarta.servlet.AsyncListener;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The work inside each module on this node, and the gate a change closes (i9f MM06, KERNEL_AND_MODULES.md 4.9; module model 2.3 R3 and R4).
 * Counted in and out: every call through the module call guard (a request handed to the module's routes, the kernel's calls into its
 * proxies and {@code run}: the guard is the one boundary every call into a module crosses, fix D1), and every request into the module's
 * API from the gate filter until its answer is complete (an async or streamed answer stays counted after the first dispatch returns, until
 * it completes). A change that unloads a module closes its gate first (a new request or call answers {@code 404 DRS-1025}, "being
 * removed"; the thread of the change itself passes, so the unload can still call the module's own stop), closes its streams with a
 * <em>module removed</em> event, then {@link #drain waits} for the work already inside, bounded. When work is still inside at the bound
 * the change is refused in words, the gate opens again and nothing was changed. Nothing is cut off half way and nothing partial is published.
 *
 * <p>Zero cost when nothing is removed: one map lookup and one counter per call; no thread.
 */
public final class ModuleTraffic implements ModuleCallGuard.Counter {

    private static final Logger LOG = LoggerFactory.getLogger(ModuleTraffic.class);
    private static final com.fasterxml.jackson.databind.ObjectMapper JSON = new com.fasterxml.jackson.databind.ObjectMapper();

    /** The event a stream of a module being removed ends with ({@code event: module-removed}). */
    public static final String REMOVED_EVENT = "module-removed";

    /** How often {@link #drain} looks at the count again. */
    private static final long DRAIN_POLL_MILLIS = 5;
    private final Map<String, AtomicInteger> inside = new ConcurrentHashMap<>();
    private final Map<String, Thread> closed = new ConcurrentHashMap<>();
    private final Map<String, Set<AsyncContext>> answers = new ConcurrentHashMap<>();

    /** Counts work into the module: false (not counted) when its gate is closed, unless the caller is the change that closed it. */
    @Override
    public boolean enter(String module) {
        AtomicInteger n = inside.computeIfAbsent(module, k -> new AtomicInteger());
        n.incrementAndGet();
        Thread closer = closed.get(module);
        if (closer != null && closer != Thread.currentThread()) {      // closed after the count: the drain must not wait for this one
            exit(module);
            return false;
        }
        return true;
    }

    /** Counts work out. */
    @Override
    public void exit(String module) {
        AtomicInteger n = inside.get(module);
        if (n != null) {
            n.decrementAndGet();
        }
    }

    /**
     * A request counted in by {@link #enter} whose answer goes on after its first dispatch (an async or streamed answer): it stays counted
     * until the answer completes, times out or fails, and a remove closes it if it is a stream ({@link #closeStreams}).
     */
    public void holdUntilComplete(String module, AsyncContext ctx) {
        Set<AsyncContext> mine = answers.computeIfAbsent(module, k -> ConcurrentHashMap.newKeySet());
        mine.add(ctx);
        java.util.concurrent.atomic.AtomicBoolean done = new java.util.concurrent.atomic.AtomicBoolean();
        Runnable end = () -> {
            if (done.compareAndSet(false, true)) {
                mine.remove(ctx);
                exit(module);
            }
        };
        try {
            ctx.addListener(new AsyncListener() {
                @Override
                public void onComplete(AsyncEvent e) {
                    end.run();
                }

                @Override
                public void onTimeout(AsyncEvent e) {
                    end.run();
                }

                @Override
                public void onError(AsyncEvent e) {
                    end.run();
                }

                @Override
                public void onStartAsync(AsyncEvent e) {
                    e.getAsyncContext().addListener(this);
                }
            });
            if (!ctx.getRequest().isAsyncStarted()) {
                end.run();                                               // it completed before the listener was there: never counted for ever
            }
        } catch (IllegalStateException completed) {
            end.run();
        }
    }

    /** The work inside the module now (calls, requests and answers not complete). */
    public int inside(String module) {
        AtomicInteger n = inside.get(module);
        return n == null ? 0 : Math.max(0, n.get());
    }

    /** The async and streamed answers of the module still open. */
    public int answers(String module) {
        Set<AsyncContext> mine = answers.get(module);
        return mine == null ? 0 : mine.size();
    }

    /** Whether the module's gate is closed (a change that unloads it is under way). */
    public boolean closed(String module) {
        return closed.containsKey(module);
    }

    /** Closes the module's gate: new requests and calls are refused from now on, except from this thread (the change itself). */
    public void close(String module) {
        closed.put(module, Thread.currentThread());
    }

    /** Opens the module's gate again (a refused change) or forgets it (the module is gone). */
    public void open(String module) {
        closed.remove(module);
    }

    /**
     * Closes every open stream of the module (spec R4: an answer of {@code text/event-stream}) with a <em>module removed</em> event, then
     * completes it: the client hears why its stream ended. Other async answers are left to finish within the drain. Answers how many.
     */
    public int closeStreams(String module, String words) {
        Set<AsyncContext> mine = answers.get(module);
        if (mine == null || mine.isEmpty()) {
            return 0;
        }
        int n = 0;
        for (AsyncContext ctx : List.copyOf(mine)) {
            try {
                String type = ctx.getResponse().getContentType();
                if (type == null || !type.startsWith("text/event-stream")) {
                    continue;
                }
                byte[] event = ("event: " + REMOVED_EVENT + "\ndata: " + JSON.writeValueAsString(
                        Map.of("module", module, "detail", words)) + "\n\n").getBytes(StandardCharsets.UTF_8);
                try {
                    ctx.getResponse().getOutputStream().write(event);
                    ctx.getResponse().getOutputStream().flush();
                } catch (IllegalStateException writerInUse) {
                    ctx.getResponse().getWriter().write(new String(event, StandardCharsets.UTF_8));
                    ctx.getResponse().getWriter().flush();
                }
                ctx.complete();
                n++;
            } catch (java.io.IOException | RuntimeException e) {
                LOG.debug("module {}: a stream did not close cleanly: {}", module, e.toString());
                try {
                    ctx.complete();
                } catch (RuntimeException ignored) {
                    // already completed by its client
                }
            }
        }
        return n;
    }

    /**
     * Waits until no work is inside the module, at most {@code grace}: true when it drained. The gate must be closed first, so the count
     * only falls (the change's own calls aside, which it makes after the drain).
     */
    public boolean drain(String module, Duration grace) throws InterruptedException {
        AtomicInteger n = inside.computeIfAbsent(module, k -> new AtomicInteger());
        long end = System.nanoTime() + grace.toNanos();
        while (n.get() > 0) {                                      // a short sleep, never a monitor wait (Java 21 pins a virtual thread inside synchronized)
            long left = end - System.nanoTime();
            if (left <= 0) {
                return false;
            }
            Thread.sleep(Math.max(1, Math.min(DRAIN_POLL_MILLIS, left / 1_000_000)));
        }
        return true;
    }

    /** What is still inside, in words (for a refusal). */
    public String words(String module) {
        int all = inside(module);
        int open = answers(module);
        List<String> parts = new ArrayList<>();
        if (all - open > 0) {
            parts.add((all - open) + ((all - open) == 1 ? " request or call is" : " requests or calls are"));
        }
        if (open > 0) {
            parts.add(open + (open == 1 ? " answer is" : " answers are"));
        }
        return parts.isEmpty() ? "nothing is" : String.join(" and ", parts);
    }
}
