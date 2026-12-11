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

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * The one list of themes: the file Drishti Elements generates from its token sheet ({@code themes/drishti-themes.json}, copied from the
 * vendored Elements tree into this jar's {@code elements/} folder by the build). The settings allow-list reads it; no theme name is
 * written in Java.
 */
final class ThemeList {

    private static final String RESOURCE = "elements/drishti-themes.json";

    private ThemeList() { }

    /** Every theme id, in menu order. */
    static Set<String> ids() {
        try (InputStream in = ThemeList.class.getClassLoader().getResourceAsStream(RESOURCE)) {
            if (in == null) {
                throw new IllegalStateException(RESOURCE + " is not on the class path: the build copies it from vendor/drishti-elements");
            }
            Set<String> ids = new LinkedHashSet<>();
            for (JsonNode t : new ObjectMapper().readTree(in).path("themes")) {
                ids.add(t.path("id").asText());
            }
            if (ids.isEmpty()) {
                throw new IllegalStateException(RESOURCE + " lists no theme");
            }
            return Set.copyOf(ids);
        } catch (IOException e) {
            throw new IllegalStateException("cannot read " + RESOURCE, e);
        }
    }
}
