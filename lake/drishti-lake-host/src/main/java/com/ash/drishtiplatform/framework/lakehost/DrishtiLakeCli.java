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
package com.ash.drishtiplatform.framework.lakehost;

import com.ash.drishtiplatform.lake.config.LakesCli;
import com.ash.drishtiplatform.lake.load.LakeCheck;
import com.ash.drishtiplatform.lake.load.LakeLoad;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Drishti Lake's commands with Drishti's runtime ({@link DrishtiLake#runtime()}: its catalog, so the shipped lakes, the packs and the
 * connector templates are seen as the server sees them): {@code load} (the loader, {@code LakeLoad}) {@code check}
 * ({@code LakeCheck}) and {@code lakes} (the lake files' reader, {@code LakesCli}), and {@code serve}: one JVM that runs many loads, one after the
 * other, as lines arrive on its input ({@link #serve}); a lake build with hundreds of tables starts a few of these, not a JVM a table.
 * The server's loader child process and {@code tools/drishti.py lake} start this class.
 */
public final class DrishtiLakeCli {

    private DrishtiLakeCli() {
    }

    public static void main(String[] args) {
        System.exit(run(args));
    }

    static int run(String[] args) {
        if (args.length == 0) {
            System.err.println("usage: DrishtiLakeCli load|check [the command's arguments]");
            return 2;
        }
        String[] rest = Arrays.copyOfRange(args, 1, args.length);
        return switch (args[0]) {
            case "load" -> LakeLoad.run(DrishtiLake.runtime(), rest, System.out);
            case "check" -> LakeCheck.run(DrishtiLake.runtime(), rest, System.out);
            case "serve" -> serve(System.in, System.out);
            case "lakes" -> LakesCli.run(DrishtiLake.runtime(), rest, System.out);
            default -> {
                System.err.println("unknown command " + args[0] + ": load, serve, check or lakes");
                yield 2;
            }
        };
    }

    /**
     * The load worker: each input line is a JSON array of {@code load} arguments; the load runs in this JVM (the runtime is built once) and the
     * answer is one JSON line {@code {"exit":N,"out":"what the load printed"}} on {@code answers}. Ends at the end of the input. A load's own
     * output never reaches {@code answers} except inside "out", so the protocol cannot be broken by what a load prints.
     */
    static int serve(java.io.InputStream in, PrintStream answers) {
        ObjectMapper json = new ObjectMapper();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {
                if (line.isBlank()) {
                    continue;
                }
                ByteArrayOutputStream buffer = new ByteArrayOutputStream();
                int exit;
                try (PrintStream out = new PrintStream(buffer, true, StandardCharsets.UTF_8)) {
                    List<String> args = new ArrayList<>();
                    for (JsonNode a : json.readTree(line)) {
                        args.add(a.asText());
                    }
                    exit = LakeLoad.run(DrishtiLake.runtime(), args.toArray(new String[0]), out);
                } catch (RuntimeException | java.io.IOException e) {
                    buffer.writeBytes(("the load worker: " + e + "\n").getBytes(StandardCharsets.UTF_8));
                    exit = 1;
                }
                ObjectNode answer = json.createObjectNode();
                answer.put("exit", exit);
                answer.put("out", buffer.toString(StandardCharsets.UTF_8));
                answers.println(answer);
                answers.flush();
            }
        } catch (java.io.IOException e) {
            System.err.println("the load worker: " + e);
            return 1;
        }
        return 0;
    }
}
