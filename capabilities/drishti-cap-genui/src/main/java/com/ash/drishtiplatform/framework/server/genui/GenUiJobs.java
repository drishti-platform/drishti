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
import com.ash.drishtiplatform.api.kernel.preview.ActionHandler;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.server.jobs.run.RunExecutor;
import com.ash.drishtiplatform.framework.server.jobs.run.RunRecord;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The job mode (KV-D1 D1-10, KG-2 fixes 1 to 6): a {@code job} action's start, its runs as the live read {@code kernel.job-runs}, and cancel.
 *
 * <p>A start is the pipeline of {@link GenUiServiceActions} (resolve, read, check, the confirmation for a job that changes, approval); then here:
 * refused on a node of a cluster whose data folder is not the shared one ({@code ACT-503}: the run journal and the uploads must be where every
 * node reads them), the {@code file} inputs resolved to the files and used once, the run handed to {@link RunExecutor} (the limits answer
 * {@code ACT-429}), the handles pinned against the sweep while the run lives. The run checks the starter's rights again when it leaves the queue
 * and runs the handler as the starter with the run's context (progress, cancel). A run is never repeated.
 *
 * <p>Who sees a run: its starter, an administrator, and a holder of one of the contract's {@code watch} or {@code cancel} roles; to anyone else it does not exist
 * ({@code ACT-404}). Who may cancel: its starter, an administrator, and a holder of one of the contract's {@code cancel} roles; one who may see it
 * but not cancel it is told so ({@code ACT-403}); a run that ended answers {@code ACT-409}. Cancel is a person's gesture: a confirmation token
 * first ({@link #confirmCancel}), then {@link #cancel}. One audit event per start, cancel and end; values never.
 */
final class GenUiJobs {

    private static final Logger LOG = LoggerFactory.getLogger(GenUiJobs.class);

    /** The id under which a cancel's confirmation is issued (one per run). */
    static final String CANCEL = "kernel.job-runs.cancel";

    private final RunExecutor executor;
    private final GenUiServiceActions services;
    private final GenUiUploads uploads;
    private final Supplier<List<GenUiActions.Declared>> declared;
    private final Supplier<String> clusterRefusal;
    private final GenUiConfirmations confirmations;
    private final GenUiAudit audit;
    private final GenUiServiceActions.People people;
    private final Predicate<Principal> admin;

    /**
     * @param clusterRefusal the words why this node may not run jobs (a cluster without the shared data folder), or null
     * @param admin          whether the person is an administrator
     */
    GenUiJobs(RunExecutor executor, GenUiServiceActions services, GenUiUploads uploads, Supplier<List<GenUiActions.Declared>> declared,
            Supplier<String> clusterRefusal, GenUiConfirmations confirmations, GenUiAudit audit, GenUiServiceActions.People people,
            Predicate<Principal> admin) {
        this.executor = executor;
        this.services = services;
        this.uploads = uploads;
        this.declared = declared;
        this.clusterRefusal = clusterRefusal;
        this.confirmations = confirmations;
        this.audit = audit;
        this.people = people;
        this.admin = admin;
    }

    /** The words why this node runs no job (a cluster without the shared data folder), or null. */
    String refusal() {
        return clusterRefusal.get();
    }

    // ------------------------------------------------------------------------------------------------------------ start

    /** Starts a run of the checked request as the person; answers the run's id. Refusals as {@link GenUiException} with their code. */
    String start(Principal p, GenUiServiceActions.Handled h, ActionHandler.Input in) {
        ActionContract a = h.contract();
        String why = clusterRefusal.get();
        if (why != null) {
            throw new GenUiException(503, "ACT-503", why);
        }
        ActionHandler.Input files = services.withFiles(p, a, in);   // ACT-423 for a dead or used handle, before anything starts
        ActionContract.Job job = a.job();
        Map<String, String> output = new LinkedHashMap<>();
        job.output().forEach((k, v) -> output.put(String.valueOf(k), String.valueOf(v)));
        String by = p.user();
        Supplier<String> recheck = () -> {
            Principal now = people.now(by);
            if (now == null) {
                return "the person who started it no longer exists";
            }
            return services.offered(now, h) ? null : "the person who started it may no longer use this action";
        };
        RunExecutor.Body body = run -> {
            Principal now = people.now(by);
            ActionHandler.Outcome o = h.handler().apply(now == null ? p : now, files, run);
            if (o.once() != null) {                                   // a job shows nothing once: the value is dropped, never logged
                LOG.error("GenUI job {}: its handler answered a value to be shown once; the value was dropped", a.id());
            }
            if (o.done()) {
                return RunExecutor.Result.done(o.words(), o.output());
            }
            return RunExecutor.Result.failed(o.problems().isEmpty() ? "the service refused it" : o.problems().get(0).message());
        };
        String id;
        try {
            id = executor.submit(new RunExecutor.Start(a.id(), by, in.names(), job.timeout(), output, recheck, body));
        } catch (RunExecutor.Refused e) {
            audit.actionWritten(p, "genui.job.start", a.id(), "module=" + h.declared().module() + " verdict=refused " + e.code());
            throw new GenUiException(status(e.code()), e.code(), e.getMessage());
        }
        List<String> handles = GenUiServiceActions.handles(a, in);
        if (!handles.isEmpty()) {
            uploads.consume(p, handles);
            uploads.pin(by, handles, id);
        }
        audit.actionWritten(p, "genui.job.start", a.id(), "module=" + h.declared().module() + " job=" + id + " inputs=" + String.join(",", in.names())
                + (handles.isEmpty() ? "" : " files=" + handles.size()) + " verdict=accepted");
        return id;
    }

    /** Whether a pin names a run that still needs its files (queued or running). */
    boolean stillNeeds(String runId) {
        return executor.journal().get(runId).map(r -> !r.finished()).orElse(false);
    }

    // ------------------------------------------------------------------------------------------------------------ kernel.job-runs

    private Optional<ActionContract> contract(String job) {
        for (GenUiActions.Declared d : declared.get()) {
            if (d.contract().id().equals(job)) {
                return Optional.of(d.contract());
            }
        }
        return Optional.empty();
    }

    /** Whether the person sees the run: its starter, an administrator, or one of the contract's {@code watch} or {@code cancel} roles. */
    boolean maySee(Principal p, RunRecord r) {
        if (p.user().equals(r.by()) || admin.test(p)) {
            return true;
        }
        return contract(r.job()).map(ActionContract::job).map(j -> (!j.watch().isEmpty() && GenUiServiceActions.holds(p, j.watch()))
                || (!j.cancel().isEmpty() && GenUiServiceActions.holds(p, j.cancel()))).orElse(false);
    }

    /** Whether the person may cancel the run: its starter, an administrator, or one of the contract's {@code cancel} roles. */
    boolean mayCancel(Principal p, RunRecord r) {
        if (p.user().equals(r.by()) || admin.test(p)) {
            return true;
        }
        return contract(r.job()).map(ActionContract::job).map(j -> !j.cancel().isEmpty() && GenUiServiceActions.holds(p, j.cancel())).orElse(false);
    }

    /**
     * The rows of {@code kernel.job-runs} the person sees, newest first: {@code id, action, by, state, step, of, percent, words, started, ended,
     * result, node}, plus {@code cancel} (whether this reader may cancel it). Filtered by {@code action} and {@code state} when given.
     */
    List<Map<String, Object>> rows(Principal p, String action, String state, int limit) {
        executor.journal().refresh();
        List<Map<String, Object>> out = new ArrayList<>();
        for (RunRecord r : executor.journal().list(r -> (action == null || action.equals(r.job())) && (state == null || state.equals(r.state())),
                Integer.MAX_VALUE)) {
            if (out.size() >= Math.max(1, Math.min(limit, 500))) {
                break;
            }
            if (maySee(p, r)) {
                Map<String, Object> row = new LinkedHashMap<>(r.row());
                row.put("cancel", !r.finished() && mayCancel(p, r));
                out.add(row);
            }
        }
        return out;
    }

    /** One run as the person sees it ({@code ACT-404} when they do not). */
    Map<String, Object> one(Principal p, String runId) {
        executor.journal().refresh();
        RunRecord r = executor.journal().get(runId).filter(x -> maySee(p, x)).orElseThrow(() -> new GenUiException(404, "ACT-404", "no such run"));
        Map<String, Object> row = new LinkedHashMap<>(r.row());
        row.put("cancel", !r.finished() && mayCancel(p, r));
        return row;
    }

    // ------------------------------------------------------------------------------------------------------------ cancel

    private RunRecord cancellable(Principal p, String runId) {
        executor.journal().refresh();
        RunRecord r = executor.journal().get(runId).filter(x -> maySee(p, x)).orElseThrow(() -> new GenUiException(404, "ACT-404", "no such run"));
        if (!mayCancel(p, r)) {
            throw new GenUiException(403, "ACT-403", "you may watch this run but not cancel it");
        }
        if (r.finished()) {
            throw new GenUiException(409, "ACT-409", "this run has ended (" + r.state() + "): there is nothing to cancel");
        }
        return r;
    }

    /** A cancel's confirmation: the server's words and a single-use token for this run, for a person. */
    Map<String, Object> confirmCancel(Principal p, String runId) {
        RunRecord r = cancellable(p, runId);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("action", CANCEL);
        out.put("ok", true);
        out.put("summary", "Cancel the run " + r.runId() + " of " + r.job() + (p.user().equals(r.by()) ? "" : ", started by " + r.by())
                + ". The work it has done is not undone; it stops at its next check.");
        out.put("token", confirmations.issue(p.user(), CANCEL, GenUiConfirmations.digest(CANCEL, Map.of("run", runId), "")));
        out.put("expires", GenUiConfirmations.TTL_SECONDS);
        return out;
    }

    /** Why the person may not cancel the run now, in words (null: they may); the contract {@code kernel.job-runs.cancel}'s check. */
    String cancelProblem(Principal p, String runId) {
        try {
            cancellable(p, runId);
            return null;
        } catch (GenUiException e) {
            return e.getMessage();
        }
    }

    /** The cancel of the contract {@code kernel.job-runs.cancel}, its confirmation already used by the pipeline. */
    RunRecord cancelConfirmed(Principal p, String runId) {
        RunRecord r = cancellable(p, runId);
        try {
            RunRecord now = executor.cancel(runId, p.user());
            audit.actionWritten(p, "genui.job.cancel", r.job(), "job=" + runId + " by=" + r.by() + " state=" + now.state());
            return now;
        } catch (RunExecutor.Refused e) {
            throw new GenUiException(status(e.code()), e.code(), e.getMessage());
        }
    }

    /** Asks a run to stop, with the person's token ({@code ACT-428} without one, {@code ACT-410} for a token that does not hold). */
    Map<String, Object> cancel(Principal p, String runId, String token) {
        RunRecord r = cancellable(p, runId);
        if (token == null || token.isBlank()) {
            throw new GenUiException(428, "ACT-428", "a cancel must be confirmed by a person: ask for its confirmation first");
        }
        GenUiConfirmations.Refusal refusal = confirmations.use(token, p.user(), CANCEL, GenUiConfirmations.digest(CANCEL, Map.of("run", runId), ""));
        if (refusal != GenUiConfirmations.Refusal.NONE) {
            throw new GenUiException(410, "ACT-410", "no such confirmation (unknown, used, expired, another person's or for another run)");
        }
        RunRecord now;
        try {
            now = executor.cancel(runId, p.user());
        } catch (RunExecutor.Refused e) {
            throw new GenUiException(status(e.code()), e.code(), e.getMessage());
        }
        audit.actionWritten(p, "genui.job.cancel", r.job(), "job=" + runId + " by=" + r.by() + " state=" + now.state());
        Map<String, Object> row = new LinkedHashMap<>(now.row());
        row.put("cancel", false);
        return row;
    }

    static int status(String code) {
        return switch (code) {
            case "ACT-404" -> 404;
            case "ACT-409" -> 409;
            case "ACT-429" -> 429;
            case "ACT-503" -> 503;
            default -> 422;
        };
    }
}
