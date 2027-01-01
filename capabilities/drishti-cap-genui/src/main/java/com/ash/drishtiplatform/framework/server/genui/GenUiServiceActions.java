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

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.kernel.preview.ActionContract;
import com.ash.drishtiplatform.api.kernel.preview.ActionHandler;
import com.ash.drishtiplatform.api.kernel.preview.ActionInput;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.server.edit.ChangeRequests;
import com.ash.drishtiplatform.rachana.view.FormAnswer;
import com.ash.drishtiplatform.rachana.view.ViewModel;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Service actions ({@code handler:} targets): the one pipeline that runs an {@link ActionHandler}, called only by
 * {@link GenUiActions} (the one class that runs an action). In order, for every mode:
 * <ol>
 *   <li>resolve the action, offered to this person (module open and theirs, one of {@code requires}, the handler installed): else {@code ACT-404};</li>
 *   <li>read the body against the declared inputs: an undeclared name is {@code ACT-400}, never ignored;</li>
 *   <li>types and limits ({@link ActionInput#problem}), each record addressed {@code records[i].field}: {@code ACT-422};</li>
 *   <li>{@link ActionHandler#check} as the person: {@code ACT-422};</li>
 *   <li>a {@code write}: the server's words ({@code confirm} + {@link ActionHandler#summary}) and a single-use token ({@link GenUiConfirmations});
 *       the change runs only when the token of that person, action and request comes back ({@code ACT-428} without, {@code ACT-410} when it is
 *       unknown, used, expired or another's);</li>
 *   <li>the approval policy: a request that waits is one entry of the approvals queue ({@link GenUiActionRequests}); one at a time per action and
 *       subject ({@code ACT-409});</li>
 *   <li>apply; 8. one audit event (names and verdicts, never a value); 9. the one {@link FormAnswer}.</li>
 * </ol>
 * Steps 1 to 4 run again at the submit and again when an approver decides, then with the requester's rights as they are then. A {@code compute}
 * action skips 5 and 6. A {@code secret} input reaches the handler's check and apply only: it is never in a log line, an audit event, an answer,
 * a dry run, a queue entry or a token's digest; a dry run that carries one is refused.
 */
final class GenUiServiceActions {

    private static final Logger LOG = LoggerFactory.getLogger(GenUiServiceActions.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Set<String> BODY = Set.of("input", "reason", "confirmation");
    private static final int REASON = 2000;

    /** One service action resolved against its handler. */
    record Handled(GenUiActions.Declared declared, ActionHandler handler) {
        ActionContract contract() {
            return declared.contract();
        }
    }

    /** The people whose rights a decision checks again: the requester as they are now, or null when they no longer exist. */
    interface People {
        Principal now(String user);
    }

    private final Function<String, Optional<ActionHandler>> handlers;
    private final java.util.function.BiPredicate<Principal, String> moduleOpen;
    private final GenUiActionRequests requests;
    private final GenUiConfirmations confirmations;
    private final GenUiAudit audit;
    private final People people;
    private final Set<String> said = ConcurrentHashMap.newKeySet();
    private final ApprovedOnce approvedOnce = new ApprovedOnce();

    /** @param moduleOpen the module is on, the person is entitled to it and it is active for them (the core is always open) */
    GenUiServiceActions(Function<String, Optional<ActionHandler>> handlers, java.util.function.BiPredicate<Principal, String> moduleOpen,
            GenUiActionRequests requests, GenUiConfirmations confirmations, GenUiAudit audit, People people) {
        this.handlers = handlers;
        this.moduleOpen = moduleOpen;
        this.requests = requests;
        this.confirmations = confirmations;
        this.audit = audit;
        this.people = people;
    }

    private volatile GenUiUploads uploads;
    private volatile GenUiJobs jobs;

    /** The upload mode: a {@code file} input's handles are checked at every read and resolved to files at apply. */
    void uploads(GenUiUploads u) {
        this.uploads = u;
    }

    /** The job mode: a {@code job} starts a run instead of applying now. */
    void jobs(GenUiJobs j) {
        this.jobs = j;
    }

    /** Whether a person confirms the action with the server's words and a token: a {@code write}, and a {@code job} that changes. */
    static boolean confirmed(ActionContract a) {
        return a.mode().equals("write") || (a.isJob() && a.job() != null && a.job().changes());
    }

    // ------------------------------------------------------------------------------------------------------------ the registry

    /**
     * The action with its handler, or empty (said once in the log) when no installed handler has the id, or the handler belongs to another
     * module ({@link ActionHandler#owner}): no manifest re-publishes another module's handler with its own rules.
     */
    Optional<Handled> resolve(GenUiActions.Declared d) {
        ActionContract a = d.contract();
        Optional<ActionHandler> h = handlers.apply(a.handler());
        if (h.isEmpty()) {
            once(a.id() + "|nohandler", "GenUI action {} of module {} is not offered: no installed handler {}", a.id(), d.module(), a.handler());
            return Optional.empty();
        }
        if (!d.module().equals(h.get().owner())) {
            once(a.id() + "|owner|" + d.module(), "GenUI action {} of module {} is not offered: the handler {} belongs to module {}", a.id(), d.module(),
                    a.handler(), h.get().owner());
            return Optional.empty();
        }
        return h.map(x -> new Handled(d, x));
    }

    /** Offered while the module is open to the person and they hold one of {@code requires}. */
    boolean offered(Principal p, Handled h) {
        ActionContract a = h.contract();
        if (a.isJob() && (jobs == null || jobs.refusal() != null)) {
            return false;                                           // a job is offered only where runs can be kept for every node
        }
        return moduleOpen.test(p, h.declared().module()) && holds(p, a.requires());
    }

    /** The approvals this site asks for: the contract's, as the handler's site setting may lower it. */
    int approval(Handled h) {
        int n = h.handler().approval(h.contract().approval());
        return Math.max(0, Math.min(2, n));
    }

    /** One offered service action as {@code describe_actions} answers it: names, words and the input's shape; never a value. */
    Map<String, Object> describe(Handled h) {
        ActionContract a = h.contract();
        int approval = approval(h);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", a.id());
        m.put("module", h.declared().module());
        m.put("title", a.title());
        if (!a.about().isEmpty()) {
            m.put("about", a.about());
        }
        m.put("mode", a.mode());
        m.put("target", "service");
        m.put("approval", ActionContract.APPROVALS.get(approval));
        m.put("four_eyes", approval > 0);
        m.put("confirm", a.confirm());
        m.put("requires", a.requires());
        if (approval > 0) {
            m.put("approve_requires", a.approveRequires());
        }
        List<Map<String, Object>> input = new ArrayList<>();
        a.inputs().values().forEach(i -> input.add(input(i)));
        m.put("input", input);
        m.put("dry_run", "/api/v1/genui/actions/" + a.id() + "/dry-run");
        if (a.mode().equals("write")) {
            m.put("confirmation", "/api/v1/genui/actions/" + a.id() + "/confirm");
        }
        if (a.showsOnce()) {
            m.put("once", true);                                      // that it shows a value once: never the value
        }
        return m;
    }

    /**
     * An action that shows a value once may not wait for approval (a waiting request would show it to nobody): a handler or a site policy that
     * raises its approval above none refuses it before anything runs.
     */
    private void onceNeedsNoApproval(Handled h, int approval) {
        ActionContract a = h.contract();
        if (a.showsOnce() && approval > 0 && !(h.handler() instanceof OnceToApprover)) {
            throw new GenUiException(503, "ACT-503", "this action shows a value once and cannot wait for approval: it is not available on this server");
        }
    }

    /**
     * A value a handler answered to be shown once, kept only when the contract declares {@code once:} and the action is a write run now; any
     * other value is dropped, with one log line that names the action (never the value). Answers the value or null; {@code dropped[0]} tells.
     */
    private static String onceOf(ActionContract a, ActionHandler.Outcome o, boolean[] dropped) {
        if (o.once() == null) {
            return null;
        }
        if (a.showsOnce() && a.mode().equals("write")) {
            return o.once();
        }
        dropped[0] = true;
        LOG.error("GenUI action {}: its handler answered a value to be shown once, which the contract does not declare; the value was dropped",
                a.id());
        return null;
    }

    private static Map<String, Object> input(ActionInput i) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", i.name());
        m.put("type", i.type());
        m.put("required", i.required());
        if (!i.values().isEmpty()) {
            m.put("options", i.values());
        }
        if (i.valuesFrom() != null) {
            m.put("values_from", i.valuesFrom());
        }
        if (i.min() != null) {
            m.put("min", i.min());
        }
        if (i.max() != null) {
            m.put("max", i.max());
        }
        if (i.maxLength() != null) {
            m.put("max_length", i.maxLength());
        }
        if (!i.of().isEmpty()) {
            List<Map<String, Object>> of = new ArrayList<>();
            i.of().values().forEach(f -> of.add(input(f)));
            m.put("of", of);
        }
        if (!i.doc().isEmpty()) {
            m.put("about", i.doc());
        }
        return m;
    }

    /**
     * The action as the Rachana write contract {@code checkApp} reads, or null when level 1.12 has no shape for it: a {@code compute} action, or
     * one with a {@code records} or {@code file} input (no 1.12 page can call it). A {@code secret} input is handed as {@code text}: the server
     * keeps every rule of a secret.
     */
    static com.ash.drishtiplatform.rachana.app.ActionContracts.Contract rachanaContract(ActionContract a, int approval) {
        if (!a.mode().equals("write") || a.takes("records") || a.takes("file")) {
            return null;
        }
        Map<String, com.ash.drishtiplatform.rachana.app.ActionContracts.Input> input = new LinkedHashMap<>();
        for (ActionInput i : a.inputs().values()) {
            String type = i.secret() ? "text" : i.type();
            input.put(i.name(), new com.ash.drishtiplatform.rachana.app.ActionContracts.Input(type, i.required(), i.values().isEmpty() ? null : i.values(),
                    i.min() == null ? null : i.min().doubleValue(), i.max() == null || !List.of("integer", "number").contains(i.type()) ? null : i.max().doubleValue()));
        }
        return new com.ash.drishtiplatform.rachana.app.ActionContracts.Contract(a.id(), "write", a.title(), input, null, null, null, a.confirm(),
                approval > 0 ? "four-eyes" : "none");
    }

    /**
     * Why the code layer's bridge may not run this action, or null. A service write is confirmed on the page with the server's own words and
     * token, which the bridge cannot give; contract 1.0 gives code no secret, file or records input, and no job or upload. A compute may run.
     */
    static String bridgeRefusal(ActionContract a) {
        if (!a.serviceAction()) {
            return null;
        }
        if (a.takes("secret") || a.takes("file") || a.takes("records")) {
            return "a code panel gives no secret, file or records input (contract 1.0)";
        }
        if (a.mode().equals("write")) {
            return "a service action is confirmed on the page, not from a code panel";
        }
        return a.mode().equals("compute") ? null : "a code panel starts no " + a.mode();
    }

    // ------------------------------------------------------------------------------------------------------------ calls

    /** A request read against the declaration: the handler's input, the problems found, the names given. */
    private record Call(ActionHandler.Input input, List<FormAnswer.FormProblem> problems, String reason, String token) {
        boolean ok() {
            return problems.stream().noneMatch(GenUiServiceActions::error);
        }
    }

    /** Steps 2 and 3: the body against the declared inputs, types and limits. {@code dry}: a secret value is refused, a missing one not checked. */
    private Call read(Principal p, ActionContract a, JsonNode body, boolean dry) {
        if (body == null || !body.isObject()) {
            throw new GenUiException(400, "ACT-400", "an action call is {input: {name: value}, reason?, confirmation?}");
        }
        List<FormAnswer.FormProblem> problems = new ArrayList<>();
        List<String> unknown = new ArrayList<>();
        body.fieldNames().forEachRemaining(k -> {
            if (!BODY.contains(k)) {
                unknown.add(k);
            }
        });
        JsonNode in = body.path("input");
        if (!in.isMissingNode() && !in.isObject()) {
            throw new GenUiException(400, "ACT-400", "input is a mapping {name: value}");
        }
        if (in.isObject()) {
            in.fieldNames().forEachRemaining(k -> {
                if (!a.inputs().containsKey(k)) {
                    unknown.add("input." + k);
                }
            });
        }
        if (!unknown.isEmpty()) {
            throw new GenUiException(400, "ACT-400", "the request names " + String.join(", ", unknown) + ", which this action does not take (it takes "
                    + String.join(", ", a.inputs().keySet()) + ")");
        }
        Map<String, Object> values = new LinkedHashMap<>();
        Set<String> secrets = new HashSet<>(a.secretInputs());
        for (ActionInput i : a.inputs().values()) {
            Object v = in.isObject() && in.has(i.name()) ? value(in.get(i.name())) : null;
            if (i.secret() && dry) {
                if (v != null) {
                    problems.add(new FormAnswer.FormProblem(i.name(), "a dry run takes no secret: it is not checked", "error"));
                }
                continue;
            }
            String why = i.problem(v);
            if (why != null) {
                problems.add(new FormAnswer.FormProblem(i.name(), why, "error"));
            } else {
                for (String[] rp : i.recordProblems(v)) {
                    problems.add(new FormAnswer.FormProblem(rp[0], rp[1], "error"));
                }
            }
            values.put(i.name(), v);
        }
        if (!dry && problems.isEmpty()) {
            files(p, a, values);
        }
        String reason = body.path("reason").isTextual() ? body.path("reason").asText() : "";
        if (reason.length() > REASON) {
            problems.add(new FormAnswer.FormProblem(null, "the reason is at most " + REASON + " characters", "error"));
        }
        String token = body.path("confirmation").isTextual() ? body.path("confirmation").asText() : null;
        return new Call(new ActionHandler.Input(values, secrets), problems, reason, token);
    }

    /**
     * Each {@code file} input's handles checked for the person: theirs, for one of the input's {@code from} contracts, alive and unused; else
     * {@code ACT-423} with one set of words for every case. The handles stay in the input (the confirmation's digest and a waiting request name
     * them); the handler is handed the files at apply ({@link #withFiles}).
     */
    private void files(Principal p, ActionContract a, Map<String, Object> values) {
        for (ActionInput i : a.inputs().values()) {
            Object v = values.get(i.name());
            if (!"file".equals(i.type()) || v == null) {
                continue;
            }
            GenUiUploads u = uploads;
            if (p == null) {
                continue;                                           // a kept request's subjects: no person to check for
            }
            if (u == null) {
                throw new GenUiException(503, "ACT-503", "uploads are not available on this server");
            }
            try {
                u.resolve(p, i, v);
            } catch (com.ash.drishtiplatform.framework.common.sources.ContractUploads.Refused e) {
                throw new GenUiException(423, "ACT-423", e.getMessage());
            }
        }
    }

    /** The input with each {@code file} value replaced by the files it names (the handler's view), for the person. */
    ActionHandler.Input withFiles(Principal p, ActionContract a, ActionHandler.Input in) {
        GenUiUploads u = uploads;
        if (u == null || a.inputs().values().stream().noneMatch(i -> "file".equals(i.type()))) {
            return in;
        }
        Map<String, Object> values = new LinkedHashMap<>();
        in.names().forEach(n -> values.put(n, in.get(n)));
        for (ActionInput i : a.inputs().values()) {
            if ("file".equals(i.type()) && values.get(i.name()) != null) {
                try {
                    values.put(i.name(), u.resolve(p, i, values.get(i.name())));
                } catch (com.ash.drishtiplatform.framework.common.sources.ContractUploads.Refused e) {
                    throw new GenUiException(423, "ACT-423", e.getMessage());
                }
            }
        }
        return new ActionHandler.Input(values, new HashSet<>(a.secretInputs()));
    }

    /** The handles every {@code file} input of the request names. */
    static List<String> handles(ActionContract a, ActionHandler.Input in) {
        List<String> out = new ArrayList<>();
        for (ActionInput i : a.inputs().values()) {
            if ("file".equals(i.type())) {
                out.addAll(GenUiUploads.handles(in.get(i.name())));
            }
        }
        return out;
    }

    /** The first successful apply or job start uses the handles (every later use is {@code ACT-423}). */
    void used(Principal p, ActionContract a, ActionHandler.Input in) {
        GenUiUploads u = uploads;
        List<String> hs = handles(a, in);
        if (u != null && !hs.isEmpty()) {
            u.consume(p, hs);
        }
    }

    /** Step 4: the handler's checks as the person, added to the call's problems (only when steps 2 and 3 passed). */
    private void check(Principal p, Handled h, Call c) {
        if (!c.ok()) {
            return;
        }
        try {
            for (ActionHandler.Problem pr : h.handler().check(p, c.input())) {
                c.problems().add(new FormAnswer.FormProblem(pr.field(), pr.message(), "error"));
            }
        } catch (DrishtiException e) {
            c.problems().add(new FormAnswer.FormProblem(null, e.getMessage(), "error"));
        }
    }

    /**
     * Every check, as the person, and nothing run: {@code {action, dry_run: true, ok, problems[], confirm, summary?, secret?}}; {@code secret}
     * says {@code not-checked} when the action takes one. Answers no stored value.
     */
    Map<String, Object> dryRun(Principal p, Handled h, JsonNode body) {
        ActionContract a = h.contract();
        Call c = read(p, a, body, true);
        check(p, h, c);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("action", a.id());
        out.put("dry_run", true);
        out.put("ok", c.ok());
        out.put("problems", c.problems().stream().map(GenUiServiceActions::problem).toList());
        out.put("confirm", a.confirm());
        if (!a.secretInputs().isEmpty()) {
            out.put("secret", "not-checked");
        }
        out.put("approval", ActionContract.APPROVALS.get(approval(h)));
        audit.actions(p, "genui.action.dry-run", a.id(), detail(h, c, c.ok() ? "ok" : "refused"));
        return out;
    }

    /** A driven session's call: the contract's checks only (steps 2 and 3), never the handler, never a run. */
    Map<String, Object> drivenCall(Principal p, Handled h, JsonNode body) {
        ActionContract a = h.contract();
        Call c = read(p, a, body, true);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("action", a.id());
        out.put("dry_run", true);
        out.put("driven", true);
        out.put("ok", c.ok());
        out.put("problems", c.problems().stream().map(GenUiServiceActions::problem).toList());
        out.put("fields", c.input().names());
        out.put("confirm", a.confirm());
        audit.actions(p, "genui.action.driven", a.id(), detail(h, c, c.ok() ? "ok" : "refused"));
        return out;
    }

    /**
     * Step 5 for a person: every check, then the server's words and a single-use token for exactly this request. Answers
     * {@code {action, ok, problems[], confirm, summary, token, expires, approval}} (no token when a check fails).
     */
    Map<String, Object> confirm(Principal p, Handled h, JsonNode body) {
        ActionContract a = h.contract();
        if (!confirmed(a)) {
            throw new GenUiException(400, "ACT-400", "a " + a.mode() + " action is not confirmed: it changes nothing");
        }
        Call c = read(p, a, body, false);
        check(p, h, c);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("action", a.id());
        out.put("ok", c.ok());
        out.put("problems", c.problems().stream().map(GenUiServiceActions::problem).toList());
        out.put("confirm", a.confirm());
        int approval = approval(h);
        onceNeedsNoApproval(h, approval);
        out.put("approval", ActionContract.APPROVALS.get(approval));
        if (c.ok()) {
            out.put("summary", h.handler().summary(p, c.input()));
            out.put("token", confirmations.issue(p.user(), a.id(), GenUiConfirmations.digest(a.id(), c.input().plain(), c.reason())));
            out.put("expires", GenUiConfirmations.TTL_SECONDS);
        }
        audit.actions(p, "genui.action.confirm", a.id(), detail(h, c, c.ok() ? "asked" : "refused"));
        return out;
    }

    /**
     * The run a person confirmed: steps 1 to 4 again, the token used once, then the approval policy (a request that waits) or the handler.
     * Answers {@code {action, code?, answer: FormAnswer, changes[]}}: {@code sent} with one effect ({@code {do: action, action, state: done |
     * awaiting, request?}}), or {@code refused} with the problems and nothing run. A write whose handler made a value the person sees once (a new
     * API token's text, {@code ActionHandler.Outcome.shownOnce}) and whose contract declares {@code once:} carries it as {@code once: {label,
     * value}}, beside the answer and never inside it; the audit says only that something was shown once ({@code shown-once}), or that a value
     * the contract does not declare was dropped ({@code once-dropped}).
     */
    Map<String, Object> submit(Principal p, Handled h, JsonNode body) {
        ActionContract a = h.contract();
        Call c = read(p, a, body, false);
        check(p, h, c);
        int approval = approval(h);
        onceNeedsNoApproval(h, approval);
        String verdict;
        List<Map<String, Object>> effects = new ArrayList<>();
        String code = null;
        String jobId = null;
        String once = null;
        boolean[] onceDropped = {false};
        if (c.ok() && confirmed(a)) {
            if (c.token() == null || c.token().isBlank()) {
                audit.actionWritten(p, "genui.action.submit", a.id(), detail(h, c, "refused ACT-428"));
                throw new GenUiException(428, "ACT-428", "this action must be confirmed by a person: ask for its confirmation first");
            }
            GenUiConfirmations.Refusal r = confirmations.use(c.token(), p.user(), a.id(), GenUiConfirmations.digest(a.id(), c.input().plain(), c.reason()));
            if (r != GenUiConfirmations.Refusal.NONE) {
                audit.actionWritten(p, "genui.action.submit", a.id(), detail(h, c, "refused ACT-410 " + r.name().toLowerCase(java.util.Locale.ROOT)));
                throw new GenUiException(410, "ACT-410", switch (r) {
                    case EXPIRED -> "this confirmation has expired: ask again";
                    case ANOTHER_REQUEST -> "this confirmation is for another request: ask again for this one";
                    default -> "no such confirmation (unknown, used, expired or another person's)";
                });
            }
        }
        if (!c.ok()) {
            code = "ACT-422";
            verdict = "refused";
        } else if (confirmed(a) && approval > 0) {
            String entity = h.handler().entity(c.input());
            List<String> subjects = lower(h.handler().subjects(c.input()));
            String busy;
            String id = null;
            synchronized (filing) {                                   // the look and the filing in one step (this node; see filing)
                busy = waitingFor(h, subjects);
                if (busy == null) {
                    id = requests.add(a.id(), a.handler(), h.declared().module(), entity, subjects, c.input().plain(), c.reason(), p.user(), approval);
                }
            }
            if (busy != null) {
                code = "ACT-409";
                c.problems().add(new FormAnswer.FormProblem(null, "a request for " + busy + " is already waiting for approval", "error"));
                verdict = "refused";
            } else {
                Map<String, Object> e = effect(a, "awaiting");
                e.put("request", id);
                effects.add(e);
                verdict = "awaiting " + id + " needs=" + approval + policy(h);
            }
        } else {
            Ran ran = a.isJob() ? start(p, h, c.input()) : run(p, h, c.input());
            ActionHandler.Outcome o = ran.outcome();
            if (o.done() && a.isJob()) {
                Map<String, Object> e = effect(a, "running");
                e.put("job", o.words());                              // the answer is {job: <id>} and nothing else
                effects.add(e);
                jobId = o.words();
                verdict = "started job=" + o.words() + policy(h);
            } else if (o.done()) {
                Map<String, Object> e = effect(a, "done");
                if (!o.words().isEmpty()) {
                    e.put("words", o.words());
                }
                if (!o.output().isEmpty()) {
                    e.put("output", o.output());
                }
                effects.add(e);
                once = onceOf(a, o, onceDropped);                     // shown once to the person: never in the changes, the answer or the audit
                verdict = "done" + policy(h);
            } else {
                o.problems().forEach(pr -> c.problems().add(new FormAnswer.FormProblem(pr.field(), pr.message(), "error")));
                code = ran.code() == null ? "ACT-422" : ran.code();
                verdict = ran.failed() ? "failed" : "refused";
            }
        }
        FormAnswer core = FormAnswer.of("submit", c.problems(), effects);
        FormAnswer answer = core.withHost(words(core, effects), null);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("action", a.id());
        if (code != null) {
            out.put("code", code);
        }
        if (jobId != null) {
            out.put("job", jobId);
        }
        out.put("answer", plain(answer));
        out.put("changes", effects);
        if (once != null) {
            Map<String, Object> shown = new LinkedHashMap<>();
            shown.put("label", a.once());
            shown.put("value", once);
            out.put("once", shown);
        }
        audit.actionWritten(p, "genui.action.submit", a.id(), detail(h, c, verdict + (once != null ? " shown-once" : onceDropped[0] ? " once-dropped" : "")));
        return out;
    }

    /** The values approvals made for their approvers ({@link OnceToApprover}). */
    ApprovedOnce approvedOnce() {
        return approvedOnce;
    }

    /**
     * Held while a request is looked for and filed, so two submits naming one user cannot both wait. Per node: two nodes filing for one user at
     * the same instant can still both file (accepted for now; the identity database's lock comes with the cross-node confirmation store).
     */
    private final Object filing = new Object();

    private static List<String> lower(List<String> names) {
        return names.stream().map(n -> n.strip().toLowerCase(java.util.Locale.ROOT)).distinct().toList();
    }

    /** What a handler's apply came to: its outcome, and whether it failed (threw something other than the service's refusal). */
    private record Ran(ActionHandler.Outcome outcome, boolean failed, String code) {
        Ran(ActionHandler.Outcome outcome, boolean failed) {
            this(outcome, failed, null);
        }
    }

    /**
     * The handler's apply, never throwing: the service's refusal is a refusal; anything else is a failure, answered honestly and logged with the
     * exception's class only (a message could carry an input), so the caller always writes its one audit line.
     */
    private Ran run(Principal p, Handled h, ActionHandler.Input in) {
        try {
            ActionHandler.Outcome o = h.handler().apply(p, withFiles(p, h.contract(), in), ActionHandler.Run.NONE);
            if (o.done()) {
                used(p, h.contract(), in);
            }
            return new Ran(o, false);
        } catch (GenUiException e) {
            return new Ran(ActionHandler.Outcome.refused(List.of(ActionHandler.Problem.of(null, e.getMessage()))), false, e.code());
        } catch (DrishtiException e) {
            return new Ran(ActionHandler.Outcome.refused(List.of(ActionHandler.Problem.of(null, e.getMessage()))), false);
        } catch (RuntimeException e) {
            LOG.error("GenUI action {} failed in handler {} ({}); the change may be partly made", h.contract().id(), h.contract().handler(),
                    e.getClass().getName());
            return new Ran(ActionHandler.Outcome.refused(List.of(ActionHandler.Problem.of(null,
                    "the service failed while making the change; it may be partly made: an administrator can see the server log"))), true);
        }
    }

    /**
     * A job's start: the run accepted by {@link GenUiJobs}, its id as the outcome's words; a refusal (the limits, a cluster without the
     * shared folder, a used handle) is a refusal with nothing started.
     */
    private Ran start(Principal p, Handled h, ActionHandler.Input in) {
        GenUiJobs j = jobs;
        if (j == null) {
            return new Ran(ActionHandler.Outcome.refused(List.of(ActionHandler.Problem.of(null, "jobs are not available on this server"))), false);
        }
        try {
            return new Ran(ActionHandler.Outcome.done(j.start(p, h, in)), false);
        } catch (GenUiException e) {
            return new Ran(ActionHandler.Outcome.refused(List.of(ActionHandler.Problem.of(null, e.getMessage()))), false, e.code());
        }
    }

    /**
     * A subject of this request already named by a waiting request of the same module's actions (one access change at a time per user, a
     * batch's every user included), or null. Read from the subjects kept with each request.
     */
    private String waitingFor(Handled h, List<String> subjects) {
        if (subjects.isEmpty()) {
            return null;
        }
        for (GenUiActionRequests.Request w : requests.list(ChangeRequests.AWAITING, null, null, 1_000)) {
            if (h.declared().module().equals(w.module())) {
                for (String s : w.subjects()) {
                    if (subjects.contains(s)) {
                        return s;
                    }
                }
            }
        }
        return null;
    }

    // ------------------------------------------------------------------------------------------------------------ decisions

    /** The action a waiting or decided request names ({@code ACT-404} when there is no such request). */
    String requestAction(String id) {
        return requests.get(id).map(GenUiActionRequests.Request::action).orElseThrow(() -> new GenUiException(404, "ACT-404", "no such request"));
    }

    /**
     * An approver's decision on a waiting request ({@code approve}, {@code reject} with a reason, {@code withdraw} by the requester or an
     * administrator). Approving: never the requester ({@code ACT-412}, no policy lowers it), one of {@code approve-requires}; then steps 2 to 4
     * again with the requester's rights as they are now (a request that no longer holds is refused and closed: {@code ACT-409}); the last approval
     * needed runs the handler as the requester. Answers the request as it now stands.
     */
    GenUiActionRequests.Request decide(Principal p, String id, String action, String comment, Optional<Handled> handled, boolean admin) {
        GenUiActionRequests.Request r = requests.get(id).orElseThrow(() -> new GenUiException(404, "ACT-404", "no such request"));
        if (!r.waiting()) {
            throw new GenUiException(409, "ACT-409", "this request is " + r.state() + ", not waiting");
        }
        switch (action) {
            case "withdraw" -> {
                if (!r.by().equals(p.user()) && !admin) {
                    throw new GenUiException(404, "ACT-404", "no such request");
                }
                closed(requests.decide(id, ChangeRequests.WITHDRAWN, p.user(), "withdrawn"));
                audit.actionWritten(p, "genui.action.withdraw", r.action(), "request=" + id + " module=" + r.module() + " record=" + r.entity());
            }
            case "reject", "approve" -> {
                if (r.by().equals(p.user())) {
                    audit.actionWritten(p, "genui.action.self-approval-refused", r.action(), "request=" + id);
                    throw new GenUiException(403, "ACT-412", "the approver cannot be the requester");
                }
                Handled h = handled.orElseThrow(() -> new GenUiException(503, "ACT-503", "the action's module or handler is not available"));
                if (!holds(p, h.contract().approveRequires())) {
                    throw new GenUiException(404, "ACT-404", "no such request");      // a request one may not decide is absent
                }
                if (action.equals("approve") && subjects(h, r).contains(p.user().strip().toLowerCase(java.util.Locale.ROOT))) {
                    audit.actionWritten(p, "genui.action.subject-approval-refused", r.action(), "request=" + id);
                    throw new GenUiException(403, "ACT-412", "the approver cannot be a person the request changes");
                }
                if (action.equals("reject")) {
                    if (comment == null || comment.isBlank()) {
                        throw new GenUiException(422, "ACT-422", "say why it is rejected");
                    }
                    closed(requests.decide(id, ChangeRequests.REJECTED, p.user(), comment));
                    audit.actionWritten(p, "genui.action.reject", r.action(), "request=" + id + " module=" + r.module() + " record=" + r.entity());
                } else {
                    approve(p, r, h, comment);
                }
            }
            default -> throw new GenUiException(400, "ACT-400", "a request is approved, rejected or withdrawn");
        }
        return requests.get(id).orElseThrow();
    }

    /** Everyone a kept request changes, by its handler (its subject at least). */
    private List<String> subjects(Handled h, GenUiActionRequests.Request r) {
        List<String> out = new ArrayList<>(r.subjects());
        if (r.entity() != null) {
            out.add(r.entity());
        }
        try {
            out.addAll(h.handler().subjects(read(null, h.contract(), JSON.valueToTree(Map.of("input", r.input())), false).input()));
        } catch (RuntimeException e) {
            // a kept request the contract no longer reads: its subject alone (and it will be closed as stale)
        }
        return lower(out);
    }

    private void approve(Principal approver, GenUiActionRequests.Request r, Handled h, String note) {
        Principal requester = people.now(r.by());
        String stale = null;
        if (requester == null) {
            stale = "the requester no longer exists";
        } else if (!offered(requester, h)) {
            stale = "the requester may no longer use this action";
        } else {
            Call c = read(requester, h.contract(), JSON.valueToTree(Map.of("input", r.input(), "reason", r.reason() == null ? "" : r.reason())), false);
            check(requester, h, c);
            if (!c.ok()) {
                stale = c.problems().stream().map(FormAnswer.FormProblem::message).findFirst().orElse("it no longer holds");
            }
        }
        if (stale != null) {
            requests.decide(r.id(), ChangeRequests.REJECTED, approver.user(), "no longer valid: " + stale);
            audit.actionWritten(approver, "genui.action.approve", r.action(), "request=" + r.id() + " verdict=stale");
            throw new GenUiException(409, "ACT-409", "this request no longer holds (" + stale + "): it is closed");
        }
        if (r.approvals().stream().anyMatch(x -> x.by().equals(approver.user()))) {
            throw new GenUiException(409, "ACT-409", "you have approved this request already: it needs another approver");
        }
        GenUiActionRequests.Request now = requests.approve(r.id(), approver.user(), note).orElseThrow();
        String verdict = now.approvals().size() + " of " + now.needed();
        String notApplied = null;
        if (ChangeRequests.APPROVED.equals(now.state())) {
            Call c = read(requester, h.contract(), JSON.valueToTree(Map.of("input", r.input())), false);
            Ran ran = h.contract().isJob() ? start(requester, h, c.input()) : run(requester, h, c.input());
            if (ran.outcome().done()) {
                verdict += " done";
                if (ran.outcome().once() != null && h.handler() instanceof OnceToApprover && h.contract().showsOnce()) {
                    approvedOnce.put(approver.user(), r.action(), r.entity(), ran.outcome().once());   // for this approver alone, taken once
                    verdict += " shown-once-to-approver";
                } else if (ran.outcome().once() != null) {            // an approved request shows nothing to anybody else: the value is dropped
                    LOG.error("GenUI action {}: its handler answered a value to be shown once after an approval; the value was dropped", r.action());
                    verdict += " once-dropped";
                }
            } else {
                notApplied = ran.outcome().problems().stream().map(ActionHandler.Problem::message).findFirst().orElse("the service refused it");
                verdict += ran.failed() ? " failed at apply" : " refused at apply";
                requests.notApplied(r.id(), "approved, not applied: " + notApplied);   // the truth stays on the request
            }
        }
        audit.actionWritten(approver, "genui.action.approve", r.action(), "request=" + r.id() + " module=" + r.module() + " record=" + r.entity()
                + " requester=" + r.by() + " verdict=" + verdict);
        if (notApplied != null) {
            throw new GenUiException(409, "ACT-409", "approved, but not applied: " + notApplied);
        }
    }

    private static void closed(boolean ok) {
        if (!ok) {
            throw new GenUiException(409, "ACT-409", "this request is no longer waiting");
        }
    }

    // ------------------------------------------------------------------------------------------------------------ words

    private static Map<String, Object> effect(ActionContract a, String state) {
        Map<String, Object> e = new LinkedHashMap<>();
        e.put("do", "action");
        e.put("action", a.id());
        e.put("state", state);
        return e;
    }

    private static ViewModel.Notice words(FormAnswer a, List<Map<String, Object>> effects) {
        if (!"sent".equals(a.outcome())) {
            return new ViewModel.Notice("action-refused", "Not done: put right what the answer says.", "bad");
        }
        boolean waits = effects.stream().anyMatch(e -> "awaiting".equals(e.get("state")));
        if (waits) {
            return new ViewModel.Notice("action-awaiting", "Sent: it waits for approval by another person.", "ok");
        }
        Object w = effects.isEmpty() ? null : effects.get(0).get("words");
        return new ViewModel.Notice("action-done", w == null ? "Done." : String.valueOf(w), "ok");
    }

    private String policy(Handled h) {
        String s = h.handler().approvalSetting();
        if (s == null || approval(h) == h.contract().approval()) {
            return "";
        }
        return " approval=" + ActionContract.APPROVALS.get(approval(h)) + (s.startsWith("direct:") ? " (" + s + ")" : " (site setting " + s + ")");
    }

    /** One audit line: the action, module, subject, the input names, the verdict; never a value. */
    private static String detail(Handled h, Call c, String verdict) {
        String entity = null;
        try {
            entity = h.handler().entity(c.input());
        } catch (RuntimeException e) {
            // a handler that cannot name the subject of a bad request: the line says none
        }
        return "module=" + h.declared().module() + " handler=" + h.contract().handler() + " record=" + (entity == null ? "-" : entity)
                + " inputs=" + String.join(",", c.input().names()) + " audit=" + h.contract().audit() + " verdict=" + verdict;
    }

    static boolean holds(Principal p, List<String> roles) {
        return roles.isEmpty() || p.roles().contains("*") || roles.stream().anyMatch(p.roles()::contains);
    }

    private static boolean error(FormAnswer.FormProblem p) {
        return !"warn".equals(p.severity());
    }

    private static Map<String, Object> problem(FormAnswer.FormProblem p) {
        Map<String, Object> m = new LinkedHashMap<>();
        if (p.field() != null) {
            m.put("field", p.field());
        }
        m.put("message", p.message());
        m.put("severity", p.severity());
        return m;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> plain(FormAnswer a) {
        try {
            return JSON.readValue(a.json(), Map.class);
        } catch (java.io.IOException e) {
            throw new IllegalStateException("a form answer that does not read back", e);
        }
    }

    private static Object value(JsonNode v) {
        if (v == null || v.isNull()) {
            return null;
        }
        if (v.isBoolean()) {
            return v.asBoolean();
        }
        if (v.isNumber()) {
            return v.decimalValue();
        }
        if (v.isArray()) {
            List<Object> l = new ArrayList<>();
            v.forEach(x -> l.add(value(x)));
            return l;
        }
        if (v.isObject()) {
            Map<String, Object> m = new LinkedHashMap<>();
            v.fields().forEachRemaining(e -> m.put(e.getKey(), value(e.getValue())));
            return m;
        }
        return v.asText();
    }

    private void once(String key, String message, Object... args) {
        if (said.add(key)) {
            LOG.warn(message, args);
        }
    }
}
