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
package com.ash.drishtiplatform.framework.server.items;

import com.ash.drishtiplatform.framework.server.analytics.items.ProductItemKinds;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A1 S5: a site's old {@code bi/} items folder is refused at start, in words naming {@code rupaka/}; nothing is read from it. */
@Tag("kernel")
class ItemFolderRetiredDirTest {

    @TempDir
    Path site;

    @Test
    void anOldBiFolderWithItemFoldersIsRefusedNamingTheNewOne() throws Exception {
        Files.createDirectories(site.resolve("bi/reports"));
        assertThatThrownBy(() -> ItemFolder.refuseRetiredFolder(site.resolve("rupaka"), ProductItemKinds.all().byFolder().keySet()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContainingAll(site.resolve("bi").toString(), "old folder", site.resolve("rupaka").toString(), "tables/");
    }

    @Test
    void aBiFolderWithNoItemFolderAnotherNameOrAnExplicitFolderIsLeftAlone() throws Exception {
        assertThatCode(() -> ItemFolder.refuseRetiredFolder(site.resolve("rupaka"), ProductItemKinds.all().byFolder().keySet())).doesNotThrowAnyException();       // no bi/
        Files.createDirectories(site.resolve("bi/other"));
        assertThatCode(() -> ItemFolder.refuseRetiredFolder(site.resolve("rupaka"), ProductItemKinds.all().byFolder().keySet())).doesNotThrowAnyException();       // bi/ holds none of the item folders
        Files.createDirectories(site.resolve("bi/boards"));
        assertThatCode(() -> ItemFolder.refuseRetiredFolder(site.resolve("mine"), ProductItemKinds.all().byFolder().keySet())).doesNotThrowAnyException();         // a folder the site named itself
        assertThatCode(() -> ItemFolder.refuseRetiredFolder(null, java.util.List.of())).doesNotThrowAnyException();
        assertThat(site.resolve("bi")).isDirectory();
    }
}
