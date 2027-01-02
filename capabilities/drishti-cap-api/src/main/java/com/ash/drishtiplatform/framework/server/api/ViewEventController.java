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
package com.ash.drishtiplatform.framework.server.api;

import com.ash.drishtiplatform.framework.server.net.IdTokens;
import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.DataNode;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.framework.engine.ViewPipeline;
import com.ash.drishtiplatform.rachana.control.ControlValues;
import com.ash.drishtiplatform.rachana.view.ViewModel;
import com.ash.drishtiplatform.rachana.wire.ScreenWire;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import com.ash.drishtiplatform.framework.identity.design.DesignService;
import com.ash.drishtiplatform.framework.identity.design.StoredDesign;
import com.ash.drishtiplatform.framework.rachana.SutraRegistry;
import com.ash.drishtiplatform.rachana.model.Sutra;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Events and child panels of Sutra Next screens (RACHANA_REFERENCE.md 7, 8, 15). A click is evaluated here, as the person, never in the
 * browser: {@code POST /api/v1/views/{kind}/{id}/events} with {@code {panel, event, row, selections}} returns the selection's token
 * and what it shows (the payload as the person saw it, masked fields {@code •••}), the panels that read the event, the clicked
 * panel's children, and the panels whose selections it cleared. {@code GET .../panels/{panel}/children?sel=...} fills a panel's
 * children lazily. Earlier selections travel as tokens ({@code selections}, {@code sel}) that only the same person resolves on the
 * same screen ({@link IdTokens}): the payload the server follows (a masked id among it) never leaves the server.
 */
@RestController
@RequestMapping("/api/v1/views")
public class ViewEventController {

    /** The most selections one request may carry (a screen nests three deep; a few panels emit). */
    static final int MAX_SELECTIONS = 32;

    /** A click: the panel, the event it fires, the row's place in the panel's data ({@code ev} of the row), earlier selections. */
    public record Click(String panel, String event, Integer row, List<String> selections) {}

    /** A form panel sent by the painter's {@code host.post}: {@code submit} or {@code cancel} and the values entered (field id to value). */
    public record Sent(String trigger, Map<String, Object> values) {}

    private final ViewPipeline pipeline;
    private final Entitlements entitlements;
    private final IdTokens tokens;
    private final SutraRegistry registry;

    public ViewEventController(ViewPipeline pipeline, Entitlements entitlements, SutraRegistry registry,
            @Value("${drishti.views.selection-ttl:PT30M}") Duration ttl,
            org.springframework.beans.factory.ObjectProvider<com.ash.drishtiplatform.framework.server.net.NetService> net) {
        this.pipeline = pipeline;
        this.entitlements = entitlements;
        this.registry = registry;
        this.tokens = new IdTokens(Clock.systemUTC(), ttl, () -> {     // in a cluster a token names its node (one server per screen)
            com.ash.drishtiplatform.framework.server.net.NetService n = net == null ? null : net.getIfAvailable();
            return n != null && n.running() ? n.nodeId() : "";
        });
    }

    /**
     * The Sutra a reader names for a view ({@code ?sutra=book-desk}): the newest version of that name, which must be of the entity's kind;
     * empty when none is named (the matched Sutra draws the view).
     *
     * @throws DrishtiException {@code DRS-5001} for a name no Sutra of the kind has
     */
    public static Optional<Sutra> chosen(SutraRegistry registry, String kind, String name) {
        if (name == null || name.isBlank() || registry == null) {
            return Optional.empty();
        }
        Sutra s = registry.latest(name.trim()).filter(x -> kind.equals(x.match().kind()))
                .orElseThrow(() -> new DrishtiException(ErrorCode.BAD_REQUEST, "no Sutra '" + name + "' draws " + kind + " entities"));
        return Optional.of(s);
    }

