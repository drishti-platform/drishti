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
package com.ash.drishtiplatform.framework.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * {@link FileUserStore#putAll} when the file cannot be written: it throws, the users in memory are as before and the file on disk is
 * byte-identical (a real failure: the temporary file's path is taken by a directory, which holds as any user, root included).
 */
@Tag("kernel")
class FileUserStoreBatchTest {

    @TempDir
    Path dir;

    static User user(String name, String role) {
        Instant t = Instant.parse("2026-12-30T00:00:00Z");
        return new User(name, name, "", "", Set.of(role), true, false, "h", 0, null, t, t, null, null, null);
    }

    @Test
    void aFailedWriteChangesNeitherMemoryNorTheFile() throws Exception {
        Path file = dir.resolve("users.json");
        FileUserStore store = new FileUserStore(file);
        store.put(user("ann", "trader"));
        store.put(user("ben", "trader"));
        byte[] before = Files.readAllBytes(file);
        Files.createDirectories(file.resolveSibling("users.json.tmp"));        // the write's temporary file cannot be made

        assertThatThrownBy(() -> store.putAll(List.of(user("ann", "risk"), user("ben", "risk"), user("cal", "risk")))).isInstanceOf(RuntimeException.class);
        assertThat(store.find("ann").orElseThrow().roles()).containsExactly("trader");
        assertThat(store.find("cal")).as("a new user of the failed batch is not kept").isEmpty();
        assertThat(Files.readAllBytes(file)).isEqualTo(before);

        Files.delete(file.resolveSibling("users.json.tmp"));
        store.putAll(List.of(user("ann", "risk"), user("cal", "risk")));
        assertThat(new FileUserStore(file).find("cal").orElseThrow().roles()).containsExactly("risk");
    }
}
