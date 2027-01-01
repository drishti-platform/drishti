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

/**
 * A service action's handler whose value shown once ({@code once:}) goes to the person who gives the last approval, not to the requester: a
 * one-time password a second administrator approved. Its request may wait for approval although it shows a value once; when the approval runs it,
 * the value is kept for that approver alone, for a short while, until they take it ({@link ApprovedOnce}); nobody else ever sees it.
 */
public interface OnceToApprover {
}
