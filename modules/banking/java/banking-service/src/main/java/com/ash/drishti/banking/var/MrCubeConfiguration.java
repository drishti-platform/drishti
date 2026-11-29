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

import com.ash.drishti.bicompute.core.PivotCore;
import com.ash.drishti.server.engines.BasicEngine;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The market-risk cube (bi/README.md#29-the-mr-cube-preset) as a compute engine, {@code mr-cube} (ADMIN_GUIDE.md, {@code config/engines/mr-cube.yaml}):
 * not a second aggregation engine but the pivot engine's VaR source with the MR lens. It needs the VaR engine and the pivot engine and uses
 * the sensitivities and FRTB-SA engines softly (with them off, DV01, CS01, SBM, the ladder and the heat map are not offered). Off, its API
 * ({@code /api/v1/pivot/mr}) answers {@code 404 DRS-1020}, the VaR source offers VaR, ES, PV and trades by the positions' columns only, the
 * {@code MCUBE} word, its menu entry and Help pages are gone, and its kept dimension codes are released.
 */
@Configuration
public class MrCubeConfiguration {

    /** The settings: {@code drishti.cube.mr.*}, and the ones the banking module owns from {@code drishti.module.banking.*} (the manifest's settings). */
    @Bean
    public MrCubeProperties mrCubeProperties(org.springframework.core.env.Environment env) {
        return com.ash.drishti.banking.ModuleBound.bind(env, "drishti.cube.mr", MrCubeProperties.class, java.util.Map.ofEntries(java.util.Map.entry("sbm-max-cells", "mr-cube.sbm-max-cells")));
    }

    /** The VaR provider the pivot engine was built with (PivotConfiguration), whose MR lens these beans serve. */
    static VarPivotProvider provider(PivotCore core) {
        return core.providers().stream().filter(VarPivotProvider.class::isInstance).map(VarPivotProvider.class::cast).findFirst()
                .orElseThrow(() -> new IllegalStateException("the pivot engine has no VaR provider: the MR cube needs the VaR engine"));
    }

    /**
     * The VaR source of the pivot engine, with the MR cube's lens (KERNEL_AND_MODULES.md J1: the pivot engine asks every
     * {@link com.ash.drishti.kernel.api.pivot.PivotSourceProvider}; it names no module's source).
     */
    /** The VaR source, made once when first asked (the pivot engine asks at its start, or the module host when banking loads as a module). */
    public static final class VarPivotSource implements com.ash.drishti.kernel.api.pivot.PivotSourceProvider {
        private final java.util.function.Supplier<VarPivotProvider> make;
        private volatile VarPivotProvider made;

        VarPivotSource(java.util.function.Supplier<VarPivotProvider> make) {
            this.make = make;
        }

        @Override
        public VarPivotProvider provider() {
            VarPivotProvider p = made;
            if (p == null) {
                synchronized (this) {
                    if (made == null) {
                        made = make.get();
                    }
                    p = made;
                }
            }
            return p;
        }
    }

    @Bean
    public VarPivotSource varPivotSource(org.springframework.beans.factory.ObjectProvider<VarService> var,
            org.springframework.beans.factory.ObjectProvider<MrCubeProperties> mr,
            org.springframework.beans.factory.ObjectProvider<com.ash.drishti.banking.frtb.FrtbService> frtb, org.springframework.core.env.Environment env,
            org.springframework.beans.factory.ObjectProvider<com.ash.drishti.server.engines.EngineRegistry> engines,
            org.springframework.beans.factory.ObjectProvider<VarParametricProperties> parametric,
            org.springframework.beans.factory.ObjectProvider<VarEnginePath> enginePath) {
        return new VarPivotSource(() -> {
            VarService v = var.getIfAvailable();
            if (v == null) {
                return null;
            }
            boolean mrSwitch = env.getProperty("drishti.engines.mr-cube.enabled", Boolean.class, false);
            return new VarPivotProvider(v, () -> com.ash.drishti.server.pivot.PivotConfiguration.running(engines, "var", true),
                    () -> com.ash.drishti.server.pivot.PivotConfiguration.running(engines, "mr-cube", mrSwitch), mr.getIfAvailable(MrCubeProperties::defaults),
                    () -> com.ash.drishti.server.pivot.PivotConfiguration.running(engines, "frtb-sa", true) ? MrCubeExtras.running(frtb.getIfAvailable()) : null)
                    .parametric(parametric.getIfAvailable())
                    .engine(new EngineVectors(enginePath.getIfAvailable()));   // i9a step 10: the engine's vectors on var.route=engine
        });
    }

    @Bean
    public MrCubeExtras mrCubeExtras(VarService svc, PivotCore core, VarPivotSource source, com.ash.drishti.banking.RiskLimits limits,
            org.springframework.beans.factory.ObjectProvider<VarEnginePath> enginePath) {
        VarPivotProvider p = source.provider();
        if (p == null) {
            throw new IllegalStateException("the pivot engine has no VaR provider: the MR cube needs the VaR engine");
        }
        return new MrCubeExtras(svc, core, p, limits, enginePath.getIfAvailable());
    }

    @Bean
    public BasicEngine mrCubeComputeEngine(MrCubeExtras extras) {
        VarPivotProvider p = extras.provider();
        return new BasicEngine("mr-cube").onStop(p::release).memory(p::bytes);
    }
}
