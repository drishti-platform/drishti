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

import com.ash.drishtiplatform.framework.rachana.ModuleLibraryNames;
import com.ash.drishtiplatform.framework.server.genui.GenUiVisibility;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The {@link LibraryOffer} facade (a bean of its own, so no existing configuration changes). */
@Configuration(proxyBeanMethods = false)
public class LibraryOfferConfiguration {

    @Bean
    public LibraryOffer libraryOffer(GenUiVisibility visibility, ObjectProvider<ModuleLibraryNames> named) {
        return new LibraryOffer(visibility, named.getIfAvailable());
    }
}
