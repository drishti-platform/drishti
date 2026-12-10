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
package com.ash.drishtiplatform.framework.server.pivot.functions;

import com.ash.drishtiplatform.framework.server.analytics.host.pivot.functions.PivotFunctionStore;
import com.ash.drishtiplatform.framework.server.analytics.host.pivot.functions.SupervisedPythonClient;
import com.ash.drishtiplatform.framework.server.analytics.host.pivot.functions.PivotFunctionProperties;
import com.ash.drishtiplatform.api.analytics.preview.AggregationPlan.FunctionCall;
import com.ash.drishtiplatform.framework.bicompute.core.PivotCore;
import com.ash.drishtiplatform.framework.bicompute.custom.CustomFunctions;
import com.ash.drishtiplatform.framework.bicompute.custom.JavaPlugins;
import com.ash.drishtiplatform.framework.bicompute.custom.SqlMacroFunction;
import com.ash.drishtiplatform.api.analytics.preview.PivotProvider;
import com.ash.drishtiplatform.api.analytics.preview.Viewer;
import com.ash.drishtiplatform.framework.bicompute.sql.DuckDbExecutor;
import com.ash.drishtiplatform.framework.bicompute.sql.TabularProvider;
import com.ash.drishtiplatform.framework.compute.worker.Sdk;
import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.identity.content.ContentStore;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.api.engine.host.process.Supervisor;
import org.springframework.beans.factory.ObjectProvider;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Custom pivot functions on this server (bi/PIVOT.md, custom functions): the store in the content store, who may approve (an
 * administrator, or a member of {@code approver-role}), the audit log, the SQL runner for holistic macros (the pivot executor), the
 * {@code pivot-fn} Python pool (only when Python functions are on) and the plug-in folder (only when Java plug-ins are on); then the engine's
 * core resolves {@code fn:owner/name@v(...)} through them, and the tabular provider feeds functions without an SQL form in batches.
 */
@Configuration
@EnableConfigurationProperties(PivotFunctionProperties.class)
public class PivotFunctionsConfiguration {

    @Bean(destroyMethod = "close")
    public PythonPool pivotPythonPool(PivotFunctionProperties props, @Value("${drishti.data.dir}") String dataDir,
            org.springframework.core.env.Environment env, ObjectProvider<Supervisor> supervisor, ObjectProvider<com.ash.drishtiplatform.framework.common.support.WorkerCap> cap) {
        retired(env.getProperty(RETIRED_INTERPRETER));
        if (!props.python().enabled()) {
            return new PythonPool(null);
        }
        Supervisor workers = supervisor.getIfAvailable();
        if (workers == null) {
            throw new IllegalStateException("drishti.pivot.functions.python.enabled needs the node's worker supervisor (the engine host)");
        }
        Path data = Path.of(dataDir);
        Path work = data.resolve("engines").resolve("workers").resolve("pivot-fn");
        Path sdk = Sdk.install(work.resolve("sdk"));
        PivotFunctionProperties.Python p = props.python();
        com.ash.drishtiplatform.framework.common.support.WorkerCap c = cap.getIfAvailable();
        com.ash.drishtiplatform.api.engine.Workers seam = workers.workersFor("pivot-fn", work);
        return new PythonPool(new SupervisedPythonClient(c == null ? seam : c.wrap(seam), sdk, work, p.workers(), p.timeoutSeconds(), p.memoryMb()));
    }

    /** The key of the retired own interpreter setting: the one Python is {@code drishti.python} (PythonSetting). */
    static final String RETIRED_INTERPRETER = "drishti.pivot.functions.python.interpreter";

    /** A site file that still sets the retired key stops the start, naming the one to use. */
    static void retired(String value) {
        if (value != null && !value.isBlank()) {
            throw new IllegalStateException(RETIRED_INTERPRETER + " is retired: the Python functions run in the node's workers under the one interpreter, "
                    + "so use drishti.python (or DRISHTI_PYTHON) and remove " + RETIRED_INTERPRETER);
        }
    }

