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
package com.ash.drishtiplatform.framework.server.genui;

import com.ash.drishtiplatform.framework.identity.AccessLog;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Step 8 of design 3.4: one access-log event per GenUI step that touches a board or judges a Sutra: user, action ({@code genui.publish},
 * {@code genui.read}, {@code genui.list}, {@code genui.delete}, {@code genui.expire}, {@code genui.check}, {@code genui.ask}), the board id, and in the detail
 * the version, the Sutra hash, the tables named and the verdict codes. Never a row, never the Sutra, never the question. A write is recorded
 * now (and fails the call if it cannot be recorded); a read or a check is queued, as every other read of the access log.
 */
public final class GenUiAudit {

    public static final String KIND = "genui-board";
    /** The kind of the action registry's events: the record is the action's id. */
    public static final String ACTION_KIND = "genui-action";
    private static final int DETAIL = 480;

    private final Consumer<AccessLog.Event> durable;
    private final Consumer<AccessLog.Event> queued;
    private final Supplier<Instant> clock;

    public GenUiAudit(Consumer<AccessLog.Event> durable, Consumer<AccessLog.Event> queued, Supplier<Instant> clock) {
        this.durable = durable;
        this.queued = queued;
        this.clock = clock;
    }

    public static GenUiAudit of(AccessLog log) {
        return new GenUiAudit(log::recordNow, log::record, Instant::now);
    }

    public void publish(Principal who, GenUiBoards.Board b) {
        durable.accept(event(who.user(), "genui.publish", b.id(), detail(b)));
    }

    public void read(Principal who, GenUiBoards.Board b) {
        queued.accept(event(who.user(), "genui.read", b.id(), detail(b)));
    }

    public void list(Principal who, int count) {
        queued.accept(event(who.user(), "genui.list", null, "boards=" + count));
    }

    public void delete(Principal who, String id) {
        durable.accept(event(who.user(), "genui.delete", id, ""));
    }

    /** A board whose time passed was removed; the event is the board owner's, recorded by the system. */
    public void expire(GenUiBoards.Board b) {
        durable.accept(event(b.owner(), "genui.expire", b.id(), detail(b)));
    }

    /** A check or a refused publish: the hash, the tables, ok or the problem codes. */
    public void check(Principal who, String action, String boardId, Map<String, Object> result) {
        List<String> codes = result.get("problems") instanceof List<?> l
                ? l.stream().filter(p -> p instanceof Map<?, ?>).map(p -> String.valueOf(((Map<?, ?>) p).get("code"))).distinct().toList() : List.of();
        Object plan = result.get("plan");
        Object tables = plan instanceof Map<?, ?> m ? m.get("tables") : null;
        String d = "hash=" + result.get("sutra_hash") + " tables=" + (tables instanceof List<?> t ? String.join(",", t.stream().map(String::valueOf).toList()) : "")
                + " verdict=" + (Boolean.TRUE.equals(result.get("ok")) ? "ok" : String.join(",", codes));
        queued.accept(event(who.user(), action, boardId, d));
    }

    /**
     * One answer of the Ask loop (design D5): user, the board when there is one, and in the detail the card's hash, the model, rounds, checks, tokens, cost and, for a
     * board, its tables and hash. Never the question, the model's words or a row. Recorded now: an answer that spent a model call is not allowed to go unrecorded.
     */
    public void ask(Principal who, String outcome, String boardId, String detail) {
        durable.accept(event(who.user(), "genui.ask", boardId, "outcome=" + outcome + " " + detail));
    }

    /**
     * One draft of a local-model application (S16-10): user, and in the detail the card's hash, the model, the ship rule's state, the recipe, the application's
     * name, the tables, pages written / shown as a plain table, model answers, tokens and cost. Never the request, the model's words or a row. Recorded now.
     */
    public void localApp(Principal who, String outcome, String detail) {
        durable.accept(event(who.user(), "genui.local-app", null, "outcome=" + outcome + " " + detail));
    }

    /**
     * A read or a check of the action registry ({@code genui.actions}, {@code genui.action.dry-run}): the action, and in the detail the module, kind,
     * record id, the fields named and the verdict. Never a value. Queued, as every other read.
     */
    public void actions(Principal who, String action, String actionId, String detail) {
        queued.accept(event(who.user(), action, ACTION_KIND, actionId, detail));
    }

    /** A submitted action ({@code genui.action.submit}): as {@link #actions}, recorded now (a submit is never left unrecorded). */
    public void actionWritten(Principal who, String action, String actionId, String detail) {
        durable.accept(event(who.user(), action, ACTION_KIND, actionId, detail));
    }

    /** The kind of the application store's events: the record is the application's name. */
    public static final String APP_KIND = "genui-app";

    /**
     * A step of the application store ({@code genui.app.check}, {@code .store}, {@code .read}, {@code .propose}, {@code .approve}, {@code .reject},
     * {@code .withdraw}, {@code .retire}, {@code .delete}): the application's name, and in the detail the version hash, the state, the tables,
     * actions and layers named and the verdict codes. Never a file's text, never a row. A change is recorded now (and fails the call if it cannot
     * be); a read or a check is queued.
     */
    public void app(Principal who, String action, String app, String detail, boolean change) {
        AccessLog.Event e = event(who.user(), action, APP_KIND, app, detail);
        if (change) {
            durable.accept(e);
        } else {
            queued.accept(e);
        }
    }

    private AccessLog.Event event(String user, String action, String id, String detail) {
        return event(user, action, KIND, id, detail);
    }

    private AccessLog.Event event(String user, String action, String kind, String id, String detail) {
        return new AccessLog.Event(clock.get(), user, action, kind, id, detail.length() > DETAIL ? detail.substring(0, DETAIL) : detail, null);
    }

    private static String detail(GenUiBoards.Board b) {
        return "v=" + b.version() + " hash=" + b.hash() + " tables=" + String.join(",", b.tables()) + (b.kept() ? " kept" : "");
    }
}
