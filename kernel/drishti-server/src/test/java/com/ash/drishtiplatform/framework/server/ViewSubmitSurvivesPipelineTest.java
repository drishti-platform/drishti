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
package com.ash.drishtiplatform.framework.server;
import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.EntityDocument;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.Provenance;
import com.ash.drishtiplatform.framework.common.JsonCodec;
import com.ash.drishtiplatform.framework.engine.ViewPipeline;
import com.ash.drishtiplatform.rachana.model.Sutra;
import com.ash.drishtiplatform.rachana.view.ViewModel;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/** A Sutra with {@code submit:} keeps its buttons in the ViewModel the server builds (the pipeline's own constructor call once dropped them). */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.sources.plugins.demo.settings.ticking=false", "drishti.packs.enabled=finance"})
class ViewSubmitSurvivesPipelineTest {

    @Autowired ViewPipeline pipeline;
    @Autowired JsonCodec codec;

    static final Sutra SUTRA = com.ash.drishtiplatform.framework.rachana.DrishtiRachana.parser().parse("""
            rachana: 1.4
            sutra: submit-buttons
            version: 1
            match: { kind: trade }
            title: { pill: Trade, id: $.tradeId }
            controls:
              - { id: region, kind: dropdown, label: Region, options: "$.regions", default: first }
            submit:
              - { label: Apply, controls: [region] }
            panels:
              - { id: note, kind: metric, label: Trade, value: $.tradeId }
            """, "submit-buttons.sutra.yaml", "test");

    @Test
    void aSutraWithSubmitKeepsItInTheServerBuiltViewModel() {
        EntityDocument doc = new EntityDocument(EntityRef.of("trade", "IRS-1001"),
                codec.read("{\"tradeId\": \"IRS-1001\", \"regions\": [\"EMEA\", \"APAC\"]}"), new Provenance("test", 1, Instant.now(), false));
        ViewModel v = pipeline.preview(Optional.of(SUTRA), doc);
        assertThat(v.submit()).isNotNull().hasSize(1);
        assertThat(v.submit().get(0)).containsEntry("label", "Apply");
    }
}
