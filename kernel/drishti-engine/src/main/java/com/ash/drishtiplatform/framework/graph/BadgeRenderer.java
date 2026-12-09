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
package com.ash.drishtiplatform.framework.graph;

import com.ash.drishtiplatform.api.DataNode;
import com.ash.drishtiplatform.framework.rachana.LiveCompiler;
import com.ash.drishtiplatform.rachana.el.ElException;
import com.ash.drishtiplatform.rachana.el.EvalContext;
import com.ash.drishtiplatform.rachana.el.Values;
import com.ash.drishtiplatform.rachana.format.Formats;
import java.util.Map;

/** Renders the short badge beside a link ({@code EE 4.1m}, {@code threshold 0}, {@code live}) from config. */
public final class BadgeRenderer implements com.ash.drishtiplatform.framework.common.LiveSettings {

    private volatile Map<String, String> badges;
    private final LiveCompiler el;
    private final Formats formats;

    public BadgeRenderer(GraphProperties props, LiveCompiler el, Formats formats) {
        this.badges = props.badges();
        this.el = el;
        this.formats = formats;
        badges.values().forEach(el::compile);
    }

    @Override
    public Runnable prepare(org.springframework.core.env.Environment candidate) {
        Map<String, String> next = GraphProperties.of(candidate).badges();
        next.values().forEach(el::compile);                       // a badge that does not compile refuses the reload
        return () -> badges = next;
    }

    /** The badge for a target of {@code kind}; empty when none is configured or it evaluates to nothing. */
    public String badge(String kind, DataNode target) {
        String expr = badges.get(kind);
        if (expr == null) {
            return "";
        }
        try {
            return Values.text(el.compile(expr).eval(EvalContext.of(target, formats)));
        } catch (ElException e) {
            return "";
        }
    }
}
