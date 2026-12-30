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
package com.ash.drishtiplatform.framework.engine.shape;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.graph.GraphProperties;
import com.ash.drishtiplatform.framework.graph.ReferenceCatalog;
import com.ash.drishtiplatform.framework.inference.Semantics;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** A field a pack scopes to its own kinds is read as its link only when the samples are of those kinds. */
@Tag("kernel")
class ShapeScopedFieldTest {

    @Test
    void theSamplesKindDecidesWhichDefinitionLinks() {
        var scoped = new GraphProperties.FieldRef(null, null, null,
                Map.of("lending", new GraphProperties.Scoped("borrower", "Borrower", List.of("loan")),
                        "exposures", new GraphProperties.Scoped("cva-exposure", "Exposure", List.of("capital"))));
        ShapeService s = new ShapeService(BuilderProperties.defaults(), Semantics.defaults(),
                new ReferenceCatalog(new GraphProperties(List.of(), Map.of("zz_key", scoped), null, null, null)));
        List<Sample> samples = List.of(new Sample("a", ShapeTestSupport.json("{\"zz_key\":\"C 1\"}")));
        assertThat(s.infer(samples, "loan").roles().get("$.zz_key").kind()).isEqualTo("borrower");
        assertThat(s.infer(samples, "capital").roles().get("$.zz_key").kind()).isEqualTo("cva-exposure");
        var other = s.infer(samples, "trade").roles().get("$.zz_key");
        assertThat(other == null ? null : other.kind()).isNull();
    }
}
