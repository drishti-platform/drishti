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
package com.ash.drishtiplatform.framework.server.enginehost;

import com.ash.drishtiplatform.api.compute.ComputeEngine;
import com.ash.drishtiplatform.framework.enginehost.EngineHost;
import com.ash.drishtiplatform.framework.enginehost.HostedEngine;
import com.ash.drishtiplatform.api.engine.EngineException;
import java.util.List;

/**
 * A hosted engine as the engine switches see it (Admin -> Engines, {@code drishti.py engine}, the API gate, the cluster's view): one
 * registry, two kinds of entry, as ENGINE_INTEGRATION_DESIGN 5.5 says. On is a start (a new instance when the last was shut down), off a
 * shutdown that closes the sessions and releases the instance's threads; the registry drains the requests in flight first. An engine that
 * may not run here (blocked, not configured) refuses to start with its words, so the registry shows it blocked with them.
 */
final class HostedComputeEngine implements ComputeEngine {

    private final EngineHost host;
    private final HostedEngine listed;
    private volatile String actor = "";
    private volatile Boolean running;

    HostedComputeEngine(EngineHost host, HostedEngine engine) {
        this.host = host;
        this.listed = engine;
    }

    /** The engine as the host has it now: another one after its file left with a module and came again; the listed one when its JAR left too. */
    private HostedEngine engine() {
        return host.engine(listed.id()).orElse(listed);
    }

    @Override
    public String id() {
        return listed.id();
    }

    @Override
    public void start() {
        HostedEngine engine = engine();
        if (!engine.startable()) {
            throw new IllegalStateException(engine.words() + (engine.code() == null ? "" : " (" + engine.code() + ")"));
        }
        if ("running".equals(engine.state()) || "suspended".equals(engine.state()) || "starting".equals(engine.state())) {
            return;                                                     // starting: the host's own start of it runs (bounded) on its thread
        }
        if ("failed".equals(engine.state())) {
            // the host's start failed in words (a late one left its thread): the switch never retries it on its own, which would pile up
            // stuck threads; a lifecycle start (Admin, a new generation) or a switch off and on again does
            throw new IllegalStateException((engine.code() == null ? "" : engine.code() + " ") + engine.words());
        }
        try {
            host.transition(listed.id(), "start", actor, null);
        } catch (EngineException e) {
            throw new IllegalStateException(e.code() + " " + e.getMessage(), e);
        }
    }

    @Override
    public void changing(String actor, String at, String reason) {
        this.actor = actor == null ? "" : actor;
    }

    @Override
    public void stop() {
        try {
            host.transition(listed.id(), "shutdown", actor, null);
        } catch (EngineException e) {
            throw new IllegalStateException(e.getMessage(), e);
        }
    }

    @Override
    public long memoryBytes() {
        return engine().memoryBytes();
    }

    @Override
    public int datesOpen() {
        return engine().sessionsOpen();
    }

    @Override
    public List<String> threadPrefixes() {
        return List.of("drishti-engine-" + listed.id() + "-");
    }

    @Override
    public void running(boolean on) {
        running = on;
    }

    @Override
    public Boolean running() {
        return running;
    }
}
