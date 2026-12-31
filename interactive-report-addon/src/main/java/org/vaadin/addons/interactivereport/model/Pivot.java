package org.vaadin.addons.interactivereport.model;

import java.util.List;

/** Definition of the pivot view: values of the pivot columns become column headings. */
public record Pivot(List<String> pivotColumns, List<String> rowColumns, List<Measure> measures, List<Sort> sorts) {
    public Pivot {
        pivotColumns = List.copyOf(pivotColumns);
        rowColumns = List.copyOf(rowColumns);
        measures = List.copyOf(measures);
        sorts = sorts == null ? List.of() : List.copyOf(sorts);
    }

    public Pivot withSorts(List<Sort> value) {
        return new Pivot(pivotColumns, rowColumns, measures, value);
    }
}
