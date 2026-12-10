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
package com.ash.drishtiplatform.framework.server.modules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.framework.identity.PreferenceStore;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.module.runtime.DmodManifest;
import com.ash.drishtiplatform.framework.module.runtime.LoadedModule;
import com.ash.drishtiplatform.framework.module.runtime.ModuleRuntime;
import com.ash.drishtiplatform.framework.registry.AccessRegistry;
import com.ash.drishtiplatform.framework.registry.ModuleManifest;
import com.ash.drishtiplatform.framework.registry.ModuleState;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

/**
 * The kernel word MODULE over HTTP's controller, as the person (i9f MM12): what the word answers for My modules, a landing, a refusal and a
 * change; that the person's activation is stored as only what differs from the policy; the cards' endpoint (the `mine` of {@code GET /api/v1/modules});
 * and that a module that is not entitled is one sentence whatever the reason.
 */
@Tag("kernel")
class ModuleWordControllerTest {

    private final Map<String, JsonNode> prefs = new HashMap<>();
    private final MockEnvironment env = new MockEnvironment();
    private final Principal ann = new Principal("ann", List.of("trader"), null);
    private ModuleWordController controller;
    private ModuleActivation activation;

    /** Branding is JVM-wide: another test class's product name must not reach the words here (i9f carry-in): unbranded in each test, put back after. */
    private com.ash.drishtiplatform.framework.common.Branding branding;

    @org.junit.jupiter.api.AfterEach
    void putBrandingBack() {
        com.ash.drishtiplatform.framework.common.Branding.install(branding);
    }

    @BeforeEach
    void setUp() {
        branding = com.ash.drishtiplatform.framework.common.Branding.current();
        com.ash.drishtiplatform.framework.common.Branding.install(new com.ash.drishtiplatform.framework.common.Branding(null, null, null, null, null));
        ModuleNode node = mock(ModuleNode.class);
        ModuleRuntime runtime = mock(ModuleRuntime.class);
        when(node.runtime()).thenReturn(runtime);
        AccessRegistry registry = mock(AccessRegistry.class);
        List<ModuleState> states = new ArrayList<>();
        for (String id : List.of("geography", "energy", "gone")) {
            ModuleState s = new ModuleState(id, id.substring(0, 1).toUpperCase() + id.substring(1), id, true, true, true, !"gone".equals(id), "", null);
            states.add(s);
            when(registry.module(id)).thenReturn(Optional.of(s));
            ModuleManifest man = mock(ModuleManifest.class);
            when(man.requires()).thenReturn("energy".equals(id) ? List.of("geography") : List.of());
            when(registry.manifest(id)).thenReturn(Optional.of(man));
            DmodManifest dm = mock(DmodManifest.class);
            when(dm.about()).thenReturn("About " + id);
            when(dm.family()).thenReturn("energy".equals(id) ? "energy" : "cross-domain");
            when(dm.landing()).thenReturn("home:" + id);
            LoadedModule loaded = mock(LoadedModule.class);
            when(loaded.manifest()).thenReturn(dm);
            when(loaded.routes()).thenReturn(List.of());
            when(runtime.loaded(id)).thenReturn(Optional.of(loaded));
        }
        when(registry.modules()).thenReturn(states);
        ModuleConfiguration.Started started = new ModuleConfiguration.Started(Map.of("geography", true, "energy", true, "gone", true));
        PreferenceStore store = mock(PreferenceStore.class);
        when(store.get(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString()))
                .thenAnswer(i -> Optional.ofNullable(prefs.get(i.getArgument(0) + "/" + i.getArgument(1) + "/" + i.getArgument(2))));
        org.mockito.Mockito.doAnswer(i -> prefs.put(i.getArgument(0) + "/" + i.getArgument(1) + "/" + i.getArgument(2), i.getArgument(3)))
                .when(store).put(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.any());
        when(registry.moduleAllowed(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyString())).thenAnswer(i -> !"gone".equals(i.getArgument(1)));
        com.ash.drishtiplatform.framework.server.security.Entitlements entitlements = mock(com.ash.drishtiplatform.framework.server.security.Entitlements.class);
        when(entitlements.subject(org.mockito.ArgumentMatchers.any())).thenReturn(new com.ash.drishtiplatform.framework.registry.Subject("ann", java.util.Set.of(), java.util.Set.of("trader"), false));
        activation = new ModuleActivation(registry, store, env, entitlements, mock(com.ash.drishtiplatform.framework.identity.AuditLog.class), null);
        controller = new ModuleWordController(node, registry, activation, entitlements);
    }

    private Map<String, Object> word(String text) {
        return controller.word(ann, new ModuleWordController.WordIn(text));
    }

    @Test
    void theWordAloneIsMyModulesAndListsOnlyWhatThePersonMayUse() {
        Map<String, Object> r = word("MODULE");
        assertThat(r.get("kind")).isEqualTo("mine");
        assertThat(r.get("address")).isEqualTo("/modules");
        assertThat((List<Object>) r.get("data")).containsExactly("geography", "energy");     // 'gone' is switched off: not entitled
    }

