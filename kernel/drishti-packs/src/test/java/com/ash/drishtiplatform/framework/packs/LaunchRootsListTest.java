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
package com.ash.drishtiplatform.framework.packs;
import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The launch roots for a list of modules folders and the added folder (i9f MM03, KERNEL_AND_MODULES.md 4.1): each entry resolved on its own,
 * shown in the resolved-paths block (the Admin snapshot), written back as the same list; a folder missing from the list stops the start.
 */
@Tag("kernel")
class LaunchRootsListTest {

    private static LaunchRoots.Result resolve(Map<String, String> settings) {
        return LaunchRoots.resolve(settings::get, k -> "(test)");
    }

    @Test
    void aListIsResolvedEntryByEntryAndEveryFolderIsShown(@TempDir Path tmp) throws Exception {
        Path fw = Files.createDirectories(tmp.resolve("fw/modules"));
        Path app = Files.createDirectories(tmp.resolve("app/modules"));
        Files.createDirectories(tmp.resolve("data/identity"));
        Map<String, String> s = new HashMap<>();
        s.put("drishti.home", tmp.toString());
        s.put("drishti.data.dir", tmp.resolve("data").toString());
        s.put("drishti.modules.home", fw + " , " + app);

        LaunchRoots.Result r = resolve(s);

        assertThat(r.problems()).isEmpty();
        assertThat(r.values()).containsEntry("drishti.modules.home", fw + "," + app);
        assertThat(r.roots().stream().filter(x -> x.name().equals("modules")).map(LaunchRoots.Resolved::path).toList()).containsExactly(fw, app);
        assertThat(r.report()).contains(fw.toString()).contains(app.toString());
    }

    @Test
    void aFolderOfTheListThatIsNotThereStopsTheStartNamingIt(@TempDir Path tmp) throws Exception {
        Path fw = Files.createDirectories(tmp.resolve("fw/modules"));
        Files.createDirectories(tmp.resolve("data/identity"));
        Path gone = tmp.resolve("app/modules");
        Map<String, String> s = new HashMap<>();
        s.put("drishti.home", tmp.toString());
        s.put("drishti.data.dir", tmp.resolve("data").toString());
        s.put("drishti.modules.home", fw + "," + gone);

        LaunchRoots.Result r = resolve(s);

        assertThat(String.join("; ", r.problems())).contains("modules: " + gone + " is not there").contains("drishti.modules.home");
    }

    @Test
    void aRelativeEntryOfAListIsRefusedAsAListIsNeverAnchored(@TempDir Path tmp) throws Exception {
        Path fw = Files.createDirectories(tmp.resolve("modules"));
        Files.createDirectories(tmp.resolve("more"));
        Files.createDirectories(tmp.resolve("data/identity"));
        Map<String, String> s = new HashMap<>();
        s.put("drishti.home", tmp.toString());
        s.put("drishti.data.dir", tmp.resolve("data").toString());
        s.put("drishti.modules.home", fw + ",more");

        LaunchRoots.Result r = resolve(s);

        assertThat(String.join("; ", r.problems())).contains("'more', a relative path, in a list of folders").contains("a list is never anchored");
    }

    @Test
    void theAddedFolderDefaultsUnderTheDataFolderAndIsShown(@TempDir Path tmp) throws Exception {
        Files.createDirectories(tmp.resolve("modules"));
        Files.createDirectories(tmp.resolve("data/identity"));
        Map<String, String> s = new HashMap<>();
        s.put("drishti.home", tmp.toString());
        s.put("drishti.data.dir", tmp.resolve("data").toString());

        LaunchRoots.Result r = resolve(s);

        assertThat(r.problems()).isEmpty();                                   // it need not be there: nothing writes it yet
        assertThat(r.values()).containsEntry("drishti.modules.added", tmp.resolve("data/modules/added").toString());
        assertThat(r.report()).contains("modules added").contains("default under data");
    }
}
