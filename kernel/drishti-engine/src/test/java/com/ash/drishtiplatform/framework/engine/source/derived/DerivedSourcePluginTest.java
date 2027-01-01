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
package com.ash.drishtiplatform.framework.engine.source.derived;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.DataNode;
import com.ash.drishtiplatform.api.EntityDocument;
import com.ash.drishtiplatform.api.EntityReader;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.PluginNotConfigured;
import com.ash.drishtiplatform.api.Provenance;
import com.ash.drishtiplatform.api.SourceContext;
import java.io.InputStream;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("kernel")
class DerivedSourcePluginTest {

    /** Three trades in two books (one without a book), read as of whatever date is asked. */
    static class Trades implements EntityReader {
        final AtomicInteger reads = new AtomicInteger();
        final List<AsOf> asked = new ArrayList<>();

        @Override
        public List<EntityRef> list(String kind, AsOf asOf, int limit) {
            return kind.equals("trade") ? List.of(EntityRef.of("trade", "T-1"), EntityRef.of("trade", "T-2"), EntityRef.of("trade", "T-3"),
                    EntityRef.of("trade", "T-4")) : List.of();
        }

        @Override
        public Map<EntityRef, EntityDocument> read(Collection<EntityRef> refs, AsOf asOf) {
            reads.incrementAndGet();
            asked.add(asOf);
            double bump = asOf.live() ? 0 : -10;
            Map<EntityRef, EntityDocument> out = new LinkedHashMap<>();
            put(out, "T-1", Map.of("book", "RATES-1", "mtm", 100 + bump, "currency", "USD", "status", "Live"), asOf);
            put(out, "T-2", Map.of("book", "RATES-1", "mtm", -40, "currency", "EUR", "status", "Live"), asOf);
            put(out, "T-3", Map.of("book", "FX-1", "mtm", 7, "currency", "USD", "status", "Matured"), asOf);
            put(out, "T-4", Map.of("mtm", 1, "status", "Live"), asOf);
            return out;
        }

        private static void put(Map<EntityRef, EntityDocument> out, String id, Map<String, Object> doc, AsOf asOf) {
            EntityRef ref = EntityRef.of("trade", id);
            out.put(ref, new EntityDocument(ref, DataNode.of(doc), new Provenance("lake", 1, Instant.now(), false, asOf.live() ? null : asOf.businessDate())));
        }
    }

    record Ctx(Map<String, String> settings, EntityReader reader) implements SourceContext {
        @Override
        public DataNode parseJson(InputStream in) {
            throw new UnsupportedOperationException();
        }

        @Override
        public ScheduledExecutorService scheduler() {
            return null;
        }
    }

    static Map<String, String> settings() {
        Map<String, String> s = new LinkedHashMap<>();
        s.put("book-pnl.from", "trade");
        s.put("book-pnl.group-by", "$.book");
        s.put("book-pnl.id-field", "book");
        s.put("book-pnl.members", "tradeIds");
        s.put("book-pnl.fields.tradeCount", "count");
        s.put("book-pnl.fields.mtm", "sum $.mtm");
        s.put("book-pnl.fields.avgMtm", "avg $.mtm");
        s.put("book-pnl.fields.worst", "min $.mtm");
        s.put("book-pnl.fields.best", "max $.mtm");
        s.put("book-pnl.fields.currencies", "distinct $.currency");
        s.put("book-pnl.rows.trade", "$.ccy");
        s.put("book-pnl.rows.mtm", "$.mtm");
        s.put("book-pnl.rows.ccy", "$.currency");
        s.put("live-books.from", "trade");
        s.put("live-books.group-by", "$.book");
        s.put("live-books.where", "$.status == 'Live'");
        s.put("live-books.fields.n", "count");
        return s;
    }

    /** The pages' folders of the plugins the tests start without a store-dir (pages on disk are the default): one each, never shared. */
    @org.junit.jupiter.api.io.TempDir
    static java.nio.file.Path folders;
    private static final AtomicInteger FOLDER = new AtomicInteger();

    private static DerivedSourcePlugin started(Map<String, String> s, EntityReader r) {
        Map<String, String> own = new LinkedHashMap<>(s);
        own.putIfAbsent("store-dir", folders.resolve("pages-" + FOLDER.incrementAndGet()).toString());
        DerivedSourcePlugin p = new DerivedSourcePlugin();
        p.start(new Ctx(own, r));
        return p;
    }

