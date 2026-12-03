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
package com.ash.drishti.server.genui;

import com.ash.drishti.kernel.api.security.Principal;
import com.ash.rachana.view.ViewModel;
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
     * this one adds none (the rows it draws are read, and logged, as any table read is).
     */
    @GetMapping("/{id}/view")
    public ViewModel view(@PathVariable String id, @RequestParam(name = "version", required = false) Integer version, @RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        GenUiBoards.Board b = GenUiBoards.plausibleId(id) ? boards.get(who.user(), id, version).orElse(null) : null;
        if (b == null || views == null) {
            throw GenUiException.notFound("board");
        }
        return views.view(who, id, b.sutra());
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
        GenUiBoards.Draft draft = new GenUiBoards.Draft(name(text), text, String.valueOf(result.get("sutra_hash")), body.get("question") instanceof String q ? q : "",
                strings(plan.get("tables")), strings(plan.get("fragments")), Boolean.TRUE.equals(body.get("keep")));
        GenUiBoards.Board b = id == null ? boards.create(who.user(), draft) : boards.addVersion(who.user(), id, draft).orElseThrow(() -> GenUiException.notFound("board"));
        audit.publish(who, b);
        Map<String, Object> out = summary(b, false);
        out.put("summary", "Board " + b.id() + " v" + b.version());
        return ResponseEntity.ok(out);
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
            org.yaml.snakeyaml.nodes.Node root = new org.yaml.snakeyaml.Yaml(new org.yaml.snakeyaml.LoaderOptions()).compose(new java.io.StringReader(text));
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
