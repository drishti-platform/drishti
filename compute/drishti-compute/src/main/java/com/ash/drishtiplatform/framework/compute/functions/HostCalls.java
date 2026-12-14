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
package com.ash.drishtiplatform.framework.compute.functions;

import com.ash.drishtiplatform.api.engine.EngineException;
import com.ash.drishtiplatform.api.engine.EngineException.Kind;
import com.ash.drishtiplatform.api.engine.FunctionResult;
import com.ash.drishtiplatform.api.engine.Table;
import com.ash.drishtiplatform.api.engine.Worker;
import com.ash.drishtiplatform.framework.compute.ComputeRequest;
import com.ash.drishtiplatform.framework.compute.arrow.ArrowIpc;
import com.ash.drishtiplatform.framework.compute.arrow.ArrowTable;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * What a Python function may ask of the host during its call ({@code ctx.call}, wire frames 9 and 10): one name, {@code function}, whose body is
 * {@code {ref, inputs: {name: file}, params, out}}. The call runs through the catalogue as the person the outer call runs for (the same gate and
 * audit), for a Java function only. Files are the call's own scratch folder; a path that leaves it is refused.
 */
final class HostCalls implements Worker.HostCalls {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final FunctionCatalogue catalogue;
    private final ComputeRequest.Viewer viewer;
    private final Path scratch;

    HostCalls(FunctionCatalogue catalogue, ComputeRequest.Viewer viewer, Path scratch) {
        this.catalogue = catalogue;
        this.viewer = viewer;
        this.scratch = scratch.toAbsolutePath().normalize();
    }

    @Override
    public byte[] call(String name, byte[] body) throws EngineException {
        if (!"function".equals(name)) {
            throw new EngineException("ENG-7002", Kind.FAILED, "the host answers no call named " + name);
        }
        Map<String, Object> m;
        try {
            m = JSON.readValue(body, new TypeReference<Map<String, Object>>() {});
        } catch (IOException e) {
            throw new EngineException("ENG-3007", Kind.REFUSED, "the host call is not a document");
        }
        String ref = String.valueOf(m.get("ref"));
        if (catalogue.kindOf(ref).filter("python"::equals).isPresent()) {
            throw new EngineException("ENG-3006", Kind.REFUSED, "ctx.call reaches Java functions only");
        }
        Map<String, ArrowTable> inputs = new LinkedHashMap<>();
        if (m.get("inputs") instanceof Map<?, ?> in) {
            for (Map.Entry<?, ?> e : in.entrySet()) {
                try {
                    inputs.put(String.valueOf(e.getKey()), ArrowIpc.read(inside(String.valueOf(e.getValue()))));
                } catch (IOException x) {
                    throw new EngineException("ENG-7009", Kind.FAILED, "the input " + e.getKey() + " could not be read as a table file");
                }
            }
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> params = m.get("params") instanceof Map<?, ?> p ? (Map<String, Object>) p : Map.of();
        try (FunctionResult r = catalogue.call(new FunctionCall(ref, inputs, params, viewer, null))) {
            Map<String, Object> answer = new LinkedHashMap<>();
            if (r.value() != null) {
                answer.put("value", r.value());
            } else {
                Table t = r.tables().values().iterator().next();
                Path out = inside(String.valueOf(m.getOrDefault("out", "cb/out")) + "/result.arrows");
                Files.createDirectories(out.getParent());
                ArrowIpc.write(EngineTables.toArrow(t), out);
                answer.put("table", scratch.relativize(out).toString().replace('\\', '/'));
            }
            return JSON.writeValueAsBytes(answer);
        } catch (IOException e) {
            throw new EngineException("ENG-7010", Kind.FAILED, "the answer could not be written as a table file");
        }
    }

    private Path inside(String relative) throws EngineException {
        Path p = scratch.resolve(relative).normalize();
        if (!p.startsWith(scratch) || relative.startsWith("/")) {
            throw new EngineException("ENG-7010", Kind.FAILED, "the file " + relative + " is not under the call's scratch folder");
        }
        return p;
    }
}
