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

import com.ash.drishtiplatform.api.kernel.preview.ActionHandler;
import com.ash.drishtiplatform.api.kernel.preview.ReadContract;
import com.ash.drishtiplatform.api.kernel.preview.ReadProvider;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.registry.ModuleManifest;
import com.ash.drishtiplatform.framework.server.collab.ModuleNotices;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/**
 * The kernel's reads and handlers of the job and notice modes (KV-D1 D1-10, D1-12), declared in the kernel's contracts: the live reads
 * {@code kernel.job-runs} (the runs the reader sees) and {@code kernel.notices} (the reader's own notices of kinds they may read now), and the
 * actions {@code kernel.job-runs.cancel}, {@code kernel.notices.mark-read} and {@code kernel.notices.subscribe}. Each answers as the person;
 * a value is never put in a log or an audit line.
 */
final class GenUiKernelModes {

    private static final ObjectMapper JSON = new ObjectMapper();

    private GenUiKernelModes() {}

    /** {@code kernel.job-runs}: the runs the reader sees, as {@link GenUiJobs#rows} answers them. */
    static final class JobRuns implements ReadProvider {
        private final Supplier<GenUiJobs> jobs;

        JobRuns(Supplier<GenUiJobs> jobs) {
            this.jobs = jobs;
        }

        @Override
        public String id() {
            return "kernel.job-runs";
        }

        @Override
        public Page rows(Principal who, ReadContract read, Query q) {
            GenUiJobs j = jobs.get();
            if (j == null) {
                return new Page(List.of(), 0, "");
            }
            List<Map<String, Object>> rows = new ArrayList<>();
            for (Map<String, Object> r : j.rows(who, null, null, MAX_WINDOW)) {
                Map<String, Object> row = new LinkedHashMap<>();
                read.columns().keySet().forEach(c -> row.put(c, r.get(c)));
                rows.add(row);
            }
            if (q.sort().isEmpty()) {
                q = new Query(q.start(), q.size(), List.of(new Sort("started", true)), q.filters(), q.search());
            }
            return ReadWindow.window(rows, read, q, Set.of(), rows.size() + "-" + rows.hashCode());
        }
    }

    /** {@code kernel.notices}: the reader's own notices of kinds they may read now; {@code fields} as JSON text. */
    static final class Notices implements ReadProvider {
        private final ModuleNotices notices;

        Notices(ModuleNotices notices) {
            this.notices = notices;
        }

        @Override
        public String id() {
            return "kernel.notices";
        }

        @Override
        public Page rows(Principal who, ReadContract read, Query q) {
            List<Map<String, Object>> rows = new ArrayList<>();
            for (Map<String, Object> r : notices.rows(who, false, MAX_WINDOW, 0)) {
                Map<String, Object> row = new LinkedHashMap<>();
                for (String c : read.columns().keySet()) {
                    Object v = r.get(c);
                    if ("fields".equals(c)) {
                        try {
                            v = JSON.writeValueAsString(v == null ? Map.of() : v);
                        } catch (JsonProcessingException e) {
                            v = "{}";
                        }
                    }
                    row.put(c, v);
                }
                rows.add(row);
            }
            if (q.sort().isEmpty()) {
                q = new Query(q.start(), q.size(), List.of(new Sort("at", true)), q.filters(), q.search());
            }
            return ReadWindow.window(rows, read, q, Set.of("fields"), rows.size() + "-" + rows.hashCode());
        }
    }

    /** The handlers' common part: the core's, no subject other than the person, summary from the words. */
    abstract static class Core implements ActionHandler {
        @Override
        public String owner() {
            return ModuleManifest.CORE;
        }
    }

    /** {@code kernel.job-runs.cancel}: asks a run to stop (its starter, an administrator, or one of the contract's {@code cancel} roles). */
    static final class CancelRun extends Core {
        private final Supplier<GenUiJobs> jobs;

        CancelRun(Supplier<GenUiJobs> jobs) {
            this.jobs = jobs;
        }

        @Override
        public String id() {
            return "kernel.job-runs.cancel";
        }

        @Override
        public List<Problem> check(Principal who, Input input) {
            GenUiJobs j = jobs.get();
            String why = j == null ? "jobs are not available on this server" : j.cancelProblem(who, input.text("run"));
            return why == null ? List.of() : List.of(Problem.of("run", why));
        }

        @Override
        public String summary(Principal who, Input input) {
            return "Cancel the run " + input.text("run") + ". The work it has done is not undone; it stops at its next check.";
        }

        @Override
        public String entity(Input input) {
            return input.text("run");
        }

        @Override
        public Outcome apply(Principal who, Input input, Run run) {
            var r = jobs.get().cancelConfirmed(who, input.text("run"));
            return Outcome.done("The run was asked to stop (" + r.state() + ").");
        }
    }

    /** {@code kernel.notices.mark-read}: marks the person's own notices read (some by id, or all up to one). */
    static final class MarkRead extends Core {
        private final ModuleNotices notices;

        MarkRead(ModuleNotices notices) {
            this.notices = notices;
        }

        @Override
        public String id() {
            return "kernel.notices.mark-read";
        }

        @Override
        public List<Problem> check(Principal who, Input input) {
            if (input.list("ids").isEmpty() && input.text("up_to") == null) {
                return List.of(Problem.of("ids", "name the notices to mark read, or up-to"));
            }
            for (String id : input.list("ids")) {
                if (!id.matches("\\d{1,18}")) {
                    return List.of(Problem.of("ids", "a notice's id is a whole number"));
                }
            }
            String up = input.text("up_to");
            return up != null && !up.matches("\\d{1,18}") ? List.of(Problem.of("up_to", "a notice's id is a whole number")) : List.of();
        }

        @Override
        public String summary(Principal who, Input input) {
            return input.text("up_to") != null ? "Mark your notices read, up to this one" : "Mark " + input.list("ids").size() + " of your notices read";
        }

        @Override
        public String entity(Input input) {
            return null;
        }

        @Override
        public List<String> subjects(Input input) {
            return List.of();
        }

        @Override
        public Outcome apply(Principal who, Input input, Run run) {
            String up = input.text("up_to");
            int n = notices.markRead(who, input.list("ids").stream().map(Long::valueOf).toList(), up == null ? null : Long.valueOf(up));
            return Outcome.done(n + (n == 1 ? " notice" : " notices") + " marked read.");
        }
    }

    /** {@code kernel.notices.subscribe}: turns a kind of notice on or off for the person (user state, never page content). */
    static final class Subscribe extends Core {
        private final ModuleNotices notices;

        Subscribe(ModuleNotices notices) {
            this.notices = notices;
        }

        @Override
        public String id() {
            return "kernel.notices.subscribe";
        }

        @Override
        public List<Problem> check(Principal who, Input input) {
            String kind = input.text("kind");
            return kind == null || !notices.mayRead(who, kind) ? List.of(Problem.of("kind", "no such notice kind is offered to you")) : List.of();
        }

        @Override
        public String summary(Principal who, Input input) {
            return (Boolean.FALSE.equals(input.bool("on")) ? "Stop" : "Start") + " telling you of " + notices.title(input.text("kind"));
        }

        @Override
        public String entity(Input input) {
            return input.text("kind");
        }

        @Override
        public List<String> subjects(Input input) {
            return List.of();
        }

        @Override
        public Outcome apply(Principal who, Input input, Run run) {
            boolean on = !Boolean.FALSE.equals(input.bool("on"));
            List<String> off = notices.subscribe(who, input.text("kind"), on);
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("off", off.size());
            return Outcome.done(on ? "You will be told of these notices." : "You will not be told of these notices.", out);
        }
    }
}
