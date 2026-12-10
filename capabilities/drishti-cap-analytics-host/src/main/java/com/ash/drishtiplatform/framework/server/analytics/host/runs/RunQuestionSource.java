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
package com.ash.drishtiplatform.framework.server.analytics.host.runs;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.server.analytics.host.query.Footprints;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.Map;
import java.util.Optional;

/**
 * A kind of question a run can be made from that Analytics does not own (a port): the four calls {@code RunSources} makes on the report service for
 * a report visual. The report grammar and the visuals belong to Rupaka; the platform registers the source of the kind it holds, and a site without
 * Rupaka has no source for {@code report}, so such a run is refused in words.
 */
public interface RunQuestionSource {

    /** The access profile one answer may be shared under: the reader's security signature and the definition the answer is made from. */
    record Shared(String signature, String definition) {}

    /** A question's title and one part's (a report's and one visual's); either null when it has none or cannot be read. */
    record Titles(String report, String visual) {}

    /** The kind of question this source answers ({@code report}). */
    String kind();

    /** The answer of one part of a question, as the caller. */
    Map<String, Object> query(Principal p, String id, String page, String visual, JsonNode state);

    /** What the part would read, from metadata only; empty when it cannot be sized without reading. */
    Optional<Footprints.Footprint> footprint(Principal p, String id, String page, String visual, JsonNode state);

    /** The access profile the answer may be shared under; empty, so the answer stays the viewer's own, when it depends on who views it or cannot be told. */
    Optional<Shared> accessProfile(Principal p, String id, String page, String visual, JsonNode state);

    /** The titles of the question and of the part. */
    Titles titles(Principal p, String id, String page, String visual);
}
