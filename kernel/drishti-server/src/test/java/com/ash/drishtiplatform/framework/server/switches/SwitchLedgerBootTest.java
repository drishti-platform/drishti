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
package com.ash.drishtiplatform.framework.server.switches;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.framework.common.resolution.SwitchSnapshot;
import com.ash.drishtiplatform.framework.server.net.NodeKey;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.SimpleCommandLinePropertySource;
import org.springframework.core.env.StandardEnvironment;

/**
 * S-T5 (i9b lane C), the boot part: the ledger is read before the context, into the {@code switch ledger} source, below the launch
 * settings and above the files; this node's engine entry wins over the one for every node and another node's is ignored; a missing
 * database file is not created; an unreadable database stops the start in words. "The packs of an off module are not loaded" follows
 * when the module registry takes the snapshot, after i9a merges.
 */
@Tag("kernel")
class SwitchLedgerBootTest {

    @TempDir
    Path tmp;

    private StandardEnvironment env(Map<String, Object> extra) {
        StandardEnvironment env = new StandardEnvironment();
        Map<String, Object> files = new HashMap<>();
        files.put("drishti.identity.database-url", "jdbc:sqlite:" + tmp.resolve("data/identity/drishti.db"));
        files.put("drishti.engines.blas.enabled", "true");                  // what an engine file or application.yaml says
        files.put("drishti.engines.pivot.enabled", "false");
        files.putAll(extra);
        env.getPropertySources().addLast(new MapPropertySource("config files", files));
        env.getPropertySources().addFirst(new MapPropertySource("test roots", Map.of("drishti.data.dir", tmp.resolve("data").toString(),
                "drishti.net.dir", tmp.resolve("config/net").toString())));    // above the build's own drishti.data.dir
        return env;
    }

