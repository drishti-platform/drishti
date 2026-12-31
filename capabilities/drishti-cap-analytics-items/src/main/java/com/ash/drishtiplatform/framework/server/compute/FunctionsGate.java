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
package com.ash.drishtiplatform.framework.server.compute;

import com.ash.drishtiplatform.api.engine.FunctionInfo;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.compute.ComputeRequest;
import com.ash.drishtiplatform.framework.compute.functions.FunctionGate;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

/**
 * Who may call which function of the catalogue, and the audit line of each call. A pack function: a pack's own code ({@code pack:<pack>}), or
 * a person entitled to the pack's module who holds {@code functions:<pack>} and for a function declared {@code people: true}. An engine function:
 * an administrator or whoever holds {@code functions:<engine>}. A function of the host itself ({@code host/web-get@1}): a pack's own code only (it
 * checks that pack's allow-list itself), never a person.
 */
final class FunctionsGate implements FunctionGate {

    /** What the gate asks of the host's entitlements and of the Python source; plain functions so a test states each case. */
    record Rules(Predicate<Principal> admin, BiPredicate<Principal, String> holds, BiPredicate<Principal, String> mayPack, Predicate<String> isPython,
            Predicate<String> people) {
    }

    /** Where an audit line goes: the audit log's {@code record(user, action, subject, detail)}. */
    interface Audit {
        void record(String user, String action, String subject, String detail);
    }

    private final Rules rules;
    private final Audit audit;

    FunctionsGate(Rules rules, Audit audit) {
        this.rules = rules;
        this.audit = audit;
    }

    @Override
    public boolean may(ComputeRequest.Viewer v, FunctionInfo f) {
        if (com.ash.drishtiplatform.framework.compute.functions.WebGet.OWNER.equals(f.owner())) {
            return v.user().startsWith("pack:");                   // the host's own functions (host/web-get@1): a pack's code only, never a person
        }
        if (v.user().equals("pack:" + f.owner())) {
            return true;
        }
        Principal p = new Principal(v.user(), v.roles(), null);
        String permission = "functions:" + f.owner();
        if (rules.isPython().test(f.ref())) {
            return rules.people().test(f.ref()) && rules.mayPack().test(p, f.owner()) && rules.holds().test(p, permission);
        }
        return rules.admin().test(p) || rules.holds().test(p, permission);
    }

    @Override
    public void audit(ComputeRequest.Viewer v, String ref, String outcome, long millis) {
        if (audit != null) {
            audit.record(v.user(), "function-call", ref, outcome + " " + millis + " ms");
        }
    }
}
