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

import com.ash.drishtiplatform.framework.engine.EngineConfiguration;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;

/**
 * The Drishti backend. Drishti ships only as this Spring Boot application; it is never embedded as a library.
 * Each module contributes its beans through its own {@code @Configuration} class, imported here.
 */
// The MongoDB and Cassandra drivers are on the class path for the mongodb and cassandra plugins, which make their own clients
// only when configured; Spring Boot's auto-configuration would otherwise open an unused MongoDB client to localhost:27017 and
// a Cassandra session to 127.0.0.1:9042 on every start (the Cassandra one, and its health check, fail the start when none runs)
@SpringBootApplication(excludeName = {"org.springframework.boot.autoconfigure.mongo.MongoAutoConfiguration",
        "org.springframework.boot.autoconfigure.cassandra.CassandraAutoConfiguration",
        "org.springframework.boot.autoconfigure.data.cassandra.CassandraDataAutoConfiguration",
        "org.springframework.boot.autoconfigure.data.cassandra.CassandraReactiveDataAutoConfiguration",
        "org.springframework.boot.autoconfigure.data.cassandra.CassandraRepositoriesAutoConfiguration",
        "org.springframework.boot.autoconfigure.data.cassandra.CassandraReactiveRepositoriesAutoConfiguration",
        "org.springframework.boot.actuate.autoconfigure.cassandra.CassandraHealthContributorAutoConfiguration"})
@Import({EngineConfiguration.class, com.ash.drishtiplatform.framework.server.security.SecurityConfiguration.class,
        com.ash.drishtiplatform.framework.identity.IdentityConfiguration.class})
public class DrishtiApplication {

    /**
     * Makes the per-process temp folder before anything else loads: {@code --drishti.tmp-dir=}, the {@code drishti.tmp-dir} property or {@code DRISHTI_TMP_DIR}
     * name the base (default {@code <data dir>/tmp/server}, the data folder from {@code --drishti.data.dir=}, {@code DRISHTI_DATA_DIR} or {@code ./data});
     * the {@code java.io.tmpdir} property then points into it, which reaches sqlite and snappy (they read the property) but not DuckDB, RocksDB or CatBoost:
     * those unpack through {@code Files.createTempFile}, fixed to the value the JVM started with, so the launchers pass {@code -Djava.io.tmpdir=<base>} and
     * the server warns when it is missing ({@link com.ash.drishtiplatform.framework.common.JvmTempDir}).
     */
    static void startTempFolder(String[] args) {
        String base = null;
        String data = null;
        for (String a : args) {
            if (a.startsWith("--drishti.tmp-dir=")) {
                base = a.substring("--drishti.tmp-dir=".length());
            } else if (a.startsWith("--drishti.data.dir=")) {
                data = a.substring("--drishti.data.dir=".length());
            }
        }
        if (base == null && data != null && !data.isBlank() && System.getProperty("drishti.tmp-dir") == null && System.getenv("DRISHTI_TMP_DIR") == null) {
            base = java.nio.file.Path.of(data, "tmp", "server").toString();
        }
        com.ash.drishtiplatform.framework.common.TempFiles.configureJavacpp(com.ash.drishtiplatform.framework.common.TempFiles.start(base));
    }

    /**
     * Runs a command (sutra, module, resolve, tables) and removes the process temp folder ({@code drishti-<pid>}) it made, whether the command
     * returned or threw: the folder is not left to the shutdown hook, which does not run when the process is stopped hard.
     */
    static int runCommand(java.util.function.IntSupplier command) {
        try {
            return command.getAsInt();
        } finally {
            com.ash.drishtiplatform.framework.common.TempFiles.cleanUp();
        }
    }

