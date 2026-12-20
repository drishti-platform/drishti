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

import com.ash.drishtiplatform.framework.server.engines.EngineRegistry;
import com.ash.drishtiplatform.framework.enginehost.EngineHost;
import com.ash.drishtiplatform.framework.enginehost.HostedEngine;
import com.ash.drishtiplatform.api.kernel.services.EngineAnswer;
import com.ash.drishtiplatform.api.kernel.services.Engines;
import com.ash.drishtiplatform.api.kernel.services.Kernel;
import com.ash.drishtiplatform.api.kernel.services.Person;
import com.ash.drishtiplatform.framework.packs.PackRegistry;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.api.engine.EngineException;
import com.ash.drishtiplatform.api.engine.RequestClass;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * The kernel's engines service ({@link Engines}): a module's in-process ask, answered exactly as {@code POST /api/v1/engines/{id}/output}
 * answers it ({@link EngineHostController}): the caller's access, row rules and masks, the engine registry's gate; but not
 * {@code access.direct}, which closes the HTTP routes only: the module applies its own limits before it asks. The answer is read in
 * place ({@link HostedAnswer}), what the module shapes from it kept in the host's one answer cache.
 */
@Component
public class KernelEngines implements Engines {

    private final EngineHost host;
    private final Entitlements entitlements;
    private final PackRegistry packs;
    private final EngineRegistry registry;

    public KernelEngines(EngineHost host, Entitlements entitlements, PackRegistry packs, EngineRegistry registry) {
        this.host = host;
        this.entitlements = entitlements;
        this.packs = packs;
        this.registry = registry;
    }

    @Override
    public boolean running(String engine) {
        return host.engine(engine).map(e -> "running".equals(e.state())).orElse(false);
    }

    @Override
    public String preparing(String engine) {
        return host.engine(engine).map(HostedEngine::preparingWords).orElse(null);
    }

    @Override
    public int inputsChanged(String kind) {
        return host.inputsChanged(kind);
    }

    @Override
    public EngineAnswer ask(Person p, String engine, List<String> outputs, Map<String, Object> params, Map<String, String> snapshot) {
        return ask(com.ash.drishtiplatform.framework.server.modules.host.RequestPerson.of(p).principal(), engine, outputs, params, snapshot);
    }

    @Override
    public EngineAnswer ask(com.ash.drishtiplatform.api.kernel.security.Principal p, String engine, List<String> outputs, Map<String, Object> params,
            Map<String, String> snapshot) {
        return ask(p, engine, outputs, params, snapshot, Map.of());
    }

    @Override
    public EngineAnswer ask(com.ash.drishtiplatform.api.kernel.security.Principal p, String engine, List<String> outputs, Map<String, Object> params,
            Map<String, String> snapshot, Map<String, String> rowRules) {
        try {
            HostedEngine h = host.require(engine);
            try (AutoCloseable counted = registry.known(engine) ? registry.enter(engine) : () -> { }) {
                return new HostedAnswer(h.answer(new HostedEngine.Ask(outputs, params, snapshot, RequestClass.INTERACTIVE, false),
                        new PrincipalAccess(p, entitlements, packs, rowRules)));
            }
        } catch (EngineException e) {
            if ("ENG-5025".equals(e.code())) {
                throw EngineHostController.preparing(e);                // every module's page shows it as the one busy message, no module code
            }
            throw new Kernel.Refused(EngineHostController.status(e).value(), e.code(), e.getMessage());
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new Kernel.Refused(500, "ENG-9000", engine + " failed: " + e.getMessage());
        }
    }
}
