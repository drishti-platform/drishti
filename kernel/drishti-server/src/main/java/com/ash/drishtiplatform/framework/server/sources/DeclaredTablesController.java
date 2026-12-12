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
package com.ash.drishtiplatform.framework.server.sources;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.api.kernel.data.TableScope;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.common.sources.PathWords;
import com.ash.drishtiplatform.framework.common.sources.SourceRoots;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Declared tables over HTTP (PREVIEW: listed as preview in the API surface, not under the 1.0 promise; docs/guides/DATA_GUIDE.md, "Declared
 * tables"). The roots the caller may use are {@code GET /api/v1/sources/roots}; this controller adds
 * {@code POST /api/v1/sources/inspect} (a file's proposed columns and a typed preview), {@code GET|POST /api/v1/tables/external},
 * {@code GET /api/v1/tables/external/{name}/preview}, {@code POST /api/v1/tables/external/{name}/refresh} and
 * {@code DELETE /api/v1/tables/external/{name}}. {@code scope} is {@code personal} (the default: the caller's own) or {@code shared} (an
 * administrator only); no call can name another person, so the scope is always the caller's. Every call goes through {@link DeclaredTables}
 * with the caller's name and the permission {@code sources:declare:<root>}, and every refusal is in words without a server path.
 */
@RestController
public class DeclaredTablesController {

    private final Entitlements entitlements;
    private final Supplier<DeclaredTables> store;

    @org.springframework.beans.factory.annotation.Autowired
    DeclaredTablesController(Entitlements entitlements, DeclaredTables store) {
        this(entitlements, () -> store);
    }

    DeclaredTablesController(Entitlements entitlements, Supplier<DeclaredTables> store) {
        this.entitlements = entitlements;
        this.store = store;
    }

    private SourceRoots.Access access(Principal p) {
        return SourceRoots.access(entitlements.isAdmin(p), s -> entitlements.holds(p, s), p.user());
    }

    private static String user(Principal p) {
        if (p == null || p.user() == null || p.user().isBlank()) {
            throw new DrishtiException(ErrorCode.UNAUTHENTICATED, "sign in to declare tables");
        }
        return p.user();
    }

    private static TableScope scope(String scope, Principal p) {
        if (scope == null || scope.isBlank() || "personal".equals(scope)) {
            return TableScope.personal(user(p));
        }
        if ("shared".equals(scope)) {
            return TableScope.SHARED;
        }
        throw new DrishtiException(ErrorCode.BAD_REQUEST, "scope is 'personal' or 'shared'");
    }

    private static String str(Map<String, Object> body, String key) {
        Object o = body.get(key);
        return o == null ? null : o.toString();
    }

    private static int rows(Object o, int fallback) {
        if (o == null) {
            return fallback;
        }
        try {
            return Math.max(0, Math.min(1000, Integer.parseInt(o.toString())));
        } catch (NumberFormatException e) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "rows is a number");
        }
    }

    /** Runs a call and says its failure in words with no server path (an engine's own message may name one). */
    private static <T> T words(Supplier<T> call) {
        try {
            return call.get();
        } catch (DrishtiException e) {
            throw e.getMessage() == null ? e : new DrishtiException(e.errorCode(), PathWords.hide(e.getMessage()));
        }
    }

    /** Body: {@code root}, {@code path}, optional {@code rows} (default 20). */
    @PostMapping("/api/v1/sources/inspect")
    public Map<String, Object> inspect(@RequestBody Map<String, Object> body, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        user(p);
        return words(() -> view(store.get().inspect(access(p), str(body, "root"), str(body, "path"), rows(body.get("rows"), 20))));
    }

    /** The caller's personal tables and every shared one ({@code scope} narrows to one). */
    @GetMapping("/api/v1/tables/external")
    public Map<String, Object> list(@RequestParam(value = "scope", required = false) String scope, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        List<Map<String, Object>> out = new ArrayList<>();
        DeclaredTables s = store.get();
        String me = user(p);
        if (scope == null || scope.isBlank() || "personal".equals(scope)) {
            s.list(me, TableScope.personal(me)).forEach(e -> out.add(entry(e)));
        }
        if (scope == null || scope.isBlank() || "shared".equals(scope)) {
            s.list(me, TableScope.SHARED).forEach(e -> out.add(entry(e)));
        }
        if (scope != null && !scope.isBlank() && !"personal".equals(scope) && !"shared".equals(scope)) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "scope is 'personal' or 'shared'");
        }
        return Map.of("tables", out);
    }

    /** Body: {@code name}, {@code root}, {@code path}, optional {@code scope}, {@code types} (column to type), {@code says}, {@code replace}. */
    @PostMapping("/api/v1/tables/external")
    public Map<String, Object> declare(@RequestBody Map<String, Object> body, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        String me = user(p);
        Map<String, String> types = new LinkedHashMap<>();
        if (body.get("types") instanceof Map<?, ?> m) {
            m.forEach((k, v) -> types.put(String.valueOf(k), String.valueOf(v)));
        }
        DeclaredTables s = store.get();
        return words(() -> entry(s.declare(access(p), me, scope(str(body, "scope"), p), str(body, "name"), str(body, "root"), str(body, "path"), types,
                str(body, "says"), Boolean.parseBoolean(String.valueOf(body.get("replace"))))));
    }

    /** The first rows of a declared table's file, cast to its declared types. */
    @GetMapping("/api/v1/tables/external/{name}/preview")
    public Map<String, Object> preview(@PathVariable("name") String name, @RequestParam(value = "scope", required = false) String scope,
            @RequestParam(value = "rows", required = false) String rows, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        return words(() -> view(store.get().preview(access(p), user(p), scope(scope, p), name, rows(rows, 20))));
    }

    /** Reads the file again; the answer carries the drift in words; {@code accept=true} takes the file's columns as they are now. */
    @PostMapping("/api/v1/tables/external/{name}/refresh")
    public Map<String, Object> refresh(@PathVariable("name") String name, @RequestParam(value = "scope", required = false) String scope,
            @RequestParam(value = "accept", defaultValue = "false") boolean accept, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        DeclaredTables s = store.get();
        return words(() -> {
            DeclaredTables.Refresh r = s.refresh(access(p), user(p), scope(scope, p), name, accept);
            Map<String, Object> m = entry(r.entry());
            m.put("fileChanged", r.fileChanged());
            m.put("words", r.words());
            return m;
        });
    }

    /** Deletes the declaration; the file is never touched. */
    @DeleteMapping("/api/v1/tables/external/{name}")
    public Map<String, Object> delete(@PathVariable("name") String name, @RequestParam(value = "scope", required = false) String scope,
            @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        boolean gone = words(() -> store.get().delete(access(p), user(p), scope(scope, p), name));
        if (!gone) {
            throw new DrishtiException(ErrorCode.ENTITY_NOT_FOUND, "no table '" + name + "' is declared in that scope");
        }
        return Map.of("deleted", name);
    }

    private Map<String, Object> entry(DeclaredEntry e) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", e.id());
        m.put("name", e.name());
        m.put("scope", e.owner() == null ? "shared" : "personal");
        m.put("root", e.root());
        m.put("path", e.path());
        m.put("format", e.format());
        m.put("columns", e.columns());
        m.put("says", e.says());
        m.put("declaredAt", e.declaredAt());
        m.put("refreshedAt", e.refreshedAt());
        m.put("drifted", e.drifted());
        m.put("drift", e.driftWords());
        return m;
    }

    private static Map<String, Object> view(FileInspection f) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("format", f.format());
        m.put("columns", f.columns());
        m.put("preview", f.preview());
        m.put("size", f.size());
        return m;
    }
}
