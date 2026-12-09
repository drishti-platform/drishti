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
package com.ash.drishtiplatform.framework.server.modules.host;

import com.ash.drishtiplatform.api.kernel.api.function.FunctionProvider;
import com.ash.drishtiplatform.framework.module.runtime.Contributions;

/** A module's functions (the kernel API's {@link FunctionProvider}) as Rachana's table entries: scalars, their arguments evaluated. */
final class RachanaFunctions {

    private RachanaFunctions() {
    }

    /** The arguments as plain values (a document's field is a node inside Rachana; a module's function takes its value). */
    private static java.util.List<Object> plain(java.util.List<Object> args) {
        java.util.List<Object> out = new java.util.ArrayList<>(args.size());
        for (Object a : args) {
            out.add(com.ash.drishtiplatform.rachana.el.Values.simplify(a));
        }
        return out;
    }

    /** Adds the module's functions to Rachana while it is loaded; the returned action takes them out (the module named as off). */
    static Runnable register(String moduleId, FunctionProvider provider, ModuleCallGuard guard) {
        FunctionProvider module = guard.guard(moduleId, Contributions.Surface.FUNCTION, FunctionProvider.class, provider);
        return com.ash.drishtiplatform.framework.rachana.DrishtiRachana.addFunctions(moduleId, new com.ash.drishtiplatform.rachana.el.FunctionProvider() {
            @Override
            public String source() {
                return module.source();
            }

            @Override
            public java.util.List<Provided> functions() {
                return module.functions().stream().map(f -> new Provided(f.name(), f.minArgs(), f.maxArgs(), f.args(), "scalar",
                        f.description(), "", (args, context) -> guard.run(moduleId, Contributions.Surface.FUNCTION, f.name(),
                                () -> f.body().apply(plain(args))))).toList();
            }
        });
    }
}
