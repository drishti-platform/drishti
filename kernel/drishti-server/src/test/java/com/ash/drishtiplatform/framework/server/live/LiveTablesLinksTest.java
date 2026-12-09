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
package com.ash.drishtiplatform.framework.server.live;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.graph.GraphProperties;
import com.ash.drishtiplatform.framework.graph.ReferenceCatalog;
import com.ash.drishtiplatform.api.kernel.api.security.Principal;
import com.ash.drishtiplatform.framework.server.links.EntityLinks;
import com.ash.drishtiplatform.framework.server.links.MiniSchema;
import com.ash.drishtiplatform.rachana.live.LiveTables;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;

/**
 * The Data Protocol mount ({@code /api/v1/rdp}) and the link map (GenUI entity links): {@code GET /links} is the reader's map with its ETag,
 * {@code private, max-age=300} and 304; the base document names it; a table's schema carries {@code ref: {kind}} on the columns the graph fields
 * name, for the kinds the reader may open only; every answer is valid by Rachana's schemas.
 */
@Tag("kernel")
class LiveTablesLinksTest {

    static final ObjectMapper JSON = new ObjectMapper();
    static final Principal ANN = new Principal("ann", List.of("trader"));
    static final Principal BOB = new Principal("bob", List.of("viewer"));
    static final String DECL = LiveTablesAdapterTest.TRADE.replace("{ name: BOOK }", "{ name: BOOK }, { name: COUNTERPARTY }");

    private LiveTables lt;
    private LiveTablesController c;
    private EntityLinks links;

    private static StandardEnvironment env(String entity, String base) {
        StandardEnvironment env = new StandardEnvironment();
        Map<String, Object> m = new HashMap<>(Map.of("drishti.graph.fields.COUNTERPARTY.kind", "counterparty", "drishti.graph.fields.BOOK.kind", "book",
                "drishti.links.base", base));
        if (entity != null) {
            m.put("drishti.links.entity", entity);
        }
        env.getPropertySources().addFirst(new MapPropertySource("t", m));
        return env;
    }

    @BeforeEach
    void open() {
        StandardEnvironment env = env(null, "http://10.20.4.17:17480");
        links = new EntityLinks(env, new ReferenceCatalog(GraphProperties.of(env)), (who, kind) -> who == ANN || kind.equals("book"), () -> Set.of("trade"));
        LiveTablesAdapterTest.Bindings b = new LiveTablesAdapterTest.Bindings();
        lt = LiveTablesAdapterTest.engine(b, DECL, null, Clock.systemUTC());
        c = new LiveTablesController(lt, null, null, org.mockito.Mockito.mock(com.ash.drishtiplatform.framework.engine.source.SourceRouter.class), b, JSON, links);
    }

    @AfterEach
    void close() {
        lt.close();
    }

    private ResponseEntity<Object> get(String path, Principal who) {
        MockHttpServletRequest r = new MockHttpServletRequest("GET", "/api/v1/rdp" + path);
        r.setRequestURI("/api/v1/rdp" + path);
        return c.route(r, Map.of(), null, who);
    }

    @Test
    void theBaseDocumentNamesTheLinkMapBesideTablesAndChanges() {
        Map<?, ?> base = (Map<?, ?>) get("", ANN).getBody();
        assertThat(base.get("links")).isEqualTo("/api/v1/rdp/links");
        assertThat(base.get("tables")).isEqualTo("/api/v1/rdp/tables");
    }

    @Test
    void theMapHasAnEtagAPrivateCacheLifetimeAndAnswers304ForAMatchingTag() throws Exception {
        ResponseEntity<Object> first = c.linkMap(null, ANN);
        assertThat(first.getStatusCode().value()).isEqualTo(200);
        assertThat(first.getHeaders().getCacheControl()).isEqualTo("private, max-age=300");
        String tag = first.getHeaders().getETag();
        assertThat(tag).startsWith("\"").endsWith("\"");
        JsonNode doc = JSON.valueToTree(first.getBody());
        assertThat("\"" + doc.get("version").asText() + "\"").isEqualTo(tag);

        ResponseEntity<Object> again = c.linkMap(tag, ANN);
        assertThat(again.getStatusCode().value()).isEqualTo(304);
        assertThat(again.getBody()).isNull();
        assertThat(again.getHeaders().getETag()).isEqualTo(tag);
        assertThat(c.linkMap("\"other\", " + tag, ANN).getStatusCode().value()).isEqualTo(304);
        assertThat(c.linkMap("\"other\"", ANN).getStatusCode().value()).isEqualTo(200);
        assertThat(c.linkMap("*", ANN).getStatusCode().value()).isEqualTo(304);
    }

    @Test
    void theTagIsPerReaderAndAChangedSettingMovesIt() {
        String ann = c.linkMap(null, ANN).getHeaders().getETag(), bob = c.linkMap(null, BOB).getHeaders().getETag();
        assertThat(ann).isNotEqualTo(bob);
        assertThat(c.linkMap(ann, BOB).getStatusCode().value()).as("another reader's tag proves nothing").isEqualTo(200);
        links.prepare(env("{base}/records/{kind}/{id}", "http://10.20.4.17:17480")).run();
        assertThat(c.linkMap(ann, ANN).getStatusCode().value()).as("the old tag no longer matches: the setting changed").isEqualTo(200);
        assertThat(c.linkMap(null, ANN).getHeaders().getETag()).isNotEqualTo(ann);
    }

    @Test
    void aTablesSchemaCarriesARefOnTheColumnsTheGraphNamesForAKindTheReaderMayOpen() throws Exception {
        JsonNode ann = JSON.valueToTree(get("/tables/trade", ANN).getBody()), bob = JSON.valueToTree(get("/tables/trade", BOB).getBody());
        assertThat(column(ann, "COUNTERPARTY").get("ref").get("kind").asText()).isEqualTo("counterparty");
        assertThat(column(ann, "BOOK").get("ref").get("kind").asText()).isEqualTo("book");
        assertThat(column(ann, "NOTIONAL").has("ref")).isFalse();
        assertThat(column(bob, "COUNTERPARTY").has("ref")).as("a kind Bob may not open: no ref").isFalse();
        assertThat(column(bob, "BOOK").get("ref").get("kind").asText()).isEqualTo("book");
    }

    @Test
    void everyAnswerIsValidByRachanasSchemas() throws Exception {
        MiniSchema table = new MiniSchema(JSON.readTree(getClass().getResourceAsStream("/genui/rdp_table.schema.json")));
        MiniSchema map = new MiniSchema(JSON.readTree(getClass().getResourceAsStream("/genui/rdp_links.schema.json")));
        for (Principal who : List.of(ANN, BOB)) {
            assertThat(table.check(JSON.valueToTree(get("/tables/trade", who).getBody()))).as("the schema of trade for " + who.user()).isEmpty();
            assertThat(map.check(JSON.valueToTree(c.linkMap(null, who).getBody()))).as("the link map of " + who.user()).isEmpty();
        }
    }

    private static JsonNode column(JsonNode schema, String name) {
        for (JsonNode col : schema.get("columns")) {
            if (col.get("name").asText().equals(name)) {
                return col;
            }
        }
        throw new AssertionError("no column " + name + " in " + schema);
    }
}
