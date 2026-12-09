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
package com.ash.drishtiplatform.framework.module.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("kernel")
class ModuleIdsTest {

    @Test
    void theRuleAcceptsUnderscores() {
        assertThat(ModuleIds.isValid("energy_markets")).isTrue();
        assertThat(ModuleIds.isValid("a1")).isTrue();
        assertThat(ModuleIds.isValid("1a")).isTrue();
        assertThat(ModuleIds.isValid("a".repeat(64))).isTrue();
    }

    @Test
    void theRuleRefusesWhatItMust() {
        assertThat(ModuleIds.isValid("123")).isFalse();
        assertThat(ModuleIds.isValid("_x")).isFalse();
        assertThat(ModuleIds.isValid("-x")).isFalse();
        assertThat(ModuleIds.isValid("Geo")).isFalse();
        assertThat(ModuleIds.isValid("a".repeat(65))).isFalse();
        assertThat(ModuleIds.isValid("")).isFalse();
        assertThat(ModuleIds.isValid(null)).isFalse();
        assertThat(ModuleIds.isValid("a b")).isFalse();
        assertThat(ModuleIds.isValid("energy-markets")).as("a hyphen is retired").isFalse();
        assertThat(ModuleIds.isValid("a-b")).isFalse();
    }

    @Test
    void anApiPrefixUsesTheSameCharacters() {
        assertThat(ModuleIds.isValidPrefix("energy_markets")).isTrue();
        assertThat(ModuleIds.isValidPrefix("energy_markets/v_1")).isTrue();
        assertThat(ModuleIds.isValidPrefix("energy_markets/")).isFalse();
        assertThat(ModuleIds.isValidPrefix("_x")).isFalse();
        assertThat(ModuleIds.isValidPrefix("energy-markets")).isFalse();
        assertThat(ModuleIds.isValidPrefix("energy_markets/v-1")).isFalse();
    }

    @Test
    void aManifestWithAnUnderscoreIdIsRead() {
        DmodManifest m = DmodManifest.read(new ByteArrayInputStream(yaml("energy_markets").getBytes(StandardCharsets.UTF_8)), "test");
        assertThat(m.id()).isEqualTo("energy_markets");
    }

    @Test
    void aManifestWithAHyphenIdIsRefused() {
        assertThatThrownBy(() -> DmodManifest.read(new ByteArrayInputStream(yaml("energy-markets").getBytes(StandardCharsets.UTF_8)), "test"))
                .isInstanceOf(ModuleRefusedException.class).hasMessageContaining(ModuleIds.MESSAGE);
    }

    @Test
    void theCharacterClassesHaveNoHyphen() {
        assertThat(ModuleIds.PATTERN.pattern().replace("a-z", "").replace("0-9", "")).doesNotContain("-");
        assertThat(ModuleIds.SEGMENT.pattern().replace("a-z", "").replace("0-9", "")).doesNotContain("-");
    }

    @Test
    void theRenameMapOldIdsAreRefusedAndItsNewIdsAreValid() {
        com.ash.drishtiplatform.framework.common.support.ModuleIdMap.all().forEach((old, now) -> {
            assertThat(ModuleIds.isValid(old)).as(old).isFalse();
            assertThat(ModuleIds.isValid(now)).as(now).isTrue();
        });
    }

    @Test
    void aManifestWithABadIdIsRefusedWithTheSharedWords() {
        assertThatThrownBy(() -> DmodManifest.read(new ByteArrayInputStream(yaml("_x").getBytes(StandardCharsets.UTF_8)), "test"))
                .isInstanceOf(ModuleRefusedException.class).hasMessageContaining(ModuleIds.MESSAGE);
    }

    private static String yaml(String id) {
        return "format: 1\nid: " + id + "\nversion: 0.1.0\ntitle: T\nabout: A\ndomain: d\npublisher: {name: P, id: p}\nlicence: {feature: " + id + "}\n"
                + "kernel: \">=0.1\"\nrachana: \">=1.0\"\ncontracts: \">=1.0\"\nplugin-api: \">=2.0\"\nelements: \">=2.4\"\n";
    }
}
