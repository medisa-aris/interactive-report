package org.vaadin.addons.interactivereport.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.vaadin.addons.interactivereport.engine.SmartFilterEngine.Choice;
import org.vaadin.addons.interactivereport.filter.SmartFilter;
import org.vaadin.addons.interactivereport.filter.SmartFilterState;

/** Both engines offer the same choices, and a choice leaves as many rows as it promised. */
class SmartFilterEngineTest {
    private static final SmartFilterEngine JAVA = new SmartFilterEngine(TaskData.items());
    private static final SmartFilterEngine SQL = new SmartFilterEngine(TaskData.sql());

    private static List<SmartFilterState> states() {
        SmartFilterState empty = SmartFilterState.EMPTY;
        return List.of(empty, empty.withText("tracker"), empty.withText("o'brien").withText("open"),
                empty.withSelected("status", List.of("=Open", "null")),
                empty.withSelected("status", List.of("=Open", "=Closed")).withSelected("budget", List.of("..1000")),
                empty.withSelected("urgent", List.of("=true", "=false")),
                empty.withSelected("budget", List.of("500..1000", "2000..")));
    }

    private static List<Choice> sorted(List<Choice> list) {
        List<Choice> result = new ArrayList<>(list);
        result.sort(Comparator.comparing(Choice::key));
        return result;
    }

    private static long rows(SmartFilterEngine engine, SmartFilterState state) {
        ReportEngine report = new ReportEngine(engine.definition());
        report.setRestrictions(engine.restrictions(state, null));
        return report.count(engine.definition().initialState());
    }

    private static SmartFilter filter(SmartFilterEngine e, String column) {
        return new SmartFilter(e.definition().column(column));
    }

    private static List<Choice> choices(SmartFilterEngine e, SmartFilterState s, String column) {
        return e.choices(s, filter(e, column), null, 1000);
    }

    private static void promised(SmartFilterState state, String column, List<Choice> java, List<Choice> sql) {
        assertEquals(sorted(java), sorted(sql));
        for (Choice c : java) {
            SmartFilterState chosen = state.withSelected(column, List.of(c.key()));
            assertEquals(c.count(), rows(JAVA, chosen), () -> column + " " + c.key());
            assertEquals(c.count(), rows(SQL, chosen), () -> column + " " + c.key());
        }
    }

    private static final List<String> COLUMNS = List.of("status", "project", "urgent", "budget", "startdate",
            "updated", "name");

    @Test
    void choicesLeaveTheRowsTheyPromise() {
        int offered = 0;
        for (SmartFilterState s : states()) {
            for (String column : COLUMNS) {
                List<Choice> java = choices(JAVA, s, column);
                promised(s, column, java, choices(SQL, s, column));
                offered += java.size();
            }
            promised(s, "cost", JAVA.choices(s, filter(JAVA, "cost").ranges(0, 1000.5), null, 9),
                    SQL.choices(s, filter(SQL, "cost").ranges(0, 1000.5), null, 9));
            JAVA.dataChanged();
            SQL.dataChanged();
        }
        assertTrue(offered > 20);
    }

    @Test
    void countingTogetherGivesTheSameAsCountingApart() {
        for (ReportDefinition d : List.of(TaskData.items(), TaskData.sql())) {
            SmartFilterEngine together = new SmartFilterEngine(d);
            SmartFilterEngine apart = new SmartFilterEngine(d);
            List<SmartFilter> filters = COLUMNS.stream().map(c -> filter(together, c)).toList();
            // The first round finds out how many values there are, so that later rounds can combine columns.
            for (SmartFilterState s : states()) {
                together.prepare(s, filters);
                for (String column : COLUMNS) {
                    apart.dataChanged();
                    assertEquals(choices(apart, s, column), choices(together, s, column), column);
                }
            }
        }
    }

    @Test
    void manyValuesAreSearchedInTheSource() {
        record Row(int id, String code) {
        }
        List<Row> rows = java.util.stream.IntStream.range(0, 3000).mapToObj(i -> new Row(i, "Code " + i % 1500))
                .toList();
        SmartFilterEngine e = new SmartFilterEngine(new ReportDefinition("r", "R",
                org.vaadin.addons.interactivereport.engine.memory.ItemsReportSource.of(Row.class, () -> rows)));
        SmartFilter f = filter(e, "code");
        e.prepare(SmartFilterState.EMPTY, List.of(f, filter(e, "id")));
        assertEquals(List.of(new Choice("=Code 1499", 2)), e.choices(SmartFilterState.EMPTY, f, "code 1499", 5));
        assertEquals(5, e.choices(SmartFilterState.EMPTY, f, null, 5).size());
    }

    @Test
    void findsValuesByText() {
        List<Choice> found = JAVA.choices(SmartFilterState.EMPTY, filter(JAVA, "project"), "E", 20);
        assertEquals(found, SQL.choices(SmartFilterState.EMPTY, filter(SQL, "project"), "E", 20));
        assertFalse(found.isEmpty());
        assertTrue(found.stream().allMatch(c -> c.key().toLowerCase().contains("e")));
    }

    @Test
    void mostFrequentValueComesFirst() {
        for (SmartFilterEngine e : List.of(JAVA, SQL)) {
            List<Choice> all = choices(e, SmartFilterState.EMPTY, "project");
            assertEquals(all.stream().mapToLong(Choice::count).max().orElseThrow(), all.getFirst().count());
            assertEquals(List.of(all.getFirst()), e.choices(SmartFilterState.EMPTY, filter(e, "project"), null, 1));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"1' or '1'='1..", "x..y", "..", "drop table task", "..1); delete from task --", ""})
    void refusesKeysThatMakeNoSense(String key) {
        for (SmartFilterEngine e : List.of(JAVA, SQL)) {
            for (String column : List.of("budget", "startdate")) {
                SmartFilterState s = new SmartFilterState(List.of(), Map.of(column, List.of(key)));
                assertThrows(ReportException.class, () -> rows(e, s));
            }
        }
        assertEquals(200, rows(SQL, SmartFilterState.EMPTY));
    }

    @Test
    void textIsNeverPartOfTheSql() {
        String attack = "'; delete from task; --";
        assertEquals(0, rows(SQL, SmartFilterState.EMPTY.withText(attack)));
        assertEquals(0, rows(SQL, SmartFilterState.EMPTY.withSelected("status", List.of("=" + attack))));
        assertEquals(200, rows(SQL, SmartFilterState.EMPTY));
    }

    @Test
    void rangesHaveRoundLimits() {
        assertEquals(List.of("1000", "2000"), SmartFilterEngine.roundLimits(BigDecimal.ZERO, new BigDecimal("2900"))
                .stream().map(BigDecimal::toPlainString).toList());
        assertEquals(List.of(), SmartFilterEngine.roundLimits(BigDecimal.ONE, BigDecimal.ONE));
    }
}
