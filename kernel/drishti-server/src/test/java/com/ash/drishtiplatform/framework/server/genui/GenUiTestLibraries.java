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

import com.ash.drishtiplatform.framework.rachana.DrishtiLibraries;
import com.ash.drishtiplatform.framework.rachana.DrishtiRachana;
import com.ash.drishtiplatform.framework.rachana.LibraryProperties;
import java.util.List;

/**
 * The test settings of the GenUI tests that read a library the framework does not offer by default (production offers
 * {@link LibraryProperties#FRAMEWORK_LIBRARIES}): the test opts into the bundled libraries it uses, and puts the instance back after.
 */
final class GenUiTestLibraries {

    private GenUiTestLibraries() {
    }

    /** The bundled libraries these tests use: {@code core}, {@code ai}, {@code ops} and {@code finance}. */
    static final List<String> USED = List.of("core", "ai", "ops", "finance");

    /** Offers {@link #USED} to Rachana; the returned action restores the instance as it was. */
    static Runnable open() {
        Runnable back = DrishtiRachana.keep();
        DrishtiRachana.libraries(DrishtiLibraries.of(new LibraryProperties(null, null, null, USED)));
        return back;
    }

    /** Offers only what production offers by default ({@link LibraryProperties#FRAMEWORK_LIBRARIES}: core, ai, ops); the returned action restores the instance. */
    static Runnable openDefaults() {
        Runnable back = DrishtiRachana.keep();
        DrishtiRachana.libraries(DrishtiLibraries.of(new LibraryProperties(null, null, null, null)));
        return back;
    }
}
