package org.vaadin.addons.interactivereport.model;

import java.util.Arrays;
import java.util.List;

/** Comparison operators offered in the filter and highlight dialogs. */
public enum Operator {
    EQ(1), NE(1), GT(1), GE(1), LT(1), LE(1),
    IS_NULL(0), IS_NOT_NULL(0),
    LIKE(1), NOT_LIKE(1), CONTAINS(1), NOT_CONTAINS(1), REGEXP(1),
    IN(-1), NOT_IN(-1), BETWEEN(2),
    /** Two values: amount and {@link TimeUnit} name. */
    IN_LAST(2), NOT_IN_LAST(2), IN_NEXT(2), NOT_IN_NEXT(2);

    private final int operands;

    Operator(int operands) {
        this.operands = operands;
    }

    /** Number of values needed, or -1 for one or more. */
    public int operands() {
        return operands;
    }

    public boolean isRelativeTime() {
        return this == IN_LAST || this == NOT_IN_LAST || this == IN_NEXT || this == NOT_IN_NEXT;
    }

    /** Operators that make sense for a column type, in display order. */
    public static List<Operator> forType(ColumnType type) {
        return switch (type) {
            case BOOLEAN -> List.of(EQ, NE, IS_NULL, IS_NOT_NULL);
            case NUMBER -> List.of(EQ, NE, GT, GE, LT, LE, IS_NULL, IS_NOT_NULL, IN, NOT_IN, BETWEEN);
            case DATE, DATETIME -> List.of(EQ, NE, GT, GE, LT, LE, IS_NULL, IS_NOT_NULL, BETWEEN,
                    IN_LAST, NOT_IN_LAST, IN_NEXT, NOT_IN_NEXT);
            case TEXT -> Arrays.stream(values()).filter(o -> !o.isRelativeTime()).toList();
        };
    }

    /** Units for the relative time operators. */
    public enum TimeUnit {
        MINUTES, HOURS, DAYS, WEEKS, MONTHS, YEARS
    }
}
