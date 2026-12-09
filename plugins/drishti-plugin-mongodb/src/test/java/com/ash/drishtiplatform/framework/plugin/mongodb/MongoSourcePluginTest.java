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
package com.ash.drishtiplatform.framework.plugin.mongodb;

import com.ash.drishtiplatform.framework.lakehost.DrishtiLake;
import com.ash.drishtiplatform.framework.testkit.LoaderRows;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.ColumnSet;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.SourcePlugin;
import com.ash.drishtiplatform.framework.common.JsonCodec;
import com.ash.drishtiplatform.framework.testkit.DatedSourceContract;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import com.mongodb.client.MongoDatabase;
import com.mongodb.client.model.Filters;
import java.io.StringReader;
import java.time.Duration;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.bson.BsonDocument;
import org.bson.Document;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * The MongoDB connector against MongoDB in Docker, loaded with the contract's rows: the same tests as the Delta Lake,
 * PostgreSQL and Aerospike connectors. Trades are stored as JSON text, counterparties as embedded documents, so both
 * document formats are read. Skipped where Docker is not reachable.
 */
@Tag("kernel")
@Testcontainers(disabledWithoutDocker = true)
class MongoSourcePluginTest extends DatedSourceContract {

    /** 7.0: MongoDB 8.0 refuses to start on Linux 6.19 and newer (SERVER-121912) and 8.2 crashed there under load. */
    @Container
    @SuppressWarnings("resource")
    static final GenericContainer<?> MONGO = new GenericContainer<>("mongo:7").withExposedPorts(27017)
            .waitingFor(Wait.forLogMessage(".*Waiting for connections.*", 1).withStartupTimeout(Duration.ofMinutes(2)));

    private static MongoSourcePlugin plugin;

    private static String uri() {
        return "mongodb://" + MONGO.getHost() + ":" + MONGO.getMappedPort(27017);
    }

    @Override
    protected synchronized SourcePlugin plugin() throws Exception {
        if (plugin != null) {
            return plugin;
        }
        JsonCodec codec = new JsonCodec();
        try (MongoClient c = MongoClients.create(uri())) {
            MongoDatabase db = c.getDatabase("drishti");
            MongoLayout.prepare(db, "desk", false);
            var coll = db.getCollection("desk", BsonDocument.class);
            var narrow = db.getCollection(MongoLayout.columnsCollection("desk"), BsonDocument.class);
            for (Row r : ROWS) {
                Map<String, Object> promoted = new HashMap<>();
                if (r.kind().equals("trade")) {                        // the layout below promotes these two
                    var doc = codec.read(r.json());
                    promoted.put("mtm", doc.get("mtm").isNull() ? null : doc.get("mtm").asDouble());
                    promoted.put("nettingSet", doc.get("nettingSet").isNull() ? null : doc.get("nettingSet").asText());
                }
                MongoLayout.DocFormat format = r.kind().equals("trade") ? MongoLayout.DocFormat.STRING : MongoLayout.DocFormat.BSON;
                BsonDocument d = MongoLayout.record(r.kind(), r.id(), r.date(), r.json(), promoted, format, null);
                coll.replaceOne(Filters.eq("_id", d.get("_id")), d, new com.mongodb.client.model.ReplaceOptions().upsert(true));
                if (!promoted.isEmpty()) {
                    narrow.replaceOne(Filters.eq("_id", d.get("_id")), MongoLayout.columnsRecord(d), new com.mongodb.client.model.ReplaceOptions().upsert(true));
                }
            }
        }
        MongoSourcePlugin p = new MongoSourcePlugin();
        p.start(context(Map.of("uri", uri(), "database", "drishti", "collection", "desk", "mode.counterparty", "effective",
                "source-name", "desk-mongodb", "layout.trade.columns", "mtm,nettingSet", "read-threads", "3")));
        plugin = p;
        return p;
    }

