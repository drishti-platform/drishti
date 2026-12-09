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
package com.ash.drishtiplatform.framework.server.facts;

import com.ash.drishtiplatform.framework.rachana.JavaNodes;
import com.ash.drishtiplatform.framework.server.facts.Fact.Bar;
import com.ash.drishtiplatform.framework.server.facts.Fact.Kind;
import com.ash.drishtiplatform.framework.server.facts.Fact.Picture;
import com.ash.drishtiplatform.framework.server.facts.Fact.Step;
import com.ash.drishtiplatform.rachana.api.Node;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Runs one fact on a business date: the steps fetch (as the person, through the {@link FactFetcher}), pick a row or compute a value; then
 * {@code when} decides whether the fact holds and its text, why and picture are filled. A fact whose data is missing, whose condition does not
 * hold or whose text has a hole in it is not shown ({@link Optional#empty()}); one fact never hides another.
 */
final class FactRunner {

    private static final Logger LOG = LoggerFactory.getLogger(FactRunner.class);
    private static final Map<String, Node> NONE = Map.of();

    private FactRunner() {}

    /** The fact filled (id, pack, domain, text, why, command, what, knowledge and its picture), or empty when it does not hold. */
    static Optional<Map<String, Object>> compute(Fact f, FactFetcher fetcher, String asOf) {
        FactScope scope = new FactScope(asOf);
        for (Step s : f.steps()) {
            Object result = run(s, scope, fetcher);
            scope.bind(s.name(), result);
            if (result == null && s.kind() == Kind.PICK) {
                return Optional.empty();
            }
        }
        if (f.when() != null && !FactScope.truthy(scope.eval(f.when(), NONE))) {
            return Optional.empty();
        }
        String text = f.text().render(scope, NONE);
        String command = f.open().render(scope, NONE);
        if (text == null || text.isEmpty() || command == null || command.isEmpty()) {
            return Optional.empty();
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", f.id());
        out.put("pack", f.pack());
        out.put("domain", f.domain());
        out.put("text", text);
        out.put("why", f.why() == null ? null : f.why().render(scope, NONE));
        out.put("command", command);
        out.put("what", f.what());
        out.put("knowledge", f.knowledge());
        if (f.picture() != null) {
            out.put("picture", draw(f.picture(), scope));
        }
        return Optional.of(out);
    }

    private static Object run(Step s, FactScope scope, FactFetcher fetcher) {
        if (s.kind() == Kind.LET) {
            return scope.eval(s.expr(), NONE);
        }
        if (s.kind() == Kind.PICK) {
            return pick(s, scope);
        }
        if (s.each() == null) {
            return fetch(s, scope, NONE, fetcher);
        }
        Object items = scope.eval(s.each(), NONE);
        List<Node> list = items instanceof Node n && n.kind() == Node.Kind.ARRAY ? new ArrayList<>(n.elements()) : List.of();
        List<Object> out = new ArrayList<>();
        for (Node it : list.subList(0, Math.min(list.size(), s.limit()))) {
            Object ans = fetch(s, scope, Map.of("it", it), fetcher);
            if (ans != null) {
                Map<String, Object> pair = new LinkedHashMap<>();
                pair.put("it", it);
                pair.put("ans", ans);
                out.add(pair);
            }
        }
        return out;
    }

    private static Object fetch(Step s, FactScope scope, Map<String, Node> locals, FactFetcher fetcher) {
        String target;
        if (s.kind() == Kind.RAW) {
            String kind = s.rawKind().render(scope, locals);
            String id = s.rawId().render(scope, locals);
            if (kind == null || id == null) {
                return null;
            }
            target = kind + "/" + id;
        } else {
            target = s.target().render(scope, locals);
            if (target == null) {
                return null;
            }
        }
        Map<String, String> params = new LinkedHashMap<>();
        for (Map.Entry<String, FactText> p : s.params().entrySet()) {
            String v = p.getValue().render(scope, locals);
            if (v == null) {
                return null;
            }
            params.put(p.getKey(), v);
        }
        try {
            return fetcher.fetch(s.engine(), target, params);
        } catch (Exception e) {
            LOG.debug("fact step {}: {}", s.name(), e.toString());        // a refusal, a record that is not there: this answer is nothing
            return null;
        }
    }

    private static Object pick(Step s, FactScope scope) {
        Object rows = scope.eval(s.expr(), NONE);
        List<Node> list = rows instanceof Node n && n.kind() == Node.Kind.ARRAY ? new ArrayList<>(n.elements())
                : rows == null ? List.of() : List.of(JavaNodes.of(rows));
        List<Node> kept = new ArrayList<>();
        for (Node r : list) {
            if (s.where() == null || FactScope.truthy(scope.eval(s.where(), Map.of(s.name(), r)))) {
                kept.add(r);
            }
        }
        if (s.order() != null) {
            List<Map.Entry<Double, Node>> keyed = new ArrayList<>();
            for (Node r : kept) {
                if (scope.eval(s.order(), Map.of(s.name(), r)) instanceof Number k && FactFormats.isNumber(k)) {
                    keyed.add(Map.entry(k.doubleValue(), r));
                }                                                           // a row the order cannot rank is not a candidate
            }
            keyed.sort((a, b) -> s.desc() ? Double.compare(b.getKey(), a.getKey()) : Double.compare(a.getKey(), b.getKey()));
            kept = keyed.stream().map(Map.Entry::getValue).toList();
        }
        return kept.isEmpty() ? null : kept.get(0);
    }

    // ------------------------------------------------------------------------------------------------------------------ the picture

    private static Map<String, Object> draw(Picture p, FactScope scope) {
        String caption = p.caption() == null ? null : p.caption().render(scope, NONE);
        Map<String, Object> out = new LinkedHashMap<>();
        switch (p.type()) {
            case "bars" -> {
                List<Map<String, Object>> bars = new ArrayList<>();
                double top = 0;
                for (Bar b : p.bars()) {
                    Object v = scope.eval(b.value(), NONE);
                    String label = b.label().render(scope, NONE);
                    if (!(v instanceof Number x) || !FactFormats.isNumber(v) || label == null) {
                        return null;
                    }
                    Map<String, Object> bar = new LinkedHashMap<>();
                    bar.put("label", label);
                    bar.put("value", x);
                    bar.put("display", FactFormats.format(x, b.format()));
                    bar.put("tone", b.tone());
                    bars.add(bar);
                    top = Math.max(top, Math.abs(x.doubleValue()));
                }
                top = top == 0 ? 1 : top;
                for (Map<String, Object> bar : bars) {
                    bar.put("width", FactFormats.round(Math.abs(((Number) bar.get("value")).doubleValue()) / top * 100, 1));
                }
                out.put("type", "bars");
                out.put("bars", bars);
                out.put("caption", caption);
            }
            case "share" -> {
                Object v = scope.eval(p.value(), NONE);
                Object of = scope.eval(p.of(), NONE);
                if (!(v instanceof Number x) || !(of instanceof Number y) || !FactFormats.isNumber(v) || !FactFormats.isNumber(of) || y.doubleValue() == 0) {
                    return null;
                }
                double r = x.doubleValue() / y.doubleValue();
                String label = p.label() == null ? "" : p.label().render(scope, NONE);
                out.put("type", "share");
                out.put("ratio", r);
                out.put("display", FactFormats.format(r, p.format()));
                out.put("label", label == null ? "" : label);
                out.put("caption", caption);
            }
            default -> {
                Object values = JavaNodes.toJava(scope.eval(p.values(), NONE));
                if (!(values instanceof List<?> vs) || vs.stream().filter(FactFormats::isNumber).count() < 2) {
                    return null;
                }
                Object labels = p.labels() == null ? null : JavaNodes.toJava(scope.eval(p.labels(), NONE));
                Object mark = p.mark() == null ? null : scope.eval(p.mark(), NONE);
                out.put("type", "line");
                out.put("values", vs.stream().map(x -> FactFormats.isNumber(x) ? x : null).toList());
                out.put("labels", labels instanceof List<?> ? labels : null);
                out.put("mark", mark instanceof Long || mark instanceof Integer ? mark : null);
                out.put("caption", caption);
            }
        }
        return out;
    }
}
