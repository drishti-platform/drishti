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
package com.ash.drishtiplatform.framework.server.edit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.identity.PreferenceStore;
import com.ash.drishtiplatform.framework.server.genui.GenUiActionRequests;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.zaxxer.hikari.HikariDataSource;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mockito;

/**
 * KV-D1 D1-7 (KG-P ruling B): service-action requests share the change store, and no write-back path reads them: approve, reject, withdraw,
 * get, known and the lists answer as if there were no such change.
 */
@Tag("kernel")
class EditServiceActionRowsTest {

    static final Principal ADMIN = new Principal("bea", List.of("admin"));

    @TempDir
    Path dir;
    HikariDataSource ds;
    EditService edits;
    String id;

    @BeforeEach
    void open() {
        ds = EditTestDb.sqlite(dir);
        ChangeRequests store = new ChangeRequests(ds);
        Entitlements entitlements = Mockito.mock(Entitlements.class);
        Mockito.when(entitlements.isAdmin(Mockito.any())).thenReturn(true);
        edits = new EditService(Mockito.mock(EditRecords.class), new EditLog(ds), store, Mockito.mock(EditableFields.class), entitlements,
                Mockito.mock(PreferenceStore.class), Mockito.mock(AuditLog.class), () -> null, () -> LocalDate.of(2026, 12, 29));
        id = new GenUiActionRequests(store).add("kernel.users.set-roles", "identity.users.set-roles", "core", "eve", Map.of("username", "eve"), "", "ada", 1);
    }

    @AfterEach
    void close() {
        ds.close();
    }

    static void notFound(Runnable r) {
        assertThatThrownBy(r::run).isInstanceOf(DrishtiException.class).satisfies(t -> assertThat(((DrishtiException) t).errorCode()).isEqualTo(ErrorCode.EDIT_NOT_FOUND));
    }

    @Test
    void noWriteBackPathReadsAnActionRequest() {
        notFound(() -> edits.approve(ADMIN, id, "ok"));
        notFound(() -> edits.reject(ADMIN, id, "no"));
        notFound(() -> edits.withdraw(new Principal("ada", List.of("admin")), id));
        notFound(() -> edits.get(ADMIN, id));
        assertThat(edits.known(id)).isEmpty();
        assertThat(edits.list(ADMIN, null, null, null, false, 50)).noneMatch(m -> id.equals(m.get("id")));
        assertThat(edits.list(ADMIN, ChangeRequests.AWAITING, null, null, false, 50)).noneMatch(m -> id.equals(m.get("id")));
    }
}
