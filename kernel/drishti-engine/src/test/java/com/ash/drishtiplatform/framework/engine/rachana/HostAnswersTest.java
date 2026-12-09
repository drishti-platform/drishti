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
package com.ash.drishtiplatform.framework.engine.rachana;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.framework.engine.ViewerContext;
import com.ash.drishtiplatform.rachana.Rachana;
import com.ash.drishtiplatform.rachana.api.Node;
import com.ash.drishtiplatform.rachana.bind.AsOf;
import com.ash.drishtiplatform.rachana.bind.BindHooks;
import com.ash.drishtiplatform.rachana.bind.Entity;
import com.ash.drishtiplatform.rachana.bind.EntityRef;
import com.ash.drishtiplatform.rachana.bind.PivotEngine;
import com.ash.drishtiplatform.rachana.bind.TableProvider;
import com.ash.drishtiplatform.rachana.bind.ViewBuilder;
import com.ash.drishtiplatform.rachana.control.BusinessDays;
import com.ash.drishtiplatform.rachana.el.BusinessCalendar;
import com.ash.drishtiplatform.rachana.model.Sutra;
import com.ash.drishtiplatform.rachana.view.ViewJson;
import com.ash.drishtiplatform.rachana.view.ViewModel;
import com.ash.drishtiplatform.rachana.wire.ScreenWire;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Drishti's host answers on Core's level 1.4 view builder: the chrome, overlay and brand the host asks for, the permission answer from the
 * viewer ({@code Masker.denied}: words, or left out) and the one answer to a sent form with Drishti's words and the page it opens next.
 */
@Tag("kernel")
class HostAnswersTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 1, 15);
    private static final Rachana R = Rachana.core().language("1.4");
    private static final String SUTRA = """
            rachana: 1.4
            sutra: users
            version: 1
            page:
              title: "Users of ${brand.name}"
              chrome: full
              tools:
                - { id: new, label: New user, requires: users.write, do: [ { host: users.new } ] }
                - { id: purge, label: Purge, requires: users.purge, do: [ { host: users.purge } ] }
            overlays:
              about: { kind: drawer, title: About, panels: [ { id: about-text, kind: markdown, text: "${$.users[0].name}" } ] }
            panels:
              - id: list
                kind: table
                rows: "$.users"
                columns: [ { label: User, bind: "@.name" } ]
            """;

    /** Holds users.read; users.write is granted to others (words); users.purge to nobody (left out). */
    private static final ViewerContext VIEWER = new ViewerContext("ann", Set.of("reader"), Map.of(), false, UnaryOperator.identity(), k -> true, null,
            p -> p.equals("users.read") ? null : p.equals("users.write") ? "Needs the permission users.write" : "");

    private static ViewModel build(HostAnswers.Asked asked) {
        Sutra s = R.parser().parse(SUTRA, "users.sutra.yaml", "test");
        ViewBuilder v = R.views(BindHooks.core(), PivotEngine.NONE, TableProvider.NONE, BusinessDays.of(TODAY, BusinessCalendar.of("WEEKENDS")),
                Duration.ofSeconds(2));
        Node doc = Node.of(Map.of("users", List.of(Map.of("name", "Ann"))));
        return v.build(HostAnswers.request(new ViewBuilder.Request(new Entity(EntityRef.of("record", "u"), doc), s, null, AsOf.of(TODAY), VIEWER, null,
                null), asked));
    }

    @Test
    void theHostsChromeOverlayAndBrandReachTheView() {
        String json = ViewJson.write(build(new HostAnswers.Asked("embed", "about", "Drishti")));
        assertThat(json).contains("\"chrome\":\"embed\"").contains("Users of Drishti");
        assertThat(overlays(json)).contains("\"text\":\"Ann\"");                  // the overlay named is bound with its data
        String plain = ViewJson.write(build(HostAnswers.Asked.NONE));
        assertThat(plain).contains("\"chrome\":\"full\"").contains("\"title\":\"Users of \"");
        assertThat(overlays(plain)).doesNotContain("\"data\"");                    // none named: its panels come without data
    }

    private static String overlays(String json) {
        return json.substring(json.indexOf("\"overlays\""));
    }

    @Test
    void aPermissionHeldElsewhereIsDisabledWithWordsAndOneNobodyHoldsIsLeftOut() {
        String json = ViewJson.write(build(HostAnswers.Asked.NONE));
        assertThat(json).contains("\"disabled\":\"Needs the permission users.write\"").doesNotContain("Purge");
        assertThat(VIEWER.permits("users.read")).isTrue();
        assertThat(VIEWER.permits("users.write")).isFalse();
        assertThat(ViewerContext.SYSTEM.denied("anything")).isNull();
    }

    @Test
    void whatTheHostAsksIsChecked() {
        assertThatThrownBy(() -> new HostAnswers.Asked("kiosk", null, null)).hasMessageContaining("chrome is one of");
        assertThatThrownBy(() -> new HostAnswers.Asked(null, "../x", null)).hasMessageContaining("overlay");
        assertThat(new HostAnswers.Asked(" ", "", null)).isEqualTo(HostAnswers.Asked.NONE);
    }

    @Test
    void aSentFormIsAnsweredWithDrishtisWordsAndItsNextPage() {
        ScreenWire.Submitted sent = new ScreenWire.Submitted(List.of(),
                List.of(Map.of("do", "host", "action", "route", "with", Map.of("route", "entity", "args", Map.of("kind", "trade", "id", "T1")))));
        String json = HostAnswers.answer(sent, "submit").json();
        assertThat(json).contains("\"outcome\":\"sent\"").contains("\"text\":\"Sent.\"").contains("\"route\":\"entity\"").contains("\"id\":\"T1\"");
        ScreenWire.Submitted refused = new ScreenWire.Submitted(List.of(new com.ash.drishtiplatform.rachana.model.Form.Issue("qty", "Too large", "error")), List.of());
        String no = HostAnswers.answer(refused, "submit").json();
        assertThat(no).contains("\"outcome\":\"refused\"").contains("Not sent").doesNotContain("\"go\"");
        assertThat(HostAnswers.answer(new ScreenWire.Submitted(List.of(), List.of()), "cancel").json()).contains("\"outcome\":\"cancelled\"");
    }
}
