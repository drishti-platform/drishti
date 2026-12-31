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
package com.ash.drishtiplatform.framework.server.dataload;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The door's archive hook delegates to Lake's check and defines no cap. Each path: a file Lake does not read as an archive is not asked; a
 * passing archive passes; a refusal with a cap is too large; a refusal without one is not acceptable, in Lake's words with the person's file
 * name; a failure Lake does not call a refusal is a server error. Lake is given the stored part under its own name and the person's name.
 * The same paths hold through the by-name wiring over a class with Lake's methods.
 */
@Tag("kernel")
class LakeArchiveHookTest {

    @TempDir Path dir;

    /** A stand-in with the static methods of Lake's public ArchiveCheck: the refusal depends on the name it is given. */
    public static final class FakeLake {
        static final List<String> SEEN = new ArrayList<>();

        public static Object check(Path file, String name, Function<String, String> settings) throws IOException {
            SEEN.add(file.getFileName() + " as " + name + " max-ratio=" + settings.apply("lake.archive.max-ratio"));
            if (name.startsWith("big")) {
                throw new Cap(file + ": past lake.archive.max-ratio (" + settings.apply("lake.archive.max-ratio") + ")");
            }
            if (name.startsWith("bad")) {
                throw new Corrupt(file + ": an entry is named as a path out of the archive");
            }
            if (name.startsWith("down")) {
                throw new IOException("disk read failed");
            }
            return null;
        }

        public static boolean refused(Throwable t) {
            return t instanceof Cap || t instanceof Corrupt;
        }

        public static Optional<String> cap(Throwable t) {
            return t instanceof Cap ? Optional.of("max-ratio") : Optional.empty();
        }
    }

    static final class Cap extends IOException {
        Cap(String m) {
            super(m);
        }
    }

    static final class Corrupt extends IOException {
        Corrupt(String m) {
            super(m);
        }
    }

    private Path part() throws IOException {
        return Files.writeString(dir.resolve(".part-1"), "PK");
    }

    private LakeArchiveHook direct(List<String> seen) {
        return new LakeArchiveHook((f, n) -> {
            seen.add(f.getFileName() + " as " + n);
            FakeLake.check(f, n, k -> "200");
        }, FakeLake::refused, FakeLake::cap);
    }

    @Test
    void aFileLakeDoesNotReadAsAnArchiveIsNotAsked() throws IOException {
        List<String> seen = new ArrayList<>();
        assertThat(direct(seen).check(part(), "trades.jsonl")).isNull();
        assertThat(seen).isEmpty();
        assertThat(LakeArchiveHook.archive("a.tar.gz")).isTrue();
        assertThat(LakeArchiveHook.archive("a.TAR.ZIP")).isTrue();
        assertThat(LakeArchiveHook.archive("a.zst")).isTrue();
        assertThat(LakeArchiveHook.archive("a.csv")).isFalse();
    }

    @Test
    void aPassingArchivePassesAndLakeSeesThePartUnderThePersonsName() throws IOException {
        List<String> seen = new ArrayList<>();
        assertThat(direct(seen).check(part(), "fine.xlsx")).isNull();
        assertThat(seen).containsExactly(".part-1 as fine.xlsx");
        try (var s = Files.list(dir)) {
            assertThat(s.map(p -> p.getFileName().toString()).toList()).as("no copy, no link").containsExactly(".part-1");
        }
    }

    @Test
    void aRefusalPastACapIsTooLarge() throws IOException {
        Path part = part();
        var r = direct(new ArrayList<>()).check(part, "big.zip");
        assertThat(r.tooLarge()).isTrue();
        assertThat(r.words()).contains("max-ratio").contains("big.zip").doesNotContain(part.toString());
    }

    @Test
    void anyOtherRefusalIsNotAcceptable() throws IOException {
        var r = direct(new ArrayList<>()).check(part(), "bad.tgz");
        assertThat(r.tooLarge()).isFalse();
        assertThat(r.words()).startsWith("bad.tgz: ").contains("path out");
    }

    @Test
    void aFailureLakeDoesNotCallARefusalIsAServerError() throws IOException {
        Path part = part();
        assertThatThrownBy(() -> direct(new ArrayList<>()).check(part, "down.gz"))
                .isInstanceOf(IllegalStateException.class).isNotInstanceOf(IOException.class).hasMessageContaining("down.gz")
                .hasRootCauseMessage("disk read failed");
    }

    @Test
    void theByNameWiringTakesTheNameOverloadAndLakesVerdict() throws Exception {
        FakeLake.SEEN.clear();
        LakeArchiveHook hook = LakeArchiveHook.over(FakeLake.class, k -> k.equals("lake.archive.max-ratio") ? "150" : null);
        Path part = part();
        assertThat(hook.check(part, "fine.zip")).isNull();
        var big = hook.check(part, "big.zip");
        assertThat(big.tooLarge()).isTrue();
        assertThat(big.words()).contains("(150)");
        assertThat(hook.check(part, "bad.zip").tooLarge()).isFalse();
        assertThatThrownBy(() -> hook.check(part, "down.zip")).isInstanceOf(IllegalStateException.class);
        assertThat(hook.check(part, "notes.txt")).isNull();
        assertThat(FakeLake.SEEN).containsExactly(".part-1 as fine.zip max-ratio=150", ".part-1 as big.zip max-ratio=150",
                ".part-1 as bad.zip max-ratio=150", ".part-1 as down.zip max-ratio=150");
    }
}
