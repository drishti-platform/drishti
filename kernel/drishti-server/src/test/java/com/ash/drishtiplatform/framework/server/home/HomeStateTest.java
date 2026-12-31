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
package com.ash.drishtiplatform.framework.server.home;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The person's own Home state (pins, hidden, order, snooze, visits, view as): the rules the server keeps and checks. */
@Tag("kernel")
class HomeStateTest {

    static final Instant NOW = Instant.parse("2026-11-28T10:00:00Z");
    static final List<String> OFFERED = List.of("trader", "risk-manager");

    HomeState act(HomeState s, String action, String panel) {
        return s.apply(action, panel, NOW, List.of(), List.of(), false, OFFERED);
    }

    @Test
    void pinHideShowAndTheirLimits() {
        HomeState s = act(act(HomeState.empty(), "pin", "kpis"), "pin", "exc");
        assertEquals(List.of("kpis", "exc"), s.pins());
        s = act(s, "hide", "kpis");
        assertEquals(List.of("exc"), s.pins(), "a hidden panel is no longer pinned");
        assertEquals(List.of("kpis"), s.hidden());
        assertEquals(List.of(), act(s, "show", "kpis").hidden());
        HomeState many = HomeState.empty();
        for (int i = 0; i < 12; i++) {
            many = act(many, "pin", "p" + i);
        }
        assertEquals(HomeState.MAX_PINS, many.pins().size());
        assertEquals("p11", many.pins().get(HomeState.MAX_PINS - 1), "the newest pin stays, the oldest goes");
    }

    @Test
    void moveWithinThePinnedOrTheRest() {
        HomeState s = act(act(HomeState.empty(), "pin", "a"), "pin", "b");
        List<String> visible = List.of("a", "b", "c", "d");
        s = s.apply("up", "b", NOW, List.of(), visible, false, OFFERED);
        assertEquals(List.of("b", "a"), s.pins());
        s = s.apply("down", "c", NOW, List.of(), visible, false, OFFERED);
        assertEquals(List.of("d", "c"), s.order());
    }

    @Test
    void snoozeWakesAfterFourHoursAndResetClearsTheArrangementOnly() {
        HomeState s = act(HomeState.empty(), "visited", "").apply("snooze", "", NOW, List.of("exc", "bad key!"), List.of(), false, OFFERED);
        assertTrue(s.asleep("exc", NOW.plusSeconds(3 * 3600)));
        assertFalse(s.asleep("exc", NOW.plusSeconds(4 * 3600 + 1)));
        assertFalse(s.asleep("bad key!", NOW), "a name that is not a panel id is never kept");
        HomeState r = act(act(s, "pin", "kpis"), "reset", "");
        assertEquals(List.of(), r.pins());
        assertFalse(r.asleep("exc", NOW));
        assertEquals(NOW, r.lastVisit(), "reset keeps the visit times");
    }

    @Test
    void theDigestReadsAgainstTheVisitBeforeThisOne() {
        assertNull(HomeState.empty().digestSince(NOW), "a first visit: the Home's cut-off is used");
        Instant first = Instant.parse("2026-11-27T09:00:00Z");
        HomeState s = HomeState.empty().apply("visited", "", first, List.of(), List.of(), false, OFFERED);
        assertEquals(first, s.digestSince(NOW), "a later visit reads since the last one");
        HomeState again = s.apply("visited", "", NOW, List.of(), List.of(), false, OFFERED);
        assertEquals(first, again.digestSince(NOW.plusSeconds(60)), "the visit just recorded does not move the window");
    }

    @Test
    void viewAsIsAnAdministratorsAndNamesAnOfferedHome() {
        DrishtiException refused = assertThrows(DrishtiException.class, () -> act(HomeState.empty(), "viewas", "trader"));
        assertEquals(ErrorCode.FORBIDDEN, refused.errorCode());
        HomeState s = HomeState.empty().apply("viewas", "trader", NOW, List.of(), List.of(), true, OFFERED);
        assertEquals("trader", s.viewAs());
        assertThrows(DrishtiException.class, () -> HomeState.empty().apply("viewas", "not-offered-home", NOW, List.of(), List.of(), true, OFFERED));
        assertThrows(DrishtiException.class, () -> HomeState.empty().apply("viewas", "Not A Home", NOW, List.of(), List.of(), true, OFFERED));
        assertEquals("", s.apply("viewas", "", NOW, List.of(), List.of(), true, OFFERED).viewAs(), "empty goes back to the person's own Home");
    }