    /**
     * Runs the server; when an administrator loads or unloads a pack ({@link Restarter}), closes it and runs it again in
     * the same process, so the new configuration (the pack overlay) is read as at start-up.
     */
    public static void main(String[] args) throws InterruptedException {
        // the settings file (-Ddrishti.settings.file=/abs/drishti.ini), first of all: its entries become system properties (an explicit -D
        // wins); LaunchRoots names the file as the origin of each root it set
        java.util.List<String> fromFile = com.ash.drishtiplatform.api.pluginkit.DrishtiTools.applySettingsFile();
        if (!fromFile.isEmpty()) {
            System.setProperty(com.ash.drishtiplatform.framework.packs.LaunchRoots.FROM_FILE, String.join(",", fromFile));
        }
        // a command (module, resolve, sutra) answers on stdout, which its caller reads: the settings echo goes to stderr there
        boolean cli = com.ash.drishtiplatform.framework.server.cli.CliLauncher.isCli(args) || com.ash.drishtiplatform.framework.server.cli.ModuleCli.isCli(args)
                || com.ash.drishtiplatform.framework.server.cli.ResolveCli.isCli(args);
        java.io.PrintStream echo = cli ? System.err : System.out;
        for (String f : com.ash.drishtiplatform.tools.settings.SettingsFile.filesRead()) {   // each file by its path; a secret's value never shown
            StringBuilder b = new StringBuilder("settings file ").append(f).append(':');
            com.ash.drishtiplatform.tools.settings.SettingsFile.sources().entrySet().stream().filter(e -> e.getValue().equals(f)).map(java.util.Map.Entry::getKey).sorted()
                    .forEach(k -> b.append("\n  ").append(k).append(" = ").append(com.ash.drishtiplatform.tools.settings.SettingsFile.shown(k, System.getProperty(k))));
            echo.println(b);
        }
        com.ash.drishtiplatform.framework.common.JvmTempDir.ensureExists();   // -Djava.io.tmpdir=<data>/tmp/server may name a folder a fresh clone lacks
        if (com.ash.drishtiplatform.framework.server.cli.CliLauncher.isCli(args)) {            // `sutra lint|test|shape|design|preview <path>`: no web server
            // no server temp folder under the data folder: the command's scratch folder is made in the JVM's temp folder (or DRISHTI_TMP_DIR)
            System.exit(runCommand(() -> com.ash.drishtiplatform.framework.server.cli.CliLauncher.launch(com.ash.drishtiplatform.framework.server.cli.SutraCliApplication.class, args, System.out, System.err)));
        }
        if (com.ash.drishtiplatform.framework.server.cli.ModuleCli.isCli(args)) {            // `module verify|inspect|visual PATH` (tools/drishti.py module): no Spring, no web server
            System.exit(runCommand(() -> com.ash.drishtiplatform.framework.server.cli.ModuleCli.run(args, System.out, System.err)));
        }
        if (com.ash.drishtiplatform.framework.server.cli.ResolveCli.isCli(args)) {         // `resolve --json [--root DIR]` (tools/resolved.py): no Spring, no web server
            System.exit(runCommand(() -> com.ash.drishtiplatform.framework.server.cli.ResolveCli.run(args, System.out, System.err)));
        }
        if (args.length > 0 && "tables".equals(args[0])) {                    // `tables list|check|preview|lineage|offer` (drishti-tables): no Spring
            System.exit(runCommand(() -> new com.ash.drishtiplatform.framework.tables.cli.TablesCli(System.out, System.err, com.ash.drishtiplatform.api.pluginkit.Roots.home())   // the install folder, never the working folder
                    .run(java.util.List.of(args).subList(1, args.length))));
        }
        startTempFolder(args);
        Restarter.enable();
        while (true) {
            org.springframework.context.ConfigurableApplicationContext ctx;
            try {
                ctx = SpringApplication.run(DrishtiApplication.class, args);
            } catch (RuntimeException e) {
                Runnable undo = Restarter.takeUndo();         // a restart that failed: put the configuration back, start again
                if (undo == null) {
                    throw e;
                }
                undo.run();
                continue;
            }
            Restarter.takeUndo();                           // started: the change is kept
            String tmpWarning = com.ash.drishtiplatform.framework.common.TempFiles.startWarning();
            if (tmpWarning != null) {
                org.slf4j.LoggerFactory.getLogger(DrishtiApplication.class).warn(tmpWarning);   // again, now that the log file is open
            }
            Restarter.await();
            ctx.close();
        }
    }
}
