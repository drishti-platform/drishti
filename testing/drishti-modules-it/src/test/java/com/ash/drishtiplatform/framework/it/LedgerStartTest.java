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
package com.ash.drishtiplatform.framework.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * LEDGER-START: an engine switched off in the switch ledger does not start at the next server start. The class's own
 * server is started, the platform engine capacity is switched off through {@code POST /api/v1/admin/engines}, the server is stopped and
 * started again on the same data folder (the ledger lives there), with the platform engines of lib/engines again, and the host view says the
 * engine is off, not running, in its words; the start log names it off. The engine file says {@code enabled: true}: the ledger is above the
 * file. (The engine was the banking module's market-risk before the banking module left the framework.)
 */
@Tag("kernel")
class LedgerStartTest {

    static final Path FOLDER = Path.of(System.getProperty("drishti.g14.dir")).toAbsolutePath();
    static final String ENGINE = "capacity";
    static final Path WORK = FOLDER.resolve("server-ledger-start");
    static PackagedServer server;

    @AfterAll
    static void stop() throws IOException {
        if (server != null) {
            server.close();
        }
        PackagedServer.deleteTree(WORK);
    }

    @Test
    void anEngineSwitchedOffInTheLedgerStaysOffAtTheNextStart() throws Exception {
        PackagedServer.deleteTree(WORK);
        Path lake = PackagedServer.sharedLake();
        server = PackagedServer.start(WORK, lake, "2026-09-30");
        assertThat(state(server)).as("running before the switch").isEqualTo("running");
        String off = "{\"reason\":\"LEDGER-START\",\"changes\":[{\"engine\":\"" + ENGINE + "\",\"on\":false}],\"withDependents\":true}";
        PackagedServer.Answer switched = server.exchange("POST", "/api/v1/admin/engines", off);
        assertThat(switched.status()).as(switched.text()).isEqualTo(200);
        server.close();
        PackagedServer.deleteTree(WORK.resolve("config"));                 // the links are made again at the start; data (the ledger) stays
        server = PackagedServer.start(WORK, lake, "2026-09-30");          // with lib/engines again: the platform engine is there, and off
        assertThat(state(server)).as("the host view after the restart").isEqualTo("off");
        JsonNode card = server.send("GET", "/api/v1/admin/engines/" + ENGINE + "/lifecycle").json();
        assertThat(card.path("lifecycle").asText()).as(card.toString()).isNotEqualTo("RUNNING");
        assertThat(card.path("pinnedBytes").asLong()).isZero();
        assertThat(Files.readString(WORK.resolve("server.log"))).as("the start log").contains(ENGINE + " off");
    }

    private static String state(PackagedServer s) throws Exception {
        for (JsonNode e : s.send("GET", "/api/v1/engines").json().path("engines")) {
            if (ENGINE.equals(e.path("id").asText())) {
                return e.path("state").asText();
            }
        }
        return "absent";
    }
}
