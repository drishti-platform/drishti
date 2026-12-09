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
package com.ash.drishtiplatform.framework.server.live;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.lake.tck.TestRoots;
import com.ash.drishtiplatform.rachana.format.Formats;
import com.ash.drishtiplatform.rachana.live.LiveTables;
import com.ash.drishtiplatform.rachana.table.LiveTableSpec;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Declarations are checked at load (docs/guides/USER_GUIDE.md, Live results and blotters: The declaration; the liveset engine's {@code LiveSetValidationTest},
 * ported): named formats exist in formats.yaml, columns exist in the kind's data contract; a bad one is set aside and listed for Admin,
 * never half-served. The contract and formats are a stock pack's (us-equities, kind us-company). The shipped trade blotter's own check
 * ({@code trade.live.yaml} against the trading pack) went to the banking application with the trading_systems module.
 */
@Tag("kernel")
class LiveTableValidationTest {

    static final Path ROOT = Path.of(TestRoots.repo()).toAbsolutePath().normalize();
    static final Path CONTRACT = ROOT.resolve("modules/external_data/packs/us-equities/contracts/us-company.contract.yaml");
    static final Formats FORMATS = Formats.load(null, List.of(ROOT.resolve("modules/external_data/packs/us-equities/config/formats.yaml").toString()));

    @Test
    void aBadDeclarationIsSetAsideWithItsProblemsAndNeverServed(@TempDir Path dir) throws Exception {
        Files.writeString(dir.resolve("bad.live.yaml"), String.join("\n",
                "rachana: 1",
                "live-table: bad",
                "kind: us-company",
                "snapshot: us-company",
                "key: TICKER",
                "columns:",
                "- { name: TICKER }",
                "- { name: REVENUE, fmt: number4 }",
                ""));
        Files.writeString(dir.resolve("stray.live.yaml"), "rachana: 1\nlive-table: stray\nkind: us-company\nsnapshot: us-company\nkey: TICKER\n"
                + "columns: [ { name: TICKER }, { name: NOT_A_FIELD } ]\n");
        Files.writeString(dir.resolve("good.live.yaml"), "rachana: 1\nlive-table: good\nkind: us-company\nsnapshot: us-company\nkey: TICKER\n"
                + "columns: [ { name: TICKER }, { name: REVENUE } ]\n");
        Files.writeString(dir.resolve("broken.live.yaml"), "rachana: 1\nlive-table: broken\nkind: us-company\n");
        Map<String, LiveTableSpec> specs = new LinkedHashMap<>();
        try (LiveTables lt = new LiveTables(new LiveTables.Resolver() {
            public com.ash.drishtiplatform.rachana.live.spi.SnapshotSource snapshot(String kind) { return null; }
            public com.ash.drishtiplatform.rachana.live.spi.LiveStream stream(String kind) { return null; }
        }, LiveTables.Options.DEFAULTS.withUpkeepMs(0), Clock.systemUTC())) {
            for (String f : List.of("bad.live.yaml", "stray.live.yaml", "good.live.yaml", "broken.live.yaml")) {
                DrishtiLiveTables.declare(lt, specs, dir.resolve(f), FORMATS::has, k -> DrishtiLiveTables.contractFields(CONTRACT));
            }
            assertThat(lt.has("good")).isTrue();
            assertThat(lt.has("bad")).isFalse();
            assertThat(lt.has("broken")).isFalse();
            assertThat(lt.has("stray")).isFalse();
            assertThat(String.join("; ", DrishtiLiveTables.ASIDE.get("bad.live.yaml"))).contains("number4");          // Rachana's own check
            assertThat(String.join("; ", DrishtiLiveTables.ASIDE.get("stray.live.yaml")))                            // Drishti's: the contract
                    .contains("field NOT_A_FIELD is not in the us-company data contract");
            assertThat(DrishtiLiveTables.ASIDE.get("broken.live.yaml")).isNotEmpty();
        }
    }

    @Test
    void aKindWithoutAContractIsCheckedForFormatsOnly() {
        LiveTableSpec s = LiveTableSpec.read("rachana: 1\nlive-table: x\nkind: thing\nsnapshot: thing\nkey: ANY\ncolumns: [ { name: ANY, fmt: amount2 } ]\n",
                "x.live.yaml", DrishtiLiveTables.PROFILE_KEYS, FORMATS::has);
        assertThat(DrishtiLiveTables.problems(s, FORMATS::has, k -> Optional.<Set<String>>empty())).isEmpty();
    }
}
