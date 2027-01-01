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
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.server.edit.Change;
import com.ash.drishtiplatform.framework.server.edit.EditPreview;
import com.ash.drishtiplatform.framework.server.edit.EditableFields;
import com.ash.drishtiplatform.rachana.model.Form;
import com.ash.drishtiplatform.rachana.view.FormAnswer;
import com.ash.drishtiplatform.rachana.view.ViewModel;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The server's action registry (GenUI design, section 3, action contracts): every action the installed modules declare ({@code actions:} in
 * their manifests, drishti-api {@link ActionContract}), each mapped onto the write-back front door through the Sutra form it names. Nothing
 * here writes by itself: a submit is the front door's own submit (its checks, field roles, masks, reason, approvals with four eyes, audit and
 * lanes), named {@code via: action:<id>}.
 *
 * <ul>
 *   <li><b>Offered only as declared, only to whom it may serve.</b> An action is offered to a person while its module is on and theirs, editing
 *       is on, they hold the edit power, may open the kind, hold one of the action's {@code requires} roles and may edit every input field
 *       (not read-only, theirs by the form's roles, not masked for them). An action that is not offered is absent: describe leaves it out and
 *       a call answers not found, never forbidden.</li>
 *   <li><b>Checked again on every call.</b> The request is read against the contract (only the declared fields, the record's id, the reason),
 *       then against the form (types, limits, required, rules), then by the front door as the person; the answer is the one
 *       {@link FormAnswer}.</li>
 *   <li><b>Dry run for agents.</b> {@link #dryRun} runs every check and submits nothing; its answer names no stored value (no row reaches a
 *       model). The real submit is token-never: a person confirms it.</li>
 *   <li><b>Audit without rows.</b> Each call is one access-log event with the action, the module, the record's id, the fields named and the
 *       verdict, never a value.</li>
 *   <li><b>Resolved against the form, not trusted.</b> An action whose form is missing, saves to another kind, lacks an input field or asks for
 *       other approvals than the contract says is not offered, and says why once in the log.</li>
 *   <li><b>Service actions</b> ({@code handler:} targets) run through {@link GenUiServiceActions}, reached only from here: typed
 *       inputs, the handler's checks as the person, the server's words and a single-use confirmation ({@link #confirm}), approvals on the same
 *       change store, one audit line. Their refusals carry the {@code ACT-} codes.</li>
 * </ul>
 */
public final class GenUiActions {

    private static final Logger LOG = LoggerFactory.getLogger(GenUiActions.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Pattern ENTITY = Pattern.compile("^[^\\s/\\\\]{1,256}$");
    private static final Pattern CHANGE_ID = Pattern.compile("^[A-Za-z0-9_-]{1,64}$");
    private static final Set<String> BODY = Set.of("entity", "input", "seen", "reason", "basedOn", "id");
    private static final int REASON = 2000;

    /** One action as a module declared it. */
    public record Declared(String module, ActionContract contract) {}

    /** The person's rights, as the services every screen uses decide them. */
    public interface Rights {
        boolean editingOn();

        boolean mayEdit(Principal p);

        boolean mayOpenKind(Principal p, String kind);

        List<String> formRoles(Principal p);

        boolean masked(Principal p, String field);

        /** The module is on, the person is entitled to it and it is active for them. */
        boolean moduleOpen(Principal p, String module);
    }

    /** The write-back front door: the forms with {@code save:}, the checks as the person, the submit. */
    public interface FrontDoor {
        Map<String, EditableFields.Rule> form(String sutra, String panel);

        List<Change> check(Principal p, JsonNode body);

        List<Map<String, Object>> submit(Principal p, JsonNode body);
    }

    private final Supplier<List<Declared>> declared;
    private final Rights rights;
    private final FrontDoor door;
    private final GenUiAudit audit;
    private final Supplier<LocalDate> today;
    private final Set<String> said = ConcurrentHashMap.newKeySet();
    private volatile GenUiServiceActions services;

    public GenUiActions(Supplier<List<Declared>> declared, Rights rights, FrontDoor door, GenUiAudit audit, Supplier<LocalDate> today) {
        this.declared = declared;
        this.rights = rights;
        this.door = door;
        this.audit = audit;
        this.today = today;
    }

    /** Service actions ({@code handler:} targets) are run by {@code s}; without it (a test, or no handler installed) none is offered. */
    void services(GenUiServiceActions s) {
        this.services = s;
    }

    private volatile GenUiUploads uploads;

    /** Every declared action now (the kernel's first, then each installed module's), before ids are made unique. */
    List<Declared> declaredNow() {
        return declared.get();
    }

    /** The upload mode's door: its contracts are described with the rest. */
    void uploads(GenUiUploads u) {
        this.uploads = u;
    }

    private List<GenUiActions.Declared> offeredUploads(Principal p) {
        GenUiUploads u = uploads;
        return u == null ? List.of() : u.contracts().stream().filter(d -> u.offered(p, d.contract().id()).isPresent()).toList();
    }

    /** An action resolved against its form: the form's rules of the input fields, in the contract's order. */
    record Resolved(Declared declared, Form form, Map<String, EditableFields.Rule> fields) {
        ActionContract contract() {
            return declared.contract();
        }

        EditableFields.Rule first() {
            return fields.values().iterator().next();
        }
    }

    // ------------------------------------------------------------------------------------------------------------ the registry

    /** Every declared action that resolves against its form, first declaration of an id wins (the others are said once in the log). */
    List<Resolved> resolved() {
        List<Resolved> out = new ArrayList<>();
        Set<String> ids = new LinkedHashSet<>();
        for (Declared d : declared.get()) {
            ActionContract a = d.contract();
            if (!ids.add(a.id())) {
                once(a.id() + "|twice|" + d.module(), "GenUI action {} of module {} is not offered: another module declares the same id", a.id(), d.module());
                continue;
            }
            if (!a.serviceAction() && !a.isUpload()) {             // an upload has no target: its door is GenUiUploads
                resolve(d).ifPresent(out::add);
            }
        }
        return out;
    }

    /** Every declared service action whose handler is installed, in the same one id space as {@link #resolved} (first declaration wins). */
    List<GenUiServiceActions.Handled> handled() {
        GenUiServiceActions s = services;
        List<GenUiServiceActions.Handled> out = new ArrayList<>();
        if (s == null) {
            return out;
        }
        Set<String> ids = new LinkedHashSet<>();
        for (Declared d : declared.get()) {
            if (ids.add(d.contract().id()) && d.contract().serviceAction()) {
                s.resolve(d).ifPresent(out::add);
            }
        }
        return out;
    }

    /** The service action of that id, offered to the person; empty when the id is not a service action; ACT-404 when it is one not offered. */
    private Optional<GenUiServiceActions.Handled> service(Principal p, String id) {
        GenUiServiceActions s = services;
        if (s == null) {
            return Optional.empty();
        }
        boolean declaredAsService = false;
        for (Declared d : declared.get()) {
            if (d.contract().id().equals(id)) {
                declaredAsService = d.contract().serviceAction();
                break;
            }
        }
        if (!declaredAsService) {
            return Optional.empty();
        }
        for (GenUiServiceActions.Handled h : handled()) {
            if (h.contract().id().equals(id) && s.offered(p, h)) {
                return Optional.of(h);
            }
        }
        throw new GenUiException(404, "ACT-404", "no such action");
    }

    private Optional<Resolved> resolve(Declared d) {
        ActionContract a = d.contract();
        Map<String, EditableFields.Rule> all = door.form(a.sutra(), a.panel());
        String why = null;
        if (all.isEmpty()) {
            why = "its form " + a.form() + " is not a form with save: of an installed Sutra";
        } else if (all.values().stream().anyMatch(r -> !a.kind().equals(r.kind()))) {
            why = "its form " + a.form() + " saves to " + all.values().iterator().next().kind() + ", not " + a.kind();
        } else if (all.values().iterator().next().save().approval() != a.approval()) {
            why = "it says approval " + a.approvalWord() + " but its form asks for " + ActionContract.APPROVALS.get(all.values().iterator().next().save().approval());
        } else {
            for (String f : a.input()) {
                if (!all.containsKey(f)) {
                    why = "its form " + a.form() + " has no field " + f;
                    break;
                }
            }
        }
        if (why != null) {
            once(a.id() + "|" + why, "GenUI action {} of module {} is not offered: {}", a.id(), d.module(), why);
            return Optional.empty();
        }
        Map<String, EditableFields.Rule> in = new LinkedHashMap<>();
        a.input().forEach(f -> in.put(f, all.get(f)));
        return Optional.of(new Resolved(d, in.values().iterator().next().form(), in));
    }

    /** Whether the person may use the action now: see the class comment. */
    boolean offered(Principal p, Resolved r) {
        ActionContract a = r.contract();
        if (!rights.moduleOpen(p, r.declared().module()) || !rights.editingOn() || !rights.mayEdit(p) || !rights.mayOpenKind(p, a.kind())) {
            return false;
        }
        if (!a.requires().isEmpty() && !p.roles().contains("*") && a.requires().stream().noneMatch(p.roles()::contains)) {
            return false;
        }
        List<String> held = rights.formRoles(p);
        for (EditableFields.Rule f : r.fields().values()) {
            if (!r.form().editableBy(f.field(), held) || rights.masked(p, f.field().recordField())) {
                return false;
            }
        }
        return true;
    }

    /** The actions offered to the person, as {@code describe_actions} answers them: names, words and the input's shape; never a value. */
    public List<Map<String, Object>> describe(Principal p) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Resolved r : resolved()) {
            if (offered(p, r)) {
                out.add(describe(r));
            }
        }
        GenUiServiceActions s = services;
        for (GenUiServiceActions.Handled h : handled()) {
            if (s.offered(p, h)) {
                out.add(s.describe(h));
            }
        }
        offeredUploads(p).forEach(d -> out.add(uploads.describe(d)));
        audit.actions(p, "genui.actions", null, "offered=" + out.size());
        return out;
    }

    /**
     * The actions offered to the person, each pinned for an application's lock: id → {@code {module, contract}}, the contract being the SHA-256 of
     * the action as described (its words, approvals, roles and the input's shape), so a changed contract shows as a changed pin. No audit event:
     * this is part of a check that records its own.
     */
    public Map<String, Map<String, String>> pins(Principal p) {
        Map<String, Map<String, String>> out = new LinkedHashMap<>();
        for (Resolved r : resolved()) {
            if (offered(p, r)) {
                out.put(r.contract().id(), pin(r));
            }
        }
        GenUiServiceActions s = services;
        for (GenUiServiceActions.Handled h : handled()) {
            if (s.offered(p, h)) {
                out.put(h.contract().id(), pin(h.declared().module(), s.describe(h)));
            }
        }
        offeredUploads(p).forEach(d -> out.put(d.contract().id(), pin(d.module(), uploads.describe(d))));
        return out;
    }

    /**
     * Every installed action that resolves against its form, pinned as {@link #pins} pins it, whoever asks: what a promoted application's lock
     * is compared with when its module is installed (a person's rights decide later, at each use).
     */
    public Map<String, Map<String, String>> installedPins() {
        Map<String, Map<String, String>> out = new LinkedHashMap<>();
        for (Resolved r : resolved()) {
            out.put(r.contract().id(), pin(r));
        }
        for (GenUiServiceActions.Handled h : handled()) {
            out.put(h.contract().id(), pin(h.declared().module(), services.describe(h)));
        }
        return out;
    }

    /**
     * Every installed action as the Rachana action contract {@code checkApp} reads ({@code host:} of an application page, SPEC 2.18.9): the one
     * place a module's write form becomes a contract. Its inputs are the record's key {@code id} (required: the front door
     * writes one record), each field the action takes with its form's type, required flag and bounds, and {@code reason}, required where the
     * form's {@code save:} requires one and optional otherwise. Whoever asks: a person's rights decide at the check (RGK-203) and at each use.
     */
    public com.ash.drishtiplatform.rachana.app.ActionContracts rachanaContracts() {
        List<com.ash.drishtiplatform.rachana.app.ActionContracts.Contract> out = new ArrayList<>();
        for (Resolved r : resolved()) {
            List<Form.Field> fields = new ArrayList<>();
            r.fields().values().forEach(rule -> fields.add(rule.field()));
            out.add(rachanaContract(r.contract(), fields, r.first().save()));
        }
        for (GenUiServiceActions.Handled h : handled()) {
            var c = GenUiServiceActions.rachanaContract(h.contract(), services.approval(h));
            if (c != null) {
                out.add(c);
            }
        }
        return com.ash.drishtiplatform.rachana.app.ActionContracts.of(out);
    }

    /** One module action as a Rachana write contract (see {@link #rachanaContracts}); {@code fields} are the action's, in its order. */
    public static com.ash.drishtiplatform.rachana.app.ActionContracts.Contract rachanaContract(ActionContract a, List<Form.Field> fields, Form.Save save) {
        Map<String, com.ash.drishtiplatform.rachana.app.ActionContracts.Input> input = new LinkedHashMap<>();
        input.put(RECORD_KEY, new com.ash.drishtiplatform.rachana.app.ActionContracts.Input("text", true, null, null, null));
        for (Form.Field f : fields) {
            input.put(f.id(), new com.ash.drishtiplatform.rachana.app.ActionContracts.Input(inputType(f.type()), f.required(), null, number(f.min()), number(f.max())));
        }
        input.putIfAbsent(REASON_INPUT, new com.ash.drishtiplatform.rachana.app.ActionContracts.Input("text", save != null && save.reason(), null, null, null));
        return new com.ash.drishtiplatform.rachana.app.ActionContracts.Contract(a.id(), "write", a.title(), input, null, null, null, a.confirm(),
                a.approval() > 0 ? "four-eyes" : "none");
    }

    /** The input naming the record an action writes (its key). */
    public static final String RECORD_KEY = "id";
    /** The input carrying the person's reason to the front door. */
    public static final String REASON_INPUT = "reason";

    /** A form field's type as a contract input's (SPEC 2.18.9 types); a type with no counterpart is text. */
    static String inputType(String formType) {
        return switch (formType == null ? "" : formType) {
            case "number", "money" -> "number";
            case "date", "datetime" -> "date";
            case "bool" -> "boolean";
            case "checklist" -> "list";
            default -> "text";
        };
    }

    private static Double number(Object o) {
        return o instanceof Number n ? n.doubleValue() : null;
    }

    private Map<String, String> pin(Resolved r) {
        return pin(r.declared().module(), describe(r));
    }

    private static Map<String, String> pin(String module, Map<String, Object> described) {
        Map<String, Object> d = new java.util.TreeMap<>(described);
        d.remove("dry_run");
        d.remove("confirmation");
        String text;
        try {
            text = JSON.writer().with(com.fasterxml.jackson.databind.SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS).writeValueAsString(d);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
        return Map.of("module", module, "contract", GenUiAppFolder.sha256(text));
    }

    /** One offered action, or not found (an action that is not offered is absent). */
    public Map<String, Object> describe(Principal p, String id) {
        GenUiUploads u = uploads;
        if (u != null) {
            Optional<Declared> up = u.offered(p, id);
            if (up.isPresent()) {
                return u.describe(up.get());
            }
        }
        Optional<GenUiServiceActions.Handled> h = service(p, id);
        if (h.isPresent()) {
            return services.describe(h.get());
        }
        Resolved r = find(p, id);
        return describe(r);
    }

    /**
     * A service action's confirmation: every check as the person, then the server's words and a single-use token for exactly
     * this request ({@link GenUiServiceActions#confirm}). A form action has no such step here: its host confirms it ({@code ACT-404}).
     */
    public Map<String, Object> confirm(Principal p, String id, JsonNode body) {
        return services.confirm(p, service(p, id).orElseThrow(() -> new GenUiException(404, "ACT-404", "no such action")), body);
    }

    /** Whether the person may decide requests of this service action: one of its {@code approve-requires} (never their own: decided at the call). */
    public boolean mayDecideRequest(Principal p, String id) {
        for (GenUiServiceActions.Handled h : handled()) {
            if (h.contract().id().equals(id)) {
                return GenUiServiceActions.holds(p, h.contract().approveRequires());
            }
        }
        return false;
    }

    /** A decision on a waiting service-action request ({@link GenUiServiceActions#decide}); the action resolved again now. */
    public GenUiActionRequests.Request decideRequest(Principal p, String requestId, String decision, String comment, boolean admin) {
        GenUiServiceActions s = services;
        if (s == null) {
            throw new GenUiException(503, "ACT-503", "service actions are not available on this server");
        }
        String action = s.requestAction(requestId);
        Optional<GenUiServiceActions.Handled> h = handled().stream().filter(x -> x.contract().id().equals(action)).findFirst();
        return s.decide(p, requestId, decision, comment, h, admin);
    }

    /**
     * The value an approval by {@code approver} of {@code action} on {@code subject} made to be shown to them once ({@link OnceToApprover}),
     * answered once; empty when none waits.
     */
    public Optional<String> takeApprovedOnce(String approver, String action, String subject) {
        GenUiServiceActions s = services;
        return s == null ? Optional.empty() : s.approvedOnce().take(approver, action, subject);
    }

    /** The subjects whose value approved by {@code approver} for {@code action} waits to be taken ({@link #takeApprovedOnce}). */
    public List<String> approvedOnceSubjects(String approver, String action) {
        GenUiServiceActions s = services;
        return s == null ? List.of() : s.approvedOnce().subjects(approver, action);
    }

    /** The secret inputs of each installed service action that has any (the generated path's RGK-230 rule). */
    public Map<String, List<String>> secretInputs() {
        Map<String, List<String>> out = new LinkedHashMap<>();
        for (GenUiServiceActions.Handled h : handled()) {
            if (!h.contract().secretInputs().isEmpty()) {
                out.put(h.contract().id(), h.contract().secretInputs());
            }
        }
        return out;
    }

    /** Why the code layer's bridge may not run this action (a secret, file or records input; a job or upload), or null. */
    public String bridgeRefusal(String id) {
        for (Declared d : declared.get()) {
            if (d.contract().id().equals(id)) {
                return GenUiServiceActions.bridgeRefusal(d.contract());
            }
        }
        return null;
    }

    private Resolved find(Principal p, String id) {
        for (Resolved r : resolved()) {
            if (r.contract().id().equals(id)) {
                if (offered(p, r)) {
                    return r;
                }
                break;
            }
        }
        throw GenUiException.notFound("action");
    }

    private static Map<String, Object> describe(Resolved r) {
        ActionContract a = r.contract();
        Form.Save save = r.first().save();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", a.id());
        m.put("module", r.declared().module());
        m.put("title", a.title());
        if (!a.about().isEmpty()) {
            m.put("about", a.about());
        }
        m.put("kind", a.kind());
        m.put("target", save.target());
        m.put("approval", a.approvalWord());
        m.put("four_eyes", a.approval() > 0);
        m.put("reason", save.reason() ? "required" : "optional");
        m.put("confirm", a.confirm());
        m.put("requires", a.requires());
        List<Map<String, Object>> input = new ArrayList<>();
        for (EditableFields.Rule rule : r.fields().values()) {
            input.add(field(rule.field()));
        }
        m.put("input", input);
        m.put("dry_run", "/api/v1/genui/actions/" + a.id() + "/dry-run");
        return m;
    }

    private static Map<String, Object> field(Form.Field f) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", f.id());
        m.put("label", f.label());
        m.put("type", f.type());
        m.put("required", f.required());
        if (f.min() != null) {
            m.put("min", f.min());
        }
        if (f.max() != null) {
            m.put("max", f.max());
        }
        if (f.maxLength() != null) {
            m.put("max_length", f.maxLength());
        }
        if (f.pattern() != null) {
            m.put("pattern", f.pattern());
        }
        if (f.options() != null && !f.options().isEmpty()) {
            m.put("options", f.options().stream().map(Form.Option::value).toList());
        }
        return m;
    }

    // ------------------------------------------------------------------------------------------------------------ calls

    /**
     * Every check of a submit, as the person, and nothing submitted: {@code {action, dry_run: true, ok, problems[], changes[]}}, each change
     * {@code {kind, entity, target, where, approvals, reason_required, fields}} (field ids; never a stored value), and the words to confirm.
     */
    public Map<String, Object> dryRun(Principal p, String id, JsonNode body) {
        Optional<GenUiServiceActions.Handled> h = service(p, id);
        if (h.isPresent()) {
            return services.dryRun(p, h.get(), body);
        }
        Resolved r = find(p, id);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("action", id);
        out.put("dry_run", true);
        Call c = read(r, body);
        List<FormAnswer.FormProblem> problems = new ArrayList<>(c.problems());
        List<Change> changes = List.of();
        if (problems.stream().noneMatch(GenUiActions::error)) {
            try {
                changes = door.check(p, c.front());
            } catch (DrishtiException e) {
                problems.add(new FormAnswer.FormProblem(null, e.getMessage(), "error"));
            }
        }
        boolean ok = problems.stream().noneMatch(GenUiActions::error);
        out.put("ok", ok);
        out.put("problems", problems.stream().map(GenUiActions::problem).toList());
        List<Map<String, Object>> list = new ArrayList<>();
        for (Change ch : ok ? changes : List.<Change>of()) {
            list.add(summary(r, ch));
        }
        out.put("changes", list);
        out.put("confirm", r.contract().confirm());
        audit.actions(p, "genui.action.dry-run", id, detail(r, c, ok ? "ok" : "refused"));
        return out;
    }

    /**
     * A driven session's call ({@code genui:drive}): the checks of the call against the contract and the form only, as the person; never the front
     * door (a driven session's records are synthetic, made from the contracts' samples, and nothing reads or writes the lake), never a submit.
     * Answers {@code {action, dry_run: true, driven: true, ok, problems[], fields[], confirm}}.
     */
    public Map<String, Object> drivenCall(Principal p, String id, JsonNode body) {
        Optional<GenUiServiceActions.Handled> h = service(p, id);
        if (h.isPresent()) {
            return services.drivenCall(p, h.get(), body);
        }
        Resolved r = find(p, id);
        Call c = read(r, body);
        boolean ok = c.problems().stream().noneMatch(GenUiActions::error);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("action", id);
        out.put("dry_run", true);
        out.put("driven", true);
        out.put("ok", ok);
        out.put("problems", c.problems().stream().map(GenUiActions::problem).toList());
        out.put("fields", c.named());
        out.put("confirm", r.contract().confirm());
        audit.actions(p, "genui.action.driven", id, detail(r, c, ok ? "ok" : "refused"));
        return out;
    }

    /**
     * The submit a person confirmed: checked as {@link #dryRun} checks, then the front door's own submit. Answers
     * {@code {action, answer: FormAnswer, changes[]}}: {@code sent} with an effect per change ({@code {do: action, action, change, state}}, state
     * {@code awaiting} or {@code queued}), or {@code refused} with the problems and nothing submitted.
     */
    public Map<String, Object> submit(Principal p, String id, JsonNode body) {
        Optional<GenUiServiceActions.Handled> h = service(p, id);
        if (h.isPresent()) {
            return services.submit(p, h.get(), body);
        }
        Resolved r = find(p, id);
        Call c = read(r, body);
        List<FormAnswer.FormProblem> problems = new ArrayList<>(c.problems());
        List<Map<String, Object>> sent = List.of();
        if (problems.stream().noneMatch(GenUiActions::error)) {
            try {
                sent = door.submit(p, c.front());
            } catch (DrishtiException e) {
                problems.add(new FormAnswer.FormProblem(null, e.getMessage(), "error"));
            }
        }
        List<Map<String, Object>> effects = new ArrayList<>();
        List<Map<String, Object>> changes = new ArrayList<>();
        for (Map<String, Object> s : sent) {
            Map<String, Object> e = new LinkedHashMap<>();
            e.put("do", "action");
            e.put("action", id);
            e.put("change", s.get("id"));
            e.put("state", s.get("state"));
            effects.add(e);
            Map<String, Object> ch = new LinkedHashMap<>(s);
            ch.remove("by");
            changes.add(ch);
        }
        FormAnswer core = FormAnswer.of("submit", problems, effects);
        FormAnswer answer = core.withHost(words(core, sent), null);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("action", id);
        out.put("answer", plain(answer));
        out.put("changes", changes);
        String verdict = "sent".equals(answer.outcome())
                ? "sent " + String.join(",", sent.stream().map(s -> s.get("id") + ":" + s.get("state")).toList()) : "refused";
        audit.actionWritten(p, "genui.action.submit", id, detail(r, c, verdict));
        return out;
    }

    private static ViewModel.Notice words(FormAnswer a, List<Map<String, Object>> sent) {
        if (!"sent".equals(a.outcome())) {
            return new ViewModel.Notice("action-refused", "Not sent: put right what the answer says.", "bad");
        }
        boolean waits = sent.stream().anyMatch(s -> "awaiting".equals(s.get("state")));
        return waits ? new ViewModel.Notice("action-awaiting", "Sent: it waits for approval by another person.", "ok")
                : new ViewModel.Notice("action-sent", "Sent.", "ok");
    }

    /** A request read against the contract and the form: the front door's body and the problems found before it. */
    record Call(String entity, List<String> named, ObjectNode front, List<FormAnswer.FormProblem> problems) {}

    private Call read(Resolved r, JsonNode body) {
        ActionContract a = r.contract();
        List<FormAnswer.FormProblem> problems = new ArrayList<>();
        if (body == null || !body.isObject()) {
            throw GenUiException.bad("an action call is {entity, input: {field: value}, seen?, reason?, basedOn?}");
        }
        body.fieldNames().forEachRemaining(k -> {
            if (!BODY.contains(k)) {
                problems.add(new FormAnswer.FormProblem(null, "'" + k + "' is not part of an action call (entity, input, seen, reason, basedOn, id)", "error"));
            }
        });
        String entity = body.path("entity").asText("");
        if (!ENTITY.matcher(entity).matches()) {
            problems.add(new FormAnswer.FormProblem(null, "the call names the record it changes (entity)", "error"));
        }
        JsonNode input = body.path("input");
        JsonNode seen = body.path("seen");
        Map<String, Object> values = new LinkedHashMap<>();
        List<String> named = new ArrayList<>();
        if (!input.isObject() || input.isEmpty()) {
            problems.add(new FormAnswer.FormProblem(null, "the call gives at least one of the action's fields: " + String.join(", ", a.input()), "error"));
        } else {
            input.fieldNames().forEachRemaining(k -> {
                if (!r.fields().containsKey(k)) {
                    problems.add(new FormAnswer.FormProblem(k, "'" + k + "' is not a field of this action (it takes " + String.join(", ", a.input()) + ")", "error"));
                } else {
                    named.add(k);
                    values.put(k, value(input.get(k)));
                }
            });
        }
        if (seen.isObject()) {
            seen.fieldNames().forEachRemaining(k -> {
                if (!r.fields().containsKey(k)) {
                    problems.add(new FormAnswer.FormProblem(k, "'" + k + "' is not a field of this action", "error"));
                }
            });
        }
        String reason = body.path("reason").asText("");
        if (reason.length() > REASON) {
            problems.add(new FormAnswer.FormProblem(null, "the reason is at most " + REASON + " characters", "error"));
        }
        if (named.isEmpty() && problems.isEmpty()) {
            problems.add(new FormAnswer.FormProblem(null, "the call changes nothing", "error"));
        }
        if (problems.isEmpty()) {
            for (Form.Issue is : r.form().check(values, new LinkedHashSet<>(a.input()), today.get())) {
                if (is.field() == null || r.fields().containsKey(is.field())) {
                    problems.add(new FormAnswer.FormProblem(is.field(), is.message(), is.severity()));
                }
            }
        }
        ObjectNode front = JSON.createObjectNode();
        front.put("kind", a.kind());
        front.put("entity", entity);
        ArrayNode items = front.putArray("items");
        for (String k : named) {
            ObjectNode it = items.addObject();
            it.put("path", r.fields().get(k).path());
            it.set("from", seen.isObject() && seen.has(k) ? seen.get(k) : JSON.nullNode());
            it.set("to", input.get(k));
        }
        if (!reason.isBlank()) {
            front.put("reason", reason);
        }
        if (body.hasNonNull("basedOn") && body.path("basedOn").canConvertToLong()) {
            front.put("basedOn", body.path("basedOn").asLong());
        }
        String given = body.path("id").asText("");
        if (CHANGE_ID.matcher(given).matches()) {
            front.put("id", given);                              // a repeat of the same call answers the same change again (the front door's rule)
        }
        front.put("sutra", a.sutra());
        front.put("panel", a.panel());
        front.put("via", "action:" + a.id());
        return new Call(entity, named, front, problems);
    }

    private static Map<String, Object> summary(Resolved r, Change c) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("kind", c.kind());
        m.put("entity", c.entity());
        m.put("target", c.target());
        m.put("where", EditPreview.where(c));
        m.put("approvals", c.approvals());
        m.put("reason_required", r.first().save().reason());
        List<String> fields = new ArrayList<>();
        for (Change.Item it : c.items()) {
            r.fields().values().stream().filter(f -> f.path().equals(it.path())).findFirst().ifPresent(f -> fields.add(f.field().id()));
        }
        m.put("fields", fields);
        return m;
    }

    private static String detail(Resolved r, Call c, String verdict) {
        return "module=" + r.declared().module() + " kind=" + r.contract().kind() + " record=" + c.entity() + " fields=" + String.join(",", c.named())
                + " audit=" + r.contract().audit() + " verdict=" + verdict;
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
        return v.asText();
    }

    private void once(String key, String message, Object... args) {
        if (said.add(key)) {
            LOG.warn(message, args);
        }
    }
}
