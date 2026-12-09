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
package com.ash.drishtiplatform.framework.module.runtime;

import com.ash.drishtiplatform.framework.common.Branding;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * The kernel word {@code MODULE} (i9f module model, section 5.2), for one person:
 * {@code MODULE} opens My modules; {@code MODULE <id>} the module's landing (with the Activate bar when it is entitled but not active);
 * {@code MODULE <id> COMMANDS} its command catalogue; {@code MODULE <id> ON} and {@code OFF} activate and deactivate it for the person.
 * A module the person may not use, that is off or that does not exist gets one sentence for all three, so nothing is revealed.
 */
public final class ModuleWord {

    /** What the installation is called before a product name is configured (the words name the product from drishti.branding). */
    private static final String SYSTEM = "installation";

    /** The word. */
    public static final String WORD = "MODULE";

    /** One module as the person sees it. */
    public record Entry(String id, String title, String landing, boolean active, boolean pinned, List<String> requires, String application) {
        /** An entry with no application named (the words say "this application"). */
        public Entry(String id, String title, String landing, boolean active, boolean pinned, List<String> requires) {
            this(id, title, landing, active, pinned, requires, null);
        }

    }

    /** What the word needs from the server, as the person. */
    public interface Directory {

        /** The modules the person is entitled to, each with its state for them. */
        List<Entry> entitled();

        /** The command catalogue of an entitled module. */
        Map<String, Object> commands(String id);

        /** Whether people may switch modules for themselves on this installation. */
        boolean selfService();

        /** Stores the person's activation of these modules (all in one step). */
        void activate(List<String> ids, boolean on);
    }

    /** What the word did. */
    public enum Kind { MINE, LANDING, COMMANDS, CHANGED, REFUSED }

    /**
     * The answer.
     *
     * @param kind    what happened
     * @param module  the module, or null
     * @param address where to go (MINE: {@code /modules}; LANDING: the landing), or null
     * @param text    one sentence for the person
     * @param data    the catalogue (COMMANDS) or the ids changed (CHANGED)
     * @param bar     LANDING only: true when the module is not active for the person (the Activate bar)
     */
    public record Result(Kind kind, String module, String address, String text, Object data, boolean bar) {
    }

    /** The page of My modules. */
    public static final String MINE_ADDRESS = "/modules";

    private ModuleWord() {
    }

    /** True when the typed text is the word (its first token). */
    public static boolean isWord(String text) {
        return text != null && WORD.equalsIgnoreCase(text.strip().split("\\s+", 2)[0]);
    }

    /** The sentence for a module that is not there for the person. */
    public static String none(String id) {
        return "There is no module \"" + id + "\" for you";
    }

    /** Runs the word; a text that is not the word is {@link Optional#empty()}. */
    public static Optional<Result> run(String text, Directory dir) {
        if (!isWord(text)) {
            return Optional.empty();
        }
        String[] t = text.strip().split("\\s+");
        if (t.length == 1) {
            return Optional.of(new Result(Kind.MINE, null, MINE_ADDRESS, "My modules", dir.entitled().stream().map(Entry::id).toList(), false));
        }
        String id = t[1].toLowerCase(Locale.ROOT);
        Entry e = dir.entitled().stream().filter(x -> x.id().equals(id)).findFirst().orElse(null);
        if (e == null) {
            return Optional.of(refused(id, none(t[1])));
        }
        if (t.length == 2) {
            return Optional.of(new Result(Kind.LANDING, id, e.landing(), e.title(), null, !e.active()));
        }
        if (t.length > 3) {
            return Optional.of(refused(id, usage()));
        }
        return Optional.of(switch (t[2].toUpperCase(Locale.ROOT)) {
            case "COMMANDS" -> new Result(Kind.COMMANDS, id, null, e.title() + ": commands", dir.commands(id), false);
            case "ON" -> change(e, true, dir);
            case "OFF" -> change(e, false, dir);
            default -> refused(id, usage());
        });
    }

    private static String usage() {
        return "MODULE [<id> [COMMANDS | ON | OFF]]";
    }

    private static Result refused(String id, String text) {
        return new Result(Kind.REFUSED, id, null, text, null, false);
    }

    private static Result change(Entry e, boolean on, Directory dir) {
        if (!dir.selfService()) {
            return refused(e.id(), "Switching modules for yourself is turned off on this installation: ask your administrator");
        }
        List<Entry> all = dir.entitled();
        List<String> ids = new ArrayList<>();
        if (on) {
            if (e.active()) {
                return new Result(Kind.CHANGED, e.id(), null, e.title() + " is already in your " + Branding.name(SYSTEM), List.of(), false);
            }
            ids.add(e.id());
            for (String r : e.requires()) {                    // activating M activates what it requires
                all.stream().filter(x -> x.id().equals(r) && !x.active()).findFirst().ifPresent(x -> ids.add(x.id()));
            }
        } else {
            if (e.pinned()) {
                return refused(e.id(), e.title() + " is part of " + (e.application() == null ? "this application" : e.application()) + " and cannot be turned off.");
            }
            if (!e.active()) {
                return new Result(Kind.CHANGED, e.id(), null, e.title() + " is already out of your " + Branding.name(SYSTEM), List.of(), false);
            }
            List<String> needing = all.stream().filter(x -> x.active() && x.requires().contains(e.id())).map(Entry::title).toList();
            if (!needing.isEmpty()) {
                return refused(e.id(), e.title() + " is needed by " + String.join(", ", needing) + ": turn those off first");
            }
            ids.add(e.id());
        }
        dir.activate(ids, on);
        return new Result(Kind.CHANGED, e.id(), null, e.title() + (on ? " is now in your " : " is out of your ") + Branding.name(SYSTEM), ids, false);
    }
}
