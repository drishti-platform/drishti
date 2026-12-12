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
package com.ash.drishtiplatform.framework.server.sources;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.common.sources.UploadSpace;
import com.ash.drishtiplatform.framework.server.net.RunCluster;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The upload space over HTTP (PREVIEW; docs/guides/DATA_GUIDE.md, "Upload space"): {@code POST /api/v1/uploads?file=<name>} with the file as the
 * raw body (streamed to disk, never held; the permission {@code sources:upload}), {@code GET /api/v1/uploads} the caller's files with the quota and any retention notice,
 * {@code DELETE /api/v1/uploads/{name}} (refused in words while a table of the caller reads the file, unless {@code force=true}), and
 * {@code POST /api/v1/admin/uploads/sweep} (an administrator runs the retention pass now). The person is always the caller: no call names another.
 * On a cluster the space must be on the folder every node shares ({@code drishti.sources.personal-shared}); otherwise an upload is refused in words
 * rather than landing on one node's disk where the person's next request may not find it.
 */
@RestController
public class UploadsController {

    private static final Logger LOG = LoggerFactory.getLogger(UploadsController.class);

    private final Entitlements entitlements;
    private final UploadSpace space;
    private final DeclaredTables tables;
    private final ObjectProvider<RunCluster> cluster;
    private final boolean enabled;
    private final boolean shared;

    @Autowired
    UploadsController(Entitlements entitlements, UploadSpace space, DeclaredTables tables, ObjectProvider<RunCluster> cluster, Environment env) {
        this(entitlements, space, tables, cluster, env.getProperty("drishti.sources.uploads-enabled", Boolean.class, true),
                env.getProperty("drishti.sources.personal-shared", Boolean.class, false));
    }

    UploadsController(Entitlements entitlements, UploadSpace space, DeclaredTables tables, ObjectProvider<RunCluster> cluster, boolean enabled, boolean shared) {
        this.entitlements = entitlements;
        this.space = space;
        this.tables = tables;
        this.cluster = cluster;
        this.enabled = enabled;
        this.shared = shared;
    }

    private String user(Principal p) {
        if (p == null || p.user() == null || p.user().isBlank()) {
            throw new DrishtiException(ErrorCode.UNAUTHENTICATED, "sign in to use your upload space");
        }
        if (!enabled) {
            throw new DrishtiException(ErrorCode.FORBIDDEN, "uploads are switched off on this server (drishti.sources.uploads-enabled is false)");
        }
        return p.user();
    }

    /** Refuses in words on a cluster node whose personal folder is not the shared one; null when the space may be written here. */
    String clusterRefusal() {
        RunCluster c = cluster == null ? null : cluster.getIfAvailable();
        if (c != null && c.on() && !shared) {
            return "this server is one node of a cluster, and the upload space is on this node's own disk: another node would not find your file. "
                    + "An administrator puts the data folder on the storage every node shares (the same path everywhere) and sets drishti.sources.personal-shared: true";
        }
        return null;
    }

    /** The grantable permission to put a file into the upload space (Admin, Roles); every administrator holds it. */
    public static final String PERMISSION = "sources:upload";

    /** The file as the raw body, {@code ?file=<name>}; the answer is the stored file. Needs {@code sources:upload}. */
    @PostMapping("/api/v1/uploads")
    public Map<String, Object> upload(@RequestParam("file") String file, HttpServletRequest req, @RequestAttribute(Principal.ATTRIBUTE) Principal p) throws IOException {
        String who = user(p);
        entitlements.requirePermission(p, PERMISSION);
        String why = clusterRefusal();
        if (why != null) {
            throw new DrishtiException(ErrorCode.ENGINE_OFF, why);
        }
        UploadSpace.checkName(file);
        long declared = req.getContentLengthLong();
        UploadSpace.Limits l = space.limits();
        if (declared > 0 && l.maxFileBytes() > 0 && declared > l.maxFileBytes()) {
            throw new DrishtiException(ErrorCode.PAYLOAD_TOO_LARGE, "the file is " + (declared / 1_048_576) + " MB; the limit for one file is " + (l.maxFileBytes() / 1_048_576) + " MB");
        }
        UploadSpace.Upload u = space.store(who, file, req.getInputStream());
        LOG.info("upload {} bytes stored for {}", u.bytes(), who);
        return one(u);
    }

    @GetMapping("/api/v1/uploads")
    public Map<String, Object> list(@RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        String who = user(p);
        List<Map<String, Object>> files = new ArrayList<>();
        long used = 0;
        for (UploadSpace.Upload u : space.list(who)) {
            files.add(one(u));
            used += u.bytes();
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("root", UploadSpace.ROOT);
        m.put("files", files);
        m.put("usedBytes", used);
        m.put("maxUserBytes", space.limits().maxUserBytes());
        m.put("maxFileBytes", space.limits().maxFileBytes());
        String why = clusterRefusal();
        boolean permitted = entitlements.holds(p, PERMISSION);
        m.put("canUpload", why == null && permitted);
        if (why != null) {
            m.put("refusal", why);
        } else if (!permitted) {
            m.put("refusal", "you do not hold the permission " + PERMISSION + " (ask an administrator for a role with it: Admin, Roles)");
        }
        return m;
    }

    @DeleteMapping("/api/v1/uploads/{name}")
    public Map<String, Object> delete(@PathVariable("name") String name, @RequestParam(value = "force", defaultValue = "false") boolean force,
            @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        String who = user(p);
        List<String> users = tables.usersOfUpload(who, name);
        if (!users.isEmpty() && !force) {
            throw new DrishtiException(ErrorCode.PROPOSAL_CONFLICT, "'" + name + "' is read by your table" + (users.size() > 1 ? "s " : " ") + users
                    + ": delete them first, or delete the file anyway (force=true) and they will show that their file is missing");
        }
        space.delete(who, name);
        return Map.of("deleted", name, "tablesAffected", users);
    }

    /** Runs the retention pass now (it also runs daily); an administrator only. */
    @PostMapping("/api/v1/admin/uploads/sweep")
    public Map<String, Object> sweep(@RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        UploadSpace.Sweep s = sweep();
        return Map.of("marked", s.marked(), "deleted", s.deleted(), "kept", s.kept().size());
    }

    /** One retention pass over every person's space: a file a table of its owner reads counts as used. */
    public UploadSpace.Sweep sweep() {
        UploadSpace.Sweep s = space.sweep((user, name) -> !tables.usersOfUpload(user, name).isEmpty());
        if (!s.marked().isEmpty() || !s.deleted().isEmpty()) {
            LOG.info("upload retention: {} noticed, {} deleted", s.marked().size(), s.deleted().size());
        }
        return s;
    }

    private static Map<String, Object> one(UploadSpace.Upload u) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", u.name());
        m.put("bytes", u.bytes());
        m.put("uploaded", u.uploaded().toString());
        m.put("used", u.used().toString());
        m.put("deleteOn", u.deleteOn() == null ? null : u.deleteOn().toString());
        m.put("notice", u.notice());
        m.put("root", UploadSpace.ROOT);
        m.put("path", u.name());
        return m;
    }
}
