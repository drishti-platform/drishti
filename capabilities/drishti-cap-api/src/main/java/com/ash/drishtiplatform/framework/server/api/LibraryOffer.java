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

package com.ash.drishtiplatform.framework.server.api;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.rachana.DrishtiRachana;
import com.ash.drishtiplatform.framework.rachana.ModuleLibraryNames;
import com.ash.drishtiplatform.framework.server.genui.GenUiVisibility;
import com.ash.drishtiplatform.rachana.lib.LibraryBundle;
import com.ash.drishtiplatform.rachana.lib.LibraryRef;
import com.ash.drishtiplatform.rachana.lib.LibrarySet;
import java.util.List;
import java.util.Optional;

/**
 * The libraries a person is offered, for a module that reaches {@code server.api} and not {@code server.genui} (Rūpaka's Studio): a thin
 * facade over {@link GenUiVisibility}, the one place the rule lives. Nothing per person is held; the library set is read at every call because
 * the framework may re-resolve it when a module is installed or removed (a call that straddles that gets an empty {@link Optional}, never an error).
 */
public final class LibraryOffer {

    private final GenUiVisibility visibility;
    private final ModuleLibraryNames named;

    /**
     * @param visibility the rule
     * @param named      the names the installed modules list, for {@link #problems()}; null when there is no module host
     */
    public LibraryOffer(GenUiVisibility visibility, ModuleLibraryNames named) {
        this.visibility = visibility;
        this.named = named;
    }

    /** Whether the person may fetch the library's fragments (offered or not in their Drishti). */
    public boolean sees(Principal who, String library) {
        return visibility.seesLibrary(who, library);
    }

    /** Whether the library is listed for the person. */
    public boolean lists(Principal who, String library) {
        return visibility.listsLibrary(who, library);
    }

    /** The resolved library names listed for the person, sorted. */
    public List<String> names(Principal who) {
        return set().resolver().list().stream().map(LibraryRef::name).distinct().filter(n -> lists(who, n)).sorted().toList();
    }

    /** The library set now (read at every call). */
    public LibrarySet set() {
        return DrishtiRachana.libraries();
    }

    /** One resolved library's files; empty when it is not resolved (also when a re-resolve just removed it). */
    public Optional<LibraryBundle> bundle(String name) {
        try {
            return set().resolver().resolve(name, "");
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    /** The names an installed module lists that the library set does not resolve (a module names a library that is not installed here). */
    public List<String> problems() {
        if (named == null) {
            return List.of();
        }
        LibrarySet s = set();
        return named.names().stream().distinct().sorted().filter(n -> s.resolver().resolve(n, "").isEmpty()).toList();
    }
}
