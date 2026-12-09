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
package com.ash.drishtiplatform.framework.server.bi.python;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.framework.identity.bi.BiStore;
import com.ash.drishtiplatform.framework.server.bi.BiAccess;
import com.ash.drishtiplatform.framework.server.bi.BiService;
import com.ash.drishtiplatform.framework.server.bi.report.BiReportProperties;
import com.ash.drishtiplatform.api.kernel.api.security.Principal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Python items (ARCHITECTURE.md §28 › Rūpaka: the original design and every phase as built, section 20.8): finds an item by catalogue id, shipped file name or title, as the caller may read it, and
 * answers its parsed manifest and source. The server stores, versions, reviews and publishes the item like any BI item (publishing checks the manifest and
 * runs its own tests), and runs it on its compute pool {@code python} ({@link PythonRuns}).
 */
public final class PythonItems {

    private final BiService bi;
    private final BiReportProperties props;

    public PythonItems(BiService bi, BiReportProperties props) {
        this.bi = bi;
        this.props = props;
        bi.pythonCheck(body -> parse(body).firstError());
    }

    PythonManifest.Result parse(String body) {
        return PythonManifest.parse(body, props.pythonPackages(), props.pythonMaxSeconds(), props.pythonMaxMemoryMb());
    }

    /** Checks a manifest (the item page's Check button and the designer): every problem found. */
    public Map<String, Object> validate(Principal p, String yaml) {
        bi.requirePower(p, BiAccess.BI);
        PythonManifest.Result r = parse(yaml);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("valid", r.ok());
        out.put("problems", r.problems().stream().map(PythonManifest.Problem::toMap).toList());
        out.put("manifest", r.manifest() == null ? null : r.manifest().toMap());
        out.put("packages", props.pythonPackages());
        return out;
    }

    /**
     * The item {@code ref} as the caller reads it: the published version, or the working draft for those who edit the item. A viewer of a published report runs
     * what was published, whoever they are in the item's workspace ({@code viaReport}: the report is what names it; asked directly, the caller must be able to read it).
     */
    public Map<String, Object> describe(Principal p, String ref, boolean viaReport) {
        bi.requirePower(p, BiAccess.BI);
        BiStore.Item item = find(p, ref);
        if (!viaReport && !bi.mayRead(p, item)) {
            throw new DrishtiException(ErrorCode.BI_NOT_FOUND, "no item '" + ref + "'");
        }
        String body = bi.bodyFor(p, item);
        PythonManifest.Result r = parse(body);
        if (!r.ok()) {
            throw new DrishtiException(ErrorCode.PYTHON_INVALID, "Python item '" + item.title() + "' is not valid: " + r.firstError());
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", item.id());
        out.put("title", item.title());
        out.put("version", item.publishedVersion());
        out.put("status", item.status());
        out.put("draft", !body.equals(bi.publishedBody(item)));
        out.put("manifest", r.manifest().toMap());
        return out;
    }

    /** The tests of a Python item that do not pass, run on the compute pool as {@code p} (the publish gate): one line each; empty when none fails. */
    @SuppressWarnings("unchecked")
    public List<String> failingTests(Principal p, BiStore.Item item, PythonTestRuns tests) {
        PythonManifest.Result r = parse(item.body());
        if (!r.ok() || r.manifest().tests() == null || r.manifest().tests().isEmpty()) {
            return List.of();
        }
        Map<String, Object> result = tests.run(p, r.manifest().toMap());
        List<String> out = new java.util.ArrayList<>();
        for (Map<String, Object> t : (List<Map<String, Object>>) result.get("results")) {
            if (!"pass".equals(t.get("status"))) {
                out.add(t.get("name") + ": " + t.get("message"));
            }
        }
        return out;
    }

    /** A Transform item as the server runs it for a derived dataset: the item, its published version and its manifest. */
    public record TransformItem(String id, String title, int version, PythonManifest.Manifest manifest) {}

    /**
     * The Transform a derived dataset names, as readers get it: the published version (the draft when it was never published). The dataset is what names the
     * item, as a report names its Python item, so the reader needs the dataset, not the item. Refused as {@code DRS-9070} when it is not a transform.
     */
    public TransformItem transform(String ref) {
        BiStore.Item item = find(null, ref);
        String body = bi.sourceBody(item);
        PythonManifest.Result r = parse(body);
        if (!r.ok()) {
            throw new DrishtiException(ErrorCode.PYTHON_INVALID, "Python item '" + item.title() + "' is not valid: " + r.firstError());
        }
        if (!"transform".equals(r.manifest().interfaceKind())) {
            throw new DrishtiException(ErrorCode.PYTHON_INVALID, "Python item '" + item.title() + "' is a " + r.manifest().interfaceKind() + ", not a transform: a derived dataset needs interface: transform");
        }
        return new TransformItem(item.id(), item.title(), item.publishedVersion(), r.manifest());
    }

    private BiStore.Item find(Principal p, String ref) {
        if (ref == null || ref.isBlank()) {
            throw new DrishtiException(ErrorCode.PYTHON_INVALID, "no Python item named");
        }
        List<BiStore.Item> pool = bi.allPythons();
        for (BiStore.Item i : pool) {
            if (i.id().equals(ref) || i.id().equals("file:python:" + ref)) {
                return i;
            }
        }
        for (BiStore.Item i : pool) {
            if (i.title().equalsIgnoreCase(ref)) {
                return i;
            }
        }
        if (p == null) {
            throw new DrishtiException(ErrorCode.PYTHON_INVALID, "no Python item '" + ref + "' (a catalogue id, a file name or a title of a published Python item)");
        }
        BiStore.Item mine = bi.readableItem(p, ref);
        if (!"python".equals(mine.kind())) {
            throw new DrishtiException(ErrorCode.PYTHON_INVALID, "'" + ref + "' is a " + mine.kind() + ", not a Python item");
        }
        return mine;
    }
}
