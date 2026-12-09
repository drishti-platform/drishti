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

/**
 * A reader of a capability above the module host that keeps state derived from the module set and follows each swap of the module
 * snapshot (i9f MM06): the BI folders, the live tables. A bean of this type is registered as a named listener of the snapshot once every
 * singleton exists, after the module host's own followers (ModuleConfiguration), in {@code @Order}; it runs on the thread
 * {@code module-snapshot}, guarded and named like every listener.
 */
public interface ModuleSetFollower {

    /** The listener's name (the swap's answer and Health name it when it fails). */
    String name();

    /** The module set changed: follow it. */
    void modulesChanged();
}
