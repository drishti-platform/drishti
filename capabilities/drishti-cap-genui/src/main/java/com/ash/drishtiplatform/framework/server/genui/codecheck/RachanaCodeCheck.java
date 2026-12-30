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
package com.ash.drishtiplatform.framework.server.genui.codecheck;

import com.ash.drishtiplatform.framework.server.genui.sandbox.CodeCheck;
import com.ash.drishtiplatform.framework.server.genui.sandbox.SandboxFiles;
import com.ash.drishtiplatform.rachana.code.CheckCode;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The server's {@code check_code} (L3 contract 6.3 and 6.4): Rachana's one implementation ({@link CheckCode}), the same code the tools run
 * in the JavaScript build. It reads the render vocabulary the frames are served with ({@link SandboxFiles#VOCABULARY}), and Rachana's own copy
 * of the contract's file when the Elements files are not on the class path (then the sandbox is not healthy and nothing is served anyway).
 * The report's facts, declaration hash and ladder ({@code RGK-212}, Rachana's one decision) are kept: the application check reads the ladder
 * for a generated page's code panels. A layer, never the boundary. Stateless; thread-safe.
 */
public final class RachanaCodeCheck implements CodeCheck {

    private final int maxBytes;
    private final String vocabulary;

    /**
     * @param maxBytes   the largest bundle ({@code drishti.genui.code.bundle.max-bytes})
     * @param vocabulary the text of the vocabulary file, or null for Rachana's copy
     */
    public RachanaCodeCheck(int maxBytes, String vocabulary) {
        this.maxBytes = maxBytes;
        this.vocabulary = vocabulary;
    }

    /** The vocabulary the frames are served with, from the class path, or null when the Elements files are not there. */
    public static String servedVocabulary() {
        try (InputStream in = RachanaCodeCheck.class.getClassLoader().getResourceAsStream(SandboxFiles.RESOURCE_DIR + SandboxFiles.VOCABULARY)) {
            return in == null ? null : new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            return null;
        }
    }

    @Override
    public Result check(String scriptText, Map<String, Object> codePanel) {
        CheckCode.Report r = CheckCode.check(scriptText, codePanel, maxBytes, vocabulary);
        List<Problem> problems = new ArrayList<>(r.problems().size());
        r.problems().forEach(p -> problems.add(new Problem(p.code(), p.line(), p.column(), p.message())));
        return new Result(r.ok(), r.hash() == null ? "" : r.hash(), problems, r.facts(), r.declaration(), r.ladder());
    }

    /** The report with its facts (the ladder's {@code RGK-212} is decided from them), for callers that need more than the verdict. */
    public CheckCode.Report report(String scriptText, Map<String, Object> codePanel) {
        return CheckCode.check(scriptText, codePanel, maxBytes, vocabulary);
    }

    @Override
    public String version() {
        return "rachana-check-code/" + CheckCode.VERSION;
    }
}
