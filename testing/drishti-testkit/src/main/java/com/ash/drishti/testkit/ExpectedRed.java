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
package com.ash.drishti.testkit;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.junit.jupiter.api.Tag;

/**
 * A test written first (i9b tests-first lane) that is RED on purpose until the named blocker of the Fable review
 * ({@code /home/ashutosh/drishti-bench-scratch/plans/i9b-microkernel-review.md}) is fixed. It defines what the fixing lane must make
 * green; it is never weakened. The tag {@value #TAG} keeps it out of the default build (the parent pom's {@code excludedGroups}); run
 * them with {@code -Ddrishti.i9b.red=true}, which runs ONLY these. The lane that fixes the blocker deletes this annotation and the line
 * of {@code testing/drishti-it/src/test/resources/expected-red.txt}; {@code ExpectedRedTest} fails on an annotation the list does not
 * know, on a listed file without one, and on a list longer than its ceiling (which only goes down).
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.TYPE, ElementType.METHOD})
@Tag(ExpectedRed.TAG)
public @interface ExpectedRed {

    /** The JUnit tag every expected-red test carries. */
    String TAG = "i9b-red";

    /** The blocker or must-fix id of the review that makes it green ({@code B1}, {@code B2}, {@code B4}, {@code B5}, {@code M6}...). */
    String blocker();

    /** One sentence: what is missing today. */
    String because();
}
