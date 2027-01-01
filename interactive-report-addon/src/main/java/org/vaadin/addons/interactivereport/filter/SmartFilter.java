package org.vaadin.addons.interactivereport.filter;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import org.vaadin.addons.interactivereport.engine.ReportColumn;
import org.vaadin.addons.interactivereport.model.ColumnType;

/** Developer settings of one column offered by the smart filters. */
public final class SmartFilter {

    /** How the column is offered. */
    public enum Kind {
        /** Its most frequent values. */
        VALUES,
        /** Ranges of numbers, such as 200 - 1,000. */
        RANGES,
        /** Periods around today, such as the last 7 days. */
        PERIODS
    }

    private final ReportColumn column;
    private final Kind kind;
    private List<BigDecimal> limits;
    private boolean suggested = true;

    public SmartFilter(ReportColumn column) {
        this.column = column;
        this.kind = column.type() == ColumnType.NUMBER ? Kind.RANGES
                : column.type().isTemporal() ? Kind.PERIODS : Kind.VALUES;
    }

    public ReportColumn column() {
        return column;
    }

    public Kind kind() {
        return kind;
    }

    /** The limits set by the developer, or null. */
    public List<BigDecimal> ranges() {
        return limits;
    }

    /**
     * Limits between the ranges of a number: 200 and 1000 give "below 200", "200 to below 1,000" and "1,000 and
     * above". Without this the ranges follow from the data.
     */
    public SmartFilter ranges(double... values) {
        if (kind != Kind.RANGES) {
            throw new IllegalStateException(column.id() + " is not a number");
        }
        if (values.length == 0) {
            throw new IllegalArgumentException("Give at least one limit");
        }
        limits = Arrays.stream(values).sorted().distinct().mapToObj(BigDecimal::valueOf).map(ColumnType::canonical)
                .toList();
        return this;
    }

    public boolean suggested() {
        return suggested;
    }

    /** Whether a chip below the search field suggests this column. It can be found by typing either way. */
    public SmartFilter suggested(boolean value) {
        suggested = value;
        return this;
    }
}
