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

import com.ash.drishtiplatform.api.kernel.preview.ActionContract;
import com.ash.drishtiplatform.api.kernel.preview.ReadContract;
import java.util.List;

/**
 * Contracts the kernel itself declares, as a module declares its own in {@code module.yaml} ({@code actions:}, {@code reads:}): a capability
 * that publishes administration contracts ships them as a resource and offers them through a bean of this type. They join the modules'
 * declarations in the one registry ({@link GenUiActions}, {@link GenUiReads}); the core module is always on, so the rights alone decide.
 */
public interface GenUiDeclarations {

    /** The module the contracts belong to: the core ({@code core}) for the kernel's own. */
    String module();

    /** The prefix of the reads' table names ({@code kernel}: {@code kernel.users}). */
    String tablePrefix();

    /** The actions, as {@code actions:} declares them. */
    List<ActionContract> actions();

    /** The reads, as {@code reads:} declares them. */
    List<ReadContract> reads();

    /** The notice kinds, as {@code notices:} declares them (none by default). */
    default List<com.ash.drishtiplatform.api.kernel.preview.NoticeContract> notices() {
        return List.of();
    }
}
