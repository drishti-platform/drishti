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
package com.ash.drishtiplatform.framework.server.facts;

import java.util.Map;

/**
 * What a fact's steps fetch, as the person who opens Home (their rights and masks): an engine's API ({@code var: /tree}), a structured
 * search and one raw record. Answers are plain Java data (maps, lists, numbers, text, null). A refusal or a record that is not there is an
 * exception or null: that answer is nothing, and the fact may not hold.
 */
public interface FactFetcher {

    /**
     * @param kind {@code search}, {@code raw} or an engine's id ({@code var}, {@code exposure})
     * @param target the engine's API path ({@code /tree}), the search text, or {@code kind/id} of a raw record
     * @param params the engine call's parameters (the business date is the fetcher's own)
     */
    Object fetch(String kind, String target, Map<String, String> params) throws Exception;
}