    /** The Python pool, or none when Python functions are off. */
    public record PythonPool(SupervisedPythonClient client) implements AutoCloseable {
        @Override
        public void close() {
            if (client != null) {
                client.close();
            }
        }
    }

    @Bean
    public CustomFunctions pivotCustomFunctions(PivotFunctionProperties props, ContentStore store, Entitlements entitlements, AuditLog audit,
            DuckDbExecutor exec, PythonPool python, PivotCore core) {
        CustomFunctions.Access access = new CustomFunctions.Access() {
            @Override
            public Set<String> groups(Viewer v) {
                return v.principal() instanceof Principal p && p.roles() != null ? new LinkedHashSet<>(p.roles()) : Set.of();
            }

            @Override
            public boolean approver(Viewer v) {
                return admin(v) || groups(v).contains(props.approverRole());
            }

            @Override
            public boolean admin(Viewer v) {
                return v.principal() instanceof Principal p && entitlements.isAdmin(p);
            }
        };
        SqlMacroFunction.Runner sql = (body, params, rows, columns) -> runMacro(exec, body, params, rows, columns);
        JavaPlugins plugins = props.java().enabled() ? new JavaPlugins(Path.of(props.java().dir()).toAbsolutePath()) : null;
        CustomFunctions fns = new CustomFunctions(new PivotFunctionStore(store), access, audit::record, props.settings(), python.client(), sql,
                plugins);
        core.functions((v, text, label) -> {
            if (!CustomFunctions.isCall(text)) {
                return Optional.empty();
            }
            CustomFunctions.Resolved r = fns.resolve(v, text);
            return Optional.of(new FunctionCall(r.id(), label == null || label.isBlank() ? r.id() + " by " + r.def().owner() : label.strip(),
                    r.fn(), r.fields()));
        });
        for (PivotProvider p : core.providers()) {
            if (p instanceof TabularProvider t) {
                t.feed(props.python().batchRows(), props.holisticMaxRows());
            }
        }
        return fns;
    }

    @Bean
    public com.ash.drishtiplatform.framework.server.analytics.host.pivot.PivotViewVersions pivotViewVersions(com.ash.drishtiplatform.framework.server.analytics.host.pivot.PivotViews views) {
        return new com.ash.drishtiplatform.framework.server.analytics.host.pivot.PivotViewVersions(views);
    }

    /** A holistic macro's body over a cell's rows, in the pivot executor: the rows staged as a VALUES list of bound parameters. */
    static Double runMacro(DuckDbExecutor exec, String body, List<String> params, int rows, Object[] columns) {
        if (rows == 0) {
            return null;
        }
        if (rows > 1_000_000) {
            throw new com.ash.drishtiplatform.api.error.DrishtiException(com.ash.drishtiplatform.api.error.ErrorCode.PIVOT_FUNCTION_LIMIT, "a macro outside a query "
                    + "runs over at most 1,000,000 rows here (the playground and the harness): the tabular provider computes it in its query");
        }
        StringBuilder values = new StringBuilder();
        List<Object> bound = new ArrayList<>();
        for (int r = 0; r < rows; r++) {
            values.append(r == 0 ? "(" : ", (");
            for (int c = 0; c < columns.length; c++) {
                values.append(c == 0 ? "?" : ", ?");
                if (columns[c] instanceof double[] d) {
                    bound.add(Double.isNaN(d[r]) ? null : d[r]);
                } else {
                    bound.add(((String[]) columns[c])[r]);
                }
            }
            values.append(")");
        }
        List<String> cols = params.stream().map(DuckDbExecutor::quote).toList();
        String sql = "SELECT " + body + " FROM (VALUES " + values + ") AS \"m\"(" + String.join(", ", cols) + ")";
        return exec.query(sql, bound, rs -> {
            if (!rs.next()) {
                return null;
            }
            Object o = rs.getObject(1);
            return o instanceof Number n && !Double.isNaN(n.doubleValue()) ? n.doubleValue() : null;
        });
    }
}
