package org.vaadin.addons.interactivereport.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import org.junit.jupiter.api.Test;

class ReportStateTest {

    @Test
    void survivesJson() {
        ReportState s = ReportState.of(List.of("a", "b")).withWidth("a", 120)
                .addFilter(Filter.column(Condition.of("a", Operator.IN, "x", "y"))).addFilter(Filter.row("r", "A = 1"))
                .withSorts(List.of(new Sort("a", true, Sort.Nulls.LAST)))
                .withBreaks(List.of(new ControlBreak("b", false)))
                .putHighlight(new Highlight(null, 10, "h", true, "#fff5ce", "#000000",
                        Condition.of("a", Operator.IS_NULL), true))
                .putComputation(new Computation("C1", "c", "#,##0", "A * 2"))
                .withAggregates(List.of(new Aggregate(AggregateFunction.SUM, "a")))
                .withChart(new ChartSpec(ChartSpec.Type.PIE, "a", null, null, null, AggregateFunction.COUNT,
                        ChartSpec.Order.VALUE_DESC, true))
                .withGroupBy(new GroupBy(List.of("a"),
                        List.of(new Measure(AggregateFunction.COUNT, null, "n", null, true)), List.of()))
                .withPivot(new Pivot(List.of("a"), List.of("b"),
                        List.of(new Measure(AggregateFunction.COUNT, null, "n", null, true)), List.of()))
                .withView(ViewMode.PIVOT).withRowsPerPage(50).withFlashback(5);
        assertEquals(s, ReportState.fromJson(s.toJson()));
    }

    @Test
    void removingAComputationRemovesItsUses() {
        ReportState s = ReportState.of(List.of("a")).putComputation(new Computation("C1", "c", null, "A * 2"))
                .withSorts(List.of(Sort.asc("C1"))).withChart(new ChartSpec(ChartSpec.Type.BAR, "C1", null, null,
                        null, AggregateFunction.COUNT, null, false)).withView(ViewMode.CHART);
        assertEquals(ReportState.of(List.of("a")), s.removeComputation("C1"));
    }

    @Test
    void highlightAcceptsOnlyHexColours() {
        assertThrows(IllegalArgumentException.class, () -> new Highlight(null, 1, "h", true,
                "red;} body{display:none", null, Condition.of("a", Operator.IS_NULL), true));
    }
}
