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
package com.ash.drishtiplatform.framework.server.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.engine.command.CommandsProperties;
import com.ash.drishtiplatform.framework.engine.command.Mnemonics;
import com.ash.drishtiplatform.framework.engine.command.SuggestionService;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** What a partial list is missing (a source's name and why) is said only to someone who may open the kind. */
@Tag("kernel")
class SuggestPartialTest {

    private final SuggestionService suggestions = mock(SuggestionService.class);
    private final Mnemonics mnemonics = mock(Mnemonics.class);
    private final Entitlements entitlements = mock(Entitlements.class);
    private final SuggestionMasks masks = mock(SuggestionMasks.class);
    private final Principal principal = mock(Principal.class);

    private Map<String, Object> ask(boolean mayOpen) {
        when(mnemonics.of("TRD")).thenReturn(Optional.of(new CommandsProperties.Mnemonic("trade", "Trade")));
        when(entitlements.mayOpenKind(principal, "trade")).thenReturn(mayOpen);
        when(suggestions.suggest(eq("TRD 1"), any(), any(), any(), any())).thenAnswer(call -> {
            Map<String, String> failed = call.getArgument(4);
            failed.put("lake", "found by id only");
            return List.of();
        });
        CommandController controller = new CommandController(null, suggestions, mnemonics, entitlements, null, null, null, null, null, masks);
        return controller.suggestPartial("TRD 1", null, AsOf.LATEST, principal);
    }

    @Test
    void theSourceAndWhyAreSaidToOneWhoMayOpenTheKind() {
        assertThat(ask(true).get("failed")).isEqualTo(List.of(Map.of("source", "lake", "reason", "found by id only")));
    }

    @Test
    void nothingIsSaidToOneWhoMayNot() {
        assertThat(ask(false).get("failed")).isEqualTo(List.of());
    }
}
