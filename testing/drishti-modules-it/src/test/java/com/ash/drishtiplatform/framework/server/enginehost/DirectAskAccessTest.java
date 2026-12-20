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
package com.ash.drishtiplatform.framework.server.enginehost;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.api.kernel.services.Kernel;
import com.ash.drishtiplatform.framework.server.TestRun;
import com.ash.drishtiplatform.framework.server.security.TokenVerifier;
import com.ash.drishtiplatform.lake.tck.TestRoots;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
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
 * {@code access.direct: admin} on a running engine with sign-in on: every HTTP way to its figures answers an administrator and refuses a
 * person signed in and a person's API token with 403 in words, while a module's ask in process is answered as before. The engine beside
 * it, whose file does not say it, is asked directly as it always was.
 */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.sources.plugins.demo.settings.ticking=false", "drishti.security.enabled=true",
        "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long", "drishti.packs.enabled=core",
        "drishti.identity.database-url=jdbc:sqlite:${drishti.test.dir}/directask-${random.uuid}/identity.db", "drishti.identity.iterations=1000",
        "drishti.security.roles.ops.kinds[0]=*"})
@AutoConfigureMockMvc
class DirectAskAccessTest {

    static final String OUTPUT = "/api/v1/engines/capacity/output";
    static final String FIGURES = "/api/v1/engines/capacity/outputs/figures";
    static final String BODY = "{\"outputs\":[\"figures\"]}";

    @Autowired MockMvc mvc;
    @Autowired TokenVerifier tokens;
    @Autowired Kernel kernel;

    @DynamicPropertySource
    static void engines(DynamicPropertyRegistry r) throws Exception {
        Path repo = Path.of(TestRoots.repo()).toAbsolutePath().normalize();
        Path dir = Files.createDirectories(TestRun.root().resolve("directask/engines"));
        String open = Files.readString(repo.resolve("config/engines/capacity.yaml"));
        String closed = open.replaceAll("(?m)^ *direct:.*\\R?", "").replaceAll("(?m)^( *)visibility: row-rules.*$", "$1visibility: row-rules\n$1direct: admin");
        assertThat(closed).contains("direct: admin");
        Files.writeString(dir.resolve("capacity.yaml"), closed);
        Files.copy(repo.resolve("config/engines/indicators.yaml"), dir.resolve("indicators.yaml"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        r.add("drishti.engines.dir", dir::toString);
        r.add("drishti.engine-lib.path", () -> repo.resolve("lib/engines").toString());
    }

    private String as(String user, String... roles) {
        return "Bearer " + tokens.mint(user, List.of(roles), 300);
    }

    /** A personal API token of a registered person. */
    private String apiToken(String user) throws Exception {
        mvc.perform(post("/api/v1/admin/users").header("Authorization", as("drishti-dev-admin", "admin")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"" + user + "\",\"roles\":[\"ops\"],\"password\":\"direct-pass-1\"}")).andExpect(status().isCreated());
        String made = mvc.perform(post("/api/v1/me/tokens").header("Authorization", as(user, "ops")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"direct\",\"days\":1}")).andExpect(status().is2xxSuccessful()).andReturn().getResponse().getContentAsString();
        return "Bearer " + new ObjectMapper().readTree(made).path("secret").asText();
    }

    @Test
    void theDirectRoutesAnswerAnAdministratorAndRefuseEveryoneElseInWords() throws Exception {
        String admin = as("drishti-dev-admin", "admin");
        mvc.perform(post(OUTPUT).header("Authorization", admin).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("COMPLETE"));
        mvc.perform(get(FIGURES).header("Authorization", admin)).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("COMPLETE"));
        mvc.perform(get(FIGURES + "/live").header("Authorization", admin)).andExpect(status().isServiceUnavailable())     // past the access check: not a live output
                .andExpect(jsonPath("$.code").value("ENG-5033"));

        for (String who : List.of(as("lena", "ops", "risk"), apiToken("tomas"))) {
            for (var ask : List.of(post(OUTPUT).contentType(MediaType.APPLICATION_JSON).content(BODY), get(FIGURES), get(FIGURES + "/live"),
                    get(FIGURES).param("snapshot.date", "latest"))) {
                mvc.perform(ask.header("Authorization", who)).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ENG-4003"))
                        .andExpect(jsonPath("$.detail").value(containsString("administrators only")))
                        .andExpect(jsonPath("$.tables").doesNotExist()).andExpect(jsonPath("$.rows").doesNotExist());
            }
            // what it is stays readable: no figure is in it
            mvc.perform(get("/api/v1/engines/capacity").header("Authorization", who)).andExpect(status().isOk());
        }
        mvc.perform(get("/api/v1/admin/audit").param("subject", "engine/capacity").header("Authorization", admin))
                .andExpect(jsonPath("$[*].action").value(hasItem("engine-ask-refused")));
    }

    @Test
    void anAskInProcessIsTheModulesOwnAndIsAnswered() {
        var answer = kernel.engines().ask(new Principal("lena", List.of("ops", "risk")), "capacity", List.of("figures"), Map.of(), Map.of());
        assertThat(answer).isNotNull();
    }

    @Test
    void anEngineThatDoesNotSayItIsAskedAsBefore() throws Exception {
        mvc.perform(get("/api/v1/engines/indicators/outputs/series").header("Authorization", as("lena", "ops", "risk")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").exists());
    }
}
