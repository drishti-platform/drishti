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
package com.ash.drishtiplatform.framework.inference;

import com.ash.drishtiplatform.api.DataNode;

/**
 * What a rule sees.
 *
 * @param doc the document
 * @param kind the entity kind
 * @param semantics semantic hints
 * @param columns column inference
 */
public record RuleContext(DataNode doc, String kind, Semantics semantics, ColumnInference columns) {}
