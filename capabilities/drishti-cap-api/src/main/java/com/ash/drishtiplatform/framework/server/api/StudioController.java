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

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.framework.engine.ViewPipeline;
import com.ash.drishtiplatform.rachana.view.ViewModel;
import com.ash.drishtiplatform.framework.rachana.RachanaProperties;
import com.ash.drishtiplatform.framework.rachana.SutraRegistry;
import com.ash.drishtiplatform.rachana.SutraWriter;
import com.ash.drishtiplatform.rachana.model.Sutra;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import java.io.IOException;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Sutra Studio: read a Sutra's source, preview an unsaved Sutra against any entity, start a Sutra from
 * what inference makes of an entity, and (where enabled, for authors) save.
 */
@RestController
@RequestMapping("/api/v1")
public class StudioController {

    /**
     * @param yaml the Sutra text
     * @param kind the entity kind to preview against
     * @param id the entity id
     */
    public record PreviewRequest(String yaml, String kind, String id, com.fasterxml.jackson.databind.JsonNode document) {}

    /**
     * @param kind entity kind the pasted document is
     * @param id identifier to show
     * @param document the pasted JSON
     * @param name name for the new Sutra
     */
    public record InferRequest(String kind, String id, com.fasterxml.jackson.databind.JsonNode document, String name) {}

    private com.ash.drishtiplatform.api.EntityDocument pasted(String kind, String id, com.fasterxml.jackson.databind.JsonNode json) {
        if (json == null || !json.isObject()) {
            throw new DrishtiException(ErrorCode.INVALID_JSON, "sample JSON must be an object");
        }
        var data = codec.read(json.toString());
        return new com.ash.drishtiplatform.api.EntityDocument(EntityRef.of(kind, id == null || id.isBlank() ? "SAMPLE" : id), data,
                new com.ash.drishtiplatform.api.Provenance("studio sample JSON", 0, java.time.Instant.now(), false));
    }

    private final SutraRegistry sutras;
    private final ViewPipeline pipeline;
    private final RachanaProperties props;
    private final Entitlements entitlements;
    private final SutraWriter writer = new SutraWriter();
    private final com.ash.drishtiplatform.framework.common.JsonCodec codec;
    private final com.ash.drishtiplatform.framework.server.governance.SutraGovernance governance;

    public StudioController(SutraRegistry sutras, ViewPipeline pipeline, RachanaProperties props, Entitlements entitlements,
            com.ash.drishtiplatform.framework.common.JsonCodec codec, com.ash.drishtiplatform.framework.server.governance.SutraGovernance governance) {
        this.governance = governance;
        this.codec = codec;
        this.sutras = sutras;
        this.pipeline = pipeline;
        this.props = props;
        this.entitlements = entitlements;
    }

    private com.ash.drishtiplatform.framework.server.rachana.RachanaAsCaller asCaller;

    /** What the caller may use of Rachana: unwired, a check answers closed ({@link com.ash.drishtiplatform.framework.server.rachana.RachanaAsCaller#of}). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void asCaller(com.ash.drishtiplatform.framework.server.rachana.RachanaAsCaller r) {
        this.asCaller = r;
    }

    /** The Sutra text checked as the caller may use Rachana: a function or panel kind of a module that is not theirs is unknown. */
    private Sutra checked(String yaml, Principal who) {
        return sutras.check(yaml, com.ash.drishtiplatform.framework.server.rachana.RachanaAsCaller.of(asCaller, who));
    }

    /** The text of a loaded Sutra; one the caller may not know of ({@link com.ash.drishtiplatform.framework.server.rachana.SutraSeen}) is read as one that does not exist. */
    @GetMapping(path = "/sutras/{name}/{version}/source", produces = "text/yaml")
    public String source(@PathVariable String name, @PathVariable int version, @RequestAttribute(Principal.ATTRIBUTE) Principal principal) {
        return sutras.get(name, version).filter(s -> com.ash.drishtiplatform.framework.server.rachana.SutraSeen.seen(sutras, entitlements, principal, s)).flatMap(s -> sutras.source(name, version))
                .orElseThrow(() -> new DrishtiException(ErrorCode.SUTRA_NOT_FOUND, name + "@" + version));
    }

