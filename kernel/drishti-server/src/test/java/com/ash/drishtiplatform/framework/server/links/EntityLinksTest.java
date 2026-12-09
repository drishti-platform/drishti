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
package com.ash.drishtiplatform.framework.server.links;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.framework.graph.GraphProperties;
import com.ash.drishtiplatform.framework.graph.ReferenceCatalog;
import com.ash.drishtiplatform.api.kernel.api.security.Principal;
import com.ash.drishtiplatform.rachana.data.ProtocolHost;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;

/**
 * Entity links (GenUI entity links, lane L-drishti): where a record of a kind opens is the ONE setting {@code drishti.links.entity} over the console's
 * public address {@code drishti.links.base}, published per reader as the link map (PROTOCOL 4.1); a kind the reader may not open is absent from the map
 * and has no {@code ref} on a column. The base is a real address, never localhost, 127.0.0.1 or 0.0.0.0. A changed setting is a new map version.
 */
@Tag("kernel")
class EntityLinksTest {

    static final ObjectMapper JSON = new ObjectMapper();
    static final Principal ANN = new Principal("ann", List.of("trader"));
    static final Principal BOB = new Principal("bob", List.of("viewer"));

    static StandardEnvironment env(Map<String, Object> extra) {
        StandardEnvironment env = new StandardEnvironment();
        java.util.Map<String, Object> m = new java.util.HashMap<>(Map.of("drishti.graph.fields.COUNTERPARTY.kind", "counterparty", "drishti.graph.fields.BOOK.kind", "book",
                "drishti.graph.fields.LEGAL_ENTITY.kind", "legal-entity", "drishti.links.base", "http://10.20.4.17:17480"));
        m.putAll(extra);
        env.getPropertySources().addFirst(new MapPropertySource("t", m));
        return env;
    }

    /** Ann may open every kind; Bob may open books only. */
    static EntityLinks links(Map<String, Object> extra) {
        StandardEnvironment env = env(extra);
        return new EntityLinks(env, new ReferenceCatalog(GraphProperties.of(env)), (who, kind) -> who == ANN || kind.equals("book"), () -> Set.of("trade"));
    }

    static ProtocolHost host(EntityLinks l) {
        return new ProtocolHost("/api/v1/rdp").links(l::map);
    }

    static JsonNode doc(ProtocolHost h, Principal who) throws Exception {
        return JSON.readTree(com.ash.drishtiplatform.rachana.parse.Json.write(h.linkMap(who)));
    }

    @Test
    void theMapIsPerReaderAndOnlyHasTheKindsTheReaderMayOpen() throws Exception {
        ProtocolHost h = host(links(Map.of()));
        JsonNode ann = doc(h, ANN), bob = doc(h, BOB);
        assertThat(ann.get("base").asText()).isEqualTo("http://10.20.4.17:17480");
        assertThat(ann.get("signIn").get("how").asText()).isEqualTo("page");
        assertThat(ann.get("kinds").fieldNames()).toIterable().containsExactlyInAnyOrder("book", "counterparty", "legal-entity", "trade");
        assertThat(ann.get("kinds").get("trade").get("address").asText()).isEqualTo("{base}/v/trade/{id}");
        assertThat(bob.get("kinds").fieldNames()).toIterable().containsExactly("book");       // absent, not forbidden
        assertThat(ann.get("version").asText()).isNotEqualTo(bob.get("version").asText());
        assertThat(doc(h, ANN).get("version")).as("the same reader and settings, the same version").isEqualTo(ann.get("version"));
    }

    @Test
    void changingTheSettingIsANewVersionAndEveryAddressFollowsIt() throws Exception {
        JsonNode before = doc(host(links(Map.of())), ANN);
        JsonNode after = doc(host(links(Map.of("drishti.links.entity", "{base}/records/{kind}/{id}", "drishti.links.base", "https://risk.example.com:8443"))), ANN);
        assertThat(after.get("version")).isNotEqualTo(before.get("version"));
        assertThat(after.get("base").asText()).isEqualTo("https://risk.example.com:8443");
        assertThat(after.get("kinds").get("counterparty").get("address").asText()).isEqualTo("{base}/records/counterparty/{id}");
        assertThat(before.get("kinds").get("counterparty").get("address").asText()).isEqualTo("{base}/v/counterparty/{id}");
    }

    @Test
    void liveSettingsFollowACandidateEnvironmentAndRefuseABadOneWithoutChangingAnything() throws Exception {
        EntityLinks l = links(Map.of());
        l.prepare(env(Map.of("drishti.links.entity", "{base}/x/{kind}/{id}"))).run();
        assertThat(JSON.valueToTree(l.map(ANN)).get("kinds").get("book").get("address").asText()).isEqualTo("{base}/x/book/{id}");
        assertThatThrownBy(() -> l.prepare(env(Map.of("drishti.links.base", "http://localhost:17480")))).isInstanceOf(IllegalStateException.class);
        assertThat(JSON.valueToTree(l.map(ANN)).get("kinds").get("book").get("address").asText()).isEqualTo("{base}/x/book/{id}");
    }

