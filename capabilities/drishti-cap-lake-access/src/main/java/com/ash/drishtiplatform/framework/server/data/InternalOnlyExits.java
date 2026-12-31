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
package com.ash.drishtiplatform.framework.server.data;

import com.ash.drishtiplatform.api.DataNode;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * The exits a live lookup's answer may not leave by (docs/guides/WORLD_DATA_GUIDE.md, "Live lookup"): a download (the Data view, Flight, a
 * chart's detail read, a pivot export, a search as CSV or JSON Lines), an API copy (the raw record, {@code Records.raw}) and a GenUI read
 * (a board's view). A looked-up answer is marked internal only in its document ({@code PROVENANCE.VIA: lookup},
 * {@code PROVENANCE.INTERNAL_ONLY: true}: Yahoo's terms forbid redistribution, headlines belong to their publishers), and it leaves only
 * while the site has given the terms acknowledgement ({@code drishti.lookup.internal-ok}, DRISHTI_NEWS_LOOKUP_INTERNAL_OK). Without it the
 * lookup cache kinds ({@code drishti.lookup.cache-kinds}) are refused whole at every exit, and any marked document that reaches one (from
 * a node that keeps other settings) is refused in words, never left out silently. The screens of the console are not exits: they show
 * what the person may open. Datasets marked internal only by their kind keep their own switch ({@code drishti.data-view.internal-only}).
 */
@Component
public class InternalOnlyExits {

    /** The exits, as their refusal names them. */
    public static final String DOWNLOAD = "a download";
    public static final String FLIGHT = "a Flight read";
    public static final String CHART = "a chart's detail read";
    public static final String PIVOT_EXPORT = "a pivot export";
    public static final String SEARCH_EXPORT = "a search export";
    public static final String API_COPY = "an API copy";
    public static final String GENUI = "a GenUI read";

    private final boolean internalOk;
    private final Set<String> cacheKinds;
    private final Pattern named;

    public InternalOnlyExits(@Value("${drishti.lookup.internal-ok:false}") boolean internalOk,
            @Value("${drishti.lookup.cache-kinds:lookup-news,lookup-quote}") List<String> cacheKinds) {
        this.internalOk = internalOk;
        this.cacheKinds = cacheKinds.stream().map(String::strip).filter(s -> !s.isEmpty()).collect(Collectors.toUnmodifiableSet());
        this.named = this.cacheKinds.isEmpty() ? null
                : Pattern.compile("(?<![A-Za-z0-9_-])(" + this.cacheKinds.stream().sorted().map(Pattern::quote).collect(Collectors.joining("|")) + ")(?![A-Za-z0-9_-])");
    }

    /** True when looked-up answers may leave (the terms acknowledgement is given). */
    public boolean open() {
        return internalOk;
    }

    /** Whether the document is a live lookup's answer marked internal only. */
    public static boolean marked(DataNode data) {
        if (data == null || !(data.unwrap() instanceof Map<?, ?> m) || !(m.get("PROVENANCE") instanceof Map<?, ?> p)) {
            return false;
        }
        return "lookup".equals(String.valueOf(p.get("VIA"))) || Boolean.TRUE.equals(p.get("INTERNAL_ONLY")) || "true".equals(String.valueOf(p.get("INTERNAL_ONLY")));
    }

    /** Refuses a lookup cache kind at {@code exit} while the acknowledgement is not given. */
    public void checkKind(String kind, String exit) {
        if (!internalOk && kind != null && cacheKinds.contains(kind)) {
            throw refusal(kind + " holds live lookup answers", exit);
        }
    }

    /** Refuses one document at {@code exit} when it is a marked lookup answer and the acknowledgement is not given. */
    public void checkDoc(EntityRef ref, DataNode data, String exit) {
        if (ref != null) {
            checkKind(ref.kind(), exit);
        }
        if (!internalOk && marked(data)) {
            throw refusal((ref == null ? "this record" : ref.kind() + " " + ref.id()) + " is a live lookup's answer", exit);
        }
    }

    /**
     * The redactor of a walk at {@code exit}: as given while answers may leave or the dataset cannot carry one (not marked internal only by
     * its kind, so the column scan stays as fast as it was), else one that refuses a marked document before its row is written.
     */
    public UnaryOperator<DataNode> guard(UnaryOperator<DataNode> redactor, boolean internalOnlyKind, String exit) {
        if (internalOk || !internalOnlyKind) {
            return redactor;
        }
        return d -> {
            checkDoc(null, d, exit);
            return redactor == null ? d : redactor.apply(d);
        };
    }

    /** The lookup cache kinds a text (a GenUI board's Sutra) names. */
    public List<String> kindsNamed(String text) {
        if (named == null || text == null) {
            return List.of();
        }
        return named.matcher(text).results().map(r -> r.group(1)).distinct().sorted().toList();
    }

    /** Refuses a text that names a lookup cache kind at {@code exit} while the acknowledgement is not given. */
    public Optional<String> refusalFor(String text, String exit) {
        List<String> k = internalOk ? List.of() : kindsNamed(text);
        return k.isEmpty() ? Optional.empty() : Optional.of(refusal(String.join(" and ", k) + (k.size() == 1 ? " holds" : " hold") + " live lookup answers", exit).getMessage());
    }

    private static DrishtiException refusal(String what, String exit) {
        return new DrishtiException(ErrorCode.FORBIDDEN, what + ", marked internal only (Yahoo's terms forbid redistribution; headlines belong to "
                + "their publishers): this server does not let it leave through " + exit + " until the site gives the terms acknowledgement "
                + "(DRISHTI_NEWS_LOOKUP_INTERNAL_OK=true)");
    }
}
