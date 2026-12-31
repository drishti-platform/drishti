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
package com.ash.drishtiplatform.framework.server.genui;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.server.data.InternalOnlyExits;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/** A GenUI board's view is a read that leaves the server: a board over a lookup cache kind is refused in words without the terms acknowledgement. */
@Tag("kernel")
class GenUiBoardLookupExitTest {

    static final Principal ADA = new Principal("ada", List.of("admin"));
    static final String ID = "board-0001-abcd";

    static GenUiBoardController controller(String sutra, List<String> tables, List<String> kinds, boolean ok) {
        GenUiBoards boards = Mockito.mock(GenUiBoards.class);
        Mockito.when(boards.get("ada", ID, null)).thenReturn(Optional.of(new GenUiBoards.Board(ID, 1, "ada", "Quotes", sutra, "h", "q", tables,
                List.of(), false, 0L, 0L, null)));
        GenUiBoardView views = Mockito.mock(GenUiBoardView.class);
        Mockito.when(views.kinds(ADA, tables)).thenReturn(kinds);
        GenUiBoardController c = new GenUiBoardController(boards, Mockito.mock(GenUiCheck.class), Mockito.mock(GenUiAudit.class), "", views);
        c.exits(new InternalOnlyExits(ok, List.of("lookup-news", "lookup-quote")));
        return c;
    }

    @Test
    void aBoardOverACacheKindIsRefusedAndNothingIsBuilt() {
        GenUiBoardController c = controller("panels: []", List.of("looked-up-quotes"), List.of("lookup-quote"), false);
        assertThatThrownBy(() -> c.view(ID, null, ADA)).isInstanceOf(DrishtiException.class)
                .hasMessageContaining("lookup-quote holds live lookup answers").hasMessageContaining("through a GenUI read");
    }

    @Test
    void aBoardWhoseTextNamesACacheKindIsRefusedToo() {
        GenUiBoardController c = controller("panels: [{ use: table@1, with: { kind: lookup-news } }]", List.of(), List.of(), false);
        assertThatThrownBy(() -> c.view(ID, null, ADA)).hasMessageContaining("lookup-news holds live lookup answers");
    }

    @Test
    void withTheAcknowledgementOrOverOtherKindsTheBoardIsBuilt() {
        GenUiBoardController ok = controller("panels: []", List.of("t"), List.of("lookup-quote"), true);
        ok.view(ID, null, ADA);
        GenUiBoardController other = controller("panels: []", List.of("t"), List.of("quote"), false);
        other.view(ID, null, ADA);
        assertThat(true).isTrue();
    }
}
