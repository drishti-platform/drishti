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
package com.ash.drishtiplatform.framework.compute.frames;

import com.ash.drishtiplatform.math.frame.Column;
import com.ash.drishtiplatform.math.frame.Expr;
import com.ash.drishtiplatform.math.frame.Frame;
import com.ash.drishtiplatform.math.frame.LazyFrame;
import com.ash.drishtiplatform.math.frame.model.JoinKind;
import com.ash.drishtiplatform.math.frame.model.SortKey;
import com.ash.drishtiplatform.math.frame.polars.FrameArrow;
import com.ash.drishtiplatform.math.stats.descriptive.QuantileRule;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.SplittableRandom;
import org.duckdb.DuckDBAppender;
import org.duckdb.DuckDBConnection;

/**
 * The data and the six queries of {@link FrameEnginesBench}. The data is generated from one fixed seed: {@code trades(ID, BOOK, DESK, PNL, NOTIONAL, TS)},
 * {@code books(BOOK, LIMIT)} (200 rows) and {@code quotes(TS, BOOK, PX)} (rows / 10). Every float64 is a multiple of 1/64 (or 1/16) of a small integer,
 * so every sum, running sum and mean the queries make is exact in float64 and the four engines can be compared to 1e-9 whatever order they add in.
 */
final class FrameBenchData {

    static final long SEED = 20_261_215L;
    static final int BOOKS = 200;
    static final int DESKS = 20;

    /** One query: the plan over the three sources, the equivalent SQL for DuckDB, and how to put DuckDB's rows in the plan's order. */
    record Query(String name, java.util.function.Function<FrameBenchData, LazyFrame> plan, String sql, String orderBy, String key, String skipColumn, int skipRows) {
    }

    final int rows;
    final Frame trades;
    final Frame books;
    final Frame quotes;

    private FrameBenchData(int rows, Frame trades, Frame books, Frame quotes) {
        this.rows = rows;
        this.trades = trades;
        this.books = books;
        this.quotes = quotes;
    }

    static FrameBenchData generate(int rows) {
        SplittableRandom r = new SplittableRandom(SEED);
        String[] bookNames = new String[BOOKS];
        for (int i = 0; i < BOOKS; i++) {
            bookNames[i] = String.format("B%03d", i);
        }
        String[] deskNames = new String[DESKS];
        for (int i = 0; i < DESKS; i++) {
            deskNames[i] = String.format("D%02d", i);
        }
        long[] id = new long[rows];
        String[] book = new String[rows];
        String[] desk = new String[rows];
        double[] pnl = new double[rows];
        double[] notional = new double[rows];
        long[] ts = new long[rows];
        for (int i = 0; i < rows; i++) {
            id[i] = i;
            book[i] = bookNames[r.nextInt(BOOKS)];
            desk[i] = deskNames[r.nextInt(DESKS)];
            pnl[i] = (r.nextInt(1 << 21) - (1 << 20)) / 64.0;
            notional[i] = (1 + r.nextInt(1 << 20)) / 16.0;
            ts[i] = i * 10L + r.nextInt(10);
        }
        double[] limit = new double[BOOKS];
        for (int i = 0; i < BOOKS; i++) {
            limit[i] = (r.nextInt(1 << 15) - (1 << 14)) / 64.0;
        }
        int q = Math.max(1, rows / 10);
        long[] qts = new long[q];
        String[] qbook = new String[q];
        double[] px = new double[q];
        for (int i = 0; i < q; i++) {
            qts[i] = i * 100L + r.nextInt(100);
            qbook[i] = bookNames[r.nextInt(BOOKS)];
            px[i] = (1 + r.nextInt(1 << 20)) / 64.0;
        }
        return new FrameBenchData(rows,
                Frame.of(Column.longs("ID", id), Column.strings("BOOK", book), Column.strings("DESK", desk), Column.doubles("PNL", pnl),
                        Column.doubles("NOTIONAL", notional), Column.longs("TS", ts)),
                Frame.of(Column.strings("BOOK", bookNames), Column.doubles("LIMIT", limit)),
                Frame.of(Column.longs("TS", qts), Column.strings("BOOK", qbook), Column.doubles("PX", px)));
    }

    /** Writes the three tables as Arrow files into {@code dir}: the in-process run reads them, and so does the size line of the table. */
    void write(Path dir) {
        FrameArrow.write(trades, dir.resolve("trades.arrow"));
        FrameArrow.write(books, dir.resolve("books.arrow"));
        FrameArrow.write(quotes, dir.resolve("quotes.arrow"));
    }