    @Test
    void groupsMembersAndAggregatesEachGroup() throws Exception {
        Trades trades = new Trades();
        DerivedSourcePlugin p = started(settings(), trades);
        assertThat(p.manifest().kinds()).containsExactlyInAnyOrder("book-pnl", "live-books");
        DataNode book = p.fetch(EntityRef.of("book-pnl", "RATES-1")).orElseThrow().data();
        assertThat(book.get("book").asText()).isEqualTo("RATES-1");
        assertThat(book.get("tradeCount").asDouble()).isEqualTo(2);
        assertThat(book.get("mtm").asDouble()).isEqualTo(60);
        assertThat(book.get("avgMtm").asDouble()).isEqualTo(30);
        assertThat(book.get("worst").asDouble()).isEqualTo(-40);
        assertThat(book.get("best").asDouble()).isEqualTo(100);
        assertThat(book.get("currencies").unwrap()).isEqualTo(List.of("EUR", "USD"));
        assertThat(book.get("tradeIds").unwrap()).isEqualTo(List.of("T-1", "T-2"));
        assertThat(book.get("derivedFrom").asText()).isEqualTo("trade");
        assertThat(book.get("id").asText()).isEqualTo("RATES-1");
        assertThat(book.get("rows").size()).isEqualTo(2);
        assertThat(book.get("rows").get(1).get("ccy").asText()).isEqualTo("EUR");          // in member id order: T-1, T-2
        assertThat(book.get("rows").get(1).get("trade").isNull()).isTrue();               // a missing value is null, not an error
        assertThat(p.fetch(EntityRef.of("book-pnl", "NOPE"))).isEmpty();                       // a trade without a book is in no group
        assertThat(p.fetch(EntityRef.of("live-books", "FX-1"))).isEmpty();                      // where: only live trades
        assertThat(p.fetch(EntityRef.of("live-books", "RATES-1")).orElseThrow().data().get("members").unwrap()).isEqualTo(List.of("T-1", "T-2"));
        assertThat(p.search("book-pnl", "rat", 10)).extracting(h -> h.ref().id()).containsExactly("RATES-1");
        assertThat(p.search("book-pnl", "", 10)).hasSize(2);
        assertThat(trades.reads.get()).isEqualTo(1);              // one read of the trades for both derived kinds, then cached
    }

    @Test
    void aPickedDateIsComputedFromThatDaysMembers() throws Exception {
        Trades trades = new Trades();
        DerivedSourcePlugin p = started(settings(), trades);
        LocalDate day = LocalDate.of(2026, 9, 28);
        EntityDocument then = p.fetch(EntityRef.of("book-pnl", "RATES-1"), AsOf.of(day)).orElseThrow();
        assertThat(then.data().get("mtm").asDouble()).isEqualTo(50);
        assertThat(then.provenance().businessDate()).isEqualTo(day);
        assertThat(p.fetch(EntityRef.of("book-pnl", "RATES-1")).orElseThrow().data().get("mtm").asDouble()).isEqualTo(60);
        assertThat(trades.asked).extracting(AsOf::live).containsExactly(false, true);
    }

    @Test
    void mistakesInTheDeclarationFailTheStart() {
        Trades r = new Trades();
        assertThatThrownBy(() -> started(Map.of(), r)).isInstanceOf(PluginNotConfigured.class);
        assertThatThrownBy(() -> started(Map.of("x.from", "trade"), r)).hasMessageContaining("group-by is required");
        assertThatThrownBy(() -> started(Map.of("x.from", "x", "x.group-by", "$.a"), r)).hasMessageContaining("cannot be built from itself");
        assertThatThrownBy(() -> started(Map.of("x.from", "trade", "x.group-by", "$.a", "x.fields.y", "mode $.m"), r))
                .hasMessageContaining("must start with count, sum, avg, median");
        assertThatThrownBy(() -> started(Map.of("x.from", "trade", "x.group-by", "$.a", "x.fields.y", "sum"), r))
                .hasMessageContaining("needs an expression");
        assertThatThrownBy(() -> started(Map.of("x.from", "trade", "x.group-by", "$.a +"), r)).hasMessageContaining("is not an expression");
    }

    /**
     * The trades of {@link Trades}, read in one pass ({@link EntityReader#documents}) with a data version the test moves (a
     * load); reading entity by entity is counted, and must not happen.
     */
    static class Stream extends Trades {
        final AtomicInteger passes = new AtomicInteger();
        final AtomicInteger versionAsks = new AtomicInteger();
        volatile String version = "v1";
        volatile double extra = 0;

