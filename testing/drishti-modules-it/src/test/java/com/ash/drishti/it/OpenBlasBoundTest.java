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
package com.ash.drishti.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * T10 (i9a lane O, owner decision D4): the OpenBLAS the engine binds in the PACKAGED server. The engine JAR carries no JavaCPP or OpenBLAS
 * ({@code org.bytedeco.} is a platform package the host provides, engine SPEC 17.1), the server's own copy is the one copy per JVM, and
 * {@code linear-algebra: auto} binds it. Fails on a fallback: the engine's start log line must read {@code linear algebra: OpenBLAS},
 * never {@code Java (...)} (before i9a it read {@code Java (NoClassDefFoundError ... Slf4jLogger)}). The figures with {@code auto} must
 * equal those with Java forced, bit for bit (the API's whole units, every scope asked).
 */
@Tag("kernel")
class OpenBlasBoundTest {

    static final Path FOLDER = Path.of(System.getProperty("drishti.g14.dir")).toAbsolutePath().resolve("openblas-bound");
    static final List<String> SCOPES = List.of("NODE:MGMT~DESK-CREDIT", "NODE:LEGAL~LE-NY", "PORT:PF-CREDIT-DESK", "PORT:PF-LE-NY");

    @Test
    void autoBindsTheHostsOpenBlasAndTheFiguresAreJavasBits() throws Exception {
        Path lake = PackagedServer.sharedLake();   // the ONE shared lake, read only
        List<String> auto = run("auto", lake);
        List<String> java = run("java", lake);
        assertThat(auto).as("the figures of auto (OpenBLAS) and of java").isEqualTo(java);
        assertThat(auto).hasSize(SCOPES.size() * 2);
    }

    private static List<String> run(String mode, Path lake) throws Exception {
        Path work = FOLDER.resolve("server-" + mode);
        RiskSideBySideTest.deleteTree(work);
        List<String> figures = new ArrayList<>();
        // the system baskets asked (PORT:) are the market-risk pack's seed, which PackagedServer turns on (DRISHTI_MODULE_BANKING_VAR_SYSTEM_BASKETS_SEED):
        // without it the seed follows DRISHTI_DEMO_ENABLED (false here) and every PORT: scope is DRS-5221
        try (PackagedServer server = PackagedServer.start(work, lake, "2026-09-30", Map.of("DRISHTI_NATIVE_BLAS_MODE", mode))) {
            for (String scope : SCOPES) {
                JsonNode got = server.get("/api/v1/risk/var/scope?scope=" + URLEncoder.encode(scope, StandardCharsets.UTF_8)
                        + "&asOf=2026-09-30&ccy=USD&window=250");
                assertThat(got.path("var").isNumber()).as(scope + " answered: " + got).isTrue();
                figures.add(scope + " VaR " + got.path("var").asText());
                figures.add(scope + " ES " + got.path("es").asText());
            }
        }
        try (var jars = Files.list(work.resolve("lib").resolve("engines"))) {                   // one copy per JVM: the server's, none in an engine JAR
            for (Path jar : jars.filter(j -> j.toString().endsWith(".jar")).toList()) {
                try (java.util.zip.ZipFile z = new java.util.zip.ZipFile(jar.toFile())) {
                    assertThat(z.stream().map(java.util.zip.ZipEntry::getName).filter(n -> n.startsWith("org/bytedeco/")).findFirst())
                            .as(jar.getFileName() + " carries no JavaCPP or OpenBLAS").isEmpty();
                }
            }
        }
        String log = Files.readString(work.resolve("server.log"));
        List<String> lines = log.lines().filter(l -> l.contains("linear algebra:")).toList();
        assertThat(lines).as("the engine says which linear algebra it bound (" + mode + ")").isNotEmpty();
        if (mode.equals("auto")) {
            assertThat(lines).as("auto bound the host's OpenBLAS, not a fallback").allMatch(l -> l.contains("linear algebra: OpenBLAS"));
            assertThat(log).doesNotContain("Slf4jLogger").doesNotContain("NoClassDefFoundError");
        } else {
            assertThat(lines).allMatch(l -> l.contains("Java (chosen)"));
        }
        return figures;
    }
}