    LazyFrame trades() {
        return LazyFrame.scan("trades", trades);
    }

    /** Loads the three tables into DuckDB with its JDBC appender; the caller times it and reports it apart. */
    void loadInto(Connection c) throws SQLException {
        try (var st = c.createStatement()) {
            st.execute("CREATE TABLE trades(ID BIGINT, BOOK VARCHAR, DESK VARCHAR, PNL DOUBLE, NOTIONAL DOUBLE, TS BIGINT)");
            st.execute("CREATE TABLE books(BOOK VARCHAR, \"LIMIT\" DOUBLE)");
            st.execute("CREATE TABLE quotes(TS BIGINT, BOOK VARCHAR, PX DOUBLE)");
        }
        DuckDBConnection d = c.unwrap(DuckDBConnection.class);
        try (DuckDBAppender a = d.createAppender(DuckDBConnection.DEFAULT_SCHEMA, "trades")) {
            for (int i = 0; i < trades.rows(); i++) {
                a.beginRow().append(trades.column("ID").getLong(i)).append(trades.column("BOOK").getString(i)).append(trades.column("DESK").getString(i))
                        .append(trades.column("PNL").getDouble(i)).append(trades.column("NOTIONAL").getDouble(i)).append(trades.column("TS").getLong(i)).endRow();
            }
        }
        try (DuckDBAppender a = d.createAppender(DuckDBConnection.DEFAULT_SCHEMA, "books")) {
            for (int i = 0; i < books.rows(); i++) {
                a.beginRow().append(books.column("BOOK").getString(i)).append(books.column("LIMIT").getDouble(i)).endRow();
            }
        }
        try (DuckDBAppender a = d.createAppender(DuckDBConnection.DEFAULT_SCHEMA, "quotes")) {
            for (int i = 0; i < quotes.rows(); i++) {
                a.beginRow().append(quotes.column("TS").getLong(i)).append(quotes.column("BOOK").getString(i)).append(quotes.column("PX").getDouble(i)).endRow();
            }
        }
    }

    /** The six queries, in the order of the plan's section 6. */
    static List<Query> queries() {
        return List.of(
                new Query("Q1", d -> d.trades().groupBy("BOOK").agg(Expr.col("PNL").sum().alias("S"), Expr.col("NOTIONAL").mean().alias("M"),
                        Expr.col("PNL").count().alias("N"), Expr.col("PNL").quantile(0.99, QuantileRule.R7).alias("Q")),
                        "SELECT BOOK, SUM(PNL) AS S, AVG(NOTIONAL) AS M, COUNT(PNL) AS N, quantile_cont(PNL, 0.99) AS Q FROM trades GROUP BY BOOK",
                        "BOOK", "BOOK", null, 0),
                new Query("Q2", d -> d.trades().filter(Expr.col("PNL").gt(0.0)).withColumns(Expr.col("PNL").mul(2.0).div(Expr.col("NOTIONAL")).alias("R")),
                        "SELECT *, PNL * 2 / NOTIONAL AS R FROM trades WHERE PNL > 0", "ID", null, null, 0),
                new Query("Q3", d -> d.trades().join(LazyFrame.scan("books", d.books), JoinKind.INNER, "BOOK").filter(Expr.col("PNL").gt(Expr.col("LIMIT"))),
                        "SELECT t.*, b.\"LIMIT\" FROM trades t JOIN books b ON t.BOOK = b.BOOK WHERE t.PNL > b.\"LIMIT\"", "ID", null, null, 0),
                new Query("Q4", d -> d.trades().sort(new SortKey("DESK", false), new SortKey("PNL", true)),
                        "SELECT * FROM trades ORDER BY DESK ASC, PNL DESC, ID ASC", "DESK, PNL DESC, ID", null, null, 0),
                new Query("Q5", d -> d.trades().withColumns(Expr.col("PNL").rollingMean(20).alias("RM"), Expr.col("PNL").cumSum().alias("CS")),
                        "SELECT *, AVG(PNL) OVER (ORDER BY TS ROWS 19 PRECEDING) AS RM, SUM(PNL) OVER (ORDER BY TS ROWS UNBOUNDED PRECEDING) AS CS FROM trades",
                        "ID", null, "RM", 19),
                new Query("Q6", d -> d.trades().joinAsof(LazyFrame.scan("quotes", d.quotes), "TS", "BOOK"),
                        "SELECT t.*, q.PX FROM trades t ASOF LEFT JOIN quotes q ON t.BOOK = q.BOOK AND t.TS >= q.TS", "ID", null, null, 0));
    }
}
