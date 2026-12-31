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
package com.ash.drishtiplatform.framework.common.sources;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** {@link UploadSniffers}: each ending's content check, and the longest accepted ending of a name. */
@Tag("kernel")
class UploadSniffersTest {

    private static String sniff(String ending, byte[] b) {
        return UploadSniffers.sniff(ending, b, b.length);
    }

    private static byte[] bytes(int... b) {
        byte[] out = new byte[b.length];
        for (int i = 0; i < b.length; i++) {
            out[i] = (byte) b[i];
        }
        return out;
    }

    @Test
    void eachEndingChecksItsContent() {
        assertThat(sniff(".gz", bytes(0x1f, 0x8b, 8))).isEqualTo("application/gzip");
        assertThat(sniff(".zip", bytes('P', 'K', 3, 4))).isEqualTo("application/zip");
        assertThat(sniff(".xlsx", bytes('P', 'K', 3, 4))).contains("spreadsheetml");
        assertThat(sniff(".parquet", "PAR1xx".getBytes(StandardCharsets.US_ASCII))).isEqualTo("application/vnd.apache.parquet");
        assertThat(sniff(".pdf", "%PDF-1.7".getBytes(StandardCharsets.US_ASCII))).isEqualTo("application/pdf");
        assertThat(sniff(".png", bytes(0x89, 'P', 'N', 'G', 0x0d, 0x0a, 0x1a, 0x0a))).isEqualTo("image/png");
        assertThat(sniff(".jpg", bytes(0xff, 0xd8, 0xff, 0xe0))).isEqualTo("image/jpeg");
        assertThat(sniff(".csv", "a,b\n1,2\n".getBytes(StandardCharsets.UTF_8))).isEqualTo("text/csv");
        assertThat(sniff(".jsonl", "  {\"a\":\"é\"}\n".getBytes(StandardCharsets.UTF_8))).isEqualTo("application/x-ndjson");
        assertThat(sniff(".json", "[1,2]".getBytes(StandardCharsets.UTF_8))).isEqualTo("application/json");
    }

    @Test
    void contentThatIsNotWhatTheEndingSaysIsRefused() {
        assertThatThrownBy(() -> sniff(".csv", bytes('M', 'Z', 0x90))).hasMessageContaining("csv text");
        assertThatThrownBy(() -> sniff(".csv", bytes('P', 'K', 3, 4))).hasMessageContaining("csv text");
        assertThatThrownBy(() -> sniff(".txt", bytes('a', 0, 'b'))).hasMessageContaining("txt text");
        assertThatThrownBy(() -> sniff(".txt", bytes('a', 0xc3, 0x28))).as("not UTF-8").hasMessageContaining("txt text");
        assertThatThrownBy(() -> sniff(".jsonl", "[1]".getBytes(StandardCharsets.UTF_8))).as("JSON Lines are objects").isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> sniff(".gz", "plain".getBytes(StandardCharsets.UTF_8))).hasMessageContaining("gz");
        assertThatThrownBy(() -> sniff(".exe", bytes('M', 'Z'))).hasMessageContaining("cannot be checked");
        byte[] cut = new byte[] {'a', (byte) 0xc3};
        assertThat(UploadSniffers.sniff(".txt", cut, cut.length)).as("a character cut at the window's end").isEqualTo("text/plain");
    }

    @Test
    void theLongestAcceptedEndingOfANameCounts() {
        assertThat(UploadSniffers.endingOf("trades.jsonl.gz", List.of(".jsonl", ".gz"))).isEqualTo(".gz");
        assertThat(UploadSniffers.endingOf("TRADES.JSONL", List.of(".jsonl", ".gz"))).isEqualTo(".jsonl");
        assertThat(UploadSniffers.endingOf(".gz", List.of(".gz"))).as("an ending alone is no name").isNull();
        assertThat(UploadSniffers.endingOf("x.exe", List.of(".jsonl"))).isNull();
    }
}
