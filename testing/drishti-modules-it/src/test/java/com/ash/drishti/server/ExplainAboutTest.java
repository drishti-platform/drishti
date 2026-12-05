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
package com.ash.drishti.server;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ash.drishti.rachana.about.AboutCatalog;
import com.ash.drishti.server.security.TokenVerifier;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Layer 1 of About this page (docs/guides/RACHANA_REFERENCE.md): the packs' authored text for a kind, rendered over the
 * document the caller may see, so a field hidden for a role reads as the mask in the text and nothing derived from it leaks.
 */
@SpringBootTest(properties = {"drishti.rachana.hot-reload=false", "drishti.sources.plugins.demo.settings.ticking=false",
        // the variant pages are the retired example genomics pack's (examples/packs, a fixture): the genomics module, which serves variant from its own
        // VCF reader, is switched off as a site that runs that pack would
        "drishti.modules.genomics.enabled=false",
        "drishti.packs.enabled=market-risk,genomics-fixture",
        "drishti.security.enabled=true", "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long",
        "drishti.security.redact=PNL,LIMIT,significance",
        "drishti.security.roles.masked.kinds[0]=*", "drishti.security.roles.masked.raw=false",
        "drishti.security.roles.full.kinds[0]=*", "drishti.security.roles.full.raw=true",
        "drishti.identity.database-url=jdbc:sqlite:${drishti.test.dir}/explainabout-${random.uuid}/identity.db"})
@Tag("module")
@Tag("module-banking")
@AutoConfigureMockMvc
class ExplainAboutTest {

    @Autowired MockMvc mvc;
    @Autowired TokenVerifier tokens;
    @Autowired AboutCatalog catalog;
    private final ObjectMapper json = new ObjectMapper();

    private JsonNode explain(String role, String path) throws Exception {
        String auth = "Bearer " + tokens.mint("u-" + role, List.of(role), 300);
        return json.readTree(mvc.perform(get("/api/v1/views/" + path + "/explain").header("Authorization", auth)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    @Test
    void theShippedAboutFilesLoadWithNoProblem() {
        assertThat(catalog.problems()).isEmpty();
        assertThat(catalog.forKind("stress-result")).isPresent();
        assertThat(catalog.forKind("variant")).isPresent();
    }

    @Test
    void aStressPageIsDescribedInTheDesksTermsWithThePacksNameAndTheSutrasPack() throws Exception {
        JsonNode e = explain("full", "stress-result/STR-GFC2008-RATES");
        JsonNode about = e.path("about");
        assertThat(about.path("pack").path("name").asText()).isEqualTo("market-risk");
        assertThat(about.path("kindTitle").asText()).isEqualTo("Stress result");
        assertThat(about.path("text").asText()).startsWith("STR-GFC2008-RATES: under \"Global financial crisis 2008\" the portfolio changes in value by ")
                .contains("73.6m USD against a limit of ").contains("67.5m");
        assertThat(e.path("layout").path("sutra").path("pack").asText()).isEqualTo("market-risk");
        assertThat(about.path("panels").findValuesAsText("id")).contains("books");
        assertThat(about.path("panels").findValuesAsText("description").toString()).contains("The books add up to the desk's stress P&L of ");
    }

    @Test
    void theLocaleOverlayAnswersInFrenchFromTheQueryOrAcceptLanguageAndFallsBackToEnglish() throws Exception {
        String auth = "Bearer " + tokens.mint("u-full", List.of("full"), 300);
        JsonNode fr = json.readTree(mvc.perform(get("/api/v1/views/stress-result/STR-GFC2008-RATES/explain?locale=fr").header("Authorization", auth))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertThat(fr.path("locale").asText()).isEqualTo("fr");
        assertThat(fr.path("about").path("kindTitle").asText()).isEqualTo("Résultat de stress");
        assertThat(fr.path("about").path("text").asText()).startsWith("STR-GFC2008-RATES : sous le scénario « Global financial crisis 2008 »");
        assertThat(fr.path("about").path("panels").toString()).contains("Les books s'additionnent");
        assertThat(fr.path("glossary").toString()).contains("Résultat (P&L)").contains("Limite de perte en stress");
        JsonNode viaHeader = json.readTree(mvc.perform(get("/api/v1/views/stress-result/STR-GFC2008-RATES/explain").header("Authorization", auth)
                .header("Accept-Language", "de;q=0.9, fr-CA;q=0.8")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertThat(viaHeader.path("locale").asText()).isEqualTo("fr");                       // fr-CA has no overlay of its own: the language's
        JsonNode untranslated = json.readTree(mvc.perform(get("/api/v1/views/variant/VRNT-APOE-E4/explain?locale=fr").header("Authorization", auth))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertThat(untranslated.path("about").path("kindTitle").asText()).isEqualTo("Sequence variant");   // key by key: English where there is no translation
        JsonNode en = explain("full", "stress-result/STR-GFC2008-RATES");
        assertThat(en.path("locale").asText()).isEqualTo("en");
        assertThat(en.path("about").path("kindTitle").asText()).isEqualTo("Stress result");           // the French answer did not leak into the cache
        JsonNode unknown = json.readTree(mvc.perform(get("/api/v1/views/stress-result/STR-GFC2008-RATES/explain?locale=de").header("Authorization", auth))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertThat(unknown.path("locale").asText()).isEqualTo("en");
    }

    @Test
    void aVariantPageIsDescribedInTheGenesTerms() throws Exception {
        String text = explain("full", "variant/VRNT-APOE-E4").path("about").path("text").asText();
        assertThat(text).isEqualTo("VRNT-APOE-E4 is a missense change in APOE (p.Cys130Arg, c.388T>C); it is classified \"Risk factor\" for Late-onset Alzheimer disease.");
    }

    @Test
    void maskedFieldsReadAsTheMaskInTheTextAndNoValueOrMagnitudeOfOneAppearsAnywhere() throws Exception {
        JsonNode e = explain("masked", "stress-result/STR-GFC2008-RATES");
        String text = e.path("about").path("text").asText();
        assertThat(text).startsWith("STR-GFC2008-RATES: under \"Global financial crisis 2008\" the portfolio changes in value by ••• USD");
        assertThat(text).doesNotContain("73.6m", "67.5m", "73602586", "67500000");
        assertThat(e.toString()).doesNotContain("73.6m", "73602586", "67500000", "67.5m");
        assertThat(e.path("about").path("panels").toString()).doesNotContain("73.6m");   // the panel's text reads the mask too
        String variant = explain("masked", "variant/VRNT-APOE-E4").path("about").path("text").asText();
        assertThat(variant).contains("classified \"•••\"").doesNotContain("Risk factor");
    }
}
