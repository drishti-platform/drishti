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
package com.ash.drishtiplatform.framework.packs;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The one reader of contract files: a broken file is no contract, and the server says so once, naming the file. */
@Tag("kernel")
class ContractFilesTest {

    @Test
    void aContractThatDoesNotParseIsNamedInAWarningAndReadsAsNone(@TempDir Path dir) throws Exception {
        Path good = Files.writeString(dir.resolve("trade.contract.yaml"), "kind: trade\ntitle: Trade\nfields:\n  - {name: ID}\n");
        Path empty = Files.writeString(dir.resolve("empty.contract.yaml"), "");
        Path broken = Files.writeString(dir.resolve("broken.contract.yaml"), "kind: trade\ntitle: 'it''s\n  fields: [\n");
        assertThat(ContractFiles.read(good)).hasValueSatisfying(n -> assertThat(n.path("title").asText()).isEqualTo("Trade"));
        assertThat(ContractFiles.read(empty)).isEmpty();
        assertThat(ContractFiles.read(dir.resolve("missing.contract.yaml"))).isEmpty();
        assertThat(ContractFiles.read(null)).isEmpty();
        assertThat(ContractFiles.warned(good) || ContractFiles.warned(empty)).isFalse();
        assertThat(ContractFiles.read(broken)).isEmpty();
        assertThat(ContractFiles.warned(broken)).isTrue();
        assertThat(ContractFiles.read(broken)).isEmpty();                      // asked again: still none (and no second warning)
        assertThat(ContractFiles.warning(broken, new IOException("while scanning\n  a quoted scalar"))).contains(broken.toString())
                .contains("does not parse").contains("while scanning a quoted scalar");
    }
}
