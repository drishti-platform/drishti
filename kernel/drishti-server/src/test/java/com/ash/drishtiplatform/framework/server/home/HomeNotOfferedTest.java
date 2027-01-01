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
package com.ash.drishtiplatform.framework.server.home;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.ash.drishtiplatform.framework.server.security.TokenVerifier;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

/**
 * A Home not offered to the person answers exactly as a Home that does not exist: the same status and code, the same words but for the
 * name, so the answer never tells that the Home is there; and the person's list of Homes does not name it.
 */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.rachana.hot-reload=false", "drishti.sources.plugins.demo.settings.ticking=false",
        "drishti.security.enabled=true", "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long", "drishti.identity.iterations=1000",
        "drishti.identity.database-url=jdbc:sqlite:${drishti.test.dir}/homes-not-offered-${random.uuid}.db",
        "drishti.homes.enabled=true", "drishti.homes.dir=${lake.repo.root}/config/homes"})   // the shipped Homes: the core's open with no module loaded
@AutoConfigureMockMvc
class HomeNotOfferedTest {

    static final ObjectMapper JSON = new ObjectMapper();

    @Autowired MockMvc mvc;
    @Autowired TokenVerifier signer;

    private JsonNode call(String path, String user, String role, int expect) throws Exception {
        var res = mvc.perform(get(path).header("Authorization", "Bearer " + signer.mint(user, List.of(role), 300))).andReturn().getResponse();
        String out = res.getContentAsString(StandardCharsets.UTF_8);
        assertThat(res.getStatus()).as(path + " -> " + out).isEqualTo(expect);
        return JSON.readTree(out);
    }

    private static List<String> names(JsonNode list) {
        List<String> out = new ArrayList<>();
        list.path("homes").forEach(h -> out.add(h.path("home").asText()));
        return out;
    }

    @Test
    void aHomeNotOfferedAnswersAsAnUnknownHomeAndIsNotListed() throws Exception {
        List<String> every = names(call("/api/v1/homes", "ada", "admin", 200));
        List<String> mine = names(call("/api/v1/homes", "vic", "viewer", 200));
        List<String> notMine = every.stream().filter(h -> !mine.contains(h)).toList();
        assertThat(notMine).as("Homes an administrator has and a viewer has not (administrator: %s, viewer: %s)", every, mine).isNotEmpty();
        JsonNode unknown = call("/api/v1/homes/no-such-home", "vic", "viewer", 404);
        for (String home : notMine) {
            JsonNode hidden = call("/api/v1/homes/" + home, "vic", "viewer", 404);
            assertThat(hidden.path("code").asText()).as(home).isEqualTo(unknown.path("code").asText()).isEqualTo("DRS-1001");
            assertThat(hidden.path("message").asText().replace(home, "no-such-home")).as(home).isEqualTo(unknown.path("message").asText());
        }
    }
}
