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
import com.ash.drishtiplatform.framework.enginehost.ViewerAccess;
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

    private final GrantEntries grantEntries;

    public KernelEngines(EngineHost host, Entitlements entitlements, PackRegistry packs, EngineRegistry registry, GrantEntries grantEntries) {
        this.grantEntries = grantEntries;
        this.host = host;
        this.entitlements = entitlements;
        this.packs = packs;
        this.registry = registry;
        if (entitlements != null) {
            entitlements.nodeLimits(this::nodeLimited);               // data quality and issues ask it as Entitlements.limitedReader
        }
    }

    /**
     * Whether {@code p}'s node grants limit them on {@code kind}: some engine here binds the kind and gives them grants short of every node
     * ({@link com.ash.drishtiplatform.framework.enginehost.NodeGrants#limits}, the rule the lease of a hot file uses). One caller view per call,
     * built only when an engine binds the kind: a quality row or an issue view on a kind no engine reads costs one pass over the engines.
     */
    boolean nodeLimited(com.ash.drishtiplatform.api.kernel.security.Principal p, String kind) {
        PrincipalAccess caller = null;
        for (HostedEngine h : host.engines()) {
            if (h.binding() == null || h.binding().inputs().values().stream().noneMatch(b -> b.kinds().contains(kind))) {
                continue;
            }
            if (caller == null) {
                caller = new PrincipalAccess(p, entitlements, packs, Map.of(), grantEntries);
            }
            if (com.ash.drishtiplatform.framework.enginehost.NodeGrants.limits(com.ash.drishtiplatform.framework.enginehost.NodeGrants.of(h.file(), caller))) {
                return true;
            }
        }
        return false;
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
        return answer(engine, outputs, params, snapshot, new PrincipalAccess(p, entitlements, packs, rowRules, grantEntries));
    }

    @Override
    public EngineAnswer askAsServer(String module, String engine, List<String> outputs, Map<String, Object> params, Map<String, String> snapshot) {
        return answer(engine, outputs, params, snapshot, ViewerAccess.system("system:" + module));
    }

    @Override
    public Grants grants(String engine, com.ash.drishtiplatform.api.kernel.security.Principal p) {
        HostedEngine h = host.engine(engine).orElse(null);
        com.ash.drishtiplatform.api.engine.Visibility.Grants g = h == null ? null
                : com.ash.drishtiplatform.framework.enginehost.NodeGrants.of(h.file(), new PrincipalAccess(p, entitlements, packs, Map.of(), grantEntries));
        return g == null ? null : new Grants(g.all(), g.levels());
    }

    private EngineAnswer answer(String engine, List<String> outputs, Map<String, Object> params, Map<String, String> snapshot, ViewerAccess viewer) {
        try {
            HostedEngine h = host.require(engine);
            try (AutoCloseable counted = registry.known(engine) ? registry.enter(engine) : () -> { }) {
                return new HostedAnswer(h.answer(new HostedEngine.Ask(outputs, params, snapshot, RequestClass.INTERACTIVE, false), viewer));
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
