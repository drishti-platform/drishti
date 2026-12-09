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

import com.ash.drishtiplatform.framework.testkit.ModuleFaultDmod;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * A module added to and removed from a packaged server while it runs, with a restart in between (i9f MM06; KERNEL_AND_MODULES.md 4.10):
 * the server is the built executable JAR under a named distribution whose base set is empty (the lean one), so the module is in the set
 * only by its document. Added by its file: copied into the added folder and loaded; restarted: loaded again from the document by the
 * start's own reconcile (restart equivalence on a real start); removed: unloaded, gone from Admin → Modules, its copied file deleted; and a
 * second restart does not bring it back.
 */
@Tag("kernel")
class ModuleAddRemovePackagedTest {

    static final Path FOLDER = Path.of(System.getProperty("drishti.g14.dir")).toAbsolutePath().resolve("module-add-remove");
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Pattern STARTED = Pattern.compile("Started \\S+ in ([0-9.]+) seconds");

    @Test
    void aModuleIsAddedRemovedAndKeptAcrossARestartOfAPackagedServer() throws Exception {
        Path lake = PackagedServer.sharedLake();
        Path work = FOLDER.resolve("server");
        PackagedServer.deleteTree(work);
        Path offered = Files.createDirectories(FOLDER.resolve("offered"));
        Path file = ModuleFaultDmod.build(offered).stream().filter(p -> p.getFileName().toString().startsWith(ModuleFaultDmod.NEIGHBOUR + "-"))
                .findFirst().orElseThrow();
        String id = ModuleFaultDmod.NEIGHBOUR;
        Path added = work.resolve("data").resolve("modules").resolve("added").resolve(file.getFileName());
        List<String> starts = new ArrayList<>();
        List<Object> heaps = new ArrayList<>();

        try (PackagedServer server = PackagedServer.startLean(work, lake, "2026-09-30", Map.of())) {
            starts.add(started(work));
            heaps.add(server.heapAfterGcMb());
            assertThat(ids(server)).as("the lean distribution installs nothing").doesNotContain(id);
            JsonNode a = server.post("/api/v1/admin/modules/add", JSON.writeValueAsString(Map.of("file", file.toString(), "reason",
                    "the packaged add test", "entitle", "everyone")));
            assertThat(a.path("state").asText()).as(a.toString()).isEqualTo("active");
            assertThat(a.path("message").asText()).contains("is installed (loaded");
            assertThat(ids(server)).contains(id);
            assertThat(added).as("copied into the added folder").exists();
        }
        try (PackagedServer server = PackagedServer.startLean(work, lake, "2026-09-30", Map.of())) {
            starts.add(started(work));
            heaps.add(server.heapAfterGcMb());
            assertThat(ids(server)).as("a restart installs what the hot add installed").contains(id);
            JsonNode r = server.post("/api/v1/admin/modules/remove", JSON.writeValueAsString(Map.of("module", id, "reason", "the packaged remove test")));
            assertThat(r.path("state").asText()).as(r.toString()).isEqualTo("removed");
            assertThat(ids(server)).doesNotContain(id);
            assertThat(added).as("deleted from the added folder").doesNotExist();
        }
        try (PackagedServer server = PackagedServer.startLean(work, lake, "2026-09-30", Map.of())) {
            starts.add(started(work));
            heaps.add(server.heapAfterGcMb());
            assertThat(ids(server)).as("a restart after the remove does not bring it back").doesNotContain(id);
        }
        System.out.println("[module-add-remove] packaged starts (seconds): " + starts + "; idle heap after a full collection (MB): " + heaps
                + "; load " + (Files.isReadable(Path.of("/proc/loadavg")) ? Files.readString(Path.of("/proc/loadavg")).strip() : "?"));
        PackagedServer.deleteTree(work);
    }

    /** The modules of Admin → Modules. */
    private static List<String> ids(PackagedServer server) throws Exception {
        List<String> out = new ArrayList<>();
        server.get("/api/v1/admin/modules").path("modules").forEach(m -> out.add(m.path("id").asText()));
        return out;
    }

    /** The last start time the server's log says (Spring's "Started ... in N seconds"). */
    private static String started(Path work) throws Exception {
        Matcher m = STARTED.matcher(Files.readString(work.resolve("server.log"), StandardCharsets.UTF_8));
        String last = "?";
        while (m.find()) {
            last = m.group(1);
        }
        return last;
    }
}
