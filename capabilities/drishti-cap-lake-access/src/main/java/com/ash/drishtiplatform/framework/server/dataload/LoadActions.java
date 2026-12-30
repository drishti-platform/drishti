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
package com.ash.drishtiplatform.framework.server.dataload;

import com.ash.drishtiplatform.api.kernel.preview.ActionHandler;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.registry.ModuleManifest;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.lake.inbox.DataInbox;
import com.ash.drishtiplatform.lake.inbox.ReadyChecks;
import com.ash.drishtiplatform.lake.inbox.ReadyDesk;
import com.ash.drishtiplatform.lake.inbox.ReadyForm;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The handlers of the kernel's data-load actions ({@code loads-contracts.yaml}, KV-D1 section 6, "Data loads"): {@code loads.preview} (compute),
 * {@code loads.push} and {@code loads.run} (jobs). They go the way of Admin, Data loads, Upload and through the same methods: the file taken onto
 * the ready desk, its SHA-256 and rows computed there, the {@code .ready} built from the fields, then the route's own push (the checks again, the
 * data file first and its marker last, the audit line {@code dataload.push}) and, for {@code loads.run}, the route's own Load now
 * ({@code dataload.run}). An administrator only, as the routes. The file comes from {@code loads.file}; the loaders read it within their own
 * archive caps ({@code lake.archive.*}), and its entry names are never used as paths by these handlers (they never open it as an archive).
 */
@Configuration(proxyBeanMethods = false)
public class LoadActions {

    /** How often a job asks the desk whether the file is checked. */
    static final long POLL_MS = 250;

    /** What the three handlers share: the core's, the administrator rule, the form from the inputs. */
    abstract static class Load implements ActionHandler {
        final Entitlements entitlements;
        final Supplier<ReadyDesk> desk;
        private final String id;

        Load(String id, Entitlements entitlements, Supplier<ReadyDesk> desk) {
            this.id = id;
            this.entitlements = entitlements;
            this.desk = desk;
        }

        @Override
        public final String id() {
            return id;
        }

        @Override
        public final String owner() {
            return ModuleManifest.CORE;
        }

        @Override
        public List<String> subjects(Input in) {
            return List.of();
        }

        @Override
        public List<Problem> check(Principal who, Input in) {
            List<Problem> out = new ArrayList<>();
            if (!entitlements.isAdmin(who)) {
                out.add(Problem.of(null, "only an administrator loads data"));
                return out;
            }
            if (desk.get() == null) {
                out.add(Problem.of(null, "the data inbox is not set up on this server"));
                return out;
            }
            rules(who, in, out);
            return out;
        }

        void rules(Principal who, Input in, List<Problem> out) {
        }

        /** The ready form of the inputs: {@code item} the desk's file (null for a preview), {@code file} its name. */
        static ReadyForm form(String item, String file, Input in) {
            return new ReadyForm(item, file, in.text("table"), in.text("pack"), in.text("kind"), in.text("connector"), in.text("lake"),
                    in.get("business-date") == null ? null : String.valueOf(in.get("business-date")), in.text("mode"), in.bool("new-table"), in.text("key"),
                    null, in.bool("hold"), in.bool("ack-replace"));
        }

        /** What the form names, in words, for a summary. */
        static String target(Input in) {
            List<String> parts = new ArrayList<>();
            if (in.text("table") != null) {
                parts.add("table " + in.text("table"));
            }
            if (in.text("pack") != null) {
                parts.add("pack " + in.text("pack"));
            }
            if (in.text("kind") != null) {
                parts.add("kind " + in.text("kind"));
            }
            if (in.get("business-date") != null) {
                parts.add("for " + in.get("business-date"));
            }
            if (in.text("mode") != null) {
                parts.add("by " + in.text("mode"));
            }
            return parts.isEmpty() ? "as its name says" : String.join(", ", parts);
        }
    }

    // ------------------------------------------------------------------------------------------------------------ loads.preview

