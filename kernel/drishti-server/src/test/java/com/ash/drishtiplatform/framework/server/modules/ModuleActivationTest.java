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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.identity.PreferenceStore;
import com.ash.drishtiplatform.api.kernel.api.security.Principal;
import com.ash.drishtiplatform.framework.registry.AccessRegistry;
import com.ash.drishtiplatform.framework.registry.ModuleManifest;
import com.ash.drishtiplatform.framework.registry.ModuleState;
import com.ash.drishtiplatform.framework.registry.Subject;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.mock.env.MockEnvironment;

/**
 * Per-person module activation (i9f MM11): the effective-set table (entitled, then policy always / on / off, the person's own choices,
 * requires closed to any depth, self-service off), what is stored (only what differs from the policy), the audit and the event, and two people
 * with different activations at once (session isolation: nothing of a person is kept between calls).
 */
@Tag("kernel")
class ModuleActivationTest {

    private final Map<String, JsonNode> prefs = new HashMap<>();
    private final MockEnvironment env = new MockEnvironment();
    private final Principal ann = new Principal("ann", List.of("trader"), null);
    private final Principal bob = new Principal("bob", List.of("analyst"), null);
    private final AuditLog audit = mock(AuditLog.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private ModuleActivation activation;
    private AccessRegistry registry;

    @BeforeEach
    void setUp() {
        registry = mock(AccessRegistry.class);
        List<ModuleState> states = new ArrayList<>();
        Map<String, List<String>> requires = Map.of("geography", List.of(), "energy", List.of("geography"), "power", List.of("energy"), "news", List.of());
        for (String id : requires.keySet()) {
            ModuleState s = new ModuleState(id, id, id, true, true, true, true, "", null);
            states.add(s);
            when(registry.module(id)).thenReturn(Optional.of(s));
            ModuleManifest m = mock(ModuleManifest.class);
            when(m.requires()).thenReturn(requires.get(id));
            when(registry.manifest(id)).thenReturn(Optional.of(m));
        }
        states.sort((a, b) -> a.id().compareTo(b.id()));
        when(registry.modules()).thenReturn(states);
        // bob (role analyst) is not entitled to power; ann is entitled to everything
        when(registry.moduleAllowed(any(), anyString())).thenAnswer(i -> !("bob".equals(((Subject) i.getArgument(0)).user()) && "power".equals(i.getArgument(1))));
        Entitlements entitlements = mock(Entitlements.class);
        when(entitlements.subject(any())).thenAnswer(i -> new Subject(((Principal) i.getArgument(0)).user(), Set.of(), Set.of(), false));
        PreferenceStore store = mock(PreferenceStore.class);
        when(store.get(anyString(), anyString(), anyString())).thenAnswer(i -> Optional.ofNullable(prefs.get(i.getArgument(0) + "/" + i.getArgument(2))));
        org.mockito.Mockito.doAnswer(i -> prefs.put(i.getArgument(0) + "/" + i.getArgument(2), i.getArgument(3))).when(store).put(anyString(), anyString(), anyString(), any());
        when(store.delete(anyString(), anyString(), anyString())).thenAnswer(i -> prefs.remove(i.getArgument(0) + "/" + i.getArgument(2)) != null);
        activation = new ModuleActivation(registry, store, env, entitlements, audit, events);
    }

    @Test
    void theDefaultIsOnSoEverythingEntitledIsActive() {
        assertThat(activation.active(ann)).containsExactlyInAnyOrder("energy", "geography", "news", "power");
        assertThat(activation.active(bob)).containsExactlyInAnyOrder("energy", "geography", "news");       // never what is not entitled
    }

    @Test
    void thePolicyTable() {
        env.setProperty("drishti.modules.activation.default", "off");
        assertThat(activation.active(ann)).isEmpty();
        env.setProperty("drishti.modules.news.activation", "on");
        env.setProperty("drishti.modules.geography.activation", "always");
        assertThat(activation.active(ann)).containsExactlyInAnyOrder("news", "geography");
        assertThat(activation.policy("energy")).isEqualTo(ModuleActivation.Policy.OFF);
        assertThat(activation.policy("geography")).isEqualTo(ModuleActivation.Policy.ALWAYS);
        env.setProperty("drishti.modules.news.activation", "nonsense");                // an unknown word follows the default
        assertThat(activation.policy("news")).isEqualTo(ModuleActivation.Policy.OFF);
    }

    @Test
    void aPersonsChoicesOverThePolicyAndRequiresCloseToAnyDepth() {
        env.setProperty("drishti.modules.activation.default", "off");
        activation.change(ann, List.of("power"), true);
        assertThat(activation.active(ann)).containsExactlyInAnyOrder("power", "energy", "geography");     // power needs energy needs geography
        activation.change(ann, List.of("news"), true);
        activation.change(ann, List.of("news"), false);
        assertThat(prefs.get("ann/activation").path("on").toString()).isEqualTo("[\"power\"]");        // only what differs: news is back to the policy
        assertThat(activation.active(ann)).doesNotContain("news");
    }

    @Test
    void anAlwaysModuleIsActiveWhateverThePersonStored() {
        env.setProperty("drishti.modules.news.activation", "always");
        activation.change(ann, List.of("news"), false);
        assertThat(activation.active(ann)).contains("news");
    }

    @Test
    void aPolicyChangeReachesAPersonWhoNeverTouchedAnythingAtOnce() {
        assertThat(activation.active(ann)).contains("news");
        env.setProperty("drishti.modules.news.activation", "off");
        assertThat(activation.active(ann)).doesNotContain("news");
        assertThat(prefs).isEmpty();
    }

    @Test
    void selfServiceOffMakesEverythingEntitledActive() {
        env.setProperty("drishti.modules.activation.default", "off");
        env.setProperty("drishti.modules.user-activation", "false");
        assertThat(activation.active(ann)).containsExactlyInAnyOrder("energy", "geography", "news", "power");
    }

    @Test
    void twoPeopleWithDifferentActivationsAtOnceSeeTheirOwnSets() {
        activation.change(ann, List.of("news"), false);
        activation.change(bob, List.of("energy"), false);
        for (int round = 0; round < 3; round++) {                               // interleaved reads: nothing of one person is kept for the other
            assertThat(activation.active(ann)).containsExactlyInAnyOrder("energy", "geography", "power");
            assertThat(activation.active(bob)).containsExactlyInAnyOrder("geography", "news");               // bob is not entitled to power, so nothing needs his energy
        }
    }

    @Test
    void aChangeIsAuditedAndTellsTheWorkersOnlyThePersonsName() {
        activation.change(ann, List.of("news"), false);
        verify(audit).record("ann", "module-deactivate", "module/news", "self | ann");
        verify(events).publishEvent(new ModuleActivation.ActivationChanged("ann"));
    }

    @Test
    void supportCanForgetOnePersonsChoices() {
        activation.change(ann, List.of("news"), false);
        assertThat(activation.reset("admin", "ann")).isTrue();
        assertThat(activation.active(ann)).contains("news");
        assertThat(activation.reset("admin", "ann")).isFalse();
    }

    private void require(String... ids) {
        activation.required(new RequiredModules(() -> Set.of(ids), registry, () -> "Acme Risk"));
    }

    @Test
    void aRequiredModuleAndWhatItRequiresAreAlwaysOnWhateverTheSettingsSay() {
        require("power");                                                    // power needs energy needs geography
        env.setProperty("drishti.modules.activation.default", "off");
        env.setProperty("drishti.modules.power.activation", "off");          // ignored: the application requires it
        assertThat(activation.policy("power")).isEqualTo(ModuleActivation.Policy.ALWAYS);
        assertThat(activation.policy("geography")).isEqualTo(ModuleActivation.Policy.ALWAYS);
        assertThat(activation.policy("news")).isEqualTo(ModuleActivation.Policy.OFF);
        assertThat(activation.active(ann)).containsExactlyInAnyOrder("power", "energy", "geography");
        assertThat(activation.ignoredSettings()).containsExactly("power");  // said once, not on every call
    }

    @Test
    void healthShowsAnIgnoredSettingInWordsWithWhatToDo() {
        require("power");
        env.setProperty("drishti.modules.power.activation", "off");
        var h = new ModuleSettingsHealth(activation).health();               // no policy call before: Health reads the settings itself
        assertThat(h.getStatus()).isEqualTo(org.springframework.boot.actuate.health.Status.UP);
        assertThat(h.getDetails()).containsOnlyKeys("drishti.modules.power.activation");
        assertThat(h.getDetails().get("drishti.modules.power.activation").toString())
                .contains("ignored", "required by Acme Risk", "always on", "Remove the setting");
    }

    @Test
    void aRequiredModuleCannotBeTurnedOffAndTheWordsSayWhy() {
        require("news");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> activation.change(ann, List.of("news"), false))
                .hasMessageContaining("news is part of Acme Risk and cannot be turned off.");
        assertThat(prefs).isEmpty();
        assertThat(activation.active(ann)).contains("news");
        activation.change(ann, List.of("power"), false);                    // a module that is not required still switches
        assertThat(activation.active(ann)).doesNotContain("power");
    }

    @Test
    void thePerPersonLocksAreStripedAndNothingIsKeptPerPerson() {
        java.util.Set<Object> seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (int i = 0; i < 100_000; i++) {
            seen.add(activation.lockOf("person-" + i));
        }
        assertThat(seen.size()).as("a fixed set of locks, not one per person (G-BC S10)").isLessThanOrEqualTo(64).isGreaterThan(1);
        assertThat(activation.lockOf("ann")).isSameAs(activation.lockOf("ann"));
    }
}
