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
package com.ash.drishti.server.engines;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;

/**
 * The engine files and the switches (ADMIN_GUIDE.md sections 3, 4 and 8; tests EngineFilesTest and EngineFileWriteTest): what wins
 * (the local file over the engine file over the shipped copy), each old switch name as an alias with its DRS-1024 warning, the in-memory
 * lake on when its stores are in the old place; the switch ledger above the files; the files are read (their switch and its variable),
 * never written.
 */
@Tag("module")
@Tag("module-banking")
class EngineFilesTest {

    @TempDir Path dir;

    static final String SHIPPED = "Config resource 'class path resource [engines/var.yaml]' via location 'classpath:engines/var.yaml'";
    static final String LOCAL = "Config resource 'file [./application.local.yaml]' via location 'optional:file:./application.local.yaml'";
    static final String FILE = "Config resource 'file [config/engines/var.yaml]' via location 'optional:file:./config/engines/var.yaml'";

    static StandardEnvironment env(Object[]... layers) {
        StandardEnvironment env = new StandardEnvironment();
        for (Object[] l : layers) {                                     // the first given is the strongest
            env.getPropertySources().addBefore("systemEnvironment", new MapPropertySource((String) l[0], (Map<String, Object>) l[1]));
        }
        return env;
    }

    @Test
    void theLocalFileWinsOverTheEngineFileWhichWinsOverTheShippedCopy() {
        EngineCatalogue c = EngineCatalogue.load();
        var s = new EngineSwitches(c, env(new Object[] {FILE, Map.of("drishti.engines.var.enabled", "false")},
                new Object[] {SHIPPED, Map.of("drishti.engines.var.enabled", "true")}));
        assertThat(s.of("var")).isEqualTo(new EngineSwitches.Switch(false, "engine file", false));
        s = new EngineSwitches(c, env(new Object[] {LOCAL, Map.of("drishti.engines.var.enabled", "true")},
                new Object[] {FILE, Map.of("drishti.engines.var.enabled", "false")}));
        assertThat(s.of("var")).as("the local file decides at start, below the switch ledger: not a launch setting, so Admin's change is not overridden")
                .isEqualTo(new EngineSwitches.Switch(true, "local file", false));
        s = new EngineSwitches(c, env(new Object[] {"systemProperties", Map.of("drishti.engines.var.enabled", "false")},
                new Object[] {FILE, Map.of("drishti.engines.var.enabled", "true")}));
        assertThat(s.of("var")).as("a launch setting overrides").isEqualTo(new EngineSwitches.Switch(false, "system property", true));
        s = new EngineSwitches(c, env(new Object[] {SHIPPED, Map.of("drishti.engines.var.enabled", "true")}));
        assertThat(s.of("var").source()).isEqualTo("shipped copy");
        assertThat(s.of("var").overridden()).isFalse();
    }

    @Test
    void anOldSwitchNameStopsTheStartAndNamesTheNewKey() {
        EngineCatalogue c = EngineCatalogue.load();
        assertThatThrownBy(() -> new EngineSwitches(c, env(new Object[] {LOCAL, Map.of("drishti.var.enabled", "false", "drishti.frtb.enabled", "false")},
                new Object[] {FILE, Map.of("drishti.engines.var.enabled", "true")})))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("drishti.var.enabled (set in local file) is retired: use drishti.engines.var.enabled")
                .hasMessageContaining("drishti.frtb.enabled (set in local file) is retired: use drishti.engines.frtb-sa.enabled");
    }

    @Test
    void theSwitchLedgerWinsOverTheFilesAndIsNotAnOverride() {
        EngineCatalogue c = EngineCatalogue.load();
        var s = new EngineSwitches(c, env(new Object[] {com.ash.drishti.server.switches.SwitchLedgerBoot.SOURCE, Map.of("drishti.engines.var.enabled", "false")},
                new Object[] {FILE, Map.of("drishti.engines.var.enabled", "true")}, new Object[] {SHIPPED, Map.of("drishti.engines.var.enabled", "true")}));
        assertThat(s.of("var")).isEqualTo(new EngineSwitches.Switch(false, "switch ledger", false));
    }

    @Test
    void theFileIsReadNeverWrittenAndItsVariableWins() throws Exception {
        EngineCatalogue.Entry frtb = EngineCatalogue.load().get("frtb-sa").orElseThrow();
        EngineFiles files = new EngineFiles(dir, n -> null);
        assertThat(files.checksum(frtb)).as("no file").isEmpty();
        assertThat(files.enabledInFile(frtb)).isNull();
        String shipped = Files.readString(Path.of(com.ash.lake.tck.TestRoots.repo(), "modules/banking/engines", frtb.file()), StandardCharsets.UTF_8);   // the module's default
        assertThat(shipped).contains("${DRISHTI_FRTB_ENABLED:true}");
        Files.writeString(dir.resolve("frtb-sa.yaml"), shipped.replace("${DRISHTI_FRTB_ENABLED:true}", "${DRISHTI_FRTB_ENABLED:false}"));
        assertThat(files.enabledInFile(frtb)).isFalse();
        assertThat(files.checksum(frtb)).isNotEmpty();
        assertThat(new EngineFiles(dir, n -> "DRISHTI_FRTB_ENABLED".equals(n) ? "true" : null).enabledInFile(frtb)).as("the variable wins").isTrue();
        assertThat(java.util.Arrays.stream(EngineFiles.class.getDeclaredMethods()).map(java.lang.reflect.Method::getName))
                .as("the server writes no engine file (i9b lane C)").doesNotContain("write");
    }
}