    /**
     * The Sutra that draws a view for this request: the reader's own Design ({@code ?design=<id>}, the Sutra designer's saved page,
     * RACHANA_REFERENCE.md › Screen designer and the Build workbench, section 3.31) when one is named, else the Sutra named by {@code ?sutra=}, else none (the matched Sutra). A Design is read
     * only by its owner (anyone else's is {@code 404 DRS-5006}); its Sutra is parsed and checked as Studio's preview is, and must
     * draw entities of the view's kind.
     *
     * @throws DrishtiException {@code DRS-5001} for a Design without a Sutra or of another kind
     */
    public static Optional<Sutra> chosen(SutraRegistry registry, DesignService designs, com.ash.drishtiplatform.framework.server.rachana.RachanaAsCaller asCaller, Principal who, String kind,
            HttpServletRequest request) {
        String design = request.getParameter("design");
        if (design == null || design.isBlank() || designs == null || registry == null || who == null) {
            return chosen(registry, kind, request.getParameter("sutra"));
        }
        StoredDesign d = designs.get(who.user(), design.trim());
        if (d.sutra == null || d.sutra.isBlank()) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "the design '" + design + "' has no Sutra yet");
        }
        Sutra s = registry.check(d.sutra, com.ash.drishtiplatform.framework.server.rachana.RachanaAsCaller.of(asCaller, who));   // the person's own Sutra, as they may use Rachana
        if (!kind.equals(s.match().kind())) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "the design '" + design + "' draws " + s.match().kind() + " entities, not " + kind);
        }
        return Optional.of(s);
    }

    /** The Designs, for a view drawn with the reader's own Design (absent in a test that makes the controller itself). */
    private DesignService designs;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void designs(DesignService d) {
        this.designs = d;
    }

    private com.ash.drishtiplatform.framework.server.rachana.RachanaAsCaller asCaller;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void asCaller(com.ash.drishtiplatform.framework.server.rachana.RachanaAsCaller r) {
        this.asCaller = r;
    }

    /** The tokens' store (tests: another person's resolve). */
    IdTokens tokens() {
        return tokens;
    }

    @PostMapping("/{kind}/{id}/events")
    public Map<String, Object> event(@PathVariable String kind, @PathVariable String id, @RequestBody Click click, AsOf asOf,
            @RequestAttribute(Principal.ATTRIBUTE) Principal principal, HttpServletRequest request) {
        entitlements.requireOpenKind(principal, kind);
        if (click == null || click.panel() == null || click.event() == null || click.row() == null) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "a click names the panel, the event and the row: {panel, event, row, selections}");
        }
        String scope = kind + "\u0000" + id;
        List<ScreenWire.Selection> fired = resolve(principal, scope, click.selections());
        ScreenWire.Result r = pipeline.event(EntityRef.of(kind, id), asOf, entitlements.viewer(principal, request),
                ControlValues.of(request.getParameterMap()), chosen(registry, designs, asCaller, principal, kind, request), fired, click.panel(), click.event(),
                click.row());
        Map<String, Object> sel = new LinkedHashMap<>();
        sel.put("panel", r.selection().panel());
        sel.put("event", r.selection().event());
        sel.put("token", tokens.issue(principal.user(), scope, r.selection()));
        sel.put("payload", plain(DataNode.of(r.selection().seen())));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("selection", sel);
        out.put("panels", restrict(principal, r.panels()));
        out.put("children", r.children().stream().map(c -> children(principal, c)).toList());
        out.put("cleared", r.cleared());
        return out;
    }

    /**
     * A form panel's submit or cancel (Rachana contract 1.5, SPEC 2.11.13): checked and its effects run by Core as the caller, on the view's
     * screen; the one answer is Core's ({@code Submitted.answer(trigger)}) with Drishti's words and the page it opens next
     * ({@code withHost(notice, go)}, {@code HostAnswers.answer}). A refused form is a 200 with its problems: the painter shows them at their fields.
     */
    @PostMapping(value = "/{kind}/{id}/panels/{panel}/form", produces = "application/json")
    public String form(@PathVariable String kind, @PathVariable String id, @PathVariable String panel, @RequestBody Sent sent, AsOf asOf,
            @RequestAttribute(Principal.ATTRIBUTE) Principal principal, HttpServletRequest request) {
        entitlements.requireOpen(principal, kind);
        if (sent == null || sent.trigger() == null || !(sent.trigger().equals("submit") || sent.trigger().equals("cancel"))) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "a sent form names its trigger, submit or cancel, and its values: {trigger, values}");
        }
        ScreenWire.Submitted done = pipeline.submit(EntityRef.of(kind, id), asOf, entitlements.viewer(principal, request), ControlValues.of(request.getParameterMap()),
                chosen(registry, designs, asCaller, principal, kind, request), panel, sent.trigger(), sent.values());
        return com.ash.drishtiplatform.framework.engine.rachana.HostAnswers.answer(done, sent.trigger()).json();
    }

    @GetMapping("/{kind}/{id}/panels/{panel}/children")
    public List<ScreenWire.ChildrenView> children(@PathVariable String kind, @PathVariable String id, @PathVariable String panel,
            @RequestParam(name = "sel", required = false) List<String> sel, AsOf asOf,
            @RequestAttribute(Principal.ATTRIBUTE) Principal principal, HttpServletRequest request) {
        entitlements.requireOpenKind(principal, kind);
        List<ScreenWire.Selection> fired = resolve(principal, kind + "\u0000" + id, sel);
        return pipeline.children(EntityRef.of(kind, id), asOf, entitlements.viewer(principal, request),
                ControlValues.of(request.getParameterMap()), chosen(registry, designs, asCaller, principal, kind, request), fired, panel).stream().map(c -> children(principal, c)).toList();
    }

    private List<ScreenWire.Selection> resolve(Principal principal, String scope, List<String> tokenList) {
        List<String> list = tokenList == null ? List.of() : tokenList;
        if (list.size() > MAX_SELECTIONS) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "at most " + MAX_SELECTIONS + " selections in one request");
        }
        List<ScreenWire.Selection> out = new ArrayList<>();
        for (String t : list) {
            if (tokens.resolve(principal.user(), scope, t) instanceof ScreenWire.Selection s) {
                out.add(s);
            }
        }
        return out;
    }

    private ScreenWire.ChildrenView children(Principal principal, ScreenWire.ChildrenView c) {
        return new ScreenWire.ChildrenView(c.parent(), c.group(), c.place(), c.show(), c.hidden(), restrict(principal, c.panels()));
    }

    /** The panels with links the person may not follow disabled, as a view's are. */
    private List<ViewModel.PanelView> restrict(Principal principal, List<ViewModel.PanelView> panels) {
        if (panels.isEmpty()) {
            return panels;
        }
        ViewModel v = new ViewModel(new ViewModel.Ref("-", "-"), null, new ViewModel.TitleView(null, "-", null), List.of(), panels, List.of(),
                null, Map.of(), List.of(), List.of());
        ViewModel r = entitlements.restrict(principal, v);
        List<ViewModel.PanelView> out = new ArrayList<>();
        for (int i = 0; i < panels.size(); i++) {
            out.add(r.panels().get(i).withWire(panels.get(i).wire()));
        }
        return out;
    }

    /** A payload as plain values for JSON: what the person saw. */
    static Object plain(DataNode n) {
        if (n instanceof DataNode.Obj o) {
            Map<String, Object> m = new LinkedHashMap<>();
            o.fields().forEach((k, v) -> m.put(k, plain(v)));
            return m;
        }
        if (n instanceof DataNode.Arr a) {
            return a.elements().stream().map(ViewEventController::plain).toList();
        }
        return n instanceof DataNode.Val v ? v.value() : null;
    }
}
