package org.vaadin.addons.interactivereport.model;

import java.util.List;

/** Functions for aggregates, charts, group by and pivot. */
public enum AggregateFunction {
    SUM, AVG, COUNT, COUNT_DISTINCT, MIN, MAX, MEDIAN,
    /** Share of the total sum, 0 to 100. */
    PERCENT_SUM,
    /** Share of the total number of rows, 0 to 100. */
    PERCENT_COUNT;

    public boolean isPercent() {
        return this == PERCENT_SUM || this == PERCENT_COUNT;
    }

    /** The function computed by the engine; percentages are derived from it. */
    public AggregateFunction base() {
        return this == PERCENT_SUM ? SUM : this == PERCENT_COUNT ? COUNT : this;
    }

    public boolean supports(ColumnType type) {
        return switch (this) {
            case COUNT, COUNT_DISTINCT, PERCENT_COUNT -> true;
            case MIN, MAX -> type != ColumnType.BOOLEAN;
            default -> type == ColumnType.NUMBER;
        };
    }

    public ColumnType resultType(ColumnType columnType) {
        return this == MIN || this == MAX ? columnType : ColumnType.NUMBER;
    }

    public static List<AggregateFunction> forType(ColumnType type) {
        return java.util.Arrays.stream(values()).filter(f -> f.supports(type)).toList();
    }
}
