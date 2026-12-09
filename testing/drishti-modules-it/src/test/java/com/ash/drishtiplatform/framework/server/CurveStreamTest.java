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

import com.ash.drishtiplatform.lake.tck.TestRoots;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Properties;
import java.util.concurrent.TimeUnit;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.kafka.test.EmbeddedKafkaKraftBroker;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Live records from Kafka: with a stream connector on (the fixture testing/connectors/curve-stream, over the market_data pack's interest rate
 * curves), a record published to the topic is what Live shows, and a tombstone reaches an open view's live stream as a {@code deleted} patch
 * and takes the record out of type-ahead. (Before the banking module left the framework, the trading pack's trade stream was the fixture.)
 */
@Tag("kernel")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {"drishti.sources.plugins.demo.settings.ticking=false", "drishti.packs.enabled=market_data",
        "drishti.sources.connectors-dir=${drishti.test.dir}/connectors/curve-stream",
        "logging.level.org.apache.kafka=ERROR", "logging.level.kafka=ERROR"})
@AutoConfigureMockMvc
class CurveStreamTest {

    static final String TOPIC = "drishti.test.curves";
    static final String ID = "CRV-EUR-OIS";
    static final EmbeddedKafkaKraftBroker BROKER = new EmbeddedKafkaKraftBroker(1, 1, TOPIC);
    static final KafkaProducer<String, String> PRODUCER;
    static final String SAMPLE;

    static {
        com.ash.drishtiplatform.framework.server.ConnectorFixtures.copy("curve-stream");
        BROKER.afterPropertiesSet();
        Properties p = new Properties();
        p.put("bootstrap.servers", BROKER.getBrokersAsString());
        p.put("key.serializer", StringSerializer.class.getName());
        p.put("value.serializer", StringSerializer.class.getName());
        PRODUCER = new KafkaProducer<>(p);
        try {
            SAMPLE = com.ash.drishtiplatform.framework.common.PackSamples.document(com.ash.drishtiplatform.framework.common.resolution.ConfigResolution.repository(Path.of(TestRoots.repo())).packDir("market_data").resolve("samples"), "ir-curve", ID).orElseThrow();
            String streamed = SAMPLE.replaceFirst("\"CURVE_TYPE\": ?\"[^\"]*\"", "\"CURVE_TYPE\":\"Streamed curve\"");
            if (streamed.equals(SAMPLE)) {
                throw new IllegalStateException("the sample curve has no CURVE_TYPE to mark");
            }
            PRODUCER.send(new ProducerRecord<>(TOPIC, ID, streamed)).get(10, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @DynamicPropertySource
    static void kafka(DynamicPropertyRegistry r) {
        r.add("broker.default.bootstrap-servers", BROKER::getBrokersAsString);   // the default broker by name ([broker.default])
    }

    @AfterAll
    static void stop() {
        PRODUCER.close(java.time.Duration.ofSeconds(2));
        BROKER.destroy();
    }

    @Autowired MockMvc mvc;
    @LocalServerPort int port;

    @Test
    void liveRecordsComeFromTheStream() throws Exception {
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
        String source = "";
        while (!"curve-stream".equals(source) && System.nanoTime() < until) {
            Thread.sleep(200);
            String body = mvc.perform(get("/api/v1/views/ir-curve/" + ID)).andReturn().getResponse().getContentAsString();
            source = com.jayway.jsonpath.JsonPath.read(body, "$.provenance.source");
        }
        mvc.perform(get("/api/v1/views/ir-curve/" + ID))
                .andExpect(jsonPath("$.provenance.source").value("curve-stream"))
                .andExpect(jsonPath("$.provenance.live").value(true))
                .andExpect(jsonPath("$.strip[?(@.label == 'Type')].text").value(org.hamcrest.Matchers.hasItem("Streamed curve")));
    }

    @Test
    void aTombstoneReachesTheOpenViewAsADeletedPatchAndLeavesTypeAhead() throws Exception {
        String id = "CRV-ZZZ-STREAMED";                                    // no other source holds it
        PRODUCER.send(new ProducerRecord<>(TOPIC, id, SAMPLE.replace(ID, id))).get(10, TimeUnit.SECONDS);
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
        while (mvc.perform(get("/api/v1/views/ir-curve/" + id)).andReturn().getResponse().getStatus() != 200 && System.nanoTime() < until) {
            Thread.sleep(200);
        }
        until = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
        while (!mvc.perform(get("/api/v1/command/suggest").param("q", id)).andReturn().getResponse().getContentAsString().contains(id)
                && System.nanoTime() < until) {
            Thread.sleep(200);
        }
        HttpClient http = HttpClient.newBuilder().connectTimeout(java.time.Duration.ofSeconds(5)).build();
        HttpResponse<java.io.InputStream> r = http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/views/ir-curve/" + id + "/stream"))
                .header("Accept", "text/event-stream").build(), HttpResponse.BodyHandlers.ofInputStream());
        assertThat(r.statusCode()).isEqualTo(200);
        String deleted = null;
        boolean restored = false;
        try (BufferedReader in = new BufferedReader(new InputStreamReader(r.body(), StandardCharsets.UTF_8))) {
            String event = null;
            String line;
            long deadline = System.currentTimeMillis() + 30_000;
            while (deleted == null && (line = in.readLine()) != null && System.currentTimeMillis() < deadline) {
                if (line.startsWith("event:")) {
                    event = line.substring(6).trim();
                } else if (line.startsWith("data:") && "view".equals(event)) {
                    PRODUCER.send(new ProducerRecord<>(TOPIC, id, null)).get(10, TimeUnit.SECONDS);   // the tombstone
                } else if (line.startsWith("data:") && "frame".equals(event) && line.contains("\"op\":\"deleted\"")) {
                    deleted = line.substring(5);
                }
            }
            assertThat(deleted).as("a deleted patch on the live stream").isNotNull();
            assertThat(mvc.perform(get("/api/v1/command/suggest").param("q", id)).andReturn().getResponse().getContentAsString()).doesNotContain(id);
            assertThat(mvc.perform(get("/api/v1/views/ir-curve/" + id)).andReturn().getResponse().getStatus()).isEqualTo(404);
            // the record comes back: the open view is told it is restored
            PRODUCER.send(new ProducerRecord<>(TOPIC, id, SAMPLE.replace(ID, id))).get(10, TimeUnit.SECONDS);
            while (!restored && (line = in.readLine()) != null && System.currentTimeMillis() < deadline) {
                restored = line.startsWith("data:") && line.contains("\"op\":\"restored\"");
            }
        }
        assertThat(restored).as("a restored patch once the record is back").isTrue();
        var frame = new com.fasterxml.jackson.databind.ObjectMapper().readTree(deleted);
        var patch = frame.get("patches").get(0);
        assertThat(patch.get("op").asText()).isEqualTo("deleted");
        assertThat(java.time.Instant.parse(patch.get("at").asText())).isAfter(java.time.Instant.now().minusSeconds(120));
    }
}
