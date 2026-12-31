package org.vaadin.addons.interactivereport.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.vaadin.addons.interactivereport.model.Aggregate;
import org.vaadin.addons.interactivereport.model.AggregateFunction;
import org.vaadin.addons.interactivereport.model.ChartSpec;
import org.vaadin.addons.interactivereport.model.Computation;
import org.vaadin.addons.interactivereport.model.Condition;
import org.vaadin.addons.interactivereport.model.ControlBreak;
import org.vaadin.addons.interactivereport.model.Filter;
import org.vaadin.addons.interactivereport.model.GroupBy;
import org.vaadin.addons.interactivereport.model.Measure;
import org.vaadin.addons.interactivereport.model.Operator;
import org.vaadin.addons.interactivereport.model.Pivot;
import org.vaadin.addons.interactivereport.model.ReportRow;
import org.vaadin.addons.interactivereport.model.ReportState;
import org.vaadin.addons.interactivereport.model.Sort;

/** Both engines must give the same answer for the same report. */
class EngineComparisonTest {
    private static final ReportEngine JAVA = new ReportEngine(TaskData.items());
    private static final ReportEngine SQL = new ReportEngine(TaskData.sql());
    private static final ReportState BASE = JAVA.definition().initialState();

    private static Object round(Object v) {
        return v instanceof BigDecimal n && n.precision() > 12
                ? n.round(new MathContext(12)).stripTrailingZeros() : v;
    }

    private static List<List<Object>> values(List<ReportRow> rows) {
        List<List<Object>> result = new ArrayList<>();
        for (ReportRow row : rows) {
            Map<String, Object> m = new HashMap<>(row.values());
            m.replaceAll((k, v) -> round(v));
            result.add(m.entrySet().stream().sorted(Map.Entry.comparingByKey()).map(e -> (Object) e.toString())
                    .toList());
        }
        return result;
    }

    private static List<List<Object>> table(ReportTable t) {
        List<List<Object>> result = new ArrayList<>();
        t.rows().forEach(r -> result.add(Arrays.stream(r).map(EngineComparisonTest::round).toList()));
        result.add(t.totals() == null ? List.of() : Arrays.stream(t.totals()).map(EngineComparisonTest::round).toList());
        return result;
    }

    /** Compares rows and counts, and returns the count. */
    private static long same(ReportState state) {
        assertEquals(values(JAVA.fetch(state, 0, 500)), values(SQL.fetch(state, 0, 500)));
        long n = JAVA.count(state);
        assertEquals(n, SQL.count(state));
        return n;
    }

    @Test
    void columnsAndPagesAreEqual() {
        assertEquals(JAVA.columns(BASE), SQL.columns(BASE));
        ReportState sorted = BASE.withSorts(List.of(Sort.asc("status"), Sort.desc("cost")));
        assertEquals(200, same(sorted));
        assertEquals(values(JAVA.fetch(sorted, 45, 15)), values(SQL.fetch(sorted, 45, 15)));
        same(BASE.withSorts(List.of(new Sort("cost", false, Sort.Nulls.FIRST), new Sort("status", true,
                Sort.Nulls.LAST))));
        same(BASE.withSorts(List.of(Sort.asc("name"))));
    }

    static Stream<Condition> conditions() {
        List<Condition> list = new ArrayList<>();
        for (Operator o : List.of(Operator.EQ, Operator.NE, Operator.GT, Operator.GE, Operator.LT, Operator.LE)) {
            list.add(Condition.of("budget", o, "1500"));
            list.add(Condition.of("status", o, "Closed"));
            list.add(Condition.of("startdate", o, "2026-06-15"));
            list.add(Condition.of("updated", o, "2026-06-15"));
        }
        list.addAll(List.of(Condition.of("urgent", Operator.EQ, "true"), Condition.of("urgent", Operator.NE, "true"),
                Condition.of("status", Operator.IS_NULL), Condition.of("cost", Operator.IS_NOT_NULL),
                Condition.of("name", Operator.LIKE, "%\\%"), Condition.of("project", Operator.LIKE, "Train_Dev%"),
                Condition.of("project", Operator.NOT_LIKE, "%i%"), Condition.of("name", Operator.CONTAINS, "O'BRIEN"),
                Condition.of("project", Operator.CONTAINS, "%"), Condition.of("project", Operator.NOT_CONTAINS, "_"),
                Condition.of("name", Operator.CONTAINS, "ärger"),
                Condition.of("name", Operator.REGEXP, "^(Plan|Back)"),
                Condition.of("status", Operator.IN, "Open", "On-Hold"),
                Condition.of("status", Operator.NOT_IN, "Open", "On-Hold"),
                Condition.of("budget", Operator.IN, "100", "200", "300.00"),
                Condition.of("cost", Operator.BETWEEN, "-100", "1000.5"),
                Condition.of("startdate", Operator.BETWEEN, "2026-02-01", "2026-03-01"),
                Condition.of("startdate", Operator.IN_LAST, "6", "MONTHS"),
                Condition.of("startdate", Operator.NOT_IN_LAST, "20", "WEEKS"),
                Condition.of("updated", Operator.IN_NEXT, "9000", "HOURS"),
                Condition.of("updated", Operator.NOT_IN_NEXT, "2", "YEARS")));
        return list.stream();
    }