    @Test
    void aStoredViewAsShowsOnlyForAnAdministratorAndOnlyWhileOffered() {
        HomeState s = HomeState.empty().apply("viewas", "trader", NOW, List.of(), List.of(), true, OFFERED);
        assertEquals("trader", s.homeToShow(null, "risk-manager", true, OFFERED));
        assertEquals("risk-manager", s.homeToShow(null, "risk-manager", false, OFFERED), "a person who is no longer an administrator is back on their own Home");
        assertEquals("risk-manager", s.homeToShow("", "risk-manager", true, List.of("risk-manager")), "a Home no longer offered is ignored");
    }

    @Test
    void aHomeTheAddressNamesIsShownWhateverIsViewedAsOrStarted() {
        List<String> offered = List.of("risk-manager", "trader", "sample_one_py", "sample_two_py", "large_exposures_py");
        HomeState s = HomeState.empty().apply("viewas", "risk-manager", NOW, List.of(), List.of(), true, offered);
        for (String module : List.of("sample_one_py", "sample_two_py", "large_exposures_py")) {            // a module's landing, /home/<id>, from its menu entry
            assertEquals(module, s.homeToShow(module, "trader", true, offered), "the module's own Home, not the Home viewed as");
            assertEquals(module, HomeState.empty().homeToShow(" " + module + " ", "trader", false, offered), "not the person's start Home");
        }
        assertEquals("risk-manager", s.homeToShow(null, "trader", true, offered), "with no Home named, the Home viewed as");
    }

    /** Every kind of Home name goes through every action and the stored state: a role Home (hyphen) and a module's own Home (underscore). */
    @ParameterizedTest
    @ValueSource(strings = {"trader", "risk-manager", "market_data", "sa_cva_py", "a_b-c9"})
    void everyHomeNameGoesThroughViewAsLayoutAndTheStoredState(String home) {
        List<String> offered = List.of("trader", "risk-manager", "market_data", "sa_cva_py", "a_b-c9");
        HomeState s = HomeState.empty().apply("viewas", home, NOW, List.of(), List.of(), true, offered);
        assertEquals(home, s.viewAs(), "View as " + home);
        assertEquals(home, s.homeToShow(null, "trader".equals(home) ? "risk-manager" : "trader", true, offered), "the Home viewed as is shown");
        s = s.apply("layout", "wall", NOW, List.of(home), List.of(), true, offered);
        assertEquals("wall", s.layoutOf(home), "the layout of " + home);
        HomeState stored = HomeState.of(s.toJson());
        assertEquals(home, stored.viewAs(), "a stored View as of " + home + " is read back");
        assertEquals("wall", stored.layoutOf(home), "a stored layout of " + home + " is read back");
        assertThrows(DrishtiException.class, () -> HomeState.empty().apply("viewas", home, NOW, List.of(), List.of(), true, List.of("other")),
                "a Home that is not offered is still refused");
    }

    @ParameterizedTest
    @ValueSource(strings = {"Sa_cva_py", "_x", "-x", "1abc", "a", "a b", "a.b"})
    void aNameOutsideTheHomeRuleIsRefusedEvenWhenListed(String bad) {
        assertThrows(DrishtiException.class, () -> HomeState.empty().apply("viewas", bad, NOW, List.of(), List.of(), true, List.of(bad)));
        assertThrows(DrishtiException.class, () -> HomeState.empty().apply("layout", "wall", NOW, List.of(bad), List.of(), true, List.of(bad)));
    }

    @Test
    void anUnknownActionOrAMissingPanelIsRefused() {
        assertThrows(DrishtiException.class, () -> act(HomeState.empty(), "teleport", ""));
        assertThrows(DrishtiException.class, () -> act(HomeState.empty(), "pin", ""));
        assertThrows(DrishtiException.class, () -> act(HomeState.empty(), "hide", "not a panel"));
    }

    @Test
    void storedStateIsReadWarilyAndRoundTrips() throws Exception {
        ObjectMapper json = new ObjectMapper();
        HomeState s = HomeState.of(json.readTree("{\"pins\":[\"a\",\"a\",\"bad id\",7],\"hidden\":\"x\",\"snooze\":{\"k\":\"tomorrow\",\"j\":\"2026-11-29T00:00:00Z\"},"
                + "\"lastVisit\":\"yesterday\",\"viewAs\":\"Nope Nope\"}"));
        assertEquals(List.of("a"), s.pins());
        assertEquals(List.of(), s.hidden());
        assertTrue(s.asleep("j", NOW));
        assertFalse(s.asleep("k", NOW));
        assertNull(s.lastVisit());
        assertEquals("", s.viewAs());
        HomeState again = HomeState.of(act(act(s, "pin", "z"), "hide", "y").toJson());
        assertEquals(List.of("a", "z"), again.pins());
        assertEquals(List.of("y"), again.hidden());
        assertEquals(HomeState.empty().toJson().toString(), HomeState.of(null).toJson().toString());
    }
}
