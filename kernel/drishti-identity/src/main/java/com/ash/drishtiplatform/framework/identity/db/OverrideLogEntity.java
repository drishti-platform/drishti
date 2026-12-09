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
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** Every earlier text of an Admin-edited document ({@code drishti_override_log}): the history Admin shows, the same on every node. */
@Entity
@Table(name = "drishti_override_log")
public class OverrideLogEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    public Long id;

    @Column(name = "scope", nullable = false)
    public String scope;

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
    public Instant at;
}
