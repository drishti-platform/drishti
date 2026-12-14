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
package com.ash.drishtiplatform.framework.enginehost;

import com.ash.drishtiplatform.api.engine.EngineException;
import com.ash.drishtiplatform.api.engine.EngineException.Kind;
import com.ash.drishtiplatform.api.engine.RequestClass;
import com.ash.drishtiplatform.api.engine.Snapshot;
import com.ash.drishtiplatform.api.engine.host.DeclaredFunctions;
import com.ash.drishtiplatform.api.engine.host.EngineInstance;
import com.ash.drishtiplatform.api.engine.host.HostControl;
import com.ash.drishtiplatform.api.engine.host.Sessions;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * A declared function (specification 19.7) called on a hosted engine: the engine's live instance, a lease on its shared session of the
 * default snapshot (the same admission and lease an ask takes), and {@link DeclaredFunctions#call}. The function catalogue's engine source
 * calls it; it holds nothing.
 */
public final class DeclaredCalls {

    private DeclaredCalls() {
    }

    /**
     * Calls {@code name}@{@code version} with {@code args} on the engine's session of the snapshot ({@code snapshot}: the dimensions asked; a
     * missing date is the newest the engine's inputs hold).
     */
    public static Object call(HostedEngine engine, DeclaredFunctions declared, String name, String version, Map<String, String> snapshot, List<Object> args,
            Instant deadline) throws EngineException {
        EngineInstance i = engine.instance();
        if (i == null) {
            throw new EngineException("ENG-7001", Kind.UNAVAILABLE, "engine " + engine.id() + " is not running");
        }
        Snapshot snap = engine.snapshot(engine.descriptor(), snapshot);
        HostControl control = new HostControl(deadline == null ? Instant.now().plus(Duration.ofSeconds(60)) : deadline, Clock.systemUTC(), false);
        HostedEngine.Running running = engine.take(engine.calls(), control, RequestClass.INTERACTIVE, new Sessions.Key(snap, null), engine.openWait(RequestClass.INTERACTIVE), false);
        try {
            return declared.call(i, running.lease.session(), name, version, args);
        } finally {
            running.releaseUnlessHanded();
        }
    }
}
