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
import com.ash.drishtiplatform.rachana.Rachana;

/**
 * Rachana as one caller may use it: every route that compiles, edits or lists Sutra vocabulary for a person asks this, never the instance now
 * for everyone. A module the caller is not entitled to is a module that is not installed (no function, no panel kind), and a pack fragment
 * they may not see is not there, so an answer about a hidden name is the answer about a name that does not exist.
 */
public interface RachanaAsCaller {

    /** The instance as {@code who} may use it (the same instance for every caller refused the same names). */
    Rachana rachana(Principal who);

    /**
     * The instance as {@code who} may use it through {@code rules}, closed when either is missing (no module's function or kind, no library,
     * no pack fragment): a route whose rule is not wired answers as for a caller entitled to nothing, never as the instance for everyone.
     */
    static Rachana of(RachanaAsCaller rules, Principal who) {
        return rules != null && who != null ? rules.rachana(who)
                : com.ash.drishtiplatform.framework.rachana.DrishtiRachana.seenBy(new com.ash.drishtiplatform.framework.rachana.DrishtiRachana.Seen(m -> false, l -> false, p -> false));
    }

    /** Whether {@code who} sees the fragments of {@code pack} (the pack is on for them and they are entitled to the module that owns it). */
    boolean seesPack(Principal who, String pack);

    /** Whether {@code who} sees the shared fragment {@code blockName}: the kit's and the site's (no {@code <pack>/}) are everyone's. */
    default boolean seesBlock(Principal who, String blockName) {
        int slash = blockName == null ? -1 : blockName.indexOf('/');
        return slash <= 0 || seesPack(who, blockName.substring(0, slash));
    }

    /** The shared fragments as {@code who} sees them: one of a pack they may not see is not found (as one that does not exist). */
    default com.ash.drishtiplatform.rachana.parse.FragmentResolver blocks(Principal who) {
        return com.ash.drishtiplatform.framework.rachana.DrishtiRachana.blocksSeen(p -> seesPack(who, p));
    }

    /** Whether the caller may use the module now (on, and theirs): the names of one they may not use are never listed to them. */
    boolean usesModule(Principal who, String module);

    /** Whether a stopped module may be named to {@code who} as off (they are entitled to it); to anyone else its functions are unknown. */
    boolean entitledTo(Principal who, String module);
}