    @Test
    void aColumnNamedByTheGraphFieldsHasARefOnlyForAKindTheReaderMayOpen() {
        EntityLinks l = links(Map.of());
        assertThat(l.refOf(ANN, "COUNTERPARTY", "trade")).contains(new EntityLinks.Ref("counterparty", null));
        assertThat(l.refOf(BOB, "COUNTERPARTY", "trade")).isEmpty();
        assertThat(l.refOf(BOB, "BOOK", "trade")).contains(new EntityLinks.Ref("book", null));
        assertThat(l.refOf(ANN, "NOTIONAL", "trade")).isEmpty();
    }

    @Test
    void theBaseIsARealAddressNeverLocalhostOrAWildcard() {
        for (String bad : List.of("http://localhost:17480", "http://127.0.0.1:17480", "http://0.0.0.0:17480", "http://[::1]:17480", "ftp://x", "not a url")) {
            assertThatThrownBy(() -> links(Map.of("drishti.links.base", bad)), bad).isInstanceOf(IllegalStateException.class).hasMessageContaining("drishti.links.base");
        }
        assertThat(links(Map.of("drishti.links.base", "https://console.example.com/drishti/")).map(ANN).get("base")).isEqualTo("https://console.example.com/drishti");
    }

    @Test
    void theTemplateGrammarIsTiny() {
        for (String bad : List.of("/v/{kind}/{id}", "{base}/v/{kind}", "{base}/{kind}/{id}/{other}", "{base}/{kind}/{id}{", "{base}/{kind}/{ id }")) {
            assertThatThrownBy(() -> links(Map.of("drishti.links.entity", bad)), bad).isInstanceOf(IllegalStateException.class).hasMessageContaining("drishti.links.entity");
        }
        assertThat(links(Map.of("drishti.links.entity", "{base}/a?kind={kind}&id={id}")).map(ANN)).containsKey("kinds");
    }

    @Test
    void aKindMayOpenInAnotherSystemThroughItsOwnTemplateAndTheOthersKeepTheDefault() throws Exception {
        ProtocolHost h = host(links(Map.of("drishti.links.kinds.trade", "https://trading.example.com/deal/{id}",
                "drishti.links.kinds.legal-entity", "{base}/le/{kind}/{id}")));
        JsonNode ann = doc(h, ANN);
        assertThat(ann.get("kinds").get("trade").get("address").asText()).isEqualTo("https://trading.example.com/deal/{id}");
        assertThat(ann.get("kinds").get("legal-entity").get("address").asText()).isEqualTo("{base}/le/legal-entity/{id}");
        assertThat(ann.get("kinds").get("book").get("address").asText()).as("a kind with no template keeps drishti.links.entity").isEqualTo("{base}/v/book/{id}");
        assertThat(doc(h, BOB).get("kinds").fieldNames()).toIterable().as("a template never shows a kind the reader may not open").containsExactly("book");
        assertThat(ann.get("version")).isNotEqualTo(doc(host(links(Map.of())), ANN).get("version"));
    }

    @Test
    void aPerKindTemplateFollowsALiveChangeAndABadOneIsRefusedWithAClearMessage() throws Exception {
        EntityLinks l = links(Map.of());
        l.prepare(env(Map.of("drishti.links.kinds.trade", "http://10.1.1.1:9000/t/{id}"))).run();
        assertThat(JSON.valueToTree(l.map(ANN)).get("kinds").get("trade").get("address").asText()).isEqualTo("http://10.1.1.1:9000/t/{id}");
        for (String bad : List.of("ftp://x/{id}", "/deal/{id}", "https://x.example/deal", "https://x.example/{other}/{id}", "https://x.example/a b/{id}",
                "http://localhost:9000/{id}", "javascript:alert({id})")) {
            assertThatThrownBy(() -> links(Map.of("drishti.links.kinds.trade", bad)), bad).isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("drishti.links.kinds.trade");
        }
        assertThat(JSON.valueToTree(l.map(ANN)).get("kinds").get("trade").get("address").asText()).as("a refused candidate changes nothing").isEqualTo("http://10.1.1.1:9000/t/{id}");
    }

    @Test
    void theMapAnswersTheContract() throws Exception {
        MiniSchema schema = new MiniSchema(JSON.readTree(getClass().getResourceAsStream("/genui/rdp_links.schema.json")));
        ProtocolHost h = host(links(Map.of()));
        for (Principal who : List.of(ANN, BOB)) {
            assertThat(schema.check(doc(h, who))).as("the link map of " + who.user() + " is a links.json document").isEmpty();
        }
        assertThat(schema.check(JSON.readTree("{\"links\":1,\"version\":\"v\",\"base\":\"http://x.example/\",\"kinds\":{}}"))).as("the schema is checked, not trusted").isNotEmpty();
    }
}
