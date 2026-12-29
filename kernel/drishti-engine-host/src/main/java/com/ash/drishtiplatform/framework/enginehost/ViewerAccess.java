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
package com.ash.drishtiplatform.framework.enginehost;

import java.util.Set;

/**
 * The caller as the host's access rules see them (EN-47: the host decides and enforces, on inputs and on outputs). Built per request from
 * the server's entitlements; never kept by an engine and never shared between callers.
 */
public interface ViewerAccess {

    /** The person or the service the request runs as: for the audit line only. */
    String actor();

    /** The roles held ({@code access.opens: [role:<name>]}). */
    Set<String> roles();

    /** True for an administrator. */
    boolean admin();

    /** Whether the caller may open (read) the kind at all; a kind they may not open is not present for them. */
    boolean mayOpen(String kind);

    /** The caller's row rule on the kind; {@link RowRule#ALL} when they see every row. */
    RowRule rows(String kind);

    /** Whether the caller may open the pack's kinds ({@code access.opens: [pack:<name>]}). */
    default boolean mayOpenPack(String pack) {
        return false;
    }

    /** Whether the caller sees the field masked. */
    boolean masked(String field);

    /**
     * The caller's node grants on an engine whose file names where they live (engine specification 8.6 rule 8; {@link NodeGrants#union} for a
     * person's roles). The default sees no node: a caller the host cannot place gets nothing by default.
     */
    default com.ash.drishtiplatform.api.engine.Visibility.Grants grants(com.ash.drishtiplatform.api.engine.host.EngineFile.GrantsFrom from) {
        return com.ash.drishtiplatform.api.engine.Visibility.Grants.NONE;
    }

    /** {@code access.opens}: true when the list is empty (everyone who may reach the server), or the caller is an administrator, holds a named role or opens a named pack. */
    static boolean opens(ViewerAccess viewer, java.util.List<String> opens) {
        if (opens == null || opens.isEmpty() || viewer.admin()) {
            return true;
        }
        for (String o : opens) {
            if (o.startsWith("role:") && viewer.roles().contains(o.substring(5))) {
                return true;
            }
            if (o.startsWith("pack:") && viewer.mayOpenPack(o.substring(5))) {
                return true;
            }
        }
        return false;
    }

    /** A system identity that sees every row and every node (a schedule's {@code as: system}, a module's ask as the server itself). */
    static ViewerAccess system(String name) {
        return new ViewerAccess() {
            @Override public String actor() { return name; }
            @Override public Set<String> roles() { return Set.of(); }
            @Override public boolean admin() { return true; }
            @Override public boolean mayOpen(String kind) { return true; }
            @Override public RowRule rows(String kind) { return RowRule.ALL; }
            @Override public boolean masked(String field) { return false; }
            @Override public com.ash.drishtiplatform.api.engine.Visibility.Grants grants(com.ash.drishtiplatform.api.engine.host.EngineFile.GrantsFrom from) {
                return com.ash.drishtiplatform.api.engine.Visibility.Grants.ALL;
            }
        };
    }
}
