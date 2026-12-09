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
package com.ash.drishtiplatform.framework.server.genui;

import com.ash.drishtiplatform.api.kernel.api.security.Principal;
import java.util.function.Predicate;

/**
 * Who sees which fragment (design 3.4: absent, not forbidden). Platform and site vocabulary (the Rachana libraries, the UI kit, the site's
 * own fragments) is everyone's. A fragment of a pack is seen only while the pack is on for the caller; a fragment of a module's pack
 * also needs the module on here. Switches are read at every call, never cached in the answer.
 */
public final class GenUiVisibility {

    /** The questions the rule asks of the platform. */
    public interface Access {

        /** The module runs here (installed, licensed, enabled, its requirements on). */
        boolean moduleOn(String module);

        /**
         * The pack is on for the caller: switched on for the installation, not hidden, active for the caller, and (when the pack owns data
         * kinds) the caller's roles may open at least one of them. A pack that owns no kind, a fragment-only pack, needs no role.
         */
        boolean packVisible(Principal who, String pack);

        /** The module is on here and the caller is entitled to it (the access registry decides: i9f module model, section 3.2). */
        default boolean moduleAllowed(Principal who, String module) {
            return moduleOn(module);
        }

        /** The module is in the caller's Drishti (activation, MM11): only what lists (the tool lists, the catalogue search) asks this; a call asks {@link #moduleAllowed}. */
        default boolean moduleActive(Principal who, String module) {
            return moduleAllowed(who, module);
        }

        /** The module that owns the pack (a manifest lists it), or null. */
        String moduleOfPack(String pack);
    }

    private final Access access;

    public GenUiVisibility(Access access) {
        this.access = access;
    }

    /** The test of one caller for what is LISTED: entitled and active (activation only decides listings, i9f module model section 3.3). */
    public Predicate<GenUiCatalogue.Entry> of(Principal who) {
        return e -> sees(who, e.pack(), e.module()) && listed(who, e.pack(), e.module());
    }

    /** The test of one caller for a CALL (fetching one fragment by name): entitled, active or not. */
    public Predicate<GenUiCatalogue.Entry> ofCall(Principal who) {
        return e -> sees(who, e.pack(), e.module());
    }

    private boolean listed(Principal who, String pack, String module) {
        if (pack == null) {
            return true;
        }
        String owner = module != null ? module : access.moduleOfPack(pack);
        return owner == null || access.moduleActive(who, owner);
    }

    /** Whether the caller sees what belongs to {@code pack} (null: platform or site vocabulary, everyone's) and {@code module} (null: none). */
    public boolean sees(Principal who, String pack, String module) {
        if (pack == null) {
            return true;
        }
        String owner = module != null ? module : access.moduleOfPack(pack);
        return (owner == null || access.moduleAllowed(who, owner)) && access.packVisible(who, pack);
    }

    /** The module that owns the pack, or null. */
    public String moduleOfPack(String pack) {
        return access.moduleOfPack(pack);
    }
}