    @Test
    void aDaysPromotedFieldsAnswerSearchesAndReverseLookupsWithoutDocuments() throws Exception {
        SourcePlugin p = plugin();
        assertThat(p.columnar("trade")).containsExactlyInAnyOrder("mtm", "nettingSet");
        ColumnSet c = p.columns("trade", List.of("mtm", "nettingSet"), AsOf.LATEST).orElseThrow();
        assertThat(c.ids()).containsExactly("T-1", "T-2");
        for (int i = 0; i < c.size(); i++) {
            var doc = p.fetch(EntityRef.of("trade", c.ids()[i])).orElseThrow().data();
            assertThat((Double) c.value("mtm", i)).isEqualTo(doc.get("mtm").asDouble());
            assertThat(c.value("nettingSet", i)).isEqualTo(doc.get("nettingSet").asText());
        }
        assertThat(p.columns("trade", List.of("mtm"), AsOf.of(D1)).orElseThrow().ids()).containsExactly("T-1", "T-2", "T-3");
        assertThat(p.columns("trade", List.of("notional"), AsOf.LATEST)).isEmpty();
        assertThat(p.columns("trade", List.of("mtm"), AsOf.of(LocalDate.of(2026, 1, 2)))).isEmpty();   // a day it does not hold
        assertThat(p.reverse(EntityRef.of("netting-set", "NS-A"), "trade", AsOf.LATEST)).containsExactly(EntityRef.of("trade", "T-1"),
                EntityRef.of("trade", "T-2"));
    }

    @Test
    void anEffectiveKindWithoutColumnsIsSearchedInItsDocuments() throws Exception {
        // embedded documents, each entity's latest on or before the date
        assertThat(plugin().reverse(EntityRef.of("x", "CP-X"), "counterparty", AsOf.of(D2))).containsExactly(EntityRef.of("counterparty", "CP-X"));
        assertThat(plugin().reverse(EntityRef.of("x", "CP-Y"), "counterparty", AsOf.of(D2))).isEmpty();
        assertThat(plugin().reverse(EntityRef.of("x", "CP-X"), "counterparty", AsOf.of(LocalDate.of(2026, 9, 1)))).isEmpty();
        assertThat(plugin().cacheStats()).containsEntry("kinds", 2).containsEntry("ids", 3);
        assertThat(plugin().lastUpdate()).isNotNull();
        assertThat(com.ash.drishtiplatform.api.lifecycle.HealthView.line(plugin().health())).isEqualTo("UP");
    }

    /** Runs the loader's command line over these lines, into database {@code database}. */
    private static void loadMain(String database, String lines, String... options) throws Exception {
        java.nio.file.Path f = LoaderRows.write(List.of(lines.split("\n")));   // the load rules: a tar of <kind>/<date>/ folders, or one dated file
        try {
            List<String> args = new java.util.ArrayList<>(List.of(f.toString(), uri(), database, "--batch", "2", "--in-flight", "2"));
            args.addAll(List.of(options));
            MongoLoader.main(args.toArray(new String[0]));
        } finally {
            java.nio.file.Files.delete(f);
        }
    }

    @Test
    void aFileOfAFutureBusinessDateIsNotLoadedAndRetentionLeavesFutureDaysAlone() throws Exception {
        String lines = """
                {"domain":"dated","kind":"trade","id":"MX-1","date":"2026-09-28","doc":"{}"}
                {"domain":"dated","kind":"trade","id":"MX-1","date":"2026-09-29","doc":"{}"}
                {"domain":"dated","kind":"trade","id":"MX-1","date":"2026-09-30","doc":"{}"}
                """;
        loadMain("dated", lines);                                                 // a tar of trade/<date>/ folders
        assertThatThrownBy(() -> loadMain("dated", """
                {"domain":"dated","kind":"trade","id":"MX-TYPO","date":"2099-03-01","doc":"{}"}
                {"domain":"dated","kind":"trade","id":"MX-2","date":"2026-09-30","doc":"{}"}
                """)).hasMessageContaining("in the future");                         // a tar with trade/2099-03-01/: refused whole
        try (MongoClient c = MongoClients.create(uri())) {
            var dated = c.getDatabase("dated").getCollection("dated");
            assertThat(dated.distinct("date", Integer.class).into(new java.util.ArrayList<>())).as("the three days, not the future one")
                    .containsExactlyInAnyOrder(20260928, 20260929, 20260930);
            // a future day already in the store (an older loader wrote it) is neither counted nor deleted
            dated.insertOne(new Document("_id", "trade/MX-OLD/20990302").append("kind", "trade").append("id", "MX-OLD").append("date", 20990302));
            loadMain("dated", "", "--keep-days", "3", "--as-of", "2026-09-30");
            assertThat(dated.distinct("date", Integer.class).into(new java.util.ArrayList<>())).containsExactlyInAnyOrder(20260928, 20260929, 20260930,
                    20990302);
        }
    }

