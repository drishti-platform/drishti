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
package com.ash.drishtiplatform.framework.engine.rachana;

import com.ash.drishtiplatform.rachana.bind.ViewBuilder;
import com.ash.drishtiplatform.rachana.view.FormAnswer;
import com.ash.drishtiplatform.rachana.view.PanelData;
import com.ash.drishtiplatform.rachana.view.ViewModel;
import com.ash.drishtiplatform.rachana.wire.ScreenWire;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Drishti's host answers to Rachana language level 1.4 (ViewModel contract 1.5), in one place: the chrome, overlay and brand a view request
 * carries ({@link #request}), and the one answer to a sent form ({@link #answer}). The page decides the chrome; a Sutra asks, the host has the
 * last word (SPEC 2.11.2).
 */
public final class HostAnswers {

    /** The chrome modes a host may ask for (SPEC 2.11.2). */
    public static final Set<String> CHROMES = Set.of("full", "bare", "embed", "print");
    /** An overlay id, as a Sutra names one. */
    private static final Pattern OVERLAY = Pattern.compile("[a-z][a-z0-9-]{0,63}");

    private HostAnswers() {}

    /**
     * What the host asks of a view beyond the Sutra (Rachana {@code ViewBuilder.Request.withChrome}, {@code withOverlay}, {@code withBrand}):
     * {@code chrome} one of {@link #CHROMES} or null (the Sutra's), {@code overlay} an overlay id or null, {@code brand} the product name.
     */
    public record Asked(String chrome, String overlay, String brand) {
        public Asked {
            chrome = chrome == null || chrome.isBlank() ? null : chrome;
            overlay = overlay == null || overlay.isBlank() ? null : overlay;
            if (chrome != null && !CHROMES.contains(chrome)) {
                throw new IllegalArgumentException("chrome is one of full, bare, embed, print, not '" + chrome + "'");
            }
            if (overlay != null && !OVERLAY.matcher(overlay).matches()) {
                throw new IllegalArgumentException("an overlay is named by its id (lower case, digits and -), not '" + overlay + "'");
            }
        }

        /** Nothing asked: the Sutra's chrome, no overlay, no brand. */
        public static final Asked NONE = new Asked(null, null, null);
    }

    /** The request with what the host asked: its chrome, the overlay to bind and the brand name. */
    public static ViewBuilder.Request request(ViewBuilder.Request r, Asked asked) {
        Asked a = asked == null ? Asked.NONE : asked;
        return r.withChrome(a.chrome()).withOverlay(a.overlay()).withBrand(a.brand());
    }

    /**
     * The one answer to a sent form (contract 1.5, SPEC 2.11.13): Core's outcome, problems and effects ({@code Submitted.answer(trigger)}), with
     * Drishti's words for the outcome and the page it opens next: a {@code host} effect {@code route} ({@code {do: host, action: route, with:
     * {route, args}}}) names it; the page's route table turns it into an address.
     */
    public static FormAnswer answer(ScreenWire.Submitted s, String trigger) {
        FormAnswer core = s.answer(trigger);
        ViewModel.Notice words = switch (core.outcome()) {
            case "refused" -> new ViewModel.Notice("form-refused", "Not sent: put right what the form says at its fields.", "bad");
            case "cancelled" -> new ViewModel.Notice("form-cancelled", "Cancelled: nothing was sent.", "muted");
            default -> new ViewModel.Notice("form-sent", "Sent.", "ok");
        };
        return core.withHost(words, "sent".equals(core.outcome()) ? next(s) : null);
    }

    /** The route a sent form's {@code host} effect {@code route} names, or null. */
    static PanelData.RouteRef next(ScreenWire.Submitted s) {
        for (Map<String, Object> e : s.effects()) {
            if ("host".equals(e.get("do")) && "route".equals(e.get("action")) && e.get("with") instanceof Map<?, ?> w && w.get("route") instanceof String route) {
                Map<String, String> args = new LinkedHashMap<>();
                if (w.get("args") instanceof Map<?, ?> a) {
                    a.forEach((k, v) -> args.put(String.valueOf(k), v == null ? "" : String.valueOf(v)));
                }
                return new PanelData.RouteRef(route, args, null);
            }
        }
        return null;
    }
}