        @Override
        public boolean documents(String kind, AsOf asOf, java.util.function.Consumer<EntityDocument> sink) {
            passes.incrementAndGet();
            Map<EntityRef, EntityDocument> all = new LinkedHashMap<>();
            Map<String, Object> t1 = new LinkedHashMap<>(Map.of("book", "RATES-1", "mtm", 100 + extra, "currency", "USD", "status", "Live"));
            all.put(EntityRef.of("trade", "T-1"), new EntityDocument(EntityRef.of("trade", "T-1"), DataNode.of(t1), new Provenance("lake", 1, Instant.now(), false, null)));
            all.put(EntityRef.of("trade", "T-2"), new EntityDocument(EntityRef.of("trade", "T-2"),
                    DataNode.of(Map.of("book", "RATES-1", "mtm", -40, "currency", "EUR", "status", "Live")), new Provenance("lake", 1, Instant.now(), false, null)));
            all.values().forEach(sink);
            return true;
        }

        @Override
        public java.util.Optional<String> dataVersion(String kind, AsOf asOf) {
            versionAsks.incrementAndGet();
            return java.util.Optional.of(version);
        }
    }

    @Test
    void aSourceThatReadsAWholeDayIsReadInOnePassNotEntityByEntity() throws Exception {
        Stream trades = new Stream();
        DerivedSourcePlugin p = started(settings(), trades);
        DataNode book = p.fetch(EntityRef.of("book-pnl", "RATES-1")).orElseThrow().data();
        assertThat(book.get("mtm").asDouble()).isEqualTo(60);
        assertThat(book.get("tradeIds").unwrap()).isEqualTo(List.of("T-1", "T-2"));
        assertThat(trades.passes.get()).isEqualTo(1);             // one pass for both derived kinds
        assertThat(trades.reads.get()).isZero();                  // no read entity by entity
    }

    @Test
    void aCutBuildSaysSoInItsHealthAndKindsWithTheSameColumnsShareOneCopy() throws Exception {
        Stream trades = new Stream();
        Map<String, String> s = new LinkedHashMap<>();
        for (String k : List.of("by-book", "by-ccy")) {                // the same fields and row columns, grouped differently
            s.put(k + ".from", "trade");
            s.put(k + ".group-by", k.equals("by-book") ? "$.book" : "$.currency");
            s.put(k + ".fields.mtm", "sum $.mtm");
            s.put(k + ".rows.mtm", "$.mtm");
        }
        s.put("max-stream", "1");
        s.put("store", "heap");                                     // max-stream cuts the pages kept in the heap; pages on disk are never cut
        DerivedSourcePlugin p = started(s, trades);
        assertThat(p.fetch(EntityRef.of("by-book", "RATES-1")).orElseThrow().data().get("mtm").asDouble()).isEqualTo(100);   // T-1 only
        assertThat(p.health().state()).isEqualTo(com.ash.drishtiplatform.api.engine.Health.State.DEGRADED);
        assertThat(p.health().reasons()).singleElement().asString().startsWith("partial:").contains("first 1 of 2 trade documents").contains("max-stream");
        s.put("max-stream", "10");
        DerivedSourcePlugin whole = started(s, trades);
        assertThat(whole.fetch(EntityRef.of("by-ccy", "USD")).orElseThrow().data().get("mtm").asDouble()).isEqualTo(100);
        assertThat(whole.fetch(EntityRef.of("by-ccy", "EUR")).orElseThrow().data().get("mtm").asDouble()).isEqualTo(-40);
        assertThat(whole.health().state()).isEqualTo(com.ash.drishtiplatform.api.engine.Health.State.UP);
    }

    @Test
    void searchOnDiskReadsTheGroupsTotalsAndBuildsNoPage(@org.junit.jupiter.api.io.TempDir java.nio.file.Path tmp) {
        Map<String, String> s = settings();
        s.put("book-pnl.search-fields", "book,mtm");
        s.put("store", "disk");
        s.put("store-dir", tmp.resolve("pages").toString());
        DerivedSourcePlugin onDisk = started(s, new Stream());
        Map<String, String> h = new LinkedHashMap<>(s);
        h.put("store", "heap");
        DerivedSourcePlugin inHeap = started(h, new Stream());
        for (String text : List.of("", "*", "rat", "fx", "60", "nothing")) {
            assertThat(onDisk.search("book-pnl", text, 10)).as("'" + text + "'").isEqualTo(inHeap.search("book-pnl", text, 10));
        }
        assertThat(onDisk.search("book-pnl", "60", 10)).hasSize(1);                          // found by a total (mtm), not by an id
        DerivedSourcePlugin.DiskPages pages = (DerivedSourcePlugin.DiskPages) onDisk.pagesOf();
        assertThat(pages.built()).as("pages built from the store by searching").isZero();
        onDisk.fetch(EntityRef.of("book-pnl", "RATES-1"), AsOf.LATEST);
        assertThat(pages.built()).isEqualTo(1);                                              // a fetch builds the one page
    }

