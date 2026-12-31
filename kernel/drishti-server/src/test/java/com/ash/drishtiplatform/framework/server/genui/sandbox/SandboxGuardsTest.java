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
package com.ash.drishtiplatform.framework.server.genui.sandbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Gate GB, drishti bridge conditions 2 and 4: the confirmation's words are inert, and a short secret never signs frames in silence. */
@Tag("kernel")
class SandboxGuardsTest {

    @Test
    void theConfirmSummaryNeutralisesControlFormatAndBidiCharacters() {
        ObjectNode in = new ObjectMapper().createObjectNode();
        in.put("desk", "FX\u202Eevil\u202C\u2066x\u2069\u200B\u2028y\u2029z\u0007\u0085w");
        String s = SandboxService.summary("Raise {desk} now", in);
        assertThat(s).doesNotContainPattern("[\\p{Cc}\\p{Cf}\\u2028\\u2029]");
        assertThat(s).startsWith("Raise FX evil").endsWith(" now").contains("x").contains("y").contains("z").contains("w");
        assertThat(SandboxService.neutral("\uFEFFa\u00ADb")).isEqualTo(" a b");
    }

    @Test
    void aShortSecretStopsTheStartWhenTheCodeLayerIsOn() {
        String longSecret = "x".repeat(32);
        assertThat(SandboxConfiguration.frameToken(true, longSecret, List.of("sutra", "code"))).isNotNull();
        assertThatThrownBy(() -> SandboxConfiguration.frameToken(true, "short", List.of("sutra", " Code ")))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("at least 32 bytes").hasMessageNotContaining("short");
        assertThatThrownBy(() -> SandboxConfiguration.frameToken(true, null, List.of("code"))).isInstanceOf(IllegalStateException.class);
        assertThat(SandboxConfiguration.frameToken(true, "short", List.of("sutra", "elements"))).as("the code layer off: nothing served is signed").isNotNull();
        assertThat(SandboxConfiguration.frameToken(false, null, List.of("code"))).as("sign-in off: the code layer is refused anyway (X3)").isNotNull();
    }

    @Test
    void loopbackIsReadAsAnAddressNeverAName() {
        for (String h : new String[] {"localhost", "127.0.0.1", "127.255.255.255", "127.1.2.3", "::1", "[::1]"}) {
            assertThat(SandboxSettings.loopback(h)).as(h).isTrue();
        }
        for (String h : new String[] {"127.evil.com", "127.0.0.1.evil.com", "127.0.0.256", "127.0.0", "128.0.0.1", "localhost.evil.com", "0.0.0.0", "", "127..0.1"}) {
            assertThat(SandboxSettings.loopback(h)).as(h).isFalse();
        }
        assertThat(SandboxSettings.loopback(null)).isFalse();
    }

    @Test
    void theHealthRowIsUpOnlyWhileTheSandboxStands() {
        assertThat(SandboxConfiguration.health(true, "ok").getStatus()).isEqualTo(org.springframework.boot.actuate.health.Status.UP);
        org.springframework.boot.actuate.health.Health down = SandboxConfiguration.health(false, "last frame refused: not cross-site");
        assertThat(down.getStatus()).as("not up, and never down for the server").isEqualTo(org.springframework.boot.actuate.health.Status.UNKNOWN);
        assertThat(down.getDetails()).containsEntry("genui.sandbox", "last frame refused: not cross-site");
    }
}
