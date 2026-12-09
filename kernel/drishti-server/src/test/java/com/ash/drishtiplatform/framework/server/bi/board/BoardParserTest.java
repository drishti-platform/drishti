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
package com.ash.drishtiplatform.framework.server.bi.board;

import com.ash.drishtiplatform.lake.tck.TestRoots;
import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.server.bi.report.ReportParser.Problem;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The board parser (docs/guides/bi/README.md): the shipped sample is clean, and every kind of mistake comes back with its DRS code and the path of the key. */
@Tag("kernel")
class BoardParserTest {

    static final String HEAD = "board: wall\npages:\n  - id: p\n    tiles:\n";

    static List<Problem> problems(String yaml) {
        return BoardParser.parse(yaml).problems();
    }

    static List<Problem> errors(String yaml) {
        return problems(yaml).stream().filter(Problem::error).toList();
    }

    @Test
    void theSampleBoardIsCleanAndKeepsItsModel() throws IOException {
        BoardParser.Result r = BoardParser.parse(Files.readString(Path.of(TestRoots.module(), "src", "test", "resources", "bi", "boards-2.3", "desk-wall.board.yaml")));
        assertThat(r.ok()).as(r.firstError()).isTrue();
        Board b = r.board();
        assertThat(b.name()).isEqualTo("desk-wall");
        assertThat(b.rotateSeconds()).isEqualTo(20);
        assertThat(b.pages()).hasSize(2);
        Board.Tile t = b.pages().get(0).tiles().get(0);
        assertThat(t.report()).isEqualTo("live-trading-desk");
        assertThat(t.alert().warn().op()).isEqualTo("lt");
        assertThat(t.alert().crit().value()).isLessThan(t.alert().warn().value());
        assertThat(b.toMap().get("rotate")).isEqualTo("20s");
    }

    @Test
    void aMinimalBoardTakesItsDefaults() {
        BoardParser.Result r = BoardParser.parse(HEAD + "      - { report: r, visual: v, at: { x: 0, y: 0, w: 4, h: 3 } }\n");
        assertThat(r.ok()).isTrue();
        assertThat(r.board().title()).isEqualTo("wall");
        assertThat(r.board().rotateSeconds()).isNull();
        assertThat(r.board().pages().get(0).tiles().get(0).id()).isEqualTo("t1");
    }

    @Test
    void structureMistakesAreDrs9052WithPaths() {
        assertThat(errors("")).anyMatch(p -> p.code().equals("DRS-9052"));
        assertThat(errors("pages: []")).anyMatch(p -> p.path().equals("board") || p.path().equals("pages"));
        assertThat(errors("board: wall\npages:\n  - id: p\n    tiles: []\n")).anyMatch(p -> p.path().endsWith("tiles"));
        assertThat(errors(HEAD + "      - { visual: v, at: { x: 0, y: 0, w: 4, h: 3 } }\n")).anyMatch(p -> p.path().endsWith("tiles[0].report"));
        assertThat(errors(HEAD + "      - { report: r, at: { x: 0, y: 0, w: 4, h: 3 } }\n")).anyMatch(p -> p.path().endsWith("tiles[0].visual"));
        assertThat(errors(HEAD + "      - { report: r, visual: v, at: { x: 9, y: 0, w: 6, h: 3 } }\n")).anyMatch(p -> p.path().endsWith("at") && p.message().contains("x + w"));
        assertThat(errors(HEAD + "      - { id: a, report: r, visual: v, at: { x: 0, y: 0, w: 4, h: 3 } }\n      - { id: a, report: r, visual: v, at: { x: 4, y: 0, w: 4, h: 3 } }\n"))
                .anyMatch(p -> p.message().contains("used twice"));
        assertThat(errors("board: wall\nrotate: 1s\npages:\n  - id: p\n    tiles:\n      - { report: r, visual: v, at: { x: 0, y: 0, w: 4, h: 3 } }\n")).anyMatch(p -> p.path().equals("rotate"));
    }

    @Test
    void alertsNeedAThresholdAndAKnownComparison() {
        String tile = HEAD + "      - { report: r, visual: v, at: { x: 0, y: 0, w: 4, h: 3 }, alert: %s }\n";
        assertThat(errors(tile.formatted("{ on: MTM }"))).anyMatch(p -> p.message().contains("warn or a crit"));
        assertThat(errors(tile.formatted("{ warn: { op: near, value: 1 } }"))).anyMatch(p -> p.path().endsWith("alert.warn"));
        assertThat(errors(tile.formatted("{ warn: { op: lt, value: soon } }"))).anyMatch(p -> p.path().endsWith("alert.warn"));
        assertThat(errors(tile.formatted("{ on: MTM, warn: { op: lt, value: 0 }, crit: { op: lt, value: -5 } }"))).isEmpty();
    }

