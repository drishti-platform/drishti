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
package com.ash.drishtiplatform.framework.server.connectors;

import com.ash.drishtiplatform.api.SourcePlugin;
import com.ash.drishtiplatform.framework.packs.ConnectorFiles;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** What is wrong with a connector definition's {@code writes:}, per command; given by the edit module, absent without it (no problems). */
@FunctionalInterface
public interface WriteCheck {

    /** Per command, the problems of the definition's writes (an empty map: every command is usable). */
    Map<String, List<String>> problems(ConnectorFiles.Definition d, Optional<SourcePlugin> plugin);
}
