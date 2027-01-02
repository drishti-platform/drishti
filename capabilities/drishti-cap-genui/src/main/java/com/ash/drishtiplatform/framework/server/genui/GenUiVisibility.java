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

import com.ash.drishtiplatform.api.kernel.security.Principal;
import java.util.List;
import java.util.function.Predicate;

/**
 * Who sees which fragment (design 3.4: absent, not forbidden). Platform and site vocabulary (the Rachana libraries, the UI kit, the site's
 * own fragments) is everyone's. A fragment of a pack is seen only while the pack is on for the caller; a fragment of a module's pack
 * also needs the module on here. Switches are read at every call, never cached in the answer.
 */
public final class GenUiVisibility implements com.ash.drishtiplatform.framework.server.rachana.RachanaAsCaller {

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

    public GenUiVisibility(Access access) {
        this.access = access;
    }

    /** The test of one caller for what is LISTED: entitled and active (activation only decides listings, i9f module model section 3.3). */
    public Predicate<GenUiCatalogue.Entry> of(Principal who) {
        return e -> sees(who, e.pack(), e.module()) && listed(who, e.pack(), e.module()) && (!isLibrary(e) || listsLibrary(who, e.library()));
    }

    /** The test of one caller for a CALL (fetching one fragment by name): entitled, active or not. */
    public Predicate<GenUiCatalogue.Entry> ofCall(Principal who) {
        return e -> sees(who, e.pack(), e.module()) && (!isLibrary(e) || seesLibrary(who, e.library()));
    }

    /** A Rachana library's fragment (not the UI kit's or the site's own vocabulary, which are everyone's). */
    private static boolean isLibrary(GenUiCatalogue.Entry e) {
        return "library".equals(e.origin()) && !"kit".equals(e.library()) && !"site".equals(e.library());
    }

    /**
     * Whether the caller may FETCH the fragments of a Rachana library: it is everyone's, or some module that names it is on here and the
     * caller is entitled to it. Switches are read at every call; nothing per person is held.
     */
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

    /** Whether the library's fragments are LISTED for the caller: {@link #seesLibrary}, and (when not everyone's) the module is also in the caller's Drishti (activation). */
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

    /**
     * Whether a check made for the caller may use the module's functions and panel kinds: the module is on here and the caller is entitled to it.
     * A module that fails this is, for that caller, a module that is not installed.
     */
    public boolean usesModule(Principal who, String module) {
        return access.moduleOn(module) && access.moduleAllowed(who, module);
    }

    /**
     * The Rachana instance as the caller may use it ({@link com.ash.drishtiplatform.framework.rachana.DrishtiRachana#seenBy}): no function or
     * host kind of a module they may not use ({@link #usesModule}), no library they may not fetch ({@link #seesLibrary}), no fragment of a pack
     * they may not see ({@link #sees}). Every compile made for a caller takes this one.
     */
    @Override
    public com.ash.drishtiplatform.rachana.Rachana rachana(Principal who) {
        return com.ash.drishtiplatform.framework.rachana.DrishtiRachana.seenBy(new com.ash.drishtiplatform.framework.rachana.DrishtiRachana.Seen(
                m -> usesModule(who, m), l -> seesLibrary(who, l), p -> sees(who, p, null)));
    }

    /** Whether the caller sees the fragments of {@code pack} ({@link #sees} with no module named). */
    @Override
    public boolean seesPack(Principal who, String pack) {
        return sees(who, pack, null);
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