    @Test
    void pagesKeptOnDiskAreTheSamePagesAndTheirFolderGoesWhenTheyAreRetired(@org.junit.jupiter.api.io.TempDir java.nio.file.Path tmp) throws Exception {
        java.nio.file.Path root = tmp.resolve("derived").resolve("pages");
        java.nio.file.Files.createDirectories(root.resolve("left-over-from-a-crash"));
        java.nio.file.Files.setLastModifiedTime(root.resolve("left-over-from-a-crash"),          // older than any build still being opened
                java.nio.file.attribute.FileTime.from(Instant.now().minus(java.time.Duration.ofHours(1))));
        Map<String, String> s = settings();
        s.put("store", "disk");
        s.put("store-dir", root.toString());
        s.put("retire-after", "0s");
        Stream disk = new Stream();
        DerivedSourcePlugin onDisk = started(s, disk);
        assertThat(root.resolve("left-over-from-a-crash")).doesNotExist();                  // the folder is the pages' own: emptied at start
        Map<String, String> heapSettings = settings();
        heapSettings.put("store", "heap");
        DerivedSourcePlugin inHeap = started(heapSettings, new Stream());
        for (String kind : List.of("book-pnl", "live-books")) {
            assertThat(onDisk.search(kind, "", 10)).isEqualTo(inHeap.search(kind, "", 10));
            for (var hit : inHeap.search(kind, "", 10)) {
                assertThat(onDisk.fetch(hit.ref()).orElseThrow().data().unwrap()).as(kind + " " + hit.ref().id())
                        .isEqualTo(inHeap.fetch(hit.ref()).orElseThrow().data().unwrap());
            }
        }
        assertThat(onDisk.fetch(EntityRef.of("book-pnl", "NOPE"))).isEmpty();
        java.nio.file.Path first;
        try (var dirs = java.nio.file.Files.list(root)) {
            List<java.nio.file.Path> all = dirs.toList();
            assertThat(all).hasSize(1);                                                     // one build, one folder, under store-dir only
            first = all.get(0);
        }
        onDisk.purgeCaches();                                                               // retired (its folder goes) and built again at once
        for (int i = 0; i < 300 && java.nio.file.Files.exists(first); i++) {
            Thread.sleep(10);
        }
        assertThat(first).doesNotExist();
        assertThat(onDisk.fetch(EntityRef.of("book-pnl", "RATES-1")).orElseThrow().data().get("mtm").asDouble()).isEqualTo(60);   // built again
        try (var dirs = java.nio.file.Files.list(root)) {
            assertThat(dirs.toList()).hasSize(1).doesNotContain(first);                     // the new build's folder only
        }
    }

    /** Trades read slowly (a full pass over a large book), counting how many passes run at once. */
    static final class SlowTrades extends Trades {
        final AtomicInteger running = new AtomicInteger();
        final AtomicInteger peak = new AtomicInteger();

        @Override
        public Map<EntityRef, EntityDocument> read(Collection<EntityRef> refs, AsOf asOf) {
            peak.accumulateAndGet(running.incrementAndGet(), Math::max);
            try {
                Thread.sleep(150);
                return super.read(refs, asOf);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            } finally {
                running.decrementAndGet();
            }
        }
    }

