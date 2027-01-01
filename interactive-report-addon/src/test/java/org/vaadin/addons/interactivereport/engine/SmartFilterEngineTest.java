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

    private static void promised(SmartFilterState state, String column, List<Choice> java, List<Choice> sql) {
        assertEquals(sorted(java), sorted(sql));
        for (Choice c : java) {
            SmartFilterState chosen = state.withSelected(column, List.of(c.key()));
            assertEquals(c.count(), rows(JAVA, chosen), () -> column + " " + c.key());
            assertEquals(c.count(), rows(SQL, chosen), () -> column + " " + c.key());
        }
    }

    @Test
    void choicesLeaveTheRowsTheyPromise() {
        int offered = 0;
        for (SmartFilterState s : states()) {
            for (String column : List.of("status", "project", "urgent")) {
                List<Choice> java = JAVA.values(s, column, null, 20);
                promised(s, column, java, SQL.values(s, column, null, 20));
                offered += java.size();
            }
            promised(s, "budget", JAVA.ranges(s, "budget", null), SQL.ranges(s, "budget", null));
            List<BigDecimal> limits = List.of(BigDecimal.ZERO, new BigDecimal("1000.5"));
            promised(s, "cost", JAVA.ranges(s, "cost", limits), SQL.ranges(s, "cost", limits));
            promised(s, "startdate", JAVA.periods(s, "startdate"), SQL.periods(s, "startdate"));
            promised(s, "updated", JAVA.periods(s, "updated"), SQL.periods(s, "updated"));
        }
        assertTrue(offered > 20);
    }

    @Test
    void findsValuesByText() {
        List<Choice> found = JAVA.values(SmartFilterState.EMPTY, "project", "E", 20);
        assertEquals(sorted(found), sorted(SQL.values(SmartFilterState.EMPTY, "project", "E", 20)));
        assertFalse(found.isEmpty());
        assertTrue(found.stream().allMatch(c -> c.key().toLowerCase().contains("e")));
    }

    @Test
    void mostFrequentValueComesFirst() {
        for (SmartFilterEngine e : List.of(JAVA, SQL)) {
            List<Choice> all = e.values(SmartFilterState.EMPTY, "project", null, 20);
            assertEquals(all.stream().mapToLong(Choice::count).max().orElseThrow(), all.getFirst().count());
            assertEquals(List.of(all.getFirst()), e.values(SmartFilterState.EMPTY, "project", null, 1));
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
