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
package com.ash.drishtiplatform.framework.jobs;

/**
 * The operators' door to the node's scheduler: what the Jobs page, the CLI and the published actions do after their rights check (view =
 * operator, act = admin). Host only: a module never reaches it. Each action is one audit event (who, node, reason) and, where a run is
 * concerned, one journal row.
 */
public interface JobsAdmin {

    /**
     * Starts a run now (trigger {@code admin}) as the job's identity; {@code by} is recorded. Never retried, never caught up.
     *
     * @return the run's id; a refused start answers the id of a run journalled {@code refused}, with the words
     * @throws java.util.NoSuchElementException a job not registered
     */
    String runNow(String job, String by, String reason);

    /** Pauses the clock and event starts of a job (kept in the switches ledger; survives a restart). A running run goes on. */
    void pause(String job, String by, String reason);

    /** Resumes a paused job from its next fire on the clock (no catch-up for fires missed while paused). */
    void resume(String job, String by, String reason);

    /** Skips the next clock fire only (journalled {@code skipped}). */
    void skipNext(String job, String by, String reason);

    /** Asks a running run to stop, through the run layer's one cancel path. @return whether a run of that id was running */
    boolean cancel(String runId, String by, String reason);
}