    @Test
    void aModuleIsItsLandingAndTheBarAppearsOnlyWhenItIsNotActive() {
        Map<String, Object> on = word("MODULE geography");
        assertThat(on.get("kind")).isEqualTo("landing");
        assertThat(on.get("address")).isEqualTo("/home/geography");
        assertThat(on.get("bar")).isEqualTo(false);
        env.setProperty("drishti.modules.energy.activation", "off");
        assertThat(word("MODULE energy").get("bar")).isEqualTo(true);
    }

    @Test
    void anUnknownOrSwitchedOffModuleIsOneSentence() {
        String sentence = "There is no module \"gone\" for you";
        assertThat(word("MODULE gone").get("text")).isEqualTo(sentence);
        assertThat(word("MODULE gone COMMANDS").get("text")).isEqualTo(sentence);
        assertThat(word("MODULE gone ON").get("text")).isEqualTo(sentence);
        assertThat(word("MODULE nothing").get("kind")).isEqualTo("refused");
    }

    @Test
    void aTextThatIsNotTheWordIsRefused() {
        assertThatThrownBy(() -> word("GEOC CA")).isInstanceOf(DrishtiException.class).hasMessageContaining("not the MODULE word");
    }

    @Test
    void offStoresOnlyWhatDiffersFromThePolicyAndOnTakesItBack() {
        assertThat(word("MODULE geography OFF").get("text")).isEqualTo("Geography is needed by Energy: turn those off first");      // energy is active
        Map<String, Object> off = word("MODULE energy OFF");
        assertThat(off.get("kind")).isEqualTo("changed");
        assertThat(prefs.get("ann/modules/activation").path("off").toString()).isEqualTo("[\"energy\"]");
        assertThat(mine().get(1).get("active")).isEqualTo(false);
        word("MODULE energy ON");
        assertThat(prefs.get("ann/modules/activation").path("off").size()).isZero();          // back to the policy: nothing stored for it
        assertThat(prefs.get("ann/modules/activation").path("on").size()).isZero();
    }

    @Test
    void thePutIsTheSameStepAsTheWordAndARefusalIsABadRequest() {
        Map<String, Object> r = controller.switchMine(ann, "energy", new ModuleWordController.SwitchIn(false));
        assertThat(r.get("text")).isEqualTo("Energy is out of your installation");
        assertThat(prefs.get("ann/modules/activation").path("off").toString()).isEqualTo("[\"energy\"]");
        assertThat(((List<?>) r.get("mine")).size()).isEqualTo(2);
        assertThatThrownBy(() -> controller.switchMine(ann, "gone", new ModuleWordController.SwitchIn(true))).isInstanceOf(DrishtiException.class);
        assertThatThrownBy(() -> controller.switchMine(ann, "energy", new ModuleWordController.SwitchIn(null))).isInstanceOf(DrishtiException.class);
    }

    @Test
    void turningOnWhatAModuleNeedsComesWithIt() {
        env.setProperty("drishti.modules.activation.default", "off");
        word("MODULE energy ON");
        assertThat(prefs.get("ann/modules/activation").path("on").toString()).isEqualTo("[\"energy\",\"geography\"]");
    }

    @Test
    void anAlwaysOnModuleIsPinnedAndCannotBeTurnedOff() {
        env.setProperty("drishti.modules.geography.activation", "always");
        Map<String, Object> r = word("MODULE geography OFF");
        assertThat(r.get("kind")).isEqualTo("refused");
        assertThat((String) r.get("text")).contains("part of this application");
        assertThat(mine().get(0).get("pinned")).isEqualTo(true);
    }

    @Test
    void switchingForYourselfCanBeTurnedOffForTheInstallation() {
        env.setProperty("drishti.modules.user-activation", "false");
        Map<String, Object> r = word("MODULE geography OFF");
        assertThat((String) r.get("text")).contains("turned off on this installation");
        assertThat(prefs).isEmpty();
        assertThat(controller.mineOf(ann).get("selfService")).isEqualTo(false);
    }

    @Test
    void theCardsCarryWhatTheManifestSaysAndTheLanding() {
        Map<String, Object> energy = mine().get(1);
        assertThat(energy.get("id")).isEqualTo("energy");
        assertThat(energy.get("about")).isEqualTo("About energy");
        assertThat(energy.get("family")).isEqualTo("energy");
        assertThat(energy.get("landing")).isEqualTo("/home/energy");
        assertThat(energy.get("requires")).isEqualTo(List.of("geography"));
        assertThat(controller.mineOf(ann).get("selfService")).isEqualTo(true);
    }

    @Test
    void theCommandCatalogueOfAModuleThePersonMayNotUseIsTheSameSentence() {
        assertThatThrownBy(() -> controller.commands(ann, "gone")).isInstanceOf(DrishtiException.class).hasMessageContaining("There is no module \"gone\" for you");
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> mine() {
        return (List<Map<String, Object>>) controller.mineOf(ann).get("mine");
    }
}
