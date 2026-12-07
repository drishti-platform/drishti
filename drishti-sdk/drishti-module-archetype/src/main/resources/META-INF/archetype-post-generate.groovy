// Project Drishti · Any data. Any domain. One grammar.
//
// Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
// All rights reserved.
//
// PROPRIETARY AND CONFIDENTIAL.
//
// This file is the confidential and proprietary property of Ashutosh Sinha.
// Unauthorised copying, use, modification, distribution or disclosure of this
// file, via any medium, is strictly prohibited except with the express prior
// written permission of the copyright holder.
//
// See the LICENSE file in the root of this repository for the full terms.

// The module id is the artifactId (module.yaml: id: ${artifactId}); the kernel accepts lower-case letters, digits and underscores only.
def artifactId = request.properties["artifactId"]
if (!(artifactId ==~ /[a-z0-9][a-z0-9_]{0,63}/) || !(artifactId ==~ /.*[a-z].*/)) {
    throw new IllegalArgumentException("artifactId '" + artifactId + "' is not a Drishti module id: use lower-case letters, digits and underscores (no hyphens), for example my_module")
}
