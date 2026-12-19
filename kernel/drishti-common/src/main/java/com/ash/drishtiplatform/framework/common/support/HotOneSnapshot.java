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
package com.ash.drishtiplatform.framework.common.support;

/**
 * The promise of a hot builder that a file it has written holds one version of its data: every table is read from one snapshot, and the build
 * fails when that snapshot is not the one its inputs name. Such a file may be served although newer data arrived while it was written (it is
 * older, never mixed); the file of a builder without this promise may not.
 */
public interface HotOneSnapshot {}
