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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The command file of a lane server holds what the server needs, never the caller's whole shell: no session token, no secret, by name or value. */
@Tag("kernel")
class LaneEnvLeakTest {

    @Test
    void onlyTheVariablesTheServerNeedsAreKept() {
        List<String> inherit = new ArrayList<>();
        Map<String, String> caller = new java.util.TreeMap<>(Map.of("PATH", "/bin", "LC_ALL", "C", "DRISHTI_PORT", "1", "JAVA_HOME", "/jdk",
                "CLAUDE_X_TOKEN", "tok-value", "FOO_SECRET", "sec-value", "ANTHROPIC_API_KEY", "k", "GH_TOKEN", "g"));
        caller.putAll(Map.of("GITHUB_PAT", "p", "AWS_SECRET_ACCESS_KEY", "aws-value", "AWS_REGION", "r"));
        Map<String, String> env = PackagedServer.leanEnv(caller, inherit);
        assertThat(env).containsOnlyKeys("PATH", "LC_ALL", "DRISHTI_PORT", "JAVA_HOME", "AWS_REGION");
        assertThat(inherit).containsExactly("AWS_SECRET_ACCESS_KEY");        // a secret by name: handed over in the process environment, not written
        assertThat(env.toString() + inherit).doesNotContain("tok-value", "sec-value", "aws-value", "CLAUDE", "FOO_SECRET");
    }
}
