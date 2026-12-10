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
package com.ash.drishtiplatform.framework.server.analytics.host;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import java.util.Map;
import java.util.List;

/**
 * Python items as Analytics reads them (a port: the item store and the Python manifest belong to the Python feature). A Python measure of a model query
 * and a Transform behind a derived dataset ask for the item's manifest through this; a site without the Python feature answers a refusal in words.
 */
public interface PythonItemSource {

    /** The parts of a Python manifest Analytics reads. */
    interface Manifest {
        /** The names of the inputs the item reads, in order. */
        List<String> inputs();

        /** The item's default parameters. */
        Map<String, Object> params();

        /** The item's source text. */
        String source();

        /** The whole manifest as a map (what the Python runner is handed). */
        Map<String, Object> toMap();
    }

    /** A Transform item as the server runs it for a derived dataset: the item, its published version and its manifest. */
    record TransformItem(String id, String title, int version, Manifest manifest) {}

    /**
     * The item {@code ref} as the caller reads it (id, title, version, status, draft, manifest as a map): the published version, or the working draft for
     * those who edit the item; {@code viaReport}: what names the item is a published report, so it is not asked to be readable by the caller itself.
     */
    Map<String, Object> describe(Principal p, String ref, boolean viaReport);

    /** The Transform a derived dataset names, as readers get it; refused in words when it is not a transform. */
    TransformItem transform(String ref);
}