    @Test
    void aBurstOfPurgesNeverRunsTwoFullReadsAtOnce() throws Exception {
        // QA3A-01: sixty data-load signals each purged the pages while readers kept reading; each purge dropped the running build and the
        // next reader started another full read beside it
        SlowTrades slow = new SlowTrades();
        DerivedSourcePlugin p = started(settings(), slow);
        java.util.concurrent.atomic.AtomicBoolean stop = new java.util.concurrent.atomic.AtomicBoolean();
        List<Thread> readers = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            readers.add(Thread.ofVirtual().start(() -> {
                while (!stop.get()) {
                    p.fetch(EntityRef.of("book-pnl", "RATES-1"), AsOf.LATEST);
                }
            }));
        }
        Thread.sleep(50);
        for (int i = 0; i < 60; i++) {
            p.purgeCaches();
            Thread.sleep(10);
        }
        Thread.sleep(400);
        stop.set(true);
        for (Thread t : readers) {
            t.join(5_000);
        }
        assertThat(slow.peak.get()).as("full reads at once").isEqualTo(1);
        assertThat(p.builds()).as("builds for 60 purges in 0.6 s, each read taking 0.15 s").isLessThanOrEqualTo(8);
        assertThat(p.fetch(EntityRef.of("book-pnl", "RATES-1")).orElseThrow().data().get("mtm").asDouble()).isEqualTo(60);
    }

    @Test
    void sixtyPurgesInARowRebuildThePagesOnDiskOnce(@org.junit.jupiter.api.io.TempDir java.nio.file.Path root) throws Exception {
        Map<String, String> s = settings();
        s.put("store", "disk");
        s.put("store-dir", root.toString());
        s.put("retire-after", "0s");
        s.put("rebuild-delay", "300ms");
        SlowTrades slow = new SlowTrades();
        DerivedSourcePlugin p = started(s, slow);
        p.fetch(EntityRef.of("book-pnl", "RATES-1"));
        long before = p.builds();
        for (int i = 0; i < 60; i++) {
            p.purgeCaches();                                    // sixty signals in quick succession
        }
        long deadline = System.currentTimeMillis() + 5_000;
        while (p.builds() == before && System.currentTimeMillis() < deadline) {
            Thread.sleep(20);
        }
        Thread.sleep(800);
        assertThat(p.builds() - before).as("rebuilds after sixty purges").isBetween(1L, 2L);
        assertThat(slow.peak.get()).isEqualTo(1);
        assertThat(p.fetch(EntityRef.of("book-pnl", "RATES-1")).orElseThrow().data().get("mtm").asDouble()).isEqualTo(60);
    }

    @Test
    void todayInAFieldIsTheComputationsDateInTheHeapAndOnDisk(@org.junit.jupiter.api.io.TempDir java.nio.file.Path tmp) throws Exception {
        for (String store : List.of("heap", "disk")) {
            Map<String, String> s = settings();
            s.put("book-pnl.fields.asOf", "first today()");
            s.put("book-pnl.fields.live", "sum $.mtm > 0 && days(today(), today()) == 0 ? 1 : 0");
            s.put("store", store);
            s.put("store-dir", tmp.resolve(store).toString());
            DerivedSourcePlugin p = started(s, new Stream());
            DataNode book = p.fetch(EntityRef.of("book-pnl", "RATES-1")).orElseThrow().data();
            assertThat(book.get("asOf").asText()).as(store).isEqualTo(LocalDate.now(java.time.ZoneId.of("America/New_York")).toString());
            assertThat(book.get("live").asDouble()).as(store).isEqualTo(1);                 // T-1 (mtm 100) counts, T-2 (-40) not
            DataNode then = p.fetch(EntityRef.of("book-pnl", "RATES-1"), AsOf.of(LocalDate.of(2026, 9, 28))).orElseThrow().data();
            assertThat(then.get("asOf").asText()).as(store).isEqualTo("2026-09-28");      // a picked date: today() is that date
        }
    }

    @Test
    void pagesOnDiskAreServedAgainAfterARestartWithoutReadingTheSource(@org.junit.jupiter.api.io.TempDir java.nio.file.Path tmp) throws Exception {
        Map<String, String> s = settings();
        s.put("store", "disk");
        s.put("store-dir", tmp.resolve("pages").toString());
        Stream first = new Stream();
        DerivedSourcePlugin running = started(s, first);
        DataNode before = running.fetch(EntityRef.of("book-pnl", "RATES-1")).orElseThrow().data();
        running.close();                                                               // the server stops: the folder stays
        Stream again = new Stream();                                                   // a restart: a new plugin, the same folder
        DerivedSourcePlugin restarted = started(s, again);
        assertThat(restarted.fetch(EntityRef.of("book-pnl", "RATES-1")).orElseThrow().data().unwrap()).isEqualTo(before.unwrap());
        assertThat(again.passes.get()).isZero();                                      // served from disk: no pass over the source
        assertThat(restarted.search("book-pnl", "", 10)).hasSize(1);
    }

    @Test
    void pagesAPreviousRunLeftAreNeverServedForOtherData(@org.junit.jupiter.api.io.TempDir java.nio.file.Path tmp) throws Exception {
        Map<String, String> s = settings();
        s.put("store", "disk");
        s.put("store-dir", tmp.resolve("pages").toString());
        DerivedSourcePlugin running = started(s, new Stream());
        assertThat(running.fetch(EntityRef.of("book-pnl", "RATES-1")).orElseThrow().data().get("mtm").asDouble()).isEqualTo(60);
        running.close();
        Stream other = new Stream();                       // a restart on other data (another version), asked at once: the first answer is of it
        other.version = "v2";
        other.extra = 5;
        DerivedSourcePlugin restarted = started(s, other);
        assertThat(restarted.fetch(EntityRef.of("book-pnl", "RATES-1")).orElseThrow().data().get("mtm").asDouble()).isEqualTo(65);
        assertThat(other.passes.get()).isEqualTo(1);
    }

    @Test
    void aNewDataVersionRebuildsAndAnUnchangedOneNeverDoes() throws Exception {
        Stream trades = new Stream();
        Map<String, String> s = settings();
        s.put("version-check", "0s");                             // ask the version on every read
        s.put("refresh", "0s");                                   // the timer would rebuild at once: the version must win over it
        DerivedSourcePlugin p = started(s, trades);
        assertThat(p.fetch(EntityRef.of("book-pnl", "RATES-1")).orElseThrow().data().get("mtm").asDouble()).isEqualTo(60);
        for (int i = 0; i < 5; i++) {
            Thread.sleep(2);
            assertThat(p.fetch(EntityRef.of("book-pnl", "RATES-1")).orElseThrow().data().get("mtm").asDouble()).isEqualTo(60);
        }
        assertThat(trades.passes.get()).isEqualTo(1);             // the version did not move: nothing was read again
        assertThat(trades.versionAsks.get()).isGreaterThan(1);

        trades.extra = 5;                                         // a load: new data, a new version
        trades.version = "v2";
        Thread.sleep(2);
        p.fetch(EntityRef.of("book-pnl", "RATES-1"));            // answers the last computation and rebuilds behind
        for (int i = 0; i < 200 && trades.passes.get() < 2; i++) {
            Thread.sleep(10);
        }
        assertThat(trades.passes.get()).isEqualTo(2);
        for (int i = 0; i < 200; i++) {
            if (p.fetch(EntityRef.of("book-pnl", "RATES-1")).orElseThrow().data().get("mtm").asDouble() == 65) {
                break;
            }
            Thread.sleep(10);
        }
        assertThat(p.fetch(EntityRef.of("book-pnl", "RATES-1")).orElseThrow().data().get("mtm").asDouble()).isEqualTo(65);
    }

    /** {@link Stream}, whose passes wait at a gate once it is shut: counts the passes that entered and the most running at once. */
    static final class Gated extends Stream {
        volatile java.util.concurrent.CountDownLatch gate = new java.util.concurrent.CountDownLatch(0);
        final java.util.concurrent.Semaphore entered = new java.util.concurrent.Semaphore(0);
        final AtomicInteger running = new AtomicInteger();
        final AtomicInteger peak = new AtomicInteger();

        @Override
        public boolean documents(String kind, AsOf asOf, java.util.function.Consumer<EntityDocument> sink) {
            peak.accumulateAndGet(running.incrementAndGet(), Math::max);
            try {
                entered.release();
                gate.await();
                return super.documents(kind, asOf, sink);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            } finally {
                running.decrementAndGet();
            }
        }
    }

    /** The RATES-1 book, read as any reader would (a failure fails the caller). */
    private static DataNode book(DerivedSourcePlugin p) {
        try {
            return p.fetch(EntityRef.of("book-pnl", "RATES-1")).orElseThrow().data();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static List<java.nio.file.Path> folders(java.nio.file.Path root) throws java.io.IOException {
        try (var dirs = java.nio.file.Files.list(root)) {
            return dirs.sorted().toList();
        }
    }

    @Test
    void twoInstancesOnOneFolderBuildAtOnceAndAThirdStartingMeanwhileDeletesNeither(@org.junit.jupiter.api.io.TempDir java.nio.file.Path tmp) throws Exception {
        // the cluster topology: node instances in one process on one data folder, one building while another starts
        java.nio.file.Path root = tmp.resolve("pages");
        Map<String, String> s = settings();
        s.put("store", "disk");
        s.put("store-dir", root.toString());
        Gated a = new Gated();
        Gated b = new Gated();
        java.util.concurrent.CountDownLatch gate = new java.util.concurrent.CountDownLatch(1);
        a.gate = gate;
        b.gate = gate;
        DerivedSourcePlugin first = started(s, a);
        DerivedSourcePlugin second = started(s, b);
        var firstAnswer = java.util.concurrent.CompletableFuture.supplyAsync(() -> book(first));
        var secondAnswer = java.util.concurrent.CompletableFuture.supplyAsync(() -> book(second));
        assertThat(a.entered.tryAcquire(30, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        assertThat(b.entered.tryAcquire(30, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        List<java.nio.file.Path> building = folders(root);
        assertThat(building).as("one folder per build").hasSize(2);
        started(s, new Stream());                                   // a third instance starts: its clean-up runs while both build
        assertThat(folders(root)).containsAll(building);
        gate.countDown();
        assertThat(firstAnswer.get(30, java.util.concurrent.TimeUnit.SECONDS).get("mtm").asDouble()).isEqualTo(60);
        assertThat(secondAnswer.get(30, java.util.concurrent.TimeUnit.SECONDS).get("mtm").asDouble()).isEqualTo(60);
        for (java.nio.file.Path d : building) {
            assertThat(d.resolve("pages.json")).as(d.getFileName().toString()).exists();
        }
    }

    @Test
    void aPurgeDuringARefreshGivesOneMoreBuildAfterItNeverBesideIt() throws Exception {
        Gated trades = new Gated();
        Map<String, String> s = settings();
        s.put("version-check", "0s");
        s.put("rebuild-delay", "0s");
        DerivedSourcePlugin p = started(s, trades);
        assertThat(p.fetch(EntityRef.of("book-pnl", "RATES-1")).orElseThrow().data().get("mtm").asDouble()).isEqualTo(60);
        trades.entered.drainPermits();
        long before = p.builds();
        java.util.concurrent.CountDownLatch gate = new java.util.concurrent.CountDownLatch(1);
        trades.gate = gate;
        trades.extra = 5;                                           // a load: the next read refreshes behind the last pages
        trades.version = "v2";
        Thread.sleep(2);
        assertThat(p.fetch(EntityRef.of("book-pnl", "RATES-1")).orElseThrow().data().get("mtm").asDouble()).isEqualTo(60);
        assertThat(trades.entered.tryAcquire(30, java.util.concurrent.TimeUnit.SECONDS)).as("the refresh reads").isTrue();
        p.purgeCaches();                                            // the last pages go; the rebuild after a purge starts too
        List<Thread> readers = new ArrayList<>();
        List<Double> answers = java.util.Collections.synchronizedList(new ArrayList<>());
        for (int i = 0; i < 8; i++) {
            readers.add(Thread.ofVirtual().start(() -> answers.add(book(p).get("mtm").asDouble())));
        }
        for (Thread t : readers) {                                  // every reader waits (for the refresh, or, without one build per key, in a second read)
            for (int i = 0; i < 3000 && t.isAlive() && t.getState() != Thread.State.WAITING; i++) {
                Thread.sleep(10);
            }
        }
        gate.countDown();
        for (Thread t : readers) {
            t.join(30_000);
        }
        assertThat(answers).hasSize(8).containsOnly(65.0);
        assertThat(trades.peak.get()).as("reads of one key at once").isEqualTo(1);
        assertThat(p.builds() - before).as("the refresh and one build after the purge").isEqualTo(2);
    }

    @Test
    void aStartWhosePreviousPagesCannotBeReadRemovesNoFolderAnotherInstanceHolds(@org.junit.jupiter.api.io.TempDir java.nio.file.Path tmp) throws Exception {
        java.nio.file.Path root = tmp.resolve("pages");
        Map<String, String> s = settings();
        s.put("store", "disk");
        s.put("store-dir", root.toString());
        DerivedSourcePlugin serving = started(s, new Stream());                  // an instance serving its pages from this folder
        assertThat(book(serving).get("mtm").asDouble()).isEqualTo(60);
        List<java.nio.file.Path> held = folders(root);
        assertThat(held).hasSize(1);
        // the newest pages a previous run left, whose totals cannot be read: the next start's restore fails on them
        java.nio.file.Path broken = root.resolve("live-broken");
        var store = com.ash.drishtiplatform.framework.diskcache.SortedStore.create(broken);
        store.put("t\u0001book-pnl\u0001RATES-1", "not totals".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        store.finish();
        store.closeKeepingFiles();
        java.nio.file.Files.copy(held.get(0).resolve("pages.json"), broken.resolve("pages.json"));
        java.nio.file.Files.setLastModifiedTime(broken.resolve("pages.json"), java.nio.file.attribute.FileTime.from(Instant.now().plusSeconds(60)));
        DerivedSourcePlugin starting = started(s, new Stream());
        assertThat(held.get(0)).as("the serving instance's folder").exists();
        assertThat(broken).as("the unreadable left-over").doesNotExist();
        assertThat(book(serving).get("mtm").asDouble()).isEqualTo(60);
        assertThat(book(starting).get("mtm").asDouble()).isEqualTo(60);
    }

    @Test
    void aStartRemovesOnlyTrueLeftOvers(@org.junit.jupiter.api.io.TempDir java.nio.file.Path tmp) throws Exception {
        java.nio.file.Path root = tmp.resolve("pages");
        java.nio.file.Path young = root.resolve("live-being-made");
        java.nio.file.Path old = root.resolve("live-from-a-crash");
        java.nio.file.Path otherPages = root.resolve("live-other-definitions");
        java.nio.file.Files.createDirectories(young);
        java.nio.file.Files.createDirectories(old);
        java.nio.file.Files.setLastModifiedTime(old, java.nio.file.attribute.FileTime.from(Instant.now().minus(java.time.Duration.ofHours(1))));
        java.nio.file.Files.createDirectories(otherPages);
        java.nio.file.Files.writeString(otherPages.resolve("pages.json"), "{\"key\":\"live\",\"rowKeys\":{\"other\":\"s0\"}}");
        Map<String, String> s = settings();
        s.put("store", "disk");
        s.put("store-dir", root.toString());
        started(s, new Stream());
        assertThat(young).as("made just now by another instance, not open yet").exists();
        assertThat(old).doesNotExist();
        assertThat(otherPages).as("pages no one serves").doesNotExist();
    }

    /** 2,500 trades served as columns only: reading a document would fail the test. */
    static final class Columns implements EntityReader {
        int documentReads;

        @Override
        public List<EntityRef> list(String kind, AsOf asOf, int limit) {
            documentReads++;
            return List.of();
        }

        @Override
        public Map<EntityRef, EntityDocument> read(Collection<EntityRef> refs, AsOf asOf) {
            documentReads++;
            return Map.of();
        }

        @Override
        public java.util.Optional<com.ash.drishtiplatform.api.ColumnSet> columns(String kind, Collection<String> paths, AsOf asOf) {
            int n = 2500;
            String[] ids = new String[n];
            String[] books = new String[n];
            double[] mtm = new double[n];
            String[] ccy = new String[n];
            for (int i = 0; i < n; i++) {
                ids[i] = String.format("MX-%08d", 30_000_000 + i);
                books[i] = i % 2 == 0 ? "RATES-1" : "FX-1";
                mtm[i] = i % 10 == 0 ? Double.NaN : 1;                // every tenth trade has no MTM
                ccy[i] = i % 3 == 0 ? "EUR" : "USD";
            }
            Map<String, double[]> nums = new LinkedHashMap<>();
            Map<String, String[]> texts = new LinkedHashMap<>();
            for (String p : paths) {
                switch (p) {
                    case "book" -> texts.put(p, books);
                    case "mtm" -> nums.put(p, mtm);
                    case "currency" -> texts.put(p, ccy);
                    case "status" -> texts.put(p, new String[n]);
                    default -> { }
                }
            }
            return java.util.Optional.of(new com.ash.drishtiplatform.api.ColumnSet(ids, nums, texts, LocalDate.of(2026, 9, 30)));
        }
    }

    @Test
    void aBookOfAnySizeIsAggregatedFromColumnsAndListsAtMostItsLimit() throws Exception {
        Map<String, String> s = new LinkedHashMap<>();
        s.put("book-pnl.from", "trade");
        s.put("book-pnl.group-by", "$.book");
        s.put("book-pnl.max-members", "100");
        s.put("book-pnl.fields.n", "count");
        s.put("book-pnl.fields.mtm", "sum $.mtm");
        s.put("book-pnl.fields.currencies", "distinct $.currency");
        s.put("book-pnl.rows.mtm", "$.mtm");
        Columns cols = new Columns();
        DerivedSourcePlugin p = started(s, cols);
        DataNode book = p.fetch(EntityRef.of("book-pnl", "RATES-1"), AsOf.of(LocalDate.of(2026, 9, 30))).orElseThrow().data();
        assertThat(book.get("n").asDouble()).isEqualTo(1250);
        assertThat(book.get("memberCount").asDouble()).isEqualTo(1250);
        assertThat(book.get("mtm").asDouble()).isEqualTo(1000);                // 1250 trades, 250 without an MTM
        assertThat(book.get("currencies").unwrap()).isEqualTo(List.of("EUR", "USD"));
        assertThat(book.get("members").size()).isEqualTo(100);
        assertThat(book.get("rows").size()).isEqualTo(100);
        assertThat(cols.documentReads).isZero();
    }
}
