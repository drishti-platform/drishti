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

import com.ash.drishtiplatform.framework.packs.PackPaths;
import org.springframework.core.env.Environment;

/** Drishti's own folders under the data folder that Admin and the BI services both name. */
public final class UploadFolders {

    private UploadFolders() {
    }

    /** Drishti's own folder of BI files uploaded in Admin ({@code drishti.admin.bi-uploads-dir}, default {@code <data>/admin/bi-uploads}); never the operator's folder. */
    public static String dir(Environment env) {
        return env.getProperty("drishti.admin.bi-uploads-dir", PackPaths.dataDir(env) + "/admin/bi-uploads");
    }
}
