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

import com.ash.drishtiplatform.framework.server.net.StateSync;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/**
 * A person's module activation made on another node (i9f MM07): the preference document {@code modules/activation} travels with the other
 * replicated user documents ({@link StateSync}, namespace {@link ModuleActivation#NS}); when a peer's change of it is applied here, this
 * node's consoles hear the same {@link ModuleActivation.ActivationChanged} as on the node it was made on, through the one listener
 * ({@code ModuleEvents.activation}), and only that person's stream carries it. No new message: derived where the state is learned.
 */
@Component
public final class ModuleActivationFollower {

    public ModuleActivationFollower(ObjectProvider<StateSync> sync, ApplicationEventPublisher events) {
        StateSync s = sync.getIfAvailable();
        if (s != null) {
            s.onApplied(c -> {
                if (ModuleActivation.NS.equals(c.namespace()) && c.user() != null) {
                    events.publishEvent(new ModuleActivation.ActivationChanged(c.user()));
                }
            });
        }
    }
}
