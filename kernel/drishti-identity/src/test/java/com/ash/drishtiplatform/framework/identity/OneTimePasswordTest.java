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
import java.time.Duration;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A password reset a second administrator approved: a random one-time password that signs in until its time is over, must be changed at that
 * sign-in, and is never kept, logged or audited (only its hash, with the instant it stops signing in).
 */
@Tag("kernel")
class OneTimePasswordTest {

    @TempDir
    Path dir;

    private UserService service() {
        IdentityProperties p = new IdentityProperties(dir.resolve("users.json").toString(), dir.resolve("audit.jsonl").toString(),
                1000, 10, 3, Duration.ofMinutes(15), true, null, null, null, false, false, dir.resolve("prefs").toString(), null, null, null, null, null);
        return new UserService(new FileUserStore(Path.of(p.usersFile())), new PasswordHasher(1000), new FileAuditLog(Path.of(p.auditFile())), p,
                Set.of("admin", "trader"));
    }

    private static UserService.Profile trader() {
        return new UserService.Profile("Tina", null, null, Set.of("trader"), true, null);
    }

    @Test
    void theOneTimePasswordSignsInOnceChangedAndIsNeverKept() throws Exception {
        UserService s = service();
        s.create("ada", "tina", trader(), "tina-own-secret-1", false);
        UserService.OneTime t = s.resetPasswordOnce("bob", "tina", Duration.ofHours(24));
        assertThat(t.password()).hasSizeGreaterThanOrEqualTo(20).containsPattern("[A-Za-z]").containsPattern("[0-9]");
        assertThat(t.user().mustChangePassword()).as("must be changed at the next sign-in").isTrue();
        assertThat(t.toString()).doesNotContain(t.password());
        assertThatThrownBy(() -> s.authenticate("tina", "tina-own-secret-1")).as("the old password no longer signs in")
                .hasMessageContaining("wrong password");
        User in = s.authenticate("tina", t.password());
        assertThat(in.mustChangePassword()).isTrue();
        User changed = s.changeOwnPassword("tina", t.password(), "tina-new-secret-2");
        assertThat(changed.mustChangePassword()).isFalse();
        assertThat(PasswordHasher.onceUntil(changed.passwordHash())).as("her own password is an ordinary one").isNull();
        assertThat(s.authenticate("tina", "tina-new-secret-2").username()).isEqualTo("tina");
        String audit = Files.readString(dir.resolve("audit.jsonl"));
        String users = Files.readString(dir.resolve("users.json"));
        assertThat(audit).contains("password-reset-one-time").doesNotContain(t.password());
        assertThat(users).doesNotContain(t.password());
    }

    @Test
    void aOneTimePasswordWhoseTimeIsOverNeitherSignsInNorChangesThePassword() {
        UserService s = service();
        s.create("ada", "tina", trader(), "tina-own-secret-1", false);
        UserService.OneTime t = s.resetPasswordOnce("bob", "tina", Duration.ZERO);
        assertThatThrownBy(() -> s.authenticate("tina", t.password())).hasMessage(UserService.ONCE_EXPIRED);
        assertThatThrownBy(() -> s.changeOwnPassword("tina", t.password(), "tina-new-secret-2")).hasMessage(UserService.ONCE_EXPIRED);
        assertThat(s.signsInWith("tina", t.password())).isFalse();
        assertThatThrownBy(() -> s.authenticate("tina", "a-wrong-guess-9")).as("a wrong guess says nothing of the one-time password")
                .hasMessageContaining("wrong password");
    }
}
