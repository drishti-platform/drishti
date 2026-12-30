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

import com.ash.drishtiplatform.api.kernel.preview.ActionContract;
import com.ash.drishtiplatform.api.kernel.preview.ActionHandler;
import com.ash.drishtiplatform.api.kernel.preview.ActionInput;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.common.sources.ContractUploads;
import java.io.InputStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiPredicate;
import java.util.function.Supplier;

/**
 * The upload mode (KV-D1 D1-11, KG-2 fixes 7 to 12): the door of an {@code upload} contract and the {@code file} inputs that name what it kept.
 * A person sends the raw bytes of one file to {@code POST /api/v1/genui/actions/{id}/upload} (the console edge streams them, the length first);
 * the server refuses before a byte is read when the contract is not offered to them ({@code ACT-404}), when the node is one of a cluster whose
 * data folder is not the shared one ({@code ACT-503}, in words), when another file of theirs to the same contract is still travelling
 * ({@code ACT-409}), or when the length is over the contract's and the site's most ({@code ACT-413}); then {@link ContractUploads} streams,
 * sniffs, hashes and scans, and the answer is the typed reply {handle, name, bytes, mediaType, checks} with the content's hash for the host (the
 * host never hands the hash to the page). One audit event per upload, accepted or refused: the contract, the size, the media type, the hash and
 * the scanner's verdict; never the handle.
 *
 * <p>A {@code file} input is resolved here before any handler sees it: each handle must be the person's, for one of the input's {@code from}
 * contracts, alive and unused ({@code ACT-423} otherwise, one set of words for every case). No upload door for an agent token, the code layer's
 * bridge or a code panel.
 */
final class GenUiUploads {

    private final Supplier<List<GenUiActions.Declared>> declared;
    private final BiPredicate<Principal, String> moduleOpen;
    private final ContractUploads area;
    private final Supplier<String> clusterRefusal;
    private final long siteMaxBytes;
    private final Duration scanLimit;
    private final GenUiAudit audit;
    private final boolean siteScan;
    private final Set<String> travelling = ConcurrentHashMap.newKeySet();

    /**
     * @param declared       every declared action (the upload contracts among them)
     * @param moduleOpen     the module is open to the person
     * @param clusterRefusal the words why this node may not keep uploads (a cluster without the shared data folder), or null
     * @param siteMaxBytes   the site ceiling of one file ({@code drishti.sources.max-file-mb})
     * @param siteScan       every upload is scanned whatever its contract says ({@code drishti.uploads.scan.required})
     */
    GenUiUploads(Supplier<List<GenUiActions.Declared>> declared, BiPredicate<Principal, String> moduleOpen, ContractUploads area,
            Supplier<String> clusterRefusal, long siteMaxBytes, Duration scanLimit, GenUiAudit audit, boolean siteScan) {
        this.declared = declared;
        this.moduleOpen = moduleOpen;
        this.area = area;
        this.clusterRefusal = clusterRefusal;
        this.siteMaxBytes = siteMaxBytes;
        this.scanLimit = scanLimit;
        this.audit = audit;
        this.siteScan = siteScan;
    }

    /** Every declared upload contract, first declaration of an id wins. */
    List<GenUiActions.Declared> contracts() {
        List<GenUiActions.Declared> out = new ArrayList<>();
        Set<String> ids = new java.util.HashSet<>();
        for (GenUiActions.Declared d : declared.get()) {
            if (ids.add(d.contract().id()) && d.contract().isUpload()) {
                out.add(d);
            }
        }
        return out;
    }

    /** The upload contract of that id offered to the person: the module open to them and one of {@code requires} held. */
    Optional<GenUiActions.Declared> offered(Principal p, String id) {
        return contracts().stream().filter(d -> d.contract().id().equals(id) && moduleOpen.test(p, d.module())
                && GenUiServiceActions.holds(p, d.contract().requires())).findFirst();
    }

    /** One offered upload contract as {@code describe_actions} answers it. */
    Map<String, Object> describe(GenUiActions.Declared d) {
        ActionContract a = d.contract();
        ActionContract.Upload u = a.upload();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", a.id());
        m.put("module", d.module());
        m.put("title", a.title());
        if (!a.about().isEmpty()) {
            m.put("about", a.about());
        }
        m.put("mode", "upload");
        m.put("target", "upload");
        m.put("requires", a.requires());
        m.put("accept", u.accept());
        m.put("max_bytes", siteMaxBytes > 0 ? Math.min(u.maxBytes(), siteMaxBytes) : u.maxBytes());
        m.put("max_files", u.maxFiles());
        m.put("scan", siteScan ? "required" : u.scan());
        m.put("keep_seconds", u.keep().toSeconds());
        m.put("door", "/api/v1/genui/actions/" + a.id() + "/upload");
        String why = clusterRefusal.get();
        if (why != null) {
            m.put("refusal", why);
        }
        return m;
    }

