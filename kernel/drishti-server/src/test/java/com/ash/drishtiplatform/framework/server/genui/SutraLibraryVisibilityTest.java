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
package com.ash.drishtiplatform.framework.server.genui;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.ash.drishtiplatform.api.kernel.api.security.Principal;
import com.ash.drishtiplatform.framework.rachana.DrishtiRachana;
import com.ash.drishtiplatform.framework.rachana.SutraRegistry;
import com.ash.drishtiplatform.framework.server.api.SutraLibraryController;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * {@code GET /api/v1/sutras/library} lists the fragments of the packs the caller sees: the same rule as the GenUI catalogue
 * ({@link GenUiVisibility}), so a user without the pack or the module finds none of its fragments (unseen is absent).
 */
@Tag("kernel")
class SutraLibraryVisibilityTest {

    @TempDir Path dir;

    private static final GenUiVisibility.Access ACCESS = new GenUiVisibility.Access() {
        @Override
        public boolean moduleOn(String module) {
            return !module.equals("off-module");
        }

        @Override
        public String moduleOfPack(String pack) {
            return pack.equals("gated") ? "off-module" : null;
        }

        @Override
        public boolean packVisible(Principal who, String pack) {
            return who.user().equals("banker");
        }
    };

    @AfterEach
    void reset() {
        DrishtiRachana.blocks().kit(null);
        DrishtiRachana.blocks().load(List.of());
    }

    private void pack(String name) throws Exception {
        Path lib = Files.createDirectories(dir.resolve(name + "-folder").resolve("sutras").resolve("common"));
        Files.writeString(lib.resolve("..").resolve("..").resolve("pack.yaml"), "name: " + name + "\ntitle: " + name + "\n");
        String keyFigure = Files.readString(Path.of(com.ash.drishtiplatform.lake.tck.TestRoots.repo(), "config", "ui-kit", "fragments", "key-figure.v1.fragment.yaml"));
        Files.writeString(lib.resolve("card.v1.fragment.yaml"), keyFigure.replace("key-figure", "card"));
    }

    private String list(String user) throws Exception {
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new SutraLibraryController(mock(SutraRegistry.class), new GenUiVisibility(ACCESS))).build();
        return mvc.perform(get("/api/v1/sutras/library").requestAttr(Principal.ATTRIBUTE, new Principal(user, List.of())))
                .andReturn().getResponse().getContentAsString();
    }

    @Test
    void aUserWithoutThePackOrItsModuleFindsNoneOfItsFragments() throws Exception {
        pack("demo");
        pack("gated");
        var problems = DrishtiRachana.blocks().load(List.of(dir.resolve("demo-folder/sutras"), dir.resolve("gated-folder/sutras")));
        assertThat(problems).isEmpty();
        assertThat(DrishtiRachana.blocks().blocks().stream().map(com.ash.drishtiplatform.rachana.parse.SutraBlocks.Block::ref).toList()).as("the probe packs loaded").contains("demo/card@1", "gated/card@1");
        String banker = list("banker");
        assertThat(banker).contains("demo/card@1").doesNotContain("gated/card@1");          // the module of the second is off for everybody
        String nobody = list("nobody");
        assertThat(nobody).doesNotContain("demo/card", "gated/card");
    }
}
