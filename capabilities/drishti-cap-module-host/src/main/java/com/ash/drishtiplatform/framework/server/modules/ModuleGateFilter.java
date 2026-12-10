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
package com.ash.drishtiplatform.framework.server.modules;

import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.registry.AccessRegistry;
import com.ash.drishtiplatform.framework.registry.ModuleManifest;
import com.ash.drishtiplatform.framework.registry.Subject;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.module.runtime.Contributions;
import com.ash.drishtiplatform.framework.server.modules.host.ModuleCallGuard;
import com.ash.drishtiplatform.framework.server.security.RequestPaths;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * The API of a module that is not loaded here answers {@code 404 DRS-1025} in words, and the API of a function that is off (its module off,
 * or switched off by an administrator) {@code 404 DRS-1026}; a function the person may not use answers {@code 403 DRS-1027} (everyone may,
 * until per-person grants in 2.9.11.i). A function that is off only because a data need is unserved answers {@code 409 DRS-1035} with the
 * need (it is here and explains itself; binding the data turns it on). The API of a module (docs/architecture/KERNEL_AND_MODULES.md section 19.2: "404
 * module not licensed" for a module that is off), never a bare 404 and never 403: nothing is forbidden, the module is not here. The
 * module's prefixes come from its manifest; whether it was loaded is decided at start.
 */
public final class ModuleGateFilter extends OncePerRequestFilter {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final AccessRegistry registry;
    private final Predicate<String> loaded;
    private final Supplier<ModuleCallGuard> guard;
    private final Function<Principal, Subject> subjectOf;
    private final Supplier<AuditLog> audit;
    private final ModuleTraffic traffic;
    private final Predicate<HttpServletRequest> kernelAnswers;
    private final Supplier<Map<String, String>> offered;

    /**
     * @param registry  the access registry (which module answers a path, and why it is off)
     * @param loaded    whether a module's code was loaded at this server's start
     * @param subjectOf the person as the registry asks about them ({@code Entitlements.subject}: the one place a Subject is made)
     */
    public ModuleGateFilter(AccessRegistry registry, Predicate<String> loaded, Function<Principal, Subject> subjectOf) {
        this(registry, loaded, () -> null, subjectOf, () -> null);
    }

    /**
     * As above, with the module call guard (null from the supplier: none): a module's routes that failed refuse, and a fault is answered;
     * and the audit log (null from the supplier: none) a refusal for a person who is not entitled is recorded in.
     */
    public ModuleGateFilter(AccessRegistry registry, Predicate<String> loaded, Supplier<ModuleCallGuard> guard, Function<Principal, Subject> subjectOf,
            Supplier<AuditLog> audit) {
        this(registry, loaded, guard, subjectOf, audit, new ModuleTraffic());
    }

    /**
     * As above, counting each request into the API of the module that answers it ({@link ModuleTraffic}, i9f MM06): a module whose gate a
     * remove closed answers {@code 404 DRS-1025} ("being removed"), and a remove waits for the requests already inside.
     */
    public ModuleGateFilter(AccessRegistry registry, Predicate<String> loaded, Supplier<ModuleCallGuard> guard, Function<Principal, Subject> subjectOf,
            Supplier<AuditLog> audit, ModuleTraffic traffic) {
        this(registry, loaded, guard, subjectOf, audit, traffic, r -> false, Map::of);
    }

    /**
     * The one module-off answer. A request under the {@code api.prefix} a module's manifest declares answers in words
     * ({@code 404 DRS-1025}: "the <id> module is off on this site: ask an administrator to turn it on") when that module is off here or is
     * not installed, never a bare 404; a path under that prefix that the kernel itself answers (a platform path such as the model-query
     * and run facades, which share the prefix) keeps working.
     *
     * @param kernelAnswers whether a handler of the kernel's own (not a module's, not the static-resource fallback) answers the request
     * @param offered       {@code /api/v1/<prefix>} to the module id, of the packages the folders offer that are not installed (their manifests)
     */
    public ModuleGateFilter(AccessRegistry registry, Predicate<String> loaded, Supplier<ModuleCallGuard> guard, Function<Principal, Subject> subjectOf,
            Supplier<AuditLog> audit, ModuleTraffic traffic, Predicate<HttpServletRequest> kernelAnswers, Supplier<Map<String, String>> offered) {
        this.kernelAnswers = kernelAnswers;
        this.offered = offered;
        this.traffic = traffic;
        this.registry = registry;
        this.loaded = loaded;
        this.guard = guard;
        this.subjectOf = subjectOf;
        this.audit = audit;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !RequestPaths.routed(request).startsWith("/api/");
    }

    /** A refusal of the gate, as its problem says it (the module's operations refuse with the same, KERNEL_AND_MODULES.md 2.3). */
    public record Refusal(int status, String code, String title, String detail, String key, String value) {
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain) throws ServletException, IOException {
        Principal p = req.getAttribute(Principal.ATTRIBUTE) instanceof Principal x ? x : null;
        Optional<Refusal> r = verdict(RequestPaths.routed(req), p);
        if (r.isPresent() && notLoaded(r.get()) && kernelAnswers.test(req)) {
            r = Optional.empty();                                         // a platform path under the module's prefix: the kernel answers it, module on or off
        }
        if (r.isEmpty()) {
            r = notInstalled(RequestPaths.routed(req), req);
        }
        if (r.isPresent()) {
            problem(res, r.get());
            return;
        }
        String path = RequestPaths.routed(req);
        ModuleCallGuard owner = guard.get();                            // the registry forgets a module at its swap, its mounted routes go at its unload
        Optional<String> module = registry.moduleOfApi(path).or(() -> owner == null ? Optional.empty() : owner.moduleOfPath(path));
        if (module.isEmpty()) {
            pass(req, res, chain, path);
            return;
        }
        if (!traffic.enter(module.get())) {
            problem(res, new Refusal(404, "DRS-1025", "module off", "the module '" + module.get() + "' is being removed from this server: "
                    + "new requests are refused while the requests already inside finish", "module", module.get()));
            return;
        }
        boolean held = false;
        try {
            pass(req, res, chain, path);
            if (req.isAsyncStarted()) {                                  // an async or streamed answer: counted until it completes (fix D1)
                traffic.holdUntilComplete(module.get(), req.getAsyncContext());
                held = true;
            }
        } finally {
            if (!held) {
                traffic.exit(module.get());
            }
        }
    }

    /** The refusal is "the module is not loaded here" (not a failed module, not one being removed). */
    private boolean notLoaded(Refusal r) {
        return "DRS-1025".equals(r.code()) && "module".equals(r.key()) && !loaded.test(r.value());
    }

    /**
     * A package the folders offer that is not installed, whose declared prefix holds the path, and that no handler of the kernel answers: the
     * module is off here ({@code 404 DRS-1025} in words). Empty for a path of an installed module (the registry's own rule) or of none.
     */
    private Optional<Refusal> notInstalled(String path, HttpServletRequest req) {
        if (registry.moduleOfApi(path).isPresent()) {
            return Optional.empty();
        }
        for (Map.Entry<String, String> e : offered.get().entrySet()) {
            String q = e.getKey().endsWith("/") ? e.getKey().substring(0, e.getKey().length() - 1) : e.getKey();
            if (path.equals(q) || path.startsWith(q + "/") || path.startsWith(q + ".")) {
                return kernelAnswers.test(req) ? Optional.empty() : Optional.of(offWords(e.getValue()));
            }
        }
        return Optional.empty();
    }

    /** The words of a module that is off or not installed: coded, and said to an administrator. */
    static Refusal offWords(String id) {
        return new Refusal(404, "DRS-1025", "module off", "the " + id + " module is off on this site: ask an administrator to turn it on", "module", id);
    }

    private void pass(HttpServletRequest req, HttpServletResponse res, FilterChain chain, String path) throws ServletException, IOException {
        ModuleCallGuard g = guard.get();
        Optional<String> owner = g == null ? Optional.empty() : g.moduleOfPath(path);
        if (owner.isEmpty()) {
            chain.doFilter(req, res);
            return;
        }
        Optional<ModuleCallGuard.Fault> f = g.route(owner.get(), req.getMethod() + " " + path, () -> chain.doFilter(req, res));
        if (f.isPresent() && !res.isCommitted()) {
            res.reset();
            ModuleCallGuard.Fault x = f.get();
            problem(res, new Refusal(x.status(), x.code(), x.status() == 503 ? "module failed" : x.status() == 404 ? "module off" : "module fault",
                    x.words(), "module", owner.get()));
        }
    }

    /** A call into a module from the kernel's typed operations: through the call guard when there is one. */
    public <T> T guarded(String module, String what, Supplier<T> body) {
        ModuleCallGuard g = guard.get();
        return g == null ? body.get() : g.run(module, Contributions.Surface.ROUTE, what, body);
    }

    /** The module's routes are out (the call guard took them out): the refusal the route answers, empty when they answer. */
    private Optional<Refusal> failed(String module) {
        ModuleCallGuard g = guard.get();
        return g == null ? Optional.empty() : g.refused(module, Contributions.Surface.ROUTE)
                .map(f -> new Refusal(503, f.code(), "module failed", f.words(), "module", module));
    }

    /**
     * The gate's rule for an API path and the person asking (null: not known yet): the module that answers it is not loaded here
     * ({@code 404 DRS-1025}), its function waits for data ({@code 409 DRS-1035}), is off ({@code 404 DRS-1026}) or not the person's
     * ({@code 403 DRS-1027}); empty when the request may go on.
     */
    public Optional<Refusal> verdict(String path, Principal p) {
        Optional<String> module = registry.moduleOfApi(path);
        if (module.isPresent() && !loaded.test(module.get())) {
            return Optional.of(off(module.get()));
        }
        Optional<String> failedModule = guard.get() == null ? Optional.empty() : guard.get().moduleOfPath(path);
        if (module.isEmpty() && failedModule.isPresent() && registry.module(failedModule.get()).isEmpty()) {
            // fix S2: routes still mounted for a module the registry no longer knows (between a swap and its unload): fail closed, never
            // pass without the entitlement check
            return Optional.of(off(failedModule.get()));
        }
        if (failedModule.isPresent()) {
            Optional<Refusal> f = failed(failedModule.get());
            if (f.isPresent()) {
                return f;
            }
        }
        Optional<String> function = registry.functionOfApi(path);
        Optional<String> owner = module.or(() -> function.flatMap(registry::moduleOfFunction));
        if (owner.isPresent() && registry.moduleOn(owner.get())) {
            Optional<Refusal> no = notEntitled(owner.get(), function.orElse(null), path, p);
            if (no.isPresent()) {
                return no;
            }
        }
        if (function.isEmpty()) {
            return Optional.empty();
        }
        String w = function.get();
        Optional<String> off = registry.functionOffReason(w);
        Optional<String> data = registry.dataGateReason(w);
        if (data.isPresent()) {             // waiting for data, not gone: said with what to bind and where (KERNEL_AND_MODULES.md 5.6)
            return Optional.of(new Refusal(409, "DRS-1035", "needs data", data.get() + " (Admin -> Data bindings)", "function", w));
        }
        if (off.isPresent()) {
            return Optional.of(new Refusal(404, "DRS-1026", "function off", "the function " + w + " is not on here: " + off.get(), "function", w));
        }
        if (p != null && !registry.functionAllowed(subjectOf.apply(p), w)) {
            return Optional.of(new Refusal(403, "DRS-1027", "function not allowed", w + " is not available to you: ask your administrator", "function", w));
        }
        return Optional.empty();
    }

    /**
     * The person is not entitled to the module (the i9f module model, section 3.3): {@code 403 DRS-1027} in the words of the function, or of
     * the API without one; the answer names no module, and the refusal is audited. No person (not signed in) is refused as well.
     */
    private Optional<Refusal> notEntitled(String module, String function, String path, Principal p) {
        if (ModuleManifest.CORE.equals(module) || p != null && registry.moduleAllowed(subjectOf.apply(p), module)) {
            return Optional.empty();
        }
        AuditLog log = audit.get();
        if (log != null) {
            log.record(p == null ? "" : p.user(), "module-denied", "module/" + module, "not entitled | " + path);
        }
        return Optional.of(function != null
                ? new Refusal(403, "DRS-1027", "function not allowed", function + " is not available to you: ask your administrator", "function", function)
                : new Refusal(403, "DRS-1027", "not allowed", "this is not available to you: ask your administrator", "", ""));
    }

    /** The gate's rule for a module by its id: a module the registry knows that is not loaded here refuses as its API does. */
    public Optional<Refusal> verdictOfModule(String id) {
        if (registry.module(id).isPresent() && !loaded.test(id)) {
            return Optional.of(off(id));
        }
        return failed(id);
    }

    private Refusal off(String id) {
        String why = registry.module(id).map(s -> s.on() ? "it was off when this server started; it loads at the next start" : s.reason())
                .orElse("it is not installed");
        String how = " (an administrator switches it on in Admin, Modules, then it loads at the next start)";
        return new Refusal(404, "DRS-1025", "module off", "the module '" + id + "' is not on here: " + why + how, "module", id);
    }

    private static void problem(HttpServletResponse res, Refusal r) throws IOException {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("type", "about:blank");
        p.put("title", r.title());
        p.put("status", r.status());
        p.put("detail", r.code() + " " + r.detail());
        p.put("code", r.code());
        if (!r.key().isEmpty()) {
            p.put(r.key(), r.value());
        }
        res.setStatus(r.status());
        res.setContentType("application/problem+json");
        res.setCharacterEncoding("UTF-8");
        res.getWriter().write(JSON.writeValueAsString(p));
    }
}
