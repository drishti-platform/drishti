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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Guard (i10 W1, Drishti AI out of the kernel): the framework holds no AI implementation. It may import {@code com.ash.drishtiplatform.ai.api.*}
 * (types and interfaces, from the {@code drishti-ai-api} jar) and nothing else of {@code com.ash.drishtiplatform.ai}; it declares no
 * provider, no module {@code kernel/drishti-ai}, no {@code config/ai} or {@code config/mcp} example, and the console keeps no {@code core/ai}.
 * Drishti AI is an optional add-on: the server compiles and wires without its jar.
 */
@Tag("kernel")
class NoAiCodeInFrameworkTest {

    private static final Pattern IMPORT = Pattern.compile("(?m)^\\s*import\\s+(?:static\\s+)?(com\\.ash\\.drishtiplatform\\.(?:framework\\.)?ai\\.[\\w.*]+)");
    private static final Pattern PROVIDER = Pattern.compile("(?m)\\b(?:class|record)\\s+\\w*Provider\\b[^{;]*\\b(?:implements|extends)\\b[^{;]*\\bLlm?Provider\\b", Pattern.CASE_INSENSITIVE);

    /** An import of the AI packages that is not the API. */
    static boolean badImport(String source) {
        var m = IMPORT.matcher(source);
        while (m.find()) {
            if (!m.group(1).startsWith("com.ash.drishtiplatform.ai.api.")) {
                return true;
            }
        }
        return false;
    }

    @Test
    void theFrameworkImportsTheAiApiOnly() throws IOException {
        Path root = RepositoryFiles.root();
        List<String> out = new ArrayList<>();
        for (Path p : RepositoryFiles.withSuffixes(Set.of(".java"))) {
            String rel = root.relativize(p).toString().replace('\\', '/');
            if (rel.endsWith("NoAiCodeInFrameworkTest.java")) {
                continue;
            }
            String src = Files.readString(p);
            if (badImport(src)) {
                out.add(rel + " imports an AI package other than com.ash.drishtiplatform.ai.api");
            }
            if ((rel.startsWith("kernel/") || rel.startsWith("capabilities/")) && PROVIDER.matcher(src).find()) {
                out.add(rel + " declares a model provider");
            }
        }
        assertThat(out).isEmpty();
    }

    @Test
    void noAiModuleConfigOrConsoleLayerRemains() throws IOException {
        Path root = RepositoryFiles.root();
        assertThat(root.resolve("kernel/drishti-ai")).as("the AI code lives in the drishti-ai repository").doesNotExist();
        for (String dir : List.of("config/ai", "config/mcp")) {
            Path d = root.resolve(dir);
            if (Files.isDirectory(d)) {
                try (var s = Files.list(d)) {
                    assertThat(s.filter(f -> f.getFileName().toString().endsWith(".yaml.example")).toList()).as(dir + " examples live in drishti-ai").isEmpty();
                }
            }
        }
        assertThat(root.resolve("drishti-console").resolve("core/ai")).as("the console calls the server's AI layer only (THIN_CONSOLE_DESIGN.md step S7)").doesNotExist();
    }

    @Test
    void theScanSeesWhatItShould() {
        assertThat(badImport("import com.ash.drishtiplatform.ai.DefaultLlmRegistry;")).isTrue();
        assertThat(badImport("import com.ash.drishtiplatform.framework.ai.LlmGateway;")).isTrue();
        assertThat(badImport("import com.ash.drishtiplatform.ai.api.LlmGateway;")).isFalse();
        assertThat(PROVIDER.matcher("final class MyProvider extends BaseProvider implements LlmProvider {").find()).isTrue();
    }
}