    private void ledger(String... rows) throws Exception {
        Path db = tmp.resolve("data/identity/drishti.db");
        Files.createDirectories(db.getParent());
        String ddl;
        try (InputStream in = SwitchLedgerBootTest.class.getResourceAsStream("/db/schema-sqlite.sql")) {
            Matcher m = Pattern.compile("CREATE TABLE IF NOT EXISTS drishti_switch \\(.*?\\);", Pattern.DOTALL)
                    .matcher(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            assertThat(m.find()).as("the server's own schema").isTrue();
            ddl = m.group();
        }
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + db); Statement s = c.createStatement()) {
            s.execute(ddl);
            for (String r : rows) {
                String[] f = r.split(",");
                s.execute("INSERT INTO drishti_switch VALUES ('" + f[0] + ":" + f[1] + ":" + f[2] + "','" + f[0] + "','" + f[1] + "','" + f[2] + "',"
                        + f[3] + ",'','ann',1,'n-x',0)");
            }
        }
    }

    @Test
    void engineEntriesOfThisNodeComeFromTheLedgerSourceAndAnotherNodesAreIgnored() throws Exception {
        StandardEnvironment env = env(Map.of());
        String me = NodeKey.of(env);
        ledger("engine,blas,*,1", "engine,blas," + me + ",0", "engine,pivot,n-bbbbbbbbbb,1", "engine,native,*,0", "module,market-risk,*,0");
        new SwitchLedgerBoot().postProcessEnvironment(env, null);

        assertThat(env.getProperty("drishti.engines.blas.enabled")).as("this node's entry wins over the one for all and over the file").isEqualTo("false");
        assertThat(env.getProperty("drishti.engines.pivot.enabled")).as("another node's entry is ignored: the file decides").isEqualTo("false");
        assertThat(env.getProperty("drishti.engines.native.enabled")).isEqualTo("false");
        assertThat(env.getPropertySources().get(SwitchLedgerBoot.SOURCE)).isNotNull();
        SwitchSnapshot s = SwitchLedgerBoot.snapshot(env);
        assertThat(s.node()).isEqualTo(me);
        assertThat(s.module("market-risk")).as("the module entries, for the registry").isFalse();
        assertThat(s.engine("blas")).isFalse();
    }

    @Test
    void aLaunchSettingStaysAboveTheLedgerAndTheFilesStayBelowIt() throws Exception {
        StandardEnvironment env = env(Map.of());
        env.getPropertySources().addFirst(new SimpleCommandLinePropertySource("--drishti.engines.blas.enabled=true"));
        ledger("engine,blas,*,0");
        new SwitchLedgerBoot().postProcessEnvironment(env, null);
        assertThat(env.getProperty("drishti.engines.blas.enabled")).as("the command line overrides the ledger (O2)").isEqualTo("true");

        List<String> order = env.getPropertySources().stream().map(p -> p.getName()).toList();
        assertThat(order.indexOf(SwitchLedgerBoot.SOURCE)).isGreaterThan(order.indexOf(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME))
                .isLessThan(order.indexOf("config files"));

        new SwitchLedgerBoot().postProcessEnvironment(env, null);                 // an in-place restart: replaced, not added twice
        assertThat(env.getPropertySources().stream().filter(p -> p.getName().equals(SwitchLedgerBoot.SOURCE)).count()).isEqualTo(1);
    }

    @Test
    void aSettingRowReplacesTheFilesValueInMemoryBelowTheLaunchSettingsAndAResetFallsBackToTheFile() throws Exception {
        ledger("engine,blas,*,1");
        Path db = tmp.resolve("data/identity/drishti.db");
        String ddl;
        try (InputStream in = SwitchLedgerBootTest.class.getResourceAsStream("/db/schema-sqlite.sql")) {
            Matcher m = Pattern.compile("CREATE TABLE IF NOT EXISTS drishti_override \\(.*?\\);", Pattern.DOTALL)
                    .matcher(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            assertThat(m.find()).isTrue();
            ddl = m.group();
        }
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + db); Statement s = c.createStatement()) {
            s.execute(ddl);
            for (String r : List.of("server/drishti.history.max-days,45,0", "engines/drishti.var.window,500,0", "console/ui.x,y,0", "server/drishti.reset.me,9,1",
                    "server/drishti.launch.wins,1,0")) {
                String[] f = r.split(",");
                s.execute("INSERT INTO drishti_override (scope, name, document, removed, version, stamp, node, actor, reason, updated_at) VALUES ('setting','"
                        + f[0] + "','" + f[1] + "'," + f[2] + ",1,1,'n-x','ann','',0)");
            }
        }
        StandardEnvironment env = env(Map.of("drishti.history.max-days", "30", "drishti.reset.me", "5", "drishti.launch.wins", "0"));
        env.getPropertySources().addFirst(new SimpleCommandLinePropertySource("--drishti.launch.wins=2"));
        new SwitchLedgerBoot().postProcessEnvironment(env, null);
        assertThat(env.getProperty("drishti.history.max-days")).as("the row replaces the file's value").isEqualTo("45");
        assertThat(env.getProperty("drishti.var.window")).as("an engines-area row").isEqualTo("500");
        assertThat(env.getProperty("ui.x")).as("a console row is the console's, not the server's").isNull();
        assertThat(env.getProperty("drishti.reset.me")).as("a withdrawn row says nothing: the file's value").isEqualTo("5");
        assertThat(env.getProperty("drishti.launch.wins")).as("the launch settings stay above the rows").isEqualTo("2");
    }

    @Test
    void aMissingDatabaseIsAnEmptyLedgerAndIsNotCreated() {
        StandardEnvironment env = env(Map.of());
        new SwitchLedgerBoot().postProcessEnvironment(env, null);
        assertThat(tmp.resolve("data/identity/drishti.db")).doesNotExist();
        assertThat(env.getProperty("drishti.engines.blas.enabled")).isEqualTo("true");
        assertThat(SwitchLedgerBoot.snapshot(env).entries()).isEmpty();
        assertThat(SwitchLedgerBoot.snapshot(new StandardEnvironment())).isSameAs(SwitchSnapshot.EMPTY);
    }

    @Test
    void anUnreadableDatabaseStopsTheStartInWords() {
        StandardEnvironment env = env(Map.of("drishti.identity.database-url", "jdbc:postgresql://127.0.0.1:1/drishti",
                "drishti.identity.database-user", "drishti", "drishti.identity.database-password", "s3cret-pw"));
        assertThatThrownBy(() -> new SwitchLedgerBoot().postProcessEnvironment(env, null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(" does not start: the switch ledger in jdbc:postgresql://127.0.0.1:1/drishti cannot be read")
                .hasMessageNotContaining("s3cret-pw");
    }
}
