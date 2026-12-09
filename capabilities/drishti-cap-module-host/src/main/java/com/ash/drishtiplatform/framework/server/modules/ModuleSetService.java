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

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import java.util.List;

/**
 * The one door to the runtime that adds a package to, or removes one from, the running installation (docs/architecture/KERNEL_AND_MODULES.md,
 * "Adding and removing a module on a running install"). The CLI ({@code module add / remove}), Admin → Modules and the four-eyes approval all
 * come here after their checks; none of them touches a node itself. The node's service is {@link ModuleSets} (i9f MM06: add and remove on
 * one node, the one caller of the module snapshot's swap; the cluster rollout is MM07). {@link #UNAVAILABLE} answers a server with no such
 * bean: every call is refused in words and changes nothing: there is no fake success.
 */
public interface ModuleSetService {

    /** Why the refusal says nothing runs yet. */
    String NOT_YET = "not available on this server (it has no module set service: no override store or no module node): a module is added "
            + "or removed by its file in the modules folder and a restart";

    /**
     * A module to add.
     *
     * @param module    the id of an available package, or null when {@code file} is given
     * @param file      the absolute path of a {@code .dmod} on this machine, or null when {@code module} is given
     * @param entitle   who may use it at once: {@code admins} (the default), {@code everyone}, or roles separated by commas
     * @param reason    why (audited)
     * @param goWithout nodes the rollout need not wait for (the cluster rollout's {@code --go-without})
     */
    record Add(String module, String file, String entitle, String reason, List<String> goWithout) {
        public Add {
            goWithout = goWithout == null ? List.of() : List.copyOf(goWithout);
        }
    }

    /**
     * A module to remove.
     *
     * @param module the module's id
     * @param reason why (audited)
     */
    record Remove(String module, String reason) {}

    /**
     * What the runtime did.
     *
     * @param action  {@code add} or {@code remove}
     * @param module  the module's id
     * @param version the version added or removed, or null
     * @param state   the module-set state it reached: {@code active} (added and loaded where placed), {@code removed} (out of the set and
     *                unloaded), or for the cluster rollout {@code staged} or {@code leaving}
     * @param message one sentence for the person
     */
    record Outcome(String action, String module, String version, String state, String message) {}

    /** Whether a runtime stands behind this service. */
    boolean available();

    /** Adds the package; the caller has validated the request and decided who may ask (and the four eyes). */
    Outcome add(Add request, String actor);

    /** Removes the module; the caller has validated the request and decided who may ask (and the four eyes). */
    Outcome remove(Remove request, String actor);

    /** The service of a server whose node cannot add or remove a module while it runs: every call is refused in words (503, DRS-1032). */
    ModuleSetService UNAVAILABLE = new ModuleSetService() {
        @Override
        public boolean available() {
            return false;
        }

        @Override
        public Outcome add(Add request, String actor) {
            throw new DrishtiException(ErrorCode.MODULE_PART_UNAVAILABLE, "adding a module while the server runs is " + NOT_YET);
        }

        @Override
        public Outcome remove(Remove request, String actor) {
            throw new DrishtiException(ErrorCode.MODULE_PART_UNAVAILABLE, "removing a module while the server runs is " + NOT_YET);
        }
    };
}
