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
package com.ash.drishtiplatform.framework.server;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.EntityHit;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.framework.engine.ViewPipeline;
import com.ash.drishtiplatform.framework.engine.command.CommandParser;
import com.ash.drishtiplatform.framework.engine.source.SourceRouter;
import com.ash.drishtiplatform.framework.rachana.SutraRegistry;
import com.ash.drishtiplatform.framework.server.genui.GenUiBoards;
import com.ash.drishtiplatform.framework.server.security.TokenVerifier;
import com.ash.drishtiplatform.lake.tck.TestRoots;
import com.ash.drishtiplatform.rachana.model.Sutra;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * The view equivalence tool and its check (i9d, lane H0): builds the ViewModel JSON of a fixed set of views for three readers, writes it canonically
 * ({@link ViewEquivalenceDiff}), and compares it with the committed baseline, failing on any difference that {@code accepted-differences.json} does not
 * list. It proves what changes when {@code ViewPipeline} delegates to Rachana Core's {@code ViewBuilder}.
 *
 * <p><b>The views</b> (every one through the REST routes, so the controllers' entitlements and row rules apply): the default page of each kind
 * with an entity in the demo data; every Sutra of the packs that are on, drawn by name ({@code ?sutra=}) on the demo entity of the kind it matches;
 * each default page as of an earlier business day ({@code ?asOf=}); the history answer of each entity; every Home (its page, its description and each
 * of its tables); and two GenUI boards over a table with a row rule and a masked column (the reference_data counterparties; the packs are the
 * stock modules' since the banking packs left, so the baseline was recorded again then). <b>The readers</b>: an unmasked administrator, a masked
 * reader (a role without the raw power, with masked columns) and a restricted reader (the raw power, but only four kinds and a row rule on the board's table).
 * <b>The demo entity of a kind</b>: the first of the pack's committed sample catalogue, the pack's advertised examples, and the sources' own listing, whose
 * page opens. Today is pinned (the business date and the lakes' days: 2026-12-04), so a run is the same on every day.
 *
 * <p><b>Run it</b> (from the repository root, packages built; one JVM, about a minute once built):
 * <pre>
 *   ~/.cache/drishti-lanes/heavy.sh ./mvnw -o -Dmaven.repo.local=$HOME/drishti-bench-scratch/i9d-m2 -pl testing/drishti-modules-it verify \
 *       -Dtest=ViewEquivalenceTest -Dsurefire.failIfNoSpecifiedTests=false -Ddrishti.equivalence.record=/abs/path/run.json.gz
 * </pre>
 * The tests of this module run in the integration-test phase and the parent pom skips every module's tests unless {@code -Ddrishti.only-modules-it} is given:
 * without that flag (or with {@code mvn test}) the build reports "Tests run: 0" and proves nothing. The packages it runs on ({@code packaging/dist}, {@code drishti-app}) must be built first
 * ({@code install -DskipTests}); the baseline is the committed one, recorded before the pack Sutras were raised from 1.6 to 1.7.
 * To make a new baseline: record two runs (two JVMs), then {@code ViewEquivalenceDiff stabilise run1 run2 baseline.json.gz} (it drops and names, in
 * {@code meta.unstable}, the views that differ between the runs: engine request ids and computed-at times, a link answered within the budget or not, board row order, Homes' relative times); a further run
 * narrows it again. Without {@code -Ddrishti.equivalence.record} it compares with {@code src/test/resources/view-equivalence/baseline.json.gz} and writes this run to
 * {@code target/view-equivalence/current.json.gz} (the file to diff by hand: {@link ViewEquivalenceDiff#main}).
 */
// the link budget is long: a linked entity that resolves late in a loaded run must not turn the link's status "resolved" into "pending" (and drop its badge),
// so the captured views do not depend on timing
// and no connector retries: a connector that cannot start stays down for the run, so the connector health the Homes and histories show does not depend on
// when a retry fell (the baseline holds the first-start state)
@Tag("kernel")
@SpringBootTest(properties = {"drishti.graph.link-budget=60s", "drishti.retry.connectors.enabled=false", "drishti.rachana.hot-reload=false", "drishti.sources.plugins.demo.settings.ticking=false",
        "drishti.sources.plugins.file.enabled=false", "drishti.genui.enabled=true",
        "drishti.packs.enabled=core,world-economy,news-and-markets,us-equities,gleif,funds,central-banks,national-statistics,oecd,world-development,official-news,gdelt-events,market_data",
        "drishti.security.enabled=true", "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long", "drishti.identity.iterations=1000",
        "drishti.security.redact=NET_MTM,CREDIT_LIMIT,KYC,REVENUE,NET_INCOME,BOOK,TEN_Y",
        "drishti.security.roles.masked.kinds[0]=*", "drishti.security.roles.masked.raw=false",
        "drishti.security.roles.restricted.kinds[0]=economy", "drishti.security.roles.restricted.kinds[1]=counterparty",
        "drishti.security.roles.restricted.kinds[2]=us-company", "drishti.security.roles.restricted.kinds[3]=fund", "drishti.security.roles.restricted.raw=true",
        "drishti.identity.database-url=jdbc:sqlite:${drishti.test.dir}/view-equivalence-${random.uuid}/identity.db"})
@AutoConfigureMockMvc
@Import(ViewEquivalenceTest.Today.class)
class ViewEquivalenceTest {

    /** Today, pinned: Friday 2026-12-04 (the business date, and the last of the lakes' three days). */
    static final String TODAY = "2026-12-04";

    static final Path TABLES;
    static final Path RESOURCES = Path.of(TestRoots.repo(), "testing", "drishti-modules-it", "src", "test", "resources", "view-equivalence");

    static {
        System.setProperty("drishti.lake.today", TODAY);
        try {
            TABLES = Files.createTempDirectory("drishti-view-equivalence-tables");
            Files.createDirectories(TABLES.resolve("core"));
            Files.writeString(TABLES.resolve("core/counterparty_book.table.yaml"), """
                    rachana: 3
                    table: core.counterparty_book
                    from: { kind: counterparty }
                    columns:
                      SECTOR:  { path: $.SECTOR, type: string }
                      NET_MTM: { path: $.NET_MTM, type: decimal, masked: true }
                    rules:
                      - { role: restricted, where: "$.SECTOR == 'Banking'" }
                      - { role: admin, where: "true" }
                      - { role: masked, where: "true" }
                    """);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Today {
        @Bean
        @Primary
        com.ash.drishtiplatform.framework.engine.time.BusinessDates pinnedBusinessDates(com.ash.drishtiplatform.framework.engine.time.BusinessDateProperties props) {
            return new com.ash.drishtiplatform.framework.engine.time.BusinessDates(props, Clock.fixed(Instant.parse(TODAY + "T15:00:00Z"), ZoneOffset.UTC));
        }
    }

    @DynamicPropertySource
    static void lake(DynamicPropertyRegistry r) throws IOException {
        Path lake = PublicPackLakes.lake("world-economy", "news-and-markets", "us-equities", "gleif", "funds", "central-banks", "national-statistics", "oecd",
                "world-development", "official-news", "gdelt-events");
        Path connectors = TestRun.root().resolve("view-equivalence-connectors");
        if (Files.isDirectory(connectors)) {
            try (var walk = Files.walk(connectors)) {
                walk.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
            }
        }
        r.add("DRISHTI_DELTA_ROOT", lake::toString);
        // the public-sector packs read their own lakes (worldlake, newslake: the shipped config/lakes files); each root is the one test lake the packs' tables
        // were built into, as the demo lake's is (the same arrangement as H2LakePanelEquivalenceTest)
        Path own = Files.createDirectories(TestRun.root().resolve(Path.of("view-equivalence-lakes", "delta")));
        for (String named : new String[] {"worldlake", "newslake"}) {
            Files.deleteIfExists(own.resolve(named));
            Files.createSymbolicLink(own.resolve(named), lake);
            String root = own.resolve(named).toString();
            r.add("lake." + named + ".root", () -> root);
        }
        r.add("drishti.sources.connectors-dir", connectors::toString);
        r.add("drishti.tables.root", TABLES::toString);
        r.add("drishti.homes.dir", () -> Path.of(TestRoots.repo(), "config", "homes").toString());
        r.add("drishti.homes.data-dir", () -> TestRun.root().resolve("view-equivalence-homes").toString());
        r.add("drishti.homes.roles.admin[0]", () -> "administrator");
        r.add("drishti.homes.roles.masked[0]", () -> "operations");
        r.add("drishti.homes.roles.restricted[0]", () -> "economist");
    }

    /** The readers: name, user, role. */
    static final String[][] READERS = {{"admin", "eq-admin", "admin"}, {"masked", "eq-masked", "masked"}, {"restricted", "eq-restricted", "restricted"}};

    static final String BOARD = """
            rachana: 1.2
            sutra: book-board
            version: 1
            title: { pill: Board, id: book }
            panels:
              - id: book
                kind: table
                title: The book
                source: { table: core.counterparty_book, limit: 200 }
                rows: $src
                columns:
                  - { label: Sector, bind: "@.SECTOR" }
                  - { label: Net MTM, bind: "@.NET_MTM" }
            """;

    static final String BOARD_SMALL = BOARD.replace("sutra: book-board", "sutra: book-small").replace("limit: 200", "limit: 5").replace("The book", "Five of the book");

    @Autowired MockMvc mvc;
    @Autowired TokenVerifier tokens;
    @Autowired ViewPipeline pipeline;
    @Autowired SutraRegistry sutras;
    @Autowired SourceRouter router;
    @Autowired CommandParser commands;
    @Autowired GenUiBoards boards;
    @Autowired org.springframework.core.env.Environment env;
    private final ObjectMapper json = new ObjectMapper();
    private final ObjectMapper yaml = new ObjectMapper(new YAMLFactory());

    @Test
    void theViewsAreTheBaselinesExceptWhatIsAccepted() throws Exception {
        JsonNode run = capture();
        ViewEquivalenceDiff.write(Path.of(TestRun.root().toString(), "view-equivalence", "current.json.gz"), run);
        Path keep = Path.of(System.getProperty("lake.module.root"), "target", "view-equivalence", "current.json.gz");
        ViewEquivalenceDiff.write(keep, run);
        String record = System.getProperty("drishti.equivalence.record", System.getenv("DRISHTI_EQUIVALENCE_RECORD"));
        if (record != null && !record.isBlank()) {
            ViewEquivalenceDiff.write(Path.of(record), run);
            System.out.println("[view-equivalence] recorded " + run.path("views").size() + " views to " + record);
            return;
        }
        Path baseline = RESOURCES.resolve("baseline.json.gz");
        org.assertj.core.api.Assertions.assertThat(baseline).as("the committed baseline").exists();
        JsonNode base = ViewEquivalenceDiff.read(baseline);
        JsonNode compared = ViewEquivalenceDiff.withoutUnstable(run, base.path("meta"));
        var changes = ViewEquivalenceDiff.diff(base, compared);
        var result = ViewEquivalenceDiff.classify(changes, ViewEquivalenceDiff.accepted(RESOURCES.resolve("accepted-differences.json")));
        var out = new java.io.ByteArrayOutputStream();
        ViewEquivalenceDiff.report("accepted", result.accepted(), new java.io.PrintStream(out, true, StandardCharsets.UTF_8), 1);
        ViewEquivalenceDiff.report("UNLISTED", result.unlisted(), new java.io.PrintStream(out, true, StandardCharsets.UTF_8), 3);
        System.out.println(out.toString(StandardCharsets.UTF_8));
        org.assertj.core.api.Assertions.assertThat(result.unlisted()).as("differences from the baseline that no accepted-differences.json entry covers (the run is "
                + keep.toAbsolutePath() + ")\n" + out.toString(StandardCharsets.UTF_8)).isEmpty();
    }

    // ---- the run -----------------------------------------------------------------------------------------------

    private JsonNode capture() throws Exception {
        Map<String, String> entities = entities();
        TreeMap<String, String> specs = new TreeMap<>();          // what -> url (every reader asks each)
        List<String> unreached = new ArrayList<>();
        for (var e : entities.entrySet()) {
            specs.put("page " + e.getValue(), "/api/v1/views/" + e.getValue());
            specs.put("asof " + e.getValue(), "/api/v1/views/" + e.getValue() + "?asOf=2026-12-03");
            if (router.derivedOf(e.getKey()).isEmpty()) {              // a derived kind's history is computed live and can time out under load: not a stable answer
                specs.put("history " + e.getValue(), "/api/v1/history/" + e.getValue());
            }
        }
        TreeSet<String> names = new TreeSet<>();
        for (Sutra s : sutras.all()) {
            names.add(s.name());
        }
        int sutraViews = 0;
        for (String name : names) {
            Sutra s = sutras.latest(name).orElseThrow();
            String entity = entities.get(s.match().kind());
            if (entity == null) {
                unreached.add(name + " (" + s.match().kind() + ")");
            } else {
                specs.put("sutra " + name + " on " + entity, "/api/v1/views/" + entity + "?sutra=" + name);
                sutraViews++;
            }
        }
        ObjectNode views = json.createObjectNode();
        TreeMap<String, JsonNode> all = new TreeMap<>();
        for (String[] reader : READERS) {
            String auth = "Bearer " + tokens.mint(reader[1], List.of(reader[2]), 3000);
            for (var spec : specs.entrySet()) {
                all.put(reader[0] + "|" + spec.getKey(), answer(auth, spec.getValue()));
            }
            homes(reader[0], auth, all);
            boards(reader, auth, all);
        }
        all.forEach(views::set);
        ObjectNode meta = json.createObjectNode();
        meta.put("today", TODAY);
        meta.put("views", all.size());
        meta.put("sutraViews", sutraViews);
        meta.put("entityKinds", entities.size());
        meta.putPOJO("readers", List.of("admin: role admin (every kind, raw power)", "masked: role masked (every kind, no raw power, masked columns)",
                "restricted: role restricted (raw power; kinds economy, counterparty, us-company, fund; a row rule on the board's table)"));
        meta.putPOJO("entities", entities);
        meta.putPOJO("sutrasWithNoEntity", unreached);
        meta.putPOJO("volatileFieldsRemoved", ViewEquivalenceDiff.VOLATILE);
        ObjectNode run = json.createObjectNode();
        run.set("meta", meta);
        run.set("views", views);
        return run;
    }

    private JsonNode answer(String auth, String url) throws Exception {
        MvcResult res = mvc.perform(get(url).header("Authorization", auth)).andReturn();
        String text = res.getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode body;
        try {
            body = text.isBlank() ? json.nullNode() : json.readTree(text);
        } catch (IOException e) {
            body = json.getNodeFactory().textNode(text);
        }
        ObjectNode out = json.createObjectNode();
        out.put("status", res.getResponse().getStatus());
        out.set("body", ViewEquivalenceDiff.canonical(body));
        return out;
    }

    private void homes(String reader, String auth, Map<String, JsonNode> all) throws Exception {
        JsonNode list = answer(auth, "/api/v1/homes");
        all.put(reader + "|home list", list);
        all.put(reader + "|home page", answer(auth, "/api/v1/homes/view"));
        for (JsonNode h : list.path("body").path("homes")) {
            String home = h.path("home").asText();
            all.put(reader + "|home " + home + " page", answer(auth, "/api/v1/homes/view?home=" + home));
            JsonNode one = answer(auth, "/api/v1/homes/" + home);
            all.put(reader + "|home " + home + " description", one);
            for (JsonNode t : one.path("body").path("tables")) {
                all.put(reader + "|home " + home + " table " + t.asText(), answer(auth, "/api/v1/homes/" + home + "/tables/" + t.asText()));
            }
        }
    }

    private void boards(String[] reader, String auth, Map<String, JsonNode> all) throws Exception {
        String[][] texts = {{"book", BOARD}, {"small", BOARD_SMALL}};
        for (String[] t : texts) {
            GenUiBoards.Board b = boards.create(reader[1], new GenUiBoards.Draft("book-" + t[0], t[1], "hash-" + reader[0] + t[0], "the book", List.of("core.counterparty_book"), List.of(), false));
            all.put(reader[0] + "|board " + t[0], answer(auth, "/api/v1/genui/boards/" + b.id() + "/view"));
        }
    }

    // ---- the demo entity of each kind --------------------------------------------------------------------------

    /** Kind to {@code kind/id}: the first candidate of each kind whose document the pipeline can fetch (sorted by kind; deterministic candidates). */
    private Map<String, String> entities() throws Exception {
        Map<String, List<EntityRef>> candidates = new TreeMap<>();
        Path repo = Path.of(TestRoots.repo());
        String[] packs = env.getProperty("drishti.packs.enabled", "").split(",");
        var resolution = com.ash.drishtiplatform.framework.common.resolution.ConfigResolution.repository(repo);
        for (String pack : packs) {
            Path dir = resolution.packDir(pack.trim());
            for (JsonNode e : com.ash.drishtiplatform.framework.common.PackSamples.catalogEntries(dir.resolve("samples"))) {
                candidates.computeIfAbsent(e.path("kind").asText(), k -> new ArrayList<>()).add(EntityRef.of(e.path("kind").asText(), e.path("id").asText()));
            }
            Path manifest = dir.resolve("pack.yaml");
            if (Files.isRegularFile(manifest)) {
                for (JsonNode ex : yaml.readTree(Files.readString(manifest)).path("console").path("examples")) {
                    try {
                        EntityRef ref = commands.require(ex.get(0).asText());
                        candidates.computeIfAbsent(ref.kind(), k -> new ArrayList<>()).add(ref);
                    } catch (RuntimeException skip) {
                        // an example that names no entity here
                    }
                }
            }
        }
        TreeSet<String> kinds = new TreeSet<>(candidates.keySet());
        kinds.addAll(router.declaredKinds());
        for (Sutra s : sutras.all()) {
            kinds.add(s.match().kind());
        }
        Map<String, String> out = new LinkedHashMap<>();
        for (String kind : kinds) {
            List<EntityRef> list = new ArrayList<>(candidates.getOrDefault(kind, List.of()));
            try {
                router.search(kind, "", 20, Duration.ofSeconds(5)).stream().map(EntityHit::ref).filter(r -> r != null)
                        .sorted(Comparator.comparing(EntityRef::id)).forEach(list::add);
            } catch (RuntimeException skip) {
                // a kind with no listing
            }
            for (EntityRef ref : list) {
                try {
                    if (pipeline.document(ref, AsOf.LATEST) != null) {
                        out.put(kind, ref.kind() + "/" + ref.id());
                        break;
                    }
                } catch (RuntimeException skip) {
                    // not a record of this lake: the next candidate
                }
            }
        }
        return out;
    }
}