    /** {@code loads.preview}: the exact {@code .ready} of a file of this name and these fields, with each field's problem; nothing changes. */
    static final class Preview extends Load {
        Preview(Entitlements e, Supplier<ReadyDesk> desk) {
            super("loads.preview", e, desk);
        }

        @Override
        public String entity(Input in) {
            return in.text("name");
        }

        @Override
        public String summary(Principal who, Input in) {
            return "Preview the .ready of " + in.text("name") + ", " + target(in);
        }

        @Override
        public Outcome apply(Principal who, Input in, Run run) {
            try {
                ReadyChecks.Built b = desk.get().preview(form(null, in.text("name"), in), who.user());
                Map<String, Object> out = new LinkedHashMap<>();
                out.put("text", b.text());
                out.put("errors", b.errors());
                return Outcome.done(b.errors().isEmpty() ? "The .ready reads as shown" : b.errors().size() + " field(s) to fix", out);
            } catch (RuntimeException e) {
                return Outcome.refused(List.of(Problem.of("name", e.getMessage())));
            }
        }
    }

    // ------------------------------------------------------------------------------------------------------------ loads.push, loads.run

    /** {@code loads.push}: the file onto the desk, checked, then pushed with its {@code .ready} by the route's own push. */
    static class Push extends Load {
        final Supplier<DataInbox> inbox;
        final Supplier<ReadyController> ready;

        Push(String id, Entitlements e, Supplier<ReadyDesk> desk, Supplier<DataInbox> inbox, Supplier<ReadyController> ready) {
            super(id, e, desk);
            this.inbox = inbox;
            this.ready = ready;
        }

        @Override
        void rules(Principal who, Input in, List<Problem> out) {
            DataInbox i = inbox.get();
            if (i == null || !i.started() || ready.get() == null) {
                out.add(Problem.of(null, "the data inbox does not run on this server: load the file on the server that runs it (Admin, Engines, dataload)"));
            }
        }

        @Override
        public String summary(Principal who, Input in) {
            return "Push the file into the data inbox, " + target(in) + (Boolean.TRUE.equals(in.bool("hold")) ? ", held until released" : "");
        }

        @Override
        public Outcome apply(Principal who, Input in, Run run) {
            List<UploadedFile> files = in.files("file");
            if (files.isEmpty()) {
                return Outcome.refused(List.of(Problem.of("file", "no file was given")));
            }
            UploadedFile f = files.get(0);
            ReadyDesk d = desk.get();
            String user = who.user();
            run.step(1, steps(), "taking the file in");
            String item;
            try (InputStream body = Files.newInputStream(f.path())) {
                item = String.valueOf(d.receive(body, f.name(), f.bytes(), user).get("id"));
            } catch (IOException | RuntimeException e) {
                return Outcome.refused(List.of(Problem.of("file", e instanceof IOException ? "the file could not be read" : e.getMessage())));
            }
            run.step(2, steps(), "checking the file: its SHA-256 and rows");
            String why = checked(d, item, user, run);
            if (why != null) {
                discard(d, item, user);
                return Outcome.refused(List.of(Problem.of("file", why)));
            }
            run.step(3, steps(), "pushing the file and its .ready into the inbox");
            ReadyDesk.Pushed p;
            try {
                p = ready.get().push(form(item, f.name(), in), who);
            } catch (IOException | RuntimeException e) {
                discard(d, item, user);
                return Outcome.refused(List.of(Problem.of(null, e instanceof IOException ? "the file could not be pushed" : e.getMessage())));
            }
            return after(who, p, run);
        }

        int steps() {
            return 3;
        }

        Outcome after(Principal who, ReadyDesk.Pushed p, Run run) {
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("file", p.file());
            out.put("rows", p.rows());
            out.put("marker", p.marker());
            out.put("node", p.node());
            return Outcome.done("Pushed " + p.file() + " (" + p.rows() + " rows)" + (p.hold() ? ", held" : "")
                    + (p.nextCycleText() == null ? "" : "; " + p.nextCycleText()), out);
        }

