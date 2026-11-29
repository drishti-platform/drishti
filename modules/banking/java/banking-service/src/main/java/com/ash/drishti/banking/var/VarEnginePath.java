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
package com.ash.drishti.banking.var;

import com.ash.drishti.api.error.DrishtiException;
import com.ash.drishti.api.error.ErrorCode;
import com.ash.drishti.banking.compute.var.ScopeExpr;
import com.ash.drishti.banking.compute.var.ScopeResolver;
import com.ash.drishti.compute.vector.OrdinalSet;
import com.ash.drishti.kernel.api.security.Principal;
import com.ash.drishti.kernel.api.services.EngineAnswer;
import com.ash.drishti.kernel.api.services.EngineTable;
import com.ash.drishti.kernel.api.services.Engines;
import com.ash.drishti.kernel.api.services.Kernel;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * R2 (docs/plans/R2_CUT_PLAN.md, "Switching a route"): the VaR routes answered by Drishti Risk's market-risk engine through the kernel's
 * {@link Engines} service, never by a Risk type. One switch per route family, {@code drishti.module.banking.var.route}: {@code engine}
 * (the shipped default, i8: Drishti Risk's JAR is in {@code lib/engines}) or {@code in-tree} (the rollback, {@code DRISHTI_VAR_ROUTE=in-tree}); a request may name its path ({@code path=engine} or
 * {@code path=in-tree}) so both answers can be compared on one server. The engine's figures are unrounded; the route rounds them to whole
 * units as the in-tree route does.
 */
@Component
public class VarEnginePath extends VarEngineWhatIf {

    static final String SETTING = "drishti.module.banking.var.route";   // engines/var.yaml

    VarEnginePath(ObjectProvider<Engines> engines, Environment env, ObjectProvider<VarService> service,
            ObjectProvider<com.ash.drishti.banking.RiskLimits> limits) {
        super(engines, env, service, limits);
    }

    /** True when this request is answered by the engine: its own {@code path}, else the family's switch. */
    public boolean engine(String requested) {
        String p = requested != null && !requested.isBlank() ? requested : env.getProperty(SETTING, "in-tree");
        return switch (p.trim().toLowerCase(Locale.ROOT)) {
            case "engine" -> true;
            case "in-tree" -> false;
            default -> throw new DrishtiException(ErrorCode.BAD_REQUEST, "path is engine or in-tree, not " + p);
        };
    }

    static final String CONSUMERS_SETTING = "drishti.module.banking.var.consumers.route";   // engines/var.yaml

    /** True when what reads VaR figures inside Drishti (the role Homes) asks the engine: the consumers' family switch. */
    public boolean consumers() {
        String p = env.getProperty(CONSUMERS_SETTING, "in-tree");
        return switch (p.trim().toLowerCase(Locale.ROOT)) {
            case "engine" -> true;
            case "in-tree" -> false;
            default -> throw new DrishtiException(ErrorCode.BAD_REQUEST, CONSUMERS_SETTING + " is engine or in-tree, not " + p);
        };
    }

    /** Whether the engine runs here (what a consumer's {@code on()} says on the engine path). */
    public boolean running() {
        Engines e = engines.get();
        return e != null && e.running(ENGINE);
    }
}
