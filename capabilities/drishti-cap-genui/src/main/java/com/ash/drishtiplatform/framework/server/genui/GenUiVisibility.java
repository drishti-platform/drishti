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
import com.ash.drishtiplatform.framework.server.rachana.RachanaVisibility;
import java.util.function.Predicate;

/**
 * Who sees which fragment (design 3.4: absent, not forbidden), for the GenUI catalogue: the one rule of what a person may use of Rachana
 * ({@link RachanaVisibility}) with the catalogue's listing on top (what is listed also needs the module active for the caller). Switches are
 * read at every call, never cached in the answer.
 */
public final class GenUiVisibility {

    /** The questions the rule asks of the platform ({@link RachanaVisibility.Access}). */
    public interface Access extends RachanaVisibility.Access {
    }

    private final RachanaVisibility rules;

    public GenUiVisibility(RachanaVisibility.Access access) {
        this(new RachanaVisibility(access));
    }

    public GenUiVisibility(RachanaVisibility rules) {
        this.rules = rules;
    }

    /** The rule this catalogue view is built on. */
    public RachanaVisibility rules() {
        return rules;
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

    private boolean listed(Principal who, String pack, String module) {
        if (pack == null) {
            return true;
        }
        String owner = module != null ? module : rules.access().moduleOfPack(pack);
        return owner == null || rules.access().moduleActive(who, owner);
    }

    /** {@link RachanaVisibility#seesLibrary}. */
    public boolean seesLibrary(Principal who, String library) {
        return rules.seesLibrary(who, library);
    }

    /** {@link RachanaVisibility#listsLibrary}. */
    public boolean listsLibrary(Principal who, String library) {
        return rules.listsLibrary(who, library);
    }

    /** {@link RachanaVisibility#sees}. */
    public boolean sees(Principal who, String pack, String module) {
        return rules.sees(who, pack, module);
    }

    /** {@link RachanaVisibility#usesModule}. */
    public boolean usesModule(Principal who, String module) {
        return rules.usesModule(who, module);
    }

    /** {@link RachanaVisibility#rachana}: every compile made for a caller takes this one. */
    public com.ash.drishtiplatform.rachana.Rachana rachana(Principal who) {
        return rules.rachana(who);
    }

    /** {@link RachanaVisibility#usesHostKind}. */
    public boolean usesHostKind(Principal who, String kind) {
        return rules.usesHostKind(who, kind);
    }

    /** The module that owns the pack, or null. */
    public String moduleOfPack(String pack) {
        return rules.moduleOfPack(pack);
    }

    /** {@link RachanaVisibility#moduleOpen}. */
    public boolean moduleOpen(Principal who, String module) {
        return rules.moduleOpen(who, module);
    }
}
