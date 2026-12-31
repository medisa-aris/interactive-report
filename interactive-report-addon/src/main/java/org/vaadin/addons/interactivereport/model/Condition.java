package org.vaadin.addons.interactivereport.model;

import java.util.List;
import java.util.Objects;

/**
 * "column operator value(s)". Values are kept as typed text so that a report can be saved as JSON:
 * plain decimal numbers, and ISO dates ({@code 2026-12-31}, {@code 2026-12-31T23:59}).
 */
public record Condition(String column, Operator operator, List<String> values) {
    public Condition {
        Objects.requireNonNull(column);
        Objects.requireNonNull(operator);
        values = values == null ? List.of() : List.copyOf(values);
        int n = operator.operands();
        if (n >= 0 ? values.size() != n : values.isEmpty()) {
            throw new IllegalArgumentException("Wrong number of values for " + operator);
        }
    }

    public static Condition of(String column, Operator operator, String... values) {
        return new Condition(column, operator, List.of(values));
    }
}
