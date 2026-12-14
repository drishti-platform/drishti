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
package com.ash.drishtiplatform.framework.identity.items;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.framework.identity.IdentityConfiguration;
import com.ash.drishtiplatform.framework.identity.RoleNames;
import com.ash.drishtiplatform.framework.identity.content.FileContentStore;
import java.nio.file.Path;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.env.MapPropertySource;

/**
 * BI content in the content store (docs/architecture/DATA_ARCHITECTURE.md › The content store: user content every node reaches, section 9): two in-process nodes sharing one filesystem store root (what a
 * cluster on a shared mount does), compare-and-set on item saves, and the one-time import from the identity database.
 */
@Tag("kernel")
class ContentItemStoreTest {

    @TempDir
    Path dir;

    static final Instant T = Instant.parse("2026-10-21T09:00:00Z");

    private ContentItemStore node(String name) {
        return new ContentItemStore(new FileContentStore(dir.resolve("fstore")), name, 0);     // each node opens the same root on its own
    }

    static ItemStore.Item item(String id, String ws, String body, int published) {
        return new ItemStore.Item(id, ws, "report", "Desk P&L", "", "ann", List.of("rates"), body, published > 0 ? "published" : "draft", published, "none", "",
                List.of("bi-viewer"), List.of(), List.of(), "", null, T, T, "ann", published > 0 ? T : null, published > 0 ? "ann" : "");
    }

