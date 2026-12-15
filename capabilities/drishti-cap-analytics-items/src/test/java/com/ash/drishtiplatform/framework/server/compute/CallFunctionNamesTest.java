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
package com.ash.drishtiplatform.framework.server.compute;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.rachana.el.FunctionProvider;
import com.ash.drishtiplatform.rachana.el.FunctionTable;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ServiceLoader;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The name {@code call} is free: Core, the reserved names and every other provider on the class path leave it alone. */
@Tag("kernel")
class CallFunctionNamesTest {

    @Test
    void callIsNotACoreFunction() {
        assertThat(FunctionTable.core().has("call")).isFalse();
    }

    @Test
    void callIsNotAReservedName() throws Exception {
        Path reserved = Path.of(System.getProperty("user.dir")).resolve("../../../drishti-rachana/spec/1/reserved.yaml").normalize();
        if (Files.exists(reserved)) {
            assertThat(Files.readAllLines(reserved)).noneMatch(l -> l.matches("\\s*-\\s*call\\s*(#.*)?") || l.matches(".*[\\[,]\\s*call\\s*[,\\]].*"));
        }
        var in = CallFunctionNamesTest.class.getResourceAsStream("/spec/1/reserved.yaml");
        if (in != null) {
            try (in) {
                assertThat(new String(in.readAllBytes())).doesNotContainPattern("(?m)^\\s*-\\s*call\\s*(#.*)?$");
            }
        }
    }

    @Test
    void noOtherProviderGivesIt() {
        for (FunctionProvider p : ServiceLoader.load(FunctionProvider.class)) {
            assertThat(p.functions()).extracting(FunctionProvider.Provided::name).doesNotContain("call");
        }
    }

    @Test
    void aSutraCompilesCallAtTheDefaultLevel() {
        Runnable off = com.ash.drishtiplatform.framework.server.modules.host.RachanaFunctions.registerPlatform("core", new CallFunction(null));
        try {
            assertThat(com.ash.drishtiplatform.framework.rachana.DrishtiRachana.level()).isEqualTo(com.ash.drishtiplatform.rachana.profile.Grammar.DEFAULT_LEVEL);
            assertThat(com.ash.drishtiplatform.framework.rachana.DrishtiRachana.compiler().compile("call('compute-demo/path-sum@1', {values: [{PNL: 1}]}, {})")).isNotNull();
        } finally {
            off.run();
        }
    }
}
