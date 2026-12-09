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
package com.ash.drishtiplatform.framework.identity.db;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;

/** The newest text of one Admin-edited document ({@code drishti_override}): a connector's override today. Key: scope and name. */
@Entity
@Table(name = "drishti_override")
@IdClass(OverrideEntity.Key.class)
public class OverrideEntity {

    /** The primary key. */
    public static class Key implements Serializable {
        private static final long serialVersionUID = 1L;
        public String scope;
        public String name;

        public Key() {}

        public Key(String scope, String name) {
            this.scope = scope;
            this.name = name;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Key k && Objects.equals(scope, k.scope) && Objects.equals(name, k.name);
        }

        @Override
        public int hashCode() {
            return Objects.hash(scope, name);
        }
    }

    @Id
    @Column(name = "scope", nullable = false)
    public String scope;

    @Id
    @Column(name = "name", nullable = false)
    public String name;

    @Column(name = "document", nullable = false)
    public String document = "";

    @Column(name = "removed", nullable = false)
    public int removed;

    @Column(name = "version", nullable = false)
    public long version;

    @Column(name = "stamp", nullable = false)
    public long stamp;

    @Column(name = "node", nullable = false)
    public String node = "";

    @Column(name = "actor", nullable = false)
    public String actor = "";

    @Column(name = "reason", nullable = false)
    public String reason = "";

    @Column(name = "updated_at", nullable = false)
    public Instant updatedAt;
}