    @ParameterizedTest
    @MethodSource("conditions")
    void conditionsAreEqual(Condition c) {
        same(BASE.addFilter(Filter.column(c)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"o'brien", "50", "2026-0", "\\", "%", "nothing at all", "'; drop table task; --"})
    void searchIsEqual(String text) {
        same(BASE.addFilter(Filter.search(text)));
        assertEquals(200, SQL.count(BASE));
    }

    @ParameterizedTest
    @ValueSource(strings = {"cost - budget", "cost / budget", "cost / 0", "-cost * 2 + 1.5", "(cost + budget) / 3",
        "UPPER(name) || '-' || id", "status || 'x'", "cost || ''", "budget || ''", "LENGTH(name)",
        "SUBSTR(name, 2, 3)", "SUBSTR(name, -4)", "SUBSTR(name, 0)", "SUBSTR(name, -400)", "SUBSTR(name, 50)",
        "INSTR(name, 'a')", "REPLACE(name, ' ', '_')", "TRIM(name) || '|'", "LTRIM(name) || RTRIM(name)",
        "LPAD(id, 5, '0')", "RPAD(name, 4, 'xy')", "ABS(cost)", "ROUND(cost)", "ROUND(cost, 1)", "ROUND(cost, -2)",
        "TRUNC(cost)", "TRUNC(cost, 1)", "CEIL(cost)", "FLOOR(cost)", "MOD(cost, 7)", "MOD(cost, 0)", "POWER(id, 2)",
        "SQRT(cost)", "SIGN(cost)", "NVL(cost, 0)", "COALESCE(status, project)", "NULLIF(status, 'Open')",
        "GREATEST(cost, budget)", "LEAST(cost, budget, 100)", "TO_CHAR(startdate, 'YYYY-MM')",
        "TO_CHAR(updated, 'DD/MM/YY HH24:MI:SS')", "TO_CHAR(startdate, 'YYYY Q')", "TO_CHAR(updated)",
        "TO_NUMBER('12.50') + id", "TO_DATE('2026-05-05') - startdate", "startdate + 10", "startdate - 1.7",
        "updated + 0.5", "updated - startdate", "ADD_MONTHS(startdate, 1)", "ADD_MONTHS(updated, -3)",
        "LAST_DAY(startdate)", "LAST_DAY(updated)", "TRUNC(updated)", "YEAR(updated) * 100 + MONTH(startdate)",
        "DAY(startdate)", "CASE WHEN cost > budget THEN 'over' WHEN cost IS NULL THEN 'none' ELSE 'ok' END",
        "CASE WHEN urgent THEN 1 END", "B || ' / ' || \"Status\"", "SYSDATE - SYSDATE"})
    void computationsAreEqual(String expression) {
        ReportState s = BASE.putComputation(new Computation("C1", "Computed", null, expression));
        same(s.withSorts(List.of(Sort.desc("C1"))));
    }

    @Test
    void computationsCanBuildOnEachOther() {
        ReportState s = BASE.putComputation(new Computation("C1", "Diff", null, "budget - cost"))
                .putComputation(new Computation("C2", "Twice", null, "C1 * 2"))
                .addFilter(Filter.row("x", "C2 > 100 or C1 is null"));
        same(s);
        same(s.addFilter(Filter.column(Condition.of("C2", Operator.IS_NOT_NULL))));
    }

    @ParameterizedTest
    @ValueSource(strings = {"status = 'Closed' and cost > 100", "not (status = 'Closed')",
        "status in ('Open', null)", "status not in ('Open', null)", "cost between 0 and 500 or urgent",
        "startdate > '2026-06-01'", "name like '%''%'", "not urgent", "status is null and urgent is not null",
        "REGEXP_LIKE(name, '[0-9]|^$')", "1 = 1 and (2 > 3 or id < 10)", "status = status", "cost <> budget"})
    void rowFiltersAreEqual(String expression) {
        same(BASE.addFilter(Filter.row("f", expression)));
    }

    @Test
    void breaksAndTotalsAreEqual() {
        ReportState s = BASE.withBreaks(List.of(new ControlBreak("status", true), new ControlBreak("project", true)))
                .withAggregates(Stream.concat(
                        Stream.of(AggregateFunction.values()).map(f -> new Aggregate(f, "cost")),
                        Stream.of(new Aggregate(AggregateFunction.MAX, "startdate"),
                                new Aggregate(AggregateFunction.COUNT_DISTINCT, "name"),
                                new Aggregate(AggregateFunction.MIN, "name"))).toList());
        same(s);
        assertEquals(JAVA.totals(s).stream().map(EngineComparisonTest::round).toList(),
                SQL.totals(s).stream().map(EngineComparisonTest::round).toList());
        List<ReportRow> page = JAVA.fetch(s, 0, 60);
        Map<List<Object>, List<Object>> a = JAVA.breakTotals(s, page);
        Map<List<Object>, List<Object>> b = SQL.breakTotals(s, page);
        a.values().forEach(l -> l.replaceAll(EngineComparisonTest::round));
        b.values().forEach(l -> l.replaceAll(EngineComparisonTest::round));
        assertFalse(a.isEmpty());
        assertEquals(a, b);
        assertEquals(JAVA.breakTotals(s, null).size(), SQL.breakTotals(s, null).size());
        ReportState none = s.addFilter(Filter.row("f", "1 = 2"));
        assertEquals(JAVA.totals(none), SQL.totals(none));
    }

    @Test
    void groupByPivotAndChartAreEqual() {
        List<Measure> measures = List.of(new Measure(AggregateFunction.SUM, "cost", "Total", null, true),
                new Measure(AggregateFunction.PERCENT_SUM, "budget", "Share", null, true),
                new Measure(AggregateFunction.COUNT, null, "Rows", null, true));
        ReportState s = BASE.withGroupBy(new GroupBy(List.of("project", "status"), measures, List.of(Sort.desc("#0"))))
                .withPivot(new Pivot(List.of("status"), List.of("project"), measures, List.of(Sort.desc("project"))));
        assertEquals(table(JAVA.groupBy(s)), table(SQL.groupBy(s)));
        assertEquals(table(JAVA.pivot(s)), table(SQL.pivot(s)));
        ReportTable p = JAVA.pivot(s);
        assertEquals(1 + 4 * 3, p.columns().size());
        BigDecimal rows = BigDecimal.ZERO;
        for (int i = 3; i < p.columns().size(); i += 3) {
            rows = rows.add((BigDecimal) p.totals()[i]);
        }
        assertEquals(0, rows.compareTo(BigDecimal.valueOf(200)));
        for (ChartSpec.Order order : ChartSpec.Order.values()) {
            ReportState c = BASE.withChart(new ChartSpec(ChartSpec.Type.BAR, "status", null, "budget", null,
                    AggregateFunction.SUM, order, false));
            assertEquals(JAVA.chart(c, Locale.ENGLISH), SQL.chart(c, Locale.ENGLISH));
        }
    }

    @Test
    void distinctValuesIgnoreTheFilterOnTheirOwnColumn() {
        ReportState s = BASE.addFilter(Filter.column(Condition.of("status", Operator.EQ, "Open")));
        assertEquals(4, JAVA.distinctValues(s, "status", 100).size());
        assertEquals(JAVA.distinctValues(s, "status", 100), SQL.distinctValues(s, "status", 100));
    }

    @Test
    void internalColumnsStayHidden() {
        ReportDefinition d = TaskData.sql();
        d.column("cost").internal();
        ReportEngine e = new ReportEngine(d);
        ReportState s = d.initialState();
        assertThrows(ReportException.class, () -> e.query(s.addFilter(Filter.row("x", "cost > 1"))));
        assertThrows(ReportException.class,
                () -> e.query(s.addFilter(Filter.column(Condition.of("cost", Operator.GT, "1")))));
        assertThrows(ReportException.class, () -> e.query(s.withSorts(List.of(Sort.asc("cost")))));
    }

    @Test
    void repairDropsWhatNoLongerFits() {
        ReportState s = BASE.withColumns(List.of("id", "gone")).withSorts(List.of(Sort.asc("gone")))
                .addFilter(Filter.row("bad", "gone = 1")).addFilter(Filter.row("good", "id = 1"))
                .putComputation(new Computation("C1", "x", null, "gone + 1"));
        ReportState r = JAVA.repair(s);
        assertEquals(List.of("id"), r.columns());
        assertEquals(1, r.filters().size());
        assertEquals(1, same(r));
    }

    @Test
    void searchFindsNumbersAndDatesToo() {
        ReportEngine engine = new ReportEngine(TaskData.items());
        assertEquals(TaskData.TASKS.stream().filter(t -> t.toString().contains("startdate=2026-03")
                || t.toString().contains("updated=2026-03")).count(),
                engine.count(BASE.addFilter(Filter.search("2026-03"))));
        assertTrue(engine.count(BASE.addFilter(Filter.search("1500"))) > 0);
        same(BASE.addFilter(Filter.search("2026-03")));
        same(BASE.addFilter(Filter.search("-1")));
    }
}