    /**
     * A person's first requests side by side (the board designer lists the workspaces and saves an item at once), on one node and on two: each
     * finds no personal workspace and creates it; exactly one creates it, the others take it, and every request then saves its item. (A plain
     * save after the absent read was a create-only write, and all but one answered 409 DRS-5057.)
     */
    @Test
    void manyRequestsCreatingOnePersonalWorkspaceAtOnceAllSucceedAndOneCreatesIt() throws Exception {
        ContentItemStore a = node("a");
        ContentItemStore b = node("b");
        int n = 16;
        java.util.concurrent.CyclicBarrier together = new java.util.concurrent.CyclicBarrier(n);
        java.util.concurrent.atomic.AtomicInteger created = new java.util.concurrent.atomic.AtomicInteger();
        List<Throwable> failed = new java.util.concurrent.CopyOnWriteArrayList<>();
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(n)) {
            for (int i = 0; i < n; i++) {
                ContentItemStore s = i % 2 == 0 ? a : b;
                String itemId = "bi-" + i;
                pool.submit(() -> {
                    try {
                        together.await();
                        ItemStore.Workspace w = s.workspace("u-ann-1234").orElseGet(() -> {
                            ItemStore.Created<ItemStore.Workspace> c = s.createWorkspace(new ItemStore.Workspace("u-ann-1234", "My workspace", "", true, "ann", false, T, "ann"));
                            if (c.created()) {
                                created.incrementAndGet();
                            }
                            return c.value();
                        });
                        assertThat(w.owner()).isEqualTo("ann");
                        s.saveItem(item(itemId, w.id(), "v: 1", 0));
                        s.saveWorkspace(w);                    // a later save on the same request compares against what is there
                    } catch (Throwable t) {
                        failed.add(t);
                    }
                    return null;
                });
            }
        }
        assertThat(failed).isEmpty();
        assertThat(created.get()).isEqualTo(1);
        assertThat(a.itemsIn("u-ann-1234")).hasSize(n);
        assertThat(b.createWorkspace(new ItemStore.Workspace("u-ann-1234", "Other", "", true, "ann", false, T, "ann")))
                .extracting(ItemStore.Created::created).isEqualTo(false);
        assertThat(a.workspace("u-ann-1234")).get().extracting(ItemStore.Workspace::name).isEqualTo("My workspace");
    }

    @Test
    void aWorkspaceAndAnItemMadeOnOneNodeAreSeenEditedAndPublishedOnTheOther() {
        ContentItemStore a = node("a");
        ContentItemStore b = node("b");
        a.saveWorkspace(new ItemStore.Workspace("ws-rates", "Rates", "desk", false, "ann", true, T, "ann"));
        a.setMember(new ItemStore.Member("ws-rates", "ann", "admin", T, "ann"));
        a.setMember(new ItemStore.Member("ws-rates", "bob", "viewer", T, "ann"));
        a.saveItem(item("bi-1", "ws-rates", "v: 1", 0));
        a.addRevision("bi-1", "v: 1", "first", "ann", T, "save", 0, 50);

        assertThat(b.workspace("ws-rates")).get().extracting(ItemStore.Workspace::reviewRequired).isEqualTo(true);
        assertThat(b.members("ws-rates")).extracting(ItemStore.Member::username).containsExactly("ann", "bob");
        assertThat(b.membershipsOf("bob")).extracting(ItemStore.Member::role).containsExactly("viewer");
        assertThat(b.itemsIn("ws-rates")).extracting(ItemStore.Item::id).containsExactly("bi-1");

        ItemStore.Item seen = b.item("bi-1").orElseThrow();                       // edited on b
        assertThat(seen.audienceRoles()).containsExactly("bi-viewer");
        b.saveItem(item("bi-1", "ws-rates", "v: 2", 0));
        b.addRevision("bi-1", "v: 2", "edit", "bob", T, "save", 0, 50);
        b.addVersion(new ItemStore.Version("bi-1", 1, "v: 2", "first publish", "ann", T), 50);   // published on b
        b.item("bi-1");
        b.saveItem(item("bi-1", "ws-rates", "v: 2", 1));
        b.addEvent("bi-1", "approve", "ann", "ok", 2, T);
        b.markRevisionPublished("bi-1", 2, 1);

        assertThat(a.item("bi-1").orElseThrow().publishedVersion()).isEqualTo(1);
        assertThat(a.published()).extracting(ItemStore.Item::id).containsExactly("bi-1");
        assertThat(a.version("bi-1", 1)).get().extracting(ItemStore.Version::body).isEqualTo("v: 2");
        assertThat(a.revisions("bi-1")).extracting(ItemStore.Revision::seq).containsExactly(2, 1);
        assertThat(a.revision("bi-1", 2).orElseThrow().publishedVersion()).isEqualTo(1);
        assertThat(a.events("bi-1")).extracting(ItemStore.Event::action).containsExactly("approve");

        a.favourite("bob", "bi-1", true);
        b.opened("bob", "bi-1", T);
        a.opened("bob", "bi-1", T);
        assertThat(b.marks("bob").get("bi-1")).isEqualTo(new ItemStore.Mark(true, T, 2));
        assertThat(a.views(7, T)).containsEntry("bi-1", 2);                       // one segment per node, summed
        a.setSetting("expected-values", "on");
        assertThat(b.setting("expected-values")).contains("on");

        b.removeMember("ws-rates", "bob");
        assertThat(a.membershipsOf("bob")).isEmpty();
        a.deleteWorkspace("ws-rates");
        assertThat(b.item("bi-1")).isEmpty();
        assertThat(b.revisions("bi-1")).isEmpty();
        assertThat(b.workspaces()).isEmpty();
    }

    @Test
    void twoNodesSavingTheSameItemGiveOneConflict() {
        ContentItemStore a = node("a");
        ContentItemStore b = node("b");
        a.saveItem(item("bi-2", "ws", "v: 1", 0));
        a.item("bi-2");
        b.item("bi-2");
        a.saveItem(item("bi-2", "ws", "from a", 0));
        assertThatThrownBy(() -> b.saveItem(item("bi-2", "ws", "from b", 0)))
                .isInstanceOfSatisfying(DrishtiException.class, e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.CONTENT_CONFLICT));
        assertThat(b.item("bi-2").orElseThrow().body()).isEqualTo("from a");
        b.saveItem(item("bi-2", "ws", "from b, after a reload", 0));             // reloaded: saves
        assertThat(a.item("bi-2").orElseThrow().body()).isEqualTo("from b, after a reload");
    }

    @Test
    void twoNodesCreatingTheSameItemGiveOneConflictAndRevisionsNeverShareANumber() throws Exception {
        ContentItemStore a = node("a");
        ContentItemStore b = node("b");
        a.item("bi-3");
        b.item("bi-3");
        a.saveItem(item("bi-3", "ws", "a", 0));
        assertThatThrownBy(() -> b.saveItem(item("bi-3", "ws", "b", 0))).isInstanceOf(DrishtiException.class);
        Thread[] t = new Thread[8];
        for (int i = 0; i < t.length; i++) {
            ContentItemStore s = i % 2 == 0 ? a : b;
            int n = i;
            t[i] = Thread.ofVirtual().start(() -> s.addRevision("bi-3", "r" + n, "", "ann", T, "save", 0, 50));
        }
        for (Thread x : t) {
            x.join();
        }
        assertThat(a.revisions("bi-3")).extracting(ItemStore.Revision::seq).containsExactlyInAnyOrder(1, 2, 3, 4, 5, 6, 7, 8);
    }

    private AnnotationConfigApplicationContext open(String kind) {
        AnnotationConfigApplicationContext c = new AnnotationConfigApplicationContext();
        Map<String, Object> p = new HashMap<>();
        p.put("drishti.identity.database-url", "jdbc:sqlite:" + dir.resolve("drishti.db"));
        p.put("drishti.identity.users-file", dir.resolve("users.json").toString());
        p.put("drishti.identity.audit-file", dir.resolve("audit.jsonl").toString());
        p.put("drishti.identity.preferences-dir", dir.resolve("preferences").toString());
        p.put("drishti.identity.iterations", "1000");
        p.put("drishti.data.dir", dir.resolve("data").toString());
        p.put("drishti.store.root", dir.resolve("fstore").toString());
        p.put("drishti.builder.designs.dir", dir.resolve("designs").toString());
        p.put("drishti.items.store", kind);
        p.put("drishti.items.store-list-ttl", "0s");
        c.getEnvironment().getPropertySources().addFirst(new MapPropertySource("test", p));
        c.registerBean(RoleNames.class, () -> RoleNames.of(Set.of("admin", "trader")));
        c.register(IdentityConfiguration.class);
        c.refresh();
        return c;
    }
}
