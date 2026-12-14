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
package com.ash.drishtiplatform.framework.server.model.mq;

import com.fasterxml.jackson.databind.JsonNode;

/** What a Transform's input is, from its shape (the questions a kind input runs are the server's {@code TransformInputs}). */
public final class KindInputs {

    private KindInputs() {
    }

    /** Whether an input names a pack kind rather than a model query. */
    public static boolean isKind(JsonNode in) {
        return in != null && in.isObject() && in.has("kind") && !in.has("model") && !in.has("select");
    }
}
