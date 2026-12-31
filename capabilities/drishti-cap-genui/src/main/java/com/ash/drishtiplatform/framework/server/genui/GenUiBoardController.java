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

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.rachana.view.ViewModel;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

/**
 * The GenUI endpoint set, part 3 (docs/guides/API_REFERENCE.md section 41): the caller's own boards. {@code POST /boards} stores a checked
 * Sutra as a new board, {@code PUT /boards/{id}} as its next version; the text is compiled again as the caller on this node every time (a
 * check token is accepted and trusted for nothing) and a Sutra that does not pass is refused {@code 422 RGK-171} with its problems. A board
 * holds the Sutra text, never a row: whoever opens it gets their own rows. Only the author reaches a board; another user's, an unknown and an
 * expired board all answer {@code 404 DRS-404} (D8). Every step is one access-log event ({@link GenUiAudit}).
 */
@RestController
@RequestMapping("/api/v1/genui/boards")
@ConditionalOnProperty(name = "drishti.genui.enabled", havingValue = "true")
public class GenUiBoardController {

    private final GenUiBoards boards;
    private final GenUiCheck check;
    private final GenUiAudit audit;
    private final String urlTemplate;
    private final GenUiBoardView views;
    private com.ash.drishtiplatform.framework.server.security.ViewAudit viewAudit = com.ash.drishtiplatform.framework.server.security.ViewAudit.off();
    private com.ash.drishtiplatform.framework.server.data.InternalOnlyExits exits;

