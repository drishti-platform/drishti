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
package com.ash.drishtiplatform.framework.server.rachana;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import java.util.List;

/**
 * The one rule of what a person may use of Rachana (absent, not forbidden): a module's functions and panel kinds while the module is on and
 * they are entitled to it; a Rachana library when it is everyone's or a module that names it is theirs; a pack's fragments while the pack is
 * on for them and they are entitled to the module that owns it. Platform and site vocabulary is everyone's. Switches are read at every call.
 */
public final class RachanaVisibility implements RachanaAsCaller {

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

        /**
         * The caller's roles entitle them to the module whether or not it runs now: what decides whether a stopped module may be named to
         * them as off. By default, {@link #moduleAllowed}.
         */
        default boolean moduleEntitled(Principal who, String module) {
            return moduleAllowed(who, module);
        }

        /** The module is in the caller's Drishti (activation, MM11): only what lists asks this; a call asks {@link #moduleAllowed}. */
        default boolean moduleActive(Principal who, String module) {
            return moduleAllowed(who, module);
        }

        /** The module that owns the pack (a manifest lists it), or null. */
        String moduleOfPack(String pack);

        /** The modules whose manifest names the fragment library ({@code libraries:}), in the registry's order; none by default. */
        default List<String> modulesOfLibrary(String library) {
            return List.of();
        }

        /** True when the library is everyone's: a framework library, or a site folder's that no module names. True by default. */
        default boolean libraryEveryones(String library) {
            return true;
        }
    }

    private final Access access;

    public RachanaVisibility(Access access) {
        this.access = access;
    }

    /** The platform's answers this rule reads. */
    public Access access() {
        return access;
    }

    /** Whether the caller may FETCH the fragments of a Rachana library: it is everyone's, or some module that names it is on here and theirs. */
    public boolean seesLibrary(Principal who, String library) {
        if (access.libraryEveryones(library)) {
            return true;
        }
        for (String m : access.modulesOfLibrary(library)) {
            if (access.moduleOn(m) && access.moduleAllowed(who, m)) {
                return true;
            }
        }
        return false;
    }

    /** Whether the library's fragments are LISTED for the caller: {@link #seesLibrary}, and (when not everyone's) the module is also active for them. */
    public boolean listsLibrary(Principal who, String library) {
        if (access.libraryEveryones(library)) {
            return true;
        }
        for (String m : access.modulesOfLibrary(library)) {
            if (access.moduleOn(m) && access.moduleAllowed(who, m) && access.moduleActive(who, m)) {
                return true;
            }
        }
        return false;
    }

    /** Whether the caller sees what belongs to {@code pack} (null: platform or site vocabulary, everyone's) and {@code module} (null: none). */
    public boolean sees(Principal who, String pack, String module) {
        if (pack == null) {
            return true;
        }
        String owner = module != null ? module : access.moduleOfPack(pack);
        return (owner == null || access.moduleAllowed(who, owner)) && access.packVisible(who, pack);
    }

    /** Whether the caller sees the fragments of {@code pack} ({@link #sees} with no module named). */
    @Override
    public boolean seesPack(Principal who, String pack) {
        return sees(who, pack, null);
    }

    /** Whether a compile made for the caller may use the module's functions and panel kinds: it is on here and they are entitled to it. */
    @Override
    public boolean usesModule(Principal who, String module) {
        return access.moduleOn(module) && access.moduleAllowed(who, module);
    }

    /**
     * The Rachana instance as the caller may use it ({@link com.ash.drishtiplatform.framework.rachana.DrishtiRachana#seenBy}): no function or
     * host kind of a module they may not use, no library they may not fetch, no fragment of a pack they may not see.
     */
    @Override
    public com.ash.drishtiplatform.rachana.Rachana rachana(Principal who) {
        return com.ash.drishtiplatform.framework.rachana.DrishtiRachana.seenBy(new com.ash.drishtiplatform.framework.rachana.DrishtiRachana.Seen(
                m -> usesModule(who, m), l -> seesLibrary(who, l), p -> sees(who, p, null)));
    }

    /** Whether a stopped module may be named to the caller as off ({@link Access#moduleEntitled}); anyone else reads its functions as unknown. */
    @Override
    public boolean entitledTo(Principal who, String module) {
        return access.moduleEntitled(who, module);
    }

    /** Whether the caller may use the host kind {@code kind}: a kernel kind (no module declares it), or a kind of a module they may use. */
    public boolean usesHostKind(Principal who, String kind) {
        String module = com.ash.drishtiplatform.framework.rachana.DrishtiRachana.moduleOfHostKind(kind);
        return module == null || usesModule(who, module);
    }

    /** The module that owns the pack, or null. */
    public String moduleOfPack(String pack) {
        return access.moduleOfPack(pack);
    }

    /** The module is on, the person is entitled to it and it is active for them (what an action of the module needs). */
    public boolean moduleOpen(Principal who, String module) {
        return access.moduleOn(module) && access.moduleAllowed(who, module) && access.moduleActive(who, module);
    }
}
