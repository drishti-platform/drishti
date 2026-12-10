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
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * i10 W7: the host_app ({@code packaging/drishti-app}) is a thin assembly. It holds no source of its own and its pom names what the server is
 * made of: the kernel ({@code drishti-server}), every capability jar of {@code capabilities/pom.xml} (a capability added there must be added
 * here, or the executable jar would not carry it) and the analytics engine.
 */
@Tag("kernel")
class HostAppIsThinAssemblyTest {

    private static final Pattern MODULE = Pattern.compile("<module>([^<]+)</module>");
    private static final Pattern DEP = Pattern.compile("<artifactId>([^<]+)</artifactId>");

    @Test
    void theAssemblyHoldsNoCode() throws IOException {
        Path app = RepositoryFiles.root().resolve("packaging/drishti-app");
        assertThat(app.resolve("src")).as("the assembly holds no source, no resource, no test").doesNotExist();
    }

    @Test
    void theAssemblyNamesTheKernelEveryCapabilityAndTheAnalyticsEngine() throws IOException {
        Path root = RepositoryFiles.root();
        String capabilities = Files.readString(root.resolve("capabilities/pom.xml"));
        List<String> declared = new ArrayList<>();
        Matcher d = DEP.matcher(dependencies(Files.readString(root.resolve("packaging/drishti-app/pom.xml"))));
        while (d.find()) {
            declared.add(d.group(1));
        }
        List<String> expected = new ArrayList<>(List.of("drishti-server", "engine-analytics"));
        Matcher m = MODULE.matcher(capabilities);
        while (m.find()) {
            expected.add(m.group(1).trim());
        }
        assertThat(expected).as("capabilities/pom.xml lists capability modules").anyMatch(a -> a.startsWith("drishti-cap-"));
        assertThat(declared).as("the artifacts packaging/drishti-app/pom.xml declares").containsAll(expected);
    }

    /** The first {@code <dependencies>} block (the profile's own are the optional add-ons). */
    private static String dependencies(String pom) {
        int from = pom.indexOf("<dependencies>");
        return pom.substring(from, pom.indexOf("</dependencies>", from));
    }
}