    @PostMapping("/studio/preview")
    public ViewModel preview(@RequestBody PreviewRequest req, AsOf asOf, @RequestAttribute(Principal.ATTRIBUTE) Principal principal,
            jakarta.servlet.http.HttpServletRequest request) {
        com.ash.drishtiplatform.rachana.control.ControlValues controls = com.ash.drishtiplatform.rachana.control.ControlValues.of(request.getParameterMap());
        boolean pasted = req.document() != null && !req.document().isNull();
        if (req.yaml() == null) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "'yaml' is required: the Sutra text to preview");
        }
        if (req.kind() == null || req.kind().isBlank()) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "'kind' is required: the kind of entity to preview against");
        }
        if (!pasted && (req.id() == null || req.id().isBlank())) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "'id' is required: the entity to preview against (or a pasted 'document')");
        }
        Sutra s = checked(req.yaml(), principal);
        java.util.function.Predicate<String> mayOpen = k -> entitlements.mayOpen(principal, k);
        if (pasted) {
            // designing is open to every signed-in user: the kind of a pasted document is a label, not a permission
            return entitlements.restrict(principal, pipeline.builtPreview(java.util.Optional.of(s), pasted(req.kind(), req.id(), req.document()),
                    entitlements.viewer(principal, request), controls).view());
        }
        entitlements.requireOpen(principal, req.kind());   // a stored entity is data, not design
        return entitlements.restrict(principal,
                pipeline.preview(s, EntityRef.of(req.kind(), req.id()), asOf, entitlements.viewer(principal, request), controls));
    }

    @GetMapping(path = "/studio/inferred/{kind}/{id}", produces = "text/yaml")
    public String inferred(@PathVariable String kind, @PathVariable String id, @RequestParam(defaultValue = "") String name, AsOf asOf,
            @RequestAttribute(Principal.ATTRIBUTE) Principal principal) {
        entitlements.requireOpen(principal, kind);
        String n = name.isBlank() ? kind + "-custom" : name;
        return "# Started from what inference makes of " + kind + " " + id + ". Edit freely.\n"
                + writer.write(pipeline.inferred(EntityRef.of(kind, id), asOf), n, 1);
    }

    @PostMapping(path = "/studio/inferred", produces = "text/yaml")
    public String inferredFromSample(@RequestBody InferRequest req, @RequestAttribute(Principal.ATTRIBUTE) Principal principal) {
        String n = req.name() == null || req.name().isBlank() ? req.kind() + "-custom" : req.name();
        return "# Started from what inference makes of a pasted " + req.kind() + " document. Edit freely.\n"
                + writer.write(pipeline.inferred(pasted(req.kind(), req.id(), req.document())), n, 1);
    }

    @GetMapping("/studio/settings")
    public Map<String, Object> settings(@RequestAttribute(Principal.ATTRIBUTE) Principal principal) {
        return Map.of("save", props.studioSave() && entitlements.mayAuthor(principal), "review", governance.enabled(),
                "approve", entitlements.mayApprove(principal), "author", entitlements.mayAuthor(principal), "level", com.ash.drishtiplatform.framework.rachana.DrishtiRachana.level());
    }

    /**
     * Saves a Sutra from Studio. With governance on (the default) it becomes a proposal for review ({@code 202} with the
     * proposal); otherwise it is written and goes live at once.
     */
    @PostMapping(path = "/sutras", consumes = {"text/yaml", "application/yaml", MediaType.TEXT_PLAIN_VALUE})
    public org.springframework.http.ResponseEntity<?> save(@RequestBody String yaml, @RequestParam(required = false) String note,
            @RequestAttribute(Principal.ATTRIBUTE) Principal principal) throws IOException {
        if (!props.studioSave()) {
            throw new DrishtiException(ErrorCode.FORBIDDEN, "saving from Studio is disabled (drishti.rachana.studio-save)");
        }
        if (!entitlements.mayAuthor(principal)) {
            throw new DrishtiException(ErrorCode.FORBIDDEN, principal.user() + " is not a Sutra author");
        }
        if (governance.enabled()) {
            var pr = governance.propose(yaml, note, principal);
            return org.springframework.http.ResponseEntity.accepted().body(Map.of("proposal", Map.of("id", pr.id(), "name", pr.name(),
                    "version", pr.version(), "status", pr.status())));
        }
        Sutra c = checked(yaml, principal);                            // what the author may use; the save then writes the file
        if (!com.ash.drishtiplatform.framework.server.rachana.SutraSeen.seenName(sutras, entitlements, principal, c.name())) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, c.name() + " is taken: choose another name");
        }
        Sutra s = sutras.save(yaml);
        return org.springframework.http.ResponseEntity.ok(new ApiDtos.SutraInfo(s.name(), s.version(), sutras.versions(s.name()), s.domain(),
                s.match().kind(), s.match().where(), s.match().priority()));
    }
}
