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
package com.ash.drishtiplatform.framework.server.genui.codecheck;

import com.ash.drishtiplatform.framework.server.genui.sandbox.CodeCheck;
import com.ash.drishtiplatform.framework.server.genui.sandbox.SandboxSettings;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Installs {@code check_code} ({@link RachanaCodeCheck}) while {@code drishti.genui.enabled} is true. Without this bean the sandbox's
 * store refuses every bundle ({@link CodeCheck#NONE}).
 */
@Configuration
@ConditionalOnProperty(name = "drishti.genui.enabled", havingValue = "true")
public class CodeCheckConfiguration {

    @Bean
    public CodeCheck codeCheck(SandboxSettings settings) {
        return new RachanaCodeCheck(settings.bundleMaxBytes(), RachanaCodeCheck.servedVocabulary());
    }
}
