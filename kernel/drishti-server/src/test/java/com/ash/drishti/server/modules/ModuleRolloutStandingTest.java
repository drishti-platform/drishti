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
package com.ash.drishti.server.modules;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishti.module.runtime.ModuleSetDocument;
import com.ash.drishti.net.digest.Digest;
import com.ash.drishti.net.member.MemberState;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * L1 of i9f MM07: {@link ModuleRollout#standing} over hand-made digests, the one function behind the add's and the remove's answers, module
 * status and the matrix: who agrees, who is waited for, who refuses, who holds an add, and the words of each.
 */
@Tag("kernel")
@Timeout(value = 1, unit = TimeUnit.MINUTES)
class ModuleRolloutStandingTest {

    private static final String HASH = "3fa9c1d2" + "0".repeat(56);
    private static final String OTHER = "7be04411" + "1".repeat(56);
    private static final String ROWS = "rows-1";
    private static final ModuleSetDocument DOC = new ModuleSetDocument("billing", "1.2.0", HASH, "", ModuleSetDocument.State.STAGED, "", "", "priya");

    private static Digest digest(String node, String setText, Digest.ModuleEntry... modules) {
        Map<String, String> services = setText == null ? Map.of() : Map.of(ModuleRollout.SERVICE, setText);
        return new Digest(node, "http://" + node, "2.9.11", 1, List.of(), List.of(), null, "", List.of(), List.of(), Map.of(), List.of(), 0L,
                services, List.of(modules), "f-" + node);
    }

    private static String level(String rows) {
        return new ModuleRollout.SetState(1, rows, rows, "", List.of()).text();
    }

    private static Digest.ModuleEntry entry(String state, String hash, Digest.Problem... problems) {
        return new Digest.ModuleEntry("billing", "1.2.0", hash, "third-party", state, List.of(), List.of(problems));
    }

    private static ModuleRollout.Peer peer(String node, MemberState state, Digest d) {
        return new ModuleRollout.Peer(node, state, "2.9.11.i_9f", state == MemberState.SUSPECT ? 4_000 : 0, d);
    }

    private static ModuleRollout.Standing add(ModuleRollout.Peer... peers) {
        return ModuleRollout.standing(ModuleRollout.Kind.ADD, DOC, ROWS, List.of(peers));
    }

    @Test
    void everyMemberThatStagedThePackageAgrees() {
        ModuleRollout.Standing s = add(peer("n2", MemberState.ALIVE, digest("n2", level(ROWS), entry("staged", HASH))),
                peer("n3", MemberState.ALIVE, digest("n3", level(ROWS), entry("loaded", HASH))));
        assertThat(s.go()).isTrue();
        assertThat(s.missing()).isEmpty();
        assertThat(ModuleRollout.standing(ModuleRollout.Kind.ADD, DOC, ROWS, List.of()).go()).as("alone: at once").isTrue();
    }

    @Test
    void aMemberWithoutTheFileIsWaitedForInWords() {
        ModuleRollout.Standing s = add(peer("n2", MemberState.ALIVE, digest("n2", level(ROWS), entry(ModuleRollout.FILE, HASH,
                new Digest.Problem("file", "warning", "this node offers billing 1.3.0 (7be04411); the module set names 1.2.0 (3fa9c1d2)")))));
        assertThat(s.go()).isFalse();
        assertThat(s.refused()).isFalse();
        String words = ModuleRollout.words(s, "1.2.0");
        assertThat(words).startsWith("billing 1.2.0 is staged, not loaded anywhere.")
                .contains("n2 is waiting for the file (content hash 3fa9c1d2): copy the package into one of its module folders, then run module add billing again")
                .contains("billing 1.3.0 (7be04411)").contains("1.2.0 (3fa9c1d2)");
    }

    @Test
    void aMemberThatRefusesTheStagedPackageRefusesTheAdd() {
        ModuleRollout.Standing s = add(peer("n2", MemberState.ALIVE, digest("n2", level(ROWS), entry("refused", HASH,
                new Digest.Problem("refused", "problem", "billing: built for another kernel")))));
        assertThat(s.refused()).isTrue();
        assertThat(s.go()).isFalse();
        assertThat(ModuleRollout.words(s, "1.2.0")).isEqualTo("billing was not added: n2 refused it: billing: built for another kernel. Nothing was"
                + " loaded on any node");
    }

    @Test
    void aMemberNotLevelOrOnOtherRowsIsNotAgreementAndARestartingOneNeither() {
        String notLevel = new ModuleRollout.SetState(1, ROWS, "rows-0", "", List.of()).text();
        String restarting = new ModuleRollout.SetState(1, ROWS, "", "", List.of()).text();
        assertThat(add(peer("n2", MemberState.ALIVE, digest("n2", notLevel, entry("staged", HASH)))).go()).isFalse();
        assertThat(add(peer("n2", MemberState.ALIVE, digest("n2", level("rows-0"), entry("staged", HASH)))).go()).as("level on other rows").isFalse();
        ModuleRollout.Standing r = add(peer("n2", MemberState.ALIVE, digest("n2", restarting, entry("staged", HASH))));
        assertThat(r.go()).as("empty applied: the start's reconcile has not ended").isFalse();
        assertThat(r.missing().get(0).word()).isEqualTo("catching up");
    }

    @Test
    void aSuspectMemberIsWaitedForAndADeadOneIsNot() {
        ModuleRollout.Standing suspect = add(peer("n2", MemberState.SUSPECT, digest("n2", level("rows-0"))));
        assertThat(suspect.go()).isFalse();
        assertThat(suspect.missing().get(0).words()).startsWith("waiting for n2: not heard for 4 s");
        ModuleRollout.Standing dead = add(peer("n2", MemberState.DEAD, digest("n2", level("rows-0"))));
        assertThat(dead.go()).as("a dead member is not waited for").isTrue();
        assertThat(dead.nodes().get(0).words()).isEqualTo("n2 is down: it loads billing when it comes back");
    }

    @Test
    void aMemberWithoutTheCapabilityHoldsAnAddInWordsAndNotARemove() {
        ModuleRollout.Standing s = add(peer("n2", MemberState.ALIVE, digest("n2", null, entry("loaded", OTHER))));
        assertThat(s.blocked()).isTrue();
        assertThat(s.go()).isFalse();
        assertThat(ModuleRollout.words(s, "1.2.0")).contains("n2 runs 2.9.11.i_9f, which does not follow the module set: upgrade it, or stop it");
        ModuleRollout.Standing r = ModuleRollout.standing(ModuleRollout.Kind.REMOVE, DOC, ROWS,
                List.of(peer("n2", MemberState.ALIVE, digest("n2", null, entry("loaded", HASH)))));
        assertThat(r.go()).as("a remove is not held").isTrue();
        assertThat(r.nodes().get(0).words()).contains("it keeps billing loaded until it is upgraded");
        assertThat(ModuleRollout.SetState.parse("v=0;rows=x")).as("an unknown version does not follow").isNull();
    }

    @Test
    void aRemoveIsDoneWhenNoLevelMemberHasItLoadedAndNotWithOneDown() {
        ModuleRollout.Standing done = ModuleRollout.standing(ModuleRollout.Kind.REMOVE, DOC, ROWS,
                List.of(peer("n2", MemberState.ALIVE, digest("n2", level(ROWS)))));
        assertThat(done.go()).isTrue();
        ModuleRollout.Standing loaded = ModuleRollout.standing(ModuleRollout.Kind.REMOVE, DOC, ROWS,
                List.of(peer("n2", MemberState.ALIVE, digest("n2", level(ROWS), entry("loaded", HASH)))));
        assertThat(loaded.go()).isFalse();
        assertThat(loaded.missing().get(0).words()).isEqualTo("n2: billing takes no new requests; it is unloading");
        ModuleRollout.Standing busy = ModuleRollout.standing(ModuleRollout.Kind.REMOVE, DOC, ROWS, List.of(peer("n2", MemberState.ALIVE,
                digest("n2", new ModuleRollout.SetState(1, ROWS, "rows-0", "billing was not removed: 2 requests are still running in it", List.of()).text(),
                        entry("loaded", HASH)))));
        assertThat(busy.missing().get(0).words()).contains("2 requests are still running in it");
        ModuleRollout.Standing down = ModuleRollout.standing(ModuleRollout.Kind.REMOVE, DOC, ROWS,
                List.of(peer("n2", MemberState.DEAD, digest("n2", level("rows-0"), entry("loaded", HASH)))));
        assertThat(down.go()).isTrue();
        assertThat(ModuleRollout.words(down, "1.2.0")).isEqualTo("billing is leaving: n2 is down and will unload billing when it returns");
    }

    @Test
    void theDigestTextReadsBack() {
        ModuleRollout.SetState s = new ModuleRollout.SetState(1, "a", "a", "x;y=z", List.of("packs", "bi"));
        ModuleRollout.SetState back = ModuleRollout.SetState.parse(s.text());
        assertThat(back.level()).isTrue();
        assertThat(back.behind()).isEqualTo("x,y:z");
        assertThat(back.late()).containsExactly("packs", "bi");
        assertThat(ModuleRollout.SetState.parse(null)).isNull();
    }
}
