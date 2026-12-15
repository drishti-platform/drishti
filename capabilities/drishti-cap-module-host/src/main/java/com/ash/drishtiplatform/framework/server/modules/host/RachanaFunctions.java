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

import com.ash.drishtiplatform.api.kernel.function.FunctionProvider;
import com.ash.drishtiplatform.framework.module.runtime.Contributions;

/** A module's functions (the kernel API's {@link FunctionProvider}) as Rachana's table entries: scalars, their arguments evaluated. */
public final class RachanaFunctions {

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
        return add(moduleId, module, (name, body) -> guard.run(moduleId, Contributions.Surface.FUNCTION, name, body));
    }

    /**
     * Adds the scalar functions of the platform itself (a provider of the kernel API's shape, under the name {@code owner}, e.g. {@code core}: {@code call()} of the
     * function catalogue) to Rachana: the same entry as a module's, with no module guard. The registration is process-wide: the returned action takes it out, and the caller
     * runs it when its context closes (a bean holds it with {@code Scope.hold}), or the provider and everything it reaches stay reachable after the close.
     */
    public static Runnable registerPlatform(String owner, FunctionProvider provider) {
        return add(owner, provider, (name, body) -> body.get());
    }

    private static Runnable add(String owner, FunctionProvider module, java.util.function.BiFunction<String, java.util.function.Supplier<Object>, Object> run) {
        return com.ash.drishtiplatform.framework.rachana.DrishtiRachana.addFunctions(owner, new com.ash.drishtiplatform.rachana.el.FunctionProvider() {
            @Override
            public String source() {
                return module.source();
            }

            @Override
            public java.util.List<Provided> functions() {
                return module.functions().stream().map(f -> new Provided(f.name(), f.minArgs(), f.maxArgs(), f.args(), "scalar",
                        f.description(), "", (args, context) -> run.apply(f.name(), () -> f.body().apply(plain(args))))).toList();
            }
        });
    }
}
