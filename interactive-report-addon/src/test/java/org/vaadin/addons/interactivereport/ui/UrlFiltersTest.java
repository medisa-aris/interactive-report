package org.vaadin.addons.interactivereport.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.vaadin.addons.interactivereport.model.Condition;
import org.vaadin.addons.interactivereport.model.Filter;
import org.vaadin.addons.interactivereport.model.Operator;

class UrlFiltersTest {
    private static List<Condition> parse(String name, String value) {
        return UrlFilters.parse(Map.of(name, List.of(value)), Set.of("status", "cost")).stream()
                .map(Filter::condition).toList();
    }

    @Test
    void readsApexNames() {
        assertEquals(List.of(Condition.of("status", Operator.EQ, "Open")), parse("IR_STATUS", "Open"));
        assertEquals(List.of(Condition.of("cost", Operator.GT, "100")), parse("IRGT_COST", "100"));
        assertEquals(List.of(Condition.of("status", Operator.IN, "a", "b")), parse("IRIN_STATUS", "a,b"));
        assertEquals(List.of(Condition.of("cost", Operator.IS_NULL)), parse("IRN_COST", ""));
    }

    @Test
    void ignoresEverythingElse() {
        assertEquals(List.of(), parse("IR_SALARY", "1"));
        assertEquals(List.of(), parse("STATUS", "Open"));
        assertEquals(List.of(), parse("XX_STATUS", "Open"));
        assertEquals(List.of(), parse("IR_STATUS", ""));
        assertEquals(List.of(), parse("IR_STATUS", "x".repeat(201)));
    }
}