    @Test
    void retentionThatWouldDropMostOfAKindsDaysNeedsForceDrop() throws Exception {
        loadMain("share", """
                {"domain":"share","kind":"trade","id":"MX-1","date":"2026-09-28","doc":"{}"}
                {"domain":"share","kind":"trade","id":"MX-1","date":"2026-09-29","doc":"{}"}
                """);                                                                 // a tar of two days
        String lines = """
                {"domain":"share","kind":"trade","id":"MX-1","date":"2026-09-30","doc":"{}"}
                """;                                                                  // the day's file, under --as-of
        assertThatThrownBy(() -> loadMain("share", lines, "--keep-days", "1", "--as-of", "2026-09-30")).hasMessageContaining("would drop 2 of 3 business days");
        try (MongoClient c = MongoClients.create(uri())) {
            var share = c.getDatabase("share").getCollection("share");
            assertThat(share.countDocuments()).as("the day is written; only the retention after it is refused").isEqualTo(3);
            loadMain("share", lines, "--keep-days", "1", "--as-of", "2026-09-30", "--force-drop");
            assertThat(share.countDocuments()).isEqualTo(1);
        }
    }

    @Test
    void aNewDayIsNotShownUntilTheLoadThatWritesItHasFinished() throws Exception {
        StringBuilder day1 = new StringBuilder();
        StringBuilder day2 = new StringBuilder();
        for (int i = 0; i < 20; i++) {
            day1.append("{\"domain\":\"halves\",\"kind\":\"trade\",\"id\":\"MX-%02d\",\"date\":\"2026-09-29\",\"doc\":\"{}\",\"columns\":{\"mtm\":1}}\n".formatted(i));
            day2.append("{\"domain\":\"halves\",\"kind\":\"trade\",\"id\":\"MX-%02d\",\"date\":\"2026-09-30\",\"doc\":\"{}\",\"columns\":{\"mtm\":2}}\n".formatted(i));
        }
        try (MongoClient c = MongoClients.create(uri())) {
            MongoDatabase db = c.getDatabase("halves");
            new MongoLoader(db, MongoLayout.DocFormat.STRING, 0, 2, 2).load(LoaderRows.feed(day1.toString()));
            // a load of the next day that dies after ten documents: its stream breaks
            String[] lines = day2.toString().split("\n");
            java.io.Reader broken = new java.io.Reader() {
                private final StringReader first = new StringReader(String.join("\n", java.util.Arrays.copyOf(lines, 10)) + "\n");

                @Override
                public int read(char[] buf, int off, int len) throws java.io.IOException {
                    int n = first.read(buf, off, len);
                    if (n < 0) {
                        throw new java.io.IOException("the stream broke");
                    }
                    return n;
                }

                @Override
                public void close() {
                    first.close();
                }
            };
            assertThatThrownBy(() -> new MongoLoader(db, MongoLayout.DocFormat.STRING, 0, 2, 2).load(DrishtiLake.rowStream(broken, LocalDate.of(2026, 9, 30)))).hasMessageContaining("broke");
            assertThat(db.getCollection("halves").countDocuments(Filters.eq("date", 20260930))).as("the dead load wrote part of the day").isEqualTo(10);
            MongoSourcePlugin p = new MongoSourcePlugin();
            p.start(context(Map.of("uri", uri(), "database", "halves", "collection", "halves", "layout.trade.columns", "mtm", "refresh-seconds", "3600")));
            try {
                ColumnSet latest = p.columns("trade", List.of("mtm"), AsOf.LATEST).orElseThrow();
                assertThat(latest.businessDate()).as("the half-written day is not shown").isEqualTo(LocalDate.of(2026, 9, 29));
                assertThat(latest.size()).isEqualTo(20);
                new MongoLoader(db, MongoLayout.DocFormat.STRING, 0, 2, 2).load(LoaderRows.feed(day2.toString()));
                p.refresh();
                ColumnSet now = p.columns("trade", List.of("mtm"), AsOf.LATEST).orElseThrow();
                assertThat(now.businessDate()).isEqualTo(LocalDate.of(2026, 9, 30));
                assertThat(now.size()).isEqualTo(20);
            } finally {
                p.close();
            }
        }
    }

