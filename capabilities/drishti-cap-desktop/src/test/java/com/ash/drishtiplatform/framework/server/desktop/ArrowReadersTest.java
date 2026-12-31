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
package com.ash.drishtiplatform.framework.server.desktop;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

/**
 * A grant's stream as the browser's and the console's readers see it: pyarrow (the one Python, {@code DRISHTI_PYTHON}) and Arrow JS 21.2.0
 * (the copy vendored with Drishti Elements, run by Node). Each is skipped, said so, where its reader is not on this machine.
 */
@Tag("kernel")
class ArrowReadersTest {

    private static Path stream;
    private static final Path ROOT = Path.of(System.getProperty("user.dir")).toAbsolutePath();

    @BeforeAll
    static void grant() throws Exception {
        DesktopFixture f = new DesktopFixture();
        f.source.rows = 70_000;                                  // two record batches
        byte[] b = f.mvc.perform(post("/api/v1/desktop/grants").requestAttr(Principal.ATTRIBUTE, DesktopFixture.ALICE)
                .header(DesktopPolicy.SURFACE_HEADER, DesktopPolicy.CONSOLE).contentType(MediaType.APPLICATION_JSON)
                .content("{\"source\":\"test.pnl\",\"columns\":[\"KEY\",\"DESK\",\"PNL\",\"N\",\"FLAG\",\"VEC\"]}")).andReturn().getResponse().getContentAsByteArray();
        stream = ROOT.resolve("target").resolve("desktop-grant.arrows");
        Files.createDirectories(stream.getParent());
        Files.write(stream, b);
    }

    private static String run(String... cmd) throws Exception {
        Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        boolean done = p.waitFor(60, TimeUnit.SECONDS);
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(done).as("reader finished").isTrue();
        assertThat(p.exitValue()).as(out).isZero();
        return out.strip();
    }

    @Test
    void pyarrowReadsIt() throws Exception {
        String py = System.getenv("DRISHTI_PYTHON");
        Assumptions.assumeTrue(py != null && Files.isExecutable(Path.of(py)), "DRISHTI_PYTHON is not set: pyarrow not tried");
        String script = String.join("\n",
                "import sys, json, pyarrow as pa",
                "r = pa.ipc.open_stream(open(sys.argv[1], 'rb'))",
                "t = r.read_all()",
                "f = json.loads(r.schema.metadata[b'drishti.grant'])",
                "print(t.num_rows, f['rows'], t.column('DESK').to_pylist()[:3], t.column('VEC')[3].as_py(), t.column('PNL')[1].as_py(),",
                "      str(t.schema.field('DESK').type), str(t.schema.field('VEC').type), t.column('KEY').to_pylist()[-1], f['preview'])");
        String out = run(py, "-I", "-c", script, stream.toString());
        assertThat(out).isEqualTo("70000 70000 ['D0', 'D1', 'D2'] [3.0, 3.25, 3.5, 3.75] None dictionary<values=string, indices=int32, ordered=0>"
                + " fixed_size_list<item: double not null>[4] T69999 True");
    }

    @Test
    void arrowJs2120ReadsIt() throws Exception {
        Path arrow = null;
        for (Path d = ROOT; d != null && arrow == null; d = d.getParent()) {
            Path elements = d.resolve("vendor/drishti-elements");
            if (Files.isDirectory(elements)) {
                try (java.util.stream.Stream<Path> versions = Files.list(elements)) {          // whichever Elements release is vendored
                    arrow = versions.map(v -> v.resolve("vendor/apache-arrow/21.2.0/Arrow.es2015.min.js")).filter(Files::isRegularFile).findFirst()
                            .orElse(null);
                }
            }
        }
        Assumptions.assumeTrue(arrow != null, "the vendored Arrow JS 21.2.0 is not beside this checkout");
        String node;
        try {
            node = run("node", "--version");
        } catch (java.io.IOException e) {
            node = null;
        }
        Assumptions.assumeTrue(node != null, "node is not on the PATH: Arrow JS not tried");
        String script = String.join("\n",
                "const A = require(process.argv[1]);",
                "const fs = require('fs');",
                "const t = A.tableFromIPC(fs.readFileSync(process.argv[2]));",
                "const f = JSON.parse(t.schema.metadata.get('drishti.grant'));",
                "const vec = Array.from(t.getChild('VEC').get(3));",
                "console.log([t.numRows, f.rows, t.getChild('DESK').get(4), JSON.stringify(vec), String(t.getChild('PNL').get(1)), t.getChild('N').get(9).toString(),",
                "  t.getChild('FLAG').get(1), t.getChild('KEY').get(69999), t.batches.length].join(' '));");
        String out = run("node", "-e", script, arrow.toString(), stream.toString());
        assertThat(out).isEqualTo("70000 70000 D1 [3,3.25,3.5,3.75] null 9 false T69999 2");
    }
}
