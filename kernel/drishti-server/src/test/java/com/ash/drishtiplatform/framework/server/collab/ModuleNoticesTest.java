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
package com.ash.drishtiplatform.framework.server.collab;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.api.kernel.preview.NoticeContract;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.identity.PreferenceStore;
import com.ash.drishtiplatform.framework.identity.collab.FileInboxStore;
import com.ash.drishtiplatform.framework.identity.collab.Notice;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Notices modules raise (KV-D1 D1-12, KG-2 fixes 13 and 14): a module raises only its own declared kinds, with declared fields only, to a person
 * who holds the kind's roles; the reader reads them again with their rights as they are now; a flood is capped per module per person per hour;
 * module notices are kept apart from shares; a person turns a kind off.
 */
@Tag("kernel")
class ModuleNoticesTest {

    static final Principal DAN = new Principal("dan", List.of("data-admin"));
    static final Principal VIC = new Principal("vic", List.of("viewer"));
    static final NoticeContract FAILED = new NoticeContract("loads.failed", "A load failed", Map.of("load", "text", "rows", "integer"), List.of("data-admin"));

    FileInboxStore store;
    InboxService inbox;
    ModuleNotices notices;
    final Map<String, Principal> people = new HashMap<>(Map.of("dan", DAN, "vic", VIC));
    final Map<String, JsonNode> prefs = new HashMap<>();

    @BeforeEach
    void open() throws Exception {
        store = new FileInboxStore(com.ash.drishtiplatform.framework.server.TestRun.temp("module-notices"), 1000);
        inbox = new InboxService(store, null, null, null, 3, () -> null);
        PreferenceStore ps = new PreferenceStore() {
            @Override public List<String> keys(String user, String ns) { return new ArrayList<>(); }

            @Override public Optional<JsonNode> get(String user, String ns, String key) { return Optional.ofNullable(prefs.get(user + ns + key)); }

            @Override public void put(String user, String ns, String key, JsonNode v) { prefs.put(user + ns + key, v); }

            @Override public boolean delete(String user, String ns, String key) { return prefs.remove(user + ns + key) != null; }

            @Override public List<String> users() { return List.of(); }

            @Override public void forget(String user) {}
        };
        notices = new ModuleNotices(() -> List.of(new ModuleNotices.Kind("loads", FAILED)), inbox, store, people::get, ps,
                Clock.fixed(Instant.parse("2026-12-30T10:00:00Z"), ZoneOffset.UTC), 4);
    }

    @Test
    void aModuleRaisesItsOwnKindWithDeclaredFieldsToWhomMayReadIt() {
        Notice n = notices.raise("loads", "loads.failed", "dan", Map.of("load", "trades-2026-12-30", "rows", 12)).orElseThrow();
        assertThat(n.type()).isEqualTo(Notice.MODULE);
        assertThat(n.noticeKind()).isEqualTo("loads.failed");
        List<Map<String, Object>> rows = notices.rows(DAN, false, 10, 0);
        assertThat(rows).singleElement().satisfies(r -> {
            assertThat(r).containsEntry("kind", "loads.failed").containsEntry("title", "A load failed").containsEntry("read", false);
            assertThat(String.valueOf(r.get("fields"))).contains("rows=12");
        });
        assertThatThrownBy(() -> notices.raise("risk", "loads.failed", "dan", Map.of())).as("another module's kind")
                .satisfies(t -> assertThat(((ModuleNotices.Refused) t).code()).isEqualTo("ACT-403"));
        assertThatThrownBy(() -> notices.raise("loads", "loads.failed", "dan", Map.of("price", "101.5"))).as("an undeclared field")
                .satisfies(t -> assertThat(((ModuleNotices.Refused) t).code()).isEqualTo("ACT-422"));
        assertThatThrownBy(() -> notices.raise("loads", "loads.failed", "vic", Map.of("load", "x"))).as("a person without the kind's roles")
                .satisfies(t -> assertThat(((ModuleNotices.Refused) t).code()).isEqualTo("ACT-422"));
        assertThatThrownBy(() -> notices.raise("loads", "loads.unknown", "dan", Map.of()))
                .satisfies(t -> assertThat(((ModuleNotices.Refused) t).code()).isEqualTo("ACT-404"));
    }

    @Test
    void theReaderIsAskedAgainAtReadAndMarksOnlyTheirOwn() {
        notices.raise("loads", "loads.failed", "dan", Map.of("load", "a"));
        people.put("dan", new Principal("dan", List.of("viewer")));
        assertThat(notices.rows(new Principal("dan", List.of("viewer")), false, 10, 0)).as("lost the role since").isEmpty();
        long seq = notices.rows(DAN, false, 10, 0).get(0).get("id") instanceof Long l ? l : -1;
        assertThat(notices.markRead(VIC, List.of(seq), null)).as("another person's notice is never reached").isZero();
        assertThat(notices.markRead(DAN, List.of(seq), null)).isEqualTo(1);
        assertThat(notices.rows(DAN, true, 10, 0)).isEmpty();
    }

    @Test
    void aFloodIsCappedPerModulePerPersonPerHour() {
        for (int i = 0; i < 4; i++) {
            notices.raise("loads", "loads.failed", "dan", Map.of("load", "l" + i));
        }
        assertThatThrownBy(() -> notices.raise("loads", "loads.failed", "dan", Map.of("load", "l5")))
                .satisfies(t -> assertThat(((ModuleNotices.Refused) t).code()).isEqualTo("ACT-429"));
    }

    @Test
    void moduleNoticesAreKeptApartFromShares() {
        for (int i = 0; i < 5; i++) {
            store.add(new Notice(0, "dan", Instant.EPOCH, Notice.SHARE, "trade", "T-" + i, null, "sh_" + i, null, null, "ann", null));
        }
        store.add(new Notice(0, "dan", Instant.EPOCH, Notice.MODULE, "loads", "loads.failed", null, null, null, null, "loads", null, "loads.failed", "{}"));
        store.prune("dan", 2, false);
        assertThat(store.list("dan", Notice.SHARE, false, 10, 0)).hasSize(2);
        assertThat(store.list("dan", Notice.MODULE, false, 10, 0)).as("the shares' cap never pushes a module notice out").hasSize(1);
        store.prune("dan", 1, true);
        assertThat(store.list("dan", null, false, 10, 0)).hasSize(3);
    }

    @Test
    void aPersonTurnsAKindOff() {
        assertThat(notices.subscribe(DAN, "loads.failed", false)).containsExactly("loads.failed");
        assertThat(notices.raise("loads", "loads.failed", "dan", Map.of("load", "x"))).isEmpty();
        assertThat(notices.subscribe(DAN, "loads.failed", true)).isEmpty();
        assertThat(notices.raise("loads", "loads.failed", "dan", Map.of("load", "x"))).isPresent();
        assertThatThrownBy(() -> notices.subscribe(VIC, "loads.failed", false))
                .satisfies(t -> assertThat(((ModuleNotices.Refused) t).code()).isEqualTo("ACT-404"));
    }
}
