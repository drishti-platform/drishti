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
package com.ash.drishtiplatform.framework.server.genui.sandbox;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.function.Function;

/**
 * The frame's own files, from the vendored Elements release (L3 contract 1.0, section 4.4): the node builder {@code drishti_sandbox_nodes.js}
 * (the first script of the frame document), the frame runtime {@code drishti_sandbox_frame.js}
 * and its sheet {@code drishti_sandbox_frame.css}, the worker prelude {@code drishti_sandbox_worker.js}, the vocabulary
 * {@code drishti_render-vocabulary-1.json} (the contract's {@code render-vocabulary-1.json}, byte for byte), and in harness mode the audit script {@code drishti_sandbox_audit.js}; each checked at start-up against
 * {@code drishti_sandbox_manifest.json} ({@code {contract, files: {name: sha256}}}). A missing file, a mismatch or another contract major
 * leaves the files unusable: the frame service then refuses to serve ({@code FRAME-503}) and {@code status} says why.
 */
public final class SandboxFiles {

    public static final String MANIFEST = "drishti_sandbox_manifest.json";
    public static final String FRAME_JS = "drishti_sandbox_frame.js";
    /** The one node builder, split out of the frame runtime (Elements s15/node-builder): inlined before it, its hash in {@code script-src}. */
    public static final String NODES_JS = "drishti_sandbox_nodes.js";
    public static final String FRAME_CSS = "drishti_sandbox_frame.css";
    public static final String PRELUDE = "drishti_sandbox_worker.js";
    public static final String VOCABULARY = "drishti_render-vocabulary-1.json";
    public static final String AUDIT = "drishti_sandbox_audit.js";
    /** Where the build puts them on the class path (copied from the vendored Elements release). */
    public static final String RESOURCE_DIR = "elements/sandbox/";

    private static final ObjectMapper JSON = new ObjectMapper();

    private final String problem;
    private final String nodesJs;
    private final String frameJs;
    private final String frameCss;
    private final String prelude;
    private final String audit;
    private final String vocabularyBlock;
    private final JsonNode limits;

    private SandboxFiles(String problem, String nodesJs, String frameJs, String frameCss, String prelude, String audit, String vocabularyBlock, JsonNode limits) {
        this.problem = problem;
        this.nodesJs = nodesJs;
        this.frameJs = frameJs;
        this.frameCss = frameCss;
        this.prelude = prelude;
        this.audit = audit;
        this.vocabularyBlock = vocabularyBlock;
        this.limits = limits;
    }

    /** The files from the class path. */
    public static SandboxFiles fromClassPath(boolean harness) {
        return load(name -> {
            try (InputStream in = SandboxFiles.class.getClassLoader().getResourceAsStream(RESOURCE_DIR + name)) {
                return in == null ? null : in.readAllBytes();
            } catch (IOException e) {
                return null;
            }
        }, harness);
    }

    /** @param read a file's bytes by name, or null when it is not there */
    public static SandboxFiles load(Function<String, byte[]> read, boolean harness) {
        byte[] m = read.apply(MANIFEST);
        if (m == null) {
            return broken("the Elements release has no sandbox files (" + MANIFEST + ")");
        }
        JsonNode manifest;
        try {
            manifest = JSON.readTree(m);
        } catch (IOException e) {
            return broken(MANIFEST + " is not JSON");
        }
        String contract = manifest.path("contract").asText("");
        if (!contract.equals("1") && !contract.startsWith("1.")) {
            return broken("the Elements sandbox files speak contract " + contract + ", this server " + SandboxSettings.CONTRACT);
        }
        List<String> names = harness ? List.of(FRAME_JS, FRAME_CSS, PRELUDE, VOCABULARY, NODES_JS, AUDIT) : List.of(FRAME_JS, FRAME_CSS, PRELUDE, VOCABULARY, NODES_JS);
        String[] text = new String[names.size()];
        for (int i = 0; i < names.size(); i++) {
            String n = names.get(i);
            byte[] b = read.apply(n);
            String want = manifest.path("files").path(n).asText("");
            if (b == null) {
                return broken("the Elements sandbox file " + n + " is missing");
            }
            if (!BundleStore.hex(b).equals(want)) {
                return broken("the Elements sandbox file " + n + " does not match its hash in " + MANIFEST);
            }
            try {
                text[i] = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
                        .decode(java.nio.ByteBuffer.wrap(b)).toString();
            } catch (CharacterCodingException e) {
                return broken("the Elements sandbox file " + n + " is not UTF-8");
            }
        }
        if (text[0].contains("</script") || text[1].contains("</style") || text[4].contains("</script") || harness && text[5].contains("</script")) {
            return broken("an Elements sandbox file would end its own element");
        }
        ObjectNode vocab;
        try {
            if (!(JSON.readTree(text[3]) instanceof ObjectNode v)) {
                return broken(VOCABULARY + " is not a JSON object");
            }
            vocab = v;
        } catch (IOException e) {
            return broken(VOCABULARY + " is not JSON");
        }
        JsonNode limits = vocab.path("limits");
        vocab.remove(List.of("_comment", "never", "specialKinds"));
        return new SandboxFiles(null, text[4], text[0], text[1], text[2], harness ? text[5] : null, FrameDocument.block(vocab.toString()), limits.deepCopy());
    }

    private static SandboxFiles broken(String why) {
        return new SandboxFiles(why, null, null, null, null, null, null, null);
    }

    /** Why the files cannot be used, or null when they can. */
    public String problem() {
        return problem;
    }

    String nodesJs() {
        return nodesJs;
    }

    String frameJs() {
        return frameJs;
    }

    String frameCss() {
        return frameCss;
    }

    String prelude() {
        return prelude;
    }

    String audit() {
        return audit;
    }

    String vocabularyBlock() {
        return vocabularyBlock;
    }

    JsonNode limits() {
        return limits;
    }

    /** {@code 'sha256-<base64>'} of a text's UTF-8 bytes, as a policy names an inline element. */
    static String policyHash(String text) {
        try {
            byte[] h = java.security.MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            return "'sha256-" + Base64.getEncoder().encodeToString(h) + "'";
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
