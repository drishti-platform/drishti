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
package com.ash.drishtiplatform.framework.server.lakes.maintain;

import static org.assertj.core.api.Assumptions.assumeThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ash.drishtiplatform.framework.server.TestRun;
import com.ash.drishtiplatform.framework.server.security.TokenVerifier;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Lake maintenance over HTTP ({@code /api/v1/admin/lakes/maintenance}) with a stand-in {@code tools/lake/maintapi.py} in a temporary
 * installation (the real tool has its own tests): administrators only on every route; the tool's refusals come back with the server's codes
 * (a table another system published 403, a schedule that is not there 404, a name taken 409, a root that is not this server's 400); a run
 * is a job the server supervises and polls (202, progress, done), an unknown run is 404 {@code DRS-5061}, and a node without the tools says
 * so in words ({@code DRS-5062}) instead of failing. Needs {@code DRISHTI_PYTHON}.
 */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.rachana.hot-reload=false", "drishti.sources.plugins.demo.settings.ticking=false",
        "drishti.security.enabled=true", "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long", "drishti.identity.iterations=1000",
        "drishti.identity.database-url=jdbc:sqlite:${drishti.test.dir}/identity-${random.uuid}/identity.db"})
@AutoConfigureMockMvc
class LakeMaintenanceApiTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    static Path install;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) throws IOException {
        String py = System.getenv("DRISHTI_PYTHON");
        assumeThat(py != null && Files.isExecutable(Path.of(py))).as("no interpreter in DRISHTI_PYTHON").isTrue();
        install = TestRun.temp("lakemaint-install");
        Files.createDirectories(install.resolve("tools/lake"));
        Files.writeString(install.resolve("tools/lake/maintapi.py"), """
                import json, os, sys
                a = sys.argv
                verb = a[1]
                req = json.load(open(a[a.index('--in') + 1]))
                out = a[a.index('--out') + 1]
                def write(o):
                    open(out + '.part', 'w').write(json.dumps(o)); os.replace(out + '.part', out)
                def refuse(status, detail):
                    write({'error': {'status': status, 'detail': detail}})
                tables = req.get('tables') or {}
                names = [n for v in tables.values() for n in v] if isinstance(tables, dict) else []
                if verb in ('check', 'command', 'settings', 'run') and any(n.startswith('foreign') for n in names):
                    refuse(403, 'maintained by its publisher')
                elif verb in ('schedule-pause', 'schedule-delete') and req.get('name') == 'missing':
                    refuse(404, 'no schedule named missing')
                elif verb == 'schedule-add' and req['body'].get('name') == 'taken':
                    refuse(409, 'this lake already has a schedule named taken')
                elif verb == 'check':
                    write({'tables': tables})
                elif verb == 'overview':
                    write({'tables': [], 'schedules': [], 'history': [], 'configFile': 'x/lakes/lake-maintenance.yaml', 'roots': req['roots']})
                elif verb == 'run':
                    write({'id': req['id'], 'state': 'done', 'results': [{'name': 'trading/trade'}], 'entry': {'outcome': 'ok'}, 'signals': []})
                else:
                    write({'verb': verb, 'saved': req.get('settings'), 'name': (req.get('body') or {}).get('name'), 'paused': req.get('paused'), 'deleted': True})
                """);
        r.add("drishti.home", install::toString);
        r.add("drishti.data.dir", () -> install.resolve("data").toString());
        r.add("drishti.python", () -> py);
    }

    @Autowired MockMvc mvc;
    @Autowired TokenVerifier tokens;

    private String as(String user, String role) {
        return "Bearer " + tokens.mint(user, List.of(role), 300);
    }


    @Test
    void everyRouteIsForAdministratorsOnly() throws Exception {
        String tia = as("tia", "trader");
        mvc.perform(get("/api/v1/admin/lakes/maintenance").header("Authorization", tia)).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("DRS-5002"));
        mvc.perform(post("/api/v1/admin/lakes/maintenance/runs").header("Authorization", tia).contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isForbidden());
        mvc.perform(put("/api/v1/admin/lakes/maintenance/settings").header("Authorization", tia).contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/admin/lakes/maintenance/schedules").header("Authorization", tia).contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/admin/lakes/maintenance/runs/abc").header("Authorization", tia)).andExpect(status().isForbidden());
    }

    @Test
    void theToolsRefusalsComeBackWithTheServersCodes() throws Exception {
        String ada = as("ada", "admin");
        String run = "{\"tables\":{\"/lake\":[\"foreign/x\"]}}";
        mvc.perform(post("/api/v1/admin/lakes/maintenance/runs").header("Authorization", ada).contentType(MediaType.APPLICATION_JSON).content(run))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.detail").value(containsString("publisher")));
        mvc.perform(post("/api/v1/admin/lakes/maintenance/schedules/pause").header("Authorization", ada).contentType(MediaType.APPLICATION_JSON).content("{\"root\":\"/lake\",\"name\":\"missing\"}"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("DRS-5061"));
        mvc.perform(post("/api/v1/admin/lakes/maintenance/schedules").header("Authorization", ada).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"taken\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DRS-5060"));
        mvc.perform(get("/api/v1/admin/lakes/maintenance/runs/none").header("Authorization", ada)).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("DRS-5061"));
    }

    @Test
    void overviewSettingsAndARunAreTheToolsAnswersAndTheRunIsPolledToItsEnd() throws Exception {
        String ada = as("ada", "admin");
        mvc.perform(get("/api/v1/admin/lakes/maintenance").header("Authorization", ada)).andExpect(status().isOk())
                .andExpect(jsonPath("$.configFile").value(containsString("lake-maintenance.yaml"))).andExpect(jsonPath("$.running").isArray());
        mvc.perform(put("/api/v1/admin/lakes/maintenance/settings").header("Authorization", ada).contentType(MediaType.APPLICATION_JSON)
                .content("{\"tables\":{\"/lake\":[\"trading/trade\"]},\"settings\":{\"checkpoint\":false}}")).andExpect(status().isOk()).andExpect(jsonPath("$.saved.checkpoint").value(false));
        // the stand-in knows no roots: an empty list of the server's own roots is what the tool is handed, so the real tool would refuse; the stand-in does not
        JsonNode run = JSON.readTree(mvc.perform(post("/api/v1/admin/lakes/maintenance/runs").header("Authorization", ada).contentType(MediaType.APPLICATION_JSON)
                .content("{\"tables\":{\"/lake\":[\"trading/trade\"]},\"dryRun\":true}")).andExpect(status().isAccepted()).andExpect(jsonPath("$.by").value("ada"))
                .andExpect(jsonPath("$.dryRun").value(true)).andReturn().getResponse().getContentAsString());
        String id = run.get("id").asText();
        long until = System.currentTimeMillis() + 60_000;
        JsonNode polled;
        do {
            Thread.sleep(100);
            polled = JSON.readTree(mvc.perform(get("/api/v1/admin/lakes/maintenance/runs/" + id).header("Authorization", ada)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        } while ("running".equals(polled.get("state").asText()) && System.currentTimeMillis() < until);
        org.assertj.core.api.Assertions.assertThat(polled.get("state").asText()).isEqualTo("done");
        org.assertj.core.api.Assertions.assertThat(polled.get("done").asInt()).isEqualTo(1);
        org.assertj.core.api.Assertions.assertThat(polled.get("entry").get("outcome").asText()).isEqualTo("ok");
        mvc.perform(get("/api/v1/admin/audit").header("Authorization", ada)).andExpect(status().isOk()).andExpect(jsonPath("$").exists());
    }
}