        /** Waits for the desk's checks of the file; null when it is ready, else why not (failed, or stopped when asked). */
        static String checked(ReadyDesk d, String item, String user, Run run) {
            while (true) {
                Map<String, Object> s;
                try {
                    s = d.state(d.item(item, user));
                } catch (RuntimeException e) {
                    return e.getMessage();
                }
                String state = String.valueOf(s.get("state"));
                if ("ready".equals(state)) {
                    return null;
                }
                if ("failed".equals(state)) {
                    return "the file could not be checked: " + s.get("error");
                }
                if (run.cancelled()) {
                    return "stopped when asked, before anything was pushed";
                }
                try {
                    Thread.sleep(POLL_MS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return "interrupted before anything was pushed";
                }
            }
        }

        static void discard(ReadyDesk d, String item, String user) {
            try {
                d.discard(item, user);
            } catch (RuntimeException ignored) {
                // gone already (pushed, or swept by the desk)
            }
        }
    }

    /** {@code loads.run}: {@code loads.push}, then the route's own Load now (no cycle starts while one still loads: the file waits for the next). */
    static final class RunLoad extends Push {
        private final Supplier<DataLoadController> loads;

        RunLoad(Entitlements e, Supplier<ReadyDesk> desk, Supplier<DataInbox> inbox, Supplier<ReadyController> ready, Supplier<DataLoadController> loads) {
            super("loads.run", e, desk, inbox, ready);
            this.loads = loads;
        }

        @Override
        void rules(Principal who, Input in, List<Problem> out) {
            super.rules(who, in, out);
            if (out.isEmpty() && loads.get() == null) {
                out.add(Problem.of(null, "the data inbox does not run on this server"));
            }
        }

        @Override
        public String summary(Principal who, Input in) {
            return "Load the file into the lake, " + target(in) + (Boolean.TRUE.equals(in.bool("hold")) ? " (held until released)" : "");
        }

        @Override
        int steps() {
            return 4;
        }

        @Override
        Outcome after(Principal who, ReadyDesk.Pushed p, Run run) {
            run.step(4, 4, "starting a load cycle");
            Map<String, Object> started;
            try {
                started = loads.get().run(who);
            } catch (RuntimeException e) {
                started = Map.of("started", false, "skipped", e.getMessage());
            }
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("file", p.file());
            out.put("rows", p.rows());
            out.put("started", Boolean.TRUE.equals(started.get("started")));
            if (started.get("skipped") != null) {
                out.put("skipped", String.valueOf(started.get("skipped")));
            }
            return Outcome.done("Pushed " + p.file() + " (" + p.rows() + " rows); " + (Boolean.TRUE.equals(started.get("started")) ? "a load cycle started"
                    : "it loads at the next cycle (" + started.get("skipped") + ")"), out);
        }
    }

    // ------------------------------------------------------------------------------------------------------------ beans

    static <T> Supplier<T> lazy(ObjectProvider<T> p) {
        return p::getIfAvailable;
    }

    @Bean
    ActionHandler loadsPreviewHandler(Entitlements e, ObjectProvider<ReadyDesk> desk) {
        return new Preview(e, lazy(desk));
    }

    @Bean
    ActionHandler loadsPushHandler(Entitlements e, ObjectProvider<ReadyDesk> desk, ObjectProvider<DataInbox> inbox, ObjectProvider<ReadyController> ready) {
        return new Push("loads.push", e, lazy(desk), lazy(inbox), lazy(ready));
    }

    @Bean
    ActionHandler loadsRunHandler(Entitlements e, ObjectProvider<ReadyDesk> desk, ObjectProvider<DataInbox> inbox, ObjectProvider<ReadyController> ready,
            ObjectProvider<DataLoadController> loads) {
        return new RunLoad(e, lazy(desk), lazy(inbox), lazy(ready), lazy(loads));
    }
}