    @Test
    void notificationsAndSubscriptionsKeysStayReservedDrs9053() {
        assertThat(errors("board: wall\nnotifications: { email: a@b.c }\npages:\n  - id: p\n    tiles:\n      - { report: r, visual: v, at: { x: 0, y: 0, w: 4, h: 3 } }\n"))
                .anyMatch(p -> p.code().equals("DRS-9053") && p.path().equals("notifications"));
        assertThat(errors("board: wall\nsubscriptions: []\npages:\n  - id: p\n    tiles:\n      - { report: r, visual: v, at: { x: 0, y: 0, w: 4, h: 3 } }\n"))
                .anyMatch(p -> p.code().equals("DRS-9053") && p.path().equals("subscriptions"));
    }

    @Test
    void aTileNotifiesWithNotifyTrueOrItsOwnSettingsAndTheBoardGivesDefaults() {
        String tile = "      - { report: r, visual: v, at: { x: 0, y: 0, w: 4, h: 3 }, alert: { warn: { op: lt, value: 0 }, crit: { op: lt, value: -5 }, notify: %s } }\n";
        assertThat(errors(HEAD + tile.formatted("true"))).isEmpty();
        Board.Notify plain = BoardParser.parse(HEAD + tile.formatted("true")).board().pages().get(0).tiles().get(0).alert().tell();
        assertThat(plain.level()).isEqualTo("crit");
        assertThat(plain.channels()).containsExactly("inbox");
        String withDefaults = "board: wall\nnotify: { channels: [inbox, email], cooldown: 2h, trigger: live }\npages:\n  - id: p\n    tiles:\n" + tile.formatted("true")
                + tile.formatted("{ level: warn, channels: [chat], severity: critical }").replace("id: p", "id: q");
        BoardParser.Result r = BoardParser.parse(withDefaults);
        assertThat(r.ok()).as(r.firstError()).isTrue();
        Board.Notify inherited = r.board().pages().get(0).tiles().get(0).alert().tell();
        assertThat(inherited.channels()).containsExactly("inbox", "email");
        assertThat(inherited.cooldown()).isEqualTo("2h");
        Board.Notify own = r.board().pages().get(0).tiles().get(1).alert().tell();
        assertThat(own.level()).isEqualTo("warn");
        assertThat(own.channels()).containsExactly("chat");
        assertThat(own.trigger()).isEqualTo("live");                                   // not repeated: it comes from the board
        assertThat(own.severity()).isEqualTo("critical");
        assertThat(errors(HEAD + tile.formatted("false"))).isEmpty();
        assertThat(BoardParser.parse(HEAD + tile.formatted("false")).board().pages().get(0).tiles().get(0).alert().tell()).isNull();
    }

    @Test
    void notifySettingsAreChecked() {
        String tile = "      - { report: r, visual: v, at: { x: 0, y: 0, w: 4, h: 3 }, alert: { warn: { op: lt, value: 0 }, notify: %s } }\n";
        assertThat(errors(HEAD + tile.formatted("{ level: red }"))).anyMatch(p -> p.path().endsWith("notify.level"));
        assertThat(errors(HEAD + tile.formatted("{ channels: [sms] }"))).anyMatch(p -> p.path().endsWith("notify.channels"));
        assertThat(errors(HEAD + tile.formatted("{ cooldown: soon }"))).anyMatch(p -> p.path().endsWith("notify.cooldown"));
        assertThat(errors(HEAD + tile.formatted("{ trigger: whenever }"))).anyMatch(p -> p.path().endsWith("notify.trigger"));
        assertThat(errors(HEAD + tile.formatted("{ severity: loud }"))).anyMatch(p -> p.path().endsWith("notify.severity"));
        assertThat(errors(HEAD + tile.formatted("true"))).anyMatch(p -> p.message().contains("needs a crit threshold"));          // the default level is crit; this tile has only warn
        assertThat(errors(HEAD + tile.formatted("{ level: warn }"))).isEmpty();
    }

    @Test
    void unknownKeysAreWarningsNotErrors() {
        List<Problem> all = problems("board: wall\ncolour: red\npages:\n  - id: p\n    tiles:\n      - { report: r, visual: v, size: big, at: { x: 0, y: 0, w: 4, h: 3 } }\n");
        assertThat(all.stream().filter(Problem::error)).isEmpty();
        assertThat(all).anyMatch(p -> p.level().equals("warning") && p.path().equals("colour")).anyMatch(p -> p.level().equals("warning") && p.path().endsWith("size"));
    }
}