    public GenUiBoardController(GenUiBoards boards, GenUiCheck check, GenUiAudit audit, @Value("${drishti.genui.board-url:}") String urlTemplate) {
        this(boards, check, audit, urlTemplate, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public GenUiBoardController(GenUiBoards boards, GenUiCheck check, GenUiAudit audit, @Value("${drishti.genui.board-url:}") String urlTemplate, GenUiBoardView views) {
        this.boards = boards;
        this.check = check;
        this.audit = audit;
        this.urlTemplate = urlTemplate == null ? "" : urlTemplate.strip();
        this.views = views;
    }

    @PostMapping
    public ResponseEntity<Map<String, Object>> publish(@RequestBody(required = false) Map<String, Object> body, @RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        return store(who, null, body);
    }

    @PutMapping("/{id}")
    public ResponseEntity<Map<String, Object>> version(@PathVariable String id, @RequestBody(required = false) Map<String, Object> body,
            @RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        if (!GenUiBoards.plausibleId(id)) {
            throw GenUiException.notFound("board");
        }
        return store(who, id, body);
    }

    @GetMapping
    public Map<String, Object> list(@RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        List<GenUiBoards.Board> mine = boards.list(who.user());
        audit.list(who, mine.size());
        List<Map<String, Object>> items = new ArrayList<>();
        for (GenUiBoards.Board b : mine) {
            items.add(summary(b, false));
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("boards", items);
        out.put("count", items.size());
        return out;
    }

    @GetMapping("/{id}")
    public Map<String, Object> one(@PathVariable String id, @RequestParam(name = "version", required = false) Integer version,
            @RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        GenUiBoards.Board b = GenUiBoards.plausibleId(id) ? boards.get(who.user(), id, version).orElse(null) : null;
        if (b == null) {
            throw GenUiException.notFound("board");
        }
        audit.read(who, b);
        Map<String, Object> out = summary(b, true);
        out.put("versions", boards.versions(who.user(), id));
        return out;
    }

    /**
     * The board as the reader sees it: its newest version (or {@code ?version=N}) compiled as the caller into a ViewModel, for the console's board
     * page. Another user's, an unknown and an expired board answer 404 as every other route of the set does; a Sutra that no longer compiles for the
     * reader (a table that is no longer theirs) answers {@code 422 RGK-172}. The page's read of the board ({@code GET /boards/{id}}) is the access-log event;
     * this one adds none to it. A board whose tables are rooted in a kind whose contract says {@code audit: every-view} writes, for each such kind, one
     * {@code data.view} line to the audit trail per request: surface {@code genui}, the board as the record, its fragments and tables in the query, and the
     * board as the channel ({@code through=board <id> (<how the person came>)}).
     */
    @GetMapping("/{id}/view")
    public ViewModel view(@PathVariable String id, @RequestParam(name = "version", required = false) Integer version, @RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        GenUiBoards.Board b = GenUiBoards.plausibleId(id) ? boards.get(who.user(), id, version).orElse(null) : null;
        if (b == null || views == null) {
            throw GenUiException.notFound("board");
        }
        if (exits != null && !exits.open()) {                  // a live lookup's answers never leave through a board without the terms acknowledgement
            for (String kind : views.kinds(who, b.tables())) {
                exits.checkKind(kind, com.ash.drishtiplatform.framework.server.data.InternalOnlyExits.GENUI);
            }
            exits.refusalFor(b.sutra(), com.ash.drishtiplatform.framework.server.data.InternalOnlyExits.GENUI).ifPresent(w -> {
                throw new com.ash.drishtiplatform.api.error.DrishtiException(com.ash.drishtiplatform.api.error.ErrorCode.FORBIDDEN, w);
            });
        }
        ViewModel model = views.view(who, id, b.sutra());
        if (!viewAudit.kinds().isEmpty()) {                     // no audited kind on this server: not even the catalogue is asked
            String query = "board " + b.name() + " v" + b.version() + ": " + (model.panels() == null ? 0 : model.panels().size()) + " fragments over tables "
                    + String.join(",", b.tables());
            String through = "board " + id + " (" + com.ash.drishtiplatform.framework.server.security.ViewAudit.through(who) + ")";
            for (String kind : views.kinds(who, b.tables())) {
                viewAudit.viewed(who, new com.ash.drishtiplatform.framework.server.security.ViewAudit.View("genui", kind, id, query, null, null, through));
            }
        }
        return model;
    }

    /** The exits a live lookup's answer may not leave by (absent on a server without the Data view's guard: nothing to refuse). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void exits(com.ash.drishtiplatform.framework.server.data.InternalOnlyExits exits) {
        this.exits = exits;
    }

    /** The view audit; off unless the server has one (a server with no audited kind asks nothing more). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void viewAudit(com.ash.drishtiplatform.framework.server.security.ViewAudit viewAudit) {
        this.viewAudit = viewAudit == null ? com.ash.drishtiplatform.framework.server.security.ViewAudit.off() : viewAudit;
    }

    /**
     * Only the newest version number of the caller's board, for a page that watches for the next one. Owner-checked and 404 as every route of the set;
     * it logs no event (a poll is not a read of the board: {@code GET /boards/{id}} stays the audited one).
     */
    @GetMapping("/{id}/version")
    public Map<String, Object> newest(@PathVariable String id, @RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        GenUiBoards.Board b = GenUiBoards.plausibleId(id) ? boards.get(who.user(), id, null).orElse(null) : null;
        if (b == null) {
            throw GenUiException.notFound("board");
        }
        return Map.of("version", b.version());
    }

    /**
     * Save as Sutra (design 4.2, D9): proposes the board's newest Sutra to the one Approvals queue, always, whatever the governance switch says for a
     * hand-written Sutra, with its evidence (the question, the hash, the check verdict, the tables and fragments it uses). The Sutra must carry a valid doc
     * block and pass the server's check again as the caller; the proposer needs the author right; a second person decides (four eyes). Nothing becomes
     * live here: the answer is {@code 202 {proposal: {id, name, version, status}}}.
     */
    @PostMapping("/{id}/save")
    public ResponseEntity<Map<String, Object>> save(@PathVariable String id, @RequestBody(required = false) Map<String, Object> body, @RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        GenUiBoards.Board b = GenUiBoards.plausibleId(id) ? boards.get(who.user(), id, null).orElse(null) : null;
        if (b == null) {
            throw GenUiException.notFound("board");
        }
        if (governance == null) {
            throw GenUiException.bad("saving a Sutra is not available on this server");
        }
        String why = docProblem(b.sutra());
        if (why != null) {
            throw new GenUiException(422, "RGK-173", "the Sutra cannot be saved: " + why + " (a Sutra for others needs a doc block with a summary and a description)");
        }
        Map<String, Object> verdict = check.verify(who, b.sutra());
        if (!Boolean.TRUE.equals(verdict.get("ok"))) {
            audit.check(who, "genui.refuse", id, verdict);
            throw new GenUiException(422, "RGK-171", "the Sutra no longer passes the server's check for you: it cannot be saved");
        }
        com.fasterxml.jackson.databind.node.ObjectNode ev = new com.fasterxml.jackson.databind.ObjectMapper().createObjectNode();
        ev.put("source", "genui").put("board", b.id()).put("boardVersion", b.version()).put("question", b.question()).put("sutraHash", b.hash());
        ev.putObject("check").put("ok", true).put("summary", String.valueOf(verdict.get("summary"))).put("checkedAt", Instant.now().toString());
        b.tables().forEach(t -> ev.withArray("tables").add(t));
        b.fragments().forEach(f -> ev.withArray("fragments").add(f));
        String note = body != null && body.get("note") instanceof String n ? n : "";
        // A board names no entity: it is proposed with the match the check adds (a kind no entity has), so it is a screen in the library and no entity page.
        // The note is the author's own words or "Generated view"; the question stays in the evidence, where reviewers read it (an audit note is not a place for it).
        String text = GenUiCheck.asScreen(b.sutra(), GenUiYaml.compose(b.sutra()));
        com.ash.drishtiplatform.framework.server.governance.Proposal pr = governance.propose(text, GenUiAsk.cut(GenUiAsk.flat(note.isBlank() ? "Generated view" : note), 200), who, ev);
        audit.check(who, "genui.save", id, verdict);
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("id", pr.id());
        p.put("name", pr.name());
        p.put("version", pr.version());
        p.put("status", pr.status());
        return ResponseEntity.status(202).body(Map.of("proposal", p, "board", b.id()));
    }

    /** What is wrong with the doc block of a Sutra (the rule of the shipped Sutras' guard), or null when it is valid. */
    static String docProblem(String text) {
        Object root;
        try {
            root = GenUiYaml.load(text);
        } catch (RuntimeException e) {
            return "it is not YAML";
        }
        if (!(root instanceof Map<?, ?> m) || !(m.get("doc") instanceof Map<?, ?> doc)) {
            return "it has no doc block";
        }
        if (!(doc.get("summary") instanceof String s) || s.isBlank() || s.contains("\n")) {
            return "doc.summary must be one non-blank line";
        }
        if (!(doc.get("description") instanceof String d) || d.isBlank()) {
            return "doc.description is missing";
        }
        return null;
    }

    private com.ash.drishtiplatform.framework.server.governance.SutraGovernance governance;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void governance(com.ash.drishtiplatform.framework.server.governance.SutraGovernance g) {
        this.governance = g;
    }

    @DeleteMapping("/{id}")
    public Map<String, Object> delete(@PathVariable String id, @RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        if (!GenUiBoards.plausibleId(id) || !boards.delete(who.user(), id)) {
            throw GenUiException.notFound("board");
        }
        audit.delete(who, id);
        return Map.of("board", id, "deleted", true);
    }

    private ResponseEntity<Map<String, Object>> store(Principal who, String id, Map<String, Object> body) {
        if (body == null || !(body.get("sutra") instanceof String text) || text.isBlank()) {
            throw GenUiException.bad("sutra is required: the text of the Sutra");
        }
        Map<String, Object> result = check.verify(who, text);                  // always again, on this node, as the caller
        if (!Boolean.TRUE.equals(result.get("ok"))) {
            audit.check(who, "genui.refuse", id, result);
            Map<String, Object> out = new LinkedHashMap<>(GenUiController.error("RGK-171", "the Sutra does not pass the server's check"));
            out.put("problems", result.get("problems"));
            out.put("summary", result.get("summary"));
            return ResponseEntity.status(422).body(out);
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> plan = (Map<String, Object>) result.get("plan");
        GenUiBoards.Draft draft = new GenUiBoards.Draft(name(text), text, String.valueOf(result.get("sutra_hash")), question(body),
                strings(plan.get("tables")), strings(plan.get("fragments")), body.get("keep") instanceof Boolean k ? k : null);
        GenUiBoards.Board b = id == null ? boards.create(who.user(), draft) : boards.addVersion(who.user(), id, draft).orElseThrow(() -> GenUiException.notFound("board"));
        published(who, b, id == null);
        Map<String, Object> out = summary(b, false);
        out.put("summary", "Board " + b.id() + " v" + b.version());
        return ResponseEntity.ok(out);
    }

    /** The audit event of a stored board; when it cannot be written the board is deleted again (a board or version with no event is never kept). */
    private void published(Principal who, GenUiBoards.Board b, boolean created) {
        try {
            audit.publish(who, b);
        } catch (RuntimeException e) {
            if (created) {
                boards.delete(who.user(), b.id());
            } else {
                boards.deleteVersion(who.user(), b.id(), b.version());
            }
            throw GenUiException.notRecorded();
        }
    }

    /** The question a board shows in its banner: the sender's {@code question}, else its {@code note}; one line of plain words, at most 400 characters (as Ask's). */
    static String question(Map<String, Object> body) {
        Object q = body.get("question") instanceof String s && !s.isBlank() ? s : body.get("note");
        return q instanceof String t ? GenUiAsk.cut(GenUiAsk.flat(t), 400) : "";
    }

    private Map<String, Object> summary(GenUiBoards.Board b, boolean withSutra) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("board", b.id());
        out.put("version", b.version());
        out.put("url", url(b.id()));
        if (b.expiresMs() != null) {
            out.put("expires_minutes", Math.max(0, (b.expiresMs() - System.currentTimeMillis()) / 60_000L));
            out.put("expires_at", Instant.ofEpochMilli(b.expiresMs()).toString());
        }
        out.put("kept", b.kept());
        out.put("name", b.name());
        out.put("fragments", b.fragments());
        out.put("tables", b.tables());
        out.put("sutra_hash", b.hash());
        out.put("created_at", Instant.ofEpochMilli(b.createdMs()).toString());
        out.put("updated_at", Instant.ofEpochMilli(b.updatedMs()).toString());
        if (withSutra) {
            out.put("sutra", b.sutra());
            out.put("question", b.question());
        }
        return out;
    }

    private String url(String id) {
        return boardUrl(urlTemplate, id);
    }

    /** The link of a board: the template with {id} in it, or this server's console page. */
    static String boardUrl(String urlTemplate, String id) {
        String base = urlTemplate.isEmpty() ? ServletUriComponentsBuilder.fromCurrentContextPath().path("/genui/boards/{id}").build().toUriString() : urlTemplate;
        return base.replace("{id}", id);
    }

    static String name(String text) {
        try {
            org.yaml.snakeyaml.nodes.Node root = GenUiYaml.compose(text);
            String n = GenUiCheck.nameOf(root);
            return n.isEmpty() ? "board" : n.length() > 200 ? n.substring(0, 200) : n;
        } catch (RuntimeException e) {
            return "board";
        }
    }

    private static List<String> strings(Object o) {
        return o instanceof List<?> l ? l.stream().map(String::valueOf).toList() : List.of();
    }

    @ExceptionHandler(GenUiException.class)
    ResponseEntity<Map<String, Object>> refused(GenUiException e) {
        return ResponseEntity.status(e.status()).body(GenUiController.error(e.code(), e.getMessage()));
    }

    @ExceptionHandler({org.springframework.http.converter.HttpMessageNotReadableException.class, org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class})
    ResponseEntity<Map<String, Object>> unreadable(Exception e) {
        return ResponseEntity.status(400).body(GenUiController.error("DRS-400", "the request is not readable: a JSON object body, a whole-number version"));
    }
}
