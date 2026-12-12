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

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ash.drishtiplatform.framework.server.security.TokenVerifier;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** W21: personal settings are validated, per user, patched field by field, and default when unset. */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.sources.plugins.demo.settings.ticking=false", "drishti.security.enabled=true",
        "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long"})
@AutoConfigureMockMvc
class SettingsTest {

    @Autowired MockMvc mvc;
    @Autowired TokenVerifier tokens;

    private ResultActions patchAs(String user, String body) throws Exception {
        return mvc.perform(patch("/api/v1/me/settings").header("Authorization", "Bearer " + tokens.mint(user, List.of("viewer"), 60))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    /** The reader's refresh choices (RACHANA_REFERENCE.md 9): per screen, a patch replaces the screens it names and keeps the rest; checked. */
    @Test
    void refreshChoicesArePerScreenAndChecked() throws Exception {
        String cy = "cy-" + System.nanoTime();
        patchAs(cy, "{\"refresh\":{\"trade/my-desk\":{\"all\":true,\"panels\":{\"curve\":{\"paused\":true,\"every\":60}}}}}").andExpect(status().isOk())
                .andExpect(jsonPath("$.refresh['trade/my-desk'].all").value(true))
                .andExpect(jsonPath("$.refresh['trade/my-desk'].panels.curve.every").value(60));
        patchAs(cy, "{\"refresh\":{\"book/other\":{\"all\":false}}}").andExpect(jsonPath("$.refresh['trade/my-desk'].all").value(true))
                .andExpect(jsonPath("$.refresh['book/other'].all").value(false));
        patchAs(cy, "{\"refresh\":{\"trade/my-desk\":null}}").andExpect(jsonPath("$.refresh['trade/my-desk']").doesNotExist());
        patchAs(cy, "{\"refresh\":{\"not a screen\":{}}}").andExpect(status().isBadRequest());
        patchAs(cy, "{\"refresh\":{\"trade/x\":{\"panels\":{\"p\":{\"every\":0}}}}}").andExpect(status().isBadRequest());
        patchAs(cy, "{\"refresh\":{\"trade/x\":{\"all\":\"yes\"}}}").andExpect(status().isBadRequest());
    }

    /** The role Home's per-person state is the Homes API's, not a settings key: the settings refuse it (HomeStateTest holds its rules). */
    @Test
    void theRoleHomeStateIsNotASetting() throws Exception {
        patchAs("ana-" + System.nanoTime(), "{\"homeCards\":{\"pins\":[\"var\"]}}").andExpect(status().isBadRequest());
    }

    /** The lens and the edition landing a person chose (LENSES.md 8) are kept and read back, as the console needs them. */
    @Test
    void theLensAndTheChosenLandingAreReadBack() throws Exception {
        String cy = "cy-" + System.nanoTime();
        String bearer = "Bearer " + tokens.mint(cy, List.of("viewer"), 60);
        mvc.perform(get("/api/v1/me/settings").header("Authorization", bearer))
                .andExpect(jsonPath("$.lens").isEmpty()).andExpect(jsonPath("$.homeLanding").isEmpty());
        patchAs(cy, "{\"lens\":\"risk\",\"homeLanding\":\"map\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.lens").value("risk")).andExpect(jsonPath("$.homeLanding").value("map"));
        mvc.perform(get("/api/v1/me/settings").header("Authorization", bearer))
                .andExpect(jsonPath("$.lens").value("risk")).andExpect(jsonPath("$.homeLanding").value("map"));
        patchAs(cy, "{\"lens\":null}").andExpect(jsonPath("$.lens").isEmpty()).andExpect(jsonPath("$.homeLanding").value("map"));
        // Drishti Trading's View as (LENSES.md 14): a trader or a desk, kept and read back; anything else refused
        patchAs(cy, "{\"tradingView\":\"trader:TRDR-ASHAH\"}").andExpect(status().isOk()).andExpect(jsonPath("$.tradingView").value("trader:TRDR-ASHAH"));
        mvc.perform(get("/api/v1/me/settings").header("Authorization", bearer)).andExpect(jsonPath("$.tradingView").value("trader:TRDR-ASHAH"));
        patchAs(cy, "{\"tradingView\":\"book:X\"}").andExpect(status().isBadRequest());
        patchAs(cy, "{\"tradingView\":null}").andExpect(jsonPath("$.tradingView").isEmpty());
        // the VaR page's lens (2.9.7): kept per person and read back; a malformed one refused
        patchAs(cy, "{\"varView\":{\"h\":\"10d\",\"m\":\"sum\",\"q\":0.95,\"esq\":0.975}}").andExpect(status().isOk())
                .andExpect(jsonPath("$.varView.h").value("10d")).andExpect(jsonPath("$.varView.m").value("sum"));
        mvc.perform(get("/api/v1/me/settings").header("Authorization", bearer)).andExpect(jsonPath("$.varView.q").value(0.95));
        patchAs(cy, "{\"varView\":{\"h\":\"5d\"}}").andExpect(status().isBadRequest());
        patchAs(cy, "{\"varView\":{\"q\":1.5}}").andExpect(status().isBadRequest());
        patchAs(cy, "{\"varView\":null}").andExpect(jsonPath("$.varView").isEmpty());
    }

    @Test
    void settingsArePerUserValidatedAndPatchedFieldByField() throws Exception {
        String ana = "ana-" + System.nanoTime();
        String bea = "bea-" + System.nanoTime();
        mvc.perform(get("/api/v1/me/settings").header("Authorization", "Bearer " + tokens.mint(ana, List.of("viewer"), 60)))
                .andExpect(jsonPath("$.landing").value("/t")).andExpect(jsonPath("$.flash").value(true)).andExpect(jsonPath("$.pinned", hasSize(0)));
        patchAs(ana, "{\"theme\":\"crimson\",\"clockZone\":\"Europe/London\",\"density\":\"compact\",\"landing\":\"/w/Rates\","
                + "\"pinned\":[{\"kind\":\"trade\",\"id\":\"T-1\"},{\"kind\":\"trade\",\"id\":\"T-1\"}]}").andExpect(status().isOk())
                .andExpect(jsonPath("$.theme").value("crimson")).andExpect(jsonPath("$.pinned", hasSize(1)));
        patchAs(ana, "{\"flash\":false,\"theme\":null}").andExpect(jsonPath("$.flash").value(false))
                .andExpect(jsonPath("$.theme").isEmpty()).andExpect(jsonPath("$.clockZone").value("Europe/London"));
        mvc.perform(get("/api/v1/me/settings").header("Authorization", "Bearer " + tokens.mint(bea, List.of("viewer"), 60)))
                .andExpect(jsonPath("$.density").value("comfortable"));                      // another user's settings are their own
        patchAs(ana, "{\"locale\":\"fr-CA\"}").andExpect(jsonPath("$.locale").value("fr-CA"));      // the language of the pack's help text
        patchAs(ana, "{\"locale\":\"not a tag\"}").andExpect(status().isBadRequest());
        patchAs(ana, "{\"theme\":\"neon\"}").andExpect(status().isBadRequest());
        patchAs(ana, "{\"theme\":\"simple-dark\"}").andExpect(status().isOk()).andExpect(jsonPath("$.theme").value("simple-dark"));
        patchAs(ana, "{\"theme\":\"simple\"}").andExpect(status().isOk()).andExpect(jsonPath("$.theme").value("simple"));
        patchAs(ana, "{\"clockZone\":\"Mars/Olympus\"}").andExpect(status().isBadRequest());
        patchAs(ana, "{\"landing\":\"https://evil.example\"}").andExpect(status().isBadRequest());
        patchAs(ana, "{\"landing\":\"//evil.example\"}").andExpect(status().isBadRequest());
        patchAs(ana, "{\"searchLimit\":5}").andExpect(status().isBadRequest());
        patchAs(ana, "{\"colour\":\"red\"}").andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/me/settings").header("Authorization", "Bearer " + tokens.mint(bea, List.of("viewer"), 60)))
                .andExpect(jsonPath("$.designerMode").value("customize"));                  // the designer's mode a person opens first
        patchAs(ana, "{\"designerMode\":\"grid\"}").andExpect(jsonPath("$.designerMode").value("grid"));
        patchAs(ana, "{\"designerMode\":\"spreadsheet\"}").andExpect(status().isBadRequest());
        patchAs(ana, "{\"pinned\":[{\"kind\":\"../x\",\"id\":\"1\"}]}").andExpect(status().isBadRequest());
    }
}