    /**
     * One file to the door of contract {@code id}: see the class comment. Answers {@code {handle, name, bytes, mediaType, checks, sha256}} (the
     * host keeps the hash from the page).
     *
     * @param declaredLength the length the edge sent first (negative: not known; the size is then checked while reading)
     */
    Map<String, Object> receive(Principal p, String id, String clientName, long declaredLength, InputStream body) {
        GenUiActions.Declared d = offered(p, id).orElseThrow(() -> new GenUiException(404, "ACT-404", "no such action"));
        ActionContract.Upload u = d.contract().upload();
        String why = clusterRefusal.get();
        if (why != null) {
            refused(p, d, "cluster");
            throw new GenUiException(503, "ACT-503", why);
        }
        long most = siteMaxBytes > 0 ? Math.min(u.maxBytes(), siteMaxBytes) : u.maxBytes();
        if (declaredLength > most) {
            refused(p, d, "ACT-413 length");
            throw new GenUiException(413, "ACT-413", "the file is " + declaredLength + " bytes; this upload takes at most " + most + " bytes");
        }
        String key = p.user() + "|" + id;
        if (!travelling.add(key)) {
            throw new GenUiException(409, "ACT-409", "another file of yours is still being sent to this upload: wait for it to finish");
        }
        try {
            ContractUploads.Kept k = area.store(p.user(), new ContractUploads.Spec(id, u.endings(), u.maxBytes(), u.scanRequired() || siteScan, u.keep()), clientName,
                    body, siteMaxBytes, scanLimit);
            audit.actionWritten(p, "genui.upload", id, "module=" + d.module() + " bytes=" + k.bytes() + " media=" + k.mediaType() + " sha256=" + k.sha256()
                    + " scanner=" + (area.scannerId() == null ? "-" : area.scannerId() + " clean") + " verdict=accepted");
            Map<String, Object> out = new LinkedHashMap<>(k.page());
            out.put("sha256", k.sha256());
            return out;
        } catch (ContractUploads.Refused e) {
            refused(p, d, e.code() + (area.scannerId() == null ? "" : " scanner=" + area.scannerId()));
            throw new GenUiException(status(e.code()), e.code(), e.getMessage());
        } finally {
            travelling.remove(key);
        }
    }

    private void refused(Principal p, GenUiActions.Declared d, String why) {
        audit.actionWritten(p, "genui.upload", d.contract().id(), "module=" + d.module() + " verdict=refused " + why);
    }

    static int status(String code) {
        return switch (code) {
            case "ACT-413" -> 413;
            case "ACT-415" -> 415;
            case "ACT-423" -> 423;
            case "ACT-429" -> 429;
            default -> 422;
        };
    }

    // ------------------------------------------------------------------------------------------------------------ file inputs

    /** The handles a {@code file} input's value names (one, or a list). */
    static List<String> handles(Object value) {
        List<String> out = new ArrayList<>();
        if (value instanceof String s) {
            out.add(s);
        } else if (value instanceof List<?> l) {
            l.forEach(o -> out.add(String.valueOf(o)));
        }
        return out;
    }

    /**
     * The files a {@code file} input names, for the person: each handle checked (owner, one of {@code from}, alive, unused). Answers the value the
     * handler is handed (one file, or a list), or the refusal words ({@code ACT-423}) as an exception.
     */
    Object resolve(Principal p, ActionInput input, Object value) {
        List<ActionHandler.UploadedFile> files = new ArrayList<>();
        for (String h : handles(value)) {
            ContractUploads.Kept k = area.resolve(p.user(), input.from(), h);
            files.add(new ActionHandler.UploadedFile(k.name(), k.bytes(), k.mediaType(), k.file()));
        }
        return value instanceof List<?> ? List.copyOf(files) : files.get(0);
    }

    /** The content hashes of the handles (for the audit: the handle never is). */
    List<String> hashes(Principal p, ActionInput input, Object value) {
        List<String> out = new ArrayList<>();
        for (String h : handles(value)) {
            try {
                out.add(area.resolve(p.user(), input.from(), h).sha256());
            } catch (ContractUploads.Refused e) {
                out.add("-");
            }
        }
        return out;
    }

    /** The first successful apply or job start uses the handles: every later use is refused ({@code ACT-423}). */
    void consume(Principal p, List<String> handles) {
        handles.forEach(h -> area.consume(p.user(), h));
    }

    /** Pins handles against the sweep while a waiting request or a run needs them. */
    void pin(String user, List<String> handles, String by) {
        handles.forEach(h -> area.pin(user, h, by));
    }

    /** The contract-upload area (the sweep). */
    ContractUploads area() {
        return area;
    }
}