    @Test
    void theLoaderIsIdempotentAndKeepsTheNewestDays() throws Exception {
        String lines = """
                {"domain":"books","kind":"trade","id":"MX-1","date":"2026-09-28","doc":"{\\"tradeId\\":\\"MX-1\\",\\"mtm\\":1}","columns":{"mtm":1,"book":"B-1"}}
                {"domain":"books","kind":"trade","id":"MX-1","date":"2026-09-29","doc":"{\\"tradeId\\":\\"MX-1\\",\\"mtm\\":2}","columns":{"mtm":2,"book":"B-1"}}
                {"domain":"books","kind":"trade","id":"MX-2","date":"2026-09-29","doc":"{\\"tradeId\\":\\"MX-2\\"}","columns":{"mtm":null,"book":"B-2"}}
                {"domain":"books","kind":"trade","id":"MX-1","date":"2026-09-30","doc":"{\\"tradeId\\":\\"MX-1\\",\\"mtm\\":3}","columns":{"mtm":3,"book":"B-1"}}
                """;
        try (MongoClient c = MongoClients.create(uri())) {
            MongoDatabase db = c.getDatabase("loader");
            for (int run = 0; run < 2; run++) {
                MongoLoader loader = new MongoLoader(db, MongoLayout.DocFormat.STRING, 0, 2, 2);
                assertThat(loader.load(LoaderRows.feed(lines))).isEqualTo(4);
            }
            var books = db.getCollection("books");
            assertThat(books.countDocuments()).isEqualTo(4);
            Document mx2 = books.find(Filters.eq("_id", "trade/MX-2/20260929")).first();
            assertThat(mx2).isNotNull();
            assertThat(mx2.get("c", Document.class)).containsEntry("book", "B-2").containsEntry("mtm", null);
            assertThat(MongoLayout.missingIndexes(books)).isEmpty();
            var columns = db.getCollection("books_columns");
            assertThat(columns.countDocuments()).isEqualTo(4);
            assertThat(columns.find(Filters.eq("_id", "trade/MX-1/20260930")).first()).doesNotContainKey("doc").containsKey("c");
            assertThat(new MongoLoader(db, MongoLayout.DocFormat.STRING, 0, 1000, 4).keepDays(2, List.of("books"))).isEqualTo(1);
            assertThat(books.distinct("date", Integer.class).into(new java.util.ArrayList<>())).containsExactlyInAnyOrder(20260929, 20260930);
            assertThat(columns.countDocuments()).isEqualTo(3);
            // without the _columns collection a day's columns are read from the documents, and health says so
            columns.drop();
            MongoSourcePlugin p = new MongoSourcePlugin();
            p.start(context(Map.of("uri", uri(), "database", "loader", "collection", "books", "layout.trade.columns", "mtm,book")));
            try {
                ColumnSet day = p.columns("trade", List.of("mtm", "book"), AsOf.of(LocalDate.of(2026, 9, 29))).orElseThrow();
                assertThat(day.ids()).containsExactly("MX-1", "MX-2");
                assertThat(day.value("mtm", 0)).isEqualTo(2.0);
                assertThat(day.value("mtm", 1)).isNull();
                assertThat(day.value("book", 1)).isEqualTo("B-2");
                assertThat(com.ash.drishtiplatform.api.lifecycle.HealthView.line(p.health())).startsWith("UP (no books_columns collection");
            } finally {
                p.close();
            }
        }
    }

    @Test
    void promotedPathsAreFieldsOfC() {
        assertThat(MongoLayout.field("counterparty.id")).isEqualTo("counterparty__id");
        assertThat(MongoLayout.docKey("trade", "MX-1", LocalDate.of(2026, 9, 30))).isEqualTo("trade/MX-1/20260930");
        assertThat(MongoLayout.date(MongoLayout.day(LocalDate.of(2026, 9, 30)))).isEqualTo("2026-09-30");
    }
}
