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

import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

/**
 * A kind far larger than the scan limit (here the market_data pack's 28 sample curves against a limit of 3, as 500,000 against 20,000): a
 * pick list still finds what it names, because the sources' indexes narrow by it before the limit applies. The USD curves come last in the
 * samples, so a scan of the first 3 would never reach them. (The trading pack's 750 trades the test read before left with the banking module.)
 */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.sources.connectors-dir=${drishti.test.dir}/connectors/pick-list-scale", "drishti.sources.plugins.demo.settings.ticking=false", "drishti.packs.enabled=market_data",
        "drishti.search.max-scan=3"})
@AutoConfigureMockMvc
class PickListScaleTest {

    static {
        com.ash.drishtiplatform.framework.server.ConnectorFixtures.copy("pick-list-scale");
    }

    @Autowired MockMvc mvc;

    @Test
    void aPickListFindsWhatItNamesBeyondTheScanLimit() throws Exception {
        mvc.perform(get("/api/v1/search").param("q", "CRV CRV-USD")).andExpect(status().isOk())
                .andExpect(jsonPath("$.rows[*].ref.id").value(hasItem("CRV-USD-BASIS")))
                .andExpect(jsonPath("$.partial").value(true));                  // CRV-USD … names 4 curves; 3 are read
        mvc.perform(get("/api/v1/search").param("q", "CRV CRV-USD-PROJ")).andExpect(status().isOk())
                .andExpect(jsonPath("$.rows[0].ref.id").value("CRV-USD-PROJ")).andExpect(jsonPath("$.partial").value(false));
    }
}
