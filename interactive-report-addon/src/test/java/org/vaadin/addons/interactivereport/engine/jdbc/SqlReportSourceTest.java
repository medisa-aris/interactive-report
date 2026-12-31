package org.vaadin.addons.interactivereport.engine.jdbc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.vaadin.addons.interactivereport.engine.ReportDefinition;
import org.vaadin.addons.interactivereport.engine.ReportEngine;
import org.vaadin.addons.interactivereport.engine.ReportQuery;
import org.vaadin.addons.interactivereport.engine.TaskData;
import org.vaadin.addons.interactivereport.model.Computation;
import org.vaadin.addons.interactivereport.model.Condition;
import org.vaadin.addons.interactivereport.model.Filter;
import org.vaadin.addons.interactivereport.model.Operator;
import org.vaadin.addons.interactivereport.model.ReportState;

class SqlReportSourceTest {

    @Test
    void bindsNamedParameters() {
        SqlReportSource s = SqlReportSource.of(TaskData.database(),
                "select id, ':x' as q /* :y */ from task where id <= :max and id > :min;", Map.of("max", 7, "min", 2));
        assertEquals(5, s.count(new ReportQuery(Map.of(), null, List.of(), null), 100));
        assertThrows(IllegalArgumentException.class,
                () -> SqlReportSource.of(TaskData.database(), "select id from task where id = :missing"));
    }

    @Test
    void flashbackUsesAsOf() {
        SqlReportSource s = SqlReportSource.of(TaskData.database(),
                "select id from task where cast(:as_of as timestamp) > current_timestamp - interval '30' minute");
        assertTrue(s.supportsFlashback());
        assertEquals(200, s.count(new ReportQuery(Map.of(), null, List.of(), null), 1000));
        assertEquals(0, s.count(new ReportQuery(Map.of(), null, List.of(),
                Instant.now().minus(1, ChronoUnit.HOURS)), 1000));
    }

    @Test
    void userTextIsNeverPartOfTheSql() {
        ReportDefinition d = TaskData.sql();
        String evil = "x' or 1=1 --";
        ReportState s = d.initialState().addFilter(Filter.search(evil))
                .addFilter(Filter.column(Condition.of("status", Operator.IN, evil, "b")))
                .addFilter(Filter.row("r", "name = 'x'' or 1=1 --'"))
                .putComputation(new Computation("C1", evil, null, "name || 'x'' or 1=1 --'"));
        for (SqlDialect dialect : SqlDialect.values()) {
            String sql = SqlReportSource.render((SqlReportSource) d.source(), dialect, new ReportEngine(d).query(s));
            assertFalse(sql.toLowerCase().contains("1=1"), sql);
        }
    }

    @Test
    void rejectsUnknownColumnsAndComputationNames() {
        SqlReportSource source = (SqlReportSource) TaskData.sql().source();
        ReportQuery q = new ReportQuery(Map.of(), null,
                List.of(org.vaadin.addons.interactivereport.model.Sort.asc("id\" desc, (select 1)")), null);
        assertThrows(RuntimeException.class, () -> source.fetch(q, 0, 1));
    }

    @Test
    void oracleSqlUsesOracleFunctions() {
        ReportDefinition d = TaskData.sql();
        ReportState s = d.initialState().putComputation(new Computation("C1", "x", null,
                "TO_CHAR(cost) || TO_CHAR(ADD_MONTHS(startdate, 2) + 1, 'YYYY-MM')"));
        String sql = SqlReportSource.render((SqlReportSource) d.source(), SqlDialect.ORACLE,
                new ReportEngine(d).query(s));
        assertTrue(sql.contains("add_months(") && sql.contains("'TM9'"), sql);
        assertFalse(sql.contains("decfloat") || sql.contains("dateadd"), sql);
    }
}
