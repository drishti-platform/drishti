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
package com.ash.drishtiplatform.framework.common.resolution;

/**
 * The one rule for a switch's effective value (i9b lane C, decision S1 and O2), highest first:
 * <ol>
 * <li>the launch setting ({@code drishti.modules.<id>.enabled}, {@code drishti.engines.<id>.enabled} on the command line or in the
 * environment, or the engine's own variable): it overrides the ledger, and Admin says so;</li>
 * <li>the ledger entry for this node (engines only);</li>
 * <li>the ledger entry for every node ({@code *});</li>
 * <li>the site's file ({@code config/modules}, {@code config/engines}, the connector file's {@code enabled});</li>
 * <li>the release's file;</li>
 * <li>the shipped default (the manifest's or the catalogue's).</li>
 * </ol>
 * A reset ledger entry (a tombstone) has no opinion, so the file decides again. Pure: it reads nothing.
 */
public final class SwitchPrecedence {

    private SwitchPrecedence() {
    }

    /** Which level decided. */
    public enum Source {
        /** A launch setting (command line or environment) decided; Admin cannot change it. */
        SETTING("setting"),
        /** This node's own ledger entry decided (engines only). */
        LEDGER_NODE("ledger: this node"),
        /** The ledger's {@code *} entry (every node) decided. */
        LEDGER_ALL("ledger: all nodes"),
        /** The site's file ({@code config/modules}, {@code config/engines} or the connector file) decided. */
        SITE_FILE("site file"),
        /** The release's file decided. */
        RELEASE_FILE("release file"),
        /** Nothing else said, so the shipped default (the manifest's or the catalogue's) decided. */
        SHIPPED("shipped");

        private final String words;

        Source(String words) {
            this.words = words;
        }

        /** How Admin names it. */
        public String words() {
            return words;
        }

        /** True when a ledger entry (this node's or the {@code *} entry) decided, that is, Admin changed it. */
        public boolean ledger() {
            return this == LEDGER_NODE || this == LEDGER_ALL;
        }
    }

    /**
     * What one switch's levels say. Any of them may be null (not said).
     *
     * @param setting      the launch setting's value
     * @param settingWhere where the launch setting was given (for Admin's words), null when not set
     * @param node         this node's ledger entry
     * @param all          the ledger's {@code *} entry
     * @param siteFile     the site file's value
     * @param releaseFile  the release file's value
     * @param shipped      the shipped default (on when null)
     */
    public record Levels(Boolean setting, String settingWhere, SwitchSnapshot.Entry node, SwitchSnapshot.Entry all, Boolean siteFile,
            Boolean releaseFile, Boolean shipped) {
    }

    /**
     * The effective switch.
     *
     * @param on          the effective value
     * @param source      the level that decided
     * @param ledger      the ledger entry that decided, or that the setting overrides; null when there is none
     * @param file        the files' value (the site's, else the release's), null when neither says
     * @param differs     true when a ledger entry decides against what the files say ("file says off, ledger says on: the ledger wins")
     * @param overriddenBy where the launch setting that Admin cannot change was given, null when Admin may change it
     */
    public record Effective(boolean on, Source source, SwitchSnapshot.Entry ledger, Boolean file, boolean differs, String overriddenBy) {
    }

    /**
     * Applies the precedence to one switch's levels: the launch setting, else this node's ledger entry, else the {@code *} entry,
     * else the site file, the release file and the shipped default (on when it says nothing). Reset entries are skipped.
     *
     * @param l what each level says
     * @return the effective value and the level that decided it
     */
    public static Effective decide(Levels l) {
        Boolean file = l.siteFile() != null ? l.siteFile() : l.releaseFile();
        SwitchSnapshot.Entry node = said(l.node());
        SwitchSnapshot.Entry all = said(l.all());
        SwitchSnapshot.Entry ledger = node != null ? node : all;
        if (l.setting() != null) {
            String where = l.settingWhere() == null || l.settingWhere().isBlank() ? "a launch setting" : l.settingWhere();
            return new Effective(l.setting(), Source.SETTING, ledger, file, false, where);
        }
        if (ledger != null) {
            return new Effective(ledger.on(), node != null ? Source.LEDGER_NODE : Source.LEDGER_ALL, ledger, file,
                    file != null && !file.equals(ledger.on()), null);
        }
        if (l.siteFile() != null) {
            return new Effective(l.siteFile(), Source.SITE_FILE, null, file, false, null);
        }
        if (l.releaseFile() != null) {
            return new Effective(l.releaseFile(), Source.RELEASE_FILE, null, file, false, null);
        }
        return new Effective(l.shipped() == null || l.shipped(), Source.SHIPPED, null, null, false, null);
    }

    private static SwitchSnapshot.Entry said(SwitchSnapshot.Entry e) {
        return e == null || e.reset() ? null : e;
    }
}
